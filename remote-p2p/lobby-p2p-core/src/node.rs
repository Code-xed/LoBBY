use std::future::Future;
use std::net::SocketAddr;
use std::path::Path;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use iroh::address_lookup::AddrFilter;
use iroh::endpoint::{
    presets, AfterHandshakeOutcome, BeforeConnectOutcome, Connection, EndpointHooks,
    PortmapperConfig,
};
use iroh::{Endpoint, EndpointAddr, RelayMode, SecretKey};
use tokio::task::{JoinHandle, JoinSet};

use crate::connectivity::{
    self, ClassifiedAddress, ConnectivityAttempt, ConnectivityConfig, ConnectivityReport,
};
use crate::discovery::{self, DhtDiscovery, DhtDiscoveryConfig};
use crate::error::{P2pError, Result};
use crate::pairing::{self, Invitation};
use crate::peer::PeerId;
use crate::protocol::{
    self, BitfieldResponse, ChunkResponse, IncomingRequest, ManifestPageResponse, OfferAckResponse,
    OfferStatusAckResponse, OfferStatusCode, PairingResponse, PeerProfilePayload, ProfileResponse,
    UnpairAckResponse, ALPN, MAX_FRAME_LEN, MAX_MANIFEST_HASHES_PER_FRAME, PAIR_ALPN,
};
use crate::swarm::{self, SwarmDownloadReport};
use crate::transfer::{
    self, DownloadReport, FileManifest, ShareRegistry, TransferHandle, DEFAULT_CHUNK_SIZE,
};
use crate::trust::{unix_now_secs, RevokedPeer, TrustSnapshot, TrustStore, TrustedDevice};

/// Configuration for a [`P2pNode`].
///
/// When `bind_addrs` is empty Iroh's default wildcard binds are used. Tests
/// and local-only deployments can pass loopback addresses to restrict the
/// endpoint to a specific interface. `secret_key` is 32 raw Ed25519 secret
/// key bytes; when omitted a fresh identity is generated. A persisted
/// [`TrustSnapshot`] can be supplied through `trust_state` so identity,
/// trusted devices, revocations, and consumed invitations survive restarts.
///
/// Optional Mainline DHT discovery is enabled with `discovery`; when unset the
/// node performs no address lookup and publishes no addresses.
///
/// Direct-only NAT traversal behaviour is controlled by `connectivity`; relay
/// transports remain disabled regardless of these settings.
#[derive(Debug, Clone, Default)]
pub struct NodeConfig {
    pub secret_key: Option<[u8; 32]>,
    pub trusted_peers: Vec<PeerId>,
    pub bind_addrs: Vec<SocketAddr>,
    pub trust_state: Option<TrustSnapshot>,
    pub discovery: Option<DhtDiscoveryConfig>,
    pub connectivity: ConnectivityConfig,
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

    pub fn with_trust_state(mut self, trust_state: TrustSnapshot) -> Self {
        self.trust_state = Some(trust_state);
        self
    }

    /// Enables optional Mainline DHT signed direct-address discovery.
    pub fn with_dht_discovery(mut self, discovery: DhtDiscoveryConfig) -> Self {
        self.discovery = Some(discovery);
        self
    }

    /// Configures direct-only NAT traversal (candidate retries and optional
    /// router port mapping). Relay transports remain disabled.
    pub fn with_connectivity(mut self, connectivity: ConnectivityConfig) -> Self {
        self.connectivity = connectivity;
        self
    }
}

/// A peer identity plus the direct UDP socket addresses to dial.
///
/// Direct addresses are exchanged out of band via pairing invitations, or
/// resolved from signed Mainline DHT announcements when DHT discovery is
/// enabled. Relay addresses are never accepted or published.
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
}

fn build_endpoint_addr(peer_id: PeerId, socket_addrs: &[SocketAddr]) -> Result<EndpointAddr> {
    let mut addresses = socket_addrs.iter().copied();
    let first = addresses.next().ok_or_else(|| {
        P2pError::InvalidAddress("at least one direct socket address is required".into())
    })?;
    let mut endpoint_addr = EndpointAddr::new(peer_id.as_endpoint_id()).with_ip_addr(first);
    for addr in addresses {
        endpoint_addr = endpoint_addr.with_ip_addr(addr);
    }
    Ok(endpoint_addr)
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

impl TrustHook {
    fn allows(&self, alpn: &[u8], peer: PeerId) -> bool {
        alpn == PAIR_ALPN || (alpn == ALPN && self.trust.is_trusted(peer))
    }
}

impl EndpointHooks for TrustHook {
    fn before_connect<'a>(
        &'a self,
        remote_addr: &'a EndpointAddr,
        alpn: &'a [u8],
    ) -> impl Future<Output = BeforeConnectOutcome> + Send + 'a {
        let peer = PeerId::from_endpoint_id(remote_addr.id);
        let outcome = if self.allows(alpn, peer) {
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
        let outcome = if self.allows(conn.alpn(), peer) {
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
/// Relay transports and port mapping are always disabled. Address lookups are
/// disabled unless optional trust-gated Mainline DHT discovery is configured;
/// there is no relay/circuit fallback. Connections to peers that are not in
/// the trust store are rejected both before dialing and after the TLS
/// handshake, except for the dedicated pairing ALPN which requires a valid
/// signed invitation.
const MAX_PENDING_OFFERS: usize = 64;
const MAX_OFFER_STATUS_UPDATES: usize = 128;

/// Lifecycle update sent by the receiver back to the sender of an offer.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OfferStatus {
    Accepted,
    Declined,
    Completed,
    Cancelled,
}

impl OfferStatus {
    fn to_code(self) -> OfferStatusCode {
        match self {
            Self::Accepted => OfferStatusCode::Accepted,
            Self::Declined => OfferStatusCode::Declined,
            Self::Completed => OfferStatusCode::Completed,
            Self::Cancelled => OfferStatusCode::Cancelled,
        }
    }

    fn from_code(code: OfferStatusCode) -> Self {
        match code {
            OfferStatusCode::Accepted => Self::Accepted,
            OfferStatusCode::Declined => Self::Declined,
            OfferStatusCode::Completed => Self::Completed,
            OfferStatusCode::Cancelled => Self::Cancelled,
        }
    }
}

/// Queued offer status notification received from a trusted peer.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct OfferStatusUpdate {
    pub peer: PeerId,
    pub root_hash: [u8; 32],
    pub status: OfferStatus,
}

/// Display metadata exchanged between mutually trusted peers over QUIC.
#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub struct PeerProfile {
    pub display_name: String,
    pub avatar_id: String,
    pub avatar_color_id: String,
    pub platform: String,
}

