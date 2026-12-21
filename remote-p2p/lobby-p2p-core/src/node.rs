use std::future::Future;
use std::net::SocketAddr;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use iroh::address_lookup::AddrFilter;
use iroh::endpoint::{
    presets, AfterHandshakeOutcome, BeforeConnectOutcome, Connection, EndpointHooks,
    PortmapperConfig,
};
use iroh::{Endpoint, EndpointAddr, RelayMode, SecretKey};
use tokio::task::JoinHandle;

use crate::error::{P2pError, Result};
use crate::peer::PeerId;
use crate::protocol::{self, ALPN, MAX_FRAME_LEN};
use crate::trust::TrustStore;

/// Configuration for a [`P2pNode`].
///
/// When `bind_addrs` is empty Iroh's default wildcard binds are used. Tests
/// and local-only deployments can pass loopback addresses to restrict the
/// endpoint to a specific interface. `secret_key` is 32 raw Ed25519 secret
/// key bytes; when omitted a fresh identity is generated.
#[derive(Debug, Clone, Default)]
pub struct NodeConfig {
    pub secret_key: Option<[u8; 32]>,
    pub trusted_peers: Vec<PeerId>,
    pub bind_addrs: Vec<SocketAddr>,
}

impl NodeConfig {
    pub fn with_secret_key(mut self, secret_key: [u8; 32]) -> Self {
        self.secret_key = Some(secret_key);
        self
    }

    pub fn with_trusted_peer(mut self, peer: PeerId) -> Self {
        self.trusted_peers.push(peer);
        self
    }

    pub fn with_bind_addr(mut self, addr: SocketAddr) -> Self {
        self.bind_addrs.push(addr);
        self
    }
}

/// A peer identity plus the direct UDP socket addresses to dial.
///
/// This first slice exchanges direct addresses out of band. Discovery (DHT,
/// peer exchange, and NAT traversal) is intentionally not part of this stage.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DirectAddress {
    pub peer_id: PeerId,
    pub socket_addrs: Vec<SocketAddr>,
}

impl DirectAddress {
    pub fn new(peer_id: PeerId, socket_addrs: Vec<SocketAddr>) -> Self {
        Self {
            peer_id,
            socket_addrs,
        }
    }

    fn to_endpoint_addr(&self) -> Result<EndpointAddr> {
        let mut addresses = self.socket_addrs.iter().copied();
        let first = addresses.next().ok_or_else(|| {
            P2pError::InvalidAddress("at least one direct socket address is required".into())
        })?;
        let mut endpoint_addr =
            EndpointAddr::new(self.peer_id.as_endpoint_id()).with_ip_addr(first);
        for addr in addresses {
            endpoint_addr = endpoint_addr.with_ip_addr(addr);
        }
        Ok(endpoint_addr)
    }
}

/// Result of an authenticated ping request.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PingReply {
    pub payload: Vec<u8>,
    pub round_trip: Duration,
}

#[derive(Debug, Clone)]
struct TrustHook {
    trust: TrustStore,
}

impl EndpointHooks for TrustHook {
    fn before_connect<'a>(
        &'a self,
        remote_addr: &'a EndpointAddr,
        alpn: &'a [u8],
    ) -> impl Future<Output = BeforeConnectOutcome> + Send + 'a {
        let peer = PeerId::from_endpoint_id(remote_addr.id);
        let outcome = if alpn == ALPN && self.trust.is_trusted(peer) {
            BeforeConnectOutcome::Accept
        } else {
            BeforeConnectOutcome::Reject
        };
        std::future::ready(outcome)
    }

    fn after_handshake<'a>(
        &'a self,
        conn: &'a Connection,
    ) -> impl Future<Output = AfterHandshakeOutcome> + Send + 'a {
        let peer = PeerId::from_endpoint_id(conn.remote_id());
        let outcome = if conn.alpn() == ALPN && self.trust.is_trusted(peer) {
            AfterHandshakeOutcome::Accept
        } else {
            AfterHandshakeOutcome::Reject {
                error_code: 1u32.into(),
                reason: b"peer is not trusted for lobby-p2p".to_vec(),
            }
        };
        std::future::ready(outcome)
    }
}

/// Direct-only Iroh/QUIC endpoint with an explicit trust allowlist.
///
/// Relay transports, address lookups, and port mapping are disabled when the
/// endpoint is built. Connections to peers that are not in the trust store
/// are rejected both before dialing and after the TLS handshake.
pub struct P2pNode {
    endpoint: Endpoint,
    trust: TrustStore,
    accept_task: Mutex<Option<JoinHandle<()>>>,
}

