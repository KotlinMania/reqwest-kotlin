// port-lint: source into_url.rs
package io.github.kotlinmania.reqwest.intourl

import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.urlBadScheme
import io.github.kotlinmania.reqwest.error.urlInvalidUri
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A trait to try to convert some type into a `Url`.
 *
 * This trait is "sealed", such that only types within reqwest can
 * implement it.
 */
public interface IntoUrl : IntoUrlSealed

public interface IntoUrlSealed {
    public fun intoUrl(): Result<Url>

    public fun asStr(): String
}

public fun Url.intoUrl(): Result<Url> =
    if (this.hasHost()) {
        RustResult.Ok(this)
    } else {
        RustResult.Err(urlBadScheme(this))
    }

public fun Url.asStr(): String = this.asRef()

public fun String.intoUrl(): Result<Url> {
    return when (val tryResult = Url.parse(this).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }.intoUrl()
}

public fun String.asStr(): String = this

public fun tryUri(url: Url): Result<Uri> = url.asStr().parse().mapErr({ urlInvalidUri(url.clone()) })
