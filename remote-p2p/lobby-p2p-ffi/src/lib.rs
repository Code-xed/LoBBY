use std::net::SocketAddr;
use std::sync::Arc;

use lobby_p2p_core::{
    DirectAddress as CoreDirectAddress, NodeConfig, P2pError, P2pNode as CoreNode,
    PeerConnection as CorePeerConnection, PeerId, PingReply as CorePingReply,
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
}

impl From<P2pError> for FfiError {
    fn from(error: P2pError) -> Self {
        match error {
            P2pError::InvalidPeerId(reason) | P2pError::InvalidAddress(reason) => {
                Self::InvalidInput(reason)
            }
            P2pError::UntrustedPeer(peer) => Self::UntrustedPeer(peer.to_string()),
            P2pError::IdentityMismatch { expected, actual } => {
                Self::IdentityMismatch(format!("expected {expected}, got {actual}"))
            }
            P2pError::Endpoint(reason)
            | P2pError::Connection(reason)
            | P2pError::Transport(reason) => Self::Network(reason),
            P2pError::Protocol(reason) => Self::Protocol(reason),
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
        };
        let inner = CoreNode::bind(config).await?;
        Ok(Arc::new(Self { inner }))
    }

    /// Hex-encoded Ed25519 endpoint identity of this node.
    pub fn peer_id(&self) -> String {
        self.inner.peer_id().to_string()
    }

    /// Returns the identity and direct socket addresses to share out of band.
    pub fn local_address(&self) -> DirectEndpointAddress {
        let address = self.inner.local_address();
        DirectEndpointAddress {
            peer_id: address.peer_id.to_string(),
            socket_addrs: address
                .socket_addrs
                .iter()
                .map(ToString::to_string)
                .collect(),
        }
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
        Ok(Arc::new(PeerConnection {
            inner: connection,
        }))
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
