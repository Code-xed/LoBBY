use std::fs;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;

use lobby_p2p_core::{NodeConfig, P2pError, P2pNode, DEFAULT_CHUNK_SIZE};

fn loopback() -> SocketAddr {
    SocketAddr::from(([127, 0, 0, 1], 0))
}

fn temp_dir(label: &str) -> PathBuf {
    let suffix = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .expect("unix clock")
        .as_nanos();
    let dir = std::env::temp_dir().join(format!("lobby-p2p-swarm-{label}-{suffix}"));
    fs::create_dir_all(&dir).expect("create temp dir");
    dir
}

async fn bind_node() -> Arc<P2pNode> {
    P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..Default::default()
    })
    .await
    .expect("bind loopback node")
}

fn trust_all(nodes: &[&Arc<P2pNode>]) {
    for a in nodes {
        for b in nodes {
            if a.peer_id() != b.peer_id() {
                a.trust_peer(b.peer_id());
            }
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn multi_source_swarm_downloads_across_two_peers_and_seeds() {
    let dir = temp_dir("multi");
    let source_a = dir.join("a-data.bin");
    let source_b = dir.join("b-data.bin");
    let dest_c = dir.join("c-data.bin");
    let dest_d = dir.join("d-data.bin");
    let payload: Vec<u8> = (0..(DEFAULT_CHUNK_SIZE as usize * 4 + 333))
        .map(|i| (i * 37 % 251) as u8)
        .collect();
    fs::write(&source_a, &payload).expect("write a");
    fs::write(&source_b, &payload).expect("write b");

    let node_a = bind_node().await;
    let node_b = bind_node().await;
    let node_c = bind_node().await;
    let node_d = bind_node().await;
    trust_all(&[&node_a, &node_b, &node_c, &node_d]);

    let manifest = node_a.share_file(&source_a).expect("a shares file");
    let manifest_b = node_b.share_file(&source_b).expect("b shares file");
    assert_eq!(manifest.root_hash, manifest_b.root_hash);

    let conn_a = node_c.connect(node_a.local_address()).await.expect("c->a");
    let conn_b = node_c.connect(node_b.local_address()).await.expect("c->b");
    let report = node_c
        .download_from_swarm(&manifest, &dest_c, &[conn_a.clone(), conn_b.clone()], true)
        .await
        .expect("swarm download");

    assert_eq!(report.total_chunks, 5);
    assert_eq!(report.resumed_chunks, 0);
    assert_eq!(report.downloaded_chunks, 5);
    assert!(report.seeded);
    assert_eq!(report.per_peer_chunks.len(), 2);
    assert_eq!(fs::read(&dest_c).expect("read c"), payload);

    // Node C now seeds the verified file to Node D.
    let conn_cd = node_d.connect(node_c.local_address()).await.expect("d->c");
    let seeded_bits = conn_cd
        .fetch_bitfield(manifest.root_hash)
        .await
        .expect("bitfield from c");
    assert_eq!(seeded_bits, vec![true; 5]);
    let report_d = node_d
        .download_from_swarm(&manifest, &dest_d, std::slice::from_ref(&conn_cd), false)
        .await
        .expect("d downloads from c");
    assert_eq!(report_d.downloaded_chunks, 5);
    assert!(!report_d.seeded);
    assert_eq!(fs::read(&dest_d).expect("read d"), payload);

    conn_a.close();
    conn_b.close();
    conn_cd.close();
    node_a.close().await;
    node_b.close().await;
    node_c.close().await;
    node_d.close().await;
    let _ = fs::remove_dir_all(&dir);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn swarm_falls_back_when_one_peer_corrupts_its_file() {
    let dir = temp_dir("fallback");
    let source_a = dir.join("bad.bin");
    let source_b = dir.join("good.bin");
    let dest = dir.join("out.bin");
    let payload: Vec<u8> = (0..(DEFAULT_CHUNK_SIZE as usize * 2 + 128))
        .map(|i| (i * 19 % 239) as u8)
        .collect();
    fs::write(&source_a, &payload).expect("write a");
    fs::write(&source_b, &payload).expect("write b");

    let node_a = bind_node().await;
    let node_b = bind_node().await;
    let downloader = bind_node().await;
    trust_all(&[&node_a, &node_b, &downloader]);

    let manifest = node_a.share_file(&source_a).expect("a shares");
    node_b.share_file(&source_b).expect("b shares");

    // Corrupt A's file on disk after signing so A fails BLAKE3 checks.
    fs::write(&source_a, vec![0u8; payload.len()]).expect("corrupt a");

    let conn_a = downloader
        .connect(node_a.local_address())
        .await
        .expect("d->a");
    let conn_b = downloader
        .connect(node_b.local_address())
        .await
        .expect("d->b");

    let report = downloader
        .download_from_swarm(&manifest, &dest, &[conn_a.clone(), conn_b.clone()], false)
        .await
        .expect("fallback completes from b");
    assert_eq!(report.downloaded_chunks, 3);
    assert_eq!(fs::read(&dest).expect("read out"), payload);
    assert_eq!(report.per_peer_chunks, vec![(node_b.peer_id(), 3)]);

    conn_a.close();
    conn_b.close();
    node_a.close().await;
    node_b.close().await;
    downloader.close().await;
    let _ = fs::remove_dir_all(&dir);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn revoked_swarm_peer_cannot_serve_bitfield() {
    let dir = temp_dir("revoked");
    let source = dir.join("file.bin");
    fs::write(&source, b"private swarm data").expect("write source");

    let seeder = bind_node().await;
    let peer = bind_node().await;
    trust_all(&[&seeder, &peer]);
    let manifest = seeder.share_file(&source).expect("share");
    let conn = peer.connect(seeder.local_address()).await.expect("connect");

    assert_eq!(
        conn.fetch_bitfield(manifest.root_hash)
            .await
            .expect("bitfield"),
        vec![true]
    );

    seeder.revoke_peer(peer.peer_id());
    peer.revoke_peer(seeder.peer_id());
    assert!(matches!(
        conn.fetch_bitfield(manifest.root_hash).await,
        Err(P2pError::UntrustedPeer(_))
    ));

    conn.close();
    seeder.close().await;
    peer.close().await;
    let _ = fs::remove_dir_all(&dir);
}
