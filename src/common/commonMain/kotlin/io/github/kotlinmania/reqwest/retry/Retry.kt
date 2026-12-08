// port-lint: source retry.rs
package io.github.kotlinmania.reqwest.retry

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// Retry requests
//
// A `Client` has the ability to retry requests, by sending additional copies
// to the server if a response is considered retryable.
//
// The [Builder] makes it easier to configure what requests to retry, along
// with including best practices by default, such as a retry budget.
//
// # Defaults
//
// The default retry behavior of a `Client` is to only retry requests where an
// error or low-level protocol NACK is encountered that is known to be safe to
// retry. Note however that providing a specific retry policy will override
// the default, and you will need to explicitly include that behavior.
//
// All policies default to including a retry budget that permits 20% extra
// requests to be sent.
//
// # Scoped
//
// A client's retry policy is scoped. That means that the policy doesn't
// apply to all requests, but only those within a user-defined scope.
//
// Since all policies include a budget by default, it doesn't make sense to
// apply it on _all_ requests. Rather, the retry history applied by a budget
// should likely only be applied to the same host.
//
// # Classifiers
//
// A retry policy needs to be configured with a classifier that determines
// if a request should be retried. Knowledge of the destination server's
// behavior is required to make a safe classifier. **Requests should not be
// retried** if the server cannot safely handle the same request twice, or if
// it causes side effects.
//
// Some common properties to check include if the request method is
// idempotent, or if the response status code indicates a transient error.

public typealias Future = Ready<Unit>

/**
 * Builder to configure retries
 *
 * Construct with [forHost].
 */
public open class Builder(
    // backoff: Backoff,
    public var budget: Float?,
    public var classifier: Classifier,
    public var maxRetriesPerRequest: UInt,
    public var scope: Scoped,
) {
    // ===== impl Builder =====

    /**
     * Set no retry budget.
     *
     * Sets that no budget will be enforced. This could also be considered
     * to be an infinite budget.
     *
     * This is NOT recommended. Disabling the budget can make your system more
     * susceptible to retry storms.
     */
    public open fun noBudget(): Builder {
        this.budget = null
        return this
    }

    /**
     * Sets the max extra load the budget will allow.
     *
     * Think of the amount of requests your client generates, and how much
     * load that puts on the server. This option configures as a percentage
     * how much extra load is allowed via retries.
     *
     * For example, if you send 1,000 requests per second, setting a maximum
     * extra load value of `0.3` would allow 300 more requests per second
     * in retries. A value of `2.5` would allow 2,500 more requests.
     *
     * # Panics
     *
     * The `extraPercent` value must be within reasonable values for a
     * percentage. This method will panic if it is less than `0.0`, or greater
     * than `1000.0`.
     */
    public open fun maxExtraLoad(extraPercent: Float): Builder {
        check(extraPercent >= 0.0f)
        check(extraPercent <= 1000.0f)
        this.budget = extraPercent
        return this
    }

    // pub fn maxReplayBody

    /**
     * Set the max retries allowed per request.
     *
     * For each logical (initial) request, only retry up to `max` times.
     *
     * This value is used in combination with a token budget that is applied
     * to all requests. Even if the budget would allow more requests, this
     * limit will prevent. Likewise, the budget may prevent retrying up to
     * `max` times. This setting prevents a single request from consuming
     * the entire budget.
     *
     * Default is currently 2 retries.
     */
    public open fun maxRetriesPerRequest(max: UInt): Builder {
        this.maxRetriesPerRequest = max
        return this
    }

    /**
     * Provide a classifier to determine if a request should be retried.
     *
     * # Example
     *
     * ```kotlin
     * builder.classifyFn({ reqRep ->
     *     run {
     *         val matchVal = Pair(reqRep.method(), reqRep.status())
     *         when {
     *             matchVal.first == Method.GET && matchVal.second != null && matchVal.second == StatusCode.SERVICE_UNAVAILABLE -> {
     *                 reqRep.retryable()
     *             }
     *             else -> reqRep.success()
     *         }
     *     }
     * })
     * ```
     */
    public open fun classifyFn(func: (ReqRep) -> Action): Builder = this.classify(Classify.ClassifyFn(func))

    /**
     * Provide a classifier to determine if a request should be retried.
     */
    public open fun classify(classifier: Classify): Builder {
        this.classifier = Classify.Classifier.Dyn(classifier)
        return this
    }

    public open fun intoPolicy(): Policy {
        val budget = this.budget?.let({ p -> Budget.new(Duration.fromSecs(10), 10, p) })
        return Policy(budget = budget, classifier = this.classifier, maxRetriesPerRequest = this.maxRetriesPerRequest, retryCnt = 0u, scope = this.scope)
    }

    public companion object {
        /**
         * Create a scoped retry policy.
         *
         * For a more convenient constructor, see [forHost].
         */
        public fun scoped(scope: Scope): Builder = Builder(budget = 0.2, classifier = Classify.Classifier.Never, maxRetriesPerRequest = 2u, scope = Scope.Scoped.Dyn(scope))

        public fun default(): Builder = Builder(budget = null, classifier = Classify.Classifier.ProtocolNacks, maxRetriesPerRequest = 2u, scope = Scope.Scoped.Unscoped)
    }
}

