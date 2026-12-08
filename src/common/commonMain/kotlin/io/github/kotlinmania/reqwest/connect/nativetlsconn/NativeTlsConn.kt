// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.nativetlsconn

import io.github.kotlinmania.reqwest.tls.TlsInfo
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public fun NativeTlsConn<TokioIo<TokioIo<TcpStream>>>.connected(): Connected {
    val connected = this.inner.inner().getRef().getRef().getRef().inner().connected()
    return run {
        val matchVal = this.inner.inner().getRef().negotiatedAlpn().ok()
        when {
            matchVal != null && matchVal != null && matchVal == "h2".encodeToByteArray() -> {
                val alpnProtocol = matchVal
                connected.negotiatedH2()
            }
            else -> connected
        }
    }
}

public fun <T> NativeTlsConn<T>.pollRead(cx: Context, buf: ReadBufCursor): Poll<Result<Unit>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Read.pollRead(thisRef.inner, cx, buf)
}

public fun <T> NativeTlsConn<T>.pollWrite(cx: Context, buf: List<UByte>): Poll<Result<Int, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollWrite(thisRef.inner, cx, buf)
}

public fun <T> NativeTlsConn<T>.pollWriteVectored(cx: Context, bufs: List<IoSlice>): Poll<Result<Int, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollWriteVectored(thisRef.inner, cx, bufs)
}

public fun <T> NativeTlsConn<T>.isWriteVectored(): Boolean where T : AsyncRead, T : AsyncWrite = this.inner.isWriteVectored()

public fun <T> NativeTlsConn<T>.pollFlush(cx: Context): Poll<Result<Unit, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollFlush(thisRef.inner, cx)
}

public fun <T> NativeTlsConn<T>.pollShutdown(cx: Context): Poll<Result<Unit, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollShutdown(thisRef.inner, cx)
}

public fun <T> NativeTlsConn<T>.tlsInfo(): TlsInfo? = this.inner.tlsInfo()
