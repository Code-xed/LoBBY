//! Direct, relay-free P2P transport primitives for LoBBY.
//!
//! This crate is the first slice of the experimental LoBBY Remote P2P engine.
//! It establishes authenticated, direct-only Iroh/QUIC connections between
//! explicitly trusted endpoint identities, supports optional Mainline DHT
//! discovery for trusted peers, and exposes a small framed request protocol
//! (currently ping/pong) over bidirectional streams.

mod connectivity;
mod discovery;
mod error;
mod node;
mod pairing;
mod peer;
mod protocol;
mod swarm;
mod transfer;
mod trust;

pub use connectivity::{
    order_direct_candidates, AddressClass, ClassifiedAddress, ConnectivityAttempt,
    ConnectivityConfig, ConnectivityReport,
};
pub use discovery::DhtDiscoveryConfig;
pub use error::{P2pError, Result};
pub use node::{
    DirectAddress, IncomingTransferOffer, NodeConfig, OfferStatus, OfferStatusUpdate, P2pNode,
    PeerConnection, PeerProfile, PingReply,
};
pub use pairing::{inspect_invitation, InvitationInfo};
pub use peer::PeerId;
pub use protocol::{ALPN, MAX_PAYLOAD_LEN, PAIR_ALPN};
pub use swarm::{
    select_rarest_first, SwarmDownloadReport, SwarmPlanItem, SwarmRecord, SwarmSecret,
};
pub use transfer::{
    sanitize_file_name, DownloadReport, FileManifest, ShareRegistry, TransferHandle,
    TransferProgress, DEFAULT_CHUNK_SIZE,
};
pub use trust::{RevokedPeer, TrustSnapshot, TrustedDevice, TRUST_SNAPSHOT_VERSION};
