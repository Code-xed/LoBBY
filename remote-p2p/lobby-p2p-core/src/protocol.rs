use crate::error::{P2pError, Result};

/// ALPN identifying the LoBBY remote P2P protocol.
pub const ALPN: &[u8] = b"lobby-p2p/1";

/// ALPN identifying the bootstrap device pairing protocol.
pub const PAIR_ALPN: &[u8] = b"lobby-p2p-pair/1";

/// Maximum size of a single protocol payload.
pub const MAX_PAYLOAD_LEN: usize = 64 * 1024;

const MAGIC: &[u8; 8] = b"LBBYP2P1";
const VERSION: u8 = 1;
const HEADER_LEN: usize = MAGIC.len() + 1 + 1 + 4;

pub(crate) const MAX_FRAME_LEN: usize = HEADER_LEN + MAX_PAYLOAD_LEN;

const KIND_PING: u8 = 1;
const KIND_PONG: u8 = 2;
const KIND_ERROR: u8 = 3;
const KIND_PAIR_REQUEST: u8 = 4;
const KIND_PAIR_RESPONSE: u8 = 5;
const KIND_CHUNK_REQUEST: u8 = 6;
const KIND_CHUNK_RESPONSE: u8 = 7;
const KIND_BITFIELD_REQUEST: u8 = 8;
const KIND_BITFIELD_RESPONSE: u8 = 9;
const KIND_TRANSFER_OFFER: u8 = 10;
const KIND_TRANSFER_OFFER_ACK: u8 = 11;
const KIND_MANIFEST_REQUEST: u8 = 12;
const KIND_MANIFEST_RESPONSE: u8 = 13;
const KIND_TRANSFER_OFFER_STATUS: u8 = 14;
const KIND_TRANSFER_OFFER_STATUS_ACK: u8 = 15;
const KIND_PROFILE_REQUEST: u8 = 16;
const KIND_PROFILE_RESPONSE: u8 = 17;
const KIND_UNPAIR: u8 = 18;
const KIND_UNPAIR_ACK: u8 = 19;

const HASH_LEN: usize = 32;
const SIGNATURE_LEN: usize = 64;
const CHUNK_HEADER_LEN: usize = HASH_LEN + 4;
const OFFER_FIXED_LEN: usize = HASH_LEN + 8 + 4 + 4 + 2;
const OFFER_STATUS_LEN: usize = HASH_LEN + 1;
const MANIFEST_REQ_LEN: usize = HASH_LEN + 4 + 4;
const MANIFEST_RESP_HEADER_LEN: usize = HASH_LEN + 4 + 4 + 1;
const MAX_PROFILE_FIELD_LEN: usize = 96;
pub(crate) const MAX_MANIFEST_HASHES_PER_FRAME: u32 = 1024;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum OfferStatusCode {
    Accepted = 1,
    Declined = 2,
    Completed = 3,
    Cancelled = 4,
}

