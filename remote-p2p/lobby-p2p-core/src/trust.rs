use std::collections::{BTreeMap, BTreeSet};
use std::sync::{Arc, RwLock};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::error::{P2pError, Result};
use crate::peer::PeerId;

/// Version of the exported trust snapshot format.
pub const TRUST_SNAPSHOT_VERSION: u32 = 1;

/// A device that is currently trusted.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TrustedDevice {
    pub peer_id: PeerId,
    pub paired_at_unix_secs: u64,
}

/// A device that has been explicitly revoked.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RevokedPeer {
    pub peer_id: PeerId,
    pub revoked_at_unix_secs: u64,
}

/// Serializable trust registry state for persistence across restarts.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TrustSnapshot {
    pub version: u32,
    pub trusted_devices: Vec<TrustedDevice>,
    pub revoked_peers: Vec<RevokedPeer>,
    pub consumed_invitation_nonces: Vec<[u8; 32]>,
}

impl Default for TrustSnapshot {
    fn default() -> Self {
        Self {
            version: TRUST_SNAPSHOT_VERSION,
            trusted_devices: Vec::new(),
            revoked_peers: Vec::new(),
            consumed_invitation_nonces: Vec::new(),
        }
    }
}

#[derive(Debug, Clone, Default)]
struct TrustState {
    trusted: BTreeMap<PeerId, TrustedDevice>,
    revoked: BTreeMap<PeerId, RevokedPeer>,
    consumed_invitation_nonces: BTreeSet<[u8; 32]>,
}

/// Shared allowlist of explicitly trusted peer identities.
///
/// The same store is referenced by the endpoint handshake hooks and by the
/// public node API, so trusting or revoking a peer takes effect immediately
/// for new connections and subsequent requests on existing connections.
#[derive(Clone, Debug, Default)]
pub(crate) struct TrustStore {
    state: Arc<RwLock<TrustState>>,
}

impl TrustStore {
    pub(crate) fn new(
        peers: impl IntoIterator<Item = PeerId>,
        snapshot: Option<TrustSnapshot>,
    ) -> Result<Self> {
        let mut state = match snapshot {
            Some(snapshot) => state_from_snapshot(snapshot)?,
            None => TrustState::default(),
        };
        let now = unix_now_secs();
        for peer in peers {
            state.revoked.remove(&peer);
            state.trusted.insert(
                peer,
                TrustedDevice {
                    peer_id: peer,
                    paired_at_unix_secs: now,
                },
            );
        }
        Ok(Self {
            state: Arc::new(RwLock::new(state)),
        })
    }

    pub(crate) fn trust(&self, peer: PeerId) {
        let _ = self.mark_trusted(peer, unix_now_secs());
    }

    pub(crate) fn mark_trusted(&self, peer: PeerId, paired_at_unix_secs: u64) -> Result<()> {
        let mut state = self.state.write().map_err(|_| trust_store_poisoned())?;
        state.revoked.remove(&peer);
        state.trusted.insert(
            peer,
            TrustedDevice {
                peer_id: peer,
                paired_at_unix_secs,
            },
        );
        Ok(())
    }

    pub(crate) fn revoke(&self, peer: PeerId) {
        let _ = self.revoke_at(peer, unix_now_secs());
    }

    fn revoke_at(&self, peer: PeerId, revoked_at_unix_secs: u64) -> Result<()> {
        let mut state = self.state.write().map_err(|_| trust_store_poisoned())?;
        state.trusted.remove(&peer);
        state.revoked.insert(
            peer,
            RevokedPeer {
                peer_id: peer,
                revoked_at_unix_secs,
            },
        );
        Ok(())
    }

    pub(crate) fn complete_pairing(
        &self,
        invitation_nonce: [u8; 32],
        peer: PeerId,
        paired_at_unix_secs: u64,
    ) -> Result<()> {
        let mut state = self.state.write().map_err(|_| trust_store_poisoned())?;
        if !state.consumed_invitation_nonces.insert(invitation_nonce) {
            return Err(P2pError::InvitationAlreadyUsed);
        }
        state.revoked.remove(&peer);
        state.trusted.insert(
            peer,
            TrustedDevice {
                peer_id: peer,
                paired_at_unix_secs,
            },
        );
        Ok(())
    }

    pub(crate) fn is_trusted(&self, peer: PeerId) -> bool {
        self.state
            .read()
            .map(|state| state.trusted.contains_key(&peer))
            .unwrap_or(false)
    }

    pub(crate) fn list(&self) -> Vec<PeerId> {
        self.state
            .read()
            .map(|state| state.trusted.keys().copied().collect())
            .unwrap_or_default()
    }

