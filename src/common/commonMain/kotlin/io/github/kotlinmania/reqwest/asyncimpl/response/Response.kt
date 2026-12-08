// port-lint: source async_impl/response.rs
package io.github.kotlinmania.reqwest.asyncimpl.response

import io.github.kotlinmania.reqwest.Header
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.body.ResponseBody
import io.github.kotlinmania.reqwest.asyncimpl.body.response
import io.github.kotlinmania.reqwest.cookie.extractResponseCookies
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.decode
import io.github.kotlinmania.reqwest.error.statusCode
import io.github.kotlinmania.reqwest.response.ResponseUrl
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A Response to a submitted `Request`.
 */
public open class Response internal constructor(
    resCtorArg: Response<ResponseBody>,
    // Boxed to save space (11 words to 1 word), and it's not accessed
    // frequently internally.
    public var url: Url,
) {
    public var res: Response<ResponseBody> = resCtorArg
        internal set

    /**
     * Get the `StatusCode` of this `Response`.
     */
    public open fun status(): StatusCode = this.res.status()

    /**
     * Get the HTTP `Version` of this `Response`.
     */
    public open fun version(): Version = this.res.version()

    /**
     * Get the `Headers` of this `Response`.
     */
    public open fun headers(): HeaderMap = this.res.headers()

    /**
     * Get a mutable reference to the `Headers` of this `Response`.
     */
    public open fun headersMut(): HeaderMap = this.res.headersMut()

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
    public open fun contentLength(): ULong? = Body.sizeHint(this.res.body()).exact()

    /**
     * Retrieve the cookies contained in the response.
     *
     * Note that invalid Set-Cookie' headers will be ignored.
     *
     * # Optional
     *
     * This requires the optional `cookies` feature to be enabled.
     */
    public open fun cookies(): Any = extractResponseCookies(this.res.headers()).mapNotNull(Result.Ok)

    /**
     * Get the final `Url` of this `Response`.
     */
    public open fun url(): Url = this.url

    /**
     * Get the remote address used to get this `Response`.
     */
    public open fun remoteAddr(): SocketAddr? = this.res.extensions().get<HttpInfo>()?.let({ info -> info.remoteAddr() })

    /**
     * Returns a reference to the associated extensions.
     */
    public open fun extensions(): Extensions = this.res.extensions()

    /**
     * Returns a mutable reference to the associated extensions.
     */
    public open fun extensionsMut(): Extensions = this.res.extensionsMut()

    // body methods

    /**
     * Get the full response text.
     *
     * This method decodes the response body with BOM sniffing
     * and with malformed sequences replaced with the
     * [char.ReplacementCharacter].
     * Encoding is determined from the `charset` parameter of `Content - Type` header,
     * and defaults to `utf - 8` if not presented.
     *
     * Note that the BOM is stripped from the returned String.
     *
     * # Note
     *
     * If the `charset` feature is disabled the method will only attempt to decode the
     * response as UTF-8, regardless of the given `Content - Type`
     *
     * # Example
     *
     * ```kotlin
     * val content = get("http://httpbin.org/range/26").getOrElse { return Result.failure(it) }.text().getOrElse { return Result.failure(it) }
     * println("text: $content")
     * ```
     */
    public open fun text(): Result<String> = this.textWithCharset("utf-8")

    /**
     * Get the full response text given a specific encoding.
     *
     * This method decodes the response body with BOM sniffing
     * and with malformed sequences replaced with the [char.ReplacementCharacter].
     * You can provide a default encoding for decoding the raw message, while the
     * `charset` parameter of `Content - Type` header is still prioritized. For more information
     * about the possible encoding name, please go to [encodingRs] docs.
     *
     * Note that the BOM is stripped from the returned String.
     *
     * [encodingRs]: https://docs.rs/encodingRs/0.8/encodingRs/#relationship-with-windows-code-pages
     *
     * # Optional
     *
     * This requires the optional `encodingRs` feature enabled.
     *
     * # Example
     *
     * ```kotlin
     * val content = get("http://httpbin.org/range/26").getOrElse { return Result.failure(it) }.textWithCharset("utf-8").getOrElse { return Result.failure(it) }
     * println("text: $content")
     * ```
     */
    public open fun textWithCharset(defaultEncoding: String): Result<String> {
        val contentType = this.headers().get(Header.CONTENT_TYPE)?.let({ value -> value.toStr().ok() })?.let({ value -> value.parse<Mime>().ok() })
        val encodingName = (contentType?.let({ mime -> mime.getParam("charset").map({ charset -> charset }) }) ?: defaultEncoding)
        val encoding = Encoding.forLabel(encodingName.asBytes()).unwrapOr(UTF_8)
        val full = when (val tryResult = this.bytes()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        val (text, _, _) = encoding.decode(full)
        return RustResult.Ok(text.intoOwned())
    }

    /**
     * Try to deserialize the response body as JSON.
     *
     * # Optional
     *
     * This requires the optional `json` feature enabled.
     *
     * # Examples
     *
     * ```kotlin
     * // This `derive` requires the `serde` dependency.
     * open class Ip(public var origin: String)
     * val ip = get("http://httpbin.org/ip").getOrElse { return Result.failure(it) }.json<Ip>().getOrElse { return Result.failure(it) }
     * println("ip: ${ip.origin}")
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
    public open fun <T : DeserializeOwned> json(): Result<T> {
        val full = when (val tryResult = this.bytes()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        return serdejson.fromSlice(full).mapErr(decode)
    }

    /**
     * Get the full response body as `Bytes`.
     *
     * # Example
     *
     * ```kotlin
     * val bytes = get("http://httpbin.org/ip").getOrElse { return Result.failure(it) }.bytes().getOrElse { return Result.failure(it) }
     * println("bytes: $bytes")
     * ```
     */
    public open fun bytes(): Result<Bytes> = BodyExt.collect(this.res.intoBody()).map({ buf -> buf.toBytes() }).mapErr(decode)

    /**
     * Stream a chunk of the response body.
     *
     * When the response body has been exhausted, this will return `None`.
     *
     * # Example
     *
     * ```kotlin
     * var res = get("https://hyper.rs").getOrElse { return Result.failure(it) }
     * while (true) {
     *     val matchVal = res.chunk().getOrElse { return Result.failure(it) }
     *     if (matchVal == null) break
     *     val chunk = matchVal
     *     println("Chunk: $chunk")
     * }
     * ```
     */
    public open fun chunk(): Result<Bytes?> {
        // loop to ignore unrecognized frames
        while (true) {
            when (val matchVal = this.res.bodyMut().frame()) {
                null -> {
                    return RustResult.Ok(null)
                }
                else -> {
                    val res = matchVal
                    val frame = when (val tryResult = res.mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                    when (val matchVal1 = frame.intoData()) {
                        is RustResult.Ok<*, *> -> {
                            val buf = matchVal1.okValue()
                            return RustResult.Ok(buf)
                        }
                        else -> {}
                    }
                    // else continue
                }
            }
        }
    }

    /**
     * Convert the response into a `Stream` of `Bytes` from the body.
     *
     * # Example
     *
     * ```kotlin
     * import futuresutil.StreamExt
     *
     * var stream = get("http://httpbin.org/ip").getOrElse { return Result.failure(it) }.bytesStream()
     * while (true) {
     *     val matchVal = stream.next()
     *     if (matchVal == null) break
     *     val item = matchVal
     *     println("Chunk: ${item.getOrElse { return Result.failure(it) }}")
     * }
     * ```
     *
     * # Optional
     *
     * This requires the optional `stream` feature to be enabled.
     */
    public open fun bytesStream(): Stream<Result<Bytes>> = BodyDataStream.new(this.res.intoBody().mapErr(decode))

    // util methods

    /**
     * Turn a response into an error if the server returned an error.
     *
     * # Example
     *
     * ```kotlin
     * fun onResponse(res: Response) {
     *     run {
     *         val matchVal = res.errorForStatus()
     *         if (matchVal.isSuccess) {
     *             val res = matchVal.getOrThrow()
     *             Unit
     *         } else {
     *             val err = matchVal.exceptionOrNull()!!
     *             // asserting a 400 as an example
     *             // it could be any status between 400...599
     *             check(err.status() == StatusCode.BAD_REQUEST)
     *         }
     *     }
     * }
     * ```
     */
    public open fun errorForStatus(): Result<Response> {
        val status = this.status()
        val reason = this.extensions().get<ReasonPhrase>()
        return if (status.isClientError() || status.isServerError()) {
            RustResult.Err(statusCode(this.url, status, reason))
        } else {
            RustResult.Ok(this)
        }
    }

    /**
     * Turn a reference to a response into an error if the server returned an error.
     *
     * # Example
     *
     * ```kotlin
     * fun onResponse(res: Response) {
     *     run {
     *         val matchVal = res.errorForStatusRef()
     *         if (matchVal.isSuccess) {
     *             val res = matchVal.getOrThrow()
     *             Unit
     *         } else {
     *             val err = matchVal.exceptionOrNull()!!
     *             // asserting a 400 as an example
     *             // it could be any status between 400...599
     *             check(err.status() == StatusCode.BAD_REQUEST)
     *         }
     *     }
     * }
     * ```
     */
    public open fun errorForStatusRef(): Result<Response> {
        val status = this.status()
        val reason = this.extensions().get<ReasonPhrase>()
        return if (status.isClientError() || status.isServerError()) {
            RustResult.Err(statusCode(this.url.clone(), status, reason))
        } else {
            RustResult.Ok(this)
        }
    }

    // private
    // The Response's body is an implementation detail.
    // You no longer need to get a reference to it, there are async methods
    // on the `Response` itself.
    //
    // This method is just used by the blocking API.
    public open fun bodyMut(): ResponseBody = this.res.bodyMut()

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Response").field("url", this.url().asStr()).field("status", this.status()).field("headers", this.headers()).finish()
    }

    public companion object {
        public operator fun invoke(
            res: Response<ResponseBody>,
            url: Url,
        ): Response = Response(
            resCtorArg = res,
            url = url,
        )

        public fun new(res: Response<ResponseBody>, url: Url, totalTimeout: Pin<Sleep>?, readTimeout: Duration?): Response {
            val (parts, body) = res.intoParts()
            val res1 = Response.fromParts(parts, response(body, totalTimeout, readTimeout))
            return Response(res = res1, url = url)
        }
    }
}

/**
 * A `Response` can be piped as the `Body` of another request.
 */
public fun fromBody(r: Response): Body = Body.wrap(r.res.intoBody())

// I'm not sure this conversion is that useful... People should be encouraged
// to use `http.Response`, not `reqwest.Response`.
public fun fromResponse(r: Response<Body>): Response {
    var (parts, body) = r.intoParts()
    val body1: Body = body.into()
    val url = parts.extensions.remove<ResponseUrl>().unwrapOrElse({ ResponseUrl(Url.parse("http://no.url.provided.local").unwrap()) })
    val url1 = url.first
    val res = Response.fromParts(parts, ResponseBody.new(body1.mapErr(Into::into)))
    return Response(res = res, url = url1)
}

// It's supposed to be the inverse of the conversion above.

/**
 * A `Response` can be converted into a `http.Response`.
 */
public fun fromResponseBody(r: Response): Response<Body> {
    val (parts, body) = r.res.intoParts()
    val body1 = Body.wrap(body)
    return Response.fromParts(parts, body1)
}
