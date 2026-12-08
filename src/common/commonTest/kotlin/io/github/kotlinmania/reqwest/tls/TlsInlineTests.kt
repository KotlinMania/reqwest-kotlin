// port-lint: tests tls.rs
package io.github.kotlinmania.reqwest.tls

import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// TLS configuration and types
//
// A `Client` will use transport layer security (TLS) by default to connect to
// HTTPS destinations.
//
// # Backends
//
// reqwest supports several TLS backends, enabled with Cargo features.
//
// ## default-tls
//
// reqwest will pick a TLS backend by default. This is true when the
// `default - tls` feature is enabled.
//
// While it currently uses `native - tls`, the feature set is designed to only
// enable configuration that is shared among available backends. This allows
// reqwest to change the default to `rustls` (or another) at some point in the
// future.
//
// <div class="warning">This feature is enabled by default, and takes
// precedence if any other crate enables it. This is true even if you declare
// `features = []`. You must set `default - features = false` instead.</div>
//
// Since Cargo features are additive, other crates in your dependency tree can
// cause the default backend to be enabled. If you wish to ensure your
// `Client` uses a specific backend, call the appropriate builder methods
// (such as [`useRustlsTls`][]).
//
// ## native-tls
//
// This backend uses the [native-tls][] crate. That will try to use the system
// TLS on Windows and Mac, and OpenSSL on Linux targets.
//
// Enabling the feature explicitly allows for `native - tls`-specific
// configuration options.
//
// [native-tls]: https://crates.io/crates/native-tls
//
// ## rustls-tls
//
// This backend uses the [rustls][] crate, a TLS library written in Rust.
//
// [rustls]: https://crates.io/crates/rustls

public class TlsInlineTests {
    @kotlin.test.Test
    public fun certificateFromDerInvalid() {
        Certificate.fromDer("not der".encodeToByteArray().map { it.toUByte() }).unwrapErr()
    }

    @kotlin.test.Test
    public fun certificateFromPemInvalid() {
        Certificate.fromPem("not pem".encodeToByteArray().map { it.toUByte() }).unwrapErr()
    }

    @kotlin.test.Test
    public fun identityFromPkcs12DerInvalid() {
        Identity.fromPkcs12Der("not der".encodeToByteArray().map { it.toUByte() }, "nope").unwrapErr()
    }

    @kotlin.test.Test
    public fun identityFromPkcs8PemInvalid() {
        Identity.fromPkcs8Pem("not pem".encodeToByteArray().map { it.toUByte() }, "not key".encodeToByteArray().map { it.toUByte() }).unwrapErr()
    }

    @kotlin.test.Test
    public fun identityFromPemInvalid() {
        Identity.fromPem("not pem".encodeToByteArray().map { it.toUByte() }).unwrapErr()
    }

    @kotlin.test.Test
    public fun identityFromPemPkcs1Key() {
        val pem = "-----BEGIN CERTIFICATE-----\n-----END CERTIFICATE-----\n-----BEGIN RSA PRIVATE KEY-----\n-----END RSA PRIVATE KEY-----\n".encodeToByteArray()
        Identity.fromPem(pem).unwrap()
    }

    @kotlin.test.Test
    public fun certificatesFromPemBundle() {
        val PEM_BUNDLE: List<UByte> = "\n            -----BEGIN CERTIFICATE-----\n            MIIBtjCCAVugAwIBAgITBmyf1XSXNmY/Owua2eiedgPySjAKBggqhkjOPQQDAjA5\n            MQswCQYDVQQGEwJVUzEPMA0GA1UEChMGQW1hem9uMRkwFwYDVQQDExBBbWF6b24g\n            Um9vdCBDQSAzMB4XDTE1MDUyNjAwMDAwMFoXDTQwMDUyNjAwMDAwMFowOTELMAkG\n            A1UEBhMCVVMxDzANBgNVBAoTBkFtYXpvbjEZMBcGA1UEAxMQQW1hem9uIFJvb3Qg\n            Q0EgMzBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABCmXp8ZBf8ANm+gBG1bG8lKl\n            ui2yEujSLtf6ycXYqm0fc4E7O5hrOXwzpcVOho6AF2hiRVd9RFgdszflZwjrZt6j\n            QjBAMA8GA1UdEwEB/wQFMAMBAf8wDgYDVR0PAQH/BAQDAgGGMB0GA1UdDgQWBBSr\n            ttvXBp43rDCGB5Fwx5zEGbF4wDAKBggqhkjOPQQDAgNJADBGAiEA4IWSoxe3jfkr\n            BqWTrBqYaGFy+uGh0PsceGCmQ5nFuMQCIQCcAu/xlJyzlvnrxir4tiz+OpAUFteM\n            YyRIHN8wfdVoOw==\n            -----END CERTIFICATE-----\n\n            -----BEGIN CERTIFICATE-----\n            MIIB8jCCAXigAwIBAgITBmyf18G7EEwpQ+Vxe3ssyBrBDjAKBggqhkjOPQQDAzA5\n            MQswCQYDVQQGEwJVUzEPMA0GA1UEChMGQW1hem9uMRkwFwYDVQQDExBBbWF6b24g\n            Um9vdCBDQSA0MB4XDTE1MDUyNjAwMDAwMFoXDTQwMDUyNjAwMDAwMFowOTELMAkG\n            A1UEBhMCVVMxDzANBgNVBAoTBkFtYXpvbjEZMBcGA1UEAxMQQW1hem9uIFJvb3Qg\n            Q0EgNDB2MBAGByqGSM49AgEGBSuBBAAiA2IABNKrijdPo1MN/sGKe0uoe0ZLY7Bi\n            9i0b2whxIdIA6GO9mif78DluXeo9pcmBqqNbIJhFXRbb/egQbeOc4OO9X4Ri83Bk\n            M6DLJC9wuoihKqB1+IGuYgbEgds5bimwHvouXKNCMEAwDwYDVR0TAQH/BAUwAwEB\n            /zAOBgNVHQ8BAf8EBAMCAYYwHQYDVR0OBBYEFNPsxzplbszh2naaVvuc84ZtV+WB\n            MAoGCCqGSM49BAMDA2gAMGUCMDqLIfG9fhGt0O9Yli/W651+kI0rz2ZVwyzjKKlw\n            CkcO8DdZEv8tmZQoTipPNU0zWgIxAOp1AE47xDqUEpHJWEadIRNyp4iciuRMStuW\n            1KyLa2tJElMzrdfkviT8tQp21KW8EA==\n            -----END CERTIFICATE-----\n        ".encodeToByteArray().map { it.toUByte() }
        check(Certificate.fromPemBundle(PEM_BUNDLE).isOk())
    }

    @kotlin.test.Test
    public fun crlFromPem() {
        val pem = "-----BEGIN X509 CRL-----\n-----END X509 CRL-----\n".encodeToByteArray()
        CertificateRevocationList.fromPem(pem).unwrap()
    }

    @kotlin.test.Test
    public fun crlFromPemBundle() {
        val pemBundle = read("tests/support/crl.pem").unwrap()
        val result = CertificateRevocationList.fromPemBundle(pemBundle)
        check(result.isOk())
        val result1 = result.unwrap()
        check(result1.len() == 1)
    }
}
