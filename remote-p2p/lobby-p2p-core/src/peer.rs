use std::fmt;
use std::str::FromStr;

use iroh::EndpointId;

use crate::error::{P2pError, Result};

/// A trusted-device identifier derived from an Ed25519 public key.
///
/// `PeerId` is the hex rendering of an Iroh endpoint identity. Two endpoints
/// must present the same `PeerId` during the authenticated QUIC handshake to
/// be accepted by the trust policy.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct PeerId(EndpointId);

impl PeerId {
    /// Parses a hex or base32 encoded endpoint identity.
    pub fn parse(value: &str) -> Result<Self> {
        value
            .parse::<EndpointId>()
            .map(Self)
            .map_err(|err| P2pError::InvalidPeerId(format!("{value}: {err}")))
    }

    /// Constructs a peer id from the raw 32-byte Ed25519 public key.
    pub fn from_bytes(bytes: [u8; 32]) -> Result<Self> {
        EndpointId::from_bytes(&bytes)
            .map(Self)
            .map_err(|err| P2pError::InvalidPeerId(err.to_string()))
    }

    /// Returns the raw 32-byte Ed25519 public key.
    pub fn to_bytes(self) -> [u8; 32] {
        *self.0.as_bytes()
    }

    pub(crate) fn as_endpoint_id(self) -> EndpointId {
        self.0
    }

    pub(crate) fn from_endpoint_id(id: EndpointId) -> Self {
        Self(id)
    }
}

impl fmt::Debug for PeerId {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_tuple("PeerId").field(&self.0.to_string()).finish()
    }
}

impl fmt::Display for PeerId {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        fmt::Display::fmt(&self.0, f)
    }
}

impl FromStr for PeerId {
    type Err = P2pError;

    fn from_str(value: &str) -> Result<Self> {
        Self::parse(value)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn peer_id_round_trips_through_hex_and_bytes() {
        let bytes = *iroh::SecretKey::generate().public().as_bytes();
        let peer_id = PeerId::from_bytes(bytes).expect("valid key bytes");
        assert_eq!(peer_id.to_bytes(), bytes);

        let parsed = PeerId::parse(&peer_id.to_string()).expect("display output parses");
        assert_eq!(parsed, peer_id);
    }

    #[test]
    fn peer_id_rejects_invalid_input() {
        assert!(matches!(
            PeerId::parse("not-a-peer-id"),
            Err(P2pError::InvalidPeerId(_))
        ));
    }
}
