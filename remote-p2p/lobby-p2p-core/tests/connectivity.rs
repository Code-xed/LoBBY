use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use lobby_p2p_core::{
    AddressClass, ConnectivityConfig, DhtDiscoveryConfig, DirectAddress, NodeConfig, P2pError,
    P2pNode,
};
use n0_mainline::Testnet;
use tokio::time::{sleep, Instant};

fn loopback() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 0))
}

async fn bind_node(config: NodeConfig) -> Arc<P2pNode> {
    P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..config
    })
    .await
    .expect("bind loopback node")
}

fn fast_connectivity() -> ConnectivityConfig {
    ConnectivityConfig::new()
        .with_hole_punch_attempts(2)
        .with_hole_punch_interval(Duration::from_millis(50))
        .with_attempt_timeout(Duration::from_millis(250))
        .with_total_timeout(Duration::from_secs(2))
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn simultaneous_direct_dial_connects_without_relay() {
    let a = bind_node(NodeConfig {
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig {
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());

    let addr_a = a.local_address();
    let addr_b = b.local_address();
    let (res_a, res_b) = tokio::join!(a.connect_with_report(addr_b), b.connect_with_report(addr_a));
    let (conn_a, report_a) = res_a.expect("a direct connect");
    let (conn_b, report_b) = res_b.expect("b direct connect");

    assert!(conn_a.is_direct());
    assert!(conn_b.is_direct());
    assert_eq!(report_a.selected_class, AddressClass::Loopback);
    assert_eq!(report_b.selected_class, AddressClass::Loopback);
    assert!(report_a.rounds_attempted >= 1);

    let reply = conn_a.ping(b"punch").await.expect("ping after direct dial");
    assert_eq!(reply.payload.as_slice(), b"punch".as_slice());

    conn_a.close();
    conn_b.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn mixed_unreachable_and_valid_candidates_selects_working_route() {
    let a = bind_node(NodeConfig {
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig::default()).await;
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());

    let dead_port = {
        let sock = std::net::UdpSocket::bind(loopback()).expect("reserve unused port");
        sock.local_addr().expect("unused port addr")
    };
    let mut candidates = vec![dead_port];
    candidates.extend(b.local_address().socket_addrs);

    let (conn, report) = a
        .connect_with_report(DirectAddress::new(b.peer_id(), candidates))
        .await
        .expect("should connect via live loopback candidate");
    assert!(conn.is_direct());
    assert!(b
        .local_address()
        .socket_addrs
        .contains(&report.selected_addr));
    assert_eq!(report.selected_class, AddressClass::Loopback);
    assert!(report.attempts.iter().any(|attempt| attempt.succeeded));

    conn.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn unreachable_direct_candidates_fail_closed_with_no_direct_route() {
    let a = bind_node(NodeConfig {
        connectivity: ConnectivityConfig::new()
            .with_hole_punch_attempts(2)
            .with_hole_punch_interval(Duration::from_millis(25))
            .with_attempt_timeout(Duration::from_millis(120))
            .with_total_timeout(Duration::from_millis(600)),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig::default()).await;
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());

    let dead = {
        let sock = std::net::UdpSocket::bind(loopback()).expect("reserve unused port");
        sock.local_addr().expect("unused port addr")
    };
    let err = match a
        .connect_with_report(DirectAddress::new(b.peer_id(), vec![dead]))
        .await
    {
        Ok(_) => panic!("unreachable direct candidate must fail closed"),
        Err(err) => err,
    };
    assert!(
        matches!(err, P2pError::NoDirectRoute(_)),
        "expected NoDirectRoute, got: {err:?}"
    );

    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn untrusted_peer_rejected_before_nat_traversal() {
    let a = bind_node(NodeConfig {
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig::default()).await;
    let b_id = b.peer_id();

    let err = match a.connect_with_report(b.local_address()).await {
        Ok(_) => panic!("untrusted connect_with_report must fail"),
        Err(err) => err,
    };
    assert!(matches!(err, P2pError::UntrustedPeer(peer) if peer == b_id));

    let err_peer = match a.connect_peer_with_report(b_id).await {
        Ok(_) => panic!("untrusted connect_peer_with_report must fail"),
        Err(err) => err,
    };
    assert!(matches!(err_peer, P2pError::UntrustedPeer(peer) if peer == b_id));

    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn portmapper_opt_in_keeps_relay_disabled() {
    let node = bind_node(NodeConfig {
        connectivity: ConnectivityConfig::new().with_portmapper(true),
        ..Default::default()
    })
    .await;
    let candidates = node.candidate_addresses();
    assert!(!candidates.is_empty());
    assert!(candidates
        .iter()
        .all(|candidate| candidate.socket_addr.port() > 0));
    node.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn connect_peer_with_report_discovers_over_local_dht() {
    let testnet = Testnet::new(3).await.expect("start local DHT testnet");
    let dht_cfg = DhtDiscoveryConfig::new()
        .with_bootstrap_nodes(testnet.bootstrap.clone())
        .with_max_record_age(Duration::from_secs(120))
        .with_resolve_timeout(Duration::from_secs(5))
        .with_republish_interval(Duration::from_secs(2));

    let a = bind_node(NodeConfig {
        discovery: Some(dht_cfg.clone()),
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    let b = bind_node(NodeConfig {
        discovery: Some(dht_cfg),
        connectivity: fast_connectivity(),
        ..Default::default()
    })
    .await;
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());

    let deadline = Instant::now() + Duration::from_secs(30);
    loop {
        match a.resolve_peer(b.peer_id()).await {
            Ok(_) => break,
            Err(P2pError::PeerNotFound(_) | P2pError::DiscoveryTimeout(_))
                if Instant::now() < deadline =>
            {
                sleep(Duration::from_millis(100)).await;
            }
            Err(err) => panic!("DHT lookup failed: {err:?}"),
        }
    }

    let (conn, report) = a
        .connect_peer_with_report(b.peer_id())
        .await
        .expect("connect_peer_with_report over local DHT");
    assert!(conn.is_direct());
    assert_eq!(report.selected_class, AddressClass::Loopback);
    let reply = conn.ping(b"nat+dht").await.expect("ping after DHT+NAT");
    assert_eq!(reply.payload.as_slice(), b"nat+dht".as_slice());

    conn.close();
    a.close().await;
    b.close().await;
    drop(testnet);
}
