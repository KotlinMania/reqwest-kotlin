// port-lint: tests blocking/body.rs
package io.github.kotlinmania.reqwest.blocking.body

import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result

public class BodyInlineTests {
    // useful for tests, but not publicly exposed
    @kotlin.test.Test
    public fun readToString(body: Body): Result<String, Error> {
        val s = ""
        return when (val matchVal = body.kind) {
            is Kind.Reader -> {
                val (reader, _) = matchVal
                reader.readToString(s)
            }
            is Kind.Bytes -> {
                val (bytes) = matchVal
                (bytes).readToString(s)
            }
        }.map({ s })
    }
}
