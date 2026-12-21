use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use iroh::address_lookup::{EndpointData, EndpointInfo};
use iroh::{SecretKey, TransportAddr};
use lobby_p2p_core::{DhtDiscoveryConfig, DirectAddress, NodeConfig, P2pError, P2pNode, PeerId};
use n0_mainline::{DhtBuilder, MutableItem, Testnet};
use tokio::time::{sleep, timeout, Instant};

fn loopback() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 0))
}

fn discovery_config(testnet: &Testnet) -> DhtDiscoveryConfig {
    DhtDiscoveryConfig::new()
        .with_bootstrap_nodes(testnet.bootstrap.clone())
        .with_max_record_age(Duration::from_secs(120))
        .with_resolve_timeout(Duration::from_secs(5))
        .with_republish_interval(Duration::from_secs(2))
}

async fn bind_node(config: NodeConfig) -> Arc<P2pNode> {
    P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..config
    })
    .await
    .expect("bind loopback node")
}

async fn wait_for_resolved(node: &Arc<P2pNode>, peer: PeerId) -> DirectAddress {
    let deadline = Instant::now() + Duration::from_secs(30);
    loop {
        match node.resolve_peer(peer).await {
            Ok(address) => return address,
            Err(err) => {
                let retryable = matches!(
                    err,
                    P2pError::PeerNotFound(_) | P2pError::DiscoveryTimeout(_)
                );
                if !retryable || Instant::now() >= deadline {
                    panic!("peer discovery did not succeed: {err:?}");
                }
                sleep(Duration::from_millis(100)).await;
            }
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn trusted_peers_discover_each_other_over_local_dht_and_connect() {
    let testnet = Testnet::new(3).await.expect("start local DHT testnet");
    let a = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;
    let a_id = a.peer_id();
    let b_id = b.peer_id();
    a.trust_peer(b_id);
    b.trust_peer(a_id);

    let b_local = b.local_address();
    let resolved_b = wait_for_resolved(&a, b_id).await;
    assert_eq!(resolved_b.peer_id, b_id);
    assert!(
        resolved_b
            .socket_addrs
            .iter()
            .any(|addr| b_local.socket_addrs.contains(addr)),
        "resolved announcement must contain the peer's direct bound socket"
    );
    let resolved_a = wait_for_resolved(&b, a_id).await;
    assert_eq!(resolved_a.peer_id, a_id);

    let connection = a.connect_peer(b_id).await.expect("connect via DHT");
    assert_eq!(connection.remote_peer_id(), b_id);
    assert!(connection.is_direct());
    let reply = connection.ping(b"via dht").await.expect("ping via DHT");
    assert_eq!(reply.payload.as_slice(), b"via dht".as_slice());
    connection.close();

    let ping = a
        .ping_peer(b_id, b"ping_peer via dht")
        .await
        .expect("ping peer via DHT");
    assert_eq!(ping.payload.as_slice(), b"ping_peer via dht".as_slice());

    a.close().await;
    b.close().await;
    drop(testnet);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn untrusted_or_revoked_announced_peer_is_rejected_fail_closed() {
    let testnet = Testnet::new(3).await.expect("start local DHT testnet");
    let publisher = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;
    let observer = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;
    let dialer = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;
    let publisher_id = publisher.peer_id();

    // Prove the announcement is present and resolvable in the local DHT.
    observer.trust_peer(publisher_id);
    let announced = wait_for_resolved(&observer, publisher_id).await;
    assert_eq!(announced.peer_id, publisher_id);

    // Discovery must not grant access to the untrusted dialer.
    assert!(!dialer.is_trusted(publisher_id));
    assert!(matches!(
        dialer.resolve_peer(publisher_id).await,
        Err(P2pError::UntrustedPeer(peer)) if peer == publisher_id
    ));
    assert!(matches!(
        dialer.connect_peer(publisher_id).await,
        Err(P2pError::UntrustedPeer(peer)) if peer == publisher_id
    ));

    // Even after trusting, the publisher still does not trust the dialer, so
    // the incoming handshake is rejected by the trust gate.
    dialer.trust_peer(publisher_id);
    let blocked = match dialer.connect_peer(publisher_id).await {
        Ok(connection) => {
            let result = connection.ping(b"must not be served").await;
            connection.close();
            result
        }
        Err(error) => Err(error),
    };
    assert!(
        blocked.is_err(),
        "discovery must not bypass the receiving peer's trust allowlist"
    );

    // Revocation takes effect immediately for discovery-based connections.
    dialer.revoke_peer(publisher_id);
    assert!(matches!(
        dialer.resolve_peer(publisher_id).await,
        Err(P2pError::UntrustedPeer(peer)) if peer == publisher_id
    ));
    assert!(matches!(
        dialer.connect_peer(publisher_id).await,
        Err(P2pError::UntrustedPeer(peer)) if peer == publisher_id
    ));

    publisher.close().await;
    observer.close().await;
    dialer.close().await;
    drop(testnet);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn discovery_disabled_keeps_default_node_offline_and_fails_closed() {
    let a = bind_node(NodeConfig::default()).await;
    let b = bind_node(NodeConfig::default()).await;
    let b_id = b.peer_id();
    a.trust_peer(b_id);
    b.trust_peer(a.peer_id());

    assert!(matches!(
        a.resolve_peer(b_id).await,
        Err(P2pError::DiscoveryDisabled)
    ));
    assert!(matches!(
        a.connect_peer(b_id).await,
        Err(P2pError::DiscoveryDisabled)
    ));

    let connection = a
        .connect(b.local_address())
        .await
        .expect("explicit direct addresses still work without discovery");
    let reply = connection.ping(b"direct").await.expect("direct ping");
    assert_eq!(reply.payload.as_slice(), b"direct".as_slice());
    connection.close();

    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn relay_announcement_is_rejected_fail_closed() {
    let testnet = Testnet::new(3).await.expect("start local DHT testnet");
    let resolver = bind_node(NodeConfig {
        discovery: Some(discovery_config(&testnet)),
        ..Default::default()
    })
    .await;

    let peer_key = SecretKey::generate();
    let peer_id = PeerId::from_bytes(*peer_key.public().as_bytes()).expect("peer id");
    resolver.trust_peer(peer_id);

    let relay_url = "https://relay.example.invalid"
        .parse::<iroh::RelayUrl>()
        .expect("relay url");
    let info = EndpointInfo::from_parts(
        peer_key.public(),
        EndpointData::new(vec![
            TransportAddr::Ip(SocketAddr::from(([127, 0, 0, 1], 4000))),
            TransportAddr::Relay(relay_url),
        ]),
    );
    let packet = info
        .to_pkarr_signed_packet(&peer_key, 30)
        .expect("sign relay announcement");
    let item = MutableItem::new_signed_unchecked(
        *peer_key.public().as_bytes(),
        packet.signature().to_bytes(),
        packet.encoded_packet(),
        packet.timestamp().as_micros() as i64,
        None,
    );

    let mut dht_builder = DhtBuilder::default();
    dht_builder.bootstrap(&testnet.bootstrap);
    let publisher = dht_builder.build().expect("build DHT publisher");
    publisher
        .put_mutable(item, None)
        .await
        .expect("publish relay announcement to local DHT");

    let result = timeout(Duration::from_secs(10), resolver.resolve_peer(peer_id))
        .await
        .expect("lookup should finish");
    match result {
        Err(P2pError::InvalidAnnouncement(reason)) => {
            assert!(
                reason.contains("relay"),
                "rejection should explain relay policy, got: {reason}"
            );
        }
        other => panic!("relay announcement must be rejected, got: {other:?}"),
    }

    resolver.close().await;
    drop(testnet);
}
