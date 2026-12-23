//! Signed, content-addressed, resumable single-source BLAKE3 file transfers.
//!
//! Files are shared explicitly via [`ShareRegistry`] — remote peers never get
//! arbitrary filesystem access. Every manifest is Ed25519-signed by its owner,
//! carries the whole-file BLAKE3 root hash plus per-chunk BLAKE3 hashes, and
//! fits chunks inside the existing bounded `lobby-p2p/1` frame format.
//!
//! Downloads write verified chunks into a sibling `.lobby-part` file tracked
//! by an atomic `.lobby-state` bitmap so interrupted transfers resume without
//! re-fetching verified chunks. The complete file is re-hashed against the
//! manifest root hash before being atomically renamed into place.

use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};

use iroh::{SecretKey, Signature};

use crate::error::{P2pError, Result};
use crate::pairing::encode_hex;
use crate::peer::PeerId;
use crate::protocol::MAX_PAYLOAD_LEN;

/// Default transfer chunk size (32 KiB) so headers and data stay inside
/// `MAX_PAYLOAD_LEN` (64 KiB) without widening protocol frames.
pub const DEFAULT_CHUNK_SIZE: u32 = 32 * 1024;
const MAX_CHUNK_DATA_SIZE: usize = MAX_PAYLOAD_LEN - 36;
const MAX_FILE_NAME_LEN: usize = 255;
const MAX_MANIFEST_CHUNKS: usize = 524_288;
const MAX_MANIFEST_TOKEN_LEN: usize = 4 * 1024 * 1024;
const MANIFEST_PREFIX: &str = "lobby-file-v1:";
const MANIFEST_MAGIC: &[u8; 8] = b"LBBYMAN1";
const STATE_MAGIC: &[u8; 8] = b"LBBYPRT1";
const FORMAT_VERSION: u8 = 1;
const HASH_LEN: usize = 32;
const SIGNATURE_LEN: usize = Signature::LENGTH;

/// Signed content-addressed manifest describing a single shared file.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct FileManifest {
    pub owner: PeerId,
    pub file_name: String,
    pub file_size: u64,
    pub chunk_size: u32,
    pub root_hash: [u8; HASH_LEN],
    pub chunk_hashes: Vec<[u8; HASH_LEN]>,
    pub signature: [u8; SIGNATURE_LEN],
}

impl FileManifest {
    /// Builds and Ed25519-signs a manifest by hashing `path` with BLAKE3.
    pub fn sign_file(identity: &SecretKey, path: &Path, chunk_size: u32) -> Result<Self> {
        validate_chunk_size(chunk_size)?;
        let raw_name = path
            .file_name()
            .and_then(|name| name.to_str())
            .ok_or_else(|| P2pError::Transfer("shared file must have a valid UTF-8 name".into()))?;
        let file_name = sanitize_file_name(raw_name)?;
        let mut file = File::open(path)
            .map_err(|err| P2pError::Transfer(format!("failed to open shared file: {err}")))?;
        let file_size = file
            .metadata()
            .map_err(|err| P2pError::Transfer(format!("failed to read file metadata: {err}")))?
            .len();
        let expected_chunks = compute_chunk_count(file_size, chunk_size)?;
        let mut chunk_hashes = Vec::with_capacity(expected_chunks);
        let mut file_hasher = blake3::Hasher::new();
        let mut buffer = vec![0u8; chunk_size as usize];

        loop {
            let read = read_full_or_eof(&mut file, &mut buffer)?;
            if read == 0 {
                break;
            }
            let slice = &buffer[..read];
            file_hasher.update(slice);
            chunk_hashes.push(*blake3::hash(slice).as_bytes());
        }

        if chunk_hashes.len() != expected_chunks {
            return Err(P2pError::Transfer(
                "file size changed while building manifest".into(),
            ));
        }

        let owner = PeerId::from_endpoint_id(identity.public());
        let root_hash = *file_hasher.finalize().as_bytes();
        let body = encode_manifest_body(
            owner,
            &file_name,
            file_size,
            chunk_size,
            root_hash,
            &chunk_hashes,
        )?;
        let signature = identity.sign(&body).to_bytes();

        Ok(Self {
            owner,
            file_name,
            file_size,
            chunk_size,
            root_hash,
            chunk_hashes,
            signature,
        })
    }

