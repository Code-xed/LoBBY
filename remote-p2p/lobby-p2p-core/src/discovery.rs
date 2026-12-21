//! Mainline DHT peer discovery with signed, expiring, direct-only announcements.
//!
//! Each publishing endpoint stores a signed pkarr DNS packet in a BEP44 mutable
//! Mainline DHT item keyed by its Ed25519 endpoint identity. The DHT validates
//! the mutable item signature, and resolvers additionally verify the pkarr
//! signature, timestamp freshness, endpoint identity, and direct-address-only
//! policy before returning any address.
//!
//! Discovery is never an authorization mechanism: lookups and outgoing dials
//! require the peer to be in the local [`TrustStore`], and the endpoint's TLS
//! handshake and trust hooks verify the remote identity again before any
//! application session is served.
//!
//! Announcements are public signed pkarr/BEP44 records keyed by endpoint
//! identity, matching Iroh's Mainline DHT lookup model. They are opt-in and
//! must not contain private swarm metadata; secret-derived lookup keys and
//! encrypted records for private swarms remain deferred to the swarm phase.

use std::net::{IpAddr, SocketAddr};
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use iroh::address_lookup::{
    AddressLookup, EndpointData, EndpointInfo, Error as LookupError, Item as LookupItem,
};
use iroh::{EndpointId, SecretKey, TransportAddr};
use iroh_dns::pkarr::{SignedPacket, Timestamp};
use n0_future::boxed::BoxStream;
use n0_future::StreamExt;
use n0_mainline::{Dht, DhtBuilder, MutableItem};
use tokio::task::JoinHandle;

use crate::error::{P2pError, Result};
use crate::node::DirectAddress;
use crate::peer::PeerId;
use crate::trust::TrustStore;

const PROVENANCE: &str = "lobby-mainline-dht";
const ANNOUNCEMENT_TTL_SECS: u32 = 30;
const DEFAULT_REPUBLISH_INTERVAL: Duration = Duration::from_secs(10 * 60);
const DEFAULT_MAX_RECORD_AGE: Duration = Duration::from_secs(30 * 60);
const DEFAULT_RESOLVE_TIMEOUT: Duration = Duration::from_secs(10);
const INITIAL_RETRY_DELAY: Duration = Duration::from_millis(200);
const MAX_RETRY_DELAY: Duration = Duration::from_secs(30);
const MAX_FUTURE_SKEW_MICROS: u64 = 5 * 60 * 1_000_000;

/// Configuration for optional Mainline DHT peer discovery.
///
/// Discovery is disabled unless a node is configured with this type via
/// [`crate::NodeConfig::with_dht_discovery`]. When enabled, the node publishes
/// a signed announcement containing only its direct IP socket addresses (never
/// relay URLs) under its endpoint identity, and resolves trusted peers from
/// signed Mainline DHT records.
///
/// `bootstrap_nodes` are DHT bootstrap addresses used for discovery only. When
/// empty, the Mainline DHT client's default bootstrap nodes are used. Tests can
/// pass a local `n0_mainline::Testnet` bootstrap list so no external network is
/// contacted.
///
/// Announcements are public signed pkarr/BEP44 mutable records keyed by the
/// endpoint's Ed25519 identity, so enabling discovery exposes the node's
/// current direct IP addresses to DHT observers. It does not publish private
/// swarm membership or grant access; secret-derived lookup keys and encrypted
/// private swarm records are deferred to the private swarm phase.
///
/// `republish_interval` must be shorter than `max_record_age`, and all
/// durations must be non-zero.
#[derive(Debug, Clone)]
pub struct DhtDiscoveryConfig {
    /// DHT bootstrap nodes used for discovery only. Empty selects defaults.
    pub bootstrap_nodes: Vec<String>,
    /// Whether this node publishes its own signed direct-address announcement.
    pub publish: bool,
    /// Maximum accepted age of a signed announcement.
    pub max_record_age: Duration,
    /// Timeout for a single DHT resolution attempt.
    pub resolve_timeout: Duration,
    /// How often a successfully published announcement is refreshed.
    pub republish_interval: Duration,
}

