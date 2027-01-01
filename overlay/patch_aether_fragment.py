#!/usr/bin/env python3
"""Apply the V2 Plas Fragment-only fixes to the pinned Aether v2.5.0 sources."""
from pathlib import Path
import sys


def replace_once(source: str, old: str, new: str, label: str) -> str:
    count = source.count(old)
    if count != 1:
        raise SystemExit(
            f"ERROR: expected exactly one {label} anchor in Aether v2.5.0; found {count}. "
            "The upstream source changed, so refusing to make a partial patch."
        )
    return source.replace(old, new, 1)


def patch_fragment(source: str) -> str:
    old_read = '''        let this = self.get_mut();
        this.fragmenting = false;
        Pin::new(&mut this.inner).poll_read(cx, buf)'''
    new_read = '''        let this = self.get_mut();
        match Pin::new(&mut this.inner).poll_read(cx, buf) {
            Poll::Ready(result) => {
                // The peer has answered the current ClientHello. Drop any delay left
                // after its last write; a later HelloRetryRequest may start a new one.
                this.fragmenting = false;
                this.pending_delay = None;
                Poll::Ready(result)
            }
            Poll::Pending => Poll::Pending,
        }'''
    source = replace_once(source, old_read, new_read, "FragmentingStream::poll_read")

    source = replace_once(
        source,
        "pub struct FragmentingStream<S> {",
        '''// TLS records carrying a ClientHello begin with handshake content type 0x16,
// a TLS record version (0x03xx), a two-byte record length, and handshake type 0x01.
// This also recognizes a second ClientHello after a TLS 1.3 HelloRetryRequest.
fn is_client_hello_record(buf: &[u8]) -> bool {
    buf.len() >= 6 && buf[0] == 0x16 && buf[1] == 0x03 && buf[5] == 0x01
}

pub struct FragmentingStream<S> {''',
        "ClientHello record detector",
    )

    old_gate = '''        if buf.is_empty() || !this.fragmenting {
            return Pin::new(&mut this.inner).poll_write(cx, buf);
        }'''
    new_gate = '''        if buf.is_empty() {
            return Pin::new(&mut this.inner).poll_write(cx, buf);
        }

        // poll_read disables fragmentation after the server's reply. If TLS sends
        // another plaintext ClientHello (HelloRetryRequest), arm it again for that
        // handshake only; encrypted application records do not match this header.
        if !this.fragmenting && this.cfg.enabled && is_client_hello_record(buf) {
            this.fragmenting = true;
            this.first_write = true;
            this.pending_delay = None;
        }
        if !this.fragmenting {
            return Pin::new(&mut this.inner).poll_write(cx, buf);
        }'''
    source = replace_once(source, old_gate, new_gate, "FragmentingStream::poll_write gate")

    old_delay = '''                if n > 0 {
                    this.first_write = false;
                    let delay = this.cfg.pick_delay();
                    if !delay.is_zero() {
                        this.pending_delay = Some(Box::pin(tokio::time::sleep(delay)));
                    }
                }'''
    new_delay = '''                if n > 0 {
                    this.first_write = false;
                    // Do not leave an unused timer after the final fragment of a
                    // ClientHello; only wait when bytes from this write remain.
                    if n < buf.len() {
                        let delay = this.cfg.pick_delay();
                        if !delay.is_zero() {
                            this.pending_delay = Some(Box::pin(tokio::time::sleep(delay)));
                        }
                    }
                }'''
    source = replace_once(source, old_delay, new_delay, "FragmentingStream delay scheduling")

    old_test_end = '''    fn targeted_splitting_is_on_by_default_once_fragmenting_is_asked_for() {
        assert!(!FragmentConfig::disabled().sni_split);
    }
}'''
    new_test_end = '''    fn targeted_splitting_is_on_by_default_once_fragmenting_is_asked_for() {
        assert!(!FragmentConfig::disabled().sni_split);
    }

    #[test]
    fn client_hello_detector_ignores_application_data_and_short_records() {
        assert!(is_client_hello_record(&[0x16, 0x03, 0x01, 0x00, 0x10, 0x01]));
        assert!(!is_client_hello_record(&[0x17, 0x03, 0x03, 0x00, 0x10, 0x01]));
        assert!(!is_client_hello_record(&[0x16, 0x03, 0x01, 0x00, 0x10]));
    }

    #[tokio::test]
    async fn disabled_fragment_does_not_rearm_on_a_client_hello() {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        let (inner, mut peer) = tokio::io::duplex(1024);
        let mut stream = FragmentingStream::new(inner, FragmentConfig::disabled());
        let hello = client_hello("example.com");
        stream.write_all(&hello).await.unwrap();
        assert!(!stream.fragmenting);
        assert!(stream.first_write);

        let mut received = vec![0u8; hello.len()];
        peer.read_exact(&mut received).await.unwrap();
        assert_eq!(received, hello);
    }

    #[tokio::test]
    async fn a_second_client_hello_rearms_fragmenting_and_read_clears_delay() {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        let (inner, mut peer) = tokio::io::duplex(1024);
        let config = FragmentConfig {
            enabled: true,
            size_min: 4,
            size_max: 4,
            delay_min_ms: 0,
            delay_max_ms: 0,
            sni_split: false,
        };
        let mut stream = FragmentingStream::new(inner, config);
        stream.pending_delay = Some(Box::pin(tokio::time::sleep(Duration::from_secs(60))));

        peer.write_all(&[0x17]).await.unwrap();
        let mut response = [0u8; 1];
        stream.read_exact(&mut response).await.unwrap();
        assert_eq!(response, [0x17]);
        assert!(!stream.fragmenting);
        assert!(stream.pending_delay.is_none());

        let hello = client_hello("example.com");
        stream.write_all(&hello).await.unwrap();
        assert!(stream.fragmenting);
        assert!(!stream.first_write);
        assert!(stream.pending_delay.is_none());

        let mut received = vec![0u8; hello.len()];
        peer.read_exact(&mut received).await.unwrap();
        assert_eq!(received, hello);
    }
}'''
    source = replace_once(source, old_test_end, new_test_end, "FragmentingStream regression tests")
    return source


