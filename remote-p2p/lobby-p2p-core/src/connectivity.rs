//! Direct-only NAT traversal configuration, candidate ordering, and diagnostics.
//!
//! Direct mode never enables TURN, relay, or circuit fallbacks. Candidate
//! ordering prefers globally reachable IPv6, then public IPv4, then private
//! LAN addresses, and finally loopback. When configured, optional router port
//! mapping (UPnP/PCP/NAT-PMP) is enabled through Iroh while keeping relay
//! transports cleared and disabled.

use std::collections::HashSet;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};
use std::time::Duration;

use crate::error::{P2pError, Result};

const DEFAULT_HOLE_PUNCH_ATTEMPTS: u32 = 4;
const DEFAULT_HOLE_PUNCH_INTERVAL: Duration = Duration::from_millis(250);
const DEFAULT_ATTEMPT_TIMEOUT: Duration = Duration::from_secs(2);
const DEFAULT_TOTAL_TIMEOUT: Duration = Duration::from_secs(8);

/// Reachability class assigned to a direct UDP candidate address.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum AddressClass {
    GlobalIpv6,
    PublicIpv4,
    PrivateIpv6,
    PrivateIpv4,
    Loopback,
}

impl AddressClass {
    /// Lower values are dialed first during direct-only traversal.
    pub fn priority(self) -> u8 {
        match self {
            Self::GlobalIpv6 => 0,
            Self::PublicIpv4 => 1,
            Self::PrivateIpv6 => 2,
            Self::PrivateIpv4 => 3,
            Self::Loopback => 4,
        }
    }
}

/// A direct socket address tagged with its reachability class.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct ClassifiedAddress {
    pub socket_addr: SocketAddr,
    pub class: AddressClass,
}

/// Configuration for direct-only NAT traversal attempts.
///
/// `enable_portmapper` defaults to `false` so local-only and offline nodes do
/// not broadcast UPnP/PCP/NAT-PMP discovery packets unless explicitly opted in.
/// Enabling it never enables any relay fallback.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ConnectivityConfig {
    /// Opt-in router port mapping (UPnP, PCP, NAT-PMP) via Iroh.
    pub enable_portmapper: bool,
    /// Number of coordinated simultaneous-open dial rounds before failing closed.
    pub hole_punch_attempts: u32,
    /// Delay between rounds when a direct attempt fails.
    pub hole_punch_interval: Duration,
    /// Timeout applied to each individual candidate dial.
    pub attempt_timeout: Duration,
    /// Overall timeout covering all rounds for one connect call.
    pub total_timeout: Duration,
}

impl Default for ConnectivityConfig {
    fn default() -> Self {
        Self {
            enable_portmapper: false,
            hole_punch_attempts: DEFAULT_HOLE_PUNCH_ATTEMPTS,
            hole_punch_interval: DEFAULT_HOLE_PUNCH_INTERVAL,
            attempt_timeout: DEFAULT_ATTEMPT_TIMEOUT,
            total_timeout: DEFAULT_TOTAL_TIMEOUT,
        }
    }
}

impl ConnectivityConfig {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn with_portmapper(mut self, enabled: bool) -> Self {
        self.enable_portmapper = enabled;
        self
    }

    pub fn with_hole_punch_attempts(mut self, attempts: u32) -> Self {
        self.hole_punch_attempts = attempts;
        self
    }

    pub fn with_hole_punch_interval(mut self, interval: Duration) -> Self {
        self.hole_punch_interval = interval;
        self
    }

    pub fn with_attempt_timeout(mut self, timeout: Duration) -> Self {
        self.attempt_timeout = timeout;
        self
    }

    pub fn with_total_timeout(mut self, timeout: Duration) -> Self {
        self.total_timeout = timeout;
        self
    }

    pub fn validate(&self) -> Result<()> {
        if self.hole_punch_attempts == 0 {
            return Err(P2pError::InvalidAddress(
                "hole_punch_attempts must be at least 1".into(),
            ));
        }
        if self.attempt_timeout.is_zero() || self.total_timeout.is_zero() {
            return Err(P2pError::InvalidAddress(
                "connectivity timeouts must be greater than zero".into(),
            ));
        }
        if self.attempt_timeout > self.total_timeout {
            return Err(P2pError::InvalidAddress(
                "attempt_timeout must not exceed total_timeout".into(),
            ));
        }
        Ok(())
    }
}

/// Diagnostic outcome for a single direct candidate probe.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ConnectivityAttempt {
    pub addr: SocketAddr,
    pub class: AddressClass,
    pub round: u32,
    pub succeeded: bool,
    pub duration: Duration,
    pub error: Option<String>,
}

/// Summary of the direct-only NAT traversal negotiation for one connection.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ConnectivityReport {
    pub selected_addr: SocketAddr,
    pub selected_class: AddressClass,
    pub rounds_attempted: u32,
    pub attempts: Vec<ConnectivityAttempt>,
}

/// Returns whether a direct UDP socket address can be dialed safely.
pub fn is_usable_direct_addr(addr: SocketAddr) -> bool {
    if addr.port() == 0 {
        return false;
    }
    let ip = addr.ip();
    !ip.is_unspecified() && !ip.is_multicast()
}

/// Classifies a usable direct address using stable `std::net` checks.
pub fn classify_direct_addr(addr: SocketAddr) -> Option<AddressClass> {
    if !is_usable_direct_addr(addr) {
        return None;
    }
    Some(match addr.ip() {
        IpAddr::V4(ip) => classify_ipv4(ip),
        IpAddr::V6(ip) => classify_ipv6(ip),
    })
}

