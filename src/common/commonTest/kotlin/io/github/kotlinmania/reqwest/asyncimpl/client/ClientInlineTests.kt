// port-lint: tests async_impl/client.rs
package io.github.kotlinmania.reqwest.asyncimpl.client

import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.get
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.sizeOf

public class ClientInlineTests {
    @kotlin.test.Test
    public fun executeRequestRejectsInvalidUrls() {
        val urlStr = "hxxps://www.rust-lang.org/"
        val url = Url.parse(urlStr).unwrap()
        val result = get(url.clone())
        check(result.isErr())
        val err = result.err().unwrap()
        check(err.isBuilder())
        check(urlStr == err.url().unwrap())
    }

    /**
     * https://github.com/seanmonstar/reqwest/issues/668
     */
    @kotlin.test.Test
    public fun executeRequestRejectsInvalidHostname() {
        val urlStr = "https://{{hostname}}/"
        val url = Url.parse(urlStr).unwrap()
        val result = get(url.clone())
        check(result.isErr())
        val err = result.err().unwrap()
        check(err.isBuilder())
        check(urlStr == err.url().unwrap())
    }

    @kotlin.test.Test
    public fun testFutureSize() {
        val s = sizeOf<Pending>(typeLayoutT = UnresolvedTypeLayout<Pending>())
        check(s < 128) { "size_of::<Pending>() == $s, too big" }
    }
}
