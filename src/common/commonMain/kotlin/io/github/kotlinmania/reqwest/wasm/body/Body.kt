// port-lint: source wasm/body.rs
package io.github.kotlinmania.reqwest.wasm.body

import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.wasm.multipart.Form
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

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
    public var inner: Inner,
) {
    /**
     * Returns a reference to the internal data of the `Body`.
     *
     * `None` is returned, if the underlying data is a multipart form.
     */
    public open fun asBytes(): List<UByte>? =
        when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                single.asBytes()
            }
            is Inner.MultipartForm -> null
        }

    public open fun toJsValue(): Result<JsValue> {
        return when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                RustResult.Ok(single.toJsValue())
            }
            is Inner.MultipartForm -> {
                val (form) = matchVal
                val formData = when (val tryResult = form.toFormData()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
                val jsValue: JsValue = formData.asRef()
                RustResult.Ok(jsValue.toOwned())
            }
        }
    }

    public open fun asSingle(): Single? =
        when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                single
            }
            is Inner.MultipartForm -> null
        }

    /**
     * intoPart turns a regular body into the body of a multipart/form-data part.
     */
    public open fun intoPart(): Body =
        when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                Body(inner = Inner.Single(single))
            }
            is Inner.MultipartForm -> {
                val (form) = matchVal
                Body(inner = Inner.MultipartForm(form))
            }
        }

    public open fun isEmpty(): Boolean =
        when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                single.isEmpty()
            }
            is Inner.MultipartForm -> {
                val (form) = matchVal
                form.isEmpty()
            }
        }

    public open fun tryClone(): Body? =
        when (val matchVal = this.inner) {
            is Inner.Single -> {
                val (single) = matchVal
                Body(inner = Inner.Single(single.clone()))
            }
            is Inner.MultipartForm -> null
        }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "Body").finish()
    }

    public companion object {
        public fun fromForm(f: Form): Body = Body(inner = Inner.MultipartForm(f))

        public fun from(bytes: Bytes): Body = Body(inner = Inner.Single(Single.Bytes(bytes)))

        public fun from(vec: List<UByte>): Body = Body(inner = Inner.Single(Single.Bytes(vec.into())))

        public fun fromUByteSlice(s: List<UByte>): Body = Body(inner = Inner.Single(Single.Bytes(Bytes.fromStatic(s))))

        public fun from(s: String): Body = Body(inner = Inner.Single(Single.Text(s.into())))

        public fun fromString(s: String): Body = Body(inner = Inner.Single(Single.Text(s.into())))

        public fun default(): Body = Body(inner = Inner.Single(Single.Bytes(Bytes.new())))
    }
}

public sealed class Inner {
    public data class Single(public var value: io.github.kotlinmania.reqwest.wasm.body.Single) : Inner()
    /**
     * MultipartForm holds a multipart/form-data body.
     */
    public data class MultipartForm(public var value: Form) : Inner()
}

public sealed class Single {
    public data class Bytes(public var value: Bytes) : Single()
    public data class Text(public var value: String) : Single()

    public open fun asBytes(): List<UByte> =
        when (this) {
            is Single.Bytes -> {
                val (bytes) = this as Single.Bytes
                bytes.asRef()
            }
            is Single.Text -> {
                val (text) = this as Single.Text
                text.encodeToByteArray().map { it.toUByte() }
            }
        }

    public open fun toJsValue(): JsValue =
        when (this) {
            is Single.Bytes -> {
                val (bytes) = this as Single.Bytes
                val bodyBytes: List<UByte> = bytes.asRef()
                val bodyUint8Array: Uint8Array = bodyBytes.into()
                val jsValue: JsValue = bodyUint8Array.asRef()
                jsValue.toOwned()
            }
            is Single.Text -> {
                val (text) = this as Single.Text
                JsValue.fromStr(text)
            }
        }

    public open fun isEmpty(): Boolean =
        when (this) {
            is Single.Bytes -> {
                val (bytes) = this as Single.Bytes
                bytes.isEmpty()
            }
            is Single.Text -> {
                val (text) = this as Single.Text
                text.isEmpty()
            }
        }
}
