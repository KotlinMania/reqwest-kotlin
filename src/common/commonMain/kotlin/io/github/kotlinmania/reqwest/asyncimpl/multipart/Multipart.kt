// port-lint: source async_impl/multipart.rs
package io.github.kotlinmania.reqwest.asyncimpl.multipart

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.rustlang.alloc.borrow.Cow
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.reqwest.util.fastRandom as random
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// multipart/form-data

/**
 * An async multipart/form-data request.
 */
public open class Form internal constructor(
    innerCtorArg: FormParts<Part>,
) {
    public var inner: FormParts<Part> = innerCtorArg
        internal set

    /**
     * Get the boundary that this form will use.
     */
    public open fun boundary(): String = this.inner.boundary()

    /**
     * Add a data field with supplied name and value.
     *
     * # Examples
     *
     * ```kotlin
     * val form = Form.new().text("username", "seanmonstar").text("password", "secret")
     * ```
     */
    public open fun text(name: String, value: String): Form = this.part(name, Part.text(value))

    /**
     * Adds a file field.
     *
     * The path will be used to try to guess the filename and mime.
     *
     * # Examples
     *
     * ```kotlin
     * val form = Form.new().file("key", "/path/to/file").getOrElse { return Result.failure(it) }
     * ```
     *
     * # Errors
     *
     * Errors when the file cannot be opened.
     */
    public open fun file(name: String, path: Path): Result<Form, Error> {
        return Result.Ok<Form, Error>(this.part(name, when (val tryResult = Part.file(path)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Form, Error>(tryResult.errValue()) }))
    }

    /**
     * Adds a customized Part.
     */
    public open fun part(name: String, part: Part): Form = this.withInner({ inner -> inner.part(name, part) })

    /**
     * Configure this `Form` to percent-encode using the `path - segment` rules.
     */
    public open fun percentEncodePathSegment(): Form = this.withInner({ inner -> inner.percentEncodePathSegment() })

    /**
     * Configure this `Form` to percent-encode using the `attr - char` rules.
     */
    public open fun percentEncodeAttrChars(): Form = this.withInner({ inner -> inner.percentEncodeAttrChars() })

    /**
     * Configure this `Form` to skip percent-encoding
     */
    public open fun percentEncodeNoop(): Form = this.withInner({ inner -> inner.percentEncodeNoop() })

    /**
     * Consume this instance and transform into an instance of Body for use in a request.
     */
    public open fun stream(): Body {
        if (this.inner.fields.isEmpty()) {
            return Body.empty()
        }
        return Body.stream(this.intoStream())
    }

    /**
     * Produce a stream of the bytes in this `Form`, consuming it.
     */
    public open fun intoStream(): Stream<Result<Bytes, io.github.kotlinmania.reqwest.error.Error>> {
        if (this.inner.fields.isEmpty()) {
            val emptyStream: Pin<Stream<Result<Bytes, io.github.kotlinmania.reqwest.error.Error>>> = Box.pin(stream.empty())
            return emptyStream
        }
        // create initial part to init reduce chain
        val (name, part) = this.inner.fields.remove(0)
        val start = ((Box.pin(this.partStream(name, part)) as Any?) as Pin<Stream<Result<Bytes>>>)
        val fields = this.inner.takeFields()
        // for each field, chain an additional stream
        val stream =
            fields.intoIter().fold(start, { memo, (name1, part1) ->
                val partStream = this.partStream(name1, part1)
                ((Box.pin(memo.chain(partStream)) as Any?) as Pin<Stream<Result<Bytes>>>)
            })
        // append special ending boundary
        val last = stream.once(Future.ready(RustResult.Ok("--${this.boundary()}--\r\n".into())))
        return Box.pin(stream.chain(last))
    }

    /**
     * Generate a hyper.Body stream for a single Part instance of a Form request.
     */
    public open fun partStream(name: String, part: Part): Stream<RustResult<Bytes, io.github.kotlinmania.reqwest.error.Error>> {
        // start with boundary
        val boundary = stream.once(Future.ready(RustResult.Ok("--${this.boundary()}\r\n".into())))
        // append headers
        val header =
            stream.once(Future.ready(RustResult.Ok(run {
                val h = this.inner.percentEncoding.encodeHeaders(name, part.meta)
                h.extendFromSlice("\r\n\r\n".encodeToByteArray())
                h.into()
            })))
        // then append form data followed by terminating CRLF
        return boundary.chain(header).chain(part.value.intoDataStream()).chain(stream.once(Future.ready(RustResult.Ok("\r\n".into()))))
    }

    public open fun computeLength(): ULong? = this.inner.computeLength()

    public open fun withInner(func: (FormParts<Part>) -> FormParts<Part>): Form = Form(inner = func(this.inner))

    public open fun fmt(f: StringBuilder) {
        this.inner.fmtFields("Form", f)
    }

    public companion object {
        public operator fun invoke(
            inner: FormParts<Part>,
        ): Form = Form(
            innerCtorArg = inner,
        )

        // ===== impl Form =====
        public fun default(): Form = Form.new()

        /**
         * Creates a new async Form without any content.
         */
        public fun new(): Form = Form(inner = FormParts.new())
    }
}

