// port-lint: source blocking/client.rs
package io.github.kotlinmania.reqwest.blocking.client

import io.github.kotlinmania.reqwest.HeaderMap
import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.blocking.request.Request
import io.github.kotlinmania.reqwest.blocking.request.RequestBuilder
import io.github.kotlinmania.reqwest.blocking.response.Response
import io.github.kotlinmania.reqwest.blocking.wait.Waited
import io.github.kotlinmania.reqwest.blocking.wait.timeout
import io.github.kotlinmania.reqwest.connect.BoxedConnectorService
import io.github.kotlinmania.reqwest.connect.uds.UnixSocketProvider
import io.github.kotlinmania.reqwest.cookie.CookieStore
import io.github.kotlinmania.reqwest.dns.resolve.Resolve
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.request
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.reqwest.intourl.intoUrl
import io.github.kotlinmania.reqwest.proxy.Proxy
import io.github.kotlinmania.reqwest.redirect.Policy
import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.reqwest.tls.Certificate
import io.github.kotlinmania.reqwest.tls.CertificateRevocationList
import io.github.kotlinmania.reqwest.tls.Identity
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.std.thread.current.currentId
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A `Client` to make Requests with.
 *
 * The Client has various configuration values to tweak, but the defaults
 * are set to what is usually the most commonly desired value. To configure a
 * `Client`, use `Client.builder()`.
 *
 * The `Client` holds a connection pool internally, so it is advised that
 * you create one and **reuse** it.
 *
 * # Examples
 *
 * ```kotlin
 * import reqwest.blocking.Client
 *
 * val client = Client.new()
 * val resp = client.get("http://httpbin.org/").send().getOrElse { return Result.failure(it) }
 * ```
 */
