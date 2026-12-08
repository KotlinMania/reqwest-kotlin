// port-lint: source async_impl/upgrade.rs
package io.github.kotlinmania.reqwest.asyncimpl.upgrade

import io.github.kotlinmania.reqwest.asyncimpl.response.Response
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * An upgraded HTTP connection.
 */
public open class Upgraded internal constructor(
    innerCtorArg: TokioIo<Upgraded>,
) : AsyncRead, AsyncWrite {
    public var inner: TokioIo<Upgraded> = innerCtorArg
        internal set

    public open fun pollRead(cx: Context, buf: ReadBuf): Poll<Result<Unit, Error>> = Pin.new(this.inner).pollRead(cx, buf)

    public open fun pollWrite(cx: Context, buf: List<UByte>): Poll<Result<Int, Error>> = Pin.new(this.inner).pollWrite(cx, buf)

    public open fun pollWriteVectored(cx: Context, bufs: List<IoSlice>): Poll<Result<Int, Error>> = Pin.new(this.inner).pollWriteVectored(cx, bufs)

    public open fun pollFlush(cx: Context): Poll<Result<Unit, Error>> = Pin.new(this.inner).pollFlush(cx)

    public open fun pollShutdown(cx: Context): Poll<Result<Unit, Error>> = Pin.new(this.inner).pollShutdown(cx)

    public open fun isWriteVectored(): Boolean = this.inner.isWriteVectored()

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Upgraded").finish()
    }

    public companion object {
        public operator fun invoke(
            inner: TokioIo<Upgraded>,
        ): Upgraded = Upgraded(
            innerCtorArg = inner,
        )

        public fun from(inner: Upgraded): Upgraded = Upgraded(inner = TokioIo.new(inner))
    }
}

/**
 * Consumes the response and returns a future for a possible HTTP upgrade.
 */
public fun Response.upgrade(): Result<Upgraded> = on(this.res).map(Upgraded::from).mapErr(io.github.kotlinmania.reqwest.error.upgrade)