/// Pending incoming file transfer offer sent by an already-trusted peer.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct IncomingTransferOffer {
    pub sender: PeerId,
    pub root_hash: [u8; 32],
    pub file_name: String,
    pub file_size: u64,
    pub chunk_size: u32,
    pub chunk_count: u32,
}

pub struct P2pNode {
    identity: SecretKey,
    endpoint: Endpoint,
    trust: TrustStore,
    discovery: Option<DhtDiscovery>,
    connectivity: ConnectivityConfig,
    shares: ShareRegistry,
    local_profile: Arc<Mutex<PeerProfile>>,
    pending_offers: Arc<Mutex<Vec<IncomingTransferOffer>>>,
    offer_status_updates: Arc<Mutex<Vec<OfferStatusUpdate>>>,
    revoked_by_peer: Arc<Mutex<Vec<PeerId>>>,
    accept_task: Mutex<Option<JoinHandle<()>>>,
}

impl P2pNode {
    /// Binds a direct-only endpoint and starts accepting authenticated peers.
    pub async fn bind(config: NodeConfig) -> Result<Arc<Self>> {
        let NodeConfig {
            secret_key,
            trusted_peers,
            bind_addrs,
            trust_state,
            discovery: discovery_config,
            connectivity,
        } = config;
        connectivity.validate()?;
        let trust = TrustStore::new(trusted_peers, trust_state)?;
        let secret_key = secret_key
            .map(|bytes| SecretKey::from_bytes(&bytes))
            .unwrap_or_else(SecretKey::generate);
        let identity = secret_key.clone();

        let portmapper = if connectivity.enable_portmapper {
            PortmapperConfig::default()
        } else {
            PortmapperConfig::Disabled
        };

        let mut builder = Endpoint::builder(presets::Minimal)
            .secret_key(secret_key)
            .alpns(vec![ALPN.to_vec(), PAIR_ALPN.to_vec()])
            .relay_mode(RelayMode::Disabled)
            .clear_relay_transports()
            .clear_address_lookup()
            .addr_filter(AddrFilter::ip_only())
            .portmapper_config(portmapper)
            .hooks(TrustHook {
                trust: trust.clone(),
            });

        let discovery = match discovery_config {
            Some(config) => {
                let dht = discovery::build_dht(&config)?;
                let service = DhtDiscovery::new(dht, &config, identity.clone(), trust.clone());
                builder = builder.address_lookup(service.clone());
                Some(service)
            }
            None => None,
        };

        if !bind_addrs.is_empty() {
            builder = builder.clear_ip_transports();
            for bind_addr in bind_addrs {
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
            identity,
            endpoint,
            trust,
            discovery,
            connectivity,
            shares: ShareRegistry::new(),
            local_profile: Arc::new(Mutex::new(PeerProfile::default())),
            pending_offers: Arc::new(Mutex::new(Vec::new())),
            offer_status_updates: Arc::new(Mutex::new(Vec::new())),
            revoked_by_peer: Arc::new(Mutex::new(Vec::new())),
            accept_task: Mutex::new(None),
        });

        let accept_endpoint = node.endpoint.clone();
        let accept_trust = node.trust.clone();
        let accept_identity = node.identity.clone();
        let accept_shares = node.shares.clone();
        let accept_profile = node.local_profile.clone();
        let accept_offers = node.pending_offers.clone();
        let accept_statuses = node.offer_status_updates.clone();
        let accept_unpairs = node.revoked_by_peer.clone();
        let accept_task = tokio::spawn(accept_loop(
            accept_endpoint,
            accept_trust,
            accept_identity,
            accept_shares,
            accept_profile,
            accept_offers,
            accept_statuses,
            accept_unpairs,
        ));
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

    /// Exports the 32-byte Ed25519 secret key for secure persistence.
    ///
    /// Callers must store these bytes in platform-protected storage. Passing
    /// them back via [`NodeConfig::with_secret_key`] preserves this device's
    /// [`PeerId`] across restarts.
    pub fn export_secret_key(&self) -> [u8; 32] {
        self.identity.to_bytes()
    }

    /// Local direct addresses bound by the endpoint.
    ///
    /// Returns ordered, routable direct candidate addresses when available,
    /// falling back to raw bound sockets so callers can still inspect the port.
    pub fn local_address(&self) -> DirectAddress {
        let advertised = self.advertised_socket_addrs();
        let socket_addrs = if advertised.is_empty() {
            self.endpoint.bound_sockets()
        } else {
            advertised
        };
        DirectAddress {
            peer_id: self.peer_id(),
            socket_addrs,
        }
    }

    fn advertised_socket_addrs(&self) -> Vec<SocketAddr> {
        let mut addrs = self.endpoint.bound_sockets();
        addrs.extend(self.endpoint.addr().ip_addrs().copied());
        connectivity::order_direct_candidates(&addrs)
            .into_iter()
            .map(|candidate| candidate.socket_addr)
            .collect()
    }

    /// Direct candidate addresses classified and ordered by reachability.
    ///
    /// Combines locally bound sockets and any external direct IP discovered
    /// via optional router port mapping. Relay URLs are never included.
    pub fn candidate_addresses(&self) -> Vec<ClassifiedAddress> {
        let mut addrs = self.endpoint.bound_sockets();
        addrs.extend(self.endpoint.addr().ip_addrs().copied());
        connectivity::order_direct_candidates(&addrs)
    }

    /// Creates a signed, single-use pairing invitation valid for 10 minutes.
    pub fn create_invitation(&self) -> Result<String> {
        self.create_invitation_with_ttl(pairing::DEFAULT_INVITATION_TTL)
    }

    /// Creates a signed, single-use pairing invitation valid for `ttl`.
    pub fn create_invitation_with_ttl(&self, ttl: Duration) -> Result<String> {
        Invitation::create(&self.identity, self.advertised_socket_addrs(), ttl)
    }

    /// Creates a signed invitation combining caller-supplied interface
    /// addresses (e.g. Android Wi-Fi/IPv6 IPs) with this node's candidates.
    /// Unspecified, multicast, and port-0 addresses are always filtered out.
    pub fn create_invitation_with_addrs(
        &self,
        mut socket_addrs: Vec<SocketAddr>,
        ttl: Duration,
    ) -> Result<String> {
        socket_addrs.extend(self.advertised_socket_addrs());
        Invitation::create(&self.identity, socket_addrs, ttl)
    }

    /// Pairs with the device that signed `token` over an authenticated direct
    /// QUIC connection.
    ///
    /// On success both devices trust each other: the inviter records this
    /// device when it consumes the invitation, and this device records the
    /// inviter after verifying the signed acceptance response.
    pub async fn accept_invitation(&self, token: &str) -> Result<TrustedDevice> {
        let invitation = Invitation::parse(token)?;
        if invitation.inviter == self.peer_id() {
            return Err(P2pError::InvalidInvitation(
                "cannot accept an invitation from this device".into(),
            ));
        }
        let now = unix_now_secs();
        if invitation.is_expired(now) {
            return Err(P2pError::InvitationExpired);
        }

        let connection = self
            .dial(invitation.inviter, &invitation.socket_addrs, PAIR_ALPN)
            .await?;
        let result = self
            .complete_invitation(&connection, token, &invitation)
            .await;
        connection.close(0u32.into(), b"pairing complete");
        result
    }

    /// Adds a local file to this node's explicit share allowlist and returns
    /// its signed BLAKE3 manifest.
    pub fn share_file(&self, path: &Path) -> Result<FileManifest> {
        let manifest = FileManifest::sign_file(&self.identity, path, DEFAULT_CHUNK_SIZE)?;
        self.shares.add(path.to_path_buf(), manifest.clone())?;
        Ok(manifest)
    }

    /// Removes a file from the explicit share allowlist.
    pub fn unshare_file(&self, root_hash: [u8; 32]) -> bool {
        self.shares.remove(&root_hash)
    }

    /// Lists all manifests currently shared by this node.
    pub fn shared_files(&self) -> Vec<FileManifest> {
        self.shares.list()
    }

    /// Drains all pending incoming transfer offers sent by trusted peers.
    pub fn take_pending_offers(&self) -> Vec<IncomingTransferOffer> {
        let Ok(mut queue) = self.pending_offers.lock() else {
            return Vec::new();
        };
        std::mem::take(&mut *queue)
    }

    /// Updates the display metadata returned to trusted peers on profile requests.
    pub fn set_local_profile(&self, profile: PeerProfile) {
        if let Ok(mut slot) = self.local_profile.lock() {
            *slot = profile;
        }
    }

    /// Drains offer status updates (Accepted / Declined / Completed / Cancelled)
    /// sent back by receivers.
    pub fn take_offer_status_updates(&self) -> Vec<OfferStatusUpdate> {
        let Ok(mut queue) = self.offer_status_updates.lock() else {
            return Vec::new();
        };
        std::mem::take(&mut *queue)
    }

    /// Drains peer IDs that remotely revoked their pairing with this device.
    pub fn take_remote_unpairs(&self) -> Vec<PeerId> {
        let Ok(mut queue) = self.revoked_by_peer.lock() else {
            return Vec::new();
        };
        std::mem::take(&mut *queue)
    }

    /// Downloads and verifies a signed manifest across multiple trusted direct
    /// peers using rarest-first scheduling and per-chunk BLAKE3 verification.
    ///
    /// When `seed_after_download` is `true`, the finalized file is registered
    /// in this node's explicit share allowlist so other trusted peers can
    /// fetch it immediately.
    pub async fn download_from_swarm(
        &self,
        manifest: &FileManifest,
        output_path: &Path,
        sources: &[PeerConnection],
        seed_after_download: bool,
    ) -> Result<SwarmDownloadReport> {
        manifest.verify()?;
        if sources.is_empty() {
            return Err(P2pError::Swarm(
                "at least one swarm peer connection is required".into(),
            ));
        }

        let part_path = transfer::partial_file_path(output_path);
        let state_path = transfer::partial_state_path(output_path);
        let mut completed = transfer::load_partial_bitmap(&state_path, &part_path, manifest);
        let mut part_file = transfer::prepare_partial_file(&part_path, manifest.file_size)?;
        let total_chunks = manifest.chunk_count();
        let resumed_chunks = completed.iter().filter(|done| **done).count();

        let mut usable_sources = Vec::new();
        let mut peer_bitmaps = Vec::new();
        for source in sources {
            let peer_id = source.remote_peer_id();
            if !self.trust.is_trusted(peer_id) || !source.is_direct() {
                continue;
            }
            if let Ok(bitmap) = source.fetch_bitfield(manifest.root_hash).await {
                if bitmap.len() == total_chunks {
                    usable_sources.push(source);
                    peer_bitmaps.push(bitmap);
                }
            }
        }

        let plan = swarm::select_rarest_first(&completed, &peer_bitmaps);
        let mut peer_counts = vec![0usize; usable_sources.len()];
        let mut downloaded_chunks = 0usize;

        for item in plan {
            let chunk_index = u32::try_from(item.chunk_index)
                .map_err(|_| P2pError::Transfer("chunk index overflow".into()))?;
            let mut fetched = false;
            let mut last_error = String::from("no peer could serve chunk");
            for peer_idx in item.peer_order {
                let source = usable_sources[peer_idx];
                if !self.trust.is_trusted(source.remote_peer_id()) {
                    last_error = "peer is no longer trusted".into();
                    continue;
                }
                match source.fetch_chunk(manifest.root_hash, chunk_index).await {
                    Ok(data) => match transfer::verify_chunk_data(manifest, chunk_index, &data) {
                        Ok(offset) => {
                            transfer::write_verified_chunk(&mut part_file, offset, &data)?;
                            completed[item.chunk_index] = true;
                            peer_counts[peer_idx] += 1;
                            downloaded_chunks += 1;
                            transfer::save_partial_bitmap(
                                &state_path,
                                &manifest.root_hash,
                                &completed,
                            )?;
                            fetched = true;
                            break;
                        }
                        Err(err) => last_error = err.to_string(),
                    },
                    Err(err) => last_error = err.to_string(),
                }
            }
            if !fetched {
                return Err(P2pError::Swarm(format!(
                    "failed to fetch verified chunk {chunk_index} from swarm: {last_error}"
                )));
            }
        }

        if completed.iter().any(|done| !*done) {
            return Err(P2pError::Swarm(
                "not all chunks are available from connected swarm peers".into(),
            ));
        }

        part_file
            .sync_data()
            .map_err(|err| P2pError::Transfer(format!("failed to flush partial file: {err}")))?;
        drop(part_file);

        transfer::verify_and_finalize_file(&part_path, &state_path, output_path, manifest)?;

        if seed_after_download {
            self.shares
                .add(output_path.to_path_buf(), manifest.clone())?;
        }

        let per_peer_chunks = usable_sources
            .iter()
            .zip(peer_counts)
            .filter(|(_, count)| *count > 0)
            .map(|(source, count)| (source.remote_peer_id(), count))
            .collect();

        Ok(SwarmDownloadReport {
            output_path: output_path.to_path_buf(),
            root_hash: manifest.root_hash,
            file_size: manifest.file_size,
            total_chunks,
            resumed_chunks,
            downloaded_chunks,
            per_peer_chunks,
            seeded: seed_after_download,
        })
    }

    /// Adds a peer to the allowlist and clears any revocation record.
    pub fn trust_peer(&self, peer: PeerId) {
        self.trust.trust(peer);
    }

    /// Removes a peer from the allowlist and records its revocation.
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

    /// Returns trusted devices with their pairing timestamps.
    pub fn trusted_devices(&self) -> Vec<TrustedDevice> {
        self.trust.trusted_devices()
    }

    /// Returns revoked devices with their revocation timestamps.
    pub fn revoked_peers(&self) -> Vec<RevokedPeer> {
        self.trust.revoked_peers()
    }

    /// Returns whether a peer is currently trusted.
    pub fn is_trusted(&self, peer: PeerId) -> bool {
        self.trust.is_trusted(peer)
    }

    /// Exports the complete trust registry for persistence.
    pub fn export_trust_snapshot(&self) -> Result<TrustSnapshot> {
        self.trust.export_snapshot()
    }

    /// Replaces the trust registry from a persisted snapshot.
    pub fn import_trust_snapshot(&self, snapshot: TrustSnapshot) -> Result<()> {
        self.trust.import_snapshot(snapshot)
    }

    /// Establishes an authenticated direct QUIC connection to a trusted peer.
    pub async fn connect(&self, address: DirectAddress) -> Result<PeerConnection> {
        if !self.trust.is_trusted(address.peer_id) {
            return Err(P2pError::UntrustedPeer(address.peer_id));
        }
        let connection = self
            .dial(address.peer_id, &address.socket_addrs, ALPN)
            .await?;
        if !self.trust.is_trusted(address.peer_id) {
            connection.close(1u32.into(), b"peer not trusted");
            return Err(P2pError::UntrustedPeer(address.peer_id));
        }

        Ok(PeerConnection {
            connection,
            trust: self.trust.clone(),
        })
    }

    /// Establishes a direct-only connection using prioritized candidate probes
    /// and bounded simultaneous-open hole-punching rounds.
    ///
    /// Never uses relay, TURN, or circuit fallbacks. Returns a structured
    /// [`ConnectivityReport`] on success, or [`P2pError::NoDirectRoute`] when
    /// all direct candidates and rounds are exhausted.
    pub async fn connect_with_report(
        &self,
        address: DirectAddress,
    ) -> Result<(PeerConnection, ConnectivityReport)> {
        let peer_id = address.peer_id;
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }
        let candidates = connectivity::order_direct_candidates(&address.socket_addrs);
        if candidates.is_empty() {
            return Err(P2pError::InvalidAddress(
                "at least one usable direct socket address is required".into(),
            ));
        }

        let deadline = Instant::now() + self.connectivity.total_timeout;
        let mut attempts = Vec::new();
        let mut last_error = String::from("no candidate responded");

        for round in 1..=self.connectivity.hole_punch_attempts {
            if !self.trust.is_trusted(peer_id) {
                return Err(P2pError::UntrustedPeer(peer_id));
            }
            let remaining = deadline.saturating_duration_since(Instant::now());
            if remaining.is_zero() {
                break;
            }
            let per_attempt = self.connectivity.attempt_timeout.min(remaining);
            let mut probes = JoinSet::new();
            for candidate in &candidates {
                let endpoint = self.endpoint.clone();
                let addr = candidate.socket_addr;
                let class = candidate.class;
                let trust = self.trust.clone();
                probes.spawn(async move {
                    let started = Instant::now();
                    let endpoint_addr =
                        EndpointAddr::new(peer_id.as_endpoint_id()).with_ip_addr(addr);
                    let dial =
                        tokio::time::timeout(per_attempt, endpoint.connect(endpoint_addr, ALPN))
                            .await;
                    let outcome = match dial {
                        Ok(Ok(connection)) => {
                            let actual = PeerId::from_endpoint_id(connection.remote_id());
                            if actual != peer_id {
                                connection.close(1u32.into(), b"peer identity mismatch");
                                Err(format!(
                                    "identity mismatch: expected {peer_id}, got {actual}"
                                ))
                            } else if !trust.is_trusted(peer_id) {
                                connection.close(1u32.into(), b"peer not trusted");
                                Err("peer is not trusted".to_string())
                            } else {
                                let wrapped = PeerConnection { connection, trust };
                                if wrapped.is_direct() {
                                    Ok(wrapped)
                                } else {
                                    wrapped.close();
                                    Err("non-direct path rejected by direct-only policy".into())
                                }
                            }
                        }
                        Ok(Err(err)) => Err(err.to_string()),
                        Err(_) => Err("direct candidate attempt timed out".into()),
                    };
                    (addr, class, started.elapsed(), outcome)
                });
            }

            while let Some(joined) = probes.join_next().await {
                let Ok((addr, class, duration, outcome)) = joined else {
                    continue;
                };
                match outcome {
                    Ok(connection) => {
                        probes.abort_all();
                        if !self.trust.is_trusted(peer_id) {
                            connection.close();
                            return Err(P2pError::UntrustedPeer(peer_id));
                        }
                        let selected_addr = connection.selected_direct_addr().unwrap_or(addr);
                        let selected_class =
                            connectivity::classify_direct_addr(selected_addr).unwrap_or(class);
                        attempts.push(ConnectivityAttempt {
                            addr: selected_addr,
                            class: selected_class,
                            round,
                            succeeded: true,
                            duration,
                            error: None,
                        });
                        return Ok((
                            connection,
                            ConnectivityReport {
                                selected_addr,
                                selected_class,
                                rounds_attempted: round,
                                attempts,
                            },
                        ));
                    }
                    Err(reason) => {
                        last_error = reason.clone();
                        attempts.push(ConnectivityAttempt {
                            addr,
                            class,
                            round,
                            succeeded: false,
                            duration,
                            error: Some(reason),
                        });
                    }
                }
            }

            if round < self.connectivity.hole_punch_attempts {
                let remaining = deadline.saturating_duration_since(Instant::now());
                if remaining.is_zero() {
                    break;
                }
                let pause = self.connectivity.hole_punch_interval.min(remaining);
                if !pause.is_zero() {
                    tokio::time::sleep(pause).await;
                }
            }
        }

        Err(P2pError::NoDirectRoute(format!(
            "exhausted {} direct attempt(s) for {peer_id}: {last_error}",
            attempts.len()
        )))
    }

