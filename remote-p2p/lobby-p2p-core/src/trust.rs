use std::collections::BTreeSet;
use std::sync::{Arc, RwLock};

use crate::peer::PeerId;

/// Shared allowlist of explicitly trusted peer identities.
///
/// The same store is referenced by the endpoint handshake hooks and by the
/// public node API, so trusting or revoking a peer takes effect immediately
/// for new connections and subsequent requests on existing connections.
#[derive(Clone, Debug, Default)]
pub(crate) struct TrustStore {
    peers: Arc<RwLock<BTreeSet<PeerId>>>,
}

impl TrustStore {
    pub(crate) fn new(peers: impl IntoIterator<Item = PeerId>) -> Self {
        Self {
            peers: Arc::new(RwLock::new(peers.into_iter().collect())),
        }
    }

    pub(crate) fn trust(&self, peer: PeerId) {
        if let Ok(mut peers) = self.peers.write() {
            peers.insert(peer);
        }
    }

    pub(crate) fn revoke(&self, peer: PeerId) {
        if let Ok(mut peers) = self.peers.write() {
            peers.remove(&peer);
        }
    }

    pub(crate) fn is_trusted(&self, peer: PeerId) -> bool {
        self.peers
            .read()
            .map(|peers| peers.contains(&peer))
            .unwrap_or(false)
    }

    pub(crate) fn list(&self) -> Vec<PeerId> {
        self.peers
            .read()
            .map(|peers| peers.iter().copied().collect())
            .unwrap_or_default()
    }
}
