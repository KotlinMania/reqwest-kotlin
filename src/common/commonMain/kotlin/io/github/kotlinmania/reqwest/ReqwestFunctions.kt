package io.github.kotlinmania.reqwest

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.asyncimpl.request.RequestBuilder
import io.github.kotlinmania.reqwest.asyncimpl.response.Response
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * Shortcut method to quickly make a `GET` request.
 *
 * See also the methods on the [`reqwest.Response`](./struct.Response.html)
 * type.
 *
 * **NOTE**: This function creates a new internal `Client` on each call,
 * and so should not be used if making many requests. Create a
 * [`Client`](./struct.Client.html) instead.
 *
 * # Examples
 *
 * ```kotlin
 * val body = get("https://www.rust-lang.org").getOrElse { return Result.failure(it) }.text().getOrElse { return Result.failure(it) }
 * ```
 *
 * # Errors
 *
 * This function fails if:
 *
 * - native TLS backend cannot be initialized
 * - supplied `Url` cannot be parsed
 * - there was an error while sending request
 * - redirect limit was exhausted
 */
public fun <T : IntoUrl> get(url: T): Result<Response> {
    return when (val tryResult = Client.builder().build()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }.get(url).send()
}

public fun assertImpls() {
    fun <T> assertSend() {}
    fun <T> assertSync() {}
    fun <T> assertClone() {}
    assertSend<Client>()
    assertSync<Client>()
    assertClone<Client>()
    assertSend<Request>()
    assertSend<RequestBuilder>()
    run {
        assertSend<Response>()
    }
    assertSend<Error>()
    assertSync<Error>()
    assertSend<Body>()
    assertSync<Body>()
}