    /// Resolves a trusted peer through Mainline DHT discovery and establishes
    /// a direct-only connection with traversal diagnostics.
    pub async fn connect_peer_with_report(
        &self,
        peer_id: PeerId,
    ) -> Result<(PeerConnection, ConnectivityReport)> {
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }
        let address = self.resolve_peer(peer_id).await?;
        self.connect_with_report(address).await
    }

    /// Resolves a trusted peer's current direct addresses from Mainline DHT
    /// discovery.
    ///
    /// Untrusted peers are rejected before any DHT lookup is started.
    /// Announcements must be signed, fresh, contain only direct IP addresses,
    /// and match the requested peer identity; otherwise resolution fails
    /// closed. Discovery is disabled unless configured on [`NodeConfig`].
    pub async fn resolve_peer(&self, peer_id: PeerId) -> Result<DirectAddress> {
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }
        let discovery = self.discovery.as_ref().ok_or(P2pError::DiscoveryDisabled)?;
        let address = discovery.resolve_direct(peer_id).await?;
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }
        Ok(address)
    }

    /// Resolves a trusted peer through Mainline DHT discovery and establishes
    /// an authenticated direct QUIC connection.
    pub async fn connect_peer(&self, peer_id: PeerId) -> Result<PeerConnection> {
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }
        let address = self.resolve_peer(peer_id).await?;
        self.connect(address).await
    }

    /// Resolves a trusted peer through Mainline DHT discovery, performs one
    /// authenticated ping, and closes the connection.
    pub async fn ping_peer(&self, peer_id: PeerId, payload: &[u8]) -> Result<PingReply> {
        let connection = self.connect_peer(peer_id).await?;
        let reply = connection.ping(payload).await;
        connection.close();
        reply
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

    async fn dial(
        &self,
        peer_id: PeerId,
        socket_addrs: &[SocketAddr],
        alpn: &[u8],
    ) -> Result<Connection> {
        let endpoint_addr = build_endpoint_addr(peer_id, socket_addrs)?;
        let connection = self
            .endpoint
            .connect(endpoint_addr, alpn)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;

        let actual = PeerId::from_endpoint_id(connection.remote_id());
        if actual != peer_id {
            connection.close(1u32.into(), b"peer identity mismatch");
            return Err(P2pError::IdentityMismatch {
                expected: peer_id,
                actual,
            });
        }
        Ok(connection)
    }

    async fn complete_invitation(
        &self,
        connection: &Connection,
        token: &str,
        invitation: &Invitation,
    ) -> Result<TrustedDevice> {
        let request = protocol::encode_pair_request(token)?;
        let (mut send, mut recv) = connection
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
        match protocol::decode_pair_response(&response_frame)? {
            PairingResponse::Accepted(payload) => {
                let acceptance = pairing::verify_acceptance(&payload)?;
                if acceptance.inviter != invitation.inviter {
                    return Err(P2pError::IdentityMismatch {
                        expected: invitation.inviter,
                        actual: acceptance.inviter,
                    });
                }
                if acceptance.joiner != self.peer_id() {
                    return Err(P2pError::PairingRejected(
                        "pairing acceptance names a different device".into(),
                    ));
                }
                if acceptance.invitation_nonce != invitation.nonce {
                    return Err(P2pError::PairingRejected(
                        "pairing acceptance does not match the invitation".into(),
                    ));
                }
                self.trust
                    .mark_trusted(invitation.inviter, acceptance.paired_at_unix_secs)?;
                Ok(TrustedDevice {
                    peer_id: invitation.inviter,
                    paired_at_unix_secs: acceptance.paired_at_unix_secs,
                })
            }
            PairingResponse::Error(message) => Err(P2pError::PairingRejected(message)),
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

    fn selected_direct_addr(&self) -> Option<SocketAddr> {
        let paths = self.connection.paths();
        paths
            .iter()
            .find(|path| path.is_selected() && path.is_ip())
            .or_else(|| paths.iter().find(|path| path.is_ip()))
            .and_then(|path| match path.remote_addr() {
                iroh::TransportAddr::Ip(addr) => Some(*addr),
                _ => None,
            })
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

    /// Requests the chunk availability bitmap for a shared file.
    pub async fn fetch_bitfield(&self, root_hash: [u8; 32]) -> Result<Vec<bool>> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }

        let request = protocol::encode_bitfield_request(&root_hash)?;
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
        match protocol::decode_bitfield_response(&response_frame)? {
            BitfieldResponse::Bitfield {
                root_hash: got_hash,
                chunk_count,
                bitmap,
            } => {
                if got_hash != root_hash {
                    return Err(P2pError::Integrity(
                        "peer returned a mismatched bitfield root hash".into(),
                    ));
                }
                swarm::decode_bitmap(chunk_count as usize, &bitmap)
            }
            BitfieldResponse::Error(message) => Err(P2pError::Transfer(message)),
        }
    }

    /// Fetches a single raw chunk of an explicitly shared file over this
    /// authenticated direct connection.
    pub async fn fetch_chunk(&self, root_hash: [u8; 32], chunk_index: u32) -> Result<Vec<u8>> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }

        let request = protocol::encode_chunk_request(&root_hash, chunk_index)?;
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
        match protocol::decode_chunk_response(&response_frame)? {
            ChunkResponse::Chunk {
                root_hash: got_hash,
                chunk_index: got_index,
                data,
            } => {
                if got_hash != root_hash || got_index != chunk_index {
                    return Err(P2pError::Integrity(
                        "peer returned a mismatched chunk header".into(),
                    ));
                }
                Ok(data)
            }
            ChunkResponse::Error(message) => Err(P2pError::Transfer(message)),
        }
    }

    /// Downloads and verifies a signed single-source file manifest, resuming
    /// from any verified chunks recorded in the sibling `.lobby-state` file.
    pub async fn download_file(
        &self,
        manifest: &FileManifest,
        output_path: &Path,
    ) -> Result<DownloadReport> {
        self.download_file_with_handle(manifest, output_path, None)
            .await
    }

    /// Downloads and verifies a signed single-source file manifest with an
    /// optional [`TransferHandle`] for live progress, pause/resume, and cancel.
    pub async fn download_file_with_handle(
        &self,
        manifest: &FileManifest,
        output_path: &Path,
        handle: Option<&TransferHandle>,
    ) -> Result<DownloadReport> {
        manifest.verify()?;
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        if remote != manifest.owner {
            return Err(P2pError::IdentityMismatch {
                expected: manifest.owner,
                actual: remote,
            });
        }

        let part_path = transfer::partial_file_path(output_path);
        let state_path = transfer::partial_state_path(output_path);
        let mut completed = transfer::load_partial_bitmap(&state_path, &part_path, manifest);
        let mut part_file = transfer::prepare_partial_file(&part_path, manifest.file_size)?;
        let total_chunks = manifest.chunk_count();
        let resumed_chunks = completed.iter().filter(|done| **done).count();
        let chunk_size = u64::from(manifest.chunk_size);
        let resumed_bytes: u64 = completed
            .iter()
            .enumerate()
            .filter(|(_, done)| **done)
            .map(|(idx, _)| {
                let start = (idx as u64).saturating_mul(chunk_size);
                manifest.file_size.saturating_sub(start).min(chunk_size)
            })
            .sum();
        if let Some(control) = handle {
            control.init_totals(
                manifest.file_size,
                total_chunks as u64,
                resumed_chunks as u64,
                resumed_bytes,
            );
        }
        let mut downloaded_chunks = 0usize;

        for index in 0..completed.len() {
            if completed[index] {
                continue;
            }
            if let Some(control) = handle {
                while control.is_paused() {
                    if control.is_cancelled() {
                        return Err(P2pError::Transfer("transfer cancelled".into()));
                    }
                    tokio::time::sleep(Duration::from_millis(120)).await;
                }
                if control.is_cancelled() {
                    return Err(P2pError::Transfer("transfer cancelled".into()));
                }
            }
            let chunk_index = u32::try_from(index)
                .map_err(|_| P2pError::Transfer("chunk index overflow".into()))?;
            let data = self.fetch_chunk(manifest.root_hash, chunk_index).await?;
            let offset = transfer::verify_chunk_data(manifest, chunk_index, &data)?;
            transfer::write_verified_chunk(&mut part_file, offset, &data)?;
            completed[index] = true;
            downloaded_chunks += 1;
            if let Some(control) = handle {
                control.record_chunk(data.len() as u64);
            }
            transfer::save_partial_bitmap(&state_path, &manifest.root_hash, &completed)?;
        }
        part_file
            .sync_data()
            .map_err(|err| P2pError::Transfer(format!("failed to flush partial file: {err}")))?;
        drop(part_file);

        transfer::verify_and_finalize_file(&part_path, &state_path, output_path, manifest)?;
        Ok(DownloadReport {
            output_path: output_path.to_path_buf(),
            root_hash: manifest.root_hash,
            file_size: manifest.file_size,
            total_chunks,
            resumed_chunks,
            downloaded_chunks,
        })
    }

    /// Pushes a lightweight transfer offer to this trusted peer so the remote
    /// device can show an Accept/Decline popup without pasting a manifest URL.
    pub async fn send_transfer_offer(&self, manifest: &FileManifest) -> Result<()> {
        manifest.verify()?;
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        let chunk_count = u32::try_from(manifest.chunk_count())
            .map_err(|_| P2pError::Transfer("chunk count overflow".into()))?;
        let request = protocol::encode_transfer_offer(
            &manifest.root_hash,
            manifest.file_size,
            manifest.chunk_size,
            chunk_count,
            &manifest.file_name,
        )?;
        let (mut send, mut recv) = self
            .connection
            .open_bi()
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.write_all(&request)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.finish()
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        let response_frame = recv
            .read_to_end(MAX_FRAME_LEN)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        match protocol::decode_transfer_offer_ack(&response_frame)? {
            OfferAckResponse::Accepted => Ok(()),
            OfferAckResponse::Error(message) => Err(P2pError::Transfer(message)),
        }
    }

    /// Downloads and signature-verifies the full manifest for an accepted
    /// incoming offer, paging inside the bounded `64 KiB` frame ceiling.
    pub async fn fetch_manifest(&self, offer: &IncomingTransferOffer) -> Result<FileManifest> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        if remote != offer.sender {
            return Err(P2pError::IdentityMismatch {
                expected: offer.sender,
                actual: remote,
            });
        }
        let total = offer.chunk_count;
        let mut hashes = Vec::with_capacity(total as usize);
        let mut signature: Option<[u8; 64]> = None;
        let mut start = 0u32;

        loop {
            let count = total
                .saturating_sub(start)
                .min(MAX_MANIFEST_HASHES_PER_FRAME);
            let request = protocol::encode_manifest_request(&offer.root_hash, start, count)?;
            let (mut send, mut recv) = self
                .connection
                .open_bi()
                .await
                .map_err(|err| P2pError::Connection(err.to_string()))?;
            send.write_all(&request)
                .await
                .map_err(|err| P2pError::Connection(err.to_string()))?;
            send.finish()
                .map_err(|err| P2pError::Connection(err.to_string()))?;
            let response_frame = recv
                .read_to_end(MAX_FRAME_LEN)
                .await
                .map_err(|err| P2pError::Connection(err.to_string()))?;
            match protocol::decode_manifest_response(&response_frame)? {
                ManifestPageResponse::Page {
                    root_hash,
                    start_chunk,
                    signature: page_sig,
                    hashes: page_hashes,
                } => {
                    if root_hash != offer.root_hash || start_chunk != start {
                        return Err(P2pError::Integrity("manifest page mismatch".into()));
                    }
                    if start == 0 {
                        signature = page_sig;
                    }
                    let got = page_hashes.len() as u32;
                    if got != count {
                        return Err(P2pError::Integrity("manifest page short read".into()));
                    }
                    hashes.extend(page_hashes);
                    start = start.saturating_add(got);
                }
                ManifestPageResponse::Error(message) => return Err(P2pError::Transfer(message)),
            }
            if start >= total {
                break;
            }
        }

        let signature = signature
            .ok_or_else(|| P2pError::Integrity("manifest response missing signature".into()))?;
        let manifest = FileManifest {
            owner: offer.sender,
            file_name: offer.file_name.clone(),
            file_size: offer.file_size,
            chunk_size: offer.chunk_size,
            root_hash: offer.root_hash,
            chunk_hashes: hashes,
            signature,
        };
        manifest.verify()?;
        Ok(manifest)
    }

    /// Accepts an incoming offer: fetches and verifies the signed manifest,
    /// then downloads the file with optional progress/pause/cancel control.
    pub async fn download_offer_with_handle(
        &self,
        offer: &IncomingTransferOffer,
        output_path: &Path,
        handle: Option<&TransferHandle>,
    ) -> Result<DownloadReport> {
        let manifest = self.fetch_manifest(offer).await?;
        self.download_file_with_handle(&manifest, output_path, handle)
            .await
    }

    /// Notifies the sender of an offer about its lifecycle state.
    pub async fn send_offer_status(&self, root_hash: [u8; 32], status: OfferStatus) -> Result<()> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        let request = protocol::encode_transfer_offer_status(&root_hash, status.to_code())?;
        let (mut send, mut recv) = self
            .connection
            .open_bi()
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.write_all(&request)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.finish()
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        let response_frame = recv
            .read_to_end(MAX_FRAME_LEN)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        match protocol::decode_transfer_offer_status_ack(&response_frame)? {
            OfferStatusAckResponse::Accepted => Ok(()),
            OfferStatusAckResponse::Error(message) => Err(P2pError::Transfer(message)),
        }
    }

    /// Fetches the trusted peer's display name, avatar, color, and platform.
    pub async fn fetch_peer_profile(&self) -> Result<PeerProfile> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        let request = protocol::encode_profile_request()?;
        let (mut send, mut recv) = self
            .connection
            .open_bi()
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.write_all(&request)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.finish()
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        let response_frame = recv
            .read_to_end(MAX_FRAME_LEN)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        match protocol::decode_profile_response(&response_frame)? {
            ProfileResponse::Profile(profile) => Ok(PeerProfile {
                display_name: profile.display_name,
                avatar_id: profile.avatar_id,
                avatar_color_id: profile.avatar_color_id,
                platform: profile.platform,
            }),
            ProfileResponse::Error(message) => Err(P2pError::Protocol(message)),
        }
    }

    /// Notifies this trusted peer that pairing has been removed so both sides
    /// drop the relationship immediately.
    pub async fn send_unpair(&self) -> Result<()> {
        let remote = self.remote_peer_id();
        if !self.trust.is_trusted(remote) {
            return Err(P2pError::UntrustedPeer(remote));
        }
        let request = protocol::encode_unpair_request()?;
        let (mut send, mut recv) = self
            .connection
            .open_bi()
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.write_all(&request)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        send.finish()
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        let response_frame = recv
            .read_to_end(MAX_FRAME_LEN)
            .await
            .map_err(|err| P2pError::Connection(err.to_string()))?;
        match protocol::decode_unpair_ack(&response_frame)? {
            UnpairAckResponse::Accepted => Ok(()),
            UnpairAckResponse::Error(message) => Err(P2pError::Protocol(message)),
        }
    }

    /// Closes the QUIC connection.
    pub fn close(&self) {
        self.connection.close(0u32.into(), b"closed by local peer");
    }
}

