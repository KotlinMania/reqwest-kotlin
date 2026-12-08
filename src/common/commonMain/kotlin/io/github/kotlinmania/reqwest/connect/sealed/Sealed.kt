// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.sealed

import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public open class Unnameable(
    public var value: Uri,
) {
    public var field0: Uri
        get() = value
        set(v) {
            value = v
        }

    public companion object
}

public fun Conn.connected(): Connected {
    val connected = this.inner.connected().proxy(this.isProxy)
    return if (this.tlsInfo) {
        when (val matchVal = this.inner.tlsInfo()) {
            null -> {
                connected
            }
            else -> {
                val tlsInfo = matchVal
                connected.extra(tlsInfo)
            }
        }
    } else {
        connected
    }
}

public fun Conn.pollRead(cx: Context, buf: ReadBufCursor): Poll<Result<Unit, Error>> {
    val thisRef = this.project()
    return Read.pollRead(thisRef.inner, cx, buf)
}

public fun Conn.pollWrite(cx: Context, buf: List<UByte>): Poll<Result<Int, Error>> {
    val thisRef = this.project()
    return Write.pollWrite(thisRef.inner, cx, buf)
}

public fun Conn.pollWriteVectored(cx: Context, bufs: List<IoSlice>): Poll<Result<Int, Error>> {
    val thisRef = this.project()
    return Write.pollWriteVectored(thisRef.inner, cx, bufs)
}

public fun Conn.isWriteVectored(): Boolean = this.inner.isWriteVectored()

public fun Conn.pollFlush(cx: Context): Poll<Result<Unit, Error>> {
    val thisRef = this.project()
    return Write.pollFlush(thisRef.inner, cx)
}

public fun Conn.pollShutdown(cx: Context): Poll<Result<Unit, Error>> {
    val thisRef = this.project()
    return Write.pollShutdown(thisRef.inner, cx)
}
