//! Private swarm discovery keys, encrypted announcements, and rarest-first
//! multi-source chunk scheduling.
//!
//! Private swarms never publish plaintext membership or file metadata on the
//! DHT. Both the opaque lookup key and the AEAD record encryption key are
//! domain-separated BLAKE3 derivations from a shared 32-byte [`SwarmSecret`].
//! Records are sealed with ChaCha20-Poly1305 so observers without the secret
//! cannot read peer identities, socket addresses, or availability bitmaps.

use std::net::SocketAddr;
use std::path::PathBuf;

use chacha20poly1305::aead::{Aead, KeyInit};
use chacha20poly1305::{ChaCha20Poly1305, Nonce};
use iroh::SecretKey;

use crate::error::{P2pError, Result};
use crate::peer::PeerId;

const LOOKUP_KEY_CONTEXT: &str = "lobby-p2p-swarm-lookup-v1";
const RECORD_KEY_CONTEXT: &str = "lobby-p2p-swarm-record-v1";
const RECORD_MAGIC: &[u8; 8] = b"LBBYSWM1";
const RECORD_VERSION: u8 = 1;
const NONCE_LEN: usize = 12;
const MAX_SWARM_ADDRS: usize = 32;
const MAX_SWARM_CHUNKS: usize = 524_288;

/// Shared 32-byte secret identifying and protecting a private swarm.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SwarmSecret([u8; 32]);

impl SwarmSecret {
    pub fn generate() -> Self {
        Self(SecretKey::generate().to_bytes())
    }

    pub fn from_bytes(bytes: [u8; 32]) -> Self {
        Self(bytes)
    }

    pub fn as_bytes(&self) -> &[u8; 32] {
        &self.0
    }

    /// Opaque, secret-derived lookup key safe to use for DHT rendezvous.
    pub fn lookup_key(&self) -> [u8; 32] {
        let derived = blake3::derive_key(LOOKUP_KEY_CONTEXT, &self.0);
        *blake3::hash(&derived).as_bytes()
    }

    fn record_key(&self) -> [u8; 32] {
        blake3::derive_key(RECORD_KEY_CONTEXT, &self.0)
    }
}

/// Encrypted private-swarm peer announcement.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SwarmRecord {
    pub peer_id: PeerId,
    pub root_hash: [u8; 32],
    pub socket_addrs: Vec<SocketAddr>,
    pub timestamp_unix_secs: u64,
    pub availability: Vec<bool>,
}

impl SwarmRecord {
    /// Serializes and AEAD-encrypts this record with `secret`.
    pub fn seal(&self, secret: &SwarmSecret) -> Result<Vec<u8>> {
        let plaintext = self.encode()?;
        let key = secret.record_key();
        let cipher = ChaCha20Poly1305::new_from_slice(&key)
            .map_err(|err| P2pError::Swarm(format!("invalid swarm cipher key: {err}")))?;
        let random = SecretKey::generate().to_bytes();
        let mut nonce_bytes = [0u8; NONCE_LEN];
        nonce_bytes.copy_from_slice(&random[..NONCE_LEN]);
        let ciphertext = cipher
            .encrypt(Nonce::from_slice(&nonce_bytes), plaintext.as_ref())
            .map_err(|err| P2pError::Swarm(format!("failed to encrypt swarm record: {err}")))?;
        let mut sealed = Vec::with_capacity(NONCE_LEN + ciphertext.len());
        sealed.extend_from_slice(&nonce_bytes);
        sealed.extend_from_slice(&ciphertext);
        Ok(sealed)
    }

    /// Decrypts and validates a sealed private-swarm record using `secret`.
    pub fn open(secret: &SwarmSecret, sealed: &[u8]) -> Result<Self> {
        if sealed.len() <= NONCE_LEN {
            return Err(P2pError::Swarm("sealed swarm record is truncated".into()));
        }
        let (nonce_bytes, ciphertext) = sealed.split_at(NONCE_LEN);
        let key = secret.record_key();
        let cipher = ChaCha20Poly1305::new_from_slice(&key)
            .map_err(|err| P2pError::Swarm(format!("invalid swarm cipher key: {err}")))?;
        let plaintext = cipher
            .decrypt(Nonce::from_slice(nonce_bytes), ciphertext)
            .map_err(|_| {
                P2pError::Swarm("swarm record decryption failed (wrong secret or tampered)".into())
            })?;
        Self::decode(&plaintext)
    }