def patch_dns(source: str) -> str:
    old = '''    let response = crate::https::send(&request, fingerprint, None, ECH_LOOKUP_TIMEOUT)
        .await
        .map_err(|e| AetherError::Ech(e.to_string()))?;'''
    new = '''    let response = crate::https::send_fragmented(
        &request,
        fingerprint,
        None,
        ECH_LOOKUP_TIMEOUT,
        crate::fragment::FragmentConfig::from_env(),
    )
    .await
    .map_err(|e| AetherError::Ech(e.to_string()))?;'''
    return replace_once(source, old, new, "ECH DoH HTTPS request")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_aether_fragment.py <Aether repository root>")
    root = Path(sys.argv[1]).resolve()
    cargo_toml = root / "aether" / "Cargo.toml"
    fragment_file = root / "aether" / "src" / "fragment.rs"
    dns_file = root / "aether" / "src" / "dns.rs"
    if not cargo_toml.is_file() or 'version = "2.5.0"' not in cargo_toml.read_text(encoding="utf-8"):
        raise SystemExit("ERROR: expected the official Aether v2.5.0 source tree")
    if not fragment_file.is_file() or not dns_file.is_file():
        raise SystemExit("ERROR: Aether fragment.rs or dns.rs is missing")

    fragment = patch_fragment(fragment_file.read_text(encoding="utf-8"))
    dns = patch_dns(dns_file.read_text(encoding="utf-8"))
    fragment_file.write_text(fragment, encoding="utf-8")
    dns_file.write_text(dns, encoding="utf-8")
    print("Patched Aether v2.5.0 Fragment stream and ECH-over-DoH path.")


if __name__ == "__main__":
    main()
