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
    IdentityMismatch {
        expected: PeerId,
        actual: PeerId,
    },
    #[error("endpoint error: {0}")]
    Endpoint(String),
    #[error("connection error: {0}")]
    Connection(String),
    #[error("transport error: {0}")]
    Transport(String),
    #[error("protocol error: {0}")]
    Protocol(String),
}

/// Convenience result type for the LoBBY direct P2P engine.
pub type Result<T> = std::result::Result<T, P2pError>;