impl OfferStatusCode {
    fn from_u8(value: u8) -> Result<Self> {
        match value {
            1 => Ok(Self::Accepted),
            2 => Ok(Self::Declined),
            3 => Ok(Self::Completed),
            4 => Ok(Self::Cancelled),
            other => Err(P2pError::Protocol(format!("invalid offer status {other}"))),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct PeerProfilePayload {
    pub(crate) display_name: String,
    pub(crate) avatar_id: String,
    pub(crate) avatar_color_id: String,
    pub(crate) platform: String,
}

pub(crate) enum IncomingRequest<'a> {
    Ping(&'a [u8]),
    Chunk {
        root_hash: [u8; 32],
        chunk_index: u32,
    },
    Bitfield {
        root_hash: [u8; 32],
    },
    TransferOffer {
        root_hash: [u8; 32],
        file_size: u64,
        chunk_size: u32,
        chunk_count: u32,
        file_name: String,
    },
    Manifest {
        root_hash: [u8; 32],
        start_chunk: u32,
        count: u32,
    },
    OfferStatus {
        root_hash: [u8; 32],
        status: OfferStatusCode,
    },
    Profile,
    Unpair,
}

pub(crate) enum UnpairAckResponse {
    Accepted,
    Error(String),
}

pub(crate) enum OfferStatusAckResponse {
    Accepted,
    Error(String),
}

pub(crate) enum ProfileResponse {
    Profile(PeerProfilePayload),
    Error(String),
}

pub(crate) enum OfferAckResponse {
    Accepted,
    Error(String),
}

pub(crate) enum ManifestPageResponse {
    Page {
        root_hash: [u8; 32],
        start_chunk: u32,
        signature: Option<[u8; 64]>,
        hashes: Vec<[u8; 32]>,
    },
    Error(String),
}

pub(crate) enum Response {
    Pong(Vec<u8>),
    Error(String),
}

pub(crate) enum ChunkResponse {
    Chunk {
        root_hash: [u8; 32],
        chunk_index: u32,
        data: Vec<u8>,
    },
    Error(String),
}

pub(crate) enum BitfieldResponse {
    Bitfield {
        root_hash: [u8; 32],
        chunk_count: u32,
        bitmap: Vec<u8>,
    },
    Error(String),
}

pub(crate) enum PairingResponse {
    Accepted(Vec<u8>),
    Error(String),
}

pub(crate) fn encode_ping_request(payload: &[u8]) -> Result<Vec<u8>> {
    encode_frame(KIND_PING, payload)
}

pub(crate) fn encode_pong_response(payload: &[u8]) -> Result<Vec<u8>> {
    encode_frame(KIND_PONG, payload)
}

pub(crate) fn encode_error_response(message: &str) -> Vec<u8> {
    let bytes = message.as_bytes();
    let len = bytes.len().min(MAX_PAYLOAD_LEN);
    encode_frame(KIND_ERROR, &bytes[..len]).unwrap_or_default()
}

#[cfg(test)]
pub(crate) fn decode_ping_request(frame: &[u8]) -> Result<&[u8]> {
    let (kind, payload) = decode_frame(frame)?;
    if kind != KIND_PING {
        return Err(P2pError::Protocol(format!(
            "unexpected request kind {kind}"
        )));
    }
    Ok(payload)
}

pub(crate) fn decode_response(frame: &[u8]) -> Result<Response> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_PONG => Ok(Response::Pong(payload.to_vec())),
        KIND_ERROR => Ok(Response::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected response kind {other}"
        ))),
    }
}

pub(crate) fn encode_pair_request(token: &str) -> Result<Vec<u8>> {
    encode_frame(KIND_PAIR_REQUEST, token.as_bytes())
}

pub(crate) fn decode_pair_request(frame: &[u8]) -> Result<&[u8]> {
    let (kind, payload) = decode_frame(frame)?;
    if kind != KIND_PAIR_REQUEST {
        return Err(P2pError::Protocol(format!(
            "unexpected pairing request kind {kind}"
        )));
    }
    Ok(payload)
}

pub(crate) fn encode_pair_response(payload: &[u8]) -> Result<Vec<u8>> {
    encode_frame(KIND_PAIR_RESPONSE, payload)
}

pub(crate) fn decode_pair_response(frame: &[u8]) -> Result<PairingResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_PAIR_RESPONSE => Ok(PairingResponse::Accepted(payload.to_vec())),
        KIND_ERROR => Ok(PairingResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected pairing response kind {other}"
        ))),
    }
}

