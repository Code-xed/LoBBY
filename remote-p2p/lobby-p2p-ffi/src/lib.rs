use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use lobby_p2p_core::{
    DhtDiscoveryConfig as CoreDhtDiscoveryConfig, DirectAddress as CoreDirectAddress, NodeConfig,
    P2pError, P2pNode as CoreNode, PeerConnection as CorePeerConnection, PeerId,
    PingReply as CorePingReply, RevokedPeer as CoreRevokedPeer,
    TrustSnapshot as CoreTrustSnapshot, TrustedDevice as CoreTrustedDevice,
};

uniffi::setup_scaffolding!();

/// Error type returned to Kotlin/Swift bindings.
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum FfiError {
    #[error("invalid input: {0}")]
    InvalidInput(String),
    #[error("untrusted peer: {0}")]
    UntrustedPeer(String),
    #[error("peer identity mismatch: {0}")]
    IdentityMismatch(String),
    #[error("network error: {0}")]
    Network(String),
    #[error("protocol error: {0}")]
    Protocol(String),
    #[error("pairing error: {0}")]
    Pairing(String),
    #[error("discovery error: {0}")]
    Discovery(String),
}

impl From<P2pError> for FfiError {
    fn from(error: P2pError) -> Self {
        match error {
            P2pError::InvalidPeerId(reason)
            | P2pError::InvalidAddress(reason)
            | P2pError::InvalidTrustSnapshot(reason) => Self::InvalidInput(reason),
            P2pError::UntrustedPeer(peer) => Self::UntrustedPeer(peer.to_string()),
            P2pError::IdentityMismatch { expected, actual } => {
                Self::IdentityMismatch(format!("expected {expected}, got {actual}"))
            }
            P2pError::Endpoint(reason)
            | P2pError::Connection(reason)
            | P2pError::Transport(reason) => Self::Network(reason),
            P2pError::Protocol(reason) => Self::Protocol(reason),
            P2pError::InvalidInvitation(reason) | P2pError::PairingRejected(reason) => {
                Self::Pairing(reason)
            }
            P2pError::InvitationExpired => Self::Pairing("invitation has expired".into()),
            P2pError::InvitationAlreadyUsed => {
                Self::Pairing("invitation has already been used".into())
            }
            P2pError::DiscoveryDisabled => {
                Self::Discovery("Mainline DHT discovery is not enabled".into())
            }
            P2pError::PeerNotFound(peer) => {
                Self::Discovery(format!("peer {peer} was not found in DHT discovery"))
            }
            P2pError::DiscoveryTimeout(peer) => {
                Self::Discovery(format!("DHT discovery timed out for peer {peer}"))
            }
            P2pError::Discovery(reason) | P2pError::InvalidAnnouncement(reason) => {
                Self::Discovery(reason)
            }
        }
    }
}

/// Identity plus currently bound direct socket addresses for a LoBBY node.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DirectEndpointAddress {
    pub peer_id: String,
    pub socket_addrs: Vec<String>,
}

/// Result of an authenticated ping over the direct P2P connection.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PingResult {
    pub payload: Vec<u8>,
    pub round_trip_micros: u64,
}

/// A trusted device with its pairing timestamp.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrustedDeviceInfo {
    pub peer_id: String,
    pub paired_at_unix_secs: u64,
}

/// A revoked device with its revocation timestamp.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct RevokedPeerInfo {
    pub peer_id: String,
    pub revoked_at_unix_secs: u64,
}

/// Persisted trust registry state.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TrustSnapshotInfo {
    pub version: u32,
    pub trusted_devices: Vec<TrustedDeviceInfo>,
    pub revoked_peers: Vec<RevokedPeerInfo>,
    pub consumed_invitation_nonces: Vec<String>,
}

/// Optional Mainline DHT discovery settings.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DhtDiscoveryConfigInfo {
    pub bootstrap_nodes: Vec<String>,
    pub publish: bool,
    pub max_record_age_secs: u64,
    pub resolve_timeout_secs: u64,
    pub republish_interval_secs: u64,
}

/// Direct-only, trust-gated LoBBY P2P node.
#[derive(uniffi::Object)]
pub struct P2pNode {
    inner: Arc<CoreNode>,
}

#[uniffi::export(async_runtime = "tokio")]
impl P2pNode {
    /// Creates and binds a direct-only endpoint.
    ///
    /// `secret_key` must be 32 raw Ed25519 bytes when provided; otherwise a
    /// fresh identity is generated. `bind_addrs` must contain socket addresses
    /// such as `127.0.0.1:0`; an empty list uses Iroh's default wildcard binds.
    #[uniffi::constructor]
    pub async fn new(
        secret_key: Option<Vec<u8>>,
        trusted_peers: Vec<String>,
        bind_addrs: Vec<String>,
    ) -> Result<Arc<Self>, FfiError> {
        bind_node(secret_key, trusted_peers, bind_addrs, None).await
    }

