// port-lint: source tls.rs
package io.github.kotlinmania.reqwest.tls

import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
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

/**
 * Represents a X509 certificate revocation list.
 */
public open class CertificateRevocationList(
    public var inner: CertificateRevocationListDer,
) {
    public open fun asRustlsCrl(): CertificateRevocationListDer = this.inner.clone()

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "CertificateRevocationList").finish()
    }

    public companion object {
        /**
         * Parses a PEM encoded CRL.
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("myCrl.pem").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val crl = CertificateRevocationList.fromPem(buf).getOrElse { return Result.failure(it) }
         * ```
         *
         * # Optional
         *
         * This requires the `rustls - tls(- ...)` Cargo feature enabled.
         */
        public fun fromPem(pem: List<UByte>): Result<CertificateRevocationList> = RustResult.Ok(CertificateRevocationList(inner = CertificateRevocationListDer.from(pem.toMutableList())))

        /**
         * Creates a collection of `CertificateRevocationList`s from a PEM encoded CRL bundle.
         * Example byte sources may be `.crl` or `.pem` files.
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("crl-bundle.crl").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val crls = CertificateRevocationList.fromPemBundle(buf).getOrElse { return Result.failure(it) }
         * ```
         *
         * # Optional
         *
         * This requires the `rustls - tls(- ...)` Cargo feature enabled.
         */
        public fun fromPemBundle(pemBundle: List<UByte>): Result<List<CertificateRevocationList>> =
            CertificateRevocationListDer.pemSliceIter(pemBundle).map({ result -> when (result) { is RustResult.Ok<*, *> -> {
                val crl = result.okValue()
                RustResult.Ok(CertificateRevocationList(inner = crl))
            }; is RustResult.Err<*, *> -> {
                RustResult.Err(builder("invalid crl encoding"))
            } } }).collect<Result<List<CertificateRevocationList>>>()
    }
}

/**
 * Represents a server X509 certificate.
 */
