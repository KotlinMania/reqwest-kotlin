// port-lint: source error.rs
package io.github.kotlinmania.reqwest.error

import io.github.kotlinmania.reqwest.StatusCode
import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.util.Escape
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.error.Error as StdError
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A `Result` alias where the `Err` case is `reqwest.Error`.
 */
public typealias Result<T> = io.github.kotlinmania.rustlang.core.result.Result<T, Error>

/**
 * The Errors that may occur when processing a `Request`.
 *
 * Note: Errors may include the full URL used to make the `Request`. If the URL
 * contains sensitive information (e.g. an API key as a query parameter), be
 * sure to remove it ([`withoutUrl`](Error.withoutUrl))
 */
public open class Error(
    public var inner: Inner,
) : StdError {
    /**
     * Returns a possible URL related to this error.
     *
     * # Examples
     *
     * ```kotlin
     * // displays last stop of a redirect loop
     * val response = get("http://site.with.redirect.loop")
     * if (response is Err) {
     *     val (e) = response
     *     if (e.isRedirect()) {
     *         when (val matchVal = e.url()) {
     *             null -> {}
     *             else -> {
     *                 val finalStop = matchVal
     *                 println("redirect loop at $finalStop")
     *             }
     *         }
     *     }
     * }
     * ```
     */
    public open fun url(): Url? = this.inner.url

    /**
     * Returns a mutable reference to the URL related to this error
     *
     * This is useful if you need to remove sensitive information from the URL
     * (e.g. an API key in the query), but do not want to remove the URL
     * entirely.
     */
    public open fun urlMut(): Url? = this.inner.url

    /**
     * Add a url related to this error (overwriting any existing)
     */
    public open fun withUrl(url: Url): Error {
        this.inner.url = url
        return this
    }

    public open fun ifNoUrl(f: () -> Url): Error {
        if (this.inner.url == null) {
            this.inner.url = f()
        }
        return this
    }

    /**
     * Strip the related url from this error (if, for example, it contains
     * sensitive information)
     */
    public open fun withoutUrl(): Error {
        this.inner.url = null
        return this
    }

    /**
     * Returns true if the error is from a type Builder.
     */
    public open fun isBuilder(): Boolean =
        when (this.inner.kind) {
            Kind.Builder -> true
            else -> false
        }

    /**
     * Returns true if the error is from a `RedirectPolicy`.
     */
    public open fun isRedirect(): Boolean =
        when (this.inner.kind) {
            Kind.Redirect -> true
            else -> false
        }

    /**
     * Returns true if the error is from `Response.errorForStatus`.
     */
    public open fun isStatus(): Boolean =
        when (val matchVal = this.inner.kind) {
            is Kind.Status -> true
            else -> false
        }

    /**
     * Returns true if the error is related to a timeout.
     */
    public open fun isTimeout(): Boolean {
        var source = this.source()
        while (source != null) {
            val err = source
            if (err.isMatch<TimedOut>()) {
                return true
            }
            when (val matchVal = err.downcastRef<Error>()) {
                null -> {}
                else -> {
                    val hyperErr = matchVal
                    if (hyperErr.isTimeout()) {
                        return true
                    }
                }
            }
            when (val matchVal1 = err.downcastRef<io.github.kotlinmania.rustlang.core.error.Error>()) {
                null -> {}
                else -> {
                    val io = matchVal1
                    if (io.kind() == ErrorKind.TimedOut) {
                        return true
                    }
                }
            }
            source = err.source()
        }
        return false
    }

    /**
     * Returns true if the error is related to the request
     */
    public open fun isRequest(): Boolean =
        when (this.inner.kind) {
            Kind.Request -> true
            else -> false
        }

    /**
     * Returns true if the error is related to connect
     */
    public open fun isConnect(): Boolean {
        var source = this.source()
        while (source != null) {
            val err = source
            when (val matchVal = err.downcastRef<Error>()) {
                null -> {}
                else -> {
                    val hyperErr = matchVal
                    if (hyperErr.isConnect()) {
                        return true
                    }
                }
            }
            source = err.source()
        }
        return false
    }

    /**
     * Returns true if the error is related to the request or response body
     */
    public open fun isBody(): Boolean =
        when (this.inner.kind) {
            Kind.Body -> true
            else -> false
        }

    /**
     * Returns true if the error is related to decoding the response's body
     */
    public open fun isDecode(): Boolean =
        when (this.inner.kind) {
            Kind.Decode -> true
            else -> false
        }

    /**
     * Returns the status code, if the error was generated from a response.
     */
    public open fun status(): StatusCode? =
        when (val matchVal = this.inner.kind) {
            is Kind.Status -> {
                val (code, _) = matchVal
                code
            }
            else -> null
        }

    /**
     * Returns true if the error is related to a protocol upgrade request
     */
    public open fun isUpgrade(): Boolean =
        when (this.inner.kind) {
            Kind.Upgrade -> true
            else -> false
        }

    // private
    public open fun intoIo(): io.github.kotlinmania.rustlang.core.error.Error = io.github.kotlinmania.rustlang.core.error.Error.new(ErrorKind.Other, this)

    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "reqwest::Error")
        builder.field("kind", this.inner.kind)
        when (val matchVal = this.inner.url) {
            null -> {}
            else -> {
                val url = matchVal
                builder.field("url", url.asStr())
            }
        }
        when (val matchVal1 = this.inner.source) {
            null -> {}
            else -> {
                val source = matchVal1
                builder.field("source", source)
            }
        }
        builder.finish()
    }

    public open fun fmtDisplay(f: StringBuilder) {
        when (val matchVal = this.inner.kind) {
            Kind.Builder -> f.append("builder error")
            Kind.Request -> f.append("error sending request")
            Kind.Body -> f.append("request or response body error")
            Kind.Decode -> f.append("error decoding response body")
            Kind.Redirect -> f.append("error following redirect")
            Kind.Upgrade -> f.append("error upgrading connection")
            is Kind.Status -> {
                val (code, reason) = matchVal
                val prefix =
                    if (code.isClientError()) {
                        "HTTP status client error"
                    } else {
                        check(code.isServerError())
                        "HTTP status server error"
                    }
                if (reason != null) {
                    val reason1 = reason
                    f.append("$prefix (${code.asStr()} ${Escape.new(reason1.encodeToByteArray().map { it.toUByte() })})")
                } else {
                    f.append("$prefix ($code)")
                }
            }
        }
        when (val matchVal1 = this.inner.url) {
            null -> {}
            else -> {
                val url = matchVal1
                f.append(" for url ($url)")
            }
        }
    }

    public open fun source(): StdError? = this.inner.source?.let({ e -> e })

    public companion object {
        public fun new(kind: Kind, source: BoxError?): Error = Error(inner = Inner(kind = kind, source = source?.let(Into::into), url = null))
    }
}

