// port-lint: source blocking/multipart.rs
package io.github.kotlinmania.reqwest.blocking.multipart

import io.github.kotlinmania.reqwest.asyncimpl.multipart.FormParts
import io.github.kotlinmania.reqwest.asyncimpl.multipart.PartMetadata
import io.github.kotlinmania.reqwest.asyncimpl.multipart.PartProps
import io.github.kotlinmania.reqwest.blocking.body.Body
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.rustlang.alloc.borrow.Cow
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// multipart/form-data
//
// To send a `multipart / form - data` body, a [Form] is built up, adding
// fields or customized [Part]s, and then calling the
// [`multipart`][builder] method on the `RequestBuilder`.
//
// # Example
//
// ```kotlin
// import reqwest.blocking.multipart
//
// val form = multipart.Form.new().text("username", "seanmonstar").file("photo", "/path/to/photo.png").getOrElse { return Result.failure(it) }
// // Customize all the details of a Part if needed...
// val bio = multipart.Part.text("hallo peeps").fileName("bio.txt").mimeStr("text/plain").getOrElse { return Result.failure(it) }
// // Add the custom part to our form...
// val form1 = form.part("biography", bio)
// // And finally, send the form
// val client = Client.new()
// val resp = client.post("http://localhost:8080/user").multipart(form1).send().getOrElse { return Result.failure(it) }
// ```
//
// [builder]: ../struct.RequestBuilder.html#method.multipart

/**
 * A multipart/form-data request.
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

    public open fun reader(): Reader = Reader.new(this)

    /**
     * Produce a reader over the multipart form data.
     */
    public open fun intoReader(): Read<*> = this.reader()

    // If predictable, computes the length the request will have
    // The length should be predictable if only String and file fields have been added,
    // but not if a generic reader has been added;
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

        public fun default(): Form = Form.new()

        /**
         * Creates a new Form without any content.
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
) : PartProps {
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

    public open fun withInner(func: (PartMetadata) -> PartMetadata): Part = Part(meta = func(this.meta), value = this.value)

    public open fun fmt(f: StringBuilder) {
        val dbg = DebugStruct(f, "Part")
        dbg.field("value", this.value)
        this.meta.fmtFields(dbg)
        dbg.finish()
    }

    public override fun valueLen(): ULong? = this.value.len()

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
            return Part.new(body)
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
            return Part.new(body)
        }

        /**
         * Adds a generic reader.
         *
         * Does not set filename or mime.
         */
        public fun <T : Read<T>> reader(value: T): Part = Part.new(Body.new(value))

        /**
         * Adds a generic reader with known length.
         *
         * Does not set filename or mime.
         */
        public fun <T : Read<T>> readerWithLength(value: T, length: ULong): Part = Part.new(Body.sized(value, length))

        /**
         * Makes a file parameter.
         *
         * # Errors
         *
         * Errors when the file cannot be opened.
         */
        public fun file(path: Path): Result<Part, Error> {
            val path1 = path
            val fileName = path1.fileName().map({ filename -> filename.toStringLossy().intoOwned() })
            val ext = path1.extension().andThen({ ext -> ext.toStr() }).unwrapOr("")
            val mime = mimeguess.fromExt(ext).firstOrOctetStream()
            val file = when (val tryResult = File.open(path1)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Part, Error>(tryResult.errValue()) }
            val field = Part.new(Body.from(file)).mime(mime)
            return Result.Ok<Part, Error>(if (fileName != null) {
                val fileName1 = fileName
                field.fileName(fileName1)
            } else {
                field
            })
        }

        public fun new(value: Body): Part = Part(meta = PartMetadata.new(), value = value)
    }
}

public open class Reader(
    public var form: Form,
    public var activeReader: Read<*>?,
) : Read<Reader> {
    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Reader").field("form", this.form).finish()
    }

    public open fun nextReader() {
        this.activeReader = if (!this.form.inner.fields.isEmpty()) {
            // We need to move out of the vector here because we are consuming the field's reader
            val (name, field) = this.form.inner.fields.remove(0)
            val boundary = Cursor.new("--${this.form.boundary()}\r\n")
            val header =
                Cursor.new(run {
                    // Try to use cached headers created by computeLength
                    var h =
                        if (!this.form.inner.computedHeaders.isEmpty()) {
                            this.form.inner.computedHeaders.remove(0)
                        } else {
                            this.form.inner.percentEncoding.encodeHeaders(name, field.metadata())
                        }
                    h.extendFromSlice("\r\n\r\n".encodeToByteArray())
                    h
                })
            val reader = boundary.chain(header).chain(field.value.intoReader()).chain(Cursor.new("\r\n"))
            // According to https://tools.ietf.org/html/rfc2046#section-5.1.1
            // the very last field has a special boundary
            if (!this.form.inner.fields.isEmpty()) {
                reader
            } else {
                reader.chain(Cursor.new("--${this.form.boundary()}--\r\n"))
            }
        } else {
            null
        }
    }

    public override fun read(buf: MutableList<UByte>): RustResult<Int, Error> {
        var totalBytesRead = 0
        var lastReadBytes: Any?
        while (true) {
            when (val matchVal = this.activeReader) {
                null -> { return RustResult.Ok<Int, Error>(totalBytesRead) }
                else -> {
                    val reader = matchVal
                    lastReadBytes = when (val tryResult = reader.read(buf.subList(totalBytesRead, buf.size))) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Int, Error>(tryResult.errValue()) }
                    totalBytesRead += lastReadBytes
                    if (totalBytesRead == buf.size) {
                        return RustResult.Ok<Int, Error>(totalBytesRead)
                    }
                }
            }
            if (lastReadBytes == 0 && !buf.isEmpty()) {
                this.nextReader()
            }
        }
    }

    public companion object {
        public fun new(form: Form): Reader {
            val reader = Reader(form = form, activeReader = null)
            reader.nextReader()
            return reader
        }
    }
}
