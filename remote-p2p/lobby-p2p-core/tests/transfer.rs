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
    let dir = std::env::temp_dir().join(format!("lobby-p2p-xfer-{label}-{suffix}"));
    fs::create_dir_all(&dir).expect("create temp dir");
    dir
}

async fn bind_pair() -> (Arc<P2pNode>, Arc<P2pNode>) {
    let a = P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..Default::default()
    })
    .await
    .expect("bind sender");
    let b = P2pNode::bind(NodeConfig {
        bind_addrs: vec![loopback()],
        ..Default::default()
    })
    .await
    .expect("bind receiver");
    a.trust_peer(b.peer_id());
    b.trust_peer(a.peer_id());
    (a, b)
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn direct_transfer_verifies_blake3_and_writes_exact_file() {
    let dir = temp_dir("exact");
    let source = dir.join("payload.bin");
    let dest = dir.join("received.bin");
    let payload: Vec<u8> = (0..(DEFAULT_CHUNK_SIZE as usize * 3 + 777))
        .map(|i| (i * 29 % 251) as u8)
        .collect();
    fs::write(&source, &payload).expect("write source");

    let (sender, receiver) = bind_pair().await;
    let manifest = sender.share_file(&source).expect("share file");
    assert_eq!(manifest.chunk_count(), 4);
    assert_eq!(sender.shared_files().len(), 1);

    let conn = receiver
        .connect(sender.local_address())
        .await
        .expect("connect");
    let report = conn
        .download_file(&manifest, &dest)
        .await
        .expect("download file");

    assert_eq!(report.total_chunks, 4);
    assert_eq!(report.resumed_chunks, 0);
    assert_eq!(report.downloaded_chunks, 4);
    assert_eq!(report.root_hash, manifest.root_hash);
    assert_eq!(fs::read(&dest).expect("read dest"), payload);
    assert!(!dir.join("received.bin.lobby-part").exists());
    assert!(!dir.join("received.bin.lobby-state").exists());

    conn.close();
    sender.close().await;
    receiver.close().await;
    let _ = fs::remove_dir_all(&dir);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn empty_file_transfer_completes_cleanly() {
    let dir = temp_dir("empty");
    let source = dir.join("empty.txt");
    let dest = dir.join("received.txt");
    fs::write(&source, b"").expect("write empty file");

    let (sender, receiver) = bind_pair().await;
    let manifest = sender.share_file(&source).expect("share empty file");
    assert_eq!(manifest.chunk_count(), 0);

    let conn = receiver
        .connect(sender.local_address())
        .await
        .expect("connect");
    let report = conn
        .download_file(&manifest, &dest)
        .await
        .expect("download empty");

    assert_eq!(report.file_size, 0);
    assert_eq!(report.total_chunks, 0);
    assert_eq!(fs::read(&dest).expect("read empty dest"), b"");

    conn.close();
    sender.close().await;
    receiver.close().await;
    let _ = fs::remove_dir_all(&dir);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn resumes_partial_download_skipping_verified_chunks() {
    let dir = temp_dir("resume");
    let source = dir.join("video.bin");
    let dest = dir.join("video-out.bin");
    let chunk_size = DEFAULT_CHUNK_SIZE as usize;
    let payload: Vec<u8> = (0..(chunk_size * 3 + 512))
        .map(|i| (i * 17 % 241) as u8)
        .collect();
    fs::write(&source, &payload).expect("write source");

    let (sender, receiver) = bind_pair().await;
    let manifest = sender.share_file(&source).expect("share file");

    // Pre-populate chunk 0 and resume bitmap as if an earlier transfer died.
    let part = dir.join("video-out.bin.lobby-part");
    let state = dir.join("video-out.bin.lobby-state");
    let mut partial = vec![0u8; payload.len()];
    partial[..chunk_size].copy_from_slice(&payload[..chunk_size]);
    fs::write(&part, &partial).expect("write partial file");

    let mut state_bytes = Vec::new();
    state_bytes.extend_from_slice(b"LBBYPRT1");
    state_bytes.push(1);
    state_bytes.extend_from_slice(&manifest.root_hash);
    state_bytes.extend_from_slice(&(manifest.chunk_count() as u32).to_be_bytes());
    state_bytes.push(0b0000_0001);
    fs::write(&state, &state_bytes).expect("write resume bitmap");

    let conn = receiver
        .connect(sender.local_address())
        .await
        .expect("connect");
    let report = conn
        .download_file(&manifest, &dest)
        .await
        .expect("resume download");

    assert_eq!(report.total_chunks, 4);
    assert_eq!(report.resumed_chunks, 1);
    assert_eq!(report.downloaded_chunks, 3);
    assert_eq!(fs::read(&dest).expect("read dest"), payload);

    conn.close();
    sender.close().await;
    receiver.close().await;
    let _ = fs::remove_dir_all(&dir);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn unshared_tampered_and_revoked_transfers_fail_closed() {
    let dir = temp_dir("security");
    let source = dir.join("secret.bin");
    let dest = dir.join("out.bin");
    fs::write(&source, b"trusted bytes").expect("write source");

    let (sender, receiver) = bind_pair().await;
    let manifest = sender.share_file(&source).expect("share file");
    let conn = receiver
        .connect(sender.local_address())
        .await
        .expect("connect");

    // Modifying the file after signing fails sender-side BLAKE3 check.
    fs::write(&source, b"corrupted bytes").expect("tamper source");
    let tampered = conn.download_file(&manifest, &dest).await;
    assert!(tampered.is_err());

    // Unsharing blocks chunk fetches immediately.
    assert!(sender.unshare_file(manifest.root_hash));
    assert!(conn.fetch_chunk(manifest.root_hash, 0).await.is_err());

    // Revoking cuts off any further transfer requests on the open connection.
    sender.revoke_peer(receiver.peer_id());
    receiver.revoke_peer(sender.peer_id());
    assert!(matches!(
        conn.download_file(&manifest, &dest).await,
        Err(P2pError::UntrustedPeer(_))
    ));

    conn.close();
    sender.close().await;
    receiver.close().await;
    let _ = fs::remove_dir_all(&dir);
}
