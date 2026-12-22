use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use lobby_p2p_core::{
    inspect_invitation as core_inspect_invitation, AddressClass as CoreAddressClass,
    ClassifiedAddress as CoreClassifiedAddress, ConnectivityAttempt as CoreConnectivityAttempt,
    ConnectivityConfig as CoreConnectivityConfig, ConnectivityReport as CoreConnectivityReport,
    DhtDiscoveryConfig as CoreDhtDiscoveryConfig, DirectAddress as CoreDirectAddress,
    DownloadReport as CoreDownloadReport, FileManifest as CoreFileManifest,
    IncomingTransferOffer as CoreIncomingTransferOffer, InvitationInfo as CoreInvitationInfo,
    NodeConfig, OfferStatus as CoreOfferStatus, P2pError, P2pNode as CoreNode,
    PeerConnection as CorePeerConnection, PeerId, PeerProfile as CorePeerProfile,
    PingReply as CorePingReply, RevokedPeer as CoreRevokedPeer,
    SwarmDownloadReport as CoreSwarmDownloadReport, TransferHandle as CoreTransferHandle,
    TransferProgress as CoreTransferProgress, TrustSnapshot as CoreTrustSnapshot,
    TrustedDevice as CoreTrustedDevice,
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
    #[error("transfer error: {0}")]
    Transfer(String),
    #[error("swarm error: {0}")]
    Swarm(String),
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
            | P2pError::Transport(reason)
            | P2pError::NoDirectRoute(reason) => Self::Network(reason),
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
            P2pError::Integrity(reason) | P2pError::Transfer(reason) => Self::Transfer(reason),
            P2pError::Swarm(reason) => Self::Swarm(reason),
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

/// Incoming file transfer offer pushed by an already-trusted peer.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct IncomingTransferOfferInfo {
    pub sender_peer_id: String,
    pub root_hash_hex: String,
    pub file_name: String,
    pub file_size: u64,
    pub chunk_size: u32,
    pub chunk_count: u32,
}

/// Lifecycle state reported by a receiver back to the offer sender.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum OfferStatusKind {
    Accepted,
    Declined,
    Completed,
    Cancelled,
}

/// Offer lifecycle update received from a trusted peer.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct OfferStatusUpdateInfo {
    pub peer_id: String,
    pub root_hash_hex: String,
    pub status: OfferStatusKind,
}

/// Display metadata exchanged between mutually trusted peers.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PeerProfileInfo {
    pub display_name: String,
    pub avatar_id: String,
    pub avatar_color_id: String,
    pub platform: String,
}

/// Summary of one file currently registered in this node's share allowlist.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SharedFileInfo {
    pub root_hash_hex: String,
    pub file_name: String,
    pub file_size: u64,
}

/// Verified metadata extracted from a signed pairing invitation token.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct InvitationInfo {
    pub inviter_peer_id: String,
    pub socket_addrs: Vec<String>,
    pub expires_at_unix_secs: u64,
}

/// Verified metadata extracted from a signed file manifest token.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ManifestInfo {
    pub owner_peer_id: String,
    pub file_name: String,
    pub file_size: u64,
    pub root_hash_hex: String,
    pub total_chunks: u64,
}

/// Verifies and decodes a pairing invitation token without initiating pairing.
#[uniffi::export]
pub fn inspect_invitation(token: String) -> Result<InvitationInfo, FfiError> {
    let info: CoreInvitationInfo = core_inspect_invitation(&token)?;
    Ok(InvitationInfo {
        inviter_peer_id: info.inviter.to_string(),
        socket_addrs: info.socket_addrs.iter().map(ToString::to_string).collect(),
        expires_at_unix_secs: info.expires_at_unix_secs,
    })
}