    fn encode(&self) -> Result<Vec<u8>> {
        if self.socket_addrs.len() > MAX_SWARM_ADDRS {
            return Err(P2pError::Swarm("too many addresses in swarm record".into()));
        }
        if self.availability.len() > MAX_SWARM_CHUNKS {
            return Err(P2pError::Swarm("too many chunks in swarm record".into()));
        }
        let bitmap = encode_bitmap(&self.availability);
        let mut out = Vec::new();
        out.extend_from_slice(RECORD_MAGIC);
        out.push(RECORD_VERSION);
        out.extend_from_slice(&self.peer_id.to_bytes());
        out.extend_from_slice(&self.root_hash);
        out.extend_from_slice(&self.timestamp_unix_secs.to_be_bytes());
        out.push(self.socket_addrs.len() as u8);
        for addr in &self.socket_addrs {
            let text = addr.to_string();
            let bytes = text.as_bytes();
            let len = u8::try_from(bytes.len())
                .map_err(|_| P2pError::Swarm("socket address text too long".into()))?;
            out.push(len);
            out.extend_from_slice(bytes);
        }
        out.extend_from_slice(&(self.availability.len() as u32).to_be_bytes());
        out.extend_from_slice(&bitmap);
        Ok(out)
    }

    fn decode(body: &[u8]) -> Result<Self> {
        let mut cursor = 0usize;
        let take = |len: usize, cur: &mut usize| -> Result<&[u8]> {
            let end = cur
                .checked_add(len)
                .ok_or_else(|| P2pError::Swarm("swarm record offset overflow".into()))?;
            let slice = body
                .get(*cur..end)
                .ok_or_else(|| P2pError::Swarm("swarm record is truncated".into()))?;
            *cur = end;
            Ok(slice)
        };
        if take(RECORD_MAGIC.len(), &mut cursor)? != RECORD_MAGIC {
            return Err(P2pError::Swarm("invalid swarm record magic".into()));
        }
        if take(1, &mut cursor)?[0] != RECORD_VERSION {
            return Err(P2pError::Swarm("unsupported swarm record version".into()));
        }
        let mut peer_bytes = [0u8; 32];
        peer_bytes.copy_from_slice(take(32, &mut cursor)?);
        let peer_id = PeerId::from_bytes(peer_bytes)?;
        let mut root_hash = [0u8; 32];
        root_hash.copy_from_slice(take(32, &mut cursor)?);
        let ts_bytes = take(8, &mut cursor)?;
        let timestamp_unix_secs = u64::from_be_bytes(
            ts_bytes
                .try_into()
                .map_err(|_| P2pError::Swarm("invalid swarm timestamp".into()))?,
        );
        let addr_count = take(1, &mut cursor)?[0] as usize;
        if addr_count > MAX_SWARM_ADDRS {
            return Err(P2pError::Swarm("too many addresses in swarm record".into()));
        }
        let mut socket_addrs = Vec::with_capacity(addr_count);
        for _ in 0..addr_count {
            let len = take(1, &mut cursor)?[0] as usize;
            let text = std::str::from_utf8(take(len, &mut cursor)?)
                .map_err(|_| P2pError::Swarm("invalid UTF-8 address in swarm record".into()))?;
            let addr: SocketAddr = text
                .parse()
                .map_err(|_| P2pError::Swarm("invalid socket address in swarm record".into()))?;
            socket_addrs.push(addr);
        }
        let count_bytes = take(4, &mut cursor)?;
        let chunk_count = u32::from_be_bytes(
            count_bytes
                .try_into()
                .map_err(|_| P2pError::Swarm("invalid swarm chunk count".into()))?,
        ) as usize;
        if chunk_count > MAX_SWARM_CHUNKS {
            return Err(P2pError::Swarm("too many chunks in swarm record".into()));
        }
        let bitmap_bytes = take(chunk_count.div_ceil(8), &mut cursor)?;
        let availability = decode_bitmap(chunk_count, bitmap_bytes)?;
        if cursor != body.len() {
            return Err(P2pError::Swarm("swarm record has trailing bytes".into()));
        }
        Ok(Self {
            peer_id,
            root_hash,
            socket_addrs,
            timestamp_unix_secs,
            availability,
        })
    }
}

/// One planned chunk fetch pairing a chunk index with candidate peer indices
/// ordered for balanced multi-source downloads.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SwarmPlanItem {
    pub chunk_index: usize,
    pub peer_order: Vec<usize>,
}

/// Summary returned after a verified multi-source swarm download.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SwarmDownloadReport {
    pub output_path: PathBuf,
    pub root_hash: [u8; 32],
    pub file_size: u64,
    pub total_chunks: usize,
    pub resumed_chunks: usize,
    pub downloaded_chunks: usize,
    pub per_peer_chunks: Vec<(PeerId, usize)>,
    pub seeded: bool,
}

