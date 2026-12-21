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

const HASH_LEN: usize = 32;
const CHUNK_HEADER_LEN: usize = HASH_LEN + 4;

pub(crate) enum IncomingRequest<'a> {
    Ping(&'a [u8]),
    Chunk {
        root_hash: [u8; 32],
        chunk_index: u32,
    },
    Bitfield {
        root_hash: [u8; 32],
    },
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
        other => Err(P2pError::Protocol(format!(
            "unexpected request kind {other}"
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
}