    /// Validates manifest bounds, chunk count, filename safety, and Ed25519 signature.
    pub fn verify(&self) -> Result<()> {
        validate_chunk_size(self.chunk_size)?;
        if sanitize_file_name(&self.file_name)? != self.file_name {
            return Err(P2pError::Integrity(
                "manifest file name is not sanitized".into(),
            ));
        }
        let expected_chunks = compute_chunk_count(self.file_size, self.chunk_size)?;
        if self.chunk_hashes.len() != expected_chunks {
            return Err(P2pError::Integrity(format!(
                "manifest chunk count mismatch: expected {expected_chunks}, got {}",
                self.chunk_hashes.len()
            )));
        }
        let body = encode_manifest_body(
            self.owner,
            &self.file_name,
            self.file_size,
            self.chunk_size,
            self.root_hash,
            &self.chunk_hashes,
        )?;
        let signature = Signature::from_bytes(&self.signature);
        self.owner
            .as_endpoint_id()
            .verify(&body, &signature)
            .map_err(|_| P2pError::Integrity("manifest signature verification failed".into()))
    }

    pub fn chunk_count(&self) -> usize {
        self.chunk_hashes.len()
    }

    /// Returns `(offset, length)` for `chunk_index`, or `None` if out of range.
    pub fn chunk_range(&self, chunk_index: u32) -> Option<(u64, usize)> {
        let index = chunk_index as usize;
        if index >= self.chunk_hashes.len() || self.chunk_size == 0 {
            return None;
        }
        let offset = u64::from(chunk_index).checked_mul(u64::from(self.chunk_size))?;
        if offset >= self.file_size {
            return None;
        }
        let remaining = self.file_size - offset;
        let len = remaining.min(u64::from(self.chunk_size)) as usize;
        Some((offset, len))
    }

    pub fn root_hash_hex(&self) -> String {
        encode_hex(&self.root_hash)
    }

    pub fn encode(&self) -> Result<Vec<u8>> {
        let mut bytes = encode_manifest_body(
            self.owner,
            &self.file_name,
            self.file_size,
            self.chunk_size,
            self.root_hash,
            &self.chunk_hashes,
        )?;
        bytes.extend_from_slice(&self.signature);
        Ok(bytes)
    }

    pub fn decode(bytes: &[u8]) -> Result<Self> {
        if bytes.len() <= SIGNATURE_LEN {
            return Err(P2pError::Integrity("manifest is truncated".into()));
        }
        let (body, sig_bytes) = bytes.split_at(bytes.len() - SIGNATURE_LEN);
        let mut signature = [0u8; SIGNATURE_LEN];
        signature.copy_from_slice(sig_bytes);
        let (owner, file_name, file_size, chunk_size, root_hash, chunk_hashes) =
            decode_manifest_body(body)?;
        let manifest = Self {
            owner,
            file_name,
            file_size,
            chunk_size,
            root_hash,
            chunk_hashes,
            signature,
        };
        manifest.verify()?;
        Ok(manifest)
    }

    pub fn to_token(&self) -> Result<String> {
        Ok(format!("{MANIFEST_PREFIX}{}", encode_hex(&self.encode()?)))
    }

    pub fn from_token(token: &str) -> Result<Self> {
        let encoded = token
            .strip_prefix(MANIFEST_PREFIX)
            .ok_or_else(|| P2pError::Integrity("unrecognized file manifest prefix".into()))?;
        if encoded.len() > MAX_MANIFEST_TOKEN_LEN {
            return Err(P2pError::Integrity(
                "file manifest token is too large".into(),
            ));
        }
        let bytes = decode_hex(encoded)?;
        Self::decode(&bytes)
    }
}

/// Live progress snapshot exposed by [`TransferHandle`].
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct TransferProgress {
    pub bytes_done: u64,
    pub total_bytes: u64,
    pub chunks_done: u64,
    pub total_chunks: u64,
    pub resumed_chunks: u64,
    pub paused: bool,
    pub cancelled: bool,
}

