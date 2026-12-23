use crate::peer::PeerId;

/// Errors returned by the LoBBY direct P2P engine.
#[derive(Debug, thiserror::Error)]
pub enum P2pError {
    #[error("invalid peer id: {0}")]
    InvalidPeerId(String),
    #[error("invalid address: {0}")]
    InvalidAddress(String),
    #[error("peer is not trusted: {0}")]
    UntrustedPeer(PeerId),
    #[error("peer identity mismatch: expected {expected}, got {actual}")]
    IdentityMismatch { expected: PeerId, actual: PeerId },
    #[error("endpoint error: {0}")]
    Endpoint(String),
    #[error("connection error: {0}")]
    Connection(String),
    #[error("transport error: {0}")]
    Transport(String),
    #[error("protocol error: {0}")]
    Protocol(String),
    #[error("invalid invitation: {0}")]
    InvalidInvitation(String),
    #[error("invitation has expired")]
    InvitationExpired,
    #[error("invitation has already been used")]
    InvitationAlreadyUsed,
    #[error("pairing rejected: {0}")]
    PairingRejected(String),
    #[error("invalid trust snapshot: {0}")]
    InvalidTrustSnapshot(String),
    #[error("peer discovery is disabled")]
    DiscoveryDisabled,
    #[error("peer not found in discovery: {0}")]
    PeerNotFound(PeerId),
    #[error("peer discovery timed out: {0}")]
    DiscoveryTimeout(PeerId),
    #[error("peer discovery failed: {0}")]
    Discovery(String),
    #[error("invalid peer announcement: {0}")]
    InvalidAnnouncement(String),
    #[error("no direct route available: {0}")]
    NoDirectRoute(String),
    #[error("integrity verification failed: {0}")]
    Integrity(String),
    #[error("transfer error: {0}")]
    Transfer(String),
    #[error("swarm error: {0}")]
    Swarm(String),
}

/// Convenience result type for the LoBBY direct P2P engine.
pub type Result<T> = std::result::Result<T, P2pError>;
