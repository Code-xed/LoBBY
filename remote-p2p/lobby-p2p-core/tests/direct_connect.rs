use std::net::SocketAddr;
use std::sync::Arc;

use lobby_p2p_core::{DirectAddress, NodeConfig, P2pError, P2pNode, PeerId, MAX_PAYLOAD_LEN};

fn loopback() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 0))
}

async fn bind_loopback_node() -> Arc<P2pNode> {
    P2pNode::bind(NodeConfig {
        secret_key: None,
        trusted_peers: Vec::new(),
        bind_addrs: vec![loopback()],
        trust_state: None,
        discovery: None,
        ..Default::default()
    })
    .await
    .expect("bind loopback node")
}

async fn bind_mutually_trusted_nodes() -> (Arc<P2pNode>, Arc<P2pNode>) {
    let a = bind_loopback_node().await;
    let b = bind_loopback_node().await;
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());
    (a, b)
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn trusted_peers_connect_directly_and_ping() {
    let (a, b) = bind_mutually_trusted_nodes().await;
    let b_id = b.peer_id();
    let address = b.local_address();
    assert!(!address.socket_addrs.is_empty());

    let connection = a.connect(address).await.expect("direct connect");
    assert_eq!(connection.remote_peer_id(), b_id);

    let reply = connection.ping(b"hello lobby").await.expect("first ping");
    assert_eq!(reply.payload.as_slice(), b"hello lobby".as_slice());
    assert!(
        connection.is_direct(),
        "loopback connection must use a direct IP path"
    );

    let second = connection
        .ping(b"second request")
        .await
        .expect("second ping");
    assert_eq!(second.payload.as_slice(), b"second request".as_slice());

    connection.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn untrusted_peer_is_rejected_before_dialing() {
    let a = bind_loopback_node().await;
    let b = bind_loopback_node().await;
    let b_id = b.peer_id();

    let error = match a.connect(b.local_address()).await {
        Ok(_) => panic!("dialing an untrusted peer must fail"),
        Err(error) => error,
    };
    assert!(matches!(error, P2pError::UntrustedPeer(peer) if peer == b_id));

    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn untrusted_incoming_handshake_is_rejected() {
    let server = bind_loopback_node().await;
    let client = bind_loopback_node().await;
    client.trust_peer(server.peer_id());
    // The server deliberately does not trust the client.

    let outcome = match client.connect(server.local_address()).await {
        Ok(connection) => connection.ping(b"should not be served").await,
        Err(error) => Err(error),
    };
    assert!(
        outcome.is_err(),
        "an untrusted incoming peer must not get an accepted session"
    );

    client.close().await;
    server.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn revoking_a_peer_blocks_existing_connection_and_reconnect() {
    let (a, b) = bind_mutually_trusted_nodes().await;
    let b_id = b.peer_id();
    let address = b.local_address();

    let connection = a.connect(address.clone()).await.expect("initial connect");
    let before = connection
        .ping(b"before")
        .await
        .expect("ping before revoke");
    assert_eq!(before.payload.as_slice(), b"before".as_slice());

    a.revoke_peer(b_id);
    assert!(!a.trusted_peers().contains(&b_id));

    assert!(matches!(
        connection.ping(b"after").await,
        Err(P2pError::UntrustedPeer(peer)) if peer == b_id
    ));
    assert!(matches!(
        a.connect(address.clone()).await,
        Err(P2pError::UntrustedPeer(peer)) if peer == b_id
    ));

    a.trust_peer(b_id);
    let reconnected = a.connect(address).await.expect("reconnect after re-trust");
    let again = reconnected
        .ping(b"again")
        .await
        .expect("ping after re-trust");
    assert_eq!(again.payload.as_slice(), b"again".as_slice());

    connection.close();
    reconnected.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn receiving_peer_revocation_stops_existing_connection() {
    let (a, b) = bind_mutually_trusted_nodes().await;
    let connection = b.connect(a.local_address()).await.expect("connect");

    let before = connection
        .ping(b"before")
        .await
        .expect("ping before revoke");
    assert_eq!(before.payload.as_slice(), b"before".as_slice());

    // Revoke only on the receiving side; the dialing side still trusts `a`.
    a.revoke_peer(b.peer_id());
    assert!(connection.ping(b"after").await.is_err());

    connection.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn dialing_a_different_identity_at_the_same_address_fails() {
    let a = bind_loopback_node().await;
    let b = bind_loopback_node().await;
    let c = bind_loopback_node().await;

    a.trust_peer(c.peer_id());
    let wrong_identity_address = DirectAddress::new(c.peer_id(), b.local_address().socket_addrs);

    assert!(
        a.connect(wrong_identity_address).await.is_err(),
        "the TLS handshake must bind the connection to the expected endpoint id"
    );

    a.close().await;
    b.close().await;
    c.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn oversized_payload_is_rejected_without_breaking_connection() {
    let (a, b) = bind_mutually_trusted_nodes().await;
    let connection = a.connect(b.local_address()).await.expect("connect");
    let oversized = [0u8; MAX_PAYLOAD_LEN + 1];

    assert!(matches!(
        connection.ping(&oversized).await,
        Err(P2pError::Protocol(_))
    ));
    let reply = connection.ping(b"still alive").await.expect("small ping");
    assert_eq!(reply.payload.as_slice(), b"still alive".as_slice());

    connection.close();
    a.close().await;
    b.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn peer_id_round_trip_via_public_api() {
    let node = bind_loopback_node().await;
    let id = node.peer_id();
    let parsed = PeerId::parse(&id.to_string()).expect("parse peer id display");
    assert_eq!(parsed, id);
    assert_eq!(node.local_address().peer_id, parsed);

    node.close().await;
}
