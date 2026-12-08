// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect

import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.connect.nativetlsconn.NativeTlsConn
import io.github.kotlinmania.reqwest.connect.rustlstlsconn.RustlsTlsConn
import io.github.kotlinmania.reqwest.connect.sealed.Conn
import io.github.kotlinmania.reqwest.connect.sealed.Unnameable
import io.github.kotlinmania.reqwest.connect.socks.DnsResolve
import io.github.kotlinmania.reqwest.connect.socks.connect
import io.github.kotlinmania.reqwest.connect.verbose.OFF
import io.github.kotlinmania.reqwest.connect.verbose.Wrapper
import io.github.kotlinmania.reqwest.dns.resolve.DynResolver
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.TimedOut
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.castToInternalError
import io.github.kotlinmania.reqwest.proxy.Intercepted
import io.github.kotlinmania.reqwest.tls.TlsInfo
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.reqwest.proxy.Matcher as ProxyMatcher
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public typealias HttpConnector = HttpConnector<DynResolver>

public sealed class Connector : Service<Uri> {
    // base service, with or without an embedded timeout
    public data class Simple(public var value: ConnectorService) : Connector()
    // at least one custom layer along with maybe an outer timeout layer
    // from `builder.connectTimeout()`
    public class WithLayers internal constructor(valueCtorArg: BoxCloneSyncService<Unnameable, Conn, BoxError>) : Connector() {
        public var value: BoxCloneSyncService<Unnameable, Conn, BoxError> = valueCtorArg
            internal set

        public operator fun component1(): BoxCloneSyncService<Unnameable, Conn, BoxError> = this.value

        public fun copy(value: BoxCloneSyncService<Unnameable, Conn, BoxError> = this.value): WithLayers = WithLayers(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is WithLayers) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: BoxCloneSyncService<Unnameable, Conn, BoxError>,
            ): WithLayers = WithLayers(
                valueCtorArg = value,
            )
        }
    }

    public open fun pollReady(cx: Context): Poll<Result<Unit, BoxError>> =
        when (this) {
            is Connector.Simple -> {
                val (service) = this as Connector.Simple
                service.pollReady(cx)
            }
            is Connector.WithLayers -> {
                val (service1) = this as Connector.WithLayers
                service1.pollReady(cx)
            }
        }

    public open fun call(dst: Uri): Connecting =
        when (this) {
            is Connector.Simple -> {
                val (service) = this as Connector.Simple
                service.call(dst)
            }
            is Connector.WithLayers -> {
                val (service1) = this as Connector.WithLayers
                service1.call(Unnameable(dst))
            }
        }
}

public typealias BoxedConnectorService = BoxCloneSyncService<Unnameable, Conn, BoxError>

public typealias BoxedConnectorLayer = BoxCloneSyncServiceLayer<BoxedConnectorService, Unnameable, Conn, BoxError>