/**
 * A field in a multipart form.
 */
public open class Part(
    public var meta: PartMetadata,
    public var value: Body,
    public var bodyLength: ULong?,
) : PartProps {
    // ===== impl Part =====

    /**
     * Tries to set the mime of this part.
     */
    public open fun mimeStr(mime: String): Result<Part> {
        return RustResult.Ok<Part, Error>(this.mime(when (val tryResult = mime.parse().mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Part, Error>(tryResult.errValue()) }))
    }

    // Re-export when mime 0.4 is available, with split MediaType/MediaRange.
    public open fun mime(mime: Mime): Part = this.withInner({ inner -> inner.mime(mime) })

    /**
     * Sets the filename, builder style.
     */
    public open fun fileName(filename: String): Part = this.withInner({ inner -> inner.fileName(filename) })

    /**
     * Sets custom headers for the part.
     */
    public open fun headers(headers: HeaderMap): Part = this.withInner({ inner -> inner.headers(headers) })

    public open fun withInner(func: (PartMetadata) -> PartMetadata): Part = this.copy(meta = func(this.meta))

    public open fun fmt(f: StringBuilder) {
        val dbg = DebugStruct(f, "Part")
        dbg.field("value", this.value)
        this.meta.fmtFields(dbg)
        dbg.finish()
    }

    public override fun valueLen(): ULong? =
        if (this.bodyLength != null) {
            this.bodyLength
        } else {
            this.value.contentLength()
        }

    public override fun metadata(): PartMetadata = this.meta

    public companion object {
        /**
         * Makes a text parameter.
         */
        public fun text(value: String): Part {
            val body =
                when (value) {
                    is Cow.Borrowed<*, *> -> {
                        val (slice) = value
                        Body.from(slice)
                    }
                    is Cow.Owned<*, *> -> {
                        val (string) = value
                        Body.from(string)
                    }
                }
            return Part.new(body, null)
        }

        /**
         * Makes a new parameter from arbitrary bytes.
         */
        public fun bytes(value: List<UByte>): Part {
            val body =
                when (value) {
                    is Cow.Borrowed<*, *> -> {
                        val (slice) = value
                        Body.from(slice)
                    }
                    is Cow.Owned<*, *> -> {
                        val (vec) = value
                        Body.from(vec)
                    }
                }
            return Part.new(body, null)
        }

        /**
         * Makes a new parameter from an arbitrary stream.
         */
        public fun stream(value: Body): Part = Part.new(value, null)

        /**
         * Makes a new parameter from an arbitrary stream with a known length. This is particularly
         * useful when adding something like file contents as a stream, where you can know the content
         * length beforehand.
         */
        public fun streamWithLength(value: Body, length: ULong): Part = Part.new(value, length)

        /**
         * Makes a file parameter.
         *
         * # Errors
         *
         * Errors when the file cannot be opened.
         */
        public fun file(path: Path): RustResult<Part, Error> {
            val path1 = path
            val fileName = path1.fileName().map({ filename -> filename.toStringLossy().intoOwned() })
            val ext = path1.extension().andThen({ ext -> ext.toStr() }).unwrapOr("")
            val mime = fromExt(ext).firstOrOctetStream()
            val file = when (val tryResult = File.open(path1)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Part, Error>(tryResult.errValue()) }
            val len = file.metadata().map({ m -> m.len() }).ok()
            val field =
                when (len) {
                    null -> Part.stream(file)
                    else -> {
                        val len1 = len
                        Part.streamWithLength(file, len1)
                    }
                }.mime(mime)
            return RustResult.Ok<Part, Error>(if (fileName != null) {
                val fileName1 = fileName
                field.fileName(fileName1)
            } else {
                field
            })
        }

        public fun new(value: Body, bodyLength: ULong?): Part = Part(meta = PartMetadata.new(), value = value, bodyLength = bodyLength)
    }
}

