// port-lint: source util.rs
package io.github.kotlinmania.reqwest.util

import io.github.kotlinmania.reqwest.cookie.Cookie
import io.github.kotlinmania.reqwest.cookie.CookieStore
import io.github.kotlinmania.reqwest.header.Entry
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.header.OccupiedEntry
import io.github.kotlinmania.rustlang.core.cell.Cell
import io.github.kotlinmania.rustlang.core.result.Result

public fun <U, P> basicAuth(username: U, password: P?): HeaderValue {
    val buf = "Basic ".encodeToByteArray().toVec()
    run {
        val encoder = EncoderWriter.new(buf, BASE64_STANDARD)
        encoder.append("$username:")
        if (password != null) {
            encoder.append("$password")
        }
    }
    val header = HeaderValue.fromMaybeShared(Bytes.from(buf)).expect("base64 is always valid HeaderValue")
    header.setSensitive(true)
    return header
}

public fun fastRandom(): ULong {
    threadLocal(KEY, RandomState, RandomState, new, COUNTER, Cell, Cell, new, 0)
    return KEY.with({ key ->
        COUNTER.with({ ctr ->
            val n = ctr.get().wrappingAdd(1)
            ctr.set(n)
            var h = key.buildHasher()
            h.writeU64(n)
            h.finish()
        })
    })
}

public fun replaceHeaders(dst: HeaderMap, src: HeaderMap) {
    // IntoIter of HeaderMap yields (Option<HeaderName>, HeaderValue).
    // The first time a name is yielded, it will be Some(name), and if
    // there are more values with the same name, the next yield will be
    // None.
    var prevEntry: OccupiedEntry? = null
    for ((key, value) in src) {
        when (key) {
            null -> when (prevEntry) {
                null -> error("HeaderMap::into_iter yielded None first")
                else -> {
                    val entry = prevEntry
                    entry.append(value)
                }
            }
            else -> {
                val key1 = key
                when (val matchVal = dst.entry(key1)) {
                    is Entry.Occupied -> {
                        val (e) = matchVal
                        e.insert(value)
                        prevEntry = e
                    }
                    is Entry.Vacant -> {
                        val (e1) = matchVal
                        val e2 = e1.insertEntry(value)
                        prevEntry = e2
                    }
                }
            }
        }
    }
}

public fun addCookieHeader(headers: HeaderMap, cookieStore: CookieStore, url: Url) {
    when (val matchVal = cookieStore.cookies(url)) {
        null -> {}
        else -> {
            val header = matchVal
            headers.insert(Cookie, header)
        }
    }
}

public open class Escape(
    public var value: List<UByte>,
) {
    public var field0: List<UByte>
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(f: StringBuilder) {
        f.append("b\"${this}\"")
    }

    public open fun fmtDisplay(f: StringBuilder) {
        for (c in this.value) {
            // https://doc.rust-lang.org/reference.html#byte-escapes
            if (c == 10u.toUByte()) {
                f.append("\\n")
            } else if (c == 13u.toUByte()) {
                f.append("\\r")
            } else if (c == 9u.toUByte()) {
                f.append("\\t")
            } else if (c == 92u.toUByte() || c == 34u.toUByte()) {
                f.append("\\${c.toInt().toChar()}")
            } else if (c == 0u.toUByte()) {
                f.append("\\0")
                // ASCII printable
            } else if (c >= 0x20 && c < 0x7f) {
                f.append("${c.toInt().toChar()}")
            } else {
                f.append("\\x$c")
            }
        }
    }

    public companion object {
        public fun new(bytes: List<UByte>): Escape = Escape(bytes)
    }
}
