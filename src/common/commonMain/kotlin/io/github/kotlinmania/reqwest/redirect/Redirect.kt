// port-lint: source redirect.rs
package io.github.kotlinmania.reqwest.redirect

import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.urlBadScheme
import io.github.kotlinmania.reqwest.header.AUTHORIZATION
import io.github.kotlinmania.reqwest.header.PROXY_AUTHORIZATION
import io.github.kotlinmania.reqwest.header.REFERER
import io.github.kotlinmania.reqwest.header.WWW_AUTHENTICATE
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.error.Error as StdError

// Redirect Handling
//
// By default, a `Client` will automatically handle HTTP redirects, having a
// maximum redirect chain of 10 hops. To customize this behavior, a
// `redirect.Policy` can be used with a `ClientBuilder`.

/**
 * A type that controls the policy on how to handle the following of redirects.
 *
 * The default value will catch redirect loops, and has a maximum of 10
 * redirects it will follow in a chain before returning an error.
 *
 * - `limited` can be used have the same as the default behavior, but adjust
 *   the allowed maximum redirect hops in a chain.
 * - `none` can be used to disable all redirect behavior.
 * - `custom` can be used to create a customized policy.
 */
public open class Policy(
    public var inner: PolicyKind,
) {
    /**
     * Apply this policy to a given [Attempt] to produce a [Action].
     *
     * # Note
     *
     * This method can be used together with `Policy.custom()`
     * to construct one `Policy` that wraps another.
     *
     * # Example
     *
     * ```kotlin
     * val custom = Policy.custom({ attempt ->
     *     println("${attempt.status()}, Location: ${attempt.url()}")
     *     Policy.default().redirect(attempt)
     * })
     * ```
     */
    public open fun redirect(attempt: Attempt): Action =
        when (val matchVal = this.inner) {
            is PolicyKind.Custom -> {
                val (custom) = matchVal
                custom(attempt)
            }
            is PolicyKind.Limit -> {
                val (max) = matchVal
                // The first URL in the previous is the initial URL and not a redirection. It needs to be excluded.
                if (attempt.previous.size > max) {
                    attempt.error(TooManyRedirects())
                } else {
                    attempt.follow()
                }
            }
            PolicyKind.None -> attempt.stop()
        }

    public open fun check(status: StatusCode, next: Url, previous: List<Url>): ActionKind = this.redirect(Attempt(status = status, next = next, previous = previous)).inner

    public open fun isDefault(): Boolean =
        run {
            val matchVal = this.inner
            when {
                matchVal is PolicyKind.Limit && matchVal.value == 10 -> true
                else -> false
            }
        }

    public open fun fmt(f: StringBuilder) {
        DebugTuple(f, "Policy").field(this.inner).finish()
    }

    public companion object {
        /**
         * Create a `Policy` with a maximum number of redirects.
         *
         * An `Error` will be returned if the max is reached.
         */
        public fun limited(max: Int): Policy = Policy(inner = PolicyKind.Limit(max))

        /**
         * Create a `Policy` that does not follow any redirect.
         */
        public fun none(): Policy = Policy(inner = PolicyKind.None)

        /**
         * Create a custom `Policy` using the passed function.
         *
         * # Note
         *
         * The default `Policy` handles a maximum loop
         * chain, but the custom variant does not do that for you automatically.
         * The custom policy should have some way of handling those.
         *
         * Information on the next request and previous requests can be found
         * on the [Attempt] argument passed to the closure.
         *
         * Actions can be conveniently created from methods on the
         * [Attempt].
         *
         * # Example
         *
         * ```kotlin
         * val custom = Policy.custom({ attempt ->
         *     if (attempt.previous().len() > 5) {
         *         attempt.error("too many redirects")
         *     } else if (attempt.url().hostStr() == "example.domain") {
         *         // prevent redirects to example.domain'
         *         attempt.stop()
         *     } else {
         *         attempt.follow()
         *     }
         * })
         * val client = Client.builder().redirect(custom).build().getOrElse { return Result.failure(it) }
         * ```
         *
         * [Attempt]: struct.Attempt.html
         */
        public fun custom(policy: (Attempt) -> Action): Policy = Policy(inner = PolicyKind.Custom(policy))

        public fun default(): Policy {
            // Keep `isDefault` in sync
            return Policy.limited(10)
        }
    }
}

/**
 * A type that holds information on the next request and previous requests
 * in redirect chain.
 */
public open class Attempt(
    public var status: StatusCode,
    public var next: Url,
    public var previous: List<Url>,
) {
    /**
     * Get the type of redirect.
     */
    public open fun status(): StatusCode = this.status

    /**
     * Get the next URL to redirect to.
     */
    public open fun url(): Url = this.next

    /**
     * Get the list of previous URLs that have already been requested in this chain.
     */
    public open fun previous(): List<Url> = this.previous

    /**
     * Returns an action meaning reqwest should follow the next URL.
     */
    public open fun follow(): Action = Action(inner = ActionKind.Follow)

    /**
     * Returns an action meaning reqwest should not follow the next URL.
     *
     * The 30x response will be returned as the `Ok` result.
     */
    public open fun stop(): Action = Action(inner = ActionKind.Stop)

    /**
     * Returns an action failing the redirect with an error.
     *
     * The `Error` will be returned for the result of the sent request.
     */
    public open fun error(error: StdError): Action = Action(inner = ActionKind.Error(error))

    public companion object
}

/**
 * An action to perform when a redirect status code is found.
 */