public open class Client(
    public var inner: ClientHandle,
) {
    public open fun clone(): Client = Client(inner)

    /**
     * Convenience method to make a `GET` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> get(url: U): RequestBuilder = this.request(Method.GET, url)

    /**
     * Convenience method to make a `POST` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> post(url: U): RequestBuilder = this.request(Method.POST, url)

    /**
     * Convenience method to make a `PUT` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> put(url: U): RequestBuilder = this.request(Method.PUT, url)

    /**
     * Convenience method to make a `PATCH` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> patch(url: U): RequestBuilder = this.request(Method.PATCH, url)

    /**
     * Convenience method to make a `DELETE` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> delete(url: U): RequestBuilder = this.request(Method.DELETE, url)

    /**
     * Convenience method to make a `HEAD` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> head(url: U): RequestBuilder = this.request(Method.HEAD, url)

    /**
     * Start building a `Request` with the `Method` and `Url`.
     *
     * Returns a `RequestBuilder`, which will allow setting headers and
     * request body before sending.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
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
     * or redirect limit was exhausted.
     */
    public open fun execute(request: Request): Result<io.github.kotlinmania.reqwest.blocking.response.Response> = this.inner.executeRequest(request)

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Client").finish()
    }

    public companion object {
        public fun default(): Client = Client.new()

        /**
         * Constructs a new `Client`.
         *
         * # Panic
         *
         * This method panics if TLS backend cannot be initialized, or the resolver
         * cannot load the system configuration.
         *
         * Use `Client.builder()` if you wish to handle the failure as an `Error`
         * instead of panicking.
         *
         * This method also panics if called from within an async runtime. See docs
         * on [`reqwest.blocking`][blocking] for details.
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
 * A `ClientBuilder` can be used to create a `Client` with  custom configuration.
 *
 * # Example
 *
 * ```kotlin
 * import std.time.Duration
 *
 * val client = Client.builder().timeout(Duration.fromSecs(10)).build().getOrElse { return Result.failure(it) }
 * ```
 */
public open class ClientBuilder(
    public var inner: io.github.kotlinmania.reqwest.asyncimpl.client.ClientBuilder,
    public var timeout: Timeout,
) {
    /**
     * Returns a `Client` that uses this `ClientBuilder` configuration.
     *
     * # Errors
     *
     * This method fails if TLS backend cannot be initialized, or the resolver
     * cannot load the system configuration.
     *
     * # Panics
     *
     * This method panics if called from within an async runtime. See docs on
     * [`reqwest.blocking`][blocking] for details.
     */
    public open fun build(): Result<Client> = ClientHandle.new(this).map({ handle -> Client(inner = handle) })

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
    public open fun <V> userAgent(value: V): ClientBuilder = this.withInner({ inner -> inner.userAgent(value) })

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
     * headers.insert(header.AUTHORIZATION, header.HeaderValue.fromStatic("secret"))
     * // Consider marking security-sensitive headers with `setSensitive`.
     * var authValue = header.HeaderValue.fromStatic("secret")
     * authValue.setSensitive(true)
     * headers.insert(header.AUTHORIZATION, authValue)
     * // get a client builder
     * val client = Client.builder().defaultHeaders(headers).build().getOrElse { return Result.failure(it) }
     * val res = client.get("https://www.rust-lang.org").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun defaultHeaders(headers: HeaderMap): ClientBuilder = this.withInner({ inner -> inner.defaultHeaders(headers) })

    /**
     * Enable a persistent cookie store for the client.
     *
     * Cookies received in responses will be preserved and included in
     * additional requests.
     *
     * By default, no cookie store is used.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun cookieStore(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.cookieStore(enable) })

    /**
     * Set the persistent cookie store for the client.
     *
     * Cookies received in responses will be passed to this store, and
     * additional requests will query this store for cookies.
     *
     * By default, no cookie store is used.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun <C : CookieStore> cookieProvider(cookieStore: C): ClientBuilder = this.withInner({ inner -> inner.cookieProvider(cookieStore) })

    /**
     * Enable auto gzip decompression by checking the `Content - Encoding` response header.
     *
     * If auto gzip decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `gzip`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if it's headers contain a `Content - Encoding` value that
     *   equals to `gzip`, both values `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `gzip` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `gzip` feature to be enabled
     */
    public open fun gzip(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.gzip(enable) })

    /**
     * Enable auto brotli decompression by checking the `Content - Encoding` response header.
     *
     * If auto brotli decompression is turned on:
     *
     * - When sending a request and if the request's headers do not already contain
     *   an `Accept - Encoding` **and** `Range` values, the `Accept - Encoding` header is set to `br`.
     *   The request body is **not** automatically compressed.
     * - When receiving a response, if it's headers contain a `Content - Encoding` value that
     *   equals to `br`, both values `Content - Encoding` and `Content - Length` are removed from the
     *   headers' set. The response body is automatically decompressed.
     *
     * If the `brotli` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `brotli` feature to be enabled
     */
    public open fun brotli(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.brotli(enable) })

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
    public open fun zstd(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.zstd(enable) })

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
    public open fun deflate(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.deflate(enable) })

    /**
     * Disable auto response body gzip decompression.
     *
     * This method exists even if the optional `gzip` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use gzip decompression
     * even if another dependency were to enable the optional `gzip` feature.
     */
    public open fun noGzip(): ClientBuilder = this.withInner({ inner -> inner.noGzip() })

    /**
     * Disable auto response body brotli decompression.
     *
     * This method exists even if the optional `brotli` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use brotli decompression
     * even if another dependency were to enable the optional `brotli` feature.
     */
    public open fun noBrotli(): ClientBuilder = this.withInner({ inner -> inner.noBrotli() })

    /**
     * Disable auto response body zstd decompression.
     *
     * This method exists even if the optional `zstd` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use zstd decompression
     * even if another dependency were to enable the optional `zstd` feature.
     */
    public open fun noZstd(): ClientBuilder = this.withInner({ inner -> inner.noZstd() })

    /**
     * Disable auto response body deflate decompression.
     *
     * This method exists even if the optional `deflate` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use deflate decompression
     * even if another dependency were to enable the optional `deflate` feature.
     */
    public open fun noDeflate(): ClientBuilder = this.withInner({ inner -> inner.noDeflate() })

    // Redirect options

    /**
     * Set a `redirect.Policy` for this client.
     *
     * Default will follow redirects up to a maximum of 10.
     */
    public open fun redirect(policy: Policy): ClientBuilder = this.withInner({ inner -> inner.redirect(policy) })

    /**
     * Set a request retry policy.
     *
     * Default behavior is to retry protocol NACKs.
     */
    public open fun retry(policy: Builder): ClientBuilder = this.withInner({ inner -> inner.retry(policy) })

    /**
     * Enable or disable automatic setting of the `Referer` header.
     *
     * Default is `true`.
     */
    public open fun referer(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.referer(enable) })

    // Proxy options

    /**
     * Add a `Proxy` to the list of proxies the `Client` will use.
     *
     * # Note
     *
     * Adding a proxy will disable the automatic usage of the "system" proxy.
     */
    public open fun proxy(proxy: Proxy): ClientBuilder = this.withInner({ inner -> inner.proxy(proxy) })

    /**
     * Clear all `Proxies`, so `Client` will use no proxy anymore.
     *
     * # Note
     * To add a proxy exclusion list, use [Proxy.noProxy]
     * on all desired proxies instead.
     *
     * This also disables the automatic usage of the "system" proxy.
     */
    public open fun noProxy(): ClientBuilder = this.withInner({ inner -> inner.noProxy() })

    // Timeout options

    /**
     * Set a timeout for connect, read and write operations of a `Client`.
     *
     * Default is 30 seconds.
     *
     * Pass `None` to disable timeout.
     */
    public open fun timeout(timeout: Duration?): ClientBuilder {
        this.timeout = Timeout(timeout)
        return this
    }

    /**
     * Set a timeout for only the connect phase of a `Client`.
     *
     * Default is `None`.
     */
    public open fun connectTimeout(timeout: Duration?): ClientBuilder {
        val timeout1 = timeout
        return if (timeout1 != null) {
            val dur = timeout1
            this.withInner({ inner -> inner.connectTimeout(dur) })
        } else {
            this
        }
    }

    /**
     * Set whether connections should emit verbose logs.
     *
     * Enabling this option will emit [log][] messages at the `TRACE` level
     * for read and write operations on connections.
     *
     * [log]: https://crates.io/crates/log
     */
    public open fun connectionVerbose(verbose: Boolean): ClientBuilder = this.withInner({ inner -> inner.connectionVerbose(verbose) })

    // HTTP options

    /**
     * Set an optional timeout for idle sockets being kept-alive.
     *
     * Pass `None` to disable timeout.
     *
     * Default is 90 seconds.
     */
    public open fun poolIdleTimeout(value: Duration?): ClientBuilder = this.withInner({ inner -> inner.poolIdleTimeout(value) })

    /**
     * Sets the maximum idle connection per host allowed in the pool.
     */
    public open fun poolMaxIdlePerHost(max: Int): ClientBuilder = this.withInner({ inner -> inner.poolMaxIdlePerHost(max) })

    /**
     * Send headers as title case instead of lowercase.
     */
    public open fun http1TitleCaseHeaders(): ClientBuilder = this.withInner({ inner -> inner.http1TitleCaseHeaders() })

    /**
     * Set whether HTTP/1 connections will accept obsolete line folding for
     * header values.
     *
     * Newline codepoints (`\r` and `\n`) will be transformed to spaces when
     * parsing.
     */
    public open fun http1AllowObsoleteMultilineHeadersInResponses(value: Boolean): ClientBuilder = this.withInner({ inner -> inner.http1AllowObsoleteMultilineHeadersInResponses(value) })

    /**
     * Sets whether invalid header lines should be silently ignored in HTTP/1 responses.
     */
    public open fun http1IgnoreInvalidHeadersInResponses(value: Boolean): ClientBuilder = this.withInner({ inner -> inner.http1IgnoreInvalidHeadersInResponses(value) })

    /**
     * Set whether HTTP/1 connections will accept spaces between header
     * names and the colon that follow them in responses.
     *
     * Newline codepoints (\r and \n) will be transformed to spaces when
     * parsing.
     */
    public open fun http1AllowSpacesAfterHeaderNameInResponses(value: Boolean): ClientBuilder = this.withInner({ inner -> inner.http1AllowSpacesAfterHeaderNameInResponses(value) })

    /**
     * Only use HTTP/1.
     */
    public open fun http1Only(): ClientBuilder = this.withInner({ inner -> inner.http1Only() })

    /**
     * Allow HTTP/0.9 responses
     */
    public open fun http09Responses(): ClientBuilder = this.withInner({ inner -> inner.http09Responses() })

    /**
     * Only use HTTP/2.
     */
    public open fun http2PriorKnowledge(): ClientBuilder = this.withInner({ inner -> inner.http2PriorKnowledge() })

    /**
     * Sets the `SETTINGS_INITIAL_WINDOW_SIZE` option for HTTP2 stream-level flow control.
     *
     * Default is currently 65,535 but may change internally to optimize for common uses.
     */
    public open fun http2InitialStreamWindowSize(sz: Any): ClientBuilder = this.withInner({ inner -> inner.http2InitialStreamWindowSize(sz) })

    /**
     * Sets the max connection-level flow control for HTTP2
     *
     * Default is currently 65,535 but may change internally to optimize for common uses.
     */
    public open fun http2InitialConnectionWindowSize(sz: Any): ClientBuilder = this.withInner({ inner -> inner.http2InitialConnectionWindowSize(sz) })

    /**
     * Sets whether to use an adaptive flow control.
     *
     * Enabling this will override the limits set in `http2InitialStreamWindowSize` and
     * `http2InitialConnectionWindowSize`.
     */
    public open fun http2AdaptiveWindow(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.http2AdaptiveWindow(enabled) })

    /**
     * Sets the maximum frame size to use for HTTP2.
     *
     * Default is currently 16,384 but may change internally to optimize for common uses.
     */
    public open fun http2MaxFrameSize(sz: Any): ClientBuilder = this.withInner({ inner -> inner.http2MaxFrameSize(sz) })

    /**
     * Sets the maximum size of received header frames for HTTP2.
     *
     * Default is currently 16KB, but can change.
     */
    public open fun http2MaxHeaderListSize(maxHeaderSizeBytes: UInt): ClientBuilder = this.withInner({ inner -> inner.http2MaxHeaderListSize(maxHeaderSizeBytes) })

    /**
     * This requires the optional `http3` feature to be
     * enabled.
     */
    public open fun http3PriorKnowledge(): ClientBuilder = this.withInner({ inner -> inner.http3PriorKnowledge() })

    /**
     * Maximum duration of inactivity to accept before timing out the QUIC connection.
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     */
    public open fun http3MaxIdleTimeout(value: Duration): ClientBuilder = this.withInner({ inner -> inner.http3MaxIdleTimeout(value) })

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
    public open fun http3StreamReceiveWindow(value: ULong): ClientBuilder = this.withInner({ inner -> inner.http3StreamReceiveWindow(value) })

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
    public open fun http3ConnReceiveWindow(value: ULong): ClientBuilder = this.withInner({ inner -> inner.http3ConnReceiveWindow(value) })

    /**
     * Maximum number of bytes to transmit to a peer without acknowledgment
     *
     * Please see docs in [TransportConfig] in [quinn].
     *
     * [TransportConfig]: https://docs.rs/quinn/latest/quinn/struct.TransportConfig.html
     */
    public open fun http3SendWindow(value: ULong): ClientBuilder = this.withInner({ inner -> inner.http3SendWindow(value) })

    /**
     * Override the default congestion control algorithm to use [BBR]
     *
     * The current default congestion control algorithm is [CUBIC]. This method overrides the
     * default.
     *
     * [BBR]: https://datatracker.ietf.org/doc/html/draft-ietf-ccwg-bbr
     * [CUBIC]: https://datatracker.ietf.org/doc/html/rfc8312
     */
    public open fun http3CongestionBbr(): ClientBuilder = this.withInner({ inner -> inner.http3CongestionBbr() })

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
    public open fun http3MaxFieldSectionSize(value: ULong): ClientBuilder = this.withInner({ inner -> inner.http3MaxFieldSectionSize(value) })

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
    public open fun http3SendGrease(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.http3SendGrease(enabled) })

    // TCP options

    /**
     * Set whether sockets have `TCP_NODELAY` enabled.
     *
     * Default is `true`.
     */
    public open fun tcpNodelay(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.tcpNodelay(enabled) })

    /**
     * Bind to a local IP Address.
     *
     * # Example
     *
     * ```kotlin
     * import std.net.IpAddr
     *
     * val localAddr = IpAddr.from(listOf(12, 4, 1, 8))
     * val client = Client.builder().localAddress(localAddr).build().unwrap()
     * ```
     */
    public open fun localAddress(addr: IpAddr?): ClientBuilder = this.withInner({ inner -> inner.localAddress(addr) })

    /**
     * Bind to an interface by `SO_BINDTODEVICE`.
     *
     * # Example
     *
     * ```kotlin
     * val iface = "lo"
     * val client = Client.builder().iface(iface).build().unwrap()
     * ```
     */
    public open fun iface(iface: String): ClientBuilder = this.withInner({ inner -> inner.iface(iface) })

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied duration.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepalive(value: Duration?): ClientBuilder = this.withInner({ inner -> inner.tcpKeepalive(value) })

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied interval.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepaliveInterval(value: Duration?): ClientBuilder = this.withInner({ inner -> inner.tcpKeepaliveInterval(value) })

    /**
     * Set that all sockets have `SO_KEEPALIVE` set with the supplied retry count.
     *
     * If `None`, the option will not be set.
     */
    public open fun tcpKeepaliveRetries(retries: UInt?): ClientBuilder = this.withInner({ inner -> inner.tcpKeepaliveRetries(retries) })

    /**
     * Set that all sockets have `TCP_USER_TIMEOUT` set with the supplied duration.
     *
     * This option controls how long transmitted data may remain unacknowledged before
     * the connection is force-closed.
     *
     * The current default is `None` (option disabled).
     */
    public open fun tcpUserTimeout(value: Duration?): ClientBuilder = this.withInner({ inner -> inner.tcpUserTimeout(value) })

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
    public open fun unixSocket(path: UnixSocketProvider): ClientBuilder = this.withInner({ inner -> inner.unixSocket(path) })

    // TLS options

    /**
     * Add a custom root certificate.
     *
     * This allows connecting to a server that has a self-signed
     * certificate for example. This **does not** replace the existing
     * trusted store.
     *
     * # Example
     *
     * ```kotlin
     * // read a local binary DER encoded certificate
     * val der = read("my-cert.der").getOrElse { return Result.failure(it) }
     * // create a certificate
     * val cert = Certificate.fromDer(der).getOrElse { return Result.failure(it) }
     * // get a client builder
     * val client = Client.builder().addRootCertificate(cert).build().getOrElse { return Result.failure(it) }
     * ```
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun addRootCertificate(cert: Certificate): ClientBuilder = this.withInner({ inner -> inner.addRootCertificate(cert) })

    /**
     * Add a certificate revocation list.
     *
     * # Optional
     *
     * This requires the `rustls - tls(- ...)` Cargo feature enabled.
     */
    public open fun addCrl(crl: CertificateRevocationList): ClientBuilder = this.withInner({ inner -> inner.addCrl(crl) })

    /**
     * Add multiple certificate revocation lists.
     *
     * # Optional
     *
     * This requires the `rustls - tls(- ...)` Cargo feature enabled.
     */
    public open fun addCrls(crls: Any): ClientBuilder = this.withInner({ inner -> inner.addCrls(crls) })

    /**
     * Controls the use of built-in system certificates during certificate validation.
     *
     * Defaults to `true` -- built-in system certs will be used.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun tlsBuiltInRootCerts(tlsBuiltInRootCerts: Boolean): ClientBuilder = this.withInner({ inner -> inner.tlsBuiltInRootCerts(tlsBuiltInRootCerts) })

    /**
     * Sets whether to load webpki root certs with rustls.
     *
     * If the feature is enabled, this value is `true` by default.
     */
    public open fun tlsBuiltInWebpkiCerts(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.tlsBuiltInWebpkiCerts(enabled) })

    /**
     * Sets whether to load native root certs with rustls.
     *
     * If the feature is enabled, this value is `true` by default.
     */
    public open fun tlsBuiltInNativeCerts(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.tlsBuiltInNativeCerts(enabled) })

    /**
     * Sets the identity to be used for client certificate authentication.
     *
     * # Optional
     *
     * This requires the optional `native - tls` or `rustls - tls(- ...)` feature to be
     * enabled.
     */
    public open fun identity(identity: Identity): ClientBuilder = this.withInner({ inner -> inner.identity(identity) })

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
    public open fun dangerAcceptInvalidHostnames(acceptInvalidHostname: Boolean): ClientBuilder = this.withInner({ inner -> inner.dangerAcceptInvalidHostnames(acceptInvalidHostname) })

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
     */
    public open fun dangerAcceptInvalidCerts(acceptInvalidCerts: Boolean): ClientBuilder = this.withInner({ inner -> inner.dangerAcceptInvalidCerts(acceptInvalidCerts) })

    /**
     * Controls the use of TLS server name indication.
     *
     * Defaults to `true`.
     */
    public open fun tlsSni(tlsSni: Boolean): ClientBuilder = this.withInner({ inner -> inner.tlsSni(tlsSni) })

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
    public open fun minTlsVersion(version: Version): ClientBuilder = this.withInner({ inner -> inner.minTlsVersion(version) })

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
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun maxTlsVersion(version: Version): ClientBuilder = this.withInner({ inner -> inner.maxTlsVersion(version) })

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
    public open fun useNativeTls(): ClientBuilder = this.withInner({ inner -> inner.useNativeTls() })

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
    public open fun useRustlsTls(): ClientBuilder = this.withInner({ inner -> inner.useRustlsTls() })

    /**
     * Add TLS information as `TlsInfo` extension to responses.
     *
     * # Optional
     *
     * This requires the optional `default - tls`, `native - tls`, or `rustls - tls(- ...)`
     * feature to be enabled.
     */
    public open fun tlsInfo(tlsInfo: Boolean): ClientBuilder = this.withInner({ inner -> inner.tlsInfo(tlsInfo) })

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
    public open fun usePreconfiguredTls(tls: Any): ClientBuilder = this.withInner({ inner -> inner.usePreconfiguredTls(tls) })

    /**
     * Enables the [hickory-dns](hickoryResolver) async resolver instead of a default threadpool using `getaddrinfo`.
     *
     * If the `hickory - dns` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `hickory - dns` feature to be enabled
     */
    public open fun trustDns(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.hickoryDns(enable) })

    /**
     * Enables the [hickory-dns](hickoryResolver) async resolver instead of a default threadpool using `getaddrinfo`.
     *
     * If the `hickory - dns` feature is turned on, the default option is enabled.
     *
     * # Optional
     *
     * This requires the optional `hickory - dns` feature to be enabled
     */
    public open fun hickoryDns(enable: Boolean): ClientBuilder = this.withInner({ inner -> inner.hickoryDns(enable) })

    /**
     * Disables the hickory-dns async resolver.
     *
     * This method exists even if the optional `hickory - dns` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use the hickory-dns async resolver
     * even if another dependency were to enable the optional `hickory - dns` feature.
     */
    public open fun noTrustDns(): ClientBuilder = this.withInner({ inner -> inner.noHickoryDns() })

    /**
     * Disables the hickory-dns async resolver.
     *
     * This method exists even if the optional `hickory - dns` feature is not enabled.
     * This can be used to ensure a `Client` doesn't use the hickory-dns async resolver
     * even if another dependency were to enable the optional `hickory - dns` feature.
     */
    public open fun noHickoryDns(): ClientBuilder = this.withInner({ inner -> inner.noHickoryDns() })

    /**
     * Restrict the Client to be used with HTTPS only requests.
     *
     * Defaults to false.
     */
    public open fun httpsOnly(enabled: Boolean): ClientBuilder = this.withInner({ inner -> inner.httpsOnly(enabled) })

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
    public open fun resolveToAddrs(domain: String, addrs: List<SocketAddr>): ClientBuilder = this.withInner({ inner -> inner.resolveToAddrs(domain, addrs) })

    /**
     * Override the DNS resolver implementation.
     *
     * Pass an `Arc` wrapping a trait object implementing `Resolve`.
     * Overrides for specific names passed to `resolve` and `resolveToAddrs` will
     * still be applied on top of this resolver.
     */
    public open fun <Addrs, Error, Future, R : Resolve<Addrs, Error, Future>> dnsResolver(resolver: R): ClientBuilder = this.withInner({ inner -> inner.dnsResolver(resolver) })

    /**
     * Adds a new Tower [`Layer`](https://docs.rs/tower/latest/tower/trait.Layer.html) to the
     * base connector [`Service`](https://docs.rs/tower/latest/tower/trait.Service.html) which
     * is responsible for connection establishment.
     *
     * Each subsequent invocation of this function will wrap previous layers.
     *
     * Example usage:
     * ```kotlin
     * import std.time.Duration
     *
     * val client = Client.builder().connectTimeout(Duration.fromMillis(200)).connectorLayer(TimeoutLayer.new(Duration.fromMillis(50))).connectorLayer(ConcurrencyLimitLayer.new(2)).build().unwrap()
     * ```
     */
    public open fun <L> connectorLayer(layer: L): ClientBuilder where L : Layer<BoxedConnectorService> = this.withInner({ inner -> inner.connectorLayer(layer) })

    // private
    public open fun withInner(func: (io.github.kotlinmania.reqwest.asyncimpl.client.ClientBuilder) -> io.github.kotlinmania.reqwest.asyncimpl.client.ClientBuilder): ClientBuilder {
        this.inner = func(this.inner)
        return this
    }

    public open fun fmt(f: StringBuilder) {
        this.inner.fmt(f)
    }

    public companion object {
        public fun default(): ClientBuilder = ClientBuilder.new()

        /**
         * Constructs a new `ClientBuilder`.
         *
         * This is the same as `Client.builder()`.
         */
        public fun new(): ClientBuilder = ClientBuilder(inner = io.github.kotlinmania.reqwest.asyncimpl.client.ClientBuilder.new(), timeout = Timeout.default())

        public fun from(builder: io.github.kotlinmania.reqwest.asyncimpl.client.ClientBuilder): ClientBuilder = ClientBuilder(inner = builder, timeout = Timeout.default())
    }
}