/// Packs a boolean chunk bitmap into compact bytes (LSB first per byte).
pub(crate) fn encode_bitmap(bits: &[bool]) -> Vec<u8> {
    let mut out = vec![0u8; bits.len().div_ceil(8)];
    for (index, flag) in bits.iter().enumerate() {
        if *flag {
            out[index / 8] |= 1u8 << (index % 8);
        }
    }
    out
}

/// Unpacks `chunk_count` booleans from a packed bitmap slice.
pub(crate) fn decode_bitmap(chunk_count: usize, bytes: &[u8]) -> Result<Vec<bool>> {
    let expected_len = chunk_count.div_ceil(8);
    if bytes.len() != expected_len {
        return Err(P2pError::Protocol(format!(
            "bitmap length mismatch: expected {expected_len}, got {}",
            bytes.len()
        )));
    }
    let mut bits = Vec::with_capacity(chunk_count);
    for index in 0..chunk_count {
        bits.push((bytes[index / 8] & (1u8 << (index % 8))) != 0);
    }
    Ok(bits)
}

/// Schedules missing chunks rarest-first across all peers holding each chunk,
/// rotating peer preference to spread load across sources.
pub fn select_rarest_first(completed: &[bool], peer_bitmaps: &[Vec<bool>]) -> Vec<SwarmPlanItem> {
    let mut ranked: Vec<(usize, usize, Vec<usize>)> = Vec::new();
    for (chunk_index, done) in completed.iter().enumerate() {
        if *done {
            continue;
        }
        let holders: Vec<usize> = peer_bitmaps
            .iter()
            .enumerate()
            .filter_map(|(peer_idx, bitmap)| {
                bitmap
                    .get(chunk_index)
                    .copied()
                    .filter(|available| *available)
                    .map(|_| peer_idx)
            })
            .collect();
        if !holders.is_empty() {
            ranked.push((holders.len(), chunk_index, holders));
        }
    }
    ranked.sort_by_key(|(rarity, chunk_index, _)| (*rarity, *chunk_index));

    let mut assigned = vec![0usize; peer_bitmaps.len()];
    ranked
        .into_iter()
        .map(|(_, chunk_index, mut holders)| {
            holders.sort_by_key(|&peer_idx| (assigned[peer_idx], peer_idx));
            if let Some(&chosen) = holders.first() {
                assigned[chosen] += 1;
            }
            SwarmPlanItem {
                chunk_index,
                peer_order: holders,
            }
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn swarm_secret_derives_opaque_lookup_key_and_seals_record() {
        let secret = SwarmSecret::generate();
        let other = SwarmSecret::generate();
        assert_ne!(secret.lookup_key(), *secret.as_bytes());
        assert_ne!(secret.lookup_key(), other.lookup_key());

        let key = SecretKey::generate();
        let peer_id = PeerId::from_endpoint_id(key.public());
        let record = SwarmRecord {
            peer_id,
            root_hash: [0xabu8; 32],
            socket_addrs: vec!["203.0.113.7:4100".parse().expect("addr")],
            timestamp_unix_secs: 1_700_000_000,
            availability: vec![true, false, true, true],
        };

        let sealed = record.seal(&secret).expect("seal");
        assert!(!sealed.windows(32).any(|w| w == peer_id.to_bytes()));
        assert!(!sealed.windows(32).any(|w| w == [0xabu8; 32]));

        let opened = SwarmRecord::open(&secret, &sealed).expect("open");
        assert_eq!(opened, record);
        assert!(SwarmRecord::open(&other, &sealed).is_err());

        let mut tampered = sealed;
        let last = tampered.last_mut().expect("non-empty");
        *last ^= 0x01;
        assert!(SwarmRecord::open(&secret, &tampered).is_err());
    }

    #[test]
    fn rarest_first_orders_scarce_chunks_and_balances_peers() {
        let completed = vec![true, false, false, false, false];
        // Chunk 1: peers 0,1 | Chunk 2: peer 1 only | Chunk 3: peers 0,1 | Chunk 4: none
        let peers = vec![
            vec![true, true, false, true, false],
            vec![true, true, true, true, false],
        ];
        let plan = select_rarest_first(&completed, &peers);
        assert_eq!(plan.len(), 3);
        assert_eq!(plan[0].chunk_index, 2);
        assert_eq!(plan[0].peer_order, vec![1]);
        // Chunk 2 assigned to peer 1 (count=1); chunk 1 picks peer 0 (count=0);
        // chunk 3 ties (1 vs 1) and breaks deterministically by peer index (0).
        assert_eq!(plan[1].chunk_index, 1);
        assert_eq!(plan[1].peer_order[0], 0);
        assert_eq!(plan[2].chunk_index, 3);
        assert_eq!(plan[2].peer_order[0], 0);
    }
}