public open class ConnectorBuilder(
    public var inner: Inner,
    public var proxies: List<ProxyMatcher>,
    public var verbose: Wrapper,
    public var timeout: Duration?,
    public var nodelay: Boolean,
    public var tlsInfo: Boolean,
    public var userAgent: HeaderValue?,
    public var resolver: DynResolver?,
    public var unixSocket: Path?,
    public var windowsNamedPipe: OsStr?,
) {
    public open fun build(layers: List<BoxedConnectorLayer>): Connector {
        // construct the inner tower service
        val baseService = ConnectorService(inner = this.inner, proxies = this.proxies, verbose = this.verbose, nodelay = this.nodelay, tlsInfo = this.tlsInfo, userAgent = this.userAgent, simpleTimeout = null, resolver = (this.resolver ?: DynResolver.gai()), unixSocket = this.unixSocket, windowsNamedPipe = this.windowsNamedPipe)
        if (baseService.unixSocket != null && !baseService.proxies.isEmpty()) {
            baseService.proxies = emptyList()
            trace("unix_socket() set, proxies are ignored")
        }
        if (baseService.windowsNamedPipe != null && !baseService.proxies.isEmpty()) {
            baseService.proxies = emptyList()
            trace("windows_named_pipe() set, proxies are ignored")
        }
        if (layers.isEmpty()) {
            // we have no user-provided layers, only use concrete types
            baseService.simpleTimeout = this.timeout
            return Connector.Simple(baseService)
        }
        // otherwise we have user provided layers
        // so we need type erasure all the way through
        // as well as mapping the unnameable type of the layers back to Uri for the inner service
        val unnameableService = ServiceBuilder.new().layer(MapRequestLayer.new({ request: Unnameable -> request.first })).service(baseService)
        var service = BoxCloneSyncService.new(unnameableService)
        for (layer in layers) {
            service = ServiceBuilder.new().layer(layer).service(service)
        }
        // now we handle the concrete stuff - any `connectTimeout`,
        // plus a final mapErr layer we can use to cast default tower layer
        // errors to internal errors
        return when (val matchVal = this.timeout) {
            null -> {
                // no timeout, but still map err
                // no named timeout layer but we still map errors since
                // we might have user-provided timeout layer
                val service1 = ServiceBuilder.new().service(service)
                val service2 = ServiceBuilder.new().mapErr({ error: BoxError -> castToInternalError(error) }).service(service1)
                val service3 = BoxCloneSyncService.new(service2)
                Connector.WithLayers(service3)
            }
            else -> {
                val timeout = matchVal
                val service4 = ServiceBuilder.new().layer(TimeoutLayer.new(timeout)).service(service)
                val service5 = ServiceBuilder.new().mapErr({ error: BoxError -> castToInternalError(error) }).service(service4)
                val service6 = BoxCloneSyncService.new(service5)
                Connector.WithLayers(service6)
            }
        }
    }

    public open fun setTimeout(timeout: Duration?) {
        this.timeout = timeout
    }

    public open fun setVerbose(enabled: Boolean) {
        this.verbose.value = enabled
    }

    public open fun setKeepalive(dur: Duration?) {
        when (val matchVal = this.inner) {
            is Inner.DefaultTls -> {
                val (http, _) = matchVal
                http.setKeepalive(dur)
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal.http
                http1.setKeepalive(dur)
            }
            is Inner.Http -> {
                val (http2) = matchVal
                http2.setKeepalive(dur)
            }
        }
    }

    public open fun setKeepaliveInterval(dur: Duration?) {
        when (val matchVal = this.inner) {
            is Inner.DefaultTls -> {
                val (http, _) = matchVal
                http.setKeepaliveInterval(dur)
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal.http
                http1.setKeepaliveInterval(dur)
            }
            is Inner.Http -> {
                val (http2) = matchVal
                http2.setKeepaliveInterval(dur)
            }
        }
    }

    public open fun setKeepaliveRetries(retries: UInt?) {
        when (val matchVal = this.inner) {
            is Inner.DefaultTls -> {
                val (http, _) = matchVal
                http.setKeepaliveRetries(retries)
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal.http
                http1.setKeepaliveRetries(retries)
            }
            is Inner.Http -> {
                val (http2) = matchVal
                http2.setKeepaliveRetries(retries)
            }
        }
    }

    public open fun setSocksResolver(resolver: DynResolver) {
        this.resolver = resolver
    }

    public open fun setTcpUserTimeout(dur: Duration?) {
        when (val matchVal = this.inner) {
            is Inner.DefaultTls -> {
                val (http, _) = matchVal
                http.setTcpUserTimeout(dur)
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal.http
                http1.setTcpUserTimeout(dur)
            }
            is Inner.Http -> {
                val (http2) = matchVal
                http2.setTcpUserTimeout(dur)
            }
        }
    }

    public open fun setUnixSocket(path: Path?) {
        this.unixSocket = path
    }

    public open fun setWindowsNamedPipe(pipe: OsStr?) {
        this.windowsNamedPipe = pipe
    }

    public companion object {
        public fun new(http: HttpConnector, proxies: List<ProxyMatcher>, localAddr: IpAddr?, iface: String?, nodelay: Boolean): ConnectorBuilder {
            http.setLocalAddress(localAddr)
            if (iface != null) {
                val iface1 = iface
                http.setInterface(iface1.toOwned())
            }
            http.setNodelay(nodelay)
            return ConnectorBuilder(inner = Inner.Http(http), proxies = proxies, verbose = OFF, timeout = null, resolver = null, unixSocket = null, windowsNamedPipe = null)
        }

        public fun newDefaultTls(http: HttpConnector, tls: TlsConnectorBuilder, proxies: List<ProxyMatcher>, userAgent: HeaderValue?, localAddr: IpAddr?, iface: String?, nodelay: Boolean, tlsInfo: Boolean): Result<ConnectorBuilder> {
            val tls1 = when (val tryResult = tls.build().mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
            return RustResult.Ok(ConnectorBuilder.fromBuiltDefaultTls(http, tls1, proxies, userAgent, localAddr, iface, nodelay, tlsInfo))
        }

        public fun fromBuiltDefaultTls(http: HttpConnector, tls: TlsConnector, proxies: List<ProxyMatcher>, userAgent: HeaderValue?, localAddr: IpAddr?, iface: String?, nodelay: Boolean, tlsInfo: Boolean): ConnectorBuilder {
            http.setLocalAddress(localAddr)
            if (iface != null) {
                val iface1 = iface
                http.setInterface(iface1)
            }
            http.setNodelay(nodelay)
            http.enforceHttp(false)
            return ConnectorBuilder(inner = Inner.DefaultTls(http, tls), proxies = proxies, verbose = OFF, nodelay = nodelay, tlsInfo = tlsInfo, userAgent = userAgent, timeout = null, resolver = null, unixSocket = null, windowsNamedPipe = null)
        }

        public fun newRustlsTls(http: HttpConnector, tls: ClientConfig, proxies: List<ProxyMatcher>, userAgent: HeaderValue?, localAddr: IpAddr?, iface: String?, nodelay: Boolean, tlsInfo: Boolean): ConnectorBuilder {
            http.setLocalAddress(localAddr)
            if (iface != null) {
                val iface1 = iface
                http.setInterface(iface1.toOwned())
            }
            http.setNodelay(nodelay)
            http.enforceHttp(false)
            val (tls2, tlsProxy1) =
                if (proxies.isEmpty()) {
                    val tls1 = tls
                    Pair(tls1.clone(), tls1)
                } else {
                    val tlsProxy = tls.clone()
                    tlsProxy.alpnProtocols.clear()
                    Pair(tls, tlsProxy)
                }
            return ConnectorBuilder(inner = Inner.RustlsTls(http = http, tls = tls2, tlsProxy = tlsProxy1), proxies = proxies, verbose = OFF, nodelay = nodelay, tlsInfo = tlsInfo, userAgent = userAgent, timeout = null, resolver = null, unixSocket = null, windowsNamedPipe = null)
        }
    }
}

public open class ConnectorService(
    public var inner: Inner,
    public var proxies: List<ProxyMatcher>,
    public var verbose: Wrapper,
    /**
     * When there is a single timeout layer and no other layers,
     * we embed it directly inside our base Service.call().
     * This lets us avoid an extra `Holder.pin` indirection layer
     * since `tokio.time.Timeout` is `Unpin`
     */
    public var simpleTimeout: Duration?,
    public var nodelay: Boolean,
    public var tlsInfo: Boolean,
    public var userAgent: HeaderValue?,
    public var resolver: DynResolver,
    /**
     * If set, this always takes priority over TCP.
     */
    public var unixSocket: Path?,
    public var windowsNamedPipe: OsStr?,
) : Service<Uri> {
    public open fun clone(): ConnectorService = ConnectorService(inner, proxies, verbose, simpleTimeout, nodelay, tlsInfo, userAgent, resolver, unixSocket, windowsNamedPipe)

    public open fun connectSocks(dst: Uri, proxy: Intercepted): RustResult<Conn, BoxError> {
        val dns =
            when (val matchVal = proxy.uri().schemeStr()) {
                "socks4" -> DnsResolve.Local
                "socks5" -> DnsResolve.Local
                "socks4a" -> DnsResolve.Proxy
                "socks5h" -> DnsResolve.Proxy
                else -> {
                    error("connect_socks is only called for socks proxies")
                }
            }
        when (val matchVal1 = this.inner) {
            is Inner.DefaultTls -> {
                val (http, tls) = matchVal1
                if (dst.scheme() == Scheme.HTTPS) {
                    val host = when (val tryResult = dst.host().okOr("no host in url")) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }.toString()
                    val conn = when (val tryResult = connect(proxy, dst, dns, this.resolver, http)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val conn1 = TokioIo.new(conn)
                    val conn2 = TokioIo.new(conn1)
                    val tlsConnector = TlsConnector.from(tls.clone())
                    val io = when (val tryResult = tlsConnector.connect(host, conn2)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val io1 = TokioIo.new(io)
                    return RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(NativeTlsConn(inner = io1)), isProxy = false, tlsInfo = this.tlsInfo))
                }
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal1.http
                val tls1 = matchVal1.tls
                if (dst.scheme() == Scheme.HTTPS) {
                    val tls2 = tls1.clone()
                    val host1 = when (val tryResult = dst.host().okOr("no host in url")) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }.toString()
                    val conn3 = when (val tryResult = connect(proxy, dst, dns, this.resolver, http1)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val conn4 = TokioIo.new(conn3)
                    val conn5 = TokioIo.new(conn4)
                    val serverName = when (val tryResult = ServerName.tryFrom(host1.toOwned()).mapErr({ "Invalid Server Name" })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val io2 = when (val tryResult = RustlsConnector.from(tls2).connect(serverName, conn5)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val io3 = TokioIo.new(io2)
                    return RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(RustlsTlsConn(inner = io3)), isProxy = false, tlsInfo = false))
                }
            }
            is Inner.Http -> {
                val (http2) = matchVal1
                val conn6 = when (val tryResult = connect(proxy, dst, dns, this.resolver, http2)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                return RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(TokioIo.new(conn6)), isProxy = false, tlsInfo = false))
            }
        }
        val resolver = this.resolver
        val http3 = this.inner.getHttpConnector()
        return connect(proxy, dst, dns, resolver, http3).map({ tcp -> Conn(inner = this.verbose.wrap(TokioIo.new(tcp)), isProxy = false, tlsInfo = false) }).mapErr(Into::into)
    }

    public open fun connectWithMaybeProxy(dst: Uri, isProxy: Boolean): RustResult<Conn, BoxError> {
        return when (val matchVal = this.inner) {
            is Inner.Http -> {
                val (http) = matchVal
                val io = when (val tryResult = http.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io), isProxy = isProxy, tlsInfo = false))
            }
            is Inner.DefaultTls -> {
                val (http1, tls) = matchVal
                var http2 = http1.clone()
                // Disable Nagle's algorithm for TLS handshake
                //
                // https://www.openssl.org/docs/man1.1.1/man3/SslConnect.html#NOTES
                if (!this.nodelay && (dst.scheme() == Scheme.HTTPS)) {
                    http2.setNodelay(true)
                }
                val tlsConnector = TlsConnector.from(tls.clone())
                var http3 = HttpsConnector.from(Pair(http2, tlsConnector))
                val io1 = when (val tryResult = http3.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                if (io1 is MaybeHttpsStream.Https) {
                    val (stream) = io1
                    if (!this.nodelay) {
                        when (val tryResult = stream.inner().getRef().getRef().getRef().inner().inner().setNodelay(false)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    }
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(NativeTlsConn(inner = stream)), isProxy = isProxy, tlsInfo = this.tlsInfo))
                } else {
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io1), isProxy = isProxy, tlsInfo = false))
                }
            }
            is Inner.RustlsTls -> {
                val http4 = matchVal.http
                val tls1 = matchVal.tls
                var http5 = http4.clone()
                // Disable Nagle's algorithm for TLS handshake
                //
                // https://www.openssl.org/docs/man1.1.1/man3/SslConnect.html#NOTES
                if (!this.nodelay && (dst.scheme() == Scheme.HTTPS)) {
                    http5.setNodelay(true)
                }
                var http6 = HttpsConnector.from(Pair(http5, tls1.clone()))
                val io2 = when (val tryResult = http6.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                if (io2 is MaybeHttpsStream.Https) {
                    val (stream1) = io2
                    if (!this.nodelay) {
                        val (io3, _) = stream1.inner().getRef()
                        when (val tryResult = io3.inner().inner().setNodelay(false)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    }
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(RustlsTlsConn(inner = stream1)), isProxy = isProxy, tlsInfo = this.tlsInfo))
                } else {
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io2), isProxy = isProxy, tlsInfo = false))
                }
            }
        }
    }

    /**
     * Connect over a local transport: Unix Domain Socket (on Unix) or Windows Named Pipe (on Windows).
     */
    public open fun connectLocalTransport(dst: Uri): RustResult<Conn, BoxError> {
        val svc = run {
            val path = (this.unixSocket ?: error("connect local must have socket path")).clone()
            serviceFn(closure@{
                val fut = UnixStream.connect(path.clone())
                run {
                    val io = when (val tryResult = fut) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return@closure RustResult.Err(tryResult.errValue()) }
                    RustResult.Ok<Any?, Error>(TokioIo.new(io))
                }
            })
        }
        val svc1 = run {
            val pipe = (this.windowsNamedPipe ?: error("connect local must have pipe path")).clone()
            serviceFn({
                val pipe1 = pipe.clone()
                ClientOptions.new().open(pipe1).map(TokioIo::new)
            })
        }
        val isProxy = false
        return when (val matchVal = this.inner) {
            is Inner.Http -> {
                val svc2 = svc1
                val io = when (val tryResult = svc2.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io), isProxy = isProxy, tlsInfo = false))
            }
            is Inner.DefaultTls -> {
                val (_, tls) = matchVal
                val tlsConnector = TlsConnector.from(tls.clone())
                var http = HttpsConnector.from(Pair(svc1, tlsConnector))
                val io1 = when (val tryResult = http.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                if (io1 is MaybeHttpsStream.Https) {
                    val (stream) = io1
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(NativeTlsConn(inner = stream)), isProxy = isProxy, tlsInfo = this.tlsInfo))
                } else {
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io1), isProxy = isProxy, tlsInfo = false))
                }
            }
            is Inner.RustlsTls -> {
                val tls1 = matchVal.tls
                var http1 = HttpsConnector.from(Pair(svc1, tls1.clone()))
                val io2 = when (val tryResult = http1.call(dst)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                if (io2 is MaybeHttpsStream.Https) {
                    val (stream1) = io2
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(RustlsTlsConn(inner = stream1)), isProxy = isProxy, tlsInfo = this.tlsInfo))
                } else {
                    RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(io2), isProxy = isProxy, tlsInfo = false))
                }
            }
        }
    }

    public open fun connectViaProxy(dst: Uri, proxy: Intercepted): RustResult<Conn, BoxError> {
        debug("proxy({proxy:?}) intercepts '{dst:?}'")
        when (when (val tryResult = proxy.uri().schemeStr().okOr("proxy scheme expected")) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }) {
            "socks4", "socks4a", "socks5", "socks5h" -> {
                return this.connectSocks(dst, proxy)
            }
            else -> Unit
        }
        val proxyDst = proxy.uri().clone()
        val auth = proxy.basicAuth().cloned()
        val misc = proxy.customHeaders().clone()
        when (val matchVal = this.inner) {
            is Inner.DefaultTls -> {
                val (http, tls) = matchVal
                if (dst.scheme() == Scheme.HTTPS) {
                    trace("tunneling HTTPS over proxy")
                    val tlsConnector = TlsConnector.from(tls.clone())
                    val inner = HttpsConnector.from(Pair(http.clone(), tlsConnector.clone()))
                    // Note: we could cache constructing this
                    var tunnel = Client.proxy.Tunnel.new(proxyDst, inner)
                    if (auth != null) {
                        val auth1 = auth
                        tunnel = tunnel.withAuth(auth1)
                    }
                    when (val matchVal1 = this.userAgent) {
                        null -> {}
                        else -> {
                            val ua = matchVal1
                            val headers = HeaderMap.new()
                            headers.insert(USER_AGENT, ua)
                            tunnel = tunnel.withHeaders(headers)
                        }
                    }
                    // Note that custom headers may override the user agent header.
                    if (misc != null) {
                        val customHeaders = misc
                        tunnel = tunnel.withHeaders(customHeaders.clone())
                    }
                    // We don't wrap this again in an HttpsConnector since that uses Maybe,
                    // and we know this is definitely HTTPS.
                    val tunneled = when (val tryResult = tunnel.call(dst.clone())) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val tlsConnector1 = TlsConnector.from(tls.clone())
                    val io = when (val tryResult = tlsConnector1.connect(when (val tryResult = dst.host().okOr("no host in url")) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }, TokioIo.new(tunneled))) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    return RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(NativeTlsConn(inner = TokioIo.new(io))), isProxy = false, tlsInfo = false))
                }
            }
            is Inner.RustlsTls -> {
                val http1 = matchVal.http
                val tls1 = matchVal.tls
                val tlsProxy = matchVal.tlsProxy
                if (dst.scheme() == Scheme.HTTPS) {
                    trace("tunneling HTTPS over proxy")
                    val http2 = http1.clone()
                    val inner1 = HttpsConnector.from(Pair(http2, tlsProxy.clone()))
                    // Note: we could cache constructing this
                    var tunnel1 = Client.proxy.Tunnel.new(proxyDst, inner1)
                    if (auth != null) {
                        val auth2 = auth
                        tunnel1 = tunnel1.withAuth(auth2)
                    }
                    if (misc != null) {
                        val customHeaders1 = misc
                        tunnel1 = tunnel1.withHeaders(customHeaders1.clone())
                    }
                    when (val matchVal2 = this.userAgent) {
                        null -> {}
                        else -> {
                            val ua1 = matchVal2
                            val headers1 = HeaderMap.new()
                            headers1.insert(USER_AGENT, ua1)
                            tunnel1 = tunnel1.withHeaders(headers1)
                        }
                    }
                    // We don't wrap this again in an HttpsConnector since that uses Maybe,
                    // and we know this is definitely HTTPS.
                    val tunneled1 = when (val tryResult = tunnel1.call(dst.clone())) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val host = when (val tryResult = dst.host().okOr("no host in url")) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }.toString()
                    val serverName = when (val tryResult = ServerName.tryFrom(host.toOwned()).mapErr({ "Invalid Server Name" })) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    val io1 = when (val tryResult = RustlsConnector.from(tls1.clone()).connect(serverName, TokioIo.new(tunneled1))) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Conn, BoxError>(tryResult.errValue()) }
                    return RustResult.Ok<Conn, BoxError>(Conn(inner = this.verbose.wrap(RustlsTlsConn(inner = TokioIo.new(io1))), isProxy = false, tlsInfo = false))
                }
            }
            is Inner.Http -> Unit
        }
        return this.connectWithMaybeProxy(proxyDst, true)
    }

    public open fun shouldUseLocalTransport(): Boolean {
        return this.unixSocket != null
        return this.windowsNamedPipe != null
    }

    public open fun pollReady(cx: Context): Poll<RustResult<Unit, BoxError>> = Poll.Ready(RustResult.Ok(Unit))

    public open fun call(dst: Uri): Connecting {
        debug("starting new connection: {dst:?}")
        val timeout = this.simpleTimeout
        // Local transports (UDS, Windows Named Pipes) skip proxies
        if (this.shouldUseLocalTransport()) {
            return Box.pin(withTimeout(this.clone().connectLocalTransport(dst), timeout))
        }
        for (prox in this.proxies.iter()) {
            when (val matchVal = prox.intercept(dst)) {
                null -> {}
                else -> {
                    val intercepted = matchVal
                    return Box.pin(withTimeout(this.clone().connectViaProxy(dst, intercepted), timeout))
                }
            }
        }
        return Box.pin(withTimeout(this.clone().connectWithMaybeProxy(dst, false), timeout))
    }

    public companion object
}

