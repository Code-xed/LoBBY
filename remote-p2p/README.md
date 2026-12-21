# LoBBY Remote P2P (experimental)

This directory contains the Rust slices of the relay-free LoBBY Remote P2P engine
described in `Implementation Sketches Don't Track/P2P-DRAFT.md` (8 phases total).

## Crates

- **`lobby-p2p-core`** — direct-only Iroh/QUIC endpoint, trust allowlist enforced
  through Iroh endpoint hooks, signed pairing invitations, persisted trust
  snapshots, and framed application protocols over bidirectional QUIC streams.
- **`lobby-p2p-ffi`** — UniFFI wrapper for identity export, invitation pairing,
  trust snapshots, direct connections, and ping/pong plus an `uniffi-bindgen`
  binary for generating Kotlin/Swift bindings in later integration phases.

## Current slices

### Phase 1 — direct authenticated transport

- All Iroh relay transports, address lookups, and port mapping are disabled:
  `RelayMode::Disabled`, `clear_relay_transports()`, `clear_address_lookup()`,
  `AddrFilter::ip_only()`, and `PortmapperConfig::Disabled`.
- Peers dial by Ed25519 endpoint identity plus direct UDP socket addresses.
- `EndpointHooks::before_connect` and `EndpointHooks::after_handshake` gate the
  main application ALPN on the trust allowlist.
- The same allowlist is rechecked by the accept loop and request handler so
  revocation also stops existing sessions.
- Application protocol frames carry magic, version, kind, and bounded payload
  length (`64 KiB` max), starting with authenticated ping/pong.

### Phase 2 — identity, pairing, and revocation

- Node identities are Ed25519 keys and can be exported from the core for secure
  persistence across restarts.
- `create_invitation()` produces a signed, expiring, single-use
  `lobby-pair-v1:<hex>` token containing the inviter identity, nonce, expiry,
  and direct socket addresses.
- `accept_invitation()` dials the invited address on the dedicated
  `lobby-p2p-pair/1` ALPN, presents the invitation, verifies the inviter's
  signed acceptance record, and records mutual trust. The inviter consumes the
  invitation nonce atomically so replays fail.
- `revoke_peer()` removes trust immediately and records a revocation tombstone.
  `trust_peer()` explicitly restores trust.
- `export_trust_snapshot()` / `import_trust_snapshot()` persist trusted device
  records, revocations, and consumed invitation nonces across restarts.

File transfer, DHT discovery, hole punching, and Android/Desktop/iOS integration
remain deferred to later phases.

## Local commands (CI is authoritative)

```sh
cd remote-p2p
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
```

GitHub Actions runs these checks in `.github/workflows/remote-p2p.yml` for
changes under `remote-p2p/**`.
