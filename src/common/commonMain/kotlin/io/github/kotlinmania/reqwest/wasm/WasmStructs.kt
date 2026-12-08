package io.github.kotlinmania.reqwest.wasm

import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.wasm
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A guard that cancels a fetch request when dropped.
 */
public open class AbortGuard internal constructor(
    public var ctrl: AbortController,
    timeoutCtorArg: Pair<JsValue, Closure<() -> Unit>>?,
) : AutoCloseable {
    public var timeout: Pair<JsValue, Closure<() -> Unit>>? = timeoutCtorArg
        internal set

    override fun close() {
        this.drop()
    }

    public open fun signal(): AbortSignal = this.ctrl.signal()

    public open fun timeout(timeout: Duration) {
        val ctrl = this.ctrl.clone()
        val abort = Closure.once({ ctrl.abortWithReason("reqwest::errors::TimedOut".into()) })
        val timeout1 = setTimeout(abort.asRef().uncheckedRef<Function>(), timeout.asMillis().tryInto().expect("timeout"))
        when (val matchVal = this.timeout.replace(Pair(timeout1, abort))) {
            null -> {}
            else -> {
                val id = matchVal.first
                clearTimeout(id)
            }
        }
    }

    public open fun drop() {
        this.ctrl.abort()
        when (val matchVal = this.timeout.also { this.timeout = null }) {
            null -> {}
            else -> {
                val id = matchVal.first
                clearTimeout(id)
            }
        }
    }

    public companion object {
        public operator fun invoke(
            ctrl: AbortController,
            timeout: Pair<JsValue, Closure<() -> Unit>>?,
        ): AbortGuard = AbortGuard(
            ctrl = ctrl,
            timeoutCtorArg = timeout,
        )

        public fun new(): Result<AbortGuard> {
            return RustResult.Ok(AbortGuard(ctrl = when (val tryResult = AbortController.new().mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }, timeout = null))
        }
    }
}