/// Thread-safe pause, resume, cancel, and progress handle for a download.
#[derive(Debug, Clone, Default)]
pub struct TransferHandle {
    cancelled: Arc<AtomicBool>,
    paused: Arc<AtomicBool>,
    bytes_done: Arc<AtomicU64>,
    total_bytes: Arc<AtomicU64>,
    chunks_done: Arc<AtomicU64>,
    total_chunks: Arc<AtomicU64>,
    resumed_chunks: Arc<AtomicU64>,
}

impl TransferHandle {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::Release);
    }

    pub fn pause(&self) {
        self.paused.store(true, Ordering::Release);
    }

    pub fn resume(&self) {
        self.paused.store(false, Ordering::Release);
    }

    pub fn is_cancelled(&self) -> bool {
        self.cancelled.load(Ordering::Acquire)
    }

    pub fn is_paused(&self) -> bool {
        self.paused.load(Ordering::Acquire)
    }

    pub fn snapshot(&self) -> TransferProgress {
        TransferProgress {
            bytes_done: self.bytes_done.load(Ordering::Acquire),
            total_bytes: self.total_bytes.load(Ordering::Acquire),
            chunks_done: self.chunks_done.load(Ordering::Acquire),
            total_chunks: self.total_chunks.load(Ordering::Acquire),
            resumed_chunks: self.resumed_chunks.load(Ordering::Acquire),
            paused: self.is_paused(),
            cancelled: self.is_cancelled(),
        }
    }

    pub(crate) fn init_totals(
        &self,
        total_bytes: u64,
        total_chunks: u64,
        resumed_chunks: u64,
        resumed_bytes: u64,
    ) {
        self.total_bytes.store(total_bytes, Ordering::Release);
        self.total_chunks.store(total_chunks, Ordering::Release);
        self.resumed_chunks.store(resumed_chunks, Ordering::Release);
        self.chunks_done.store(resumed_chunks, Ordering::Release);
        self.bytes_done.store(resumed_bytes, Ordering::Release);
    }

    pub(crate) fn record_chunk(&self, bytes: u64) {
        self.chunks_done.fetch_add(1, Ordering::AcqRel);
        self.bytes_done.fetch_add(bytes, Ordering::AcqRel);
    }
}

/// Summary returned after a verified, finalized download.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DownloadReport {
    pub output_path: PathBuf,
    pub root_hash: [u8; HASH_LEN],
    pub file_size: u64,
    pub total_chunks: usize,
    pub resumed_chunks: usize,
    pub downloaded_chunks: usize,
}

#[derive(Debug, Clone)]
struct SharedFile {
    path: PathBuf,
    manifest: FileManifest,
}

/// Explicit allowlist of local files shared with trusted peers.
#[derive(Debug, Clone, Default)]
pub struct ShareRegistry {
    files: Arc<Mutex<HashMap<[u8; HASH_LEN], SharedFile>>>,
}

impl ShareRegistry {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn add(&self, path: PathBuf, manifest: FileManifest) -> Result<()> {
        let mut guard = self
            .files
            .lock()
            .map_err(|_| P2pError::Transfer("share registry mutex poisoned".into()))?;
        guard.insert(manifest.root_hash, SharedFile { path, manifest });
        Ok(())
    }

    pub fn remove(&self, root_hash: &[u8; HASH_LEN]) -> bool {
        self.files
            .lock()
            .map(|mut guard| guard.remove(root_hash).is_some())
            .unwrap_or(false)
    }

    pub fn list(&self) -> Vec<FileManifest> {
        let Ok(guard) = self.files.lock() else {
            return Vec::new();
        };
        let mut manifests: Vec<FileManifest> =
            guard.values().map(|entry| entry.manifest.clone()).collect();
        manifests.sort_by(|a, b| a.root_hash.cmp(&b.root_hash));
        manifests
    }

