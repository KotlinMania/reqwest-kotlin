// port-lint: source wasm/multipart.rs
package io.github.kotlinmania.reqwest.wasm.multipart

import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.wasm
import io.github.kotlinmania.reqwest.wasm.body.Body
import io.github.kotlinmania.reqwest.wasm.body.Single
import io.github.kotlinmania.rustlang.alloc.borrow.Cow
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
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

    public open fun isEmpty(): Boolean = this.inner.fields.isEmpty()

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
     * Adds a customized Part.
     */
    public open fun part(name: String, part: Part): Form = this.withInner({ inner -> inner.part(name, part) })

    public open fun withInner(func: (FormParts<Part>) -> FormParts<Part>): Form = Form(inner = func(this.inner))

    public open fun toFormData(): Result<FormData> {
        val form = when (val tryResult = FormData.new().mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        for ((name, part) in ArrayDeque(this.inner.fields)) {
            when (val tryResult = part.appendToForm(name, form).mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        }
        return RustResult.Ok(form)
    }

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
) : PartProps {
    // ===== impl Part =====

    /**
     * Tries to set the mime of this part.
     */
    public open fun mimeStr(mime: String): Result<Part> {
        return RustResult.Ok(this.mime(when (val tryResult = mime.parse().mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }))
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

    public open fun appendToForm(name: String, form: FormData): RustResult<Unit, JsValue> {
        val single = this.value.asSingle().expect("A part's body can't be multipart itself")
        var mimeType = this.metadata().mime
        // The JS fetch API doesn't support file names and mime types for strings. So we do our best
        // effort to use `appendWithStr` and fallback to `append_with_blob_ *` if that's not
        // possible.
        if (single is Single.Text) {
            val (text) = single
            if (mimeType == null || mimeType == TEXT_PLAIN) {
                if (this.metadata().fileName == null) {
                    return form.appendWithStr(name, text)
                }
            } else {
                mimeType = TEXT_PLAIN
            }
        }
        val blob = when (val tryResult = this.blob(mimeType)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Unit, JsValue>(tryResult.errValue()) }
        return when (val matchVal = this.metadata().fileName) {
            null -> {
                form.appendWithBlob(name, blob)
            }
            else -> {
                val fileName = matchVal
                form.appendWithBlobAndFilename(name, blob, fileName)
            }
        }
    }

    public open fun blob(mimeType: Mime?): Result<Blob> {
        val properties = BlobPropertyBag.new()
        if (mimeType != null) {
            val mime = mimeType
            properties.type(mime.asRef())
        }
        val jsValue = this.value.asSingle().expect("A part's body can't be set to a multipart body").toJsValue()
        val bodyArray = Array.new()
        bodyArray.push(jsValue)
        return Blob.newWithU8ArraySequenceAndOptions(bodyArray.asRef(), properties).mapErr(wasm).mapErr(builder)
    }

    public open fun fmt(f: StringBuilder) {
        val dbg = DebugStruct(f, "Part")
        dbg.field("value", this.value)
        this.meta.fmtFields(dbg)
        dbg.finish()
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
         * Makes a new parameter from an arbitrary stream.
         */
        public fun stream(value: Body): Part = Part.new(value)

        public fun new(value: Body): Part = Part(meta = PartMetadata.new(), value = value.intoPart())
    }
}

public open class FormParts<P>(
    public var fields: MutableList<Pair<String, P>>,
) {
    // ===== impl FormParts =====

    /**
     * Adds a customized Part.
     */
    public open fun part(name: String, part: P): FormParts<P> {
        this.fields.add(Pair(name, part))
        return this
    }

    public open fun fmtFields(tyName: String, f: StringBuilder) {
        DebugStruct(f, tyName).field("parts", this.fields).finish()
    }

    public companion object {
        public fun <P> new(): FormParts<P> = FormParts(fields = mutableListOf())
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
    public fun metadata(): PartMetadata
}