    /// Creates and binds a direct-only endpoint with optional Mainline DHT
    /// discovery enabled.
    #[uniffi::constructor]
    pub async fn new_with_discovery(
        secret_key: Option<Vec<u8>>,
        trusted_peers: Vec<String>,
        bind_addrs: Vec<String>,
        discovery: DhtDiscoveryConfigInfo,
    ) -> Result<Arc<Self>, FfiError> {
        let discovery = convert_discovery_config(discovery)?;
        bind_node(secret_key, trusted_peers, bind_addrs, Some(discovery)).await
    }

    /// Hex-encoded Ed25519 endpoint identity of this node.
    pub fn peer_id(&self) -> String {
        self.inner.peer_id().to_string()
    }

    /// Exports the 32-byte Ed25519 secret key for secure platform storage.
    pub fn export_secret_key(&self) -> Vec<u8> {
        self.inner.export_secret_key().to_vec()
    }

    /// Creates a signed, single-use pairing invitation valid for 10 minutes.
    pub fn create_invitation(&self) -> Result<String, FfiError> {
        Ok(self.inner.create_invitation()?)
    }

    /// Creates a signed, single-use pairing invitation valid for `ttl_secs`.
    pub fn create_invitation_with_ttl(&self, ttl_secs: u64) -> Result<String, FfiError> {
        Ok(self
            .inner
            .create_invitation_with_ttl(std::time::Duration::from_secs(ttl_secs))?)
    }

    /// Pairs with the device that signed `token` and returns its trusted record.
    pub async fn accept_invitation(&self, token: String) -> Result<TrustedDeviceInfo, FfiError> {
        let device = self.inner.accept_invitation(&token).await?;
        Ok(convert_trusted_device(device))
    }

    /// Returns trusted devices with their pairing timestamps.
    pub fn trusted_devices(&self) -> Vec<TrustedDeviceInfo> {
        self.inner
            .trusted_devices()
            .into_iter()
            .map(convert_trusted_device)
            .collect()
    }

    /// Returns revoked devices with their revocation timestamps.
    pub fn revoked_peers(&self) -> Vec<RevokedPeerInfo> {
        self.inner
            .revoked_peers()
            .into_iter()
            .map(convert_revoked_peer)
            .collect()
    }

    /// Exports the complete trust registry for persistence.
    pub fn export_trust_snapshot(&self) -> Result<TrustSnapshotInfo, FfiError> {
        let snapshot = self.inner.export_trust_snapshot()?;
        Ok(convert_trust_snapshot(snapshot))
    }

    /// Replaces the trust registry from a persisted snapshot.
    pub fn import_trust_snapshot(&self, snapshot: TrustSnapshotInfo) -> Result<(), FfiError> {
        let snapshot = build_trust_snapshot(snapshot)?;
        self.inner.import_trust_snapshot(snapshot)?;
        Ok(())
    }

    /// Returns the identity and direct socket addresses to share out of band.
    pub fn local_address(&self) -> DirectEndpointAddress {
        convert_direct_address(self.inner.local_address())
    }

    /// Adds a peer to the local trust allowlist.
    pub fn trust_peer(&self, peer_id: String) -> Result<(), FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        self.inner.trust_peer(peer);
        Ok(())
    }

    /// Revokes a peer from the local trust allowlist.
    pub fn revoke_peer(&self, peer_id: String) -> Result<(), FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        self.inner.revoke_peer(peer);
        Ok(())
    }

    /// Returns all trusted peer ids in sorted order.
    pub fn trusted_peers(&self) -> Vec<String> {
        self.inner
            .trusted_peers()
            .into_iter()
            .map(|peer| peer.to_string())
            .collect()
    }

    /// Establishes an authenticated direct connection to a trusted peer.
    pub async fn connect(
        &self,
        peer_id: String,
        direct_addrs: Vec<String>,
    ) -> Result<Arc<PeerConnection>, FfiError> {
        let address = build_direct_address(peer_id, direct_addrs)?;
        let connection = self.inner.connect(address).await?;
        Ok(Arc::new(PeerConnection { inner: connection }))
    }

    /// Resolves a trusted peer's current direct addresses from Mainline DHT
    /// discovery.
    pub async fn resolve_peer(
        &self,
        peer_id: String,
    ) -> Result<DirectEndpointAddress, FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        let address = self.inner.resolve_peer(peer).await?;
        Ok(convert_direct_address(address))
    }

    /// Establishes an authenticated direct connection to a trusted peer using
    /// its Mainline DHT announcement.
    pub async fn connect_peer(&self, peer_id: String) -> Result<Arc<PeerConnection>, FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        let connection = self.inner.connect_peer(peer).await?;
        Ok(Arc::new(PeerConnection { inner: connection }))
    }

    /// Resolves a trusted peer via Mainline DHT discovery, sends one
    /// authenticated ping, and closes.
    pub async fn ping_peer(
        &self,
        peer_id: String,
        payload: Vec<u8>,
    ) -> Result<PingResult, FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        let reply = self.inner.ping_peer(peer, &payload).await?;
        Ok(convert_ping_reply(reply))
    }

    /// Dials a trusted peer, sends one authenticated ping, and closes.
    pub async fn ping(
        &self,
        peer_id: String,
        direct_addrs: Vec<String>,
        payload: Vec<u8>,
    ) -> Result<PingResult, FfiError> {
        let address = build_direct_address(peer_id, direct_addrs)?;
        let reply = self.inner.ping(address, &payload).await?;
        Ok(convert_ping_reply(reply))
    }

    /// Closes the endpoint and accepts no further connections.
    pub async fn close(&self) {
        self.inner.close().await;
    }
}