    pub(crate) fn trusted_devices(&self) -> Vec<TrustedDevice> {
        self.state
            .read()
            .map(|state| state.trusted.values().cloned().collect())
            .unwrap_or_default()
    }

    pub(crate) fn revoked_peers(&self) -> Vec<RevokedPeer> {
        self.state
            .read()
            .map(|state| state.revoked.values().cloned().collect())
            .unwrap_or_default()
    }

    pub(crate) fn export_snapshot(&self) -> Result<TrustSnapshot> {
        let state = self.state.read().map_err(|_| trust_store_poisoned())?;
        Ok(TrustSnapshot {
            version: TRUST_SNAPSHOT_VERSION,
            trusted_devices: state.trusted.values().cloned().collect(),
            revoked_peers: state.revoked.values().cloned().collect(),
            consumed_invitation_nonces: state
                .consumed_invitation_nonces
                .iter()
                .copied()
                .collect(),
        })
    }

    pub(crate) fn import_snapshot(&self, snapshot: TrustSnapshot) -> Result<()> {
        let replacement = state_from_snapshot(snapshot)?;
        let mut state = self.state.write().map_err(|_| trust_store_poisoned())?;
        *state = replacement;
        Ok(())
    }
}

fn state_from_snapshot(snapshot: TrustSnapshot) -> Result<TrustState> {
    if snapshot.version != TRUST_SNAPSHOT_VERSION {
        return Err(P2pError::InvalidTrustSnapshot(format!(
            "unsupported trust snapshot version {}",
            snapshot.version
        )));
    }
    let mut state = TrustState::default();
    for device in snapshot.trusted_devices {
        if state.trusted.insert(device.peer_id, device).is_some() {
            return Err(P2pError::InvalidTrustSnapshot(
                "duplicate trusted device in trust snapshot".into(),
            ));
        }
    }
    for revoked in snapshot.revoked_peers {
        if state.trusted.contains_key(&revoked.peer_id) {
            return Err(P2pError::InvalidTrustSnapshot(
                "a peer cannot be both trusted and revoked".into(),
            ));
        }
        if state.revoked.insert(revoked.peer_id, revoked).is_some() {
            return Err(P2pError::InvalidTrustSnapshot(
                "duplicate revoked peer in trust snapshot".into(),
            ));
        }
    }
    for nonce in snapshot.consumed_invitation_nonces {
        if !state.consumed_invitation_nonces.insert(nonce) {
            return Err(P2pError::InvalidTrustSnapshot(
                "duplicate consumed invitation nonce in trust snapshot".into(),
            ));
        }
    }
    Ok(state)
}

pub(crate) fn unix_now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_secs())
        .unwrap_or_default()
}

fn trust_store_poisoned() -> P2pError {
    P2pError::Endpoint("trust store lock poisoned".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn peer(seed: u8) -> PeerId {
        let key = iroh::SecretKey::from_bytes(&[seed; 32]);
        PeerId::from_endpoint_id(key.public())
    }

    #[test]
    fn snapshot_round_trips_and_rejects_conflicts() {
        let first = peer(1);
        let second = peer(2);
        let store = TrustStore::new(Vec::<PeerId>::new(), None).expect("empty store");
        store.trust(first);
        store.mark_trusted(second, 42).expect("mark trusted");
        let mut snapshot = store.export_snapshot().expect("export snapshot");
        assert_eq!(snapshot.version, TRUST_SNAPSHOT_VERSION);
        assert_eq!(snapshot.trusted_devices.len(), 2);

        let restored = TrustStore::new(Vec::<PeerId>::new(), Some(snapshot.clone()))
            .expect("restore snapshot");
        assert!(restored.is_trusted(first));
        assert!(restored.is_trusted(second));

        snapshot.revoked_peers.push(RevokedPeer {
            peer_id: first,
            revoked_at_unix_secs: 10,
        });
        assert!(matches!(
            TrustStore::new(Vec::<PeerId>::new(), Some(snapshot)),
            Err(P2pError::InvalidTrustSnapshot(_))
        ));
    }

    #[test]
    fn duplicate_invitation_nonce_is_rejected() {
        let store = TrustStore::new(Vec::<PeerId>::new(), None).expect("empty store");
        let nonce = [7u8; 32];
        let first = peer(1);
        let second = peer(2);
        store
            .complete_pairing(nonce, first, 100)
            .expect("first pairing");
        assert!(matches!(
            store.complete_pairing(nonce, second, 101),
            Err(P2pError::InvitationAlreadyUsed)
        ));
        assert!(!store.is_trusted(second));
    }
}