pub(crate) fn decode_incoming_request(frame: &[u8]) -> Result<IncomingRequest<'_>> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_PING => Ok(IncomingRequest::Ping(payload)),
        KIND_CHUNK_REQUEST => {
            if payload.len() != CHUNK_HEADER_LEN {
                return Err(P2pError::Protocol(format!(
                    "chunk request must be {CHUNK_HEADER_LEN} bytes, got {}",
                    payload.len()
                )));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let chunk_index =
                u32::from_be_bytes([payload[32], payload[33], payload[34], payload[35]]);
            Ok(IncomingRequest::Chunk {
                root_hash,
                chunk_index,
            })
        }
        KIND_BITFIELD_REQUEST => {
            if payload.len() != HASH_LEN {
                return Err(P2pError::Protocol(format!(
                    "bitfield request must be {HASH_LEN} bytes, got {}",
                    payload.len()
                )));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(payload);
            Ok(IncomingRequest::Bitfield { root_hash })
        }
        KIND_TRANSFER_OFFER => {
            if payload.len() < OFFER_FIXED_LEN {
                return Err(P2pError::Protocol("transfer offer is truncated".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let file_size = u64::from_be_bytes([
                payload[32],
                payload[33],
                payload[34],
                payload[35],
                payload[36],
                payload[37],
                payload[38],
                payload[39],
            ]);
            let chunk_size =
                u32::from_be_bytes([payload[40], payload[41], payload[42], payload[43]]);
            let chunk_count =
                u32::from_be_bytes([payload[44], payload[45], payload[46], payload[47]]);
            let name_len = u16::from_be_bytes([payload[48], payload[49]]) as usize;
            if payload.len() != OFFER_FIXED_LEN + name_len {
                return Err(P2pError::Protocol("transfer offer name mismatch".into()));
            }
            let file_name = std::str::from_utf8(&payload[OFFER_FIXED_LEN..])
                .map_err(|_| P2pError::Protocol("offer filename is not UTF-8".into()))?
                .to_string();
            Ok(IncomingRequest::TransferOffer {
                root_hash,
                file_size,
                chunk_size,
                chunk_count,
                file_name,
            })
        }
        KIND_MANIFEST_REQUEST => {
            if payload.len() != MANIFEST_REQ_LEN {
                return Err(P2pError::Protocol("manifest request invalid length".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let start_chunk =
                u32::from_be_bytes([payload[32], payload[33], payload[34], payload[35]]);
            let count = u32::from_be_bytes([payload[36], payload[37], payload[38], payload[39]]);
            Ok(IncomingRequest::Manifest {
                root_hash,
                start_chunk,
                count,
            })
        }
        KIND_TRANSFER_OFFER_STATUS => {
            if payload.len() != OFFER_STATUS_LEN {
                return Err(P2pError::Protocol("offer status invalid length".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let status = OfferStatusCode::from_u8(payload[32])?;
            Ok(IncomingRequest::OfferStatus { root_hash, status })
        }
        KIND_PROFILE_REQUEST => {
            if !payload.is_empty() {
                return Err(P2pError::Protocol("profile request must be empty".into()));
            }
            Ok(IncomingRequest::Profile)
        }
        KIND_UNPAIR => {
            if !payload.is_empty() {
                return Err(P2pError::Protocol("unpair request must be empty".into()));
            }
            Ok(IncomingRequest::Unpair)
        }
        other => Err(P2pError::Protocol(format!(
            "unexpected request kind {other}"
        ))),
    }
}

pub(crate) fn encode_transfer_offer(
    root_hash: &[u8; 32],
    file_size: u64,
    chunk_size: u32,
    chunk_count: u32,
    file_name: &str,
) -> Result<Vec<u8>> {
    let name_bytes = file_name.as_bytes();
    let name_len = u16::try_from(name_bytes.len())
        .map_err(|_| P2pError::Protocol("offer filename too long".into()))?;
    let mut payload = Vec::with_capacity(OFFER_FIXED_LEN + name_bytes.len());
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&file_size.to_be_bytes());
    payload.extend_from_slice(&chunk_size.to_be_bytes());
    payload.extend_from_slice(&chunk_count.to_be_bytes());
    payload.extend_from_slice(&name_len.to_be_bytes());
    payload.extend_from_slice(name_bytes);
    encode_frame(KIND_TRANSFER_OFFER, &payload)
}

pub(crate) fn encode_transfer_offer_ack() -> Vec<u8> {
    encode_frame(KIND_TRANSFER_OFFER_ACK, &[]).unwrap_or_default()
}

pub(crate) fn decode_transfer_offer_ack(frame: &[u8]) -> Result<OfferAckResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_TRANSFER_OFFER_ACK => Ok(OfferAckResponse::Accepted),
        KIND_ERROR => Ok(OfferAckResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected offer ack kind {other}"
        ))),
    }
}

pub(crate) fn encode_manifest_request(
    root_hash: &[u8; 32],
    start_chunk: u32,
    count: u32,
) -> Result<Vec<u8>> {
    let mut payload = Vec::with_capacity(MANIFEST_REQ_LEN);
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&start_chunk.to_be_bytes());
    payload.extend_from_slice(&count.to_be_bytes());
    encode_frame(KIND_MANIFEST_REQUEST, &payload)
}

pub(crate) fn encode_manifest_response(
    root_hash: &[u8; 32],
    start_chunk: u32,
    signature: Option<&[u8; 64]>,
    hashes: &[[u8; 32]],
) -> Result<Vec<u8>> {
    let count = u32::try_from(hashes.len())
        .map_err(|_| P2pError::Protocol("manifest page overflow".into()))?;
    let sig_len = if signature.is_some() {
        SIGNATURE_LEN
    } else {
        0
    };
    let mut payload =
        Vec::with_capacity(MANIFEST_RESP_HEADER_LEN + sig_len + hashes.len() * HASH_LEN);
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&start_chunk.to_be_bytes());
    payload.extend_from_slice(&count.to_be_bytes());
    payload.push(u8::from(signature.is_some()));
    if let Some(sig) = signature {
        payload.extend_from_slice(sig);
    }
    for hash in hashes {
        payload.extend_from_slice(hash);
    }
    encode_frame(KIND_MANIFEST_RESPONSE, &payload)
}

pub(crate) fn decode_manifest_response(frame: &[u8]) -> Result<ManifestPageResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_MANIFEST_RESPONSE => {
            if payload.len() < MANIFEST_RESP_HEADER_LEN {
                return Err(P2pError::Protocol("manifest response is truncated".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let start_chunk =
                u32::from_be_bytes([payload[32], payload[33], payload[34], payload[35]]);
            let count =
                u32::from_be_bytes([payload[36], payload[37], payload[38], payload[39]]) as usize;
            if count > MAX_MANIFEST_HASHES_PER_FRAME as usize {
                return Err(P2pError::Protocol("manifest page exceeds limit".into()));
            }
            let has_sig = payload[40] != 0;
            let mut offset = MANIFEST_RESP_HEADER_LEN;
            let signature = if has_sig {
                if payload.len() < offset + SIGNATURE_LEN {
                    return Err(P2pError::Protocol("manifest signature truncated".into()));
                }
                let mut sig = [0u8; 64];
                sig.copy_from_slice(&payload[offset..offset + SIGNATURE_LEN]);
                offset += SIGNATURE_LEN;
                Some(sig)
            } else {
                None
            };
            let expected = offset + count * HASH_LEN;
            if payload.len() != expected {
                return Err(P2pError::Protocol("manifest page length mismatch".into()));
            }
            let mut hashes = Vec::with_capacity(count);
            for idx in 0..count {
                let start = offset + idx * HASH_LEN;
                let mut hash = [0u8; 32];
                hash.copy_from_slice(&payload[start..start + HASH_LEN]);
                hashes.push(hash);
            }
            Ok(ManifestPageResponse::Page {
                root_hash,
                start_chunk,
                signature,
                hashes,
            })
        }
        KIND_ERROR => Ok(ManifestPageResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected manifest response kind {other}"
        ))),
    }
}

pub(crate) fn encode_transfer_offer_status(
    root_hash: &[u8; 32],
    status: OfferStatusCode,
) -> Result<Vec<u8>> {
    let mut payload = Vec::with_capacity(OFFER_STATUS_LEN);
    payload.extend_from_slice(root_hash);
    payload.push(status as u8);
    encode_frame(KIND_TRANSFER_OFFER_STATUS, &payload)
}

pub(crate) fn encode_transfer_offer_status_ack() -> Vec<u8> {
    encode_frame(KIND_TRANSFER_OFFER_STATUS_ACK, &[]).unwrap_or_default()
}

pub(crate) fn decode_transfer_offer_status_ack(frame: &[u8]) -> Result<OfferStatusAckResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_TRANSFER_OFFER_STATUS_ACK => Ok(OfferStatusAckResponse::Accepted),
        KIND_ERROR => Ok(OfferStatusAckResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected offer status ack kind {other}"
        ))),
    }
}