/// Authenticated direct QUIC connection to a trusted peer.
#[derive(uniffi::Object)]
pub struct PeerConnection {
    inner: CorePeerConnection,
}

#[uniffi::export(async_runtime = "tokio")]
impl PeerConnection {
    /// The authenticated remote identity from the TLS handshake.
    pub fn remote_peer_id(&self) -> String {
        self.inner.remote_peer_id().to_string()
    }

    /// Whether all open paths are direct IP paths (no relay path).
    pub fn is_direct(&self) -> bool {
        self.inner.is_direct()
    }

    /// Sends one authenticated ping over this connection.
    pub async fn ping(&self, payload: Vec<u8>) -> Result<PingResult, FfiError> {
        let reply = self.inner.ping(&payload).await?;
        Ok(convert_ping_reply(reply))
    }

    /// Closes the QUIC connection.
    pub fn close(&self) {
        self.inner.close();
    }
}

async fn bind_node(
    secret_key: Option<Vec<u8>>,
    trusted_peers: Vec<String>,
    bind_addrs: Vec<String>,
    discovery: Option<CoreDhtDiscoveryConfig>,
) -> Result<Arc<P2pNode>, FfiError> {
    let secret_key = match secret_key {
        Some(bytes) => {
            if bytes.len() != 32 {
                return Err(FfiError::InvalidInput(
                    "secret key must be exactly 32 bytes".into(),
                ));
            }
            let mut key = [0u8; 32];
            key.copy_from_slice(&bytes);
            Some(key)
        }
        None => None,
    };
    let trusted_peers = trusted_peers
        .iter()
        .map(|peer| parse_peer_id(peer))
        .collect::<Result<Vec<_>, _>>()?;
    let bind_addrs = bind_addrs
        .iter()
        .map(|addr| parse_socket_addr(addr))
        .collect::<Result<Vec<_>, _>>()?;

    let config = NodeConfig {
        secret_key,
        trusted_peers,
        bind_addrs,
        trust_state: None,
        discovery,
    };
    let inner = CoreNode::bind(config).await?;
    Ok(Arc::new(P2pNode { inner }))
}

fn convert_discovery_config(
    config: DhtDiscoveryConfigInfo,
) -> Result<CoreDhtDiscoveryConfig, FfiError> {
    if config.max_record_age_secs == 0
        || config.resolve_timeout_secs == 0
        || config.republish_interval_secs == 0
    {
        return Err(FfiError::InvalidInput(
            "discovery durations must be greater than zero".into(),
        ));
    }
    if config.republish_interval_secs >= config.max_record_age_secs {
        return Err(FfiError::InvalidInput(
            "republish interval must be shorter than max record age".into(),
        ));
    }
    Ok(CoreDhtDiscoveryConfig {
        bootstrap_nodes: config.bootstrap_nodes,
        publish: config.publish,
        max_record_age: Duration::from_secs(config.max_record_age_secs),
        resolve_timeout: Duration::from_secs(config.resolve_timeout_secs),
        republish_interval: Duration::from_secs(config.republish_interval_secs),
    })
}

fn convert_direct_address(address: CoreDirectAddress) -> DirectEndpointAddress {
    DirectEndpointAddress {
        peer_id: address.peer_id.to_string(),
        socket_addrs: address
            .socket_addrs
            .iter()
            .map(ToString::to_string)
            .collect(),
    }
}

fn parse_peer_id(value: &str) -> Result<PeerId, FfiError> {
    PeerId::parse(value).map_err(FfiError::from)
}

fn parse_socket_addr(value: &str) -> Result<SocketAddr, FfiError> {
    value
        .parse::<SocketAddr>()
        .map_err(|err| FfiError::InvalidInput(format!("invalid socket address '{value}': {err}")))
}

