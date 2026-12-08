// port-lint: source wasm/response.rs
package io.github.kotlinmania.reqwest.wasm.response

import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.decode
import io.github.kotlinmania.reqwest.error.statusCode
import io.github.kotlinmania.reqwest.error.wasm
import io.github.kotlinmania.reqwest.wasm.AbortGuard
import io.github.kotlinmania.reqwest.wasm.promise
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A Response to a submitted `Request`.
 */
public open class Response internal constructor(
    httpCtorArg: Response<Response>,
    public var abort: AbortGuard,
    // Boxed to save space (11 words to 1 word), and it's not accessed
    // frequently internally.
    public var url: Url,
) {
    public var http: Response<Response> = httpCtorArg
        internal set

    /**
     * Get the `StatusCode` of this `Response`.
     */
    public open fun status(): StatusCode = this.http.status()

    /**
     * Get the `Headers` of this `Response`.
     */
    public open fun headers(): HeaderMap = this.http.headers()

    /**
     * Get a mutable reference to the `Headers` of this `Response`.
     */
    public open fun headersMut(): HeaderMap = this.http.headersMut()

    /**
     * Get the content-length of this response, if known.
     *
     * Reasons it may not be known:
     *
     * - The server didn't send a `content - length` header.
     * - The response is compressed and automatically decoded (thus changing
     *   the actual decoded length).
     */
    public open fun contentLength(): ULong? {
        return ((((this.headers().get(CONTENT_LENGTH) ?: return null).toStr().ok() ?: return null)).toULongOrNull()?.let { Result.Ok<ULong, String>(it) } ?: Result.Err<ULong, String>("failed to parse ULong")).ok()
    }

    /**
     * Get the final `Url` of this `Response`.
     */
    public open fun url(): Url = this.url

    // It might not be possible to detect this in JS?
    // /// Get the HTTP `Version` of this `Response`.
    // @inline
    // pub fn version(&self) -> Version (
    // self.http.version()
    // )
    //

    /**
     * Try to deserialize the response body as JSON.
     */
    public open fun <T : DeserializeOwned> json(): Result<T> {
        val full = when (val tryResult = this.bytes()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        return fromSlice(full).mapErr(decode)
    }

    /**
     * Get the response text.
     */
    public open fun text(): Result<String> {
        val p = when (val tryResult = this.http.body().text().mapErr(wasm).mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        val jsVal = when (val tryResult = promise<JsValue>(p).mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        return when (val matchVal = jsVal.asString()) {
            null -> {
                RustResult.Err(decode("response.text isn't string"))
            }
            else -> {
                val s = matchVal
                RustResult.Ok(s)
            }
        }
    }

    /**
     * Get the response as bytes
     */
    public open fun bytes(): Result<Bytes> {
        val p = when (val tryResult = this.http.body().arrayBuffer().mapErr(wasm).mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        val bufJs = when (val tryResult = promise<JsValue>(p).mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        val buffer = Uint8Array.new(bufJs)
        val bytes = MutableList(buffer.length().toInt()) { 0 }
        buffer.copyTo(bytes)
        return RustResult.Ok(bytes.into())
    }

    /**
     * Convert the response into a `Stream` of `Bytes` from the body.
     */
    public open fun bytesStream(): Stream<Result<Bytes>> {
        val webResponse = this.http.intoBody()
        val abort = this.abort
        return when (val matchVal = webResponse.body()) {
            null -> {
                // If there's no body, return an empty stream.
                ((Box.pin(stream.empty()) as Any?) as Pin<Stream<Result<Bytes>>>)
            }
            else -> {
                val body = matchVal
                val body1 = ReadableStream.fromRaw(body.uncheckedInto())
                ((Box.pin(body1.intoStream().map(closure@{ bufJs ->
                    // Keep the abort guard alive as long as this stream is.
                    val abort = abort
                    val buffer = Uint8Array.new(when (val tryResult = bufJs.mapErr(wasm).mapErr(decode)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return@closure RustResult.Err(tryResult.errValue()) })
                    var bytes = MutableList(buffer.length().toInt()) { 0 }
                    buffer.copyTo(bytes)
                    RustResult.Ok(bytes.into())
                })) as Any?) as Pin<Stream<Result<Bytes>>>)
            }
        }
    }

    // util methods

    /**
     * Turn a response into an error if the server returned an error.
     */
    public open fun errorForStatus(): Result<Response> {
        val status = this.status()
        return if (status.isClientError() || status.isServerError()) {
            RustResult.Err(statusCode(this.url, status))
        } else {
            RustResult.Ok(this)
        }
    }

    /**
     * Turn a reference to a response into an error if the server returned an error.
     */
    public open fun errorForStatusRef(): Result<Response> {
        val status = this.status()
        return if (status.isClientError() || status.isServerError()) {
            RustResult.Err(statusCode(this.url.clone(), status))
        } else {
            RustResult.Ok(this)
        }
    }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Response").field("status", this.status()).field("headers", this.headers()).finish()
    }

    public companion object {
        public operator fun invoke(
            http: Response<Response>,
            abort: AbortGuard,
            url: Url,
        ): Response = Response(
            httpCtorArg = http,
            abort = abort,
            url = url,
        )

        public fun new(res: Response<Response>, url: Url, abort: AbortGuard): Response = Response(http = res, url = url, abort = abort)
    }
}