    pub(crate) fn chunk_count_for(&self, root_hash: &[u8; HASH_LEN]) -> Option<usize> {
        self.files.lock().ok().and_then(|guard| {
            guard
                .get(root_hash)
                .map(|entry| entry.manifest.chunk_count())
        })
    }

    pub(crate) fn manifest_for(&self, root_hash: &[u8; HASH_LEN]) -> Option<FileManifest> {
        self.files
            .lock()
            .ok()
            .and_then(|guard| guard.get(root_hash).map(|entry| entry.manifest.clone()))
    }

    /// Reads and verifies a single explicitly shared chunk before serving it.
    pub fn read_chunk(&self, root_hash: &[u8; HASH_LEN], chunk_index: u32) -> Result<Vec<u8>> {
        let entry = {
            let guard = self
                .files
                .lock()
                .map_err(|_| P2pError::Transfer("share registry mutex poisoned".into()))?;
            guard
                .get(root_hash)
                .cloned()
                .ok_or_else(|| P2pError::Transfer("requested file is not shared".into()))?
        };
        let (offset, len) = entry
            .manifest
            .chunk_range(chunk_index)
            .ok_or_else(|| P2pError::Protocol("requested chunk index is out of range".into()))?;
        let expected_hash = entry.manifest.chunk_hashes[chunk_index as usize];
        let mut file = File::open(&entry.path)
            .map_err(|err| P2pError::Transfer(format!("shared file unavailable: {err}")))?;
        file.seek(SeekFrom::Start(offset))
            .map_err(|err| P2pError::Transfer(format!("failed to seek shared file: {err}")))?;
        let mut buf = vec![0u8; len];
        file.read_exact(&mut buf)
            .map_err(|err| P2pError::Transfer(format!("failed to read shared chunk: {err}")))?;
        let actual_hash = *blake3::hash(&buf).as_bytes();
        if actual_hash != expected_hash {
            return Err(P2pError::Integrity(
                "shared file changed on disk; chunk hash mismatch".into(),
            ));
        }
        Ok(buf)
    }
}

pub(crate) fn partial_file_path(dest: &Path) -> PathBuf {
    append_suffix(dest, ".lobby-part")
}

pub(crate) fn partial_state_path(dest: &Path) -> PathBuf {
    append_suffix(dest, ".lobby-state")
}

fn append_suffix(path: &Path, suffix: &str) -> PathBuf {
    let mut name = path.as_os_str().to_os_string();
    name.push(suffix);
    PathBuf::from(name)
}

pub(crate) fn prepare_partial_file(part_path: &Path, file_size: u64) -> Result<File> {
    if let Some(parent) = part_path.parent() {
        if !parent.as_os_str().is_empty() {
            fs::create_dir_all(parent)
                .map_err(|err| P2pError::Transfer(format!("failed to create directory: {err}")))?;
        }
    }
    let file = OpenOptions::new()
        .read(true)
        .write(true)
        .create(true)
        .truncate(false)
        .open(part_path)
        .map_err(|err| P2pError::Transfer(format!("failed to open partial file: {err}")))?;
    if file
        .metadata()
        .map_err(|err| P2pError::Transfer(format!("failed to stat partial file: {err}")))?
        .len()
        != file_size
    {
        file.set_len(file_size)
            .map_err(|err| P2pError::Transfer(format!("failed to size partial file: {err}")))?;
    }
    Ok(file)
}

pub(crate) fn load_partial_bitmap(
    state_path: &Path,
    part_path: &Path,
    manifest: &FileManifest,
) -> Vec<bool> {
    let count = manifest.chunk_count();
    let mut completed = vec![false; count];
    let Ok(part_meta) = fs::metadata(part_path) else {
        return completed;
    };
    if part_meta.len() != manifest.file_size {
        return completed;
    }
    let Ok(bytes) = fs::read(state_path) else {
        return completed;
    };
    let expected_bitmap_len = count.div_ceil(8);
    let header_len = STATE_MAGIC.len() + 1 + HASH_LEN + 4;
    if bytes.len() != header_len + expected_bitmap_len
        || !bytes.starts_with(STATE_MAGIC)
        || bytes[STATE_MAGIC.len()] != FORMAT_VERSION
        || bytes[STATE_MAGIC.len() + 1..STATE_MAGIC.len() + 1 + HASH_LEN] != manifest.root_hash
    {
        return completed;
    }
    let saved_count = u32::from_be_bytes([
        bytes[header_len - 4],
        bytes[header_len - 3],
        bytes[header_len - 2],
        bytes[header_len - 1],
    ]) as usize;
    if saved_count != count {
        return completed;
    }
    let bitmap = &bytes[header_len..];
    for (index, slot) in completed.iter_mut().enumerate() {
        *slot = (bitmap[index / 8] & (1u8 << (index % 8))) != 0;
    }
    completed
}

