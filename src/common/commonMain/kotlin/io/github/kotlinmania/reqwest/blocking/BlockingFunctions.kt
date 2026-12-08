package io.github.kotlinmania.reqwest.blocking

import io.github.kotlinmania.reqwest.blocking.client.Client
import io.github.kotlinmania.reqwest.blocking.response.Response
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * Shortcut method to quickly make a *blocking* `GET` request.
 *
 * **NOTE**: This function creates a new internal `Client` on each call,
 * and so should not be used if making many requests. Create a
 * [`Client`](./struct.Client.html) instead.
 *
 * # Examples
 *
 * ```kotlin
 * val body = reqwest.blocking.get("https://www.rust-lang.org").getOrElse { return Result.failure(it) }.text().getOrElse { return Result.failure(it) }
 * ```
 *
 * # Errors
 *
 * This function fails if:
 *
 * - the native TLS backend cannot be initialized,
 * - the supplied `Url` cannot be parsed,
 * - there was an error while sending request,
 * - a redirect loop was detected,
 * - the redirect limit was exhausted, or
 * - the total download time exceeds 30 seconds.
 */
public fun <T : IntoUrl> get(url: T): Result<Response> {
    return when (val tryResult = Client.builder().build()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }.get(url).send()
}