impl Default for DhtDiscoveryConfig {
    fn default() -> Self {
        Self {
            bootstrap_nodes: Vec::new(),
            publish: true,
            max_record_age: DEFAULT_MAX_RECORD_AGE,
            resolve_timeout: DEFAULT_RESOLVE_TIMEOUT,
            republish_interval: DEFAULT_REPUBLISH_INTERVAL,
        }
    }
}

impl DhtDiscoveryConfig {
    /// Creates a configuration with the default expiry and timeout policy.
    pub fn new() -> Self {
        Self::default()
    }

    /// Replaces the DHT bootstrap nodes used for discovery.
    pub fn with_bootstrap_nodes<I, S>(mut self, nodes: I) -> Self
    where
        I: IntoIterator<Item = S>,
        S: Into<String>,
    {
        self.bootstrap_nodes = nodes.into_iter().map(Into::into).collect();
        self
    }

    /// Enables or disables publishing this node's own announcement.
    pub fn with_publish(mut self, publish: bool) -> Self {
        self.publish = publish;
        self
    }

    /// Sets the maximum accepted age of a peer's signed announcement.
    pub fn with_max_record_age(mut self, max_record_age: Duration) -> Self {
        self.max_record_age = max_record_age;
        self
    }

    /// Sets the timeout for one DHT resolution attempt.
    pub fn with_resolve_timeout(mut self, resolve_timeout: Duration) -> Self {
        self.resolve_timeout = resolve_timeout;
        self
    }

    /// Sets how often a successfully published announcement is refreshed.
    pub fn with_republish_interval(mut self, republish_interval: Duration) -> Self {
        self.republish_interval = republish_interval;
        self
    }
}

pub(crate) fn build_dht(config: &DhtDiscoveryConfig) -> Result<Dht> {
    if config.max_record_age.is_zero()
        || config.resolve_timeout.is_zero()
        || config.republish_interval.is_zero()
    {
        return Err(P2pError::Discovery(
            "discovery durations must be greater than zero".into(),
        ));
    }
    if config.republish_interval >= config.max_record_age {
        return Err(P2pError::Discovery(
            "republish interval must be shorter than max record age".into(),
        ));
    }

    let mut builder = DhtBuilder::default();
    if !config.bootstrap_nodes.is_empty() {
        builder.bootstrap(&config.bootstrap_nodes);
    }
    builder
        .build()
        .map_err(|err| P2pError::Discovery(format!("failed to start Mainline DHT client: {err}")))
}

#[derive(Debug, Clone)]
pub(crate) struct DhtDiscovery {
    inner: Arc<Inner>,
}

#[derive(Debug)]
struct Inner {
    dht: Dht,
    trust: TrustStore,
    identity: Option<SecretKey>,
    max_record_age: Duration,
    resolve_timeout: Duration,
    republish_interval: Duration,
    publish_task: Mutex<Option<JoinHandle<()>>>,
}

impl Drop for Inner {
    fn drop(&mut self) {
        let Ok(mut task) = self.publish_task.lock() else {
            return;
        };
        if let Some(handle) = task.take() {
            handle.abort();
        }
    }
}

impl DhtDiscovery {
    pub(crate) fn new(
        dht: Dht,
        config: &DhtDiscoveryConfig,
        identity: SecretKey,
        trust: TrustStore,
    ) -> Self {
        Self {
            inner: Arc::new(Inner {
                dht,
                trust,
                identity: config.publish.then_some(identity),
                max_record_age: config.max_record_age,
                resolve_timeout: config.resolve_timeout,
                republish_interval: config.republish_interval,
                publish_task: Mutex::new(None),
            }),
        }
    }

    pub(crate) async fn resolve_direct(&self, peer_id: PeerId) -> Result<DirectAddress> {
        self.inner.resolve_direct(peer_id).await
    }
}

impl Inner {
    async fn resolve_direct(&self, peer_id: PeerId) -> Result<DirectAddress> {
        if !self.trust.is_trusted(peer_id) {
            return Err(P2pError::UntrustedPeer(peer_id));
        }

        let key = peer_id.to_bytes();
        let lookup = self.dht.get_mutable_most_recent(&key, None);
        let item = match tokio::time::timeout(self.resolve_timeout, lookup).await {
            Ok(Ok(Some(item))) => item,
            Ok(Ok(None)) => return Err(P2pError::PeerNotFound(peer_id)),
            Ok(Err(err)) => {
                return Err(P2pError::Discovery(format!(
                    "Mainline DHT lookup failed: {err}"
                )))
            }
            Err(_) => return Err(P2pError::DiscoveryTimeout(peer_id)),
        };

        decode_announcement(&item, peer_id, unix_now_micros(), self.max_record_age)
    }
}