/// Verifies and decodes a signed file manifest token before downloading.
#[uniffi::export]
pub fn inspect_manifest(token: String) -> Result<ManifestInfo, FfiError> {
    let manifest = CoreFileManifest::from_token(&token)?;
    Ok(ManifestInfo {
        owner_peer_id: manifest.owner.to_string(),
        file_name: manifest.file_name,
        file_size: manifest.file_size,
        root_hash_hex: encode_hex(&manifest.root_hash),
        total_chunks: manifest.chunk_hashes.len() as u64,
    })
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

/// Reachability class assigned to a direct UDP candidate address.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum AddressClass {
    GlobalIpv6,
    PublicIpv4,
    PrivateIpv6,
    PrivateIpv4,
    Loopback,
}

/// A direct socket address tagged with its reachability class.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ClassifiedAddressInfo {
    pub socket_addr: String,
    pub class: AddressClass,
}

/// Direct-only NAT traversal configuration.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ConnectivityConfigInfo {
    pub enable_portmapper: bool,
    pub hole_punch_attempts: u32,
    pub hole_punch_interval_ms: u64,
    pub attempt_timeout_ms: u64,
    pub total_timeout_ms: u64,
}

/// Diagnostic outcome for a single direct candidate probe.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ConnectivityAttemptInfo {
    pub addr: String,
    pub class: AddressClass,
    pub round: u32,
    pub succeeded: bool,
    pub duration_micros: u64,
    pub error: Option<String>,
}

/// Summary of direct-only NAT traversal negotiation.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ConnectivityReportInfo {
    pub selected_addr: String,
    pub selected_class: AddressClass,
    pub rounds_attempted: u32,
    pub attempts: Vec<ConnectivityAttemptInfo>,
}

/// Live download progress reported by [`TransferHandle`].
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct TransferProgressInfo {
    pub bytes_done: u64,
    pub total_bytes: u64,
    pub chunks_done: u64,
    pub total_chunks: u64,
    pub resumed_chunks: u64,
    pub paused: bool,
    pub cancelled: bool,
}

/// Pause, resume, cancel, and progress handle for a single-source download.
#[derive(uniffi::Object)]
pub struct TransferHandle {
    inner: CoreTransferHandle,
}

#[uniffi::export]
impl TransferHandle {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            inner: CoreTransferHandle::new(),
        })
    }

    pub fn cancel(&self) {
        self.inner.cancel();
    }

    pub fn pause(&self) {
        self.inner.pause();
    }

    pub fn resume(&self) {
        self.inner.resume();
    }

    pub fn is_cancelled(&self) -> bool {
        self.inner.is_cancelled()
    }

    pub fn is_paused(&self) -> bool {
        self.inner.is_paused()
    }

    pub fn snapshot(&self) -> TransferProgressInfo {
        let snap: CoreTransferProgress = self.inner.snapshot();
        TransferProgressInfo {
            bytes_done: snap.bytes_done,
            total_bytes: snap.total_bytes,
            chunks_done: snap.chunks_done,
            total_chunks: snap.total_chunks,
            resumed_chunks: snap.resumed_chunks,
            paused: snap.paused,
            cancelled: snap.cancelled,
        }
    }
}

/// Summary returned after a verified, finalized direct file download.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DownloadReportInfo {
    pub output_path: String,
    pub root_hash_hex: String,
    pub file_size: u64,
    pub total_chunks: u64,
    pub resumed_chunks: u64,
    pub downloaded_chunks: u64,
}

/// Chunk count fetched from one peer during a swarm download.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PeerChunkCountInfo {
    pub peer_id: String,
    pub chunks: u64,
}

/// Summary returned after a verified multi-source swarm download.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SwarmDownloadReportInfo {
    pub output_path: String,
    pub root_hash_hex: String,
    pub file_size: u64,
    pub total_chunks: u64,
    pub resumed_chunks: u64,
    pub downloaded_chunks: u64,
    pub per_peer_chunks: Vec<PeerChunkCountInfo>,
    pub seeded: bool,
}

/// Connected peer handle paired with its direct traversal report.
#[derive(uniffi::Object)]
pub struct DirectConnectResult {
    connection: Arc<PeerConnection>,
    report: ConnectivityReportInfo,
}

