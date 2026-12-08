// port-lint: source blocking/body.rs
package io.github.kotlinmania.reqwest.blocking.body

import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.body
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.copy
import io.github.kotlinmania.rustlang.core.mem.maybeuninit.MaybeUninit
import io.github.kotlinmania.rustlang.core.mem.transmuteWithLayouts
import io.github.kotlinmania.rustlang.core.ptr.mutptr.asRef
import io.github.kotlinmania.rustlang.core.ptr.mutptr.cast
import io.github.kotlinmania.rustlang.core.ptr.mutptr.len
import io.github.kotlinmania.rustlang.core.ptr.mutptr.read
import io.github.kotlinmania.rustlang.core.ptr.writeBytes
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.asMutPtr
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len

/**
 * The body of a `Request`.
 *
 * In most cases, this is not needed directly, as the
 * [`RequestBuilder.body`][builder] method uses `Into<Body>`, which allows
 * passing many things (like a string or vector of bytes).
 *
 * [builder]: ./struct.RequestBuilder.html#method.body
 */
public open class Body(
    public var kind: Kind,
) {
    /**
     * Returns the body as a byte slice if the body is already buffered in
     * memory. For streamed requests this method returns `None`.
     */
    public open fun asBytes(): List<UByte>? =
        when (val matchVal = this.kind) {
            is Kind.Reader -> null
            is Kind.Bytes -> {
                val (bytes) = matchVal
                bytes.asRef()
            }
        }

    /**
     * Converts streamed requests to their buffered equivalent and
     * returns a reference to the buffer. If the request is already
     * buffered, this has no effect.
     *
     * Be aware that for large requests this method is expensive
     * and may cause your program to run out of memory.
     */
    public open fun buffer(): Result<List<UByte>, Error> {
        return when (val matchVal = this.kind) {
            is Kind.Reader -> {
                val (reader, maybeLen) = matchVal
                var bytes =
                    if (maybeLen != null) {
                        val len = maybeLen
                        ArrayList(len.toInt())
                    } else {
                        mutableListOf()
                    }
                when (val tryResult = copy(reader, bytes).mapErr(builder)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<List<UByte>, Error>(tryResult.errValue()) }
                this.kind = Kind.Bytes(bytes.into())
                this.buffer()
            }
            is Kind.Bytes -> {
                val (bytes1) = matchVal
                Result.Ok<List<UByte>, Error>(bytes1.asRef())
            }
        }
    }

    public open fun len(): ULong? =
        when (val matchVal = this.kind) {
            is Kind.Reader -> {
                val (_, len) = matchVal
                len
            }
            is Kind.Bytes -> {
                val (bytes) = matchVal
                bytes.len().toULong()
            }
        }

    public open fun intoReader(): Reader =
        when (val matchVal = this.kind) {
            is Kind.Reader -> {
                val (r, _) = matchVal
                Reader.Reader(r)
            }
            is Kind.Bytes -> {
                val (b) = matchVal
                Reader.Bytes(Cursor.new(b))
            }
        }

    public open fun intoAsync(): Triple<Sender?, io.github.kotlinmania.reqwest.asyncimpl.body.Body, ULong?> =
        when (val matchVal = this.kind) {
            is Kind.Reader -> {
                val (read, len) = matchVal
                val (tx, rx) = mpsc.channel(0)
                val tx1 = Sender(body = Pair(read, len), tx = tx)
                Triple(tx1, io.github.kotlinmania.reqwest.asyncimpl.body.Body.stream(rx), len)
            }
            is Kind.Bytes -> {
                val (chunk) = matchVal
                val len1 = chunk.len().toULong()
                Triple(null, io.github.kotlinmania.reqwest.asyncimpl.body.Body.reusable(chunk), len1)
            }
        }

    public open fun tryClone(): Body? = this.kind.tryClone()?.let({ kind -> Body(kind = kind) })

    public companion object {
        /**
         * Instantiate a `Body` from a reader.
         *
         * # Note
         *
         * While allowing for many types to be used, these bodies do not have
         * a way to reset to the beginning and be reused. This means that when
         * encountering a 307 or 308 status code, instead of repeating the
         * request at the new location, the `Response` will be returned with
         * the redirect status code set.
         *
         * ```kotlin
         * val file = File.open("nationalSecrets.txt").getOrElse { return Result.failure(it) }
         * val body = Body.new(file)
         * ```
         *
         * If you have a set of bytes, like `String` or `List<UByte>`, using the
         * `From` implementations for `Body` will store the data in a manner
         * it can be reused.
         *
         * ```kotlin
         * val s = "A stringy body"
         * val body = Body.from(s)
         * ```
         */
        public fun <R : Read<R>> new(reader: R): Body = Body(kind = Kind.Reader(Box.from(reader), null))

        /**
         * Create a `Body` from a `Read` where the size is known in advance
         * but the data should not be fully loaded into memory. This will
         * set the `Content - Length` header and stream from the `Read`.
         *
         * ```kotlin
         * val file = File.open("aLargeFile.txt").getOrElse { return Result.failure(it) }
         * val fileSize = file.metadata().getOrElse { return Result.failure(it) }.len()
         * val body = Body.sized(file, fileSize)
         * ```
         */
        public fun <R : Read<R>> sized(reader: R, len: ULong): Body = Body(kind = Kind.Reader(Box.from(reader), len))

        public fun from(v: List<UByte>): Body = Body(kind = Kind.Bytes(v.into()))

        public fun from(s: String): Body = s.intoBytes().into()

        public fun fromUByteSlice(s: List<UByte>): Body = Body(kind = Kind.Bytes(Bytes.fromStatic(s)))

        public fun fromString(s: String): Body = s.encodeToByteArray().map { it.toUByte() }.into()

        public fun from(f: File): Body {
            val len = f.metadata().map({ m -> m.len() }).ok()
            return Body(kind = Kind.Reader(f, len))
        }

        public fun from(b: Bytes): Body = Body(kind = Kind.Bytes(b))
    }
}

