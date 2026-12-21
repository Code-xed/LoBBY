use std::net::SocketAddr;
use std::time::Duration;

use iroh::{SecretKey, Signature};

use crate::error::{P2pError, Result};
use crate::peer::PeerId;
use crate::trust::unix_now_secs;

pub(crate) const DEFAULT_INVITATION_TTL: Duration = Duration::from_secs(10 * 60);

const INVITATION_PREFIX: &str = "lobby-pair-v1:";
const INVITATION_MAGIC: &[u8; 8] = b"LBBYINV1";
const ACCEPTANCE_MAGIC: &[u8; 8] = b"LBBYACP1";
const PROTOCOL_VERSION: u8 = 1;
const MAX_TOKEN_LEN: usize = 8 * 1024;
const MAX_SOCKET_ADDRS: usize = 32;
const MAX_ADDR_LEN: usize = 128;
const PUBLIC_KEY_LEN: usize = 32;
const NONCE_LEN: usize = 32;
const SIGNATURE_LEN: usize = Signature::LENGTH;
const ACCEPTANCE_BODY_LEN: usize = ACCEPTANCE_MAGIC.len() + 1 + 32 + 32 + NONCE_LEN + 8;

/// Public metadata verified from a signed pairing invitation token.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct InvitationInfo {
    pub inviter: PeerId,
    pub socket_addrs: Vec<SocketAddr>,
    pub expires_at_unix_secs: u64,
}