#[uniffi::export]
impl DirectConnectResult {
    pub fn connection(&self) -> Arc<PeerConnection> {
        self.connection.clone()
    }

    pub fn report(&self) -> ConnectivityReportInfo {
        self.report.clone()
    }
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
        bind_node(
            secret_key,
            trusted_peers,
            bind_addrs,
            None,
            CoreConnectivityConfig::default(),
        )
        .await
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
        bind_node(
            secret_key,
            trusted_peers,
            bind_addrs,
            Some(discovery),
            CoreConnectivityConfig::default(),
        )
        .await
    }

    /// Creates and binds a direct-only endpoint with explicit NAT traversal
    /// settings and optional Mainline DHT discovery.
    #[uniffi::constructor]
    pub async fn new_with_nat_traversal(
        secret_key: Option<Vec<u8>>,
        trusted_peers: Vec<String>,
        bind_addrs: Vec<String>,
        discovery: Option<DhtDiscoveryConfigInfo>,
        connectivity: ConnectivityConfigInfo,
    ) -> Result<Arc<Self>, FfiError> {
        let discovery = discovery.map(convert_discovery_config).transpose()?;
        let connectivity = convert_connectivity_config(connectivity)?;
        bind_node(
            secret_key,
            trusted_peers,
            bind_addrs,
            discovery,
            connectivity,
        )
        .await
    }

    /// Direct candidate addresses ordered by reachability (IPv6 global first).
    pub fn candidate_addresses(&self) -> Vec<ClassifiedAddressInfo> {
        self.inner
            .candidate_addresses()
            .into_iter()
            .map(convert_classified_address)
            .collect()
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

    /// Creates a signed invitation combining caller-supplied interface
    /// addresses with this node's routable candidates.
    pub fn create_invitation_with_addrs(
        &self,
        socket_addrs: Vec<String>,
        ttl_secs: u64,
    ) -> Result<String, FfiError> {
        let parsed = socket_addrs
            .iter()
            .map(|addr| parse_socket_addr(addr))
            .collect::<Result<Vec<_>, _>>()?;
        Ok(self
            .inner
            .create_invitation_with_addrs(parsed, Duration::from_secs(ttl_secs))?)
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
    pub async fn resolve_peer(&self, peer_id: String) -> Result<DirectEndpointAddress, FfiError> {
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

    /// Establishes a direct-only connection using prioritized candidate probes
    /// and bounded hole-punching rounds, returning traversal diagnostics.
    pub async fn connect_with_report(
        &self,
        peer_id: String,
        direct_addrs: Vec<String>,
    ) -> Result<Arc<DirectConnectResult>, FfiError> {
        let address = build_direct_address(peer_id, direct_addrs)?;
        let (connection, report) = self.inner.connect_with_report(address).await?;
        Ok(Arc::new(DirectConnectResult {
            connection: Arc::new(PeerConnection { inner: connection }),
            report: convert_connectivity_report(report),
        }))
    }

    /// Resolves a trusted peer via Mainline DHT and connects directly with
    /// traversal diagnostics.
    pub async fn connect_peer_with_report(
        &self,
        peer_id: String,
    ) -> Result<Arc<DirectConnectResult>, FfiError> {
        let peer = parse_peer_id(&peer_id)?;
        let (connection, report) = self.inner.connect_peer_with_report(peer).await?;
        Ok(Arc::new(DirectConnectResult {
            connection: Arc::new(PeerConnection { inner: connection }),
            report: convert_connectivity_report(report),
        }))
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

    /// Shares a local file explicitly and returns its signed manifest token.
    pub fn share_file(&self, path: String) -> Result<String, FfiError> {
        let manifest = self.inner.share_file(std::path::Path::new(&path))?;
        Ok(manifest.to_token()?)
    }

    /// Stops sharing a file identified by its 64-character hex BLAKE3 root hash.
    pub fn unshare_file(&self, root_hash_hex: String) -> Result<bool, FfiError> {
        let root_hash = parse_hash_32(&root_hash_hex)?;
        Ok(self.inner.unshare_file(root_hash))
    }

    /// Lists all files currently registered in this node's share allowlist.
    pub fn shared_files(&self) -> Vec<SharedFileInfo> {
        self.inner
            .shared_files()
            .into_iter()
            .map(|manifest| SharedFileInfo {
                root_hash_hex: encode_hex(&manifest.root_hash),
                file_name: manifest.file_name,
                file_size: manifest.file_size,
            })
            .collect()
    }

    /// Updates local display metadata returned to trusted peers.
    pub fn set_local_profile(&self, profile: PeerProfileInfo) {
        self.inner.set_local_profile(CorePeerProfile {
            display_name: profile.display_name,
            avatar_id: profile.avatar_id,
            avatar_color_id: profile.avatar_color_id,
            platform: profile.platform,
        });
    }

    /// Drains offer status updates reported by trusted receivers.
    pub fn take_offer_status_updates(&self) -> Vec<OfferStatusUpdateInfo> {
        self.inner
            .take_offer_status_updates()
            .into_iter()
            .map(|update| OfferStatusUpdateInfo {
                peer_id: update.peer.to_string(),
                root_hash_hex: encode_hex(&update.root_hash),
                status: convert_offer_status(update.status),
            })
            .collect()
    }

    /// Drains peer IDs that remotely removed pairing with this device.
    pub fn take_remote_unpairs(&self) -> Vec<String> {
        self.inner
            .take_remote_unpairs()
            .into_iter()
            .map(|peer| peer.to_string())
            .collect()
    }

    /// Drains pending incoming transfer offers sent by trusted peers.
    pub fn take_pending_offers(&self) -> Vec<IncomingTransferOfferInfo> {
        self.inner
            .take_pending_offers()
            .into_iter()
            .map(|offer| IncomingTransferOfferInfo {
                sender_peer_id: offer.sender.to_string(),
                root_hash_hex: encode_hex(&offer.root_hash),
                file_name: offer.file_name,
                file_size: offer.file_size,
                chunk_size: offer.chunk_size,
                chunk_count: offer.chunk_count,
            })
            .collect()
    }

    /// Downloads and verifies a signed manifest across multiple trusted peers,
    /// optionally seeding the finalized file afterwards.
    pub async fn download_from_swarm(
        &self,
        manifest_token: String,
        output_path: String,
        sources: Vec<Arc<PeerConnection>>,
        seed_after_download: bool,
    ) -> Result<SwarmDownloadReportInfo, FfiError> {
        let manifest = CoreFileManifest::from_token(&manifest_token)?;
        let core_sources: Vec<CorePeerConnection> =
            sources.into_iter().map(|s| s.inner.clone()).collect();
        let report = self
            .inner
            .download_from_swarm(
                &manifest,
                std::path::Path::new(&output_path),
                &core_sources,
                seed_after_download,
            )
            .await?;
        Ok(convert_swarm_download_report(report))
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

    /// Fetches the peer's chunk availability bitmap for a shared file.
    pub async fn fetch_bitfield(&self, root_hash_hex: String) -> Result<Vec<bool>, FfiError> {
        let root_hash = parse_hash_32(&root_hash_hex)?;
        Ok(self.inner.fetch_bitfield(root_hash).await?)
    }

    /// Downloads and verifies a signed manifest token, resuming from verified
    /// chunks if a partial `.lobby-part` and `.lobby-state` already exist.
    pub async fn download_file(
        &self,
        manifest_token: String,
        output_path: String,
    ) -> Result<DownloadReportInfo, FfiError> {
        let manifest = CoreFileManifest::from_token(&manifest_token)?;
        let report = self
            .inner
            .download_file(&manifest, std::path::Path::new(&output_path))
            .await?;
        Ok(convert_download_report(report))
    }

    /// Downloads and verifies a signed manifest token with live progress,
    /// pause/resume, and cancel support via `handle`.
    pub async fn download_file_with_handle(
        &self,
        manifest_token: String,
        output_path: String,
        handle: Arc<TransferHandle>,
    ) -> Result<DownloadReportInfo, FfiError> {
        let manifest = CoreFileManifest::from_token(&manifest_token)?;
        let report = self
            .inner
            .download_file_with_handle(
                &manifest,
                std::path::Path::new(&output_path),
                Some(&handle.inner),
            )
            .await?;
        Ok(convert_download_report(report))
    }

    /// Pushes a lightweight transfer offer to this trusted peer.
    pub async fn send_transfer_offer(&self, manifest_token: String) -> Result<(), FfiError> {
        let manifest = CoreFileManifest::from_token(&manifest_token)?;
        self.inner.send_transfer_offer(&manifest).await?;
        Ok(())
    }

    /// Accepts an incoming offer: fetches the verified manifest and downloads
    /// with live progress, pause/resume, and cancel support via `handle`.
    pub async fn download_offer_with_handle(
        &self,
        offer: IncomingTransferOfferInfo,
        output_path: String,
        handle: Arc<TransferHandle>,
    ) -> Result<DownloadReportInfo, FfiError> {
        let core_offer = CoreIncomingTransferOffer {
            sender: parse_peer_id(&offer.sender_peer_id)?,
            root_hash: parse_hash_32(&offer.root_hash_hex)?,
            file_name: offer.file_name,
            file_size: offer.file_size,
            chunk_size: offer.chunk_size,
            chunk_count: offer.chunk_count,
        };
        let report = self
            .inner
            .download_offer_with_handle(
                &core_offer,
                std::path::Path::new(&output_path),
                Some(&handle.inner),
            )
            .await?;
        Ok(convert_download_report(report))
    }

    /// Sends an offer lifecycle status update back to the offer sender.
    pub async fn send_offer_status(
        &self,
        root_hash_hex: String,
        status: OfferStatusKind,
    ) -> Result<(), FfiError> {
        let root_hash = parse_hash_32(&root_hash_hex)?;
        self.inner
            .send_offer_status(root_hash, convert_offer_status_kind(status))
            .await?;
        Ok(())
    }

    /// Fetches this trusted peer's display name, avatar, color, and platform.
    pub async fn fetch_peer_profile(&self) -> Result<PeerProfileInfo, FfiError> {
        let profile = self.inner.fetch_peer_profile().await?;
        Ok(PeerProfileInfo {
            display_name: profile.display_name,
            avatar_id: profile.avatar_id,
            avatar_color_id: profile.avatar_color_id,
            platform: profile.platform,
        })
    }

    /// Requests immediate mutual unpairing with this trusted peer.
    pub async fn send_unpair(&self) -> Result<(), FfiError> {
        self.inner.send_unpair().await?;
        Ok(())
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
    connectivity: CoreConnectivityConfig,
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
        connectivity,
    };
    let inner = CoreNode::bind(config).await?;
    Ok(Arc::new(P2pNode { inner }))
}

fn convert_offer_status(status: CoreOfferStatus) -> OfferStatusKind {
    match status {
        CoreOfferStatus::Accepted => OfferStatusKind::Accepted,
        CoreOfferStatus::Declined => OfferStatusKind::Declined,
        CoreOfferStatus::Completed => OfferStatusKind::Completed,
        CoreOfferStatus::Cancelled => OfferStatusKind::Cancelled,
    }
}

fn convert_offer_status_kind(status: OfferStatusKind) -> CoreOfferStatus {
    match status {
        OfferStatusKind::Accepted => CoreOfferStatus::Accepted,
        OfferStatusKind::Declined => CoreOfferStatus::Declined,
        OfferStatusKind::Completed => CoreOfferStatus::Completed,
        OfferStatusKind::Cancelled => CoreOfferStatus::Cancelled,
    }
}

fn convert_address_class(class: CoreAddressClass) -> AddressClass {
    match class {
        CoreAddressClass::GlobalIpv6 => AddressClass::GlobalIpv6,
        CoreAddressClass::PublicIpv4 => AddressClass::PublicIpv4,
        CoreAddressClass::PrivateIpv6 => AddressClass::PrivateIpv6,
        CoreAddressClass::PrivateIpv4 => AddressClass::PrivateIpv4,
        CoreAddressClass::Loopback => AddressClass::Loopback,
    }
}

fn convert_classified_address(address: CoreClassifiedAddress) -> ClassifiedAddressInfo {
    ClassifiedAddressInfo {
        socket_addr: address.socket_addr.to_string(),
        class: convert_address_class(address.class),
    }
}

fn convert_connectivity_config(
    config: ConnectivityConfigInfo,
) -> Result<CoreConnectivityConfig, FfiError> {
    let converted = CoreConnectivityConfig {
        enable_portmapper: config.enable_portmapper,
        hole_punch_attempts: config.hole_punch_attempts,
        hole_punch_interval: Duration::from_millis(config.hole_punch_interval_ms),
        attempt_timeout: Duration::from_millis(config.attempt_timeout_ms),
        total_timeout: Duration::from_millis(config.total_timeout_ms),
    };
    converted.validate()?;
    Ok(converted)
}

fn convert_connectivity_report(report: CoreConnectivityReport) -> ConnectivityReportInfo {
    ConnectivityReportInfo {
        selected_addr: report.selected_addr.to_string(),
        selected_class: convert_address_class(report.selected_class),
        rounds_attempted: report.rounds_attempted,
        attempts: report
            .attempts
            .into_iter()
            .map(convert_connectivity_attempt)
            .collect(),
    }
}

fn convert_connectivity_attempt(attempt: CoreConnectivityAttempt) -> ConnectivityAttemptInfo {
    ConnectivityAttemptInfo {
        addr: attempt.addr.to_string(),
        class: convert_address_class(attempt.class),
        round: attempt.round,
        succeeded: attempt.succeeded,
        duration_micros: u64::try_from(attempt.duration.as_micros()).unwrap_or(u64::MAX),
        error: attempt.error,
    }
}

fn convert_download_report(report: CoreDownloadReport) -> DownloadReportInfo {
    let root_hash_hex = report
        .root_hash
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect();
    DownloadReportInfo {
        output_path: report.output_path.to_string_lossy().into_owned(),
        root_hash_hex,
        file_size: report.file_size,
        total_chunks: report.total_chunks as u64,
        resumed_chunks: report.resumed_chunks as u64,
        downloaded_chunks: report.downloaded_chunks as u64,
    }
}

fn convert_swarm_download_report(report: CoreSwarmDownloadReport) -> SwarmDownloadReportInfo {
    let root_hash_hex = report
        .root_hash
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect();
    let per_peer_chunks = report
        .per_peer_chunks
        .into_iter()
        .map(|(peer, chunks)| PeerChunkCountInfo {
            peer_id: peer.to_string(),
            chunks: chunks as u64,
        })
        .collect();
    SwarmDownloadReportInfo {
        output_path: report.output_path.to_string_lossy().into_owned(),
        root_hash_hex,
        file_size: report.file_size,
        total_chunks: report.total_chunks as u64,
        resumed_chunks: report.resumed_chunks as u64,
        downloaded_chunks: report.downloaded_chunks as u64,
        per_peer_chunks,
        seeded: report.seeded,
    }
}

fn parse_hash_32(value: &str) -> Result<[u8; 32], FfiError> {
    if value.len() != 64 {
        return Err(FfiError::InvalidInput(
            "BLAKE3 root hash must be 64 hex characters".into(),
        ));
    }
    let mut out = [0u8; 32];
    for (index, slot) in out.iter_mut().enumerate() {
        let pair = &value[index * 2..index * 2 + 2];
        *slot = u8::from_str_radix(pair, 16)
            .map_err(|_| FfiError::InvalidInput("root hash must be valid hex".into()))?;
    }
    Ok(out)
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