/**
 * The internal type that we convert the builder into, that implements
 * tower.retry.Policy privately.
 */
public open class Policy(
    public var budget: Budget?,
    public var classifier: Classifier,
    public var maxRetriesPerRequest: UInt,
    public var retryCnt: UInt,
    public var scope: Scoped,
) {
    public open fun clone(): Policy = Policy(budget, classifier, maxRetriesPerRequest, retryCnt, scope)

    public companion object
}

// @derive(Debug)
// struct Backoff;

/**
 * Create a retry builder with a request scope.
 *
 * To provide a scope that isn't a closure, use the more general
 * [Builder.scoped].
 */
public fun <S> forHost(host: S): Builder = scoped({ req -> host == req.uri().host().unwrapOr("") })

/**
 * Create a retry policy that will never retry any request.
 *
 * This is useful for disabling the `Client`s default behavior of retrying
 * protocol nacks.
 */
public fun never(): Builder = scoped({ false }).noBudget()

public fun scoped(func: (Req) -> Boolean): Builder = Builder.scoped(Scope.ScopeFn(func))

// ===== internal ======
public typealias Req = Request<Body>

public fun <B> Policy.retry(req: Req, result: Result<Response<B>>): Ready<Unit>? =
    when (this.classifier.classify(req, result)) {
        Classify.Action.Success -> {
            trace("shouldn't retry!")
            when (val matchVal = this.budget) {
                null -> {}
                else -> {
                    val budget = matchVal
                    budget.deposit()
                }
            }
            null
        }
        Classify.Action.Retryable -> {
            trace("could retry!")
            if ((this.budget?.let({ b -> b.withdraw() }) ?: true)) {
                this.retryCnt += 1u
                Future.ready(Unit)
            } else {
                debug("retryable but could not withdraw from budget")
                null
            }
        }
    }

public fun <B> Policy.cloneRequest(req: Req): Req? {
    if (this.retryCnt > 0u && !this.scope.appliesTo(req)) {
        return null
    }
    if (this.retryCnt >= this.maxRetriesPerRequest) {
        trace("max_retries_per_request hit")
        return null
    }
    val body = (req.body().tryClone() ?: return null)
    val new = Request.new(body)
    new.methodMut() = req.method().clone()
    new.uriMut() = req.uri().clone()
    new.versionMut() = req.version()
    new.headersMut() = req.headers().clone()
    new.extensionsMut() = req.extensions().clone()
    return new
}

public fun isRetryableError(err: Error): Boolean {
    // pop the reqwest.Error
    val err2 =
        when (val matchVal = err.source()) {
            null -> {
                return false
            }
            else -> {
                val err1 = matchVal
                err1
            }
        }
    // pop the legacy.Error
    val err4 =
        when (val matchVal1 = err2.source()) {
            null -> {
                return false
            }
            else -> {
                val err3 = matchVal1
                err3
            }
        }
    when (val matchVal2 = err4.source()) {
        null -> {}
        else -> {
            val cause = matchVal2
            when (val matchVal3 = cause.downcastRef<ConnectionError>()) {
                null -> {}
                else -> {
                    val err5 = matchVal3
                    trace("determining if HTTP/3 error {err} can be retried")
                    // Note: Does h3 provide an API for checking the error?
                    return err5.toString() == "timeout"
                }
            }
        }
    }
    when (val matchVal4 = err4.source()) {
        null -> {}
        else -> {
            val cause1 = matchVal4
            when (val matchVal5 = cause1.downcastRef<Error>()) {
                null -> {}
                else -> {
                    val err6 = matchVal5
                    // They sent us a graceful shutdown, try with a new connection!
                    if (err6.isGoAway() && err6.isRemote() && err6.reason() == Reason.NO_ERROR) {
                        return true
                    }
                    // REFUSED_STREAM was sent from the server, which is safe to retry.
                    // https://www.rfc-editor.org/rfc/rfc9113.html#section-8.7-3.2
                    if (err6.isReset() && err6.isRemote() && err6.reason() == Reason.REFUSED_STREAM) {
                        return true
                    }
                }
            }
        }
    }
    return false
}

public interface Scope {
    public fun appliesTo(req: Req): Boolean
}