pub(crate) fn save_partial_bitmap(
    state_path: &Path,
    root_hash: &[u8; HASH_LEN],
    completed: &[bool],
) -> Result<()> {
    let count = u32::try_from(completed.len())
        .map_err(|_| P2pError::Transfer("chunk count overflow".into()))?;
    let bitmap_len = completed.len().div_ceil(8);
    let mut out = Vec::with_capacity(STATE_MAGIC.len() + 1 + HASH_LEN + 4 + bitmap_len);
    out.extend_from_slice(STATE_MAGIC);
    out.push(FORMAT_VERSION);
    out.extend_from_slice(root_hash);
    out.extend_from_slice(&count.to_be_bytes());
    let mut bitmap = vec![0u8; bitmap_len];
    for (index, done) in completed.iter().enumerate() {
        if *done {
            bitmap[index / 8] |= 1u8 << (index % 8);
        }
    }
    out.extend_from_slice(&bitmap);
    let temp_path = append_suffix(state_path, ".tmp");
    fs::write(&temp_path, &out)
        .map_err(|err| P2pError::Transfer(format!("failed to write resume state: {err}")))?;
    if let Err(err) = fs::rename(&temp_path, state_path) {
        let _ = fs::remove_file(&temp_path);
        return Err(P2pError::Transfer(format!(
            "failed to commit resume state: {err}"
        )));
    }
    Ok(())
}

pub(crate) fn verify_chunk_data(
    manifest: &FileManifest,
    chunk_index: u32,
    data: &[u8],
) -> Result<u64> {
    let (offset, expected_len) = manifest
        .chunk_range(chunk_index)
        .ok_or_else(|| P2pError::Protocol("chunk index is out of range".into()))?;
    if data.len() != expected_len {
        return Err(P2pError::Integrity(format!(
            "chunk {chunk_index} length mismatch: expected {expected_len}, got {}",
            data.len()
        )));
    }
    let actual_hash = *blake3::hash(data).as_bytes();
    if actual_hash != manifest.chunk_hashes[chunk_index as usize] {
        return Err(P2pError::Integrity(format!(
            "chunk {chunk_index} BLAKE3 hash mismatch"
        )));
    }
    Ok(offset)
}

pub(crate) fn write_verified_chunk(file: &mut File, offset: u64, data: &[u8]) -> Result<()> {
    file.seek(SeekFrom::Start(offset))
        .map_err(|err| P2pError::Transfer(format!("failed to seek partial file: {err}")))?;
    file.write_all(data)
        .map_err(|err| P2pError::Transfer(format!("failed to write verified chunk: {err}")))
}

pub(crate) fn verify_and_finalize_file(
    part_path: &Path,
    state_path: &Path,
    dest_path: &Path,
    manifest: &FileManifest,
) -> Result<()> {
    let mut file = File::open(part_path)
        .map_err(|err| P2pError::Transfer(format!("failed to reopen partial file: {err}")))?;
    let mut hasher = blake3::Hasher::new();
    let mut buf = vec![0u8; 64 * 1024];
    loop {
        let read = file
            .read(&mut buf)
            .map_err(|err| P2pError::Transfer(format!("failed to hash partial file: {err}")))?;
        if read == 0 {
            break;
        }
        hasher.update(&buf[..read]);
    }
    drop(file);

    let actual_root = *hasher.finalize().as_bytes();
    if actual_root != manifest.root_hash {
        let _ = fs::remove_file(part_path);
        let _ = fs::remove_file(state_path);
        return Err(P2pError::Integrity(
            "downloaded file failed whole-file BLAKE3 verification".into(),
        ));
    }
    fs::rename(part_path, dest_path)
        .map_err(|err| P2pError::Transfer(format!("failed to finalize download: {err}")))?;
    let _ = fs::remove_file(state_path);
    Ok(())
}