public sealed class Kind {
    public data class Reader(public var field0: Read<*>, public var field1: ULong?) : Kind()
    public data class Bytes(public var value: Bytes) : Kind()

    public open fun tryClone(): Kind? =
        when (this) {
            is Kind.Reader -> null
            is Kind.Bytes -> {
                val (v) = this as Kind.Bytes
                Kind.Bytes(v.clone())
            }
        }

    public open fun fmt(f: StringBuilder) {
        when (this) {
            is Kind.Reader -> {
                val (_, v) = this as Kind.Reader
                DebugStruct(f, "Reader").field("length", DebugLength(v)).finish()
            }
            is Kind.Bytes -> {
                val (v1) = this as Kind.Bytes
                f.append((v1).toString())
            }
        }
    }
}

public open class DebugLength(
    public var value: ULong?,
) {
    public var field0: ULong?
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(f: StringBuilder) {
        when (val matchVal = this.value!!) {
            null -> f.append("Unknown")
            else -> {
                val len = matchVal
                f.append((len).toString())
            }
        }
    }

    public companion object
}

public sealed class Reader : Read<Reader> {
    public data class Reader(public var value: Read<*>) : Reader()
    public class Bytes internal constructor(valueCtorArg: Cursor<Bytes>) : Reader() {
        public var value: Cursor<Bytes> = valueCtorArg
            internal set

        public operator fun component1(): Cursor<Bytes> = this.value

        public fun copy(value: Cursor<Bytes> = this.value): Bytes = Bytes(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Bytes) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Cursor<Bytes>,
            ): Bytes = Bytes(
                valueCtorArg = value,
            )
        }
    }

    public override fun read(buf: MutableList<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.error.Error> =
        when (this) {
            is Reader.Reader -> {
                val (rdr) = this as Reader.Reader
                rdr.read(buf)
            }
            is Reader.Bytes -> {
                val (rdr1) = this as Reader.Bytes
                rdr1.read(buf)
            }
        }
}