fn classify_ipv4(ip: Ipv4Addr) -> AddressClass {
    if ip.is_loopback() {
        return AddressClass::Loopback;
    }
    let octets = ip.octets();
    let is_cgnat = octets[0] == 100 && (octets[1] & 0b1100_0000) == 0b0100_0000;
    if ip.is_private() || ip.is_link_local() || is_cgnat {
        AddressClass::PrivateIpv4
    } else {
        AddressClass::PublicIpv4
    }
}

fn classify_ipv6(ip: Ipv6Addr) -> AddressClass {
    if ip.is_loopback() {
        return AddressClass::Loopback;
    }
    let segments = ip.segments();
    let is_ula = (segments[0] & 0xfe00) == 0xfc00;
    let is_link_local = (segments[0] & 0xffc0) == 0xfe80;
    if is_ula || is_link_local {
        AddressClass::PrivateIpv6
    } else {
        AddressClass::GlobalIpv6
    }
}

/// Filters unusable addresses, deduplicates, and orders candidates by priority.
pub fn order_direct_candidates(addrs: &[SocketAddr]) -> Vec<ClassifiedAddress> {
    let mut seen = HashSet::with_capacity(addrs.len());
    let mut candidates = Vec::with_capacity(addrs.len());
    for &addr in addrs {
        if !seen.insert(addr) {
            continue;
        }
        if let Some(class) = classify_direct_addr(addr) {
            candidates.push(ClassifiedAddress {
                socket_addr: addr,
                class,
            });
        }
    }
    candidates.sort_by_key(|candidate| candidate.class.priority());
    candidates
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn classifies_ipv4_and_ipv6_addresses() {
        let global_v6: SocketAddr = "[2001:db8::1]:4000".parse().expect("ipv6");
        let ula_v6: SocketAddr = "[fd00::1]:4000".parse().expect("ula");
        let link_v6: SocketAddr = "[fe80::1]:4000".parse().expect("link-local v6");
        let public_v4: SocketAddr = "198.51.100.7:4000".parse().expect("public v4");
        let lan_v4: SocketAddr = "192.168.1.20:4000".parse().expect("lan v4");
        let cgnat_v4: SocketAddr = "100.64.0.10:4000".parse().expect("cgnat v4");
        let loop_v4: SocketAddr = "127.0.0.1:4000".parse().expect("loop v4");
        let loop_v6: SocketAddr = "[::1]:4000".parse().expect("loop v6");

        assert_eq!(
            classify_direct_addr(global_v6),
            Some(AddressClass::GlobalIpv6)
        );
        assert_eq!(
            classify_direct_addr(ula_v6),
            Some(AddressClass::PrivateIpv6)
        );
        assert_eq!(
            classify_direct_addr(link_v6),
            Some(AddressClass::PrivateIpv6)
        );
        assert_eq!(
            classify_direct_addr(public_v4),
            Some(AddressClass::PublicIpv4)
        );
        assert_eq!(
            classify_direct_addr(lan_v4),
            Some(AddressClass::PrivateIpv4)
        );
        assert_eq!(
            classify_direct_addr(cgnat_v4),
            Some(AddressClass::PrivateIpv4)
        );
        assert_eq!(classify_direct_addr(loop_v4), Some(AddressClass::Loopback));
        assert_eq!(classify_direct_addr(loop_v6), Some(AddressClass::Loopback));
    }

    #[test]
    fn orders_deduplicates_and_filters_unusable_candidates() {
        let global_v6: SocketAddr = "[2001:db8::2]:4000".parse().expect("global v6");
        let public_v4: SocketAddr = "203.0.113.5:4000".parse().expect("public v4");
        let ula_v6: SocketAddr = "[fd12::1]:4000".parse().expect("ula v6");
        let lan_v4: SocketAddr = "10.0.0.5:4000".parse().expect("lan v4");
        let loop_v4: SocketAddr = "127.0.0.1:4000".parse().expect("loop v4");
        let port_zero: SocketAddr = "198.51.100.1:0".parse().expect("port zero");
        let unspecified: SocketAddr = "0.0.0.0:4000".parse().expect("unspecified");
        let multicast: SocketAddr = "224.0.0.1:4000".parse().expect("multicast");

        let ordered = order_direct_candidates(&[
            loop_v4,
            port_zero,
            lan_v4,
            unspecified,
            public_v4,
            multicast,
            ula_v6,
            global_v6,
            public_v4,
        ]);

        let classes: Vec<AddressClass> = ordered.iter().map(|c| c.class).collect();
        assert_eq!(
            classes,
            vec![
                AddressClass::GlobalIpv6,
                AddressClass::PublicIpv4,
                AddressClass::PrivateIpv6,
                AddressClass::PrivateIpv4,
                AddressClass::Loopback,
            ]
        );
        assert_eq!(ordered[0].socket_addr, global_v6);
    }

    #[test]
    fn validates_connectivity_config_bounds() {
        assert!(ConnectivityConfig::default().validate().is_ok());
        assert!(ConnectivityConfig::default()
            .with_hole_punch_attempts(0)
            .validate()
            .is_err());
        assert!(ConnectivityConfig::default()
            .with_attempt_timeout(Duration::ZERO)
            .validate()
            .is_err());
        assert!(ConnectivityConfig::default()
            .with_attempt_timeout(Duration::from_secs(10))
            .with_total_timeout(Duration::from_secs(5))
            .validate()
            .is_err());
    }
}
