// port-lint: source async_impl/client.rs
package io.github.kotlinmania.reqwest.asyncimpl.client

import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.body.boxed
import io.github.kotlinmania.reqwest.asyncimpl.h3client.H3Client
import io.github.kotlinmania.reqwest.asyncimpl.h3client.connect.H3ClientConfig
import io.github.kotlinmania.reqwest.asyncimpl.h3client.connect.H3Connector
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.asyncimpl.request.RequestBuilder
import io.github.kotlinmania.reqwest.asyncimpl.response.Response
import io.github.kotlinmania.reqwest.config.RequestConfig
import io.github.kotlinmania.reqwest.config.TotalTimeout
import io.github.kotlinmania.reqwest.connect.BoxedConnectorLayer
import io.github.kotlinmania.reqwest.connect.BoxedConnectorService
import io.github.kotlinmania.reqwest.connect.Connector
import io.github.kotlinmania.reqwest.connect.ConnectorBuilder
import io.github.kotlinmania.reqwest.connect.HttpConnector
import io.github.kotlinmania.reqwest.connect.uds.Internal
import io.github.kotlinmania.reqwest.connect.uds.UnixSocketProvider
import io.github.kotlinmania.reqwest.connect.windowsnamedpipe.WindowsNamedPipeProvider
import io.github.kotlinmania.reqwest.cookie.CookieService
import io.github.kotlinmania.reqwest.cookie.CookieStore
import io.github.kotlinmania.reqwest.cookie.Jar
import io.github.kotlinmania.reqwest.dns.gai.GaiResolver
import io.github.kotlinmania.reqwest.dns.hickory.HickoryDnsResolver
import io.github.kotlinmania.reqwest.dns.resolve.DnsResolverWithOverrides
import io.github.kotlinmania.reqwest.dns.resolve.DynResolver
import io.github.kotlinmania.reqwest.dns.resolve.IntoResolve
import io.github.kotlinmania.reqwest.dns.resolve.Resolve
import io.github.kotlinmania.reqwest.dns.resolve.intoResolve
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.TimedOut
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.decode
import io.github.kotlinmania.reqwest.error.request
import io.github.kotlinmania.reqwest.error.urlBadScheme
import io.github.kotlinmania.reqwest.error.urlInvalidUri
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.reqwest.intourl.intoUrl
import io.github.kotlinmania.reqwest.intourl.tryUri
import io.github.kotlinmania.reqwest.proxy.Proxy
import io.github.kotlinmania.reqwest.redirect.Policy
import io.github.kotlinmania.reqwest.redirect.TowerRedirectPolicy
import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.reqwest.tls.Certificate
import io.github.kotlinmania.reqwest.tls.CertificateRevocationList
import io.github.kotlinmania.reqwest.tls.Identity
import io.github.kotlinmania.reqwest.tls.IgnoreHostname
import io.github.kotlinmania.reqwest.tls.NoVerifier
import io.github.kotlinmania.reqwest.tls.TlsBackend
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.RustAny
import io.github.kotlinmania.rustlang.core.char.methods.toAsciiLowercase
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.mem.component6
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.reqwest.proxy.Matcher as ProxyMatcher
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * An asynchronous `Client` to make Requests with.
 *
 * The Client has various configuration values to tweak, but the defaults
 * are set to what is usually the most commonly desired value. To configure a
 * `Client`, use `Client.builder()`.
 *
 * The `Client` holds a connection pool internally to improve performance
 * by reusing connections and avoiding setup overhead, so it is advised that
 * you create one and **reuse** it.
 *
 * You do **not** have to wrap the `Client` in an [Rc] or [Arc] to **reuse** it,
 * because it already uses an [Arc] internally.
 *
 * # Connection Pooling
 *
 * The connection pool can be configured using [ClientBuilder] methods
 * with the `pool_` prefix, such as [ClientBuilder.poolIdleTimeout]
 * and [ClientBuilder.poolMaxIdlePerHost].
 */
public open class Client(
    public var inner: ClientRef,
) : Service<Request> {
    public open fun clone(): Client = Client(inner)

    /**
     * Convenience method to make a `GET` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> get(url: U): RequestBuilder = this.request(Method.GET, url)

    /**
     * Convenience method to make a `POST` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> post(url: U): RequestBuilder = this.request(Method.POST, url)

    /**
     * Convenience method to make a `PUT` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> put(url: U): RequestBuilder = this.request(Method.PUT, url)

    /**
     * Convenience method to make a `PATCH` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> patch(url: U): RequestBuilder = this.request(Method.PATCH, url)

    /**
     * Convenience method to make a `DELETE` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> delete(url: U): RequestBuilder = this.request(Method.DELETE, url)

    /**
     * Convenience method to make a `HEAD` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> head(url: U): RequestBuilder = this.request(Method.HEAD, url)

    /**
     * Start building a `Request` with the `Method` and `Url`.
     *
     * Returns a `RequestBuilder`, which will allow setting headers and
     * the request body before sending.
     *
     * # Errors
     *
     * This method fails whenever the supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> request(method: Method, url: U): RequestBuilder {
        val req = url.intoUrl().map({ url1 -> Request.new(method, url1) })
        return RequestBuilder.new(this.clone(), req)
    }

    /**
     * Executes a `Request`.
     *
     * A `Request` can be built manually with `Request.new()` or obtained
     * from a RequestBuilder with `RequestBuilder.build()`.
     *
     * You should prefer to use the `RequestBuilder` and
     * `RequestBuilder.send()`.
     *
     * # Errors
     *
     * This method fails if there was an error while sending request,
     * redirect loop was detected or redirect limit was exhausted.
     */
    public open fun execute(request: Request): Future<RustResult<Response, io.github.kotlinmania.reqwest.error.Error>> = this.executeRequest(request)

    public open fun executeRequest(req: Request): Pending {
        var (method, url, headers, body, version, extensions) = req.pieces()
        if (url.scheme() != "http" && url.scheme() != "https") {
            return Pending.newErr(urlBadScheme(url))
        }
        // check if we're in httpsOnly mode and check the scheme of the current URL
        if (this.inner.httpsOnly && url.scheme() != "https") {
            return Pending.newErr(urlBadScheme(url))
        }
        // insert default headers in the request headers
        // without overwriting already appended headers.
        for ((key, value) in this.inner.headers) {
            when (val matchVal = headers.entry(key)) {
                is Entry.Vacant -> {
                    val (entry) = matchVal
                    entry.insert(value.clone())
                }
                else -> {}
            }
        }
        val uri1 =
            run {
                val matchVal1 = tryUri(url)
                when (matchVal1) { is RustResult.Ok<*, *> -> {
                    val uri = matchVal1.okValue()
                    uri
                }; is RustResult.Err<*, *> -> {
                    return Pending.newErr(urlInvalidUri(url))
                } }
            }
        val body1 = body.unwrapOrElse(Body::empty)
        this.proxyAuth(uri1, headers)
        this.proxyCustomHeaders(uri1, headers)
        val builder = Request.builder().method(method.clone()).uri(uri1).version(version)
        val inFlight =
            when {
                version == Version.HTTP_3 && this.inner.h3Client != null -> {
                    val req1 = builder.body(body1).expect("valid request parts")
                    req1.headersMut() = headers.clone()
                    val h3 = this.inner.h3Client!!.clone()
                    ResponseFuture.H3(h3.call(req1))
                }
                else -> {
                    val req2 = builder.body(body1).expect("valid request parts")
                    req2.headersMut() = headers.clone()
                    val hyper = this.inner.hyper.clone()
                    ResponseFuture.Default(hyper.call(req2))
                }
            }
        val totalTimeout = this.inner.totalTimeout.fetch(extensions).copied().map(sleep).map(Box::pin)
        val readTimeoutFut = this.inner.readTimeout?.let(sleep)?.let(Box::pin)
        return Pending(inner = PendingInner.Request(Box.pin(PendingRequest(method = method, url = url, headers = headers, client = this.inner.clone(), inFlight = inFlight, totalTimeout = totalTimeout, readTimeoutFut = readTimeoutFut, readTimeout = this.inner.readTimeout))))
    }

    public open fun proxyAuth(dst: Uri, headers: HeaderMap) {
        if (!this.inner.proxiesMaybeHttpAuth) {
            return
        }
        // Only set the header here if the destination scheme is `http`,
        // since otherwise, the header will be included in the CONNECT tunnel
        // request instead.
        if (dst.scheme() != Scheme.HTTP) {
            return
        }
        if (headers.containsKey(PROXY_AUTHORIZATION)) {
            return
        }
        for (proxy in this.inner.proxies.iter()) {
            when (val matchVal = proxy.httpNonTunnelBasicAuth(dst)) {
                null -> {}
                else -> {
                    val header = matchVal
                    headers.insert(PROXY_AUTHORIZATION, header)
                    break
                }
            }
        }
    }

    public open fun proxyCustomHeaders(dst: Uri, headers: HeaderMap) {
        if (!this.inner.proxiesMaybeHttpCustomHeaders) {
            return
        }
        if (dst.scheme() != Scheme.HTTP) {
            return
        }
        for (proxy in this.inner.proxies.iter()) {
            when (val matchVal = proxy.httpNonTunnelCustomHeaders(dst)) {
                null -> {}
                else -> {
                    val iter = matchVal
                    iter.iter().forEach({ (key, value) ->
                        headers.insert(key, value.clone())
                    })
                    break
                }
            }
        }
    }

    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "Client")
        this.inner.fmtFields(builder)
        builder.finish()
    }

    public open fun pollReady(cx: Context): Poll<RustResult<Unit, io.github.kotlinmania.reqwest.error.Error>> = Poll.Ready(RustResult.Ok(Unit))

    public open fun call(req: Request): Pending = this.executeRequest(req)

    public companion object {
        public fun default(): Client = Client.new()

        /**
         * Constructs a new `Client`.
         *
         * # Panics
         *
         * This method panics if a TLS backend cannot be initialized, or the resolver
         * cannot load the system configuration.
         *
         * Use `Client.builder()` if you wish to handle the failure as an `Error`
         * instead of panicking.
         */
        public fun new(): Client = ClientBuilder.new().build().expect("Client::new()")

        /**
         * Creates a `ClientBuilder` to configure a `Client`.
         *
         * This is the same as `ClientBuilder.new()`.
         */
        public fun builder(): ClientBuilder = ClientBuilder.new()
    }
}

