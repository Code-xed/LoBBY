# Remote P2P (experimental)

LoBBY Remote P2P is an experimental, relay-free direct transport branch targeting
the architecture in `P2P-DRAFT.md`. The draft defines 8 phases; Phases 1–3 are
implemented. It lives in `remote-p2p/` as a separate Rust workspace and is not
wired into the Android, desktop, or shared KMP builds yet.

## Implemented slices

### Phase 1 — direct authenticated transport

- **Direct-only Iroh/QUIC endpoint:** built with `RelayMode::Disabled`, relay
  transports cleared, address lookup services cleared, IP-only address filter,
  and port mapping disabled. There is no TURN/relay/circuit fallback.
- **Syncthing-style trust gate:** each node keeps an explicit allowlist of
  Ed25519 endpoint identities. Outgoing dials are rejected before packets are
  sent if the peer is untrusted; incoming and outgoing handshakes are rejected
  after the TLS handshake if the authenticated endpoint identity is not trusted
  or the ALPN is not `lobby-p2p/1`. Revocation is checked again when serving
  requests on existing connections.
- **Framed authenticated protocol:** the first request type is ping/pong with a
  bounded payload (`64 KiB`), protocol magic, and version byte.
- **UniFFI wrapper:** `lobby-p2p-ffi` exposes node creation, trust management,
  local address inspection, direct connection establishment, and ping/pong for
  later Kotlin/Swift integration.

### Phase 2 — identity, pairing, and revocation

- **Persistent identity:** the 32-byte Ed25519 secret key can be exported and
  passed back through `NodeConfig` so a device keeps the same endpoint identity
  across restarts. Secret storage is left to the host platform.
- **Signed invitations:** `create_invitation()` returns an expiring, single-use
  `lobby-pair-v1:<hex>` token signed by the inviter. It contains the inviter
  identity, random nonce, expiry timestamp, and direct socket addresses.
- **Mutual pairing over QUIC:** `accept_invitation()` dials the inviter using
  the dedicated `lobby-p2p-pair/1` ALPN. The inviter verifies the invitation
  signature and identity, atomically consumes the nonce, records the joiner as
  trusted, and returns a signed acceptance record. The joiner verifies that
  record before trusting the inviter. No application session is granted before
  this exchange succeeds.
- **Persistent trust and revocation:** `export_trust_snapshot()` and
  `import_trust_snapshot()` persist trusted device records, revocation records,
  and consumed invitation nonces so replays remain blocked after restart.
  `revoke_peer()` stops existing connections and records a revocation;
  `trust_peer()` explicitly restores trust.
- **UniFFI exposure:** pairing, identity export, trust device listings, and
  snapshot import/export are available in `lobby-p2p-ffi`.

### Phase 3 — Mainline DHT peer discovery

- **Opt-in Mainline DHT discovery:** `DhtDiscoveryConfig` on `NodeConfig`
  configures DHT bootstrap nodes, direct-IP-only publication, announcement
  freshness, lookup timeout, and republish interval. Default nodes remain
  offline with no DHT client or address lookup.
- **Signed, expiring announcements:** publishing stores a signed pkarr endpoint
  record as a BEP44 mutable Mainline DHT item keyed by the endpoint identity.
  Only direct IP socket addresses are published; relay and custom addresses are
  filtered or rejected. Announcements are re-signed and refreshed on the
  configured interval, and lookups reject malformed, expired, far-future,
  wrong-identity, relay-containing, or unusable-address records fail closed.
- **Trust-gated discovery:** `resolve_peer()`, `connect_peer()`, and
  `ping_peer()` refuse untrusted or revoked peers before starting a DHT lookup
  and recheck trust after resolution. Discovery never grants access: the TLS
  identity verification and trust hooks still gate every accepted session and
  request.
- **Privacy scope:** like Iroh's Mainline DHT address lookup, these signed
  pkarr/BEP44 records are public and keyed by endpoint identity, so enabling
  discovery exposes the node's direct IP addresses to DHT observers. The
  feature is opt-in and carries no private swarm metadata. Opaque,
  secret-derived lookup keys and encrypted records for private swarms remain
  deferred to the private swarm phase.
- **UniFFI exposure:** `new_with_discovery()`, `resolve_peer()`,
  `connect_peer()`, and `ping_peer()` are available in `lobby-p2p-ffi`.

## Verification

`.github/workflows/remote-p2p.yml` runs formatting, Clippy, and workspace tests
on GitHub Actions. Core integration tests bind loopback endpoints and verify:

1. trusted peers establish a direct IP path and exchange authenticated pings;
2. untrusted outgoing dials fail locally;
3. untrusted incoming handshakes are rejected;
4. revoking a peer stops existing connection requests and reconnects;
5. dialing a different identity at the same socket address fails;
6. oversized payloads are rejected without breaking the connection;
7. pairing invitations establish mutual trust and are single-use;
8. expired and tampered invitations are rejected;
9. identity, revocations, and consumed invitations survive snapshot restore;
10. trusted peers discover each other over a local Mainline DHT testnet, resolve
    direct addresses, and establish direct connections;
11. untrusted and revoked announced peers are rejected fail closed;
12. relay-bearing announcements are rejected and disabled discovery fails
    closed while explicit direct addresses still work.

## Deferred

- Direct-only NAT traversal experiments (Phase 4)
- Private swarm discovery and encrypted swarm metadata (Phase 6)
- Single-source resumable BLAKE3 transfers and multi-source swarms (Phases 5–6)
- Android/Windows/iOS native library packaging and KMP APIs (Phase 7)
- Public plugin API (Phase 8)