public open class ClientHandle(
    public var timeout: Timeout,
    public var inner: InnerClientHandle,
) {
    public open fun clone(): ClientHandle = ClientHandle(timeout, inner)

    public open fun executeRequest(req: Request): Result<io.github.kotlinmania.reqwest.blocking.response.Response> {
        val (tx, rx) = oneshot.channel()
        val (req1, body) = req.intoAsync()
        val url = req1.url().clone()
        val timeout = req1.timeout().copied().or(this.timeout.value)
        (this.inner.tx ?: error("core thread exited early")).send(Pair(req1, tx)).expect("core thread panicked")
        val result: RustResult<Result<Response>, Waited<Error>> =
            if (body != null) {
                val body1 = body
                val f =
                    run {
                        when (val tryResult = body1.send()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<io.github.kotlinmania.reqwest.blocking.response.Response, Error>(tryResult.errValue()) }
                        rx.mapErr({ canceled -> eventLoopPanicked() })
                    }
                timeout(f, timeout)
            } else {
                val f1 = rx.mapErr({ canceled -> eventLoopPanicked() })
                timeout(f1, timeout)
            }
        return when {
            result is RustResult.Ok<*, *> && result.okValue() is RustResult.Err<*, *> -> {
                val okValueVal = result.okValue()
                val err = okValueVal.errValue()
                RustResult.Err<io.github.kotlinmania.reqwest.blocking.response.Response, Error>(err.withUrl(url))
            }
            result is RustResult.Ok<*, *> && result.okValue() is RustResult.Ok<*, *> -> {
                val okValueVal1 = result.okValue()
                val res = okValueVal1.okValue()
                RustResult.Ok<io.github.kotlinmania.reqwest.blocking.response.Response, Error>(Response.new(res, timeout, KeepCoreThreadAlive(this.inner.clone())))
            }
            result is RustResult.Err<*, *> && result.errValue() is Waited.TimedOut<*> -> {
                val errValueVal = result.errValue()
                val (e) = errValueVal as Waited.TimedOut<*>
                RustResult.Err<io.github.kotlinmania.reqwest.blocking.response.Response, Error>(request(e).withUrl(url))
            }
            else -> {
                val errValueVal1 = result.errValue()
                val (err1) = errValueVal1 as Waited.Inner<*>
                RustResult.Err<io.github.kotlinmania.reqwest.blocking.response.Response, Error>(err1.withUrl(url))
            }
        }
    }

    public companion object {
        public fun new(builder: ClientBuilder): Result<ClientHandle> {
            val timeout = builder.timeout
            val builder1 = builder.inner
            val (tx, rx) = mpsc.unboundedChannel<Pair<io.github.kotlinmania.reqwest.asyncimpl.request.Request, OneshotResponse>>()
            val (spawnTx, spawnRx) = oneshot.channel<Result<Unit>>()
            val handle =
                when (val tryResult = Builder.new().name("reqwest-internal-sync-runtime".into()).spawn(closure@{
    
                    val rt =
                        run {
                            val matchVal = Builder.newCurrentThread().enableAll().build().mapErr(builder)
                            when (matchVal) { is RustResult.Ok<*, *> -> {
                                val v = matchVal.okValue()
                                v
                            }; is RustResult.Err<*, *> -> {
                                val e = matchVal.errValue()
                                when (val matchVal1 = spawnTx.send(RustResult.Err(e))) {
                                    is RustResult.Err<*, *> -> {
                                        error("Failed to communicate runtime creation failure: {e:?}")
                                    }
                                    else -> {}
                                }
                                return@closure
                            } }
                        }
                    val f =
                        run {
                            val client =
                                run {
                                    val matchVal2 = builder1.build()
                                    when (matchVal2) { is RustResult.Ok<*, *> -> {
                                        val v1 = matchVal2.okValue()
                                        v1
                                    }; is RustResult.Err<*, *> -> {
                                        val e2 = matchVal2.errValue()
                                        when (val matchVal3 = spawnTx.send(RustResult.Err(e2))) {
                                            is RustResult.Err<*, *> -> {
                                                error("Failed to communicate client creation failure: {e:?}")
                                            }
                                            else -> {}
                                        }
                                        return@closure
                                    } }
                                }
                            when (val matchVal4 = spawnTx.send(RustResult.Ok(Unit))) {
                                is RustResult.Err<*, *> -> {
                                    error("Failed to communicate successful startup: {e:?}")
                                    return@closure
                                }
                                else -> {}
                            }
                            val rx1 = rx
                            while (true) {
                                val matchVal5 = rx1.recv()
                                if (matchVal5 == null) break
                                val req = matchVal5.first
                                val reqTx = matchVal5.second
                                val reqFut = client.execute(req)
                                spawn(forward(reqFut, reqTx))
                            }
                            trace("({:?}) Receiver is shutdown", currentId())
                        }
                    trace("({:?}) start runtime::block_on", currentId())
                    rt.blockOn(f)
                    trace("({:?}) end runtime::block_on", currentId())
                    (rt).let { }
                    trace("({:?}) finished", currentId())
                }).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
            // Wait for the runtime thread to start up...
            run {
                val matchVal = timeout(spawnRx, null)
                when {
                    matchVal is RustResult.Ok<*, *> && matchVal.okValue() is RustResult.Ok<*, *> -> {
                        val okValueVal = matchVal.okValue()
                        val okValueVal1 = okValueVal.okValue()
                        Unit
                    }
                    matchVal is RustResult.Ok<*, *> && matchVal.okValue() is RustResult.Err<*, *> -> {
                        val okValueVal2 = matchVal.okValue()
                        val err = okValueVal2.errValue()
                        return RustResult.Err(err)
                    }
                    else -> eventLoopPanicked()
                }
            }
            val innerHandle = InnerClientHandle(tx = tx, thread = handle)
            return RustResult.Ok(ClientHandle(timeout = timeout, inner = innerHandle))
        }
    }
}

public typealias OneshotResponse = oneshot.Sender<Result<Response>>

public typealias ThreadSender = mpsc.UnboundedSender<Pair<io.github.kotlinmania.reqwest.asyncimpl.request.Request, OneshotResponse>>

public open class InnerClientHandle internal constructor(
    txCtorArg: ThreadSender?,
    threadCtorArg: JoinHandle<Unit>?,
) : AutoCloseable {
    public var tx: ThreadSender? = txCtorArg
        internal set

    public var thread: JoinHandle<Unit>? = threadCtorArg
        internal set

    override fun close() {
        this.drop()
    }

    public open fun drop() {
        trace("closing runtime thread ({id:?})")
        this.tx.also { this.tx = null }
        trace("signaled close for runtime thread ({id:?})")
        (this.thread.also { this.thread = null })?.let({ h -> h.join() })
        trace("closed runtime thread ({id:?})")
    }

    public companion object {
        public operator fun invoke(
            tx: ThreadSender?,
            thread: JoinHandle<Unit>?,
        ): InnerClientHandle = InnerClientHandle(
            txCtorArg = tx,
            threadCtorArg = thread,
        )
    }
}

public fun <F> forward(fut: F, tx: OneshotResponse) where F : Future<Result<Response>> {
    pinMut(fut)
    // "select" on the sender being canceled, and the future completing
    val res =
        pollFn({ cx ->
            when (val matchVal = fut.asMut().poll(cx)) {
                is Poll.Ready<*> -> {
                    val (value) = matchVal
                    Poll.Ready(value)
                }
                Poll.Pending -> {
                    // check if the callback is canceled
                    ready(tx.pollClosed(cx))
                    Poll.Ready(null)
                }
            }
        })
    if (res != null) {
        val res1 = res
        tx.send(res1)
    }
    // else request is canceled
}

public open class Timeout(
    public var value: Duration?,
) {
    public var field0: Duration?
        get() = value
        set(v) {
            value = v
        }

    public open fun clone(): Timeout = Timeout(value)

    public companion object {
        public fun default(): Timeout {
            // default mentioned in ClientBuilder.timeout() doc comment
            return Timeout(Duration.fromSecs(30))
        }
    }
}

public open class KeepCoreThreadAlive(
    public var value: InnerClientHandle?,
) {
    public var field0: InnerClientHandle?
        get() = value
        set(v) {
            value = v
        }

    public companion object {
        public fun empty(): KeepCoreThreadAlive = KeepCoreThreadAlive(null)
    }
}

public fun eventLoopPanicked(): Nothing {
    // The only possible reason there would be a Canceled error
    // is if the thread running the event loop panicked. We could return
    // an Err here, like a BrokenPipe, but the Client is not
    // recoverable. Additionally, the panic in the other thread
    // is not normal, and should likely be propagated.
    error("event loop thread panicked")
}