/**
 * A `ClientBuilder` can be used to create a `Client` with custom configuration.
 */
public open class ClientBuilder(
    public var config: Config,
) {
    /**
     * Returns a `Client` that uses this `ClientBuilder` configuration.
     *
     * # Errors
     *
     * This method fails if a TLS backend cannot be initialized, or the resolver
     * cannot load the system configuration.
     */
    public open fun build(): Result<Client> {
        val config = this.config
        when (val matchVal = config.error) {
            null -> {}
            else -> {
                val err = matchVal
                return RustResult.Err(err)
            }
        }
        var proxies = config.proxies
        if (config.autoSysProxy) {
            proxies.push(ProxyMatcher.system())
        }
        val proxies1 = proxies
        var h3Connector = null
        val resolver1 = run {
            var resolver: Resolve =
                when (config.hickoryDns) {
                    false -> GaiResolver.new()
                    true -> HickoryDnsResolver.default()
                    true -> error("hickory-dns shouldn't be enabled unless the feature is")
                }
            when (val matchVal1 = config.dnsResolver) {
                null -> {}
                else -> {
                    val dnsResolver = matchVal1
                    resolver = dnsResolver
                }
            }
            if (!config.dnsOverrides.isEmpty()) {
                resolver = DnsResolverWithOverrides.new(resolver, config.dnsOverrides)
            }
            DynResolver.new(resolver)
        }
        var connectorBuilder = run {
            fun userAgent(headers: HeaderMap): HeaderValue? = headers.get(USER_AGENT)
            val http = HttpConnector.newWithResolver(resolver1.clone())
            http.setConnectTimeout(config.connectTimeout)
            val buildH3Connector =
                closure@{ resolver2, tls, quicMaxIdleTimeout: Duration?, quicStreamReceiveWindow, quicReceiveWindow, quicSendWindow, quicCongestionBbr, h3MaxFieldSectionSize, h3SendGrease, localAddress, httpVersionPref: HttpVersionPref ->
                    var transportConfig = TransportConfig.default()
                    if (quicMaxIdleTimeout != null) {
                        val maxIdleTimeout = quicMaxIdleTimeout
                        transportConfig.maxIdleTimeout(when (val tryResult = maxIdleTimeout.tryInto().mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return@closure RustResult.Err(tryResult.errValue()) })
                    }
                    if (quicStreamReceiveWindow != null) {
                        val streamReceiveWindow = quicStreamReceiveWindow
                        transportConfig.streamReceiveWindow(streamReceiveWindow)
                    }
                    if (quicReceiveWindow != null) {
                        val receiveWindow = quicReceiveWindow
                        transportConfig.receiveWindow(receiveWindow)
                    }
                    if (quicSendWindow != null) {
                        val sendWindow = quicSendWindow
                        transportConfig.sendWindow(sendWindow)
                    }
                    if (quicCongestionBbr) {
                        val factory = BbrConfig.default()
                        transportConfig.congestionControllerFactory(factory)
                    }
                    var h3ClientConfig = H3ClientConfig.default()
                    if (h3MaxFieldSectionSize != null) {
                        val maxFieldSectionSize = h3MaxFieldSectionSize
                        h3ClientConfig.maxFieldSectionSize = maxFieldSectionSize
                    }
                    if (h3SendGrease != null) {
                        val sendGrease = h3SendGrease
                        h3ClientConfig.sendGrease = sendGrease
                    }
                    val res = H3Connector.new(resolver2, tls, localAddress, transportConfig, h3ClientConfig)
                    when (res) { is RustResult.Ok<*, *> -> {
                        val connector = res.okValue()
                        RustResult.Ok(connector)
                    }; is RustResult.Err<*, *> -> {
                        val err1 = res.errValue()
                        if (httpVersionPref == HttpVersionPref.Http3) {
                            RustResult.Err(builder(err1))
                        } else {
                            RustResult.Ok(null)
                        }
                    } }
                }
            when (val matchVal2 = config.tls) {
                TlsBackend.Default -> {
                    val tls = TlsConnector.builder()
                    when (config.httpVersionPref) {
                        HttpVersionPref.Http1 -> {
                            tls.requestAlpns(listOf("http/1.1"))
                        }
                        HttpVersionPref.Http2 -> {
                            tls.requestAlpns(listOf("h2"))
                        }
                        HttpVersionPref.All -> {
                            tls.requestAlpns(listOf("h2", "http/1.1"))
                        }
                    }
                    tls.dangerAcceptInvalidHostnames(!config.hostnameVerification)
                    tls.dangerAcceptInvalidCerts(!config.certsVerification)
                    tls.useSni(config.tlsSni)
                    tls.disableBuiltInRoots(!config.tlsBuiltInRootCerts)
                    for (cert in config.rootCerts) {
                        cert.addToNativeTls(tls)
                    }
                    when (val matchVal3 = config.identity) {
                        null -> {}
                        else -> {
                            val id = matchVal3
                            when (val tryResult = id.addToNativeTls(tls)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                        }
                    }
                    when (val matchVal4 = config.identity) {
                        null -> {}
                        else -> {
                            return RustResult.Err(builder("incompatible TLS identity type"))
                        }
                    }
                    when (val matchVal5 = config.minTlsVersion) {
                        null -> {}
                        else -> {
                            val minTlsVersion = matchVal5
                            val protocol =
                                when (val tryResult = minTlsVersion.toNativeTls().okOrElse({
                                    // TLS v1.3. This would be entirely reasonable,
                                    // native-tls just doesn't support it.
                                    // https://github.com/sfackler/rust-native-tls/issues/140
                                    builder("invalid minimum TLS version for backend")
                                })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                            tls.minProtocolVersion(protocol)
                        }
                    }
                    when (val matchVal6 = config.maxTlsVersion) {
                        null -> {}
                        else -> {
                            val maxTlsVersion = matchVal6
                            val protocol1 =
                                when (val tryResult = maxTlsVersion.toNativeTls().okOrElse({
                                    // TLS v1.3.
                                    // We could arguably do maxProtocolVersion(None), given
                                    // that 1.4 does not exist yet, but that'd get messy in the
                                    // future.
                                    builder("invalid maximum TLS version for backend")
                                })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                            tls.maxProtocolVersion(protocol1)
                        }
                    }
                    when (val tryResult = ConnectorBuilder.newDefaultTls(http, tls, proxies1.clone(), userAgent(config.headers), config.localAddress, config.iface, config.nodelay, config.tlsInfo)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                }
                is TlsBackend.BuiltNativeTls -> {
                    val (conn) = matchVal2
                    ConnectorBuilder.fromBuiltDefaultTls(http, conn, proxies1.clone(), userAgent(config.headers), config.localAddress, config.iface, config.nodelay, config.tlsInfo)
                }
                is TlsBackend.BuiltRustls -> {
                    val (conn1) = matchVal2
                    run {
                        h3Connector = when (val tryResult = buildH3Connector(resolver1.clone(), conn1.clone(), config.quicMaxIdleTimeout, config.quicStreamReceiveWindow, config.quicReceiveWindow, config.quicSendWindow, config.quicCongestionBbr, config.h3MaxFieldSectionSize, config.h3SendGrease, config.localAddress, config.httpVersionPref)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    }
                    ConnectorBuilder.newRustlsTls(http, conn1, proxies1.clone(), userAgent(config.headers), config.localAddress, config.iface, config.nodelay, config.tlsInfo)
                }
                TlsBackend.Rustls -> {
                    // Set root certificates.
                    val rootCertStore = RootCertStore.empty()
                    for (cert1 in config.rootCerts) {
                        when (val tryResult = cert1.addToRustls(rootCertStore)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    }
                    if (config.tlsBuiltInCertsWebpki) {
                        rootCertStore.extend(TLS_SERVER_ROOTS.iter().cloned())
                    }
                    if (config.tlsBuiltInCertsNative) {
                        var validCount = 0
                        var invalidCount = 0
                        val loadResults = loadNativeCerts()
                        for (cert2 in loadResults.certs) {
                            // Continue on parsing errors, as native stores often include ancient or syntactically
                            // invalid certificates, like root certificates without any X509 extensions.
                            // Inspiration: https://github.com/rustls/rustls/blob/633bf4ba9d9521a95f68766d04c22e2b01e68318/rustls/src/anchors.rs#L105-L112
                            run {
                                val matchVal7 = rootCertStore.add(cert2.into())
                                when (matchVal7) { is RustResult.Ok<*, *> -> {
                                    validCount += 1
                                }; is RustResult.Err<*, *> -> {
                                    val err1 = matchVal7.errValue()
                                    invalidCount += 1
                                    debug("rustls failed to parse DER certificate: {err:?}")
                                } }
                            }
                        }
                        if (validCount == 0 && invalidCount > 0) {
                            val err3 =
                                if (loadResults.errors.isEmpty()) {
                                    builder("zero valid certificates found in native root store")
                                } else {
                                    val acc = ""
                                    for (err2 in loadResults.errors) {
                                        acc.appendLine("$err")
                                    }
                                    builder(acc)
                                }
                            return RustResult.Err(err3)
                        }
                    }
                    // Set TLS versions.
                    val versions = ALL_VERSIONS.toVec()
                    when (val matchVal8 = config.minTlsVersion) {
                        null -> {}
                        else -> {
                            val minTlsVersion1 = matchVal8
                            versions.retain({ supportedVersion ->
                                when (val matchVal9 = Version.fromRustls(supportedVersion.version)) {
                                    // Assume it's so new we don't know about it, allow it
                                    // (as of writing this is unreachable)
                                    null -> true
                                    else -> {
                                        val version = matchVal9
                                        version >= minTlsVersion1
                                    }
                                }
                            })
                        }
                    }
                    when (val matchVal9 = config.maxTlsVersion) {
                        null -> {}
                        else -> {
                            val maxTlsVersion1 = matchVal9
                            versions.retain({ supportedVersion ->
                                when (val matchVal10 = Version.fromRustls(supportedVersion.version)) {
                                    null -> false
                                    else -> {
                                        val version = matchVal10
                                        version <= maxTlsVersion1
                                    }
                                }
                            })
                        }
                    }
                    if (versions.isEmpty()) {
                        return RustResult.Err(builder("empty supported tls versions"))
                    }
                    // Allow user to have installed a runtime default.
                    // If not, we use ring.
                    val provider =
                        CryptoProvider.getDefault().map({ arc -> arc.clone() }).unwrapOrElse({
                            error("No provider set")
                            defaultProvider()
                        })
                    // Build TLS config
                    val signatureAlgorithms = provider.signatureVerificationAlgorithms
                    val configBuilder = when (val tryResult = ClientConfig.builderWithProvider(provider.clone()).withProtocolVersions(versions).mapErr({ builder("invalid TLS versions") })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    val configBuilder1 =
                        if (!config.certsVerification) {
                            configBuilder.dangerous().withCustomCertificateVerifier(NoVerifier)
                        } else if (!config.hostnameVerification) {
                            configBuilder.dangerous().withCustomCertificateVerifier(IgnoreHostname.new(rootCertStore, signatureAlgorithms))
                        } else {
                            if (config.crls.isEmpty()) {
                                configBuilder.withRootCertificates(rootCertStore)
                            } else {
                                val crls = config.crls.map({ e -> e.asRustlsCrl() }).collect<Vec>()
                                val verifier =
                                    when (val tryResult = Client.WebPkiServerVerifier.builderWithProvider(rootCertStore, provider).withCrls(crls).build().mapErr({
                                        builder("invalid TLS verification settings")
                                    })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                                configBuilder.withWebpkiVerifier(verifier)
                            }
                        }
                    // Finalize TLS config
                    var tls1 =
                        when (val matchVal10 = config.identity) {
                            null -> {
                                configBuilder1.withNoClientAuth()
                            }
                            else -> {
                                val id1 = matchVal10
                                when (val tryResult = id1.addToRustls(configBuilder1)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                            }
                        }
                    tls1.enableSni = config.tlsSni
                    // ALPN protocol
                    when (config.httpVersionPref) {
                        HttpVersionPref.Http1 -> {
                            tls1.alpnProtocols = mutableListOf("http/1.1".into())
                        }
                        HttpVersionPref.Http2 -> {
                            tls1.alpnProtocols = mutableListOf("h2".into())
                        }
                        HttpVersionPref.Http3 -> {
                            tls1.alpnProtocols = mutableListOf("h3".into())
                        }
                        HttpVersionPref.All -> {
                            tls1.alpnProtocols = mutableListOf("h2".into(), "http/1.1".into())
                        }
                    }
                    run {
                        tls1.enableEarlyData = config.tlsEnableEarlyData
                        h3Connector = when (val tryResult = buildH3Connector(resolver1.clone(), tls1.clone(), config.quicMaxIdleTimeout, config.quicStreamReceiveWindow, config.quicReceiveWindow, config.quicSendWindow, config.quicCongestionBbr, config.h3MaxFieldSectionSize, config.h3SendGrease, config.localAddress, config.httpVersionPref)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    }
                    ConnectorBuilder.newRustlsTls(http, tls1, proxies1.clone(), userAgent(config.headers), config.localAddress, config.iface, config.nodelay, config.tlsInfo)
                }
                TlsBackend.UnknownPreconfigured -> {
                    return RustResult.Err(builder("Unknown TLS backend passed to `use_preconfigured_tls`"))
                }
            }
        }
        connectorBuilder.setTimeout(config.connectTimeout)
        connectorBuilder.setVerbose(config.connectionVerbose)
        connectorBuilder.setKeepalive(config.tcpKeepalive)
        connectorBuilder.setKeepaliveInterval(config.tcpKeepaliveInterval)
        connectorBuilder.setKeepaliveRetries(config.tcpKeepaliveRetries)
        connectorBuilder.setTcpUserTimeout(config.tcpUserTimeout)
        connectorBuilder.setSocksResolver(resolver)
        // Note: It'd be best to refactor this so the HttpConnector is never
        // constructed at all. But there's a lot of code for all the different
        // ways TLS can be configured...
        connectorBuilder.setUnixSocket(config.unixSocket)
        connectorBuilder.setWindowsNamedPipe(config.windowsNamedPipe)
        val builder = Client.Client.builder(TokioExecutor.new())
        run {
            if (when (config.httpVersionPref) {
                HttpVersionPref.Http2 -> true
                else -> false
            }) {
                builder.http2Only(true)
            }
            when (val matchVal11 = config.http2InitialStreamWindowSize) {
                null -> {}
                else -> {
                    val http2InitialStreamWindowSize = matchVal11
                    builder.http2InitialStreamWindowSize(http2InitialStreamWindowSize)
                }
            }
            when (val matchVal12 = config.http2InitialConnectionWindowSize) {
                null -> {}
                else -> {
                    val http2InitialConnectionWindowSize = matchVal12
                    builder.http2InitialConnectionWindowSize(http2InitialConnectionWindowSize)
                }
            }
            if (config.http2AdaptiveWindow) {
                builder.http2AdaptiveWindow(true)
            }
            when (val matchVal13 = config.http2MaxFrameSize) {
                null -> {}
                else -> {
                    val http2MaxFrameSize = matchVal13
                    builder.http2MaxFrameSize(http2MaxFrameSize)
                }
            }
            when (val matchVal14 = config.http2MaxHeaderListSize) {
                null -> {}
                else -> {
                    val http2MaxHeaderListSize = matchVal14
                    builder.http2MaxHeaderListSize(http2MaxHeaderListSize)
                }
            }
            when (val matchVal15 = config.http2KeepAliveInterval) {
                null -> {}
                else -> {
                    val http2KeepAliveInterval = matchVal15
                    builder.http2KeepAliveInterval(http2KeepAliveInterval)
                }
            }
            when (val matchVal16 = config.http2KeepAliveTimeout) {
                null -> {}
                else -> {
                    val http2KeepAliveTimeout = matchVal16
                    builder.http2KeepAliveTimeout(http2KeepAliveTimeout)
                }
            }
            if (config.http2KeepAliveWhileIdle) {
                builder.http2KeepAliveWhileIdle(true)
            }
        }
        builder.timer(TokioTimer.new())
        builder.poolTimer(TokioTimer.new())
        builder.poolIdleTimeout(config.poolIdleTimeout)
        builder.poolMaxIdlePerHost(config.poolMaxIdlePerHost)
        if (config.http09Responses) {
            builder.http09Responses(true)
        }
        if (config.http1TitleCaseHeaders) {
            builder.http1TitleCaseHeaders(true)
        }
        if (config.http1AllowObsoleteMultilineHeadersInResponses) {
            builder.http1AllowObsoleteMultilineHeadersInResponses(true)
        }
        if (config.http1IgnoreInvalidHeadersInResponses) {
            builder.http1IgnoreInvalidHeadersInResponses(true)
        }
        if (config.http1AllowSpacesAfterHeaderNameInResponses) {
            builder.http1AllowSpacesAfterHeaderNameInResponses(true)
        }
        val proxiesMaybeHttpAuth = proxies1.iter().any({ p -> p.maybeHasHttpAuth() })
        val proxiesMaybeHttpCustomHeaders = proxies1.iter().any({ p -> p.maybeHasHttpCustomHeaders() })
        val redirectPolicyDesc =
            if (config.redirectPolicy.isDefault()) {
                null
            } else {
                "${config.redirectPolicy}"
            }
        val hyperClient = builder.build(connectorBuilder.build(config.connectorLayers))
        val hyperService = HyperService(hyper = hyperClient)
        val redirectPolicy = run {
            val p = TowerRedirectPolicy.new(config.redirectPolicy)
            p.withReferer(config.referer).withHttpsOnly(config.httpsOnly)
            p
        }
        val retryPolicy = config.retryPolicy.intoPolicy()
        val svc = Retry.new(retryPolicy.clone(), hyperService)
        val svc1 = CookieService.new(svc, config.cookieStore)
        val hyper = FollowRedirect.withPolicy(svc1, redirectPolicy.clone())
        val hyper1 = Decompression.new(hyper).noGzip().noDeflate().noBr().noZstd()
        val hyper2 = hyper1.gzip(config.accepts.gzip)
        val hyper3 = hyper2.br(config.accepts.brotli)
        val hyper4 = hyper3.zstd(config.accepts.zstd)
        val hyper5 = hyper4.deflate(config.accepts.deflate)
        return RustResult.Ok(Client(inner = ClientRef(accepts = config.accepts, cookieStore = config.cookieStore, h3Client = when (h3Connector) {
            null -> null
            else -> {
                val h3Connector1 = h3Connector
                val h3Service = H3Client.new(h3Connector1, config.poolIdleTimeout)
                val svc2 = Retry.new(retryPolicy, h3Service)
                val svc3 = CookieService.new(svc2, config.cookieStore)
                val svc4 = FollowRedirect.withPolicy(svc3, redirectPolicy)
                val svc5 = Decompression.new(svc4).noGzip().noDeflate().noBr().noZstd()
                val svc6 = svc5.gzip(config.accepts.gzip)
                val svc7 = svc6.br(config.accepts.brotli)
                val svc8 = svc7.zstd(config.accepts.zstd)
                val svc9 = svc8.deflate(config.accepts.deflate)
                svc9
            }
        }, headers = config.headers, referer = config.referer, readTimeout = config.readTimeout, totalTimeout = RequestConfig.new(config.timeout), hyper = hyper5, proxies = proxies1, proxiesMaybeHttpAuth = proxiesMaybeHttpAuth, proxiesMaybeHttpCustomHeaders = proxiesMaybeHttpCustomHeaders, httpsOnly = config.httpsOnly, redirectPolicyDesc = redirectPolicyDesc)))
    }

    // Higher-level options

    /**
     * Sets the `User - Agent` header to be used by this client.
     *
     * # Example
     *
     * ```kotlin
     * // Name your user agent after your app?
     * var APP_USER_AGENT: String = env("CARGO_PKG_NAME") + "/" + env("CARGO_PKG_VERSION")
     * val client = Client.builder().userAgent(APP_USER_AGENT).build().getOrElse { return Result.failure(it) }
     * val res = client.get("https://www.rust-lang.org").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun <V> userAgent(value: V): ClientBuilder {
        run {
            val matchVal = value.tryInto()
            when (matchVal) { is RustResult.Ok<*, *> -> {
                val value1 = matchVal.okValue()
                this.config.headers.insert(USER_AGENT, value1)
            }; is RustResult.Err<*, *> -> {
                val e = matchVal.errValue()
                this.config.error = builder(e.into())
            } }
        }
        return this
    }

    /**
     * Sets the default headers for every request.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.header
     *
     * var headers = header.HeaderMap.new()
     * headers.insert("X-MY-HEADER", header.HeaderValue.fromStatic("value"))
     * // Consider marking security-sensitive headers with `setSensitive`.
     * var authValue = header.HeaderValue.fromStatic("secret")
     * authValue.setSensitive(true)
     * headers.insert(header.AUTHORIZATION, authValue)
     * // get a client builder
     * val client = Client.builder().defaultHeaders(headers).build().getOrElse { return Result.failure(it) }
     * val res = client.get("https://www.rust-lang.org").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun defaultHeaders(headers: HeaderMap): ClientBuilder {
        for ((key, value) in headers.iter()) {
            this.config.headers.insert(key, value.clone())
        }
        return this
    }

    /**
     * Enable a persistent cookie store for the client.
     *
     * Cookies received in responses will be preserved and included in
     * additional requests.
     *
     * By default, no cookie store is used. Enabling the cookie store
     * with `cookieStore(true)` will set the store to a default implementation.
     * It is **not** necessary to call [cookieStore(true)](ClientBuilder.cookieStore) if [cookieProvider(myCookieStore)](ClientBuilder.cookieProvider)
     * is used; calling [cookieStore(true)](ClientBuilder.cookieStore) _after_ [cookieProvider(myCookieStore)](ClientBuilder.cookieProvider) will result
     * in the provided `myCookieStore` being **overridden** with a default implementation.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun cookieStore(enable: Boolean): ClientBuilder =
        if (enable) {
            this.cookieProvider(Jar.default())
        } else {
            this.config.cookieStore = null
            this
        }

    /**
     * Set the persistent cookie store for the client.
     *
     * Cookies received in responses will be passed to this store, and
     * additional requests will query this store for cookies.
     *
     * By default, no cookie store is used. It is **not** necessary to also call
     * [cookieStore(true)](ClientBuilder.cookieStore) if [cookieProvider(myCookieStore)](ClientBuilder.cookieProvider) is used; calling
     * [cookieStore(true)](ClientBuilder.cookieStore) _after_ [cookieProvider(myCookieStore)](ClientBuilder.cookieProvider) will result
     * in the provided `myCookieStore` being **overridden** with a default implementation.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun <C : CookieStore> cookieProvider(cookieStore: C): ClientBuilder {
        this.config.cookieStore = ((cookieStore as Any?) as CookieStore)
        return this
    }

    /**
     * Enable auto gzip decompression by checking the `Content - Encoding` response header.
     *
     * If auto gzip decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `gzip`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if its headers contain a `Content - Encoding` value of
     *   `gzip`, both `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `gzip` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `gzip` feature to be enabled
     */
    public open fun gzip(enable: Boolean): ClientBuilder {
        this.config.accepts.gzip = enable
        return this
    }

    /**
     * Enable auto brotli decompression by checking the `Content - Encoding` response header.
     *
     * If auto brotli decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `br`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if its headers contain a `Content - Encoding` value of
     *   `br`, both `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `brotli` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `brotli` feature to be enabled
     */
    public open fun brotli(enable: Boolean): ClientBuilder {
        this.config.accepts.brotli = enable
        return this
    }

    /**
     * Enable auto zstd decompression by checking the `Content - Encoding` response header.
     *
     * If auto zstd decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `zstd`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if its headers contain a `Content - Encoding` value of
     *   `zstd`, both `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `zstd` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `zstd` feature to be enabled
     */
    public open fun zstd(enable: Boolean): ClientBuilder {
        this.config.accepts.zstd = enable
        return this
    }

    /**
     * Enable auto deflate decompression by checking the `Content - Encoding` response header.
     *
     * If auto deflate decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `deflate`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if it's headers contain a `Content - Encoding` value that
     *   equals to `deflate`, both values `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `deflate` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `deflate` feature to be enabled
     */
    public open fun deflate(enable: Boolean): ClientBuilder {
        this.config.accepts.deflate = enable
        return this
    }

    /**
     * Disable auto response body gzip decompression.
     *
     * This method exists even if the optional `gzip` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use gzip decompression
     * even if another dependency were to enable the optional `gzip` feature.
     */
    public open fun noGzip(): ClientBuilder = this.gzip(false)

    /**
     * Disable auto response body brotli decompression.
     *
     * This method exists even if the optional `brotli` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use brotli decompression
     * even if another dependency were to enable the optional `brotli` feature.
     */
    public open fun noBrotli(): ClientBuilder = this.brotli(false)

    /**
     * Disable auto response body zstd decompression.
     *
     * This method exists even if the optional `zstd` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use zstd decompression
     * even if another dependency were to enable the optional `zstd` feature.
     */
    public open fun noZstd(): ClientBuilder = this.zstd(false)

    /**
     * Disable auto response body deflate decompression.
     *
     * This method exists even if the optional `deflate` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use deflate decompression
     * even if another dependency were to enable the optional `deflate` feature.
     */
    public open fun noDeflate(): ClientBuilder = this.deflate(false)

    // Redirect options

    /**
     * Set a `RedirectPolicy` for this client.
     *
     * Default will follow redirects up to a maximum of 10.
     */
    public open fun redirect(policy: Policy): ClientBuilder {
        this.config.redirectPolicy = policy
        return this
    }

    /**
     * Enable or disable automatic setting of the `Referer` header.
     *
     * Default is `true`.
     */
    public open fun referer(enable: Boolean): ClientBuilder {
        this.config.referer = enable
        return this
    }

    // Retry options
    // Note: accept an `implementation retry.IntoPolicy` instead?

    /**
     * Set a request retry policy.
     *
     * Default behavior is to retry protocol NACKs.
     */
    public open fun retry(policy: Builder): ClientBuilder {
        this.config.retryPolicy = policy
        return this
    }

    // Proxy options

    /**
     * Add a `Proxy` to the list of proxies the `Client` will use.
     *
     * # Note
     *
     * Adding a proxy will disable the automatic usage of the "system" proxy.
     */
    public open fun proxy(proxy: Proxy): ClientBuilder {
        this.config.proxies.add(proxy.intoMatcher())
        this.config.autoSysProxy = false
        return this
    }

    /**
     * Clear all `Proxies`, so `Client` will use no proxy anymore.
     *
     * # Note
     * To add a proxy exclusion list, use [proxy.Proxy.noProxy]
     * on all desired proxies instead.
     *
     * This also disables the automatic usage of the "system" proxy.
     */
    public open fun noProxy(): ClientBuilder {
        this.config.proxies.clear()
        this.config.autoSysProxy = false
        return this
    }

    // Timeout options

    /**
     * Enables a total request timeout.
     *
     * The timeout is applied from when the request starts connecting until the
     * response body has finished. Also considered a total deadline.
     *
     * Default is no timeout.
     */
    public open fun timeout(timeout: Duration): ClientBuilder {
        this.config.timeout = timeout
        return this
    }

    /**
     * Enables a read timeout.
     *
     * The timeout applies to each read operation, and resets after a
     * successful read. This is more appropriate for detecting stalled
     * connections when the size isn't known beforehand.
     *
     * Default is no timeout.
     */
    public open fun readTimeout(timeout: Duration): ClientBuilder {
        this.config.readTimeout = timeout
        return this
    }

    /**
     * Set a timeout for only the connect phase of a `Client`.
     *
     * Default is `None`.
     *
     * # Note
     *
     * This **requires** the futures be executed in a tokio runtime with
     * a tokio timer enabled.
     */
    public open fun connectTimeout(timeout: Duration): ClientBuilder {
        this.config.connectTimeout = timeout
        return this
    }

    /**
     * Set whether connections should emit verbose logs.
     *
     * Enabling this option will emit [log][] messages at the `TRACE` level
     * for read and write operations on connections.
     *
     * [log]: https://crates.io/crates/log
     */
    public open fun connectionVerbose(verbose: Boolean): ClientBuilder {
        this.config.connectionVerbose = verbose
        return this
    }

    // HTTP options

    /**
     * Set an optional timeout for idle sockets being kept-alive.
     *
     * Pass `None` to disable timeout.
     *
     * Default is 90 seconds.
     */
    public open fun poolIdleTimeout(value: Duration?): ClientBuilder {
        this.config.poolIdleTimeout = value
        return this
    }

    /**
     * Sets the maximum idle connection per host allowed in the pool.
     *
     * Default is `Int.MAX` (no limit).
     */
    public open fun poolMaxIdlePerHost(max: Int): ClientBuilder {
        this.config.poolMaxIdlePerHost = max
        return this
    }

    /**
     * Send headers as title case instead of lowercase.
     */
    public open fun http1TitleCaseHeaders(): ClientBuilder {
        this.config.http1TitleCaseHeaders = true
        return this
    }

    /**
     * Set whether HTTP/1 connections will accept obsolete line folding for
     * header values.
     *
     * Newline codepoints (`\r` and `\n`) will be transformed to spaces when
     * parsing.
     */
    public open fun http1AllowObsoleteMultilineHeadersInResponses(value: Boolean): ClientBuilder {
        this.config.http1AllowObsoleteMultilineHeadersInResponses = value
        return this
    }

    /**
     * Sets whether invalid header lines should be silently ignored in HTTP/1 responses.
     */
    public open fun http1IgnoreInvalidHeadersInResponses(value: Boolean): ClientBuilder {
        this.config.http1IgnoreInvalidHeadersInResponses = value
        return this
    }

    /**
     * Set whether HTTP/1 connections will accept spaces between header
     * names and the colon that follow them in responses.
     *
     * Newline codepoints (`\r` and `\n`) will be transformed to spaces when
     * parsing.
     */
    public open fun http1AllowSpacesAfterHeaderNameInResponses(value: Boolean): ClientBuilder {
        this.config.http1AllowSpacesAfterHeaderNameInResponses = value
        return this
    }

    /**
     * Only use HTTP/1.
     */
    public open fun http1Only(): ClientBuilder {
        this.config.httpVersionPref = HttpVersionPref.Http1
        return this
    }

    /**
     * Allow HTTP/0.9 responses
     */
    public open fun http09Responses(): ClientBuilder {
        this.config.http09Responses = true
        return this
    }

    /**
     * Only use HTTP/2.
     */
    public open fun http2PriorKnowledge(): ClientBuilder {
        this.config.httpVersionPref = HttpVersionPref.Http2
        return this
    }

    /**
     * Only use HTTP/3.
     */
    public open fun http3PriorKnowledge(): ClientBuilder {
        this.config.httpVersionPref = HttpVersionPref.Http3
        return this
    }

    /**
     * Sets the `SETTINGS_INITIAL_WINDOW_SIZE` option for HTTP2 stream-level flow control.
     *
     * Default is currently 65,535 but may change internally to optimize for common uses.
     */
    public open fun http2InitialStreamWindowSize(sz: Any): ClientBuilder {
        this.config.http2InitialStreamWindowSize = sz.into()
        return this
    }

    /**
     * Sets the max connection-level flow control for HTTP2
     *
     * Default is currently 65,535 but may change internally to optimize for common uses.
     */
    public open fun http2InitialConnectionWindowSize(sz: Any): ClientBuilder {
        this.config.http2InitialConnectionWindowSize = sz.into()
        return this
    }

    /**
     * Sets whether to use an adaptive flow control.
     *
     * Enabling this will override the limits set in `http2InitialStreamWindowSize` and
     * `http2InitialConnectionWindowSize`.
     */
    public open fun http2AdaptiveWindow(enabled: Boolean): ClientBuilder {
        this.config.http2AdaptiveWindow = enabled
        return this
    }

    /**
     * Sets the maximum frame size to use for HTTP2.
     *
     * Default is currently 16,384 but may change internally to optimize for common uses.
     */
    public open fun http2MaxFrameSize(sz: Any): ClientBuilder {
        this.config.http2MaxFrameSize = sz.into()
        return this
    }

    /**
     * Sets the maximum size of received header frames for HTTP2.
     *
     * Default is currently 16KB, but can change.
     */
    public open fun http2MaxHeaderListSize(maxHeaderSizeBytes: UInt): ClientBuilder {
        this.config.http2MaxHeaderListSize = maxHeaderSizeBytes
        return this
    }

    /**
     * Sets an interval for HTTP2 Ping frames should be sent to keep a connection alive.
     *
     * Pass `None` to disable HTTP2 keep-alive.
     * Default is currently disabled.
     */
    public open fun http2KeepAliveInterval(interval: Any): ClientBuilder {
        this.config.http2KeepAliveInterval = interval.into()
        return this
    }

    /**
     * Sets a timeout for receiving an acknowledgement of the keep-alive ping.
     *
     * If the ping is not acknowledged within the timeout, the connection will be closed.
     * Does nothing if `http2KeepAliveInterval` is disabled.
     * Default is currently disabled.
     */
    public open fun http2KeepAliveTimeout(timeout: Duration): ClientBuilder {
        this.config.http2KeepAliveTimeout = timeout
        return this
    }

    /**
     * Sets whether HTTP2 keep-alive should apply while the connection is idle.
     *
     * If disabled, keep-alive pings are only sent while there are open request/responses streams.
     * If enabled, pings are also sent when no streams are active.
     * Does nothing if `http2KeepAliveInterval` is disabled.
     * Default is `false`.
     */
    public open fun http2KeepAliveWhileIdle(enabled: Boolean): ClientBuilder {
        this.config.http2KeepAliveWhileIdle = enabled
        return this
    }

    // TCP options

    /**
     * Set whether sockets have `TCP_NODELAY` enabled.
     *
     * Default is `true`.
     */
    public open fun tcpNodelay(enabled: Boolean): ClientBuilder {
        this.config.nodelay = enabled
        return this
    }

    /**
     * Bind to a local IP Address.
     *
     * # Example
     *
     * ```kotlin
     * import std.net.IpAddr
     *
     * val localAddr = IpAddr.from(listOf(12, 4, 1, 8))
     * val client = Client.builder().localAddress(localAddr).build().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun localAddress(addr: IpAddr?): ClientBuilder {
        this.config.localAddress = addr
        return this
    }

    /**
     * Bind connections only on the specified network interface.
     *
     * This option is only available on the following operating systems:
     *
     * - Android
     * - Fuchsia
     * - Linux,
     * - macOS and macOS-like systems (iOS, tvOS, watchOS and visionOS)
     * - Solaris and illumos
     *
     * On Android, Linux, and Fuchsia, this uses the
     * [`SoBindtodevice`][man-7-socket] socket option. On macOS and macOS-like
     * systems, Solaris, and illumos, this instead uses the [`IP_BOUND_IF` and
     * `IPV6_BOUND_IF`][man-7p-ip] socket options (as appropriate).
     *
     * Note that connections will fail if the provided interface name is not a
     * network interface that currently exists when a connection is established.
     *
     * # Example
     *
     * ```kotlin
     * val iface = "lo"
     * val client = Client.builder().iface(iface).build().getOrElse { return Result.failure(it) }
     * ```
     *
     * [man-7-socket]: https://man7.org/linux/man-pages/man7/socket.7.html
     * [man-7p-ip]: https://docs.oracle.com/cd/E86824_01/html/E54777/ip-7p.html
     */
    public open fun iface(iface: String): ClientBuilder {
        this.config.iface = iface.toString()
        return this
    }

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied duration.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepalive(value: Duration?): ClientBuilder {
        this.config.tcpKeepalive = value
        return this
    }

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied interval.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepaliveInterval(value: Duration?): ClientBuilder {
        this.config.tcpKeepaliveInterval = value
        return this
    }

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied retry count.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepaliveRetries(retries: UInt?): ClientBuilder {
        this.config.tcpKeepaliveRetries = retries
        return this
    }

    /**
     * Set that all sockets have `TCP_USER_TIMEOUT` set with the supplied duration.
     *
     * This option controls how long transmitted data may remain unacknowledged before
     * the connection is force-closed.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpUserTimeout(value: Duration?): ClientBuilder {
        this.config.tcpUserTimeout = value
        return this
    }

    // Alt Transports

    /**
     * Set that all connections will use this Unix socket.
     *
     * If a request URI uses the `https` scheme, TLS will still be used over
     * the Unix socket.
     *
     * # Note
     *
     * This option is not compatible with any of the TCP or Proxy options.
     * Setting this will ignore all those options previously set.
     *
     * Likewise, DNS resolution will not be done on the domain name.
     */
    public open fun unixSocket(path: UnixSocketProvider): ClientBuilder {
        this.config.unixSocket = path.reqwestUdsPath(Internal).into()
        return this
    }

    /**
     * Set that all connections will use this Windows named pipe.
     *
     * If a request URI uses the `https` scheme, TLS will still be used over
     * the Windows named pipe.
     *
     * # Note
     *
     * This option is not compatible with any of the TCP or Proxy options.
     * Setting this will ignore all those options previously set.
     *
     * Likewise, DNS resolution will not be done on the domain name.
     */
    public open fun windowsNamedPipe(pipe: WindowsNamedPipeProvider): ClientBuilder {
        this.config.windowsNamedPipe = pipe.reqwestWindowsNamedPipePath(io.github.kotlinmania.reqwest.connect.windowsnamedpipe.Internal).into()
        return this
    }

    // TLS options

    /**
     * Add a custom root certificate.
     *
     * This can be used to connect to a server that has a self-signed
     * certificate for example.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun addRootCertificate(cert: Certificate): ClientBuilder {
        this.config.rootCerts.add(cert)
        return this
    }

    /**
     * Add a certificate revocation list.
     *
     * # Optional
     *
     * This requires the `rustls - tls(- ...)` Cargo feature enabled.
     */
    public open fun addCrl(crl: CertificateRevocationList): ClientBuilder {
        this.config.crls.add(crl)
        return this
    }

    /**
     * Add multiple certificate revocation lists.
     *
     * # Optional
     *
     * This requires the `rustls - tls(- ...)` Cargo feature enabled.
     */
    public open fun addCrls(crls: Any): ClientBuilder {
        this.config.crls.extend(crls)
        return this
    }

    /**
     * Controls the use of built-in/preloaded certificates during certificate validation.
     *
     * Defaults to `true` -- built-in system certs will be used.
     *
     * # Bulk Option
     *
     * If this value is `true`, _all_ enabled system certs configured with Cargo
     * features will be loaded.
     *
     * You can set this to `false`, and enable only a specific source with
     * individual methods. Do that will prevent other sources from being loaded
     * even if their feature Cargo feature is enabled.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun tlsBuiltInRootCerts(tlsBuiltInRootCerts: Boolean): ClientBuilder {
        this.config.tlsBuiltInRootCerts = tlsBuiltInRootCerts
        run {
            this.config.tlsBuiltInCertsWebpki = tlsBuiltInRootCerts
        }
        run {
            this.config.tlsBuiltInCertsNative = tlsBuiltInRootCerts
        }
        return this
    }

    /**
     * Sets whether to load webpki root certs with rustls.
     *
     * If the feature is enabled, this value is `true` by default.
     */
    public open fun tlsBuiltInWebpkiCerts(enabled: Boolean): ClientBuilder {
        this.config.tlsBuiltInCertsWebpki = enabled
        return this
    }

    /**
     * Sets whether to load native root certs with rustls.
     *
     * If the feature is enabled, this value is `true` by default.
     */
    public open fun tlsBuiltInNativeCerts(enabled: Boolean): ClientBuilder {
        this.config.tlsBuiltInCertsNative = enabled
        return this
    }

    /**
     * Sets the identity to be used for client certificate authentication.
     *
     * # Optional
     *
     * This requires the optional `native - tls` or `rustls - tls(- ...)` feature to be
     * enabled.
     */
    public open fun identity(identity: Identity): ClientBuilder {
        this.config.identity = identity
        return this
    }

    /**
     * Controls the use of hostname verification.
     *
     * Defaults to `false`.
     *
     * # Warning
     *
     * You should think very carefully before you use this method. If
     * hostname verification is not used, any valid certificate for any
     * site will be trusted for use from any other. This introduces a
     * significant vulnerability to man-in-the-middle attacks.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun dangerAcceptInvalidHostnames(acceptInvalidHostname: Boolean): ClientBuilder {
        this.config.hostnameVerification = !acceptInvalidHostname
        return this
    }

    /**
     * Controls the use of certificate validation.
     *
     * Defaults to `false`.
     *
     * # Warning
     *
     * You should think very carefully before using this method. If
     * invalid certificates are trusted, *any* certificate for *any* site
     * will be trusted for use. This includes expired certificates. This
     * introduces significant vulnerabilities, and should only be used
     * as a last resort.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun dangerAcceptInvalidCerts(acceptInvalidCerts: Boolean): ClientBuilder {
        this.config.certsVerification = !acceptInvalidCerts
        return this
    }

    /**
     * Controls the use of TLS server name indication.
     *
     * Defaults to `true`.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun tlsSni(tlsSni: Boolean): ClientBuilder {
        this.config.tlsSni = tlsSni
        return this
    }

    /**
     * Set the minimum required TLS version for connections.
     *
     * By default, the TLS backend's own default is used.
     *
     * # Errors
     *
     * A value of `tls.Version.TLS_1_3` will cause an error with the
     * `native - tls`/`default - tls` backend. This does not mean the version
     * isn't supported, just that it can't be set as a minimum due to
     * technical limitations.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun minTlsVersion(version: Version): ClientBuilder {
        this.config.minTlsVersion = version
        return this
    }

    /**
     * Set the maximum allowed TLS version for connections.
     *
     * By default, there's no maximum.
     *
     * # Errors
     *
     * A value of `tls.Version.TLS_1_3` will cause an error with the
     * `native - tls`/`default - tls` backend. This does not mean the version
     * isn't supported, just that it can't be set as a maximum due to
     * technical limitations.
     *
     * Cannot set a maximum outside the protocol versions supported by
     * `rustls` with the `rustls - tls` backend.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun maxTlsVersion(version: Version): ClientBuilder {
        this.config.maxTlsVersion = version
        return this
    }

    /**
     * Force using the native TLS backend.
     *
     * Since multiple TLS backends can be optionally enabled, this option will
     * force the `native - tls` backend to be used for this `Client`.
     *
     * # Optional
     *
     * This requires the optional `native - tls` feature to be enabled.
     */
    public open fun useNativeTls(): ClientBuilder {
        this.config.tls = TlsBackend.Default
        return this
    }

    /**
     * Force using the Rustls TLS backend.
     *
     * Since multiple TLS backends can be optionally enabled, this option will
     * force the `rustls` backend to be used for this `Client`.
     *
     * # Optional
     *
     * This requires the optional `rustls - tls(- ...)` feature to be enabled.
     */
    public open fun useRustlsTls(): ClientBuilder {
        this.config.tls = TlsBackend.Rustls
        return this
    }

    /**
     * Use a preconfigured TLS backend.
     *
     * If the passed `Any` argument is not a TLS backend that reqwest
     * understands, the `ClientBuilder` will error when calling `build`.
     *
     * # Advanced
     *
     * This is an advanced option, and can be somewhat brittle. Usage requires
     * keeping the preconfigured TLS argument version in sync with reqwest,
     * since version mismatches will result in an "unknown" TLS backend.
     *
     * If possible, it's preferable to use the methods on `ClientBuilder`
     * to configure reqwest's TLS.
     *
     * # Optional
     *
     * This requires one of the optional features `native - tls` or
     * `rustls - tls(- ...)` to be enabled.
     */
    public open fun usePreconfiguredTls(tls: Any): ClientBuilder {
        val tls1 = tls
        when (val matchVal = (RustAny.from(tls1)).downcastMut<TlsConnector?>()) {
            null -> {}
            else -> {
                val conn = matchVal
                val tls2 = (conn.take() ?: error("is definitely Some"))
                val tls3 = TlsBackend.BuiltNativeTls(tls2)
                this.config.tls = tls3
                return this
            }
        }
        when (val matchVal1 = (RustAny.from(tls1)).downcastMut<ClientConfig?>()) {
            null -> {}
            else -> {
                val conn1 = matchVal1
                val tls4 = (conn1.take() ?: error("is definitely Some"))
                val tls5 = TlsBackend.BuiltRustls(tls4)
                this.config.tls = tls5
                return this
            }
        }
        // Otherwise, we don't recognize the TLS backend!
        this.config.tls = TlsBackend.UnknownPreconfigured
        return this
    }

    /**
     * Add TLS information as `TlsInfo` extension to responses.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun tlsInfo(tlsInfo: Boolean): ClientBuilder {
        this.config.tlsInfo = tlsInfo
        return this
    }

    /**
     * Restrict the Client to be used with HTTPS only requests.
     *
     * Defaults to false.
     */
    public open fun httpsOnly(enabled: Boolean): ClientBuilder {
        this.config.httpsOnly = enabled
        return this
    }

    public open fun trustDns(enable: Boolean): ClientBuilder {
        this.config.hickoryDns = enable
        return this
    }

    /**
     * Enables the [hickory-dns](hickoryResolver) async resolver instead of a default threadpool
     * using `getaddrinfo`.
     *
     * If the `hickory - dns` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `hickory - dns` feature to be enabled
     *
     * # Warning
     *
     * The hickory resolver does not work exactly the same, or on all the platforms
     * that the default resolver does
     */
    public open fun hickoryDns(enable: Boolean): ClientBuilder {
        this.config.hickoryDns = enable
        return this
    }

    public open fun noTrustDns(): ClientBuilder = this.noHickoryDns()

    /**
     * Disables the hickory-dns async resolver.
     *
     * This method exists even if the optional `hickory - dns` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use the hickory-dns async resolver
     * even if another dependency were to enable the optional `hickory - dns` feature.
     */
    public open fun noHickoryDns(): ClientBuilder = this.hickoryDns(false)

    /**
     * Override DNS resolution for specific domains to a particular IP address.
     *
     * Set the port to `0` to use the conventional port for the given scheme (e.g. 80 for http).
     * Ports in the URL itself will always be used instead of the port in the overridden addr.
     */
    public open fun resolve(domain: String, addr: SocketAddr): ClientBuilder = this.resolveToAddrs(domain, listOf(addr))

    /**
     * Override DNS resolution for specific domains to particular IP addresses.
     *
     * Set the port to `0` to use the conventional port for the given scheme (e.g. 80 for http).
     * Ports in the URL itself will always be used instead of the port in the overridden addr.
     */
    public open fun resolveToAddrs(domain: String, addrs: List<SocketAddr>): ClientBuilder {
        this.config.dnsOverrides.put(domain.toAsciiLowercase(), addrs.toMutableList())
        return this
    }

    /**
     * Override the DNS resolver implementation.
     *
     * Pass an `Arc` wrapping a type implementing `Resolve`.
     * Overrides for specific names passed to `resolve` and `resolveToAddrs` will
     * still be applied on top of this resolver.
     */
    public open fun <Addrs, Error, Future, R : Resolve<Addrs, Error, Future>> dnsResolver(resolver: R): ClientBuilder {
        this.config.dnsResolver = ((resolver as Any?) as Resolve<Addrs, Error, Future>)
        return this
    }

    /**
     * Override the DNS resolver implementation.
     *
     * Overrides for specific names passed to `resolve` and `resolveToAddrs` will
     * still be applied on top of this resolver.
     *
     * This method will replace `dnsResolver` in the next breaking change.
     */
    public open fun <R> dnsResolver2(resolver: R): ClientBuilder where R : IntoResolve {
        this.config.dnsResolver = resolver.intoResolve()
        return this
    }

    /**
     * Whether to send data on the first flight ("early data") in TLS 1.3 handshakes
     * for HTTP/3 connections.
     *
     * The default is false.
     */
    public open fun tlsEarlyData(enabled: Boolean): ClientBuilder {
        this.config.tlsEnableEarlyData = enabled
        return this
    }

    /**
     * Maximum duration of inactivity to accept before timing out the QUIC connection.
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     */
    public open fun http3MaxIdleTimeout(value: Duration): ClientBuilder {
        this.config.quicMaxIdleTimeout = value
        return this
    }

    /**
     * Maximum number of bytes the peer may transmit without acknowledgement on any one stream
     * before becoming blocked.
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     *
     * # Panics
     *
     * Panics if the value is over 2^62.
     */
    public open fun http3StreamReceiveWindow(value: ULong): ClientBuilder {
        this.config.quicStreamReceiveWindow = value.tryInto().unwrap()
        return this
    }

    /**
     * Maximum number of bytes the peer may transmit across all streams of a connection before
     * becoming blocked.
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     *
     * # Panics
     *
     * Panics if the value is over 2^62.
     */
    public open fun http3ConnReceiveWindow(value: ULong): ClientBuilder {
        this.config.quicReceiveWindow = value.tryInto().unwrap()
        return this
    }

    /**
     * Maximum number of bytes to transmit to a peer without acknowledgment
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     */
    public open fun http3SendWindow(value: ULong): ClientBuilder {
        this.config.quicSendWindow = value
        return this
    }

    /**
     * Override the default congestion control algorithm to use [BBR]
     *
     * The current default congestion control algorithm is [CUBIC]. This method overrides the
     * default.
     *
     * [BBR]: https://datatracker.ietf.org/doc/html/draft-ietf-ccwg-bbr
     * [CUBIC]: https://datatracker.ietf.org/doc/html/rfc8312
     */
    public open fun http3CongestionBbr(): ClientBuilder {
        this.config.quicCongestionBbr = true
        return this
    }

    /**
     * Set the maximum HTTP/3 header size this client is willing to accept.
     *
     * See [header size constraints] section of the specification for details.
     *
     * [header size constraints]: https://www.rfc-editor.org/rfc/rfc9114.html#name-header-size-constraints
     *
     * Please see docs in [Builder] in [h3].
     *
     * [Builder]: https://docs.rs/h3/latest/h3/client/struct.Builder.html#method.maxFieldSectionSize
     */
    public open fun http3MaxFieldSectionSize(value: ULong): ClientBuilder {
        this.config.h3MaxFieldSectionSize = RustResult.Ok<ULong, kotlin.Nothing>(value).unwrap()
        return this
    }

    /**
     * Enable whether to send HTTP/3 protocol grease on the connections.
     *
     * HTTP/3 uses the concept of "grease"
     *
     * to prevent potential interoperability issues in the future.
     * In HTTP/3, the concept of grease is used to ensure that the protocol can evolve
     * and accommodate future changes without breaking existing implementations.
     *
     * Please see docs in [Builder] in [h3].
     *
     * [Builder]: https://docs.rs/h3/latest/h3/client/struct.Builder.html#method.sendGrease
     */
    public open fun http3SendGrease(enabled: Boolean): ClientBuilder {
        this.config.h3SendGrease = enabled
        return this
    }

    /**
     * Adds a new Tower [`Layer`](https://docs.rs/tower/latest/tower/trait.Layer.html) to the
     * base connector [`Service`](https://docs.rs/tower/latest/tower/trait.Service.html) which
     * is responsible for connection establishment.
     *
     * Each subsequent invocation of this function will wrap previous layers.
     *
     * If configured, the `connectTimeout` will be the outermost layer.
     *
     * Example usage:
     * ```kotlin
     * import std.time.Duration
     *
     * val client = Client.builder().connectTimeout(Duration.fromMillis(200)).connectorLayer(TimeoutLayer.new(Duration.fromMillis(50))).connectorLayer(ConcurrencyLimitLayer.new(2)).build().unwrap()
     * ```
     */
    public open fun <L> connectorLayer(layer: L): ClientBuilder where L : Layer<BoxedConnectorService> {
        val layer1 = BoxCloneSyncServiceLayer.new(layer)
        this.config.connectorLayers.add(layer1)
        return this
    }

    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "ClientBuilder")
        this.config.fmtFields(builder)
        builder.finish()
    }

    public companion object {
        public fun default(): ClientBuilder = ClientBuilder.new()

        /**
         * Constructs a new `ClientBuilder`.
         *
         * This is the same as `Client.builder()`.
         */
        public fun new(): ClientBuilder {
            var headers: HeaderMap<HeaderValue> = HeaderMap.withCapacity(2)
            headers.insert(ACCEPT, HeaderValue.fromStatic("*/*"))
            return ClientBuilder(config = Config(error = null, accepts = Accepts.default(), headers = headers, hostnameVerification = true, certsVerification = true, tlsSni = true, connectTimeout = null, connectionVerbose = false, poolIdleTimeout = Duration.fromSecs(90), poolMaxIdlePerHost = Int.MAX_VALUE, tcpKeepalive = Duration.fromSecs(15), tcpKeepaliveInterval = Duration.fromSecs(15), tcpKeepaliveRetries = 3, tcpUserTimeout = Duration.fromSecs(30), proxies = mutableListOf(), autoSysProxy = true, redirectPolicy = Policy.default(), retryPolicy = Builder.default(), referer = true, readTimeout = null, timeout = null, rootCerts = mutableListOf(), tlsBuiltInRootCerts = true, tlsBuiltInCertsWebpki = true, tlsBuiltInCertsNative = true, identity = null, crls = mutableListOf(), minTlsVersion = null, maxTlsVersion = null, tlsInfo = false, tls = TlsBackend.default(), connectorLayers = mutableListOf(), httpVersionPref = HttpVersionPref.All, http09Responses = false, http1TitleCaseHeaders = false, http1AllowObsoleteMultilineHeadersInResponses = false, http1IgnoreInvalidHeadersInResponses = false, http1AllowSpacesAfterHeaderNameInResponses = false, http2InitialStreamWindowSize = null, http2InitialConnectionWindowSize = null, http2AdaptiveWindow = false, http2MaxFrameSize = null, http2MaxHeaderListSize = null, http2KeepAliveInterval = null, http2KeepAliveTimeout = null, http2KeepAliveWhileIdle = false, localAddress = null, iface = null, nodelay = true, hickoryDns = false, cookieStore = null, httpsOnly = false, dnsOverrides = mutableMapOf(), tlsEnableEarlyData = false, quicMaxIdleTimeout = null, quicStreamReceiveWindow = null, quicReceiveWindow = null, quicSendWindow = null, quicCongestionBbr = false, h3MaxFieldSectionSize = null, h3SendGrease = null, dnsResolver = null, unixSocket = null, windowsNamedPipe = null))
        }
    }
}

public sealed class HttpVersionPref {
    public data object Http1 : HttpVersionPref()
    public data object Http2 : HttpVersionPref()
    public data object Http3 : HttpVersionPref()
    public data object All : HttpVersionPref()

    private fun kmDiscriminant(): Int =
        when (this) {
        Http1 -> 0
        Http2 -> 1
        Http3 -> 2
        All -> 3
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

public open class Accepts(
    public var gzip: Boolean,
    public var brotli: Boolean,
    public var zstd: Boolean,
    public var deflate: Boolean,
) {
    public open fun clone(): Accepts = Accepts(gzip, brotli, zstd, deflate)

    public companion object {
        public fun default(): Accepts = Accepts(gzip = true, brotli = true, zstd = true, deflate = true)
    }
}

public open class HyperService internal constructor(
    hyperCtorArg: HyperClient,
) : Service<Request<Body>> {
    public var hyper: HyperClient = hyperCtorArg
        internal set

    public open fun clone(): HyperService = HyperService(hyper)

    public open fun pollReady(cx: Context): Poll<RustResult<Unit, io.github.kotlinmania.reqwest.error.Error>> = this.hyper.pollReady(cx).mapErr(request)

    public open fun call(req: Request<Body>): Pin<Future<RustResult<Response<Incoming>, io.github.kotlinmania.reqwest.error.Error>>> {
        val clone = this.hyper.clone()
        val inner = replace(this.hyper, clone)
        return Box.pin(inner.call(req).mapErr(request))
    }

    public companion object {
        public operator fun invoke(
            hyper: HyperClient,
        ): HyperService = HyperService(
            hyperCtorArg = hyper,
        )
    }
}

public open class Config(
    // NOTE: When adding a new field, update `fmt.Debug for ClientBuilder`
    public var accepts: Accepts,
    public var headers: HeaderMap,
    public var hostnameVerification: Boolean,
    public var certsVerification: Boolean,
    public var tlsSni: Boolean,
    public var connectTimeout: Duration?,
    public var connectionVerbose: Boolean,
    public var poolIdleTimeout: Duration?,
    public var poolMaxIdlePerHost: Int,
    public var tcpKeepalive: Duration?,
    public var tcpKeepaliveInterval: Duration?,
    public var tcpKeepaliveRetries: UInt?,
    public var tcpUserTimeout: Duration?,
    public var identity: Identity?,
    public var proxies: List<ProxyMatcher>,
    public var autoSysProxy: Boolean,
    public var redirectPolicy: Policy,
    public var retryPolicy: Builder,
    public var referer: Boolean,
    public var readTimeout: Duration?,
    public var timeout: Duration?,
    public var rootCerts: List<Certificate>,
    public var tlsBuiltInRootCerts: Boolean,
    public var tlsBuiltInCertsWebpki: Boolean,
    public var tlsBuiltInCertsNative: Boolean,
    public var crls: List<CertificateRevocationList>,
    public var minTlsVersion: Version?,
    public var maxTlsVersion: Version?,
    public var tlsInfo: Boolean,
    public var tls: TlsBackend,
    public var connectorLayers: List<BoxedConnectorLayer>,
    public var httpVersionPref: HttpVersionPref,
    public var http09Responses: Boolean,
    public var http1TitleCaseHeaders: Boolean,
    public var http1AllowObsoleteMultilineHeadersInResponses: Boolean,
    public var http1IgnoreInvalidHeadersInResponses: Boolean,
    public var http1AllowSpacesAfterHeaderNameInResponses: Boolean,
    public var http2InitialStreamWindowSize: UInt?,
    public var http2InitialConnectionWindowSize: UInt?,
    public var http2AdaptiveWindow: Boolean,
    public var http2MaxFrameSize: UInt?,
    public var http2MaxHeaderListSize: UInt?,
    public var http2KeepAliveInterval: Duration?,
    public var http2KeepAliveTimeout: Duration?,
    public var http2KeepAliveWhileIdle: Boolean,
    public var localAddress: IpAddr?,
    public var iface: String?,
    public var nodelay: Boolean,
    public var cookieStore: CookieStore?,
    public var hickoryDns: Boolean,
    public var error: io.github.kotlinmania.reqwest.error.Error?,
    public var httpsOnly: Boolean,
    public var tlsEnableEarlyData: Boolean,
    public var quicMaxIdleTimeout: Duration?,
    public var quicStreamReceiveWindow: VarInt?,
    public var quicReceiveWindow: VarInt?,
    public var quicSendWindow: ULong?,
    public var quicCongestionBbr: Boolean,
    public var h3MaxFieldSectionSize: ULong?,
    public var h3SendGrease: Boolean?,
    public var dnsOverrides: MutableMap<String, List<SocketAddr>>,
    public var dnsResolver: Resolve?,
    public var unixSocket: Path?,
    public var windowsNamedPipe: OsStr?,
) {
    public open fun fmtFields(f: DebugStruct) {
        // Instead of deriving Debug, only print fields when their output
        // would provide relevant or interesting data.
        when (val matchVal = this.cookieStore) {
            null -> {}
            else -> {
                f.field("cookie_store", true)
            }
        }
        f.field("accepts", this.accepts)
        if (!this.proxies.isEmpty()) {
            f.field("proxies", this.proxies)
        }
        if (!this.redirectPolicy.isDefault()) {
            f.field("redirect_policy", this.redirectPolicy)
        }
        if (this.referer) {
            f.field("referer", true)
        }
        f.field("default_headers", this.headers)
        if (this.http1TitleCaseHeaders) {
            f.field("http1_title_case_headers", true)
        }
        if (this.http1AllowObsoleteMultilineHeadersInResponses) {
            f.field("http1_allow_obsolete_multiline_headers_in_responses", true)
        }
        if (this.http1IgnoreInvalidHeadersInResponses) {
            f.field("http1_ignore_invalid_headers_in_responses", true)
        }
        if (this.http1AllowSpacesAfterHeaderNameInResponses) {
            f.field("http1_allow_spaces_after_header_name_in_responses", true)
        }
        if (when (this.httpVersionPref) {
            HttpVersionPref.Http1 -> true
            else -> false
        }) {
            f.field("http1_only", true)
        }
        if (when (this.httpVersionPref) {
            HttpVersionPref.Http2 -> true
            else -> false
        }) {
            f.field("http2_prior_knowledge", true)
        }
        when (val matchVal1 = this.connectTimeout) {
            null -> {}
            else -> {
                val d = matchVal1
                f.field("connect_timeout", d)
            }
        }
        when (val matchVal2 = this.timeout) {
            null -> {}
            else -> {
                val d1 = matchVal2
                f.field("timeout", d1)
            }
        }
        when (val matchVal3 = this.localAddress) {
            null -> {}
            else -> {
                val v = matchVal3
                f.field("local_address", v)
            }
        }
        when (val matchVal4 = this.iface) {
            null -> {}
            else -> {
                val v1 = matchVal4
                f.field("interface", v1)
            }
        }
        if (this.nodelay) {
            f.field("tcp_nodelay", true)
        }
        if (!this.hostnameVerification) {
            f.field("danger_accept_invalid_hostnames", true)
        }
        run {
            if (!this.certsVerification) {
                f.field("danger_accept_invalid_certs", true)
            }
            when (val matchVal5 = this.minTlsVersion) {
                null -> {}
                else -> {
                    val minTlsVersion = matchVal5
                    f.field("min_tls_version", minTlsVersion)
                }
            }
            when (val matchVal6 = this.maxTlsVersion) {
                null -> {}
                else -> {
                    val maxTlsVersion = matchVal6
                    f.field("max_tls_version", maxTlsVersion)
                }
            }
            f.field("tls_sni", this.tlsSni)
            f.field("tls_info", this.tlsInfo)
        }
        run {
            f.field("tls_backend", this.tls)
        }
        if (!this.dnsOverrides.isEmpty()) {
            f.field("dns_overrides", this.dnsOverrides)
        }
        if (this.tlsEnableEarlyData) {
            f.field("tls_enable_early_data", true)
        }
        when (val matchVal7 = this.unixSocket) {
            null -> {}
            else -> {
                val p = matchVal7
                f.field("unix_socket", p)
            }
        }
    }

    public companion object
}

public typealias HyperClient = Client<Connector, Body>

public typealias MaybeCookieService<T> = T

public typealias MaybeDecompression<T> = T

public typealias LayeredService<T> = MaybeDecompression<FollowRedirect<MaybeCookieService<Retry<io.github.kotlinmania.reqwest.retry.Policy, T>>, TowerRedirectPolicy>>

public typealias LayeredFuture<T> = Future

public open class ClientRef internal constructor(
    public var accepts: Accepts,
    public var cookieStore: CookieStore?,
    public var headers: HeaderMap,
    hyperCtorArg: LayeredService<HyperService>,
    h3ClientCtorArg: LayeredService<H3Client>?,
    public var referer: Boolean,
    totalTimeoutCtorArg: RequestConfig<TotalTimeout>,
    public var readTimeout: Duration?,
    public var proxies: List<ProxyMatcher>,
    public var proxiesMaybeHttpAuth: Boolean,
    public var proxiesMaybeHttpCustomHeaders: Boolean,
    public var httpsOnly: Boolean,
    public var redirectPolicyDesc: String?,
) {
    public var hyper: LayeredService<HyperService> = hyperCtorArg
        internal set

    public var h3Client: LayeredService<H3Client>? = h3ClientCtorArg
        internal set

    public var totalTimeout: RequestConfig<TotalTimeout> = totalTimeoutCtorArg
        internal set

    public open fun fmtFields(f: DebugStruct) {
        // Instead of deriving Debug, only print fields when their output
        // would provide relevant or interesting data.
        when (val matchVal = this.cookieStore) {
            null -> {}
            else -> {
                f.field("cookie_store", true)
            }
        }
        f.field("accepts", this.accepts)
        if (!this.proxies.isEmpty()) {
            f.field("proxies", this.proxies)
        }
        when (val matchVal1 = this.redirectPolicyDesc) {
            null -> {}
            else -> {
                val s = matchVal1
                f.field("redirect_policy", s)
            }
        }
        if (this.referer) {
            f.field("referer", true)
        }
        f.field("default_headers", this.headers)
        this.totalTimeout.fmtAsField(f)
        when (val matchVal2 = this.readTimeout) {
            null -> {}
            else -> {
                val d = matchVal2
                f.field("read_timeout", d)
            }
        }
    }

    public companion object {
        public operator fun invoke(
            accepts: Accepts,
            cookieStore: CookieStore?,
            headers: HeaderMap,
            hyper: LayeredService<HyperService>,
            h3Client: LayeredService<H3Client>?,
            referer: Boolean,
            totalTimeout: RequestConfig<TotalTimeout>,
            readTimeout: Duration?,
            proxies: List<ProxyMatcher>,
            proxiesMaybeHttpAuth: Boolean,
            proxiesMaybeHttpCustomHeaders: Boolean,
            httpsOnly: Boolean,
            redirectPolicyDesc: String?,
        ): ClientRef = ClientRef(
            accepts = accepts,
            cookieStore = cookieStore,
            headers = headers,
            hyperCtorArg = hyper,
            h3ClientCtorArg = h3Client,
            referer = referer,
            totalTimeoutCtorArg = totalTimeout,
            readTimeout = readTimeout,
            proxies = proxies,
            proxiesMaybeHttpAuth = proxiesMaybeHttpAuth,
            proxiesMaybeHttpCustomHeaders = proxiesMaybeHttpCustomHeaders,
            httpsOnly = httpsOnly,
            redirectPolicyDesc = redirectPolicyDesc,
        )
    }
}

public sealed class PendingInner {
    public class Request internal constructor(valueCtorArg: Pin<PendingRequest>) : PendingInner() {
        public var value: Pin<PendingRequest> = valueCtorArg
            internal set

        public operator fun component1(): Pin<PendingRequest> = this.value

        public fun copy(value: Pin<PendingRequest> = this.value): Request = Request(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Request) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Pin<PendingRequest>,
            ): Request = Request(
                valueCtorArg = value,
            )
        }
    }
    public data class Error(public var value: io.github.kotlinmania.reqwest.error.Error?) : PendingInner()
}

public sealed class ResponseFuture {
    public class Default internal constructor(valueCtorArg: LayeredFuture<HyperService>) : ResponseFuture() {
        public var value: LayeredFuture<HyperService> = valueCtorArg
            internal set

        public operator fun component1(): LayeredFuture<HyperService> = this.value

        public fun copy(value: LayeredFuture<HyperService> = this.value): Default = Default(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Default) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: LayeredFuture<HyperService>,
            ): Default = Default(
                valueCtorArg = value,
            )
        }
    }
    public class H3 internal constructor(valueCtorArg: LayeredFuture<H3Client>) : ResponseFuture() {
        public var value: LayeredFuture<H3Client> = valueCtorArg
            internal set

        public operator fun component1(): LayeredFuture<H3Client> = this.value

        public fun copy(value: LayeredFuture<H3Client> = this.value): H3 = H3(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is H3) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: LayeredFuture<H3Client>,
            ): H3 = H3(
                valueCtorArg = value,
            )
        }
    }
}

public fun PendingRequest.inFlight(): Pin<ResponseFuture> = this.project().inFlight

public fun PendingRequest.totalTimeout(): Pin<Pin<Sleep>?> = this.project().totalTimeout

public fun PendingRequest.readTimeout(): Pin<Pin<Sleep>?> = this.project().readTimeoutFut

public fun Pending.Companion.newErr(err: io.github.kotlinmania.reqwest.error.Error): Pending = Pending(inner = PendingInner.Error(err))

public fun Pending.inner(): Pin<PendingInner> = this.project().inner

public fun Pending.poll(cx: Context): Poll<RustResult<Response, io.github.kotlinmania.reqwest.error.Error>> {
    val inner = this.inner()
    return when (val matchVal = inner.getMut()) {
        is PendingInner.Request -> {
            val (req) = matchVal
            Pin.new(req).poll(cx)
        }
        is PendingInner.Error -> {
            val (err) = matchVal
            Poll.Ready(RustResult.Err((err.also { err = null } ?: error("Pending error polled more than once"))))
        }
    }
}

public fun PendingRequest.poll(cx: Context): Poll<RustResult<Response, io.github.kotlinmania.reqwest.error.Error>> {
    when (val matchVal = this.asMut().totalTimeout().asMut().asPinMut()) {
        null -> {}
        else -> {
            val delay = matchVal
            when (val matchVal1 = delay.poll(cx)) {
                is Poll.Ready<*> -> {
                    return Poll.Ready(RustResult.Err(request(TimedOut).withUrl(this.url.clone())))
                }
                else -> {}
            }
        }
    }
    when (val matchVal2 = this.asMut().readTimeout().asMut().asPinMut()) {
        null -> {}
        else -> {
            val delay1 = matchVal2
            when (val matchVal3 = delay1.poll(cx)) {
                is Poll.Ready<*> -> {
                    return Poll.Ready(RustResult.Err(request(TimedOut).withUrl(this.url.clone())))
                }
                else -> {}
            }
        }
    }
    val res2 =
        when (val matchVal4 = this.asMut().inFlight().getMut()) {
            is ResponseFuture.Default -> {
                val (r) = matchVal4
                run {
                    val matchVal5 = ready(Pin.new(r).poll(cx))
                    when (matchVal5) { is RustResult.Ok<*, *> -> {
                        val res = matchVal5.okValue()
                        res.map(boxed)
                    }; is RustResult.Err<*, *> -> {
                        val e = matchVal5.errValue()
                        return Poll.Ready(RustResult.Err(e.ifNoUrl({ this.url.clone() })))
                    } }
                }
            }
            is ResponseFuture.H3 -> {
                val (r1) = matchVal4
                run {
                    val matchVal6 = ready(Pin.new(r1).poll(cx))
                    when (matchVal6) { is RustResult.Ok<*, *> -> {
                        val res1 = matchVal6.okValue()
                        res1.map(boxed)
                    }; is RustResult.Err<*, *> -> {
                        val e1 = matchVal6.errValue()
                        return Poll.Ready(RustResult.Err(request(e1).withUrl(this.url.clone())))
                    } }
                }
            }
        }
    when (val matchVal7 = res2.extensions().get<RequestUri>()) {
        null -> {}
        else -> {
            val url = matchVal7
            this.url = run {
                val matchVal8 = Url.parse(url.first.toString())
                when (matchVal8) { is RustResult.Ok<*, *> -> {
                    val url1 = matchVal8.okValue()
                    url1
                }; is RustResult.Err<*, *> -> {
                    val e2 = matchVal8.errValue()
                    return Poll.Ready(RustResult.Err(decode(e2)))
                } }
            }
        }
    }
    val res3 = Response.new(res2, this.url.clone(), this.totalTimeout.take(), this.readTimeout)
    return Poll.Ready(RustResult.Ok(res3))
}

public fun Pending.fmt(f: StringBuilder) {
    when (val matchVal = this.inner) {
        is PendingInner.Request -> {
            val (req) = matchVal
            DebugStruct(f, "Pending").field("method", req.method).field("url", req.url).finish()
        }
        is PendingInner.Error -> {
            val (err) = matchVal
            DebugStruct(f, "Pending").field("error", err).finish()
        }
    }
}