public sealed class Inner {
    public class Http internal constructor(valueCtorArg: HttpConnector) : Inner() {
        public var value: HttpConnector = valueCtorArg
            internal set

        public operator fun component1(): HttpConnector = this.value

        public fun copy(value: HttpConnector = this.value): Http = Http(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Http) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: HttpConnector,
            ): Http = Http(
                valueCtorArg = value,
            )
        }
    }
    public class DefaultTls internal constructor(field0CtorArg: HttpConnector, public var field1: TlsConnector) : Inner() {
        public var field0: HttpConnector = field0CtorArg
            internal set

        public operator fun component1(): HttpConnector = this.field0

        public operator fun component2(): TlsConnector = this.field1

        public fun copy(field0: HttpConnector = this.field0, field1: TlsConnector = this.field1): DefaultTls = DefaultTls(field0CtorArg = field0, field1 = field1)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DefaultTls) return false
            if (this.field0 != other.field0) return false
            if (this.field1 != other.field1) return false
            return true
        }

        override fun hashCode(): Int {
            var result = this.field0.hashCode()
            result = 31 * result + this.field1.hashCode()
            return result
        }

        public companion object {
            public operator fun invoke(
                field0: HttpConnector,
                field1: TlsConnector,
            ): DefaultTls = DefaultTls(
                field0CtorArg = field0,
                field1 = field1,
            )
        }
    }
    public class RustlsTls internal constructor(httpCtorArg: HttpConnector, public var tls: ClientConfig, public var tlsProxy: ClientConfig) : Inner() {
        public var http: HttpConnector = httpCtorArg
            internal set

        public operator fun component1(): HttpConnector = this.http

        public operator fun component2(): ClientConfig = this.tls

        public operator fun component3(): ClientConfig = this.tlsProxy

        public fun copy(http: HttpConnector = this.http, tls: ClientConfig = this.tls, tlsProxy: ClientConfig = this.tlsProxy): RustlsTls = RustlsTls(httpCtorArg = http, tls = tls, tlsProxy = tlsProxy)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RustlsTls) return false
            if (this.http != other.http) return false
            if (this.tls != other.tls) return false
            if (this.tlsProxy != other.tlsProxy) return false
            return true
        }

        override fun hashCode(): Int {
            var result = this.http.hashCode()
            result = 31 * result + this.tls.hashCode()
            result = 31 * result + this.tlsProxy.hashCode()
            return result
        }

        public companion object {
            public operator fun invoke(
                http: HttpConnector,
                tls: ClientConfig,
                tlsProxy: ClientConfig,
            ): RustlsTls = RustlsTls(
                httpCtorArg = http,
                tls = tls,
                tlsProxy = tlsProxy,
            )
        }
    }

    public open fun getHttpConnector(): HttpConnector =
        when (this) {
            is Inner.DefaultTls -> {
                val (http, _) = this as Inner.DefaultTls
                http
            }
            is Inner.RustlsTls -> {
                val http1 = (this as Inner.RustlsTls).http
                http1
            }
            is Inner.Http -> {
                val (http2) = this as Inner.Http
                http2
            }
        }
}