#[allow(clippy::too_many_arguments)]
async fn accept_loop(
    endpoint: Endpoint,
    trust: TrustStore,
    identity: SecretKey,
    shares: ShareRegistry,
    local_profile: Arc<Mutex<PeerProfile>>,
    pending_offers: Arc<Mutex<Vec<IncomingTransferOffer>>>,
    offer_status_updates: Arc<Mutex<Vec<OfferStatusUpdate>>>,
    revoked_by_peer: Arc<Mutex<Vec<PeerId>>>,
) {
    while let Some(incoming) = endpoint.accept().await {
        let Ok(accepting) = incoming.accept() else {
            continue;
        };
        let handler_trust = trust.clone();
        let handler_identity = identity.clone();
        let handler_shares = shares.clone();
        let handler_profile = local_profile.clone();
        let handler_offers = pending_offers.clone();
        let handler_statuses = offer_status_updates.clone();
        let handler_unpairs = revoked_by_peer.clone();
        tokio::spawn(async move {
            let Ok(connection) = accepting.await else {
                return;
            };
            let remote = PeerId::from_endpoint_id(connection.remote_id());
            if connection.alpn() == PAIR_ALPN {
                handle_pairing_connection(connection, handler_identity, handler_trust).await;
                return;
            }
            if connection.alpn() != ALPN || !handler_trust.is_trusted(remote) {
                connection.close(1u32.into(), b"peer is not trusted");
                return;
            }
            handle_incoming_connection(
                connection,
                handler_trust,
                handler_shares,
                handler_profile,
                handler_offers,
                handler_statuses,
                handler_unpairs,
            )
            .await;
        });
    }
}