fn build_direct_address(
    peer_id: String,
    direct_addrs: Vec<String>,
) -> Result<CoreDirectAddress, FfiError> {
    let peer_id = parse_peer_id(&peer_id)?;
    if direct_addrs.is_empty() {
        return Err(FfiError::InvalidInput(
            "at least one direct socket address is required".into(),
        ));
    }
    let socket_addrs = direct_addrs
        .iter()
        .map(|addr| parse_socket_addr(addr))
        .collect::<Result<Vec<_>, _>>()?;
    Ok(CoreDirectAddress::new(peer_id, socket_addrs))
}

fn convert_ping_reply(reply: CorePingReply) -> PingResult {
    PingResult {
        payload: reply.payload,
        round_trip_micros: u64::try_from(reply.round_trip.as_micros()).unwrap_or(u64::MAX),
    }
}

fn convert_trusted_device(device: CoreTrustedDevice) -> TrustedDeviceInfo {
    TrustedDeviceInfo {
        peer_id: device.peer_id.to_string(),
        paired_at_unix_secs: device.paired_at_unix_secs,
    }
}

fn convert_revoked_peer(peer: CoreRevokedPeer) -> RevokedPeerInfo {
    RevokedPeerInfo {
        peer_id: peer.peer_id.to_string(),
        revoked_at_unix_secs: peer.revoked_at_unix_secs,
    }
}

fn convert_trust_snapshot(snapshot: CoreTrustSnapshot) -> TrustSnapshotInfo {
    TrustSnapshotInfo {
        version: snapshot.version,
        trusted_devices: snapshot
            .trusted_devices
            .into_iter()
            .map(convert_trusted_device)
            .collect(),
        revoked_peers: snapshot
            .revoked_peers
            .into_iter()
            .map(convert_revoked_peer)
            .collect(),
        consumed_invitation_nonces: snapshot
            .consumed_invitation_nonces
            .iter()
            .map(|nonce| encode_hex(nonce))
            .collect(),
    }
}

fn build_trust_snapshot(snapshot: TrustSnapshotInfo) -> Result<CoreTrustSnapshot, FfiError> {
    let trusted_devices = snapshot
        .trusted_devices
        .iter()
        .map(|device| -> Result<CoreTrustedDevice, FfiError> {
            Ok(CoreTrustedDevice {
                peer_id: parse_peer_id(&device.peer_id)?,
                paired_at_unix_secs: device.paired_at_unix_secs,
            })
        })
        .collect::<Result<Vec<_>, FfiError>>()?;
    let revoked_peers = snapshot
        .revoked_peers
        .iter()
        .map(|peer| -> Result<CoreRevokedPeer, FfiError> {
            Ok(CoreRevokedPeer {
                peer_id: parse_peer_id(&peer.peer_id)?,
                revoked_at_unix_secs: peer.revoked_at_unix_secs,
            })
        })
        .collect::<Result<Vec<_>, FfiError>>()?;
    let consumed_invitation_nonces = snapshot
        .consumed_invitation_nonces
        .iter()
        .map(|nonce| parse_nonce_hex(nonce))
        .collect::<Result<Vec<_>, _>>()?;
    Ok(CoreTrustSnapshot {
        version: snapshot.version,
        trusted_devices,
        revoked_peers,
        consumed_invitation_nonces,
    })
}

fn encode_hex(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for byte in bytes {
        out.push(HEX[usize::from(byte >> 4)] as char);
        out.push(HEX[usize::from(byte & 0x0f)] as char);
    }
    out
}

fn parse_nonce_hex(value: &str) -> Result<[u8; 32], FfiError> {
    if value.len() != 64 {
        return Err(FfiError::InvalidInput(
            "invitation nonce must be 64 hex characters".into(),
        ));
    }
    let bytes = value.as_bytes();
    let mut nonce = [0u8; 32];
    for (index, chunk) in bytes.chunks_exact(2).enumerate() {
        let high = hex_nibble(chunk[0]).ok_or_else(|| {
            FfiError::InvalidInput("invitation nonce must contain only hex characters".into())
        })?;
        let low = hex_nibble(chunk[1]).ok_or_else(|| {
            FfiError::InvalidInput("invitation nonce must contain only hex characters".into())
        })?;
        nonce[index] = (high << 4) | low;
    }
    Ok(nonce)
}

fn hex_nibble(byte: u8) -> Option<u8> {
    match byte {
        b'0'..=b'9' => Some(byte - b'0'),
        b'a'..=b'f' => Some(byte - b'a' + 10),
        b'A'..=b'F' => Some(byte - b'A' + 10),
        _ => None,
    }
}
