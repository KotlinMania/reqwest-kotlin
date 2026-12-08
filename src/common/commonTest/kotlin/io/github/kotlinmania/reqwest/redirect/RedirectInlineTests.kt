// port-lint: tests redirect.rs
package io.github.kotlinmania.reqwest.redirect

import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.header.AUTHORIZATION
import io.github.kotlinmania.rustlang.core.clone.clone

// Redirect Handling
//
// By default, a `Client` will automatically handle HTTP redirects, having a
// maximum redirect chain of 10 hops. To customize this behavior, a
// `redirect.Policy` can be used with a `ClientBuilder`.

public class RedirectInlineTests {
    @kotlin.test.Test
    public fun testRedirectPolicyLimit() {
        val policy = Policy.default()
        val next = Url.parse("http://x.y/z").unwrap()
        val previous = (0..9).map({ i -> Url.parse("http://a.b/c/$i").unwrap() }).collect<Vec>()
        when (val matchVal = policy.check(StatusCode.FOUND, next, previous)) {
            ActionKind.Follow -> Unit
            else -> {
                val other = matchVal
                error("unexpected $other")
            }
        }
        previous.push(Url.parse("http://a.b.d/e/33").unwrap())
        run {
            val matchVal1 = policy.check(StatusCode.FOUND, next, previous)
            when {
                matchVal1 is ActionKind.Error && matchVal1.value.isMatch<TooManyRedirects>() -> {
                    val (err) = matchVal1
                    Unit
                }
                else -> {
                    val other1 = matchVal1
                    error("unexpected $other")
                }
            }
        }
    }

    @kotlin.test.Test
    public fun testRedirectPolicyLimitTo0() {
        val policy = Policy.limited(0)
        val next = Url.parse("http://x.y/z").unwrap()
        val previous = mutableListOf(Url.parse("http://a.b/c").unwrap())
        run {
            val matchVal = policy.check(StatusCode.FOUND, next, previous)
            when {
                matchVal is ActionKind.Error && matchVal.value.isMatch<TooManyRedirects>() -> {
                    val (err) = matchVal
                    Unit
                }
                else -> {
                    val other = matchVal
                    error("unexpected $other")
                }
            }
        }
    }

    @kotlin.test.Test
    public fun testRedirectPolicyCustom() {
        val policy =
            Policy.custom({ attempt ->
                if (attempt.url().hostStr() == "foo") {
                    attempt.stop()
                } else {
                    attempt.follow()
                }
            })
        val next = Url.parse("http://bar/baz").unwrap()
        when (val matchVal = policy.check(StatusCode.FOUND, next, listOf())) {
            ActionKind.Follow -> Unit
            else -> {
                val other = matchVal
                error("unexpected $other")
            }
        }
        val next1 = Url.parse("http://foo/baz").unwrap()
        when (val matchVal1 = policy.check(StatusCode.FOUND, next1, listOf())) {
            ActionKind.Stop -> Unit
            else -> {
                val other1 = matchVal1
                error("unexpected $other")
            }
        }
    }

    @kotlin.test.Test
    public fun testRemoveSensitiveHeaders() {
        val headers = HeaderMap.new()
        headers.insert(ACCEPT, HeaderValue.fromStatic("*/*"))
        headers.insert(AUTHORIZATION, HeaderValue.fromStatic("let me in"))
        headers.insert(COOKIE, HeaderValue.fromStatic("foo=bar"))
        val next = Url.parse("http://initial-domain.com/path").unwrap()
        val prev = mutableListOf(Url.parse("http://initial-domain.com/new_path").unwrap())
        val filteredHeaders = headers.clone()
        removeSensitiveHeaders(headers, next, prev)
        check(headers == filteredHeaders)
        prev.add(Url.parse("http://new-domain.com/path").unwrap())
        filteredHeaders.remove(AUTHORIZATION)
        filteredHeaders.remove(COOKIE)
        removeSensitiveHeaders(headers, next, prev)
        check(headers == filteredHeaders)
    }
}