public open class FormParts<P>(
    public var boundary: String,
    public var computedHeaders: MutableList<List<UByte>>,
    public var fields: MutableList<Pair<String, P>>,
    public var percentEncoding: PercentEncoding,
) {
    // ===== impl FormParts =====
    public open fun boundary(): String = this.boundary

    /**
     * Adds a customized Part.
     */
    public open fun part(name: String, part: P): FormParts<P> {
        this.fields.add(Pair(name, part))
        return this
    }

    /**
     * Configure this `Form` to percent-encode using the `path - segment` rules.
     */
    public open fun percentEncodePathSegment(): FormParts<P> {
        this.percentEncoding = PercentEncoding.PathSegment
        return this
    }

    /**
     * Configure this `Form` to percent-encode using the `attr - char` rules.
     */
    public open fun percentEncodeAttrChars(): FormParts<P> {
        this.percentEncoding = PercentEncoding.AttrChar
        return this
    }

    /**
     * Configure this `Form` to skip percent-encoding
     */
    public open fun percentEncodeNoop(): FormParts<P> {
        this.percentEncoding = PercentEncoding.NoOp
        return this
    }

    // If predictable, computes the length the request will have
    // The length should be predictable if only String and file fields have been added,
    // but not if a generic reader has been added;
    public open fun computeLength(): ULong? {
        var length = 0uL
        for ((name, field) in ArrayDeque(this.fields)) {
            run {
                val matchVal = field.valueLen()
                when {
                    matchVal != null -> {
                        val valueLength = matchVal
                        // We are constructing the header just to get its length. To not have to
                        // construct it again when the request is sent we cache these headers.
                        val header = this.percentEncoding.encodeHeaders(name, field.metadata())
                        val headerLength = header.size
                        this.computedHeaders.add(header)
                        // The additions mimic the format string out of which the field is constructed
                        // in Reader. Not the cleanest solution because if that format string is
                        // ever changed then this formula needs to be changed too which is not an
                        // obvious dependency in the code.
                        length += 2uL + this.boundary().len().toULong() + 2uL + headerLength.toULong() + 4uL + valueLength + 2uL
                    }
                    else -> { return null }
                }
            }
        }
        // If there is at least one field there is a special boundary for the very last field.
        if (!this.fields.isEmpty()) {
            length += 2uL + this.boundary().len().toULong() + 4uL
        }
        return length
    }

    /**
     * Take the fields vector of this instance, replacing with an empty vector.
     */
    public open fun takeFields(): List<Pair<String, P>> = replace(this.fields, mutableListOf())

    public open fun fmtFields(tyName: String, f: StringBuilder) {
        DebugStruct(f, tyName).field("boundary", this.boundary).field("parts", this.fields).finish()
    }

    public companion object {
        public fun <P> new(): FormParts<P> = FormParts(boundary = genBoundary(), computedHeaders = mutableListOf(), fields = mutableListOf(), percentEncoding = PercentEncoding.PathSegment)
    }
}

public open class PartMetadata(
    public var mime: Mime?,
    public var fileName: String?,
    public var headers: HeaderMap,
) {
    // ===== impl PartMetadata =====
    public open fun mime(mime: Mime): PartMetadata {
        this.mime = mime
        return this
    }

    public open fun fileName(filename: String): PartMetadata {
        this.fileName = filename
        return this
    }

    public open fun headers(headers: HeaderMap): PartMetadata {
        this.headers = headers
        return this
    }

    public open fun fmtFields(debugStruct: DebugStruct): DebugStruct = debugStruct.field("mime", this.mime).field("file_name", this.fileName).field("headers", this.headers)

    public companion object {
        public fun new(): PartMetadata = PartMetadata(mime = null, fileName = null, headers = HeaderMap.default())
    }
}

public interface PartProps {
    public fun valueLen(): ULong?

    public fun metadata(): PartMetadata
}

// https://url.spec.whatwg.org/#fragment-percent-encode-set
public val FRAGMENT_ENCODE_SET: AsciiSet = PercentEncoding.CONTROLS.add(32u.toUByte()).add(34u.toUByte()).add(60u.toUByte()).add(62u.toUByte()).add(96u.toUByte())

