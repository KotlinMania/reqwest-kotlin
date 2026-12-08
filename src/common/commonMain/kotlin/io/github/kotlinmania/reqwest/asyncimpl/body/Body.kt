// port-lint: source async_impl/body.rs
package io.github.kotlinmania.reqwest.asyncimpl.body

import io.github.kotlinmania.reqwest.error.TimedOut
import io.github.kotlinmania.reqwest.error.body
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.time.Duration

/**
 * An asynchronous request body.
 */
public open class Body(
    public var inner: Inner,
) : HttpBody {
    /**
     * Returns a reference to the internal data of the `Body`.
     *
     * `None` is returned, if the underlying data is a stream.
     */
    public open fun asBytes(): List<UByte>? =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (bytes) = matchVal
                bytes.asRef()
            }
            is Inner.Streaming -> null
        }

    public open fun tryClone(): Body? =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (chunk) = matchVal
                Body.reusable(chunk.clone())
            }
            is Inner.Streaming -> null
        }

    public open fun contentLength(): ULong? =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (bytes) = matchVal
                bytes.len().toULong()
            }
            is Inner.Streaming -> {
                val (body) = matchVal
                body.sizeHint().exact()
            }
        }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Body").finish()
    }

    public open fun pollFrame(cx: Context): Poll<Result<Frame<Bytes>, io.github.kotlinmania.reqwest.error.Error>?> =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (bytes) = matchVal
                val out = bytes.splitOff(0)
                if (out.isEmpty()) {
                    Poll.Ready(null)
                } else {
                    Poll.Ready(Result.Ok(Body.Frame.data(out)))
                }
            }
            is Inner.Streaming -> {
                val (body) = matchVal
                Poll.Ready(ready(Pin.new(body).pollFrame(cx)).map({ optChunk -> optChunk.mapErr(body) }))
            }
        }

    public open fun sizeHint(): SizeHint =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (bytes) = matchVal
                SizeHint.withExact(bytes.len().toULong())
            }
            is Inner.Streaming -> {
                val (body) = matchVal
                body.sizeHint()
            }
        }

    public open fun isEndStream(): Boolean =
        when (val matchVal = this.inner) {
            is Inner.Reusable -> {
                val (bytes) = matchVal
                bytes.isEmpty()
            }
            is Inner.Streaming -> {
                val (body) = matchVal
                body.isEndStream()
            }
        }

    public companion object {
        /**
         * Wrap a futures `Stream` in a box inside `Body`.
         *
         * # Example
         *
         * ```kotlin
         * import futuresutil.stream.iter
         *
         * val chunks: List<Result<Error>> = mutableListOf(Result.success("hello"), Result.success(" "), Result.success("world"))
         * val stream = iter(chunks)
         * val body = Body.wrapStream(stream)
         * ```
         *
         * # Optional
         *
         * This requires the `stream` feature to be enabled.
         */
        public fun <S> wrapStream(stream: S): Body where S : TryStream = Body.stream(stream)

        public fun <S> stream(stream: S): Body where S : TryStream {
            val body = BodyExt.boxed(StreamBody.new(SyncStream.new(stream.mapOk({ d -> Frame.data(Bytes.from(d)) }).mapErr(Into::into))))
            return Body(inner = Inner.Streaming(body))
        }

        public fun empty(): Body = Body.reusable(Bytes.new())

        public fun reusable(chunk: Bytes): Body = Body(inner = Inner.Reusable(chunk))

        /**
         * Wrap a [HttpBody] in a box inside `Body`.
         *
         * # Example
         *
         * ```kotlin
         * val content = "hello,world!".toString()
         * val body = Body.wrap(content)
         * ```
         */
        public fun <B> wrap(inner: B): Body where B : HttpBody {
            val boxed = IntoBytesBody(inner = inner).mapErr(Into::into).boxed()
            return Body(inner = Inner.Streaming(boxed))
        }

        public fun default(): Body = Body.empty()

        //
        // impl From<hyper.Body> for Body (
        // @inline
        // fn from(body: hyper.Body) -> Body (
        // Self (
        // inner: Inner.Streaming (
        // body: Box.pin(WrapHyper(body)),
        // ),
        // )
        // )
        // )
        //
        public fun from(bytes: Bytes): Body = Body.reusable(bytes)

        public fun from(vec: List<UByte>): Body = Body.reusable(vec.into())

        public fun fromUByteSlice(s: List<UByte>): Body = Body.reusable(Bytes.fromStatic(s))

        public fun from(s: String): Body = Body.reusable(s.into())

        public fun fromString(s: String): Body = s.encodeToByteArray().map { it.toUByte() }.into()

        public fun from(file: File): Body = Body.wrapStream(ReaderStream.new(file))
    }
}

public sealed class Inner {
    public data class Reusable(public var value: Bytes) : Inner()
    public class Streaming internal constructor(valueCtorArg: BoxBody<Bytes, Error>) : Inner() {
        public var value: BoxBody<Bytes, Error> = valueCtorArg
            internal set

