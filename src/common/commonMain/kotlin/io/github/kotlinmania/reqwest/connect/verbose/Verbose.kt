// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.verbose

import io.github.kotlinmania.reqwest.connect.AsyncConnWithInfo
import io.github.kotlinmania.reqwest.connect.BoxConn
import io.github.kotlinmania.reqwest.connect.TlsInfoFactory
import io.github.kotlinmania.reqwest.tls.TlsInfo
import io.github.kotlinmania.reqwest.util.Escape
import io.github.kotlinmania.reqwest.util.fastRandom
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.mem.get
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public val OFF: Wrapper = Wrapper(false)

public open class Wrapper(
    public var value: Boolean,
) {
    public var field0: Boolean
        get() = value
        set(v) {
            value = v
        }

    public open fun clone(): Wrapper = Wrapper(value)

    public open fun <T : AsyncConnWithInfo<T>> wrap(conn: T): BoxConn =
        if (this.value && logEnabled(Level.Trace)) {
            Verbose(id = fastRandom().toUInt(), inner = conn)
        } else {
            conn
        }

    public companion object
}

public open class Verbose<T>(
    public var id: UInt,
    public var inner: T,
) {
    public companion object
}

public fun <T> Verbose<T>.connected(): Connected where T : Connection, T : Read<T>, T : Write<T> = this.inner.connected()

public fun <T> Verbose<T>.pollRead(cx: Context, buf: ReadBufCursor): Poll<Result<Unit, Error>> where T : Read<T>, T : Write<T> {
    // Note: This _does_ forget the `init` len, so it could result in
    // re-initializing twice. Needs upstream support, perhaps.
    // SAFETY: Passing to a ReadBuf will never de-initialize any bytes.
    val vbuf = ReadBuf.uninit(buf.asMut())
    return run {
        val matchVal = Pin.new(this.inner).pollRead(cx, vbuf.unfilled())
        when {
            matchVal is Poll.Ready<*> && matchVal.value is Result.Ok<*, *> -> {
                val okValueVal = matchVal.value.okValue()
                trace("{:08x} read: {:?}", this.id, Escape.new(vbuf.filled()))
                val len = vbuf.filled().len()
                // SAFETY: The two cursors were for the same buffer. What was
                // filled in one is safe in the other.
                run {
                    buf.advance(len)
                }
                Poll.Ready(Result.Ok(Unit))
            }
            matchVal is Poll.Ready<*> && matchVal.value is Result.Err<*, *> -> {
                val e = matchVal.value.errValue()
                Poll.Ready(Result.Err(e))
            }
            else -> Poll.Pending
        }
    }
}

public fun <T> Verbose<T>.pollWrite(cx: Context, buf: List<UByte>): Poll<Result<Int, Error>> where T : Read<T>, T : Write<T> =
    run {
        val matchVal = Pin.new(this.inner).pollWrite(cx, buf)
        when {
            matchVal is Poll.Ready<*> && matchVal.value is Result.Ok<*, *> -> {
                val n = matchVal.value.okValue()
                trace("{:08x} write: {:?}", this.id, Escape.new(((buf).subList(0, n))))
                Poll.Ready(Result.Ok(n))
            }
            matchVal is Poll.Ready<*> && matchVal.value is Result.Err<*, *> -> {
                val e = matchVal.value.errValue()
                Poll.Ready(Result.Err(e))
            }
            else -> Poll.Pending
        }
    }

public fun <T> Verbose<T>.pollWriteVectored(cx: Context, bufs: List<IoSlice>): Poll<Result<Int, Error>> where T : Read<T>, T : Write<T> =
    run {
        val matchVal = Pin.new(this.inner).pollWriteVectored(cx, bufs)
        when {
            matchVal is Poll.Ready<*> && matchVal.value is Result.Ok<*, *> -> {
                val nwritten = matchVal.value.okValue()
                trace("{:08x} write (vectored): {:?}", this.id, Vectored(bufs = bufs, nwritten = nwritten))
                Poll.Ready(Result.Ok(nwritten))
            }
            matchVal is Poll.Ready<*> && matchVal.value is Result.Err<*, *> -> {
                val e = matchVal.value.errValue()
                Poll.Ready(Result.Err(e))
            }
            else -> Poll.Pending
        }
    }

public fun <T> Verbose<T>.isWriteVectored(): Boolean where T : Read<T>, T : Write<T> = this.inner.isWriteVectored()

public fun <T> Verbose<T>.pollFlush(cx: Context): Poll<Result<Unit, Error>> where T : Read<T>, T : Write<T> = Pin.new(this.inner).pollFlush(cx)

public fun <T> Verbose<T>.pollShutdown(cx: Context): Poll<Result<Unit, Error>> where T : Read<T>, T : Write<T> = Pin.new(this.inner).pollShutdown(cx)

public fun <T : TlsInfoFactory> Verbose<T>.tlsInfo(): TlsInfo? = this.inner.tlsInfo()

public open class Vectored(
    public var bufs: List<IoSlice>,
    public var nwritten: Int,
) {
    public open fun fmt(f: StringBuilder) {
        var left = this.nwritten
        for (buf in this.bufs.iter()) {
            if (left == 0) {
                break
            }
            val n = minOf(left, buf.len())
            Escape.new(buf[0 until n]).fmt(f)
            left -= n
        }
    }

    public companion object
}