pub(crate) fn encode_profile_request() -> Result<Vec<u8>> {
    encode_frame(KIND_PROFILE_REQUEST, &[])
}

pub(crate) fn encode_unpair_request() -> Result<Vec<u8>> {
    encode_frame(KIND_UNPAIR, &[])
}

pub(crate) fn encode_unpair_ack() -> Vec<u8> {
    encode_frame(KIND_UNPAIR_ACK, &[]).unwrap_or_default()
}

pub(crate) fn decode_unpair_ack(frame: &[u8]) -> Result<UnpairAckResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_UNPAIR_ACK => Ok(UnpairAckResponse::Accepted),
        KIND_ERROR => Ok(UnpairAckResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected unpair ack kind {other}"
        ))),
    }
}

fn push_len_string(out: &mut Vec<u8>, value: &str) -> Result<()> {
    let clipped = value
        .char_indices()
        .take_while(|(idx, ch)| idx + ch.len_utf8() <= MAX_PROFILE_FIELD_LEN)
        .last()
        .map(|(idx, ch)| &value[..idx + ch.len_utf8()])
        .unwrap_or("");
    let bytes = clipped.as_bytes();
    let len = u8::try_from(bytes.len())
        .map_err(|_| P2pError::Protocol("profile field too long".into()))?;
    out.push(len);
    out.extend_from_slice(bytes);
    Ok(())
}