public fun <T, F> withTimeout(f: F, timeout: Duration?): RustResult<T, BoxError> where F : Future<RustResult<T, BoxError>> =
    if (timeout != null) {
        val to = timeout
        run {
            val matchVal = timeout(to, f)
            when {
                matchVal is RustResult.Err<*, *> -> RustResult.Err<T, BoxError>(((TimedOut as Any?) as BoxError))
                matchVal is RustResult.Ok<*, *> && matchVal.okValue() is RustResult.Ok<*, *> -> {
                    val okValueVal = matchVal.okValue()
                    val tryRes = okValueVal.okValue()
                    RustResult.Ok<T, BoxError>(tryRes)
                }
                else -> {
                    val okValueVal1 = matchVal.okValue()
                    val e = okValueVal1.errValue()
                    RustResult.Err<T, BoxError>(e)
                }
            }
        }
    } else {
        f
    }

public interface TlsInfoFactory {
    public fun tlsInfo(): TlsInfo?
}

public fun <T : TlsInfoFactory> TokioIo<T>.tlsInfo(): TlsInfo? = this.inner().tlsInfo()

// ===== TcpStream =====
public fun TcpStream.tlsInfo(): TlsInfo? = null

public fun TlsStream<TokioIo<TokioIo<TcpStream>>>.tlsInfo(): TlsInfo? {
    val peerCertificate = this.getRef().peerCertificate().ok()?.let({ c -> c.toDer().ok() })
    return TlsInfo(peerCertificate = peerCertificate)
}

public fun MaybeHttpsStream<TokioIo<TcpStream>>.tlsInfo(): TlsInfo? =
    when (this) {
        is MaybeHttpsStream.Https -> {
            val (tls) = this as MaybeHttpsStream.Https
            tls.tlsInfo()
        }
        is MaybeHttpsStream.Http -> null
    }

// ===== UnixStream =====
public fun UnixStream.tlsInfo(): TlsInfo? = null

// ===== NamedPipe =====
public fun NamedPipeClient.tlsInfo(): TlsInfo? = null

public interface AsyncConn<T> : Read<T>, Write<T>, Connection

public interface AsyncConnWithInfo<T> : AsyncConn<T>, TlsInfoFactory

public typealias BoxConn = AsyncConnWithInfo<*>

public typealias Connecting = Pin<Future<RustResult<Conn, BoxError>>>