        public operator fun component1(): BoxBody<Bytes, Error> = this.value

        public fun copy(value: BoxBody<Bytes, Error> = this.value): Streaming = Streaming(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Streaming) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: BoxBody<Bytes, Error>,
            ): Streaming = Streaming(
                valueCtorArg = value,
            )
        }
    }
}

// ===== impl TotalTimeoutBody =====
public fun <B> totalTimeout(body: B, timeout: Pin<Sleep>): TotalTimeoutBody<B> = TotalTimeoutBody(inner = body, timeout = timeout)

public fun <B> withReadTimeout(body: B, timeout: Duration): ReadTimeoutBody<B> = ReadTimeoutBody(inner = body, sleep = null, timeout = timeout)

public fun <B> TotalTimeoutBody<B>.pollFrame(cx: Context): Poll<Result<Frame<Data>, io.github.kotlinmania.reqwest.error.Error>?> where B : Body {
    val thisRef = this.project()
    when (val matchVal = thisRef.timeout.asMut().poll(cx)) {
        is Poll.Ready<*> -> {
            return Poll.Ready(Result.Err(body(TimedOut)))
        }
        else -> {}
    }
    return Poll.Ready(ready(thisRef.inner.pollFrame(cx)).map({ optChunk -> optChunk.mapErr(body) }))
}

public fun <B> TotalTimeoutBody<B>.sizeHint(): SizeHint where B : Body = this.inner.sizeHint()

public fun <B> TotalTimeoutBody<B>.isEndStream(): Boolean where B : Body = this.inner.isEndStream()

public fun <B> ReadTimeoutBody<B>.pollFrame(cx: Context): Poll<Result<Frame<Data>, io.github.kotlinmania.reqwest.error.Error>?> where B : Body {
    val thisRef = this.project()
    // Start the `Sleep` if not active.
    val sleepPinned =
        when (val matchVal = thisRef.sleep.asMut().asPinMut()) {
            null -> {
                thisRef.sleep.set(sleep(thisRef.timeout))
                thisRef.sleep.asMut().asPinMut().unwrap()
            }
            else -> {
                val some = matchVal
                some
            }
        }
    // Error if the timeout has expired.
    when (val matchVal1 = sleepPinned.poll(cx)) {
        is Poll.Ready<*> -> {
            return Poll.Ready(Result.Err(body(TimedOut)))
        }
        else -> {}
    }
    val item = ready(thisRef.inner.pollFrame(cx)).map({ optChunk -> optChunk.mapErr(body) })
    // a ready frame means timeout is reset
    thisRef.sleep.set(null)
    return Poll.Ready(item)
}

public fun <B> ReadTimeoutBody<B>.sizeHint(): SizeHint where B : Body = this.inner.sizeHint()

public fun <B> ReadTimeoutBody<B>.isEndStream(): Boolean where B : Body = this.inner.isEndStream()

public typealias ResponseBody = BoxBody<Bytes, Error>

public fun <B> boxed(body: B): ResponseBody where B : Body = body.mapErr(::boxErr).boxed()

public fun <B> response(body: B, deadline: Pin<Sleep>?, readTimeout: Duration?): ResponseBody where B : Body =
    run {
        val matchVal = Pair(deadline, readTimeout)
        when {
            matchVal.first != null && matchVal.second != null -> {
                val total = matchVal.first
                val read = matchVal.second
                val body1 = withReadTimeout(body, read).mapErr(::boxErr)
                totalTimeout(body1, total).mapErr(::boxErr).boxed()
            }
            matchVal.first != null && matchVal.second == null -> {
                val total1 = matchVal.first
                totalTimeout(body, total1).mapErr(::boxErr).boxed()
            }
            matchVal.first == null && matchVal.second != null -> {
                val read1 = matchVal.second
                withReadTimeout(body, read1).mapErr(::boxErr).boxed()
            }
            else -> body.mapErr(::boxErr).boxed()
        }
    }

public fun boxErr(err: Error): Error = err

// We can't use `mapFrame()` because that loses the hint data (for good reason).
// But we aren't transforming the data.
public fun <B> IntoBytesBody<B>.pollFrame(cx: Context): Poll<Result<Frame<Bytes>, Error>?> where B : Body =
    when (val matchVal = ready(this.project().inner.pollFrame(cx))) {
        is Result.Ok<*, *> -> {
            val f = matchVal.okValue()
            Poll.Ready(Result.Ok(f.mapData(Into::into)))
        }
        is Result.Err<*, *> -> {
            val e = matchVal.errValue()
            Poll.Ready(Result.Err(e))
        }
        null -> Poll.Ready(null)
    }

public fun <B> IntoBytesBody<B>.sizeHint(): SizeHint where B : Body = this.inner.sizeHint()

public fun <B> IntoBytesBody<B>.isEndStream(): Boolean where B : Body = this.inner.isEndStream()
