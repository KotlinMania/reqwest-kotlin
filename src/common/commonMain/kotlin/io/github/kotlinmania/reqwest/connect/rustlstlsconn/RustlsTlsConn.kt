// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.rustlstlsconn

import io.github.kotlinmania.reqwest.tls.TlsInfo
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public fun RustlsTlsConn<TokioIo<TokioIo<TcpStream>>>.connected(): Connected =
    if (this.inner.inner().getRef().second.alpnProtocol() == "h2".encodeToByteArray()) {
        this.inner.inner().getRef().first.inner().connected().negotiatedH2()
    } else {
        this.inner.inner().getRef().first.inner().connected()
    }

public fun <T> RustlsTlsConn<T>.pollRead(cx: Context, buf: ReadBufCursor): Poll<Result<Unit>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Read.pollRead(thisRef.inner, cx, buf)
}

public fun <T> RustlsTlsConn<T>.pollWrite(cx: Context, buf: List<UByte>): Poll<Result<Int, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollWrite(thisRef.inner, cx, buf)
}

public fun <T> RustlsTlsConn<T>.pollWriteVectored(cx: Context, bufs: List<IoSlice>): Poll<Result<Int, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollWriteVectored(thisRef.inner, cx, bufs)
}

public fun <T> RustlsTlsConn<T>.isWriteVectored(): Boolean where T : AsyncRead, T : AsyncWrite = this.inner.isWriteVectored()

public fun <T> RustlsTlsConn<T>.pollFlush(cx: Context): Poll<Result<Unit, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollFlush(thisRef.inner, cx)
}

public fun <T> RustlsTlsConn<T>.pollShutdown(cx: Context): Poll<Result<Unit, Error>> where T : AsyncRead, T : AsyncWrite {
    val thisRef = this.project()
    return Write.pollShutdown(thisRef.inner, cx)
}

public fun <T> RustlsTlsConn<T>.tlsInfo(): TlsInfo? = this.inner.tlsInfo()