impl AddressLookup for DhtDiscovery {
    fn publish(&self, data: &EndpointData) {
        let Some(identity) = self.inner.identity.clone() else {
            return;
        };

        let socket_addrs: Vec<SocketAddr> = data
            .ip_addrs()
            .copied()
            .filter(|addr| is_valid_direct_addr(*addr))
            .collect();
        if socket_addrs.is_empty() {
            return;
        }

        let dht = self.inner.dht.clone();
        let republish_interval = self.inner.republish_interval;
        let handle = tokio::spawn(publish_loop(
            dht,
            identity,
            socket_addrs,
            republish_interval,
        ));

        match self.inner.publish_task.lock() {
            Ok(mut slot) => {
                if let Some(previous) = slot.replace(handle) {
                    previous.abort();
                }
            }
            Err(_) => handle.abort(),
        }
    }

    fn resolve(
        &self,
        endpoint_id: EndpointId,
    ) -> Option<BoxStream<std::result::Result<LookupItem, LookupError>>> {
        let discovery = self.clone();
        let peer_id = PeerId::from_endpoint_id(endpoint_id);
        let stream = n0_future::stream::once_future(async move {
            match discovery.resolve_direct(peer_id).await {
                Ok(address) => Some(Ok(lookup_item_from_address(address))),
                Err(P2pError::PeerNotFound(_)) => None,
                Err(err) => Some(Err(LookupError::from_err(PROVENANCE, err))),
            }
        })
        .filter_map(std::convert::identity)
        .boxed();
        Some(stream)
    }
}

async fn publish_loop(
    dht: Dht,
    identity: SecretKey,
    socket_addrs: Vec<SocketAddr>,
    republish_interval: Duration,
) {
    if dht
        .info()
        .await
        .is_ok_and(|info| info.routing_table_size() == 0)
    {
        let _ = dht.bootstrapped().await;
    }

    let mut retry_delay = INITIAL_RETRY_DELAY;
    loop {
        let Some(item) = announcement_item(&identity, &socket_addrs) else {
            return;
        };
        match dht.put_mutable(item, None).await {
            Ok(_) => {
                retry_delay = INITIAL_RETRY_DELAY;
                tokio::time::sleep(republish_interval).await;
            }
            Err(_) => {
                tokio::time::sleep(retry_delay).await;
                retry_delay = (retry_delay * 2).min(MAX_RETRY_DELAY);
            }
        }
    }
}

fn announcement_item(identity: &SecretKey, socket_addrs: &[SocketAddr]) -> Option<MutableItem> {
    let direct_data = EndpointData::new(
        socket_addrs
            .iter()
            .copied()
            .map(TransportAddr::Ip)
            .collect(),
    );
    let info = EndpointInfo::from_parts(identity.public(), direct_data);
    let packet = info
        .to_pkarr_signed_packet(identity, ANNOUNCEMENT_TTL_SECS)
        .ok()?;
    Some(signed_packet_to_mutable_item(&packet))
}

fn signed_packet_to_mutable_item(packet: &SignedPacket) -> MutableItem {
    MutableItem::new_signed_unchecked(
        *packet.public_key().as_bytes(),
        packet.signature().to_bytes(),
        packet.encoded_packet(),
        packet.timestamp().as_micros() as i64,
        None,
    )
}

fn lookup_item_from_address(address: DirectAddress) -> LookupItem {
    let data = EndpointData::new(
        address
            .socket_addrs
            .into_iter()
            .map(TransportAddr::Ip)
            .collect(),
    );
    let info = EndpointInfo::from_parts(address.peer_id.as_endpoint_id(), data);
    LookupItem::new(info, PROVENANCE, None)
}

