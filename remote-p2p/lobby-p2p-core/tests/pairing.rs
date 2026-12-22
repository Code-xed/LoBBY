use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use lobby_p2p_core::{inspect_invitation, NodeConfig, P2pError, P2pNode, TRUST_SNAPSHOT_VERSION};

fn loopback() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 0))
}

async fn bind_loopback_node() -> Arc<P2pNode> {
    P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..Default::default()
    })
    .await
    .expect("bind loopback node")
}

async fn bind_loopback_node_at(addr: SocketAddr, mut config: NodeConfig) -> Arc<P2pNode> {
    config.bind_addrs = vec![addr];
    let mut last_err = None;
    for _ in 0..80 {
        match P2pNode::bind(config.clone()).await {
            Ok(node) => return node,
            Err(err) => {
                last_err = Some(err);
                tokio::time::sleep(Duration::from_millis(25)).await;
            }
        }
    }
    panic!("bind loopback node at address: {:?}", last_err.unwrap());
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn pairing_establishes_mutual_trust_and_is_single_use() {
    let inviter = bind_loopback_node().await;
    let joiner = bind_loopback_node().await;
    let inviter_id = inviter.peer_id();
    let joiner_id = joiner.peer_id();
    assert!(!inviter.is_trusted(joiner_id));
    assert!(!joiner.is_trusted(inviter_id));

    let token = inviter.create_invitation().expect("create invitation");
    let device = joiner
        .accept_invitation(&token)
        .await
        .expect("accept invitation");
    assert_eq!(device.peer_id, inviter_id);
    assert!(device.paired_at_unix_secs > 0);
    assert!(inviter.is_trusted(joiner_id));
    assert!(joiner.is_trusted(inviter_id));

    let inviter_devices = inviter.trusted_devices();
    assert_eq!(inviter_devices.len(), 1);
    assert_eq!(inviter_devices[0].peer_id, joiner_id);
    let joiner_devices = joiner.trusted_devices();
    assert_eq!(joiner_devices.len(), 1);
    assert_eq!(joiner_devices[0].peer_id, inviter_id);

    let connection = joiner
        .connect(inviter.local_address())
        .await
        .expect("connect after pairing");
    let reply = connection
        .ping(b"paired")
        .await
        .expect("ping after pairing");
    assert_eq!(reply.payload.as_slice(), b"paired".as_slice());
    connection.close();

    let third = bind_loopback_node().await;
    let replay = third.accept_invitation(&token).await;
    assert!(
        matches!(replay, Err(P2pError::PairingRejected(_))),
        "a consumed invitation must not pair another device"
    );
    assert!(!inviter.is_trusted(third.peer_id()));

    inviter.close().await;
    joiner.close().await;
    third.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn unpair_notifies_peer_and_revokes_both_sides() {
    let inviter = bind_loopback_node().await;
    let joiner = bind_loopback_node().await;
    let inviter_id = inviter.peer_id();
    let joiner_id = joiner.peer_id();
    let token = inviter.create_invitation().expect("create invitation");
    joiner
        .accept_invitation(&token)
        .await
        .expect("accept invitation");

    let connection = joiner
        .connect(inviter.local_address())
        .await
        .expect("connect after pairing");
    connection.send_unpair().await.expect("send unpair");
    connection.close();

    let mut received = Vec::new();
    for _ in 0..80 {
        received.extend(inviter.take_remote_unpairs());
        if received.contains(&joiner_id) {
            break;
        }
        tokio::time::sleep(Duration::from_millis(25)).await;
    }
    assert!(
        received.contains(&joiner_id),
        "receiver should queue a remote unpair event"
    );
    assert!(!inviter.is_trusted(joiner_id));

    // The receiver revoked its side even though the dialer still trusts it locally.
    let blocked_by_receiver = match joiner.connect(inviter.local_address()).await {
        Ok(connection) => {
            let result = connection.ping(b"after-unpair").await;
            connection.close();
            result
        }
        Err(error) => Err(error),
    };
    assert!(
        blocked_by_receiver.is_err(),
        "receiver must reject the unpaired peer"
    );

    joiner.revoke_peer(inviter_id);
    assert!(!joiner.is_trusted(inviter_id));
    assert!(joiner.connect(inviter.local_address()).await.is_err());

    inviter.close().await;
    joiner.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn expired_and_tampered_invitations_are_rejected() {
    let inviter = bind_loopback_node().await;
    let joiner = bind_loopback_node().await;
    let inviter_id = inviter.peer_id();

    let expired = inviter
        .create_invitation_with_ttl(Duration::ZERO)
        .expect("create expired invitation");
    let error = joiner
        .accept_invitation(&expired)
        .await
        .expect_err("expired invitation must fail");
    assert!(matches!(error, P2pError::InvitationExpired));

    let token = inviter.create_invitation().expect("create invitation");
    let mut tampered = token.into_bytes();
    let last = tampered.last_mut().expect("token is not empty");
    *last = if *last == b'0' { b'1' } else { b'0' };
    let tampered = String::from_utf8(tampered).expect("token is ascii");
    let error = joiner
        .accept_invitation(&tampered)
        .await
        .expect_err("tampered invitation must fail");
    assert!(matches!(error, P2pError::InvalidInvitation(_)));
    assert!(!joiner.is_trusted(inviter_id));
    assert!(!inviter.is_trusted(joiner.peer_id()));

    inviter.close().await;
    joiner.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn identity_revocation_and_trust_snapshot_survive_restart() {
    let inviter = bind_loopback_node().await;
    let original_id = inviter.peer_id();
    let exported_key = inviter.export_secret_key();
    let joiner = bind_loopback_node().await;
    let joiner_id = joiner.peer_id();
    let token = inviter.create_invitation().expect("create invitation");
    joiner
        .accept_invitation(&token)
        .await
        .expect("accept invitation");

    let snapshot = inviter.export_trust_snapshot().expect("export snapshot");
    assert_eq!(snapshot.version, TRUST_SNAPSHOT_VERSION);
    assert_eq!(snapshot.trusted_devices.len(), 1);
    assert_eq!(snapshot.trusted_devices[0].peer_id, joiner_id);
    assert!(snapshot.revoked_peers.is_empty());
    assert_eq!(snapshot.consumed_invitation_nonces.len(), 1);

    inviter.revoke_peer(joiner_id);
    assert!(!inviter.is_trusted(joiner_id));
    let revoked_snapshot = inviter
        .export_trust_snapshot()
        .expect("export revoked snapshot");
    assert!(revoked_snapshot.trusted_devices.is_empty());
    assert_eq!(revoked_snapshot.revoked_peers.len(), 1);
    assert_eq!(revoked_snapshot.revoked_peers[0].peer_id, joiner_id);
    inviter.close().await;
    drop(inviter);

    let restored = P2pNode::bind(NodeConfig {
        secret_key: Some(exported_key),
        trusted_peers: Vec::new(),
        bind_addrs: vec![loopback()],
        trust_state: Some(revoked_snapshot),
        discovery: None,
        ..Default::default()
    })
    .await
    .expect("restore node");
    assert_eq!(restored.peer_id(), original_id);
    assert_eq!(restored.export_secret_key(), exported_key);
    assert!(!restored.is_trusted(joiner_id));
    assert_eq!(restored.revoked_peers().len(), 1);
    let blocked = match joiner.connect(restored.local_address()).await {
        Ok(connection) => {
            let result = connection.ping(b"revoked").await;
            connection.close();
            result
        }
        Err(error) => Err(error),
    };
    assert!(
        blocked.is_err(),
        "a restored revocation must reject the revoked peer"
    );

    restored.trust_peer(joiner_id);
    assert!(restored.is_trusted(joiner_id));
    assert!(restored.revoked_peers().is_empty());
    let connection = joiner
        .connect(restored.local_address())
        .await
        .expect("connect after explicit re-trust");
    let reply = connection
        .ping(b"restored")
        .await
        .expect("ping restored node");
    assert_eq!(reply.payload.as_slice(), b"restored".as_slice());
    connection.close();

    joiner.close().await;
    restored.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn restored_snapshot_preserves_consumed_invitations() {
    let inviter = bind_loopback_node().await;
    let original_id = inviter.peer_id();
    let original_addr = inviter.local_address().socket_addrs[0];
    let exported_key = inviter.export_secret_key();
    let joiner = bind_loopback_node().await;
    let token = inviter.create_invitation().expect("create invitation");
    joiner
        .accept_invitation(&token)
        .await
        .expect("accept invitation");
    let snapshot = inviter.export_trust_snapshot().expect("export snapshot");
    inviter.close().await;
    drop(inviter);

    let restored = bind_loopback_node_at(
        original_addr,
        NodeConfig {
            secret_key: Some(exported_key),
            trust_state: Some(snapshot),
            ..Default::default()
        },
    )
    .await;
    assert_eq!(restored.peer_id(), original_id);
    assert!(restored.is_trusted(joiner.peer_id()));

    let third = bind_loopback_node().await;
    let replay = third.accept_invitation(&token).await;
    assert!(
        matches!(replay, Err(P2pError::PairingRejected(_))),
        "a consumed invitation must remain unusable after restart"
    );
    assert!(!restored.is_trusted(third.peer_id()));

    joiner.close().await;
    third.close().await;
    restored.close().await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn invitation_filters_unspecified_addrs_and_inspects_metadata() {
    let inviter = bind_loopback_node().await;
    let port = inviter.local_address().socket_addrs[0].port();
    let lan_addr = SocketAddr::from(([192, 168, 1, 42], port));
    let token = inviter
        .create_invitation_with_addrs(
            vec![
                SocketAddr::from(([0, 0, 0, 0], port)),
                SocketAddr::from(([0, 0, 0, 0, 0, 0, 0, 0], port)),
                lan_addr,
            ],
            Duration::from_secs(60),
        )
        .expect("create invitation with explicit addrs");
    let info = inspect_invitation(&token).expect("inspect invitation");
    assert_eq!(info.inviter, inviter.peer_id());
    assert!(info.socket_addrs.contains(&lan_addr));
    assert!(
        info.socket_addrs
            .iter()
            .all(|addr| !addr.ip().is_unspecified() && addr.port() != 0),
        "invitation must never contain unspecified addresses: {:?}",
        info.socket_addrs
    );
    inviter.close().await;
}
