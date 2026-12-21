# Remote P2P (experimental)

LoBBY Remote P2P is an experimental, relay-free direct transport branch targeting
the architecture in `P2P-DRAFT.md`. It lives in `remote-p2p/` as a separate Rust
workspace and is not wired into the Android, desktop, or shared KMP builds yet.

## Implemented first slice

- **Direct-only Iroh/QUIC endpoint:** built with `RelayMode::Disabled`, relay
  transports cleared, address lookup services cleared, IP-only address filter,
  and port mapping disabled. There is no TURN/relay/circuit fallback.
- **Syncthing-style trust gate:** each node keeps an explicit allowlist of
  Ed25519 endpoint identities. Outgoing dials are rejected before packets are
  sent if the peer is untrusted; incoming and outgoing handshakes are rejected
  after the TLS handshake if the authenticated endpoint identity is not trusted
  or the ALPN is not `lobby-p2p/1`. Revocation is checked again when serving
  requests on existing connections.
- **Out-of-band direct addressing:** peers exchange their endpoint identity and
  bound UDP socket addresses directly. Discovery and NAT traversal are not in
  this slice.
- **Framed authenticated protocol:** the first request type is ping/pong with a
  bounded payload (`64 KiB`), protocol magic, and version byte.
- **UniFFI wrapper:** `lobby-p2p-ffi` exposes node creation, trust management,
  local address inspection, direct connection establishment, and ping/pong for
  later Kotlin/Swift integration.

## Verification

`.github/workflows/remote-p2p.yml` runs formatting, Clippy, and workspace tests
on GitHub Actions. Core integration tests bind loopback endpoints and verify:

1. trusted peers establish a direct IP path and exchange authenticated pings;
2. untrusted outgoing dials fail locally;
3. untrusted incoming handshakes are rejected;
4. revoking a peer stops existing connection requests and reconnects;
5. dialing a different identity at the same socket address fails;
6. oversized payloads are rejected without breaking the connection.

## Deferred

- Device pairing/invitations and signed manifests
- DHT/bootstrap discovery and direct-only NAT traversal experiments
- Resumable content-addressed (BLAKE3) file transfers and multi-source swarms
- Android/Desktop/iOS native library packaging and KMP APIs
- Public plugin API