impl P2pNode {
    /// Binds a direct-only endpoint and starts accepting authenticated peers.
    pub async fn bind(config: NodeConfig) -> Result<Arc<Self>> {
        let trust = TrustStore::new(config.trusted_peers);
        let secret_key = config
            .secret_key
            .map(|bytes| SecretKey::from_bytes(&bytes))
            .unwrap_or_else(SecretKey::generate);

        let mut builder = Endpoint::builder(presets::Minimal)
            .secret_key(secret_key)
            .alpns(vec![ALPN.to_vec()])
            .relay_mode(RelayMode::Disabled)
            .clear_relay_transports()
            .clear_address_lookup()
            .addr_filter(AddrFilter::ip_only())
            .portmapper_config(PortmapperConfig::Disabled)
            .hooks(TrustHook {
                trust: trust.clone(),
            });

        if !config.bind_addrs.is_empty() {
            builder = builder.clear_ip_transports();
            for bind_addr in config.bind_addrs {
                builder = builder
                    .bind_addr(bind_addr)
                    .map_err(|err| P2pError::Endpoint(err.to_string()))?;
            }
        }

        let endpoint = builder
            .bind()
            .await
            .map_err(|err| P2pError::Endpoint(err.to_string()))?;

        let node = Arc::new(Self {
            endpoint,
            trust,
            accept_task: Mutex::new(None),
        });

        let accept_endpoint = node.endpoint.clone();
        let accept_trust = node.trust.clone();
        let accept_task = tokio::spawn(accept_loop(accept_endpoint, accept_trust));
        match node.accept_task.lock() {
            Ok(mut slot) => *slot = Some(accept_task),
            Err(_) => {
                accept_task.abort();
                return Err(P2pError::Endpoint("accept task mutex poisoned".into()));
            }
        }

        Ok(node)
    }

    /// Stable identity of this node.
    pub fn peer_id(&self) -> PeerId {
        PeerId::from_endpoint_id(self.endpoint.id())
    }

    /// Local direct addresses bound by the endpoint.
    ///
    /// Exchange this record with a peer out of band before calling
    /// [`P2pNode::connect`] or [`P2pNode::ping`].
    pub fn local_address(&self) -> DirectAddress {
        DirectAddress {
            peer_id: self.peer_id(),
            socket_addrs: self.endpoint.bound_sockets(),
        }
    }

    /// Adds a peer to the allowlist.
    pub fn trust_peer(&self, peer: PeerId) {
        self.trust.trust(peer);
    }

    /// Removes a peer from the allowlist.
    ///
    /// Existing connections stop serving requests immediately; new incoming
    /// and outgoing handshakes are rejected.
    pub fn revoke_peer(&self, peer: PeerId) {
        self.trust.revoke(peer);
    }

    /// Returns all currently trusted peer ids in sorted order.
    pub fn trusted_peers(&self) -> Vec<PeerId> {
        self.trust.list()
    }

    /// Returns whether a peer is currently trusted.
    pub fn is_trusted(&self, peer: PeerId) -> bool {
        self.trust.is_trusted(peer)
    }

    /// Establishes an authenticated direct QUIC connection to a trusted peer.
    pub async fn connect(&self, address: DirectAddress) -> Result<PeerConnection> {
        if !self.trust.is_trusted(address.peer_id) {
            return Err(P2pError::UntrustedPeer(address.peer_id));
        }
        let endpoint_addr = address.to_endpoint_addr()?;
        let connection = self
            .endpoint
            .connect(endpoint_addr, ALPN)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;

        let actual = PeerId::from_endpoint_id(connection.remote_id());
        if actual != address.peer_id {
            connection.close(1u32.into(), b"peer identity mismatch");
            return Err(P2pError::IdentityMismatch {
                expected: address.peer_id,
                actual,
            });
        }
        if !self.trust.is_trusted(actual) {
            connection.close(1u32.into(), b"peer not trusted");
            return Err(P2pError::UntrustedPeer(actual));
        }

        Ok(PeerConnection {
            connection,
            trust: self.trust.clone(),
        })
    }

    /// Dials a trusted peer, performs one authenticated ping, and closes.
    pub async fn ping(&self, address: DirectAddress, payload: &[u8]) -> Result<PingReply> {
        let connection = self.connect(address).await?;
        let reply = connection.ping(payload).await;
        connection.close();
        reply
    }