// https://url.spec.whatwg.org/#path-percent-encode-set
public val PATH_ENCODE_SET: AsciiSet = FRAGMENT_ENCODE_SET.add(35u.toUByte()).add(63u.toUByte()).add(123u.toUByte()).add(125u.toUByte())

public val PATH_SEGMENT_ENCODE_SET: AsciiSet = PATH_ENCODE_SET.add(47u.toUByte()).add(37u.toUByte())

// https://tools.ietf.org/html/rfc8187#section-3.2.1
public val ATTR_CHAR_ENCODE_SET: AsciiSet = NON_ALPHANUMERIC.remove(33u.toUByte()).remove(35u.toUByte()).remove(36u.toUByte()).remove(38u.toUByte()).remove(43u.toUByte()).remove(45u.toUByte()).remove(46u.toUByte()).remove(94u.toUByte()).remove(95u.toUByte()).remove(96u.toUByte()).remove(124u.toUByte()).remove(126u.toUByte())

public sealed class PercentEncoding {
    public data object PathSegment : PercentEncoding()
    public data object AttrChar : PercentEncoding()
    public data object NoOp : PercentEncoding()

    private fun kmDiscriminant(): Int =
        when (this) {
        PathSegment -> 0
        AttrChar -> 1
        NoOp -> 2
        }

    public fun toByte(): Byte = kmDiscriminant().toByte()

    public fun toUByte(): UByte = kmDiscriminant().toUByte()

    public fun toShort(): Short = kmDiscriminant().toShort()

    public fun toUShort(): UShort = kmDiscriminant().toUShort()

    public fun toInt(): Int = kmDiscriminant()

    public fun toUInt(): UInt = kmDiscriminant().toUInt()

    public fun toLong(): Long = kmDiscriminant().toLong()

    public fun toULong(): ULong = kmDiscriminant().toULong()

    public open fun encodeHeaders(name: String, field: PartMetadata): List<UByte> {
        val buf = mutableListOf<UByte>()
        buf.addAll("Content-Disposition: form-data; ".encodeToByteArray())
        when (val matchVal = this.percentEncode(name)) {
            is Cow.Borrowed<*, *> -> {
                val (value) = matchVal
                // nothing has been percent encoded
                buf.addAll("name=\"".encodeToByteArray())
                buf.addAll(value.encodeToByteArray().map { it.toUByte() })
                buf.addAll("\"".encodeToByteArray())
            }
            is Cow.Owned<*, *> -> {
                val (value1) = matchVal
                // something has been percent encoded
                buf.addAll("name*=utf-8''".encodeToByteArray())
                buf.addAll(value1.encodeToByteArray().map { it.toUByte() })
            }
        }
        // According to RFC7578 Section 4.2, `filename *=` syntax is invalid.
        // See https://github.com/seanmonstar/reqwest/issues/419.
        when (val matchVal1 = field.fileName) {
            null -> {}
            else -> {
                val filename = matchVal1
                buf.addAll("; filename=\"".encodeToByteArray())
                val legalFilename = filename.replace('\\', "\\\\").replace('"', "\\\"").replace('\r', "\\\r").replace('\n', "\\\n")
                buf.addAll(legalFilename.encodeToByteArray().map { it.toUByte() })
                buf.addAll("\"".encodeToByteArray())
            }
        }
        when (val matchVal2 = field.mime) {
            null -> {}
            else -> {
                val mime = matchVal2
                buf.addAll("\r\nContent-Type: ".encodeToByteArray())
                buf.addAll(mime.asRef().encodeToByteArray().map { it.toUByte() })
            }
        }
        for ((k, v) in field.headers.iter()) {
            buf.addAll("\r\n".encodeToByteArray())
            buf.addAll(k.encodeToByteArray().map { it.toUByte() })
            buf.addAll(": ".encodeToByteArray())
            buf.addAll(v.encodeToByteArray().map { it.toUByte() })
        }
        return buf
    }

    public open fun percentEncode(value: String): String =
        when (this) {
            PercentEncoding.PathSegment -> percentEncode(value, PATH_SEGMENT_ENCODE_SET).into()
            PercentEncoding.AttrChar -> percentEncode(value, ATTR_CHAR_ENCODE_SET).into()
            PercentEncoding.NoOp -> value.into()
        }
}

public fun genBoundary(): String {
    val a = random()
    val b = random()
    val c = random()
    val d = random()
    return "$a-$b-$c-$d"
}