/// Parses and signature-checks a pairing invitation token without pairing.
pub fn inspect_invitation(token: &str) -> Result<InvitationInfo> {
    let invitation = Invitation::parse(token)?;
    Ok(InvitationInfo {
        inviter: invitation.inviter,
        socket_addrs: invitation.socket_addrs,
        expires_at_unix_secs: invitation.expires_at_unix_secs,
    })
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct Invitation {
    pub(crate) inviter: PeerId,
    pub(crate) socket_addrs: Vec<SocketAddr>,
    pub(crate) nonce: [u8; NONCE_LEN],
    pub(crate) expires_at_unix_secs: u64,
}

impl Invitation {
    pub(crate) fn create(
        secret_key: &SecretKey,
        socket_addrs: Vec<SocketAddr>,
        ttl: Duration,
    ) -> Result<String> {
        let socket_addrs: Vec<SocketAddr> =
            crate::connectivity::order_direct_candidates(&socket_addrs)
                .into_iter()
                .map(|candidate| candidate.socket_addr)
                .collect();
        if socket_addrs.is_empty() {
            return Err(P2pError::InvalidAddress(
                "at least one routable direct socket address is required".into(),
            ));
        }
        let inviter = PeerId::from_endpoint_id(secret_key.public());
        let nonce = SecretKey::generate().to_bytes();
        let expires_at_unix_secs = unix_now_secs().saturating_add(ttl.as_secs());
        let body = encode_invitation_body(inviter, &socket_addrs, &nonce, expires_at_unix_secs)?;
        let signature = secret_key.sign(&body);
        let mut token_bytes = body;
        token_bytes.extend_from_slice(&signature.to_bytes());
        Ok(format!("{INVITATION_PREFIX}{}", encode_hex(&token_bytes)))
    }

    pub(crate) fn parse(token: &str) -> Result<Self> {
        let encoded = token
            .strip_prefix(INVITATION_PREFIX)
            .ok_or_else(|| invalid_invitation("unrecognized invitation prefix"))?;
        if encoded.len() > MAX_TOKEN_LEN {
            return Err(invalid_invitation("invitation token is too large"));
        }
        let bytes = decode_hex(encoded)?;
        if bytes.len() <= SIGNATURE_LEN {
            return Err(invalid_invitation("invitation token is truncated"));
        }
        let (body, signature_bytes) = bytes.split_at(bytes.len() - SIGNATURE_LEN);
        let signature = Signature::try_from(signature_bytes)
            .map_err(|_| invalid_invitation("invalid invitation signature encoding"))?;
        let (inviter, socket_addrs, nonce, expires_at_unix_secs) = parse_invitation_body(body)?;
        let canonical =
            encode_invitation_body(inviter, &socket_addrs, &nonce, expires_at_unix_secs)?;
        if canonical != body {
            return Err(invalid_invitation("non-canonical invitation encoding"));
        }
        inviter
            .as_endpoint_id()
            .verify(body, &signature)
            .map_err(|_| invalid_invitation("invitation signature is invalid"))?;
        Ok(Self {
            inviter,
            socket_addrs,
            nonce,
            expires_at_unix_secs,
        })
    }

    pub(crate) fn is_expired(&self, now_unix_secs: u64) -> bool {
        now_unix_secs >= self.expires_at_unix_secs
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct Acceptance {
    pub(crate) inviter: PeerId,
    pub(crate) joiner: PeerId,
    pub(crate) invitation_nonce: [u8; NONCE_LEN],
    pub(crate) paired_at_unix_secs: u64,
}

pub(crate) fn create_acceptance(
    secret_key: &SecretKey,
    joiner: PeerId,
    invitation_nonce: [u8; NONCE_LEN],
    paired_at_unix_secs: u64,
) -> Vec<u8> {
    let inviter = PeerId::from_endpoint_id(secret_key.public());
    let mut body = Vec::with_capacity(ACCEPTANCE_BODY_LEN + SIGNATURE_LEN);
    body.extend_from_slice(ACCEPTANCE_MAGIC);
    body.push(PROTOCOL_VERSION);
    body.extend_from_slice(&inviter.to_bytes());
    body.extend_from_slice(&joiner.to_bytes());
    body.extend_from_slice(&invitation_nonce);
    body.extend_from_slice(&paired_at_unix_secs.to_be_bytes());
    let signature = secret_key.sign(&body);
    body.extend_from_slice(&signature.to_bytes());
    body
}

pub(crate) fn verify_acceptance(bytes: &[u8]) -> Result<Acceptance> {
    if bytes.len() != ACCEPTANCE_BODY_LEN + SIGNATURE_LEN {
        return Err(P2pError::Protocol(
            "pairing acceptance has an invalid length".into(),
        ));
    }
    let (body, signature_bytes) = bytes.split_at(ACCEPTANCE_BODY_LEN);
    let mut reader = Reader::new(body);
    if reader.take(ACCEPTANCE_MAGIC.len()) != Some(ACCEPTANCE_MAGIC.as_slice()) {
        return Err(P2pError::Protocol(
            "pairing acceptance has an invalid magic".into(),
        ));
    }
    if reader.u8() != Some(PROTOCOL_VERSION) {
        return Err(P2pError::Protocol(
            "pairing acceptance has an unsupported version".into(),
        ));
    }
    let inviter = parse_peer_from_reader(&mut reader)
        .map_err(|_| P2pError::Protocol("pairing acceptance has an invalid inviter".into()))?;
    let joiner = parse_peer_from_reader(&mut reader)
        .map_err(|_| P2pError::Protocol("pairing acceptance has an invalid joiner".into()))?;
    let invitation_nonce = parse_nonce_from_reader(&mut reader)
        .map_err(|_| P2pError::Protocol("pairing acceptance has an invalid nonce".into()))?;
    let paired_at_unix_secs = reader
        .u64()
        .ok_or_else(|| P2pError::Protocol("pairing acceptance is truncated".into()))?;
    if !reader.is_empty() {
        return Err(P2pError::Protocol(
            "pairing acceptance has trailing bytes".into(),
        ));
    }
    let signature = Signature::try_from(signature_bytes)
        .map_err(|_| P2pError::Protocol("pairing acceptance signature is malformed".into()))?;
    inviter
        .as_endpoint_id()
        .verify(body, &signature)
        .map_err(|_| P2pError::Protocol("pairing acceptance signature is invalid".into()))?;
    Ok(Acceptance {
        inviter,
        joiner,
        invitation_nonce,
        paired_at_unix_secs,
    })
}

fn encode_invitation_body(
    inviter: PeerId,
    socket_addrs: &[SocketAddr],
    nonce: &[u8; NONCE_LEN],
    expires_at_unix_secs: u64,
) -> Result<Vec<u8>> {
    if socket_addrs.is_empty() || socket_addrs.len() > MAX_SOCKET_ADDRS {
        return Err(invalid_invitation(
            "invitation must contain between 1 and 32 socket addresses",
        ));
    }
    let mut body = Vec::new();
    body.extend_from_slice(INVITATION_MAGIC);
    body.push(PROTOCOL_VERSION);
    body.extend_from_slice(&inviter.to_bytes());
    body.extend_from_slice(&expires_at_unix_secs.to_be_bytes());
    body.extend_from_slice(nonce);
    let count = u16::try_from(socket_addrs.len())
        .map_err(|_| invalid_invitation("too many socket addresses"))?;
    body.extend_from_slice(&count.to_be_bytes());
    for addr in socket_addrs {
        let text = addr.to_string();
        let bytes = text.as_bytes();
        if bytes.is_empty() || bytes.len() > MAX_ADDR_LEN {
            return Err(invalid_invitation("invalid socket address in invitation"));
        }
        let len = u16::try_from(bytes.len())
            .map_err(|_| invalid_invitation("socket address is too long"))?;
        body.extend_from_slice(&len.to_be_bytes());
        body.extend_from_slice(bytes);
    }
    Ok(body)
}

fn parse_invitation_body(body: &[u8]) -> Result<(PeerId, Vec<SocketAddr>, [u8; NONCE_LEN], u64)> {
    let mut reader = Reader::new(body);
    if reader.take(INVITATION_MAGIC.len()) != Some(INVITATION_MAGIC.as_slice()) {
        return Err(invalid_invitation("invalid invitation magic"));
    }
    if reader.u8() != Some(PROTOCOL_VERSION) {
        return Err(invalid_invitation("unsupported invitation version"));
    }
    let inviter = parse_peer_from_reader(&mut reader)?;
    let expires_at_unix_secs = reader
        .u64()
        .ok_or_else(|| invalid_invitation("invitation is truncated"))?;
    let nonce = parse_nonce_from_reader(&mut reader)?;
    let addr_count = usize::from(
        reader
            .u16()
            .ok_or_else(|| invalid_invitation("invitation is truncated"))?,
    );
    if addr_count == 0 || addr_count > MAX_SOCKET_ADDRS {
        return Err(invalid_invitation("invalid invitation address count"));
    }
    let mut socket_addrs = Vec::with_capacity(addr_count);
    for _ in 0..addr_count {
        let len = usize::from(
            reader
                .u16()
                .ok_or_else(|| invalid_invitation("invitation is truncated"))?,
        );
        if len == 0 || len > MAX_ADDR_LEN {
            return Err(invalid_invitation("invalid invitation address length"));
        }
        let bytes = reader
            .take(len)
            .ok_or_else(|| invalid_invitation("invitation is truncated"))?;
        let text = std::str::from_utf8(bytes)
            .map_err(|_| invalid_invitation("invitation address is not valid UTF-8"))?;
        let addr = text
            .parse::<SocketAddr>()
            .map_err(|_| invalid_invitation("invitation address is invalid"))?;
        socket_addrs.push(addr);
    }
    if !reader.is_empty() {
        return Err(invalid_invitation("invitation has trailing bytes"));
    }
    Ok((inviter, socket_addrs, nonce, expires_at_unix_secs))
}

fn parse_peer_from_reader(reader: &mut Reader<'_>) -> Result<PeerId> {
    let bytes = reader
        .take(PUBLIC_KEY_LEN)
        .ok_or_else(|| invalid_invitation("peer id is truncated"))?;
    let mut key = [0u8; PUBLIC_KEY_LEN];
    key.copy_from_slice(bytes);
    PeerId::from_bytes(key).map_err(|_| invalid_invitation("peer id is invalid"))
}

fn parse_nonce_from_reader(reader: &mut Reader<'_>) -> Result<[u8; NONCE_LEN]> {
    let bytes = reader
        .take(NONCE_LEN)
        .ok_or_else(|| invalid_invitation("nonce is truncated"))?;
    let mut nonce = [0u8; NONCE_LEN];
    nonce.copy_from_slice(bytes);
    Ok(nonce)
}

fn invalid_invitation(message: &str) -> P2pError {
    P2pError::InvalidInvitation(message.into())
}

pub(crate) fn encode_hex(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for byte in bytes {
        out.push(HEX[usize::from(byte >> 4)] as char);
        out.push(HEX[usize::from(byte & 0x0f)] as char);
    }
    out
}

fn decode_hex(value: &str) -> Result<Vec<u8>> {
    let bytes = value.as_bytes();
    if bytes.len() & 1 != 0 {
        return Err(invalid_invitation("invitation encoding is not valid hex"));
    }
    let mut out = Vec::with_capacity(bytes.len() / 2);
    for pair in bytes.chunks_exact(2) {
        let high = hex_nibble(pair[0])
            .ok_or_else(|| invalid_invitation("invitation encoding is not valid hex"))?;
        let low = hex_nibble(pair[1])
            .ok_or_else(|| invalid_invitation("invitation encoding is not valid hex"))?;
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

struct Reader<'a> {
    bytes: &'a [u8],
    offset: usize,
}

impl<'a> Reader<'a> {
    fn new(bytes: &'a [u8]) -> Self {
        Self { bytes, offset: 0 }
    }

    fn take(&mut self, len: usize) -> Option<&'a [u8]> {
        let end = self.offset.checked_add(len)?;
        let slice = self.bytes.get(self.offset..end)?;
        self.offset = end;
        Some(slice)
    }

    fn u8(&mut self) -> Option<u8> {
        self.take(1).map(|bytes| bytes[0])
    }

    fn u16(&mut self) -> Option<u16> {
        let bytes = self.take(2)?;
        Some(u16::from_be_bytes([bytes[0], bytes[1]]))
    }

    fn u64(&mut self) -> Option<u64> {
        let bytes = self.take(8)?;
        let mut value = [0u8; 8];
        value.copy_from_slice(bytes);
        Some(u64::from_be_bytes(value))
    }

    fn is_empty(&self) -> bool {
        self.offset == self.bytes.len()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_token(ttl: Duration) -> (SecretKey, Invitation, String) {
        let key = SecretKey::generate();
        let addrs = vec![SocketAddr::from(([127, 0, 0, 1], 44444))];
        let token = Invitation::create(&key, addrs.clone(), ttl).expect("create invitation");
        let invitation = Invitation::parse(&token).expect("parse invitation");
        (key, invitation, token)
    }

    #[test]
    fn invitation_round_trips_and_detects_tampering() {
        let (key, invitation, token) = sample_token(Duration::from_secs(60));
        assert_eq!(invitation.inviter, PeerId::from_endpoint_id(key.public()));
        assert_eq!(
            invitation.socket_addrs,
            vec![SocketAddr::from(([127, 0, 0, 1], 44444))]
        );
        assert!(!invitation.is_expired(invitation.expires_at_unix_secs - 1));
        assert!(invitation.is_expired(invitation.expires_at_unix_secs));

        let mut tampered = token.into_bytes();
        let last = tampered.last_mut().expect("token is not empty");
        *last = if *last == b'0' { b'1' } else { b'0' };
        let tampered = String::from_utf8(tampered).expect("token is ascii");
        assert!(matches!(
            Invitation::parse(&tampered),
            Err(P2pError::InvalidInvitation(_))
        ));
        assert!(matches!(
            Invitation::parse("not-a-token"),
            Err(P2pError::InvalidInvitation(_))
        ));
    }

    #[test]
    fn malformed_hex_is_rejected() {
        assert!(matches!(
            Invitation::parse("lobby-pair-v1:zz"),
            Err(P2pError::InvalidInvitation(_))
        ));
        assert!(matches!(
            Invitation::parse("lobby-pair-v1:0"),
            Err(P2pError::InvalidInvitation(_))
        ));
    }

    #[test]
    fn acceptance_round_trips_and_detects_tampering() {
        let inviter_key = SecretKey::generate();
        let joiner_key = SecretKey::generate();
        let inviter = PeerId::from_endpoint_id(inviter_key.public());
        let joiner = PeerId::from_endpoint_id(joiner_key.public());
        let nonce = [9u8; NONCE_LEN];
        let mut encoded = create_acceptance(&inviter_key, joiner, nonce, 12345);
        let acceptance = verify_acceptance(&encoded).expect("verify acceptance");
        assert_eq!(
            acceptance,
            Acceptance {
                inviter,
                joiner,
                invitation_nonce: nonce,
                paired_at_unix_secs: 12345,
            }
        );

        let last = encoded.last_mut().expect("acceptance is not empty");
        *last ^= 0xff;
        assert!(matches!(
            verify_acceptance(&encoded),
            Err(P2pError::Protocol(_))
        ));
        assert!(matches!(
            verify_acceptance(&encoded[..encoded.len() - 1]),
            Err(P2pError::Protocol(_))
        ));
    }
}