public typealias BoxError = StdError

public open class Inner(
    public var kind: Kind,
    public var source: BoxError?,
    public var url: Url?,
) {
    public companion object
}

/**
 * Converts from external types to reqwest's
 * internal equivalents.
 *
 * Currently only is used for `tower.timeout.error.Elapsed`.
 */
public fun castToInternalError(error: BoxError): BoxError =
    if (error.isMatch<Elapsed>()) {
        ((TimedOut() as Any?) as BoxError)
    } else {
        error
    }

public sealed class Kind {
    public data object Builder : Kind()
    public data object Request : Kind()
    public data object Redirect : Kind()
    public data class Status(public var field0: StatusCode, public var field1: ReasonPhrase?) : Kind()
    public data object Body : Kind()
    public data object Decode : Kind()
    public data object Upgrade : Kind()
}

// constructors
public fun builder(e: BoxError): Error = Error.new(Kind.Builder, e)

public fun body(e: BoxError): Error = Error.new(Kind.Body, e)

public fun decode(e: BoxError): Error = Error.new(Kind.Decode, e)

public fun request(e: BoxError): Error = Error.new(Kind.Request, e)

public fun redirect(e: BoxError, url: Url): Error = Error.new(Kind.Redirect, e).withUrl(url)

public fun statusCode(url: Url, status: StatusCode, reason: ReasonPhrase?): Error = Error.new(Kind.Status(status, reason), null).withUrl(url)

public fun urlBadScheme(url: Url): Error = Error.new(Kind.Builder, BadScheme()).withUrl(url)

public fun urlInvalidUri(url: Url): Error = Error.new(Kind.Builder, "Parsed Url is not a valid Uri").withUrl(url)

public fun upgrade(e: BoxError): Error = Error.new(Kind.Upgrade, e)

// io.Error helpers
public fun decodeIo(e: io.github.kotlinmania.rustlang.core.error.Error): Error =
    if (e.getRef().map({ r -> r.isMatch<Error>() }).unwrapOr(false)) {
        e.intoInner().expect("io::Error::get_ref was Some(_)").downcast<Error>().expect("StdError::is() was true")
    } else {
        decode(e)
    }

// internal Error "sources"
public open class TimedOut : StdError {
    public open fun fmt(f: StringBuilder) {
        f.append("operation timed out")
    }

    public companion object
}

public open class BadScheme : StdError {
    public open fun fmt(f: StringBuilder) {
        f.append("URL scheme is not allowed")
    }

    public companion object
}