/// Ensures a manifest file name is a safe basename with no path separators.
pub fn sanitize_file_name(raw: &str) -> Result<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed == "."
        || trimmed == ".."
        || trimmed.contains('/')
        || trimmed.contains('\\')
        || trimmed.contains('\0')
        || trimmed.len() > MAX_FILE_NAME_LEN
    {
        return Err(P2pError::Integrity("invalid file name in manifest".into()));
    }
    Ok(trimmed.to_string())
}

fn validate_chunk_size(chunk_size: u32) -> Result<()> {
    if chunk_size == 0 || (chunk_size as usize) > MAX_CHUNK_DATA_SIZE {
        return Err(P2pError::Transfer(format!(
            "chunk size must be between 1 and {MAX_CHUNK_DATA_SIZE} bytes"
        )));
    }
    Ok(())
}

fn compute_chunk_count(file_size: u64, chunk_size: u32) -> Result<usize> {
    if file_size == 0 {
        return Ok(0);
    }
    let count = file_size.div_ceil(u64::from(chunk_size));
    let count = usize::try_from(count)
        .map_err(|_| P2pError::Transfer("file has too many chunks".into()))?;
    if count > MAX_MANIFEST_CHUNKS {
        return Err(P2pError::Transfer(format!(
            "file exceeds maximum of {MAX_MANIFEST_CHUNKS} chunks"
        )));
    }
    Ok(count)
}

fn read_full_or_eof(file: &mut File, buf: &mut [u8]) -> Result<usize> {
    let mut filled = 0;
    while filled < buf.len() {
        let read = file
            .read(&mut buf[filled..])
            .map_err(|err| P2pError::Transfer(format!("failed to read shared file: {err}")))?;
        if read == 0 {
            break;
        }
        filled += read;
    }
    Ok(filled)
}

fn encode_manifest_body(
    owner: PeerId,
    file_name: &str,
    file_size: u64,
    chunk_size: u32,
    root_hash: [u8; HASH_LEN],
    chunk_hashes: &[[u8; HASH_LEN]],
) -> Result<Vec<u8>> {
    let name_bytes = file_name.as_bytes();
    let name_len = u16::try_from(name_bytes.len())
        .map_err(|_| P2pError::Integrity("manifest file name is too long".into()))?;
    let chunk_count = u32::try_from(chunk_hashes.len())
        .map_err(|_| P2pError::Integrity("manifest chunk count overflow".into()))?;
    let cap = MANIFEST_MAGIC.len() + 1 + 32 + 2 + name_bytes.len() + 8 + 4 + 32 + 4;
    let mut out = Vec::with_capacity(cap + chunk_hashes.len() * 32);
    out.extend_from_slice(MANIFEST_MAGIC);
    out.push(FORMAT_VERSION);
    out.extend_from_slice(&owner.to_bytes());
    out.extend_from_slice(&name_len.to_be_bytes());
    out.extend_from_slice(name_bytes);
    out.extend_from_slice(&file_size.to_be_bytes());
    out.extend_from_slice(&chunk_size.to_be_bytes());
    out.extend_from_slice(&root_hash);
    out.extend_from_slice(&chunk_count.to_be_bytes());
    for hash in chunk_hashes {
        out.extend_from_slice(hash);
    }
    Ok(out)
}

type DecodedManifestBody = (
    PeerId,
    String,
    u64,
    u32,
    [u8; HASH_LEN],
    Vec<[u8; HASH_LEN]>,
);

