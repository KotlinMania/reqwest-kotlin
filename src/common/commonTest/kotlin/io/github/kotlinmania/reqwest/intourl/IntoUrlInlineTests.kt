// port-lint: tests into_url.rs
package io.github.kotlinmania.reqwest.intourl

public class IntoUrlInlineTests {
    @kotlin.test.Test
    public fun intoUrlFileScheme() {
        val err = "file:///etc/hosts".intoUrl().unwrapErr()
        check(err.source().unwrap().toString() == "URL scheme is not allowed")
    }

    @kotlin.test.Test
    public fun intoUrlBlobScheme() {
        val err = "blob:https://example.com".intoUrl().unwrapErr()
        check(err.source().unwrap().toString() == "URL scheme is not allowed")
    }
}
