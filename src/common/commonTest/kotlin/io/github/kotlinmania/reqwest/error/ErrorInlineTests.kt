// port-lint: tests error.rs
package io.github.kotlinmania.reqwest.error

import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.sizeOf

public fun <T> assertSend() {}

public fun <T> assertSync() {}

public class ErrorInlineTests {
    @kotlin.test.Test
    public fun testSourceChain() {
        val root = Error.new(Kind.Request, null)
        check(root.source() == null)
        val link = body(root)
        check(link.source() != null)
        assertSend<Error>()
        assertSync<Error>()
    }

    @kotlin.test.Test
    public fun memSizeOf() {
        check(sizeOf<Error>(typeLayoutT = UnresolvedTypeLayout<Error>()) == sizeOf<Int>(typeLayoutT = PrimitiveLayouts.USIZE32))
    }

    @kotlin.test.Test
    public fun roundtripIoError() {
        val orig = request("orig")
        // Convert reqwest.Error into an io.Error...
        val io = orig.intoIo()
        // Convert that io.Error back into a reqwest.Error...
        val err = decodeIo(io)
        // It should have pulled out the original, not nested it...
        when (err.inner.kind) {
            Kind.Request -> Unit
            else -> error("$err")
        }
    }

    @kotlin.test.Test
    public fun fromUnknownIoError() {
        val orig = io.github.kotlinmania.rustlang.core.error.Error.new(ErrorKind.Other, "orly")
        val err = decodeIo(orig)
        when (err.inner.kind) {
            Kind.Decode -> Unit
            else -> error("$err")
        }
    }

    @kotlin.test.Test
    public fun isTimeout() {
        val err = request(TimedOut())
        check(err.isTimeout())
        // Note: test `hyper.Error.isTimeout` when we can easily construct one
        val io = io.github.kotlinmania.rustlang.core.error.Error.from(ErrorKind.TimedOut)
        val nested = request(io)
        check(nested.isTimeout())
    }
}
