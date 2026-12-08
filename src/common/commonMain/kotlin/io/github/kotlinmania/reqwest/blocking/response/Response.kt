// port-lint: source blocking/response.rs
package io.github.kotlinmania.reqwest.blocking.response

import io.github.kotlinmania.reqwest.StatusCode
import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.body.boxed
import io.github.kotlinmania.reqwest.blocking.client.KeepCoreThreadAlive
import io.github.kotlinmania.reqwest.blocking.wait.Waited
import io.github.kotlinmania.reqwest.blocking.wait.timeout
import io.github.kotlinmania.reqwest.cookie.extractResponseCookies
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.decode
import io.github.kotlinmania.reqwest.error.decodeIo
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.mem.copy
import io.github.kotlinmania.rustlang.core.mem.replace
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A Response to a submitted `Request`.
 */
public open class Response internal constructor(
    public var inner: io.github.kotlinmania.reqwest.asyncimpl.response.Response,
    bodyCtorArg: Pin<AsyncRead>?,
    public var timeout: Duration?,
    public var threadHandle: KeepCoreThreadAlive,
) : Read<Response> {
    public var body: Pin<AsyncRead>? = bodyCtorArg
        internal set

    public open fun fmt(f: StringBuilder) {
        f.append((this.inner).toString())
    }

    /**
     * Get the `StatusCode` of this `Response`.
     *
     * # Examples
     *
     * Checking for general status class:
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val resp = get("http://httpbin.org/get").getOrElse { return Result.failure(it) }
     * if (resp.status().isSuccess()) {
     *     println("success!")
     * } else if (resp.status().isServerError()) {
     *     println("server error!")
     * } else {
     *     println("Something else happened. Status: ${resp.status()}")
     * }
     * ```
     *
     * Checking for specific status codes:
     *
     * ```kotlin
     * import reqwest.StatusCode
     * import reqwest.blocking.Client
     *
     * val client = Client.new()
     * val resp = client.post("http://httpbin.org/post").body("possibly too large").send().getOrElse { return Result.failure(it) }
     * when (val matchVal = resp.status()) {
     *     StatusCode.ok -> println("success!")
     *     StatusCode.payloadTooLarge -> {
     *         println("Request payload is too large!")
     *     }
     *     else -> {
     *         val s = matchVal
     *         println("Received response status: $s")
     *     }
     * }
     * ```
     */
    public open fun status(): StatusCode = this.inner.status()

    /**
     * Get the `Headers` of this `Response`.
     *
     * # Example
     *
     * Saving an etag when caching a file:
     *
     * ```kotlin
     * import reqwest.blocking.Client
     * import reqwest.header.ETAG
     *
     * val client = Client.new()
     * var resp = client.get("http://httpbin.org/cache").send().getOrElse { return Result.failure(it) }
     * if (resp.status().isSuccess()) {
     *     when (val matchVal = resp.headers().get(ETAG)) {
     *         null -> {}
     *         else -> {
     *             val etag = matchVal
     *             write("etag", etag.encodeToByteArray().map { it.toUByte() })
     *         }
     *     }
     *     var file = File.create("file").getOrElse { return Result.failure(it) }
     *     resp.copyTo(file).getOrElse { return Result.failure(it) }
     * }
     * ```
     */
    public open fun headers(): HeaderMap = this.inner.headers()

    /**
     * Get a mutable reference to the `Headers` of this `Response`.
     */
    public open fun headersMut(): HeaderMap = this.inner.headersMut()

    /**
     * Retrieve the cookies contained in the response.
     *
     * Note that invalid Set-Cookie' headers will be ignored.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun cookies(): Any = extractResponseCookies(this.headers()).mapNotNull(Result.Ok)

    /**
     * Get the HTTP `Version` of this `Response`.
     */
    public open fun version(): Version = this.inner.version()

    /**
     * Get the final `Url` of this `Response`.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val resp = get("http://httpbin.org/redirect/1").getOrElse { return Result.failure(it) }
     * check(resp.url() == "http://httpbin.org/get")
     * ```
     */
    public open fun url(): Url = this.inner.url()

    /**
     * Get the remote address used to get this `Response`.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val resp = get("http://httpbin.org/redirect/1").getOrElse { return Result.failure(it) }
     * println("httpbin.org address: ${resp.remoteAddr()}")
     * ```
     */
    public open fun remoteAddr(): SocketAddr? = this.inner.remoteAddr()

    /**
     * Returns a reference to the associated extensions.
     */
    public open fun extensions(): http.Extensions = this.inner.extensions()

    /**
     * Returns a mutable reference to the associated extensions.
     */
    public open fun extensionsMut(): http.Extensions = this.inner.extensionsMut()

    /**
     * Get the content length of the response, if it is known.
     *
     * This value does not directly represents the value of the `Content - Length`
     * header, but rather the size of the response's body. To read the header's
     * value, please use the [Response.headers] method instead.
     *
     * Reasons it may not be known:
     *
     * - The response does not include a body (e.g. it responds to a `HEAD`
     *   request).
     * - The response is gzipped and automatically decoded (thus changing the
     *   actual decoded length).
     */
    public open fun contentLength(): ULong? = this.inner.contentLength()

    /**
     * Try and deserialize the response body as JSON using `serde`.
     *
     * # Optional
     *
     * This requires the optional `json` feature enabled.
     *
     * # Examples
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * // This `derive` requires the `serde` dependency.
     * open class Ip(public var origin: String)
     * val json: Ip = get("http://httpbin.org/ip").getOrElse { return Result.failure(it) }.json().getOrElse { return Result.failure(it) }
     * ```
     *
     * # Errors
     *
     * This method fails whenever the response body is not in JSON format,
     * or it cannot be properly deserialized to target type `T`. For more
     * details please see [serdeJson.fromReader].
     *
     * [serdeJson.fromReader]: https://docs.serde.rs/serdeJson/fn.fromReader.html
     */
    public open fun <T : DeserializeOwned> json(): Result<T> =
        timeout(this.inner.json(), this.timeout).mapErr({ e -> when (e) {
            is Waited.TimedOut<*> -> {
                val (e1) = e
                decode(e1)
            }
            is Waited.Inner<*> -> {
                val (e2) = e
                e2
            }
        } })

    /**
     * Get the full response body as `Bytes`.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val bytes = get("http://httpbin.org/ip").getOrElse { return Result.failure(it) }.bytes().getOrElse { return Result.failure(it) }
     * println("bytes: $bytes")
     * ```
     */
    public open fun bytes(): Result<Bytes> =
        timeout(this.inner.bytes(), this.timeout).mapErr({ e -> when (e) {
            is Waited.TimedOut<*> -> {
                val (e1) = e
                decode(e1)
            }
            is Waited.Inner<*> -> {
                val (e2) = e
                e2
            }
        } })

    /**
     * Get the response text.
     *
     * This method decodes the response body with BOM sniffing
     * and with malformed sequences replaced with the [char.ReplacementCharacter].
     * Encoding is determined from the `charset` parameter of `Content - Type` header,
     * and defaults to `utf - 8` if not presented.
     *
     * # Note
     *
     * If the `charset` feature is disabled the method will only attempt to decode the
     * response as UTF-8, regardless of the given `Content - Type`
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val content = get("http://httpbin.org/range/26").getOrElse { return Result.failure(it) }.text().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun text(): Result<String> =
        timeout(this.inner.text(), this.timeout).mapErr({ e -> when (e) {
            is Waited.TimedOut<*> -> {
                val (e1) = e
                decode(e1)
            }
            is Waited.Inner<*> -> {
                val (e2) = e
                e2
            }
        } })

    /**
     * Get the response text given a specific encoding.
     *
     * This method decodes the response body with BOM sniffing
     * and with malformed sequences replaced with the [char.ReplacementCharacter].
     * You can provide a default encoding for decoding the raw message, while the
     * `charset` parameter of `Content - Type` header is still prioritized. For more information
     * about the possible encoding name, please go to [encodingRs] docs.
     *
     * [encodingRs]: https://docs.rs/encodingRs/0.8/encodingRs/#relationship-with-windows-code-pages
     *
     * # Optional
     *
     * This requires the optional `charset` feature enabled.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val content = get("http://httpbin.org/range/26").getOrElse { return Result.failure(it) }.textWithCharset("utf-8").getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun textWithCharset(defaultEncoding: String): Result<String> =
        timeout(this.inner.textWithCharset(defaultEncoding), this.timeout).mapErr({ e ->
            when (e) {
                is Waited.TimedOut<*> -> {
                    val (e1) = e
                    decode(e1)
                }
                is Waited.Inner<*> -> {
                    val (e2) = e
                    e2
                }
            }
        })

    /**
     * Copy the response body into a writer.
     *
     * This function internally uses [std.io.copy] and hence will continuously read data from
     * the body and then write it into writer in a streaming fashion until EOF is met.
     *
     * On success, the total number of bytes that were copied to `writer` is returned.
     *
     * [std.io.copy]: https://doc.rust-lang.org/std/io/fn.copy.html
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * var resp = get("http://httpbin.org/range/5").getOrElse { return Result.failure(it) }
     * var buf: List<UByte> = mutableListOf()
     * resp.copyTo(buf).getOrElse { return Result.failure(it) }
     * check("abcde".encodeToByteArray() == buf.asSlice())
     * ```
     */
    public open fun <W> copyTo(w: W): Result<ULong> where W : Write<W> = copy(this, w).mapErr(decodeIo)

    /**
     * Turn a response into an error if the server returned an error.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val res = get("http://httpbin.org/status/400").getOrElse { return Result.failure(it) }.errorForStatus()
     * if (res is Err) {
     *     val (err) = res
     *     check(err.status() == StatusCode.BAD_REQUEST)
     * }
     * ```
     */
    public open fun errorForStatus(): Result<Response> {
        val body = this.body
        val inner = this.inner
        val timeout = this.timeout
        val threadHandle = this.threadHandle
        return inner.errorForStatus().map({ inner1 -> Response(inner = inner1, body = body, timeout = timeout, threadHandle = threadHandle) })
    }

    /**
     * Turn a reference to a response into an error if the server returned an error.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.blocking.get
     *
     * val res = get("http://httpbin.org/status/400").getOrElse { return Result.failure(it) }
     * val res1 = res.errorForStatusRef()
     * if (res1 is Err) {
     *     val (err) = res1
     *     check(err.status() == StatusCode.BAD_REQUEST)
     * }
     * ```
     */
    public open fun errorForStatusRef(): Result<Response> = this.inner.errorForStatusRef().andThen({ RustResult.Ok(this) })

    // private
    public open fun bodyMut(): Pin<AsyncRead> {
        if (this.body == null) {
            val body = replace(this.inner.bodyMut(), boxed(Empty.new()))
            this.body = Box.pin(Body.wrap(body).intoDataStream().mapErr(Error::intoIo).intoAsyncRead())
        }
        return (this.body ?: error("body was init")).asMut()
    }

    public override fun read(buf: MutableList<UByte>): RustResult<Int, io.github.kotlinmania.rustlang.core.error.Error> {
        val timeout = this.timeout
        return timeout(this.bodyMut().read(buf), timeout).mapErr({ e -> when (e) {
            is Waited.TimedOut<*> -> {
                val (e1) = e
                decode(e1).intoIo()
            }
            is Waited.Inner<*> -> {
                val (e2) = e
                e2
            }
        } })
    }

    public companion object {
        public operator fun invoke(
            inner: io.github.kotlinmania.reqwest.asyncimpl.response.Response,
            body: Pin<AsyncRead>?,
            timeout: Duration?,
            threadHandle: KeepCoreThreadAlive,
        ): Response = Response(
            inner = inner,
            bodyCtorArg = body,
            timeout = timeout,
            threadHandle = threadHandle,
        )

        public fun new(res: io.github.kotlinmania.reqwest.asyncimpl.response.Response, timeout: Duration?, thread: KeepCoreThreadAlive): Response = Response(inner = res, body = null, timeout = timeout, threadHandle = thread)
    }
}

public fun fromResponse(r: http.Response<Body>): Response {
    val response = io.github.kotlinmania.reqwest.asyncimpl.response.Response.from(r)
    return Response.new(response, null, KeepCoreThreadAlive.empty())
}