async fn handle_pairing_connection(connection: Connection, identity: SecretKey, trust: TrustStore) {
    let remote = PeerId::from_endpoint_id(connection.remote_id());
    let Ok((mut send, mut recv)) = connection.accept_bi().await else {
        return;
    };
    let request_frame = match recv.read_to_end(MAX_FRAME_LEN).await {
        Ok(frame) => frame,
        Err(err) => {
            let response =
                protocol::encode_error_response(&format!("failed to read pairing request: {err}"));
            let _ = send.write_all(&response).await;
            let _ = send.finish();
            let _ = connection.closed().await;
            return;
        }
    };

    let response = match complete_server_pairing(&request_frame, remote, &identity, &trust) {
        Ok(acceptance) => match protocol::encode_pair_response(&acceptance) {
            Ok(frame) => frame,
            Err(err) => protocol::encode_error_response(&err.to_string()),
        },
        Err(err) => protocol::encode_error_response(&err.to_string()),
    };
    if send.write_all(&response).await.is_ok() {
        let _ = send.finish();
    }
    let _ = connection.closed().await;
}

fn complete_server_pairing(
    request_frame: &[u8],
    remote: PeerId,
    identity: &SecretKey,
    trust: &TrustStore,
) -> Result<Vec<u8>> {
    let token_bytes = protocol::decode_pair_request(request_frame)?;
    let token = std::str::from_utf8(token_bytes)
        .map_err(|_| P2pError::InvalidInvitation("invitation token is not valid UTF-8".into()))?;
    let invitation = Invitation::parse(token)?;
    let local = PeerId::from_endpoint_id(identity.public());
    if invitation.inviter != local {
        return Err(P2pError::InvalidInvitation(
            "invitation was not issued by this device".into(),
        ));
    }
    if remote == local {
        return Err(P2pError::InvalidInvitation(
            "a device cannot pair with itself".into(),
        ));
    }
    let now = unix_now_secs();
    if invitation.is_expired(now) {
        return Err(P2pError::InvitationExpired);
    }
    let acceptance = pairing::create_acceptance(identity, remote, invitation.nonce, now);
    trust.complete_pairing(invitation.nonce, remote, now)?;
    Ok(acceptance)
}