fn read_len_string(payload: &[u8], offset: &mut usize) -> Result<String> {
    let len = *payload
        .get(*offset)
        .ok_or_else(|| P2pError::Protocol("profile payload truncated".into()))?
        as usize;
    *offset += 1;
    let end = offset
        .checked_add(len)
        .ok_or_else(|| P2pError::Protocol("profile field overflow".into()))?;
    let slice = payload
        .get(*offset..end)
        .ok_or_else(|| P2pError::Protocol("profile field truncated".into()))?;
    *offset = end;
    let text = std::str::from_utf8(slice)
        .map_err(|_| P2pError::Protocol("profile field is not UTF-8".into()))?;
    Ok(text.to_string())
}

pub(crate) fn encode_profile_response(profile: &PeerProfilePayload) -> Result<Vec<u8>> {
    let mut payload = Vec::with_capacity(64);
    push_len_string(&mut payload, &profile.display_name)?;
    push_len_string(&mut payload, &profile.avatar_id)?;
    push_len_string(&mut payload, &profile.avatar_color_id)?;
    push_len_string(&mut payload, &profile.platform)?;
    encode_frame(KIND_PROFILE_RESPONSE, &payload)
}

pub(crate) fn decode_profile_response(frame: &[u8]) -> Result<ProfileResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_PROFILE_RESPONSE => {
            let mut offset = 0usize;
            let display_name = read_len_string(payload, &mut offset)?;
            let avatar_id = read_len_string(payload, &mut offset)?;
            let avatar_color_id = read_len_string(payload, &mut offset)?;
            let platform = read_len_string(payload, &mut offset)?;
            if offset != payload.len() {
                return Err(P2pError::Protocol(
                    "profile payload has trailing bytes".into(),
                ));
            }
            Ok(ProfileResponse::Profile(PeerProfilePayload {
                display_name,
                avatar_id,
                avatar_color_id,
                platform,
            }))
        }
        KIND_ERROR => Ok(ProfileResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected profile response kind {other}"
        ))),
    }
}

pub(crate) fn encode_bitfield_request(root_hash: &[u8; 32]) -> Result<Vec<u8>> {
    encode_frame(KIND_BITFIELD_REQUEST, root_hash)
}

pub(crate) fn encode_bitfield_response(
    root_hash: &[u8; 32],
    chunk_count: u32,
    bitmap: &[u8],
) -> Result<Vec<u8>> {
    let mut payload = Vec::with_capacity(CHUNK_HEADER_LEN + bitmap.len());
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&chunk_count.to_be_bytes());
    payload.extend_from_slice(bitmap);
    encode_frame(KIND_BITFIELD_RESPONSE, &payload)
}