public open class Action(
    public var inner: ActionKind,
) {
    public companion object
}

public sealed class PolicyKind {
    public data class Custom(public var value: (Attempt) -> Action) : PolicyKind()
    public data class Limit(public var value: Int) : PolicyKind()
    public data object None : PolicyKind()

    public open fun fmt(f: StringBuilder) {
        when (this) {
            is PolicyKind.Custom -> f.append("Custom")
            is PolicyKind.Limit -> {
                val (max) = this as PolicyKind.Limit
                DebugTuple(f, "Limit").field(max).finish()
            }
            PolicyKind.None -> f.append("None")
        }
    }
}

// pub(crate)
public sealed class ActionKind {
    public data object Follow : ActionKind()
    public data object Stop : ActionKind()
    public data class Error(public var value: StdError) : ActionKind()
}

public fun removeSensitiveHeaders(headers: HeaderMap, next: Url, previous: List<Url>) {
    when (val matchVal = previous.last()) {
        null -> {}
        else -> {
            val previous1 = matchVal
            val crossHost = next.hostStr() != previous1.hostStr() || next.portOrKnownDefault() != previous1.portOrKnownDefault()
            if (crossHost) {
                headers.remove(AUTHORIZATION)
                headers.remove(COOKIE)
                headers.remove("cookie2")
                headers.remove(PROXY_AUTHORIZATION)
                headers.remove(WWW_AUTHENTICATE)
            }
        }
    }
}

public open class TooManyRedirects : StdError {
    public open fun fmt(f: StringBuilder) {
        f.append("too many redirects")
    }

    public companion object
}

public open class TowerRedirectPolicy(
    public var policy: Policy,
    public var referer: Boolean,
    public var urls: MutableList<Url>,
    public var httpsOnly: Boolean,
) : TowerPolicy<Body, io.github.kotlinmania.reqwest.error.Error> {
    public open fun clone(): TowerRedirectPolicy = TowerRedirectPolicy(policy, referer, urls, httpsOnly)

    public open fun withReferer(referer: Boolean): TowerRedirectPolicy {
        this.referer = referer
        return this
    }

    public open fun withHttpsOnly(httpsOnly: Boolean): TowerRedirectPolicy {
        this.httpsOnly = httpsOnly
        return this
    }

    public open fun redirect(attempt: TowerAttempt): Result<TowerAction, io.github.kotlinmania.reqwest.error.Error> {
        val previousUrl = Url.parse(attempt.previous().toString()).expect("Previous URL must be valid")
        val nextUrl =
            run {
                val matchVal = Url.parse(attempt.location().toString())
                when (matchVal) { is Result.Ok<*, *> -> {
                    val url = matchVal.okValue()
                    url
                }; is Result.Err<*, *> -> {
                    val e = matchVal.errValue()
                    return Result.Err<TowerAction, io.github.kotlinmania.reqwest.error.Error>(builder(e))
                } }
            }
        this.urls.add(previousUrl.clone())
        return when (val matchVal1 = this.policy.check(attempt.status(), nextUrl, this.urls)) {
            ActionKind.Follow -> {
                if (nextUrl.scheme() != "http" && nextUrl.scheme() != "https") {
                    return Result.Err<TowerAction, io.github.kotlinmania.reqwest.error.Error>(urlBadScheme(nextUrl))
                }
                if (this.httpsOnly && nextUrl.scheme() != "https") {
                    return Result.Err<TowerAction, io.github.kotlinmania.reqwest.error.Error>(io.github.kotlinmania.reqwest.error.redirect(urlBadScheme(nextUrl.clone()), nextUrl))
                }
                Result.Ok<TowerAction, io.github.kotlinmania.reqwest.error.Error>(TowerAction.Follow)
            }
            ActionKind.Stop -> Result.Ok<TowerAction, io.github.kotlinmania.reqwest.error.Error>(TowerAction.Stop)
            is ActionKind.Error -> {
                val (e1) = matchVal1
                Result.Err<TowerAction, io.github.kotlinmania.reqwest.error.Error>(io.github.kotlinmania.reqwest.error.redirect(e1, previousUrl))
            }
        }
    }

    public open fun onRequest(req: Request<Body>) {
        when (val matchVal = Url.parse(req.uri().toString())) {
            is Result.Ok<*, *> -> {
                val nextUrl = matchVal.okValue()
                removeSensitiveHeaders(req.headersMut(), nextUrl, this.urls)
                if (this.referer) {
                    when (val matchVal1 = this.urls.last()) {
                        null -> {}
                        else -> {
                            val previousUrl = matchVal1
                            when (val matchVal2 = makeReferer(nextUrl, previousUrl)) {
                                null -> {}
                                else -> {
                                    val v = matchVal2
                                    req.headersMut().insert(REFERER, v)
                                }
                            }
                        }
                    }
                }
            }
            else -> {}
        }
    }

    // This must be implemented to make 307 and 308 redirects work
    public open fun cloneBody(body: Body): Body? = body.tryClone()

    public companion object {
        public fun new(policy: Policy): TowerRedirectPolicy = TowerRedirectPolicy(policy = policy, referer = false, urls = mutableListOf(), httpsOnly = false)
    }
}

public fun makeReferer(next: Url, previous: Url): HeaderValue? {
    if (next.scheme() == "http" && previous.scheme() == "https") {
        return null
    }
    val referer = previous.clone()
    referer.setUsername("")
    referer.setPassword(null)
    referer.setFragment(null)
    return referer.asStr().parse().ok()
}