fn decode_manifest_body(body: &[u8]) -> Result<DecodedManifestBody> {
    let mut cursor = 0usize;
    let take = |len: usize, cur: &mut usize| -> Result<&[u8]> {
        let end = cur
            .checked_add(len)
            .ok_or_else(|| P2pError::Integrity("manifest offset overflow".into()))?;
        let slice = body
            .get(*cur..end)
            .ok_or_else(|| P2pError::Integrity("manifest is truncated".into()))?;
        *cur = end;
        Ok(slice)
    };

    if take(MANIFEST_MAGIC.len(), &mut cursor)? != MANIFEST_MAGIC {
        return Err(P2pError::Integrity("invalid manifest magic".into()));
    }
    if take(1, &mut cursor)?[0] != FORMAT_VERSION {
        return Err(P2pError::Integrity("unsupported manifest version".into()));
    }
    let mut owner_bytes = [0u8; 32];
    owner_bytes.copy_from_slice(take(32, &mut cursor)?);
    let owner = PeerId::from_bytes(owner_bytes)?;
    let name_len_bytes = take(2, &mut cursor)?;
    let name_len = u16::from_be_bytes([name_len_bytes[0], name_len_bytes[1]]) as usize;
    let name_bytes = take(name_len, &mut cursor)?;
    let file_name = std::str::from_utf8(name_bytes)
        .map_err(|_| P2pError::Integrity("manifest file name is not valid UTF-8".into()))?
        .to_string();
    let size_bytes = take(8, &mut cursor)?;
    let file_size = u64::from_be_bytes(
        size_bytes
            .try_into()
            .map_err(|_| P2pError::Integrity("invalid manifest file size".into()))?,
    );
    let chunk_size_bytes = take(4, &mut cursor)?;
    let chunk_size = u32::from_be_bytes(
        chunk_size_bytes
            .try_into()
            .map_err(|_| P2pError::Integrity("invalid manifest chunk size".into()))?,
    );
    let mut root_hash = [0u8; HASH_LEN];
    root_hash.copy_from_slice(take(HASH_LEN, &mut cursor)?);
    let count_bytes = take(4, &mut cursor)?;
    let chunk_count = u32::from_be_bytes(
        count_bytes
            .try_into()
            .map_err(|_| P2pError::Integrity("invalid manifest chunk count".into()))?,
    ) as usize;
    if chunk_count > MAX_MANIFEST_CHUNKS {
        return Err(P2pError::Integrity("manifest has too many chunks".into()));
    }
    let mut chunk_hashes = Vec::with_capacity(chunk_count);
    for _ in 0..chunk_count {
        let mut hash = [0u8; HASH_LEN];
        hash.copy_from_slice(take(HASH_LEN, &mut cursor)?);
        chunk_hashes.push(hash);
    }
    if cursor != body.len() {
        return Err(P2pError::Integrity("manifest has trailing bytes".into()));
    }
    Ok((
        owner,
        file_name,
        file_size,
        chunk_size,
        root_hash,
        chunk_hashes,
    ))
}

fn decode_hex(value: &str) -> Result<Vec<u8>> {
    let bytes = value.as_bytes();
    if bytes.len() & 1 != 0 {
        return Err(P2pError::Integrity("manifest hex length is invalid".into()));
    }
    let mut out = Vec::with_capacity(bytes.len() / 2);
    for pair in bytes.chunks_exact(2) {
        let high = hex_nibble(pair[0])
            .ok_or_else(|| P2pError::Integrity("manifest contains invalid hex".into()))?;
        let low = hex_nibble(pair[1])
            .ok_or_else(|| P2pError::Integrity("manifest contains invalid hex".into()))?;
        out.push((high << 4) | low);
    }
    Ok(out)
}