// I think scopes likely make the most sense being to hosts.
// If that's the case, then it should probably be easiest to check for
// the host. Perhaps also considering the ability to add more things
// to scope off in the future...
// For Future Whoever: making a blanket impl for any closure sounds nice,
// but it causes inference issues at the call site. Every closure would
// need to include `: ReqRep` in the arguments.
//
// An alternative is to make things like `ScopeFn`. Slightly more annoying,
// but also more forwards-compatible. :shrug:
public open class ScopeFn<F>(
    public var value: F,
) : Scope {
    public var field0: F
        get() = value
        set(v) {
            value = v
        }

    public override fun appliesTo(req: Req): Boolean = (this.value)(req)

    public companion object
}

public sealed class Scoped {
    public data object Unscoped : Scoped()
    public data class Dyn(public var value: Scope) : Scoped()

    public open fun appliesTo(req: Req): Boolean {
        val ret =
            when (this) {
                Scoped.Unscoped -> true
                is Dyn -> {
                    val (s) = this as Dyn
                    s.appliesTo(req)
                }
            }
        trace("retry in scope: {ret}")
        return ret
    }

    public open fun fmt(f: StringBuilder) {
        when (this) {
            Scoped.Unscoped -> f.append("Unscoped")
            is Dyn -> f.append("Scoped")
        }
    }
}

public interface Classify {
    public fun classify(reqRep: ReqRep): Action
}

// For Future Whoever: making a blanket impl for any closure sounds nice,
// but it causes inference issues at the call site. Every closure would
// need to include `: ReqRep` in the arguments.
//
// An alternative is to make things like `ClassifyFn`. Slightly more
// annoying, but also more forwards-compatible. :shrug:
public open class ClassifyFn<F>(
    public var value: F,
) : Classify {
    public var field0: F
        get() = value
        set(v) {
            value = v
        }

    public override fun classify(reqRep: ReqRep): Action = (this.value)(reqRep)

    public companion object
}

public open class ReqRep internal constructor(
    field0CtorArg: Req,
    field1CtorArg: RustResult<StatusCode, Error>,
) {
    public var field0: Req = field0CtorArg
        internal set

    public var field1: RustResult<StatusCode, Error> = field1CtorArg
        internal set

    public open fun method(): Method = this.field0.method()

    public open fun uri(): Uri = this.field0.uri()

    public open fun status(): StatusCode? = this.field1.ok()

    public open fun error(): io.github.kotlinmania.rustlang.core.error.Error? = this.field1.asRef().err().map({ e -> e })

    public open fun retryable(): Action = Action.Retryable

    public open fun success(): Action = Action.Success

    public open fun isProtocolNack(): Boolean = this.field1.asRef().err().map({ e -> isRetryableError(e) }).unwrapOr(false)

    public companion object {
        public operator fun invoke(
            field0: Req,
            field1: RustResult<StatusCode, Error>,
        ): ReqRep = ReqRep(
            field0CtorArg = field0,
            field1CtorArg = field1,
        )
    }
}

public sealed class Action {
    public data object Success : Action()
    public data object Retryable : Action()

    private fun kmDiscriminant(): Int =
        when (this) {
        Success -> 0
        Retryable -> 1
        }

    public fun toByte(): Byte = kmDiscriminant().toByte()

    public fun toUByte(): UByte = kmDiscriminant().toUByte()

    public fun toShort(): Short = kmDiscriminant().toShort()

    public fun toUShort(): UShort = kmDiscriminant().toUShort()

    public fun toInt(): Int = kmDiscriminant()

    public fun toUInt(): UInt = kmDiscriminant().toUInt()

    public fun toLong(): Long = kmDiscriminant().toLong()

    public fun toULong(): ULong = kmDiscriminant().toULong()
}

public sealed class Classifier {
    public data object Never : Classifier()
    public data object ProtocolNacks : Classifier()
    public data class Dyn(public var value: Classify) : Classifier()

    public open fun <B> classify(req: Req, res: RustResult<Response<B>, Error>): Action {
        val reqRep = ReqRep(req, res.asRef().map({ r -> r.status() }))
        return when (this) {
            Classifier.Never -> Action.Success
            Classifier.ProtocolNacks -> {
                if (reqRep.isProtocolNack()) {
                    Action.Retryable
                } else {
                    Action.Success
                }
            }
            is Dyn -> {
                val (c) = this as Dyn
                c.classify(reqRep)
            }
        }
    }

    public open fun fmt(f: StringBuilder) {
        when (this) {
            Classifier.Never -> f.append("Never")
            Classifier.ProtocolNacks -> f.append("ProtocolNacks")
            is Dyn -> f.append("Classifier")
        }
    }
}
