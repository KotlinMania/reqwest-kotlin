// port-lint: source blocking/wait.rs
package io.github.kotlinmania.reqwest.blocking.wait

import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.task.wake.Waker
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.std.thread.current
import io.github.kotlinmania.rustlang.std.thread.current.currentId

public fun <F, I, E> timeout(fut: F, timeout: Duration?): Result<I, Waited<E>> where F : Future<Result<I, E>> {
    enter()
    val deadline =
        timeout?.let({ d ->
            trace("wait at most {d:?}")
            Instant.now() + d
        })
    val thread = ThreadWaker(current())
    // Arc shouldn't be necessary, since `Thread` is reference counted internally,
    // but let's just stay safe for now.
    val waker = Waker.from(thread)
    val cx = Context.fromWaker(waker)
    pinMut(fut)
    while (true) {
        run {
            val matchVal = fut.asMut().poll(cx)
            when {
                matchVal is Poll.Ready<*> && matchVal.value is Result.Ok<*, *> -> {
                    val value = matchVal.value.okValue()
                    return Result.Ok<I, Waited<E>>(value)
                }
                matchVal is Poll.Ready<*> && matchVal.value is Result.Err<*, *> -> {
                    val err = matchVal.value.errValue()
                    return Result.Err<I, Waited<E>>(Waited.Inner(err))
                }
                else -> Unit
            }
        }
        if (deadline != null) {
            val deadline1 = deadline
            val now = Instant.now()
            if (now >= deadline1) {
                trace("wait timeout exceeded")
                return Result.Err<I, Waited<E>>(Waited.TimedOut(io.github.kotlinmania.reqwest.error.TimedOut))
            }
            trace("({:?}) park timeout {:?}", currentId(), deadline1 - now)
            parkTimeout(deadline1 - now)
        } else {
            trace("({:?}) park without timeout", currentId())
            park()
        }
    }
}

public sealed class Waited<E> {
    public data class TimedOut<E>(public var value: io.github.kotlinmania.reqwest.error.TimedOut) : Waited<E>()
    public data class Inner<E>(public var value: E) : Waited<E>()
}

public open class ThreadWaker(
    public var value: Thread,
) : Wake {
    public var field0: Thread
        get() = value
        set(v) {
            value = v
        }

    public open fun wake() {
        this.wakeByRef()
    }

    public open fun wakeByRef() {
        this.value.unpark()
    }

    public companion object
}

public fun enter() {
    // Check we aren't already in a runtime
    run {}
}