pub(crate) fn decode_bitfield_response(frame: &[u8]) -> Result<BitfieldResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_BITFIELD_RESPONSE => {
            if payload.len() < CHUNK_HEADER_LEN {
                return Err(P2pError::Protocol("bitfield response is truncated".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let chunk_count =
                u32::from_be_bytes([payload[32], payload[33], payload[34], payload[35]]);
            Ok(BitfieldResponse::Bitfield {
                root_hash,
                chunk_count,
                bitmap: payload[CHUNK_HEADER_LEN..].to_vec(),
            })
        }
        KIND_ERROR => Ok(BitfieldResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected bitfield response kind {other}"
        ))),
    }
}

pub(crate) fn encode_chunk_request(root_hash: &[u8; 32], chunk_index: u32) -> Result<Vec<u8>> {
    let mut payload = Vec::with_capacity(CHUNK_HEADER_LEN);
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&chunk_index.to_be_bytes());
    encode_frame(KIND_CHUNK_REQUEST, &payload)
}

pub(crate) fn encode_chunk_response(
    root_hash: &[u8; 32],
    chunk_index: u32,
    data: &[u8],
) -> Result<Vec<u8>> {
    if data.len() > MAX_PAYLOAD_LEN - CHUNK_HEADER_LEN {
        return Err(P2pError::Protocol(format!(
            "chunk data of {} bytes exceeds limit of {} bytes",
            data.len(),
            MAX_PAYLOAD_LEN - CHUNK_HEADER_LEN
        )));
    }
    let mut payload = Vec::with_capacity(CHUNK_HEADER_LEN + data.len());
    payload.extend_from_slice(root_hash);
    payload.extend_from_slice(&chunk_index.to_be_bytes());
    payload.extend_from_slice(data);
    encode_frame(KIND_CHUNK_RESPONSE, &payload)
}

pub(crate) fn decode_chunk_response(frame: &[u8]) -> Result<ChunkResponse> {
    let (kind, payload) = decode_frame(frame)?;
    match kind {
        KIND_CHUNK_RESPONSE => {
            if payload.len() < CHUNK_HEADER_LEN {
                return Err(P2pError::Protocol("chunk response is truncated".into()));
            }
            let mut root_hash = [0u8; 32];
            root_hash.copy_from_slice(&payload[..32]);
            let chunk_index =
                u32::from_be_bytes([payload[32], payload[33], payload[34], payload[35]]);
            Ok(ChunkResponse::Chunk {
                root_hash,
                chunk_index,
                data: payload[CHUNK_HEADER_LEN..].to_vec(),
            })
        }
        KIND_ERROR => Ok(ChunkResponse::Error(
            String::from_utf8_lossy(payload).into_owned(),
        )),
        other => Err(P2pError::Protocol(format!(
            "unexpected chunk response kind {other}"
        ))),
    }
}

fn encode_frame(kind: u8, payload: &[u8]) -> Result<Vec<u8>> {
    if payload.len() > MAX_PAYLOAD_LEN {
        return Err(P2pError::Protocol(format!(
            "payload of {} bytes exceeds limit of {MAX_PAYLOAD_LEN} bytes",
            payload.len()
        )));
    }
    let payload_len = u32::try_from(payload.len())
        .map_err(|_| P2pError::Protocol("payload length overflow".into()))?;

    let mut frame = Vec::with_capacity(HEADER_LEN + payload.len());
    frame.extend_from_slice(MAGIC);
    frame.push(VERSION);
    frame.push(kind);
    frame.extend_from_slice(&payload_len.to_be_bytes());
    frame.extend_from_slice(payload);
    Ok(frame)
}