public open class Sender internal constructor(
    public var body: Pair<Read<*>, ULong?>,
    txCtorArg: mpsc.Sender<Result<Bytes, Abort>>,
) {
    public var tx: mpsc.Sender<Result<Bytes, Abort>> = txCtorArg
        internal set

    // A `Future` that may do blocking read calls.
    // As a `Future`, this integrates easily with `wait.timeout`.
    public open fun send(): Future<Result<Unit, Error>> = sendFuture(this)

    public companion object {
        public operator fun invoke(
            body: Pair<Read<*>, ULong?>,
            tx: mpsc.Sender<Result<Bytes, Abort>>,
        ): Sender = Sender(
            body = body,
            txCtorArg = tx,
        )
    }
}

public open class Abort : io.github.kotlinmania.rustlang.core.error.Error {
    public open fun fmt(f: StringBuilder) {
        f.append("abort request body")
    }

    public companion object {
        public fun typeLayout(): TypeLayout<Abort> =
            object : TypeLayout<Abort> {
                override val alignBytes: Long = 1L
                override val sizeBytes: Long = 0L
                override fun readNative(addr: Long): Abort =
                    Abort()
                override fun writeNative(addr: Long, value: Abort) {
                }
                override fun readBytes(buf: ByteArray, offset: Int): Abort =
                    Abort()
                override fun writeBytes(buf: ByteArray, offset: Int, value: Abort) {
                }
            }
    }
}

public fun sendFuture(sender: Sender): Result<Unit, Error> {
    val conLen = sender.body.second
    val cap = minOf((sender.body.second ?: 8192uL), 8192)
    var written = 0
    val buf = BytesMut.zeroed(cap.toInt())
    buf.clear()
    val body = sender.body.first
    // Put in an option so that it can be consumed on error to call abort()
    var tx: mpsc.Sender<Result<Bytes, Abort>>? = sender.tx
    while (true) {
        if (written == conLen) {
            // Written up to content-length, so stop.
            return Result.Ok<Unit, Error>(Unit)
        }
        // The input stream is read only if the buffer is empty so
        // that there is only one read in the buffer at any time.
        //
        // We need to know whether there is any data to send before
        // we check the transmission channel (with pollReady below)
        // because sometimes the receiver disappears as soon as it
        // considers the data is completely transmitted, which may
        // be true.
        //
        // The use case is a web server that closes its
        // input stream as soon as the data received is valid JSON.
        // This behaviour is questionable, but it exists and the
        // fact is that there is actually no remaining data to read.
        if (buf.isEmpty()) {
            if (buf.capacity() == buf.len()) {
                buf.reserve(8192)
                // zero out the reserved memory
                val uninit = buf.spareCapacityMut()
                val uninitLen = uninit.len()
                run {
                    writeBytes(uninit.asMutPtr().cast(), 0, uninitLen, typeLayoutT = PrimitiveLayouts.U8)
                }
            }
            val bytes = transmuteWithLayouts<MutableList<MaybeUninit<UByte>>, MutableList<UByte>>(buf.spareCapacityMut(), UnresolvedTypeLayout<MutableList<MaybeUninit<UByte>>>(), UnresolvedTypeLayout<MutableList<UByte>>())
            run {
                val matchVal = body.read(bytes)
                when {
                    matchVal is Result.Ok<*, *> && matchVal.okValue() == 0 -> {
                        val okValueVal = matchVal.okValue()
                        // The buffer was empty and nothing's left to
                        // read. Return.
                        return Result.Ok<Unit, Error>(Unit)
                    }
                    matchVal is Result.Ok<*, *> -> {
                        val n = matchVal.okValue()
                        run {
                            buf.advanceMut(n)
                        }
                    }
                    else -> {
                        val e = matchVal.errValue()
                        (tx.also { tx = null } ?: error("tx only taken on error")).clone().trySend(Result.Err<Unit, Error>(Abort()))
                        return Result.Err<Unit, Error>(body(e))
                    }
                }
            }
        }
        // The only way to get here is when the buffer is not empty.
        // We can check the transmission channel
        val bufLen = buf.len().toULong()
        when (val tryResult = (tx ?: error("tx only taken on error")).send(Result.Ok<Unit, Error>(buf.split().freeze())).mapErr(body)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Unit, Error>(tryResult.errValue()) }
        written += bufLen
    }
}