fn decode_announcement(
    item: &MutableItem,
    expected: PeerId,
    now_micros: u64,
    max_record_age: Duration,
) -> Result<DirectAddress> {
    let actual = PeerId::from_bytes(*item.key()).map_err(|err| {
        P2pError::InvalidAnnouncement(format!("invalid announcement signing key: {err}"))
    })?;
    if actual != expected {
        return Err(P2pError::IdentityMismatch { expected, actual });
    }

    let seq = item.seq();
    if seq <= 0 {
        return Err(P2pError::InvalidAnnouncement(
            "announcement timestamp is not positive".into(),
        ));
    }
    let timestamp_micros = u64::try_from(seq).map_err(|_| {
        P2pError::InvalidAnnouncement("announcement timestamp is out of range".into())
    })?;
    let max_age_micros = u64::try_from(max_record_age.as_micros()).unwrap_or(u64::MAX);
    if now_micros.saturating_sub(timestamp_micros) > max_age_micros {
        return Err(P2pError::InvalidAnnouncement(
            "announcement has expired".into(),
        ));
    }
    if timestamp_micros > now_micros.saturating_add(MAX_FUTURE_SKEW_MICROS) {
        return Err(P2pError::InvalidAnnouncement(
            "announcement timestamp is too far in the future".into(),
        ));
    }

    let packet = SignedPacket::from_parts_unchecked(
        item.key(),
        item.signature(),
        Timestamp::from_micros(timestamp_micros),
        item.value(),
    )
    .map_err(|err| P2pError::InvalidAnnouncement(format!("invalid signed announcement: {err}")))?;
    let packet = SignedPacket::from_bytes(packet.as_bytes()).map_err(|err| {
        P2pError::InvalidAnnouncement(format!("announcement signature is invalid: {err}"))
    })?;
    let info = EndpointInfo::from_pkarr_signed_packet(&packet).map_err(|err| {
        P2pError::InvalidAnnouncement(format!("invalid endpoint announcement: {err}"))
    })?;
    let announced_peer = PeerId::from_endpoint_id(info.endpoint_id);
    if announced_peer != expected {
        return Err(P2pError::IdentityMismatch {
            expected,
            actual: announced_peer,
        });
    }

    direct_address_from_info(expected, &info)
}

fn direct_address_from_info(peer_id: PeerId, info: &EndpointInfo) -> Result<DirectAddress> {
    let mut socket_addrs = Vec::new();
    for addr in info.data.addrs() {
        match addr {
            TransportAddr::Ip(addr) => {
                if !is_valid_direct_addr(*addr) {
                    return Err(P2pError::InvalidAnnouncement(format!(
                        "announcement contains unusable direct address {addr}"
                    )));
                }
                socket_addrs.push(*addr);
            }
            TransportAddr::Relay(_) => {
                return Err(P2pError::InvalidAnnouncement(
                    "announcements containing relay addresses are rejected".into(),
                ));
            }
            TransportAddr::Custom(_) => {
                return Err(P2pError::InvalidAnnouncement(
                    "announcements containing custom transport addresses are rejected".into(),
                ));
            }
            _ => {
                return Err(P2pError::InvalidAnnouncement(
                    "announcements containing unsupported addresses are rejected".into(),
                ));
            }
        }
    }
    if socket_addrs.is_empty() {
        return Err(P2pError::InvalidAnnouncement(
            "announcement contains no direct addresses".into(),
        ));
    }
    Ok(DirectAddress::new(peer_id, socket_addrs))
}

fn is_valid_direct_addr(addr: SocketAddr) -> bool {
    if addr.port() == 0 {
        return false;
    }
    match addr.ip() {
        IpAddr::V4(ip) => !ip.is_unspecified() && !ip.is_multicast() && !ip.is_broadcast(),
        IpAddr::V6(ip) => !ip.is_unspecified() && !ip.is_multicast(),
    }
}

