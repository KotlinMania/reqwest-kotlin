// port-lint: tests async_impl/response.rs
package io.github.kotlinmania.reqwest.asyncimpl.response

import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.rustlang.core.clone.clone

public class ResponseInlineTests {
    @kotlin.test.Test
    public fun testFromHttpResponse() {
        val url = Url.parse("http://example.com").unwrap()
        val response = Builder.new().status(200).url(url.clone()).body("foo").unwrap()
        val response1 = Response.from(response)
        check(response1.status() == 200)
        check(response1.url() == url)
    }
}