    /// Closes the endpoint and waits for the accept loop to stop.
    pub async fn close(&self) {
        self.endpoint.close().await;
        let handle = self
            .accept_task
            .lock()
            .ok()
            .and_then(|mut slot| slot.take());
        if let Some(handle) = handle {
            let _ = handle.await;
        }
    }
}

/// An authenticated QUIC connection to a trusted peer.
#[derive(Clone)]
pub struct PeerConnection {
    connection: Connection,
    trust: TrustStore,
}

impl PeerConnection {
    /// The authenticated remote identity from the TLS handshake.
    pub fn remote_peer_id(&self) -> PeerId {
        PeerId::from_endpoint_id(self.connection.remote_id())
    }

    /// Whether the connection currently has at least one path and every open
    /// path is a direct IP path (no relay path).
    pub fn is_direct(&self) -> bool {
        let paths = self.connection.paths();
        !paths.is_empty() && paths.iter().all(|path| !path.is_relay())
    }

    /// Sends a framed ping over a new bidirectional stream and waits for the
    /// matching pong.
    pub async fn ping(&self, payload: &[u8]) -> Result<PingReply> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }

        let request = protocol::encode_ping_request(payload)?;
        let started = Instant::now();
        let (mut send, mut recv) = self
            .connection
            .open_bi()
            .await
            .map_err(|err| P2pError::Transport(err.to_string()))?;
        send.write_all(&request)
            .await
            .map_err(|err| P2pError::Transport(err.to_string()))?;
        send.finish()
            .map_err(|err| P2pError::Transport(err.to_string()))?;

        let response_frame = recv
            .read_to_end(MAX_FRAME_LEN)
            .await
            .map_err(|err| P2pError::Transport(err.to_string()))?;
        let round_trip = started.elapsed();

        match protocol::decode_response(&response_frame)? {
            protocol::Response::Pong(response_payload) => Ok(PingReply {
                payload: response_payload,
                round_trip,
            }),
            protocol::Response::Error(message) => Err(P2pError::Protocol(message)),
        }
    }

    /// Closes the QUIC connection.
    pub fn close(&self) {
        self.connection.close(0u32.into(), b"closed by local peer");
    }
}

async fn accept_loop(endpoint: Endpoint, trust: TrustStore) {
    while let Some(incoming) = endpoint.accept().await {
        let Ok(accepting) = incoming.accept() else {
            continue;
        };
        let handler_trust = trust.clone();
        tokio::spawn(async move {
            let Ok(connection) = accepting.await else {
                return;
            };
            let remote = PeerId::from_endpoint_id(connection.remote_id());
            if !handler_trust.is_trusted(remote) {
                connection.close(1u32.into(), b"peer is not trusted");
                return;
            }
            handle_incoming_connection(connection, handler_trust).await;
        });
    }
}

async fn handle_incoming_connection(connection: Connection, trust: TrustStore) {
    let remote = PeerId::from_endpoint_id(connection.remote_id());
    loop {
        let (mut send, mut recv) = match connection.accept_bi().await {
            Ok(streams) => streams,
            Err(_) => break,
        };

        if !trust.is_trusted(remote) {
            let _ = send.finish();
            connection.close(1u32.into(), b"peer is not trusted");
            break;
        }

        let request_frame = match recv.read_to_end(MAX_FRAME_LEN).await {
            Ok(frame) => frame,
            Err(err) => {
                let response =
                    protocol::encode_error_response(&format!("failed to read request: {err}"));
                let _ = send.write_all(&response).await;
                let _ = send.finish();
                continue;
            }
        };

        let response = match protocol::decode_ping_request(&request_frame) {
            Ok(payload) => match protocol::encode_pong_response(payload) {
                Ok(frame) => frame,
                Err(err) => protocol::encode_error_response(&err.to_string()),
            },
            Err(err) => protocol::encode_error_response(&err.to_string()),
        };

        if send.write_all(&response).await.is_err() {
            break;
        }
        if send.finish().is_err() {
            break;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test(flavor = "multi_thread", worker_threads = 2)]
    async fn bound_endpoint_has_no_relay_addresses() {
        let node = P2pNode::bind(NodeConfig {
            bind_addrs: vec![SocketAddr::from(([127, 0, 0, 1], 0))],
            ..Default::default()
        })
        .await
        .expect("node binds");

        assert_eq!(node.endpoint.addr().relay_urls().count(), 0);
        assert_eq!(node.peer_id().to_bytes(), *node.endpoint.id().as_bytes());
        assert!(!node.local_address().socket_addrs.is_empty());

        node.close().await;
    }
}