fn hex_nibble(byte: u8) -> Option<u8> {
    match byte {
        b'0'..=b'9' => Some(byte - b'0'),
        b'a'..=b'f' => Some(byte - b'a' + 10),
        b'A'..=b'F' => Some(byte - b'A' + 10),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_path(label: &str) -> PathBuf {
        let id = SecretKey::generate().to_bytes();
        std::env::temp_dir().join(format!("lobby-p2p-{label}-{}", encode_hex(&id[..8])))
    }

    #[test]
    fn manifest_signs_round_trips_and_rejects_tampering() {
        let path = temp_path("manifest.bin");
        let payload = vec![42u8; DEFAULT_CHUNK_SIZE as usize * 2 + 123];
        fs::write(&path, &payload).expect("write temp file");
        let key = SecretKey::generate();
        let manifest = FileManifest::sign_file(&key, &path, DEFAULT_CHUNK_SIZE).expect("sign");
        let _ = fs::remove_file(&path);

        assert_eq!(manifest.chunk_count(), 3);
        assert_eq!(manifest.file_size, payload.len() as u64);
        assert_eq!(manifest.root_hash, *blake3::hash(&payload).as_bytes());

        let token = manifest.to_token().expect("encode token");
        let decoded = FileManifest::from_token(&token).expect("decode token");
        assert_eq!(decoded, manifest);

        let mut tampered = manifest.clone();
        tampered.file_size += 1;
        assert!(matches!(tampered.verify(), Err(P2pError::Integrity(_))));
    }

    #[test]
    fn sanitize_rejects_path_traversal() {
        assert!(sanitize_file_name("../secret").is_err());
        assert!(sanitize_file_name("dir/file.bin").is_err());
        assert!(sanitize_file_name("dir\\file.bin").is_err());
        assert!(sanitize_file_name("..").is_err());
        assert!(sanitize_file_name("").is_err());
        assert_eq!(
            sanitize_file_name("report.pdf").expect("valid name"),
            "report.pdf"
        );
    }

    #[test]
    fn partial_bitmap_round_trips_and_resets_on_mismatch() {
        let part = temp_path("part.bin");
        let state = temp_path("part.state");
        let key = SecretKey::generate();
        let payload = vec![7u8; DEFAULT_CHUNK_SIZE as usize * 3];
        fs::write(&part, &payload).expect("write part");
        let manifest = FileManifest::sign_file(&key, &part, DEFAULT_CHUNK_SIZE).expect("sign");

        let bitmap = vec![true, false, true];
        save_partial_bitmap(&state, &manifest.root_hash, &bitmap).expect("save bitmap");
        assert_eq!(load_partial_bitmap(&state, &part, &manifest), bitmap);

        fs::write(&state, b"corrupt").expect("corrupt state");
        assert_eq!(
            load_partial_bitmap(&state, &part, &manifest),
            vec![false, false, false]
        );
        let _ = fs::remove_file(&part);
        let _ = fs::remove_file(&state);
    }

    #[test]
    fn share_registry_rejects_modified_file_on_disk() {
        let path = temp_path("shared.bin");
        fs::write(&path, b"original content").expect("write shared file");
        let key = SecretKey::generate();
        let manifest = FileManifest::sign_file(&key, &path, DEFAULT_CHUNK_SIZE).expect("sign");
        let registry = ShareRegistry::new();
        registry.add(path.clone(), manifest.clone()).expect("add");
        assert_eq!(
            registry.read_chunk(&manifest.root_hash, 0).expect("read"),
            b"original content"
        );
        fs::write(&path, b"tampered content").expect("modify file");
        assert!(matches!(
            registry.read_chunk(&manifest.root_hash, 0),
            Err(P2pError::Integrity(_))
        ));
        let _ = fs::remove_file(&path);
    }

    #[test]
    fn transfer_handle_tracks_progress_pause_and_cancel() {
        let handle = TransferHandle::new();
        handle.init_totals(100, 4, 1, 25);
        handle.record_chunk(25);
        let snap = handle.snapshot();
        assert_eq!(snap.bytes_done, 50);
        assert_eq!(snap.total_bytes, 100);
        assert_eq!(snap.chunks_done, 2);
        assert_eq!(snap.total_chunks, 4);
        assert_eq!(snap.resumed_chunks, 1);
        assert!(!snap.paused);
        assert!(!snap.cancelled);

        handle.pause();
        assert!(handle.is_paused());
        handle.resume();
        assert!(!handle.is_paused());
        handle.cancel();
        assert!(handle.is_cancelled());
        assert!(handle.snapshot().cancelled);
    }
}