public open class Certificate(
    public var native: Certificate,
    public var original: Cert,
) {
    public open fun clone(): Certificate = Certificate(native, original)

    public open fun addToNativeTls(tls: TlsConnectorBuilder) {
        tls.addRootCertificate(this.native)
    }

    public open fun addToRustls(rootCertStore: RootCertStore): Result<Unit> {
        when (val matchVal = this.original) {
            is Cert.Der -> {
                val (buf) = matchVal
                when (val tryResult = rootCertStore.add(buf.into()).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
            }
            is Cert.Pem -> {
                val (buf1) = matchVal
                var reader = Cursor.new(buf1)
                val certs = when (val tryResult = Certificate.readPemCerts(reader)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                for (c in certs) {
                    when (val tryResult = rootCertStore.add(c.into()).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                }
            }
        }
        return RustResult.Ok(Unit)
    }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Certificate").finish()
    }

    public companion object {
        /**
         * Create a `Certificate` from a binary DER encoded certificate
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("myCert.der").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val cert = Certificate.fromDer(buf).getOrElse { return Result.failure(it) }
         * ```
         */
        public fun fromDer(der: List<UByte>): Result<Certificate> {
            return RustResult.Ok(Certificate(native = when (val tryResult = Certificate.fromDer(der).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }, original = Cert.Der(der.toOwned())))
        }

        /**
         * Create a `Certificate` from a PEM encoded certificate
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("myCert.pem").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val cert = Certificate.fromPem(buf).getOrElse { return Result.failure(it) }
         * ```
         */
        public fun fromPem(pem: List<UByte>): Result<Certificate> {
            return RustResult.Ok(Certificate(native = when (val tryResult = Certificate.fromPem(pem).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }, original = Cert.Pem(pem.toOwned())))
        }

        /**
         * Create a collection of `Certificate`s from a PEM encoded certificate bundle.
         * Example byte sources may be `.crt`, `.cer` or `.pem` files.
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("ca-bundle.crt").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val certs = Certificate.fromPemBundle(buf).getOrElse { return Result.failure(it) }
         * ```
         */
        public fun fromPemBundle(pemBundle: List<UByte>): Result<List<Certificate>> {
            val reader = BufReader.new(pemBundle)
            return when (val tryResult = Certificate.readPemCerts(reader)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }.map({ certVec -> Certificate.fromDer(certVec) }).collect<Result<List<Certificate>>>()
        }

        public fun readPemCerts(reader: BufRead): Result<List<List<UByte>>> =
            CertificateDer.pemReaderIter(reader).map({ result -> when (result) { is RustResult.Ok<*, *> -> {
                val cert = result.okValue()
                RustResult.Ok(cert.asRef().toVec())
            }; is RustResult.Err<*, *> -> {
                RustResult.Err(builder("invalid certificate encoding"))
            } } }).collect()
    }
}

public sealed class Cert {
    public data class Der(public var value: List<UByte>) : Cert()
    public data class Pem(public var value: List<UByte>) : Cert()
}

/**
 * Represents a private key and X509 cert as a client certificate.
 */
public open class Identity(
    public var inner: ClientCert,
) {
    public open fun clone(): Identity = Identity(inner)

    public open fun addToNativeTls(tls: TlsConnectorBuilder): Result<Unit> =
        when (val matchVal = this.inner) {
            is ClientCert.Pkcs12 -> {
                val (id) = matchVal
                tls.identity(id)
                RustResult.Ok(Unit)
            }
            is ClientCert.Pkcs8 -> {
                val (id1) = matchVal
                tls.identity(id1)
                RustResult.Ok(Unit)
            }
            is ClientCert.Pem -> RustResult.Err(builder("incompatible TLS identity type"))
        }

    public open fun addToRustls(configBuilder: ConfigBuilder<ClientConfig, WantsClientCert>): Result<ClientConfig> =
        when (val matchVal = this.inner) {
            is ClientCert.Pem -> {
                val key = matchVal.key
                val certs = matchVal.certs
                configBuilder.withClientAuthCert(certs, key).mapErr(builder)
            }
            is ClientCert.Pkcs12 -> {
                RustResult.Err(builder("incompatible TLS identity type"))
            }
            is ClientCert.Pkcs8 -> {
                RustResult.Err(builder("incompatible TLS identity type"))
            }
        }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Identity").finish()
    }

    public companion object {
        /**
         * Parses a DER-formatted PKCS #12 archive, using the specified password to decrypt the key.
         *
         * The archive should contain a leaf certificate and its private key, as well any intermediate
         * certificates that allow clients to build a chain to a trusted root.
         * The chain certificates should be in order from the leaf certificate towards the root.
         *
         * PKCS #12 archives typically have the file extension `.p12` or `.pfx`, and can be created
         * with the OpenSSL `pkcs12` tool:
         *
         * ```bash
         * openssl pkcs12 -export -out identity.pfx -inkey key.pem -in cert.pem -certfile chainCerts.pem
         * ```
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("my-ident.pfx").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val pkcs12 = Identity.fromPkcs12Der(buf, "my-privkey-password").getOrElse { return Result.failure(it) }
         * ```
         *
         * # Optional
         *
         * This requires the `native - tls` Cargo feature enabled.
         */
        public fun fromPkcs12Der(der: List<UByte>, password: String): Result<Identity> {
            return RustResult.Ok(Identity(inner = ClientCert.Pkcs12(when (val tryResult = Identity.fromPkcs12(der, password).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })))
        }

        /**
         * Parses a chain of PEM encoded X509 certificates, with the leaf certificate first.
         * `key` is a PEM encoded PKCS #8 formatted private key for the leaf certificate.
         *
         * The certificate chain should contain any intermediate certificates that should be sent to
         * clients to allow them to build a chain to a trusted root.
         *
         * A certificate chain here means a series of PEM encoded certificates concatenated together.
         *
         * # Examples
         *
         * ```kotlin
         * val cert = read("client.pem").getOrElse { return Result.failure(it) }
         * val key = read("key.pem").getOrElse { return Result.failure(it) }
         * val pkcs8 = Identity.fromPkcs8Pem(cert, key).getOrElse { return Result.failure(it) }
         * ```
         *
         * # Optional
         *
         * This requires the `native - tls` Cargo feature enabled.
         */
        public fun fromPkcs8Pem(pem: List<UByte>, key: List<UByte>): Result<Identity> {
            return RustResult.Ok(Identity(inner = ClientCert.Pkcs8(when (val tryResult = Identity.fromPkcs8(pem, key).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })))
        }

        /**
         * Parses PEM encoded private key and certificate.
         *
         * The input should contain a PEM encoded private key
         * and at least one PEM encoded certificate.
         *
         * Note: The private key must be in RSA, SEC1 Elliptic Curve or PKCS#8 format.
         *
         * # Examples
         *
         * ```kotlin
         * var buf = mutableListOf()
         * File.open("my-ident.pem").getOrElse { return Result.failure(it) }.readToEnd(buf).getOrElse { return Result.failure(it) }
         * val id = Identity.fromPem(buf).getOrElse { return Result.failure(it) }
         * ```
         *
         * # Optional
         *
         * This requires the `rustls - tls(- ...)` Cargo feature enabled.
         */
        public fun fromPem(buf: List<UByte>): Result<Identity> {
            val (key, certs1) = run {
                val pem = Cursor.new(buf)
                val sk = mutableListOf()
                val certs = mutableListOf()
                while (true) {
                    val matchVal = when (val tryResult = fromBuf(pem).mapErr({
                        builder(TLSError.General("Invalid identity PEM file"))
                    })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    if (matchVal == null) break
                    val kind = matchVal.first
                    val data = matchVal.second
                    when (kind) {
                        SectionKind.Certificate -> certs.add(data.into())
                        SectionKind.PrivateKey -> sk.add(PrivateKeyDer.Pkcs8(data.into()))
                        SectionKind.RsaPrivateKey -> sk.add(PrivateKeyDer.Pkcs1(data.into()))
                        SectionKind.EcPrivateKey -> sk.add(PrivateKeyDer.Sec1(data.into()))
                        else -> {
                            return RustResult.Err(builder(TLSError.General("No valid certificate was found")))
                        }
                    }
                }
                if (Pair(sk.removeLastOrNull(), certs.isEmpty()) != null) {
                    val sk1 = Pair(sk.removeLastOrNull(), certs.isEmpty()).first
                    Pair(sk1, certs)
                } else {
                    return RustResult.Err(builder(TLSError.General("private key or certificate not found")))
                }
            }
            return RustResult.Ok(Identity(inner = ClientCert.Pem(key = key, certs = certs1)))
        }
    }
}

public sealed class ClientCert {
    public data class Pkcs12(public var value: Identity) : ClientCert()
    public data class Pkcs8(public var value: Identity) : ClientCert()
    public data class Pem(public var key: PrivateKeyDer, public var certs: List<CertificateDer>) : ClientCert()

    public open fun clone(): ClientCert =
        when (this) {
            is Pkcs8 -> {
                val (i) = this as Pkcs8
                ClientCert.Pkcs8(i.clone())
            }
            is Pkcs12 -> {
                val (i1) = this as Pkcs12
                ClientCert.Pkcs12(i1.clone())
            }
            is ClientCert.Pem -> {
                val key = (this as ClientCert.Pem).key
                val certs = (this as ClientCert.Pem).certs
                ClientCert.Pem(key = key.cloneKey(), certs = certs.clone())
            }
            else -> error("unreachable")
        }
}

/**
 * A TLS protocol version.
 */
public open class Version(
    public var value: InnerVersion,
) {
    public var field0: InnerVersion
        get() = value
        set(v) {
            value = v
        }

    public open fun clone(): Version = Version(value)

    // These could perhaps be From/TryFrom implementations, but those would be
    // part of the public API so let's be careful
    public open fun toNativeTls(): Protocol? =
        when (this.value) {
            InnerVersion.Tls10 -> Protocol.Tlsv10
            InnerVersion.Tls11 -> Protocol.Tlsv11
            InnerVersion.Tls12 -> Protocol.Tlsv12
            InnerVersion.Tls13 -> null
        }

    public companion object {
        /**
         * Version 1.0 of the TLS protocol.
         */
        public val TLS_1_0: Version = Version(InnerVersion.Tls10)

        /**
         * Version 1.1 of the TLS protocol.
         */
        public val TLS_1_1: Version = Version(InnerVersion.Tls11)

        /**
         * Version 1.2 of the TLS protocol.
         */
        public val TLS_1_2: Version = Version(InnerVersion.Tls12)

        /**
         * Version 1.3 of the TLS protocol.
         */
        public val TLS_1_3: Version = Version(InnerVersion.Tls13)

        public fun fromRustls(version: ProtocolVersion): Version? =
            when (version) {
                ProtocolVersion.SSLv2 -> null
                ProtocolVersion.SSLv3 -> null
                ProtocolVersion.Tlsv10 -> Version(InnerVersion.Tls10)
                ProtocolVersion.Tlsv11 -> Version(InnerVersion.Tls11)
                ProtocolVersion.Tlsv12 -> Version(InnerVersion.Tls12)
                ProtocolVersion.Tlsv13 -> Version(InnerVersion.Tls13)
                else -> null
            }
    }
}

public sealed class InnerVersion {
    public data object Tls10 : InnerVersion()
    public data object Tls11 : InnerVersion()
    public data object Tls12 : InnerVersion()
    public data object Tls13 : InnerVersion()

    public fun rustEquals(other: InnerVersion): Boolean = this == other

    private fun kmDiscriminant(): Int =
        when (this) {
        Tls10 -> 0
        Tls11 -> 1
        Tls12 -> 2
        Tls13 -> 3
        }

    public fun toByte(): Byte = kmDiscriminant().toByte()

    public fun toUByte(): UByte = kmDiscriminant().toUByte()

    public fun toShort(): Short = kmDiscriminant().toShort()

    public fun toUShort(): UShort = kmDiscriminant().toUShort()

    public fun toInt(): Int = kmDiscriminant()

    public fun toUInt(): UInt = kmDiscriminant().toUInt()

    public fun toLong(): Long = kmDiscriminant().toLong()

    public fun toULong(): ULong = kmDiscriminant().toULong()
}

public sealed class TlsBackend {
    // This is the default and HTTP/3 feature does not use it so suppress it.
    public data object Default : TlsBackend()
    public data class BuiltNativeTls(public var value: TlsConnector) : TlsBackend()
    public data object Rustls : TlsBackend()
    public data class BuiltRustls(public var value: ClientConfig) : TlsBackend()
    public data object UnknownPreconfigured : TlsBackend()

    public open fun fmt(f: StringBuilder) {
        when (this) {
            TlsBackend.Default -> f.append("Default")
            is TlsBackend.BuiltNativeTls -> f.append("BuiltNativeTls")
            TlsBackend.Rustls -> f.append("Rustls")
            is TlsBackend.BuiltRustls -> f.append("BuiltRustls")
            TlsBackend.UnknownPreconfigured -> f.append("UnknownPreconfigured")
        }
    }

    public companion object {
        public fun default(): TlsBackend {
            TlsBackend.Default
            return TlsBackend.Rustls
        }
    }
}

public open class NoVerifier : ServerCertVerifier {
    public open fun verifyServerCert(endEntity: CertificateDer, intermediates: List<CertificateDer>, serverName: ServerName, ocspResponse: List<UByte>, now: UnixTime): RustResult<ServerCertVerified, TLSError> = RustResult.Ok<ServerCertVerified, TLSError>(ServerCertVerified.assertion())

    public open fun verifyTls12Signature(message: List<UByte>, cert: CertificateDer, dss: DigitallySignedStruct): RustResult<HandshakeSignatureValid, TLSError> = RustResult.Ok<HandshakeSignatureValid, TLSError>(HandshakeSignatureValid.assertion())

    public open fun verifyTls13Signature(message: List<UByte>, cert: CertificateDer, dss: DigitallySignedStruct): RustResult<HandshakeSignatureValid, TLSError> = RustResult.Ok<HandshakeSignatureValid, TLSError>(HandshakeSignatureValid.assertion())

    public open fun supportedVerifySchemes(): List<SignatureScheme> = mutableListOf(SignatureScheme.RSA_PKCS1_SHA1, SignatureScheme.EcdsaSha1Legacy, SignatureScheme.RSA_PKCS1_SHA256, SignatureScheme.ECDSA_NISTP256_SHA256, SignatureScheme.RSA_PKCS1_SHA384, SignatureScheme.ECDSA_NISTP384_SHA384, SignatureScheme.RSA_PKCS1_SHA512, SignatureScheme.ECDSA_NISTP521_SHA512, SignatureScheme.RSA_PSS_SHA256, SignatureScheme.RSA_PSS_SHA384, SignatureScheme.RSA_PSS_SHA512, SignatureScheme.ED25519, SignatureScheme.ED448)

    public companion object
}

public open class IgnoreHostname(
    public var roots: RootCertStore,
    public var signatureAlgorithms: WebPkiSupportedAlgorithms,
) : ServerCertVerifier {
    public open fun verifyServerCert(endEntity: CertificateDer, intermediates: List<CertificateDer>, serverName: ServerName, ocspResponse: List<UByte>, now: UnixTime): RustResult<ServerCertVerified, TLSError> {
        val cert = when (val tryResult = ParsedCertificate.tryFrom(endEntity)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<ServerCertVerified, TLSError>(tryResult.errValue()) }
        when (val tryResult = Client.verifyServerCertSignedByTrustAnchor(cert, this.roots, intermediates, now, this.signatureAlgorithms.all)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<ServerCertVerified, TLSError>(tryResult.errValue()) }
        return RustResult.Ok<ServerCertVerified, TLSError>(ServerCertVerified.assertion())
    }

    public open fun verifyTls12Signature(message: List<UByte>, cert: CertificateDer, dss: DigitallySignedStruct): RustResult<HandshakeSignatureValid, TLSError> = verifyTls12Signature(message, cert, dss, this.signatureAlgorithms)

    public open fun verifyTls13Signature(message: List<UByte>, cert: CertificateDer, dss: DigitallySignedStruct): RustResult<HandshakeSignatureValid, TLSError> = verifyTls13Signature(message, cert, dss, this.signatureAlgorithms)

    public open fun supportedVerifySchemes(): List<SignatureScheme> = this.signatureAlgorithms.supportedSchemes()

    public companion object {
        public fun new(roots: RootCertStore, signatureAlgorithms: WebPkiSupportedAlgorithms): IgnoreHostname = IgnoreHostname(roots = roots, signatureAlgorithms = signatureAlgorithms)
    }
}

/**
 * Hyper extension carrying extra TLS layer information.
 * Made available to clients on responses when `tlsInfo` is set.
 */
public open class TlsInfo(
    public var peerCertificate: List<UByte>?,
) {
    public open fun clone(): TlsInfo = TlsInfo(peerCertificate)

    /**
     * Get the DER encoded leaf certificate of the peer.
     */
    public open fun peerCertificate(): List<UByte>? = this.peerCertificate?.let({ der -> der })

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "TlsInfo").finish()
    }

    public companion object
}