fn unix_now_micros() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| u64::try_from(duration.as_micros()).unwrap_or(u64::MAX))
        .unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;
    use iroh::RelayUrl;

    fn direct_addr(port: u16) -> SocketAddr {
        SocketAddr::from(([127, 0, 0, 1], port))
    }

    fn valid_item(identity: &SecretKey, data: EndpointData) -> MutableItem {
        let info = EndpointInfo::from_parts(identity.public(), data);
        let packet = info
            .to_pkarr_signed_packet(identity, ANNOUNCEMENT_TTL_SECS)
            .expect("sign packet");
        signed_packet_to_mutable_item(&packet)
    }

    fn peer_id(identity: &SecretKey) -> PeerId {
        PeerId::from_endpoint_id(identity.public())
    }

    #[test]
    fn valid_direct_announcement_resolves() {
        let identity = SecretKey::generate();
        let expected = peer_id(&identity);
        let item = valid_item(
            &identity,
            EndpointData::new(vec![TransportAddr::Ip(direct_addr(4000))]),
        );
        let resolved =
            decode_announcement(&item, expected, unix_now_micros(), Duration::from_secs(60))
                .expect("valid announcement");
        assert_eq!(resolved.peer_id, expected);
        assert_eq!(resolved.socket_addrs, vec![direct_addr(4000)]);
    }

    #[test]
    fn relay_or_custom_announcement_is_rejected() {
        let identity = SecretKey::generate();
        let expected = peer_id(&identity);
        let relay: RelayUrl = "https://relay.example.invalid".parse().expect("relay url");
        let item = valid_item(
            &identity,
            EndpointData::new(vec![
                TransportAddr::Ip(direct_addr(4000)),
                TransportAddr::Relay(relay),
            ]),
        );
        let error =
            decode_announcement(&item, expected, unix_now_micros(), Duration::from_secs(60))
                .expect_err("relay announcement must be rejected");
        assert!(matches!(error, P2pError::InvalidAnnouncement(_)));
    }

    #[test]
    fn expired_and_future_announcements_are_rejected() {
        let identity = SecretKey::generate();
        let expected = peer_id(&identity);
        let item = valid_item(
            &identity,
            EndpointData::new(vec![TransportAddr::Ip(direct_addr(4000))]),
        );
        let now = unix_now_micros();
        let expired = decode_announcement(
            &item,
            expected,
            now.saturating_add(Duration::from_secs(600).as_micros() as u64),
            Duration::from_secs(60),
        )
        .expect_err("expired announcement must be rejected");
        assert!(matches!(expired, P2pError::InvalidAnnouncement(_)));

        let future = decode_announcement(
            &item,
            expected,
            now.saturating_sub(Duration::from_secs(600).as_micros() as u64),
            Duration::from_secs(60),
        )
        .expect_err("future announcement must be rejected");
        assert!(matches!(future, P2pError::InvalidAnnouncement(_)));
    }

    #[test]
    fn malformed_and_wrong_identity_announcements_are_rejected() {
        let identity = SecretKey::generate();
        let expected = peer_id(&identity);
        let other = SecretKey::generate();
        let now = unix_now_micros();
        let malformed = MutableItem::new_signed_unchecked(
            *identity.public().as_bytes(),
            [0u8; 64],
            b"not a signed dns packet",
            i64::try_from(now).expect("timestamp fits i64"),
            None,
        );
        let error = decode_announcement(&malformed, expected, now, Duration::from_secs(60))
            .expect_err("malformed announcement must be rejected");
        assert!(matches!(error, P2pError::InvalidAnnouncement(_)));

        let item = valid_item(
            &identity,
            EndpointData::new(vec![TransportAddr::Ip(direct_addr(4000))]),
        );
        let wrong = decode_announcement(&item, peer_id(&other), now, Duration::from_secs(60))
            .expect_err("wrong identity announcement must be rejected");
        assert!(matches!(wrong, P2pError::IdentityMismatch { .. }));
    }

    #[test]
    fn unusable_direct_addresses_are_rejected() {
        assert!(!is_valid_direct_addr(direct_addr(0)));
        assert!(!is_valid_direct_addr(SocketAddr::from((
            [0, 0, 0, 0],
            4000
        ))));
        assert!(!is_valid_direct_addr(SocketAddr::from((
            [224, 0, 0, 1],
            4000
        ))));
        assert!(is_valid_direct_addr(direct_addr(4000)));
    }

    #[test]
    fn invalid_discovery_durations_are_rejected() {
        let zero = DhtDiscoveryConfig::new()
            .with_resolve_timeout(Duration::ZERO)
            .with_bootstrap_nodes(Vec::<String>::new());
        assert!(matches!(build_dht(&zero), Err(P2pError::Discovery(_))));

        let stale = DhtDiscoveryConfig::new()
            .with_max_record_age(Duration::from_secs(60))
            .with_republish_interval(Duration::from_secs(60))
            .with_bootstrap_nodes(Vec::<String>::new());
        assert!(matches!(build_dht(&stale), Err(P2pError::Discovery(_))));
    }
}
