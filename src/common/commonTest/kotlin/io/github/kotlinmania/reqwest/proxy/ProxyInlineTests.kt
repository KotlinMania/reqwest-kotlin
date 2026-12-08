// port-lint: tests proxy.rs
package io.github.kotlinmania.reqwest.proxy

import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public fun url(s: String): Uri = s.parse().unwrap()

public fun interceptedUri(p: Matcher, s: String): Uri = p.intercept(s.parse().unwrap())!!.uri().clone()

public class ProxyInlineTests {
    @kotlin.test.Test
    public fun testHttp() {
        val target = "http://example.domain/"
        val p = Proxy.http(target).unwrap().intoMatcher()
        val http = "http://hyper.rs"
        val other = "https://hyper.rs"
        check(interceptedUri(p, http) == target)
        check(p.intercept(url(other)) == null)
    }

    @kotlin.test.Test
    public fun testHttps() {
        val target = "http://example.domain/"
        val p = Proxy.https(target).unwrap().intoMatcher()
        val http = "http://hyper.rs"
        val other = "https://hyper.rs"
        check(p.intercept(url(http)) == null)
        check(interceptedUri(p, other) == target)
    }

    @kotlin.test.Test
    public fun testAll() {
        val target = "http://example.domain/"
        val p = Proxy.all(target).unwrap().intoMatcher()
        val http = "http://hyper.rs"
        val https = "https://hyper.rs"
        // no longer supported
        // let other = "x-youve-never-heard-of-me-mr-proxy://hyper.rs";
        check(interceptedUri(p, http) == target)
        check(interceptedUri(p, https) == target)
        // assertEq(interceptedUri(&p, other), target);
    }

    @kotlin.test.Test
    public fun testCustom() {
        val target1 = "http://example.domain/"
        val target2 = "https://example.domain/"
        val p =
            Proxy.custom({ url ->
                if (url.hostStr() == "hyper.rs") {
                    target1.parse().ok()
                } else if (url.scheme() == "http") {
                    target2.parse().ok()
                } else {
                    null
                }
            }).intoMatcher()
        val http = "http://seanmonstar.com"
        val https = "https://hyper.rs"
        val other = "x-youve-never-heard-of-me-mr-proxy://seanmonstar.com"
        check(interceptedUri(p, http) == target2)
        check(interceptedUri(p, https) == target1)
        check(p.intercept(url(other)) == null)
    }

    @kotlin.test.Test
    public fun testStandardWithCustomAuthHeader() {
        val target = "http://example.domain/"
        val p = Proxy.all(target).unwrap().customHttpAuth(HeaderValue.fromStatic("testme")).intoMatcher()
        val got = p.intercept(url("http://anywhere.local")).unwrap()
        val auth = got.basicAuth().unwrap()
        check(auth == "testme")
    }

    @kotlin.test.Test
    public fun testCustomWithCustomAuthHeader() {
        val target = "http://example.domain/"
        val p = Proxy.custom({ target.parse<Url>().ok() }).customHttpAuth(HeaderValue.fromStatic("testme")).intoMatcher()
        val got = p.intercept(url("http://anywhere.local"))!!
        val auth = got.basicAuth()!!
        check(auth == "testme")
    }

    @kotlin.test.Test
    public fun testMaybeHasHttpAuth() {
        val m = Proxy.all("https://letme:in@yo.local").unwrap().intoMatcher()
        check(m.maybeHasHttpAuth()) { "https forwards" }
        val m1 = Proxy.all("http://letme:in@yo.local").unwrap().intoMatcher()
        check(m1.maybeHasHttpAuth()) { "http forwards" }
        val m2 = Proxy.all("http://:in@yo.local").unwrap().intoMatcher()
        check(m2.maybeHasHttpAuth()) { "http forwards with empty username" }
        val m3 = Proxy.all("http://letme:@yo.local").unwrap().intoMatcher()
        check(m3.maybeHasHttpAuth()) { "http forwards with empty password" }
    }

    @kotlin.test.Test
    public fun testSocksProxyDefaultPort() {
        run {
            val m = Proxy.all("socks5://example.com").unwrap().intoMatcher()
            val http = "http://hyper.rs"
            val https = "https://hyper.rs"
            check(interceptedUri(m, http).portU16() == 1080)
            check(interceptedUri(m, https).portU16() == 1080)
            // custom port
            val m1 = Proxy.all("socks5://example.com:1234").unwrap().intoMatcher()
            check(interceptedUri(m1, http).portU16() == 1234)
            check(interceptedUri(m1, https).portU16() == 1234)
        }
    }
}
