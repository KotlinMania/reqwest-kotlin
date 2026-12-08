// port-lint: tests response.rs
package io.github.kotlinmania.reqwest.response

import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.rustlang.core.clone.clone

public class ResponseInlineTests {
    @kotlin.test.Test
    public fun testResponseBuilderExt() {
        val url = Url.parse("http://example.com").unwrap()
        val response = Builder.new().status(200).url(url.clone()).body(Unit).unwrap()
        check(response.extensions().get<ResponseUrl>() == ResponseUrl(url))
    }
}