fn decode_frame(frame: &[u8]) -> Result<(u8, &[u8])> {
    if frame.len() < HEADER_LEN {
        return Err(P2pError::Protocol("frame is shorter than header".into()));
    }

    let header = &frame[..HEADER_LEN];
    if !header.starts_with(MAGIC) {
        return Err(P2pError::Protocol("invalid protocol magic".into()));
    }
    let version = header[MAGIC.len()];
    if version != VERSION {
        return Err(P2pError::Protocol(format!(
            "unsupported protocol version {version}"
        )));
    }
    let kind = header[MAGIC.len() + 1];
    let len_offset = MAGIC.len() + 2;
    let payload_len = u32::from_be_bytes([
        header[len_offset],
        header[len_offset + 1],
        header[len_offset + 2],
        header[len_offset + 3],
    ]) as usize;
    if payload_len > MAX_PAYLOAD_LEN {
        return Err(P2pError::Protocol(format!(
            "declared payload length {payload_len} exceeds limit of {MAX_PAYLOAD_LEN} bytes"
        )));
    }
    let payload = &frame[HEADER_LEN..];
    if payload.len() != payload_len {
        return Err(P2pError::Protocol(format!(
            "payload length mismatch: declared {payload_len}, received {}",
            payload.len()
        )));
    }
    Ok((kind, payload))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ping_request_and_pong_response_round_trip() {
        let payload: &[u8] = b"hello lobby";
        let request = encode_ping_request(payload).expect("encode ping");
        assert_eq!(decode_ping_request(&request).expect("decode ping"), payload);

        let response = encode_pong_response(payload).expect("encode pong");
        match decode_response(&response).expect("decode pong") {
            Response::Pong(decoded) => assert_eq!(decoded, payload),
            Response::Error(message) => panic!("unexpected error response: {message}"),
        }
    }

    #[test]
    fn error_response_round_trips() {
        let frame = encode_error_response("bad frame");
        match decode_response(&frame).expect("decode error") {
            Response::Error(message) => assert_eq!(message, "bad frame"),
            Response::Pong(_) => panic!("expected error response"),
        }
    }

    #[test]
    fn oversized_payloads_are_rejected() {
        let payload = [0u8; MAX_PAYLOAD_LEN + 1];
        assert!(matches!(
            encode_ping_request(&payload),
            Err(P2pError::Protocol(_))
        ));
    }

    #[test]
    fn malformed_frames_are_rejected() {
        assert!(matches!(
            decode_ping_request(&[0u8; 4]),
            Err(P2pError::Protocol(_))
        ));

        let mut bad_magic = encode_ping_request(b"x").expect("encode");
        bad_magic[0] ^= 0xff;
        assert!(matches!(
            decode_ping_request(&bad_magic),
            Err(P2pError::Protocol(_))
        ));

        let mut bad_version = encode_ping_request(b"x").expect("encode");
        bad_version[MAGIC.len()] = 99;
        assert!(matches!(
            decode_ping_request(&bad_version),
            Err(P2pError::Protocol(_))
        ));

        let wrong_kind = encode_pong_response(b"x").expect("encode");
        assert!(matches!(
            decode_ping_request(&wrong_kind),
            Err(P2pError::Protocol(_))
        ));

        let mut truncated = encode_ping_request(b"hello").expect("encode");
        truncated.pop();
        assert!(matches!(
            decode_ping_request(&truncated),
            Err(P2pError::Protocol(_))
        ));
    }

    #[test]
    fn offer_status_and_profile_round_trip() {
        let hash = [7u8; 32];
        let req = encode_transfer_offer_status(&hash, OfferStatusCode::Completed).expect("encode");
        match decode_incoming_request(&req).expect("decode") {
            IncomingRequest::OfferStatus { root_hash, status } => {
                assert_eq!(root_hash, hash);
                assert_eq!(status, OfferStatusCode::Completed);
            }
            _ => panic!("expected offer status request"),
        }
        let ack = encode_transfer_offer_status_ack();
        assert!(matches!(
            decode_transfer_offer_status_ack(&ack).expect("decode ack"),
            OfferStatusAckResponse::Accepted
        ));

        let profile_req = encode_profile_request().expect("encode profile req");
        assert!(matches!(
            decode_incoming_request(&profile_req).expect("decode profile req"),
            IncomingRequest::Profile
        ));
        let sample = PeerProfilePayload {
            display_name: "Pixel".into(),
            avatar_id: "cat".into(),
            avatar_color_id: "mint".into(),
            platform: "android".into(),
        };
        let profile_resp = encode_profile_response(&sample).expect("encode profile resp");
        match decode_profile_response(&profile_resp).expect("decode profile resp") {
            ProfileResponse::Profile(got) => assert_eq!(got, sample),
            ProfileResponse::Error(err) => panic!("unexpected profile error: {err}"),
        }
    }
}