async fn handle_incoming_connection(
    connection: Connection,
    trust: TrustStore,
    shares: ShareRegistry,
    local_profile: Arc<Mutex<PeerProfile>>,
    pending_offers: Arc<Mutex<Vec<IncomingTransferOffer>>>,
    offer_status_updates: Arc<Mutex<Vec<OfferStatusUpdate>>>,
    revoked_by_peer: Arc<Mutex<Vec<PeerId>>>,
) {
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

        let mut close_after_response: Option<&[u8]> = None;
        let response = match protocol::decode_incoming_request(&request_frame) {
            Ok(IncomingRequest::Ping(payload)) => match protocol::encode_pong_response(payload) {
                Ok(frame) => frame,
                Err(err) => protocol::encode_error_response(&err.to_string()),
            },
            Ok(IncomingRequest::Chunk {
                root_hash,
                chunk_index,
            }) => match shares.read_chunk(&root_hash, chunk_index) {
                Ok(data) => match protocol::encode_chunk_response(&root_hash, chunk_index, &data) {
                    Ok(frame) => frame,
                    Err(err) => protocol::encode_error_response(&err.to_string()),
                },
                Err(err) => protocol::encode_error_response(&err.to_string()),
            },
            Ok(IncomingRequest::Bitfield { root_hash }) => {
                match shares.chunk_count_for(&root_hash) {
                    Some(count) => {
                        let bitmap = swarm::encode_bitmap(&vec![true; count]);
                        match u32::try_from(count) {
                            Ok(chunk_count) => match protocol::encode_bitfield_response(
                                &root_hash,
                                chunk_count,
                                &bitmap,
                            ) {
                                Ok(frame) => frame,
                                Err(err) => protocol::encode_error_response(&err.to_string()),
                            },
                            Err(_) => protocol::encode_error_response("chunk count overflow"),
                        }
                    }
                    None => protocol::encode_error_response("requested file is not shared"),
                }
            }
            Ok(IncomingRequest::TransferOffer {
                root_hash,
                file_size,
                chunk_size,
                chunk_count,
                file_name,
            }) => match transfer::sanitize_file_name(&file_name) {
                Ok(safe_name) => {
                    if let Ok(mut queue) = pending_offers.lock() {
                        if queue.len() < MAX_PENDING_OFFERS {
                            queue.push(IncomingTransferOffer {
                                sender: remote,
                                root_hash,
                                file_name: safe_name,
                                file_size,
                                chunk_size,
                                chunk_count,
                            });
                            protocol::encode_transfer_offer_ack()
                        } else {
                            protocol::encode_error_response("incoming offer queue is full")
                        }
                    } else {
                        protocol::encode_error_response("offer queue unavailable")
                    }
                }
                Err(err) => protocol::encode_error_response(&err.to_string()),
            },
            Ok(IncomingRequest::Manifest {
                root_hash,
                start_chunk,
                count,
            }) => match shares.manifest_for(&root_hash) {
                Some(manifest) => {
                    if count > MAX_MANIFEST_HASHES_PER_FRAME {
                        protocol::encode_error_response("manifest page request too large")
                    } else {
                        let start = start_chunk as usize;
                        let end = start.saturating_add(count as usize);
                        let total_hashes = manifest.chunk_hashes.len();
                        if start > total_hashes || end > total_hashes {
                            protocol::encode_error_response("manifest range out of bounds")
                        } else {
                            let sig = if start_chunk == 0 {
                                Some(&manifest.signature)
                            } else {
                                None
                            };
                            match protocol::encode_manifest_response(
                                &root_hash,
                                start_chunk,
                                sig,
                                &manifest.chunk_hashes[start..end],
                            ) {
                                Ok(frame) => frame,
                                Err(err) => protocol::encode_error_response(&err.to_string()),
                            }
                        }
                    }
                }
                None => protocol::encode_error_response("requested manifest is not shared"),
            },
            Ok(IncomingRequest::OfferStatus { root_hash, status }) => {
                if let Ok(mut queue) = offer_status_updates.lock() {
                    if queue.len() >= MAX_OFFER_STATUS_UPDATES {
                        queue.remove(0);
                    }
                    queue.push(OfferStatusUpdate {
                        peer: remote,
                        root_hash,
                        status: OfferStatus::from_code(status),
                    });
                    protocol::encode_transfer_offer_status_ack()
                } else {
                    protocol::encode_error_response("status queue unavailable")
                }
            }
            Ok(IncomingRequest::Profile) => {
                let snapshot = local_profile.lock().map(|p| p.clone()).unwrap_or_default();
                let payload = PeerProfilePayload {
                    display_name: snapshot.display_name,
                    avatar_id: snapshot.avatar_id,
                    avatar_color_id: snapshot.avatar_color_id,
                    platform: snapshot.platform,
                };
                match protocol::encode_profile_response(&payload) {
                    Ok(frame) => frame,
                    Err(err) => protocol::encode_error_response(&err.to_string()),
                }
            }
            Ok(IncomingRequest::Unpair) => {
                trust.revoke(remote);
                if let Ok(mut queue) = revoked_by_peer.lock() {
                    if !queue.contains(&remote) {
                        queue.push(remote);
                    }
                }
                close_after_response = Some(b"peer unpaired");
                protocol::encode_unpair_ack()
            }
            Err(err) => protocol::encode_error_response(&err.to_string()),
        };

        if send.write_all(&response).await.is_err() {
            break;
        }
        if send.finish().is_err() {
            break;
        }
        if let Some(reason) = close_after_response {
            tokio::time::sleep(Duration::from_millis(100)).await;
            connection.close(0u32.into(), reason);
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
