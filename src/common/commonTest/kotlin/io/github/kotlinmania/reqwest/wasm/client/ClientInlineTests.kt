// port-lint: tests wasm/client.rs
package io.github.kotlinmania.reqwest.wasm.client

import io.github.kotlinmania.reqwest.header.CONTENT_TYPE
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.header.USER_AGENT
import io.github.kotlinmania.rustlang.core.result.Result

public fun defaultHeaders() {
    val headers = HeaderMap.new()
    headers.insert(CONTENT_TYPE, HeaderValue.fromStatic("application/json"))
    headers.insert("x-custom", HeaderValue.fromStatic("flibbertigibbet"))
    val client = Client.builder().defaultHeaders(headers).build().expect("client")
    val req = client.get("https://www.example.com").build().expect("request")
    // merge headers as if client were about to issue fetch
    client.mergeHeaders(req)
    val testHeaders = req.headers()
    check(testHeaders.get(CONTENT_TYPE) != null) { "content-type" }
    check(testHeaders.get("x-custom") != null) { "custom header" }
    check(testHeaders.get("accept") == null) { "no accept header" }
}

public fun defaultHeadersClone() {
    val headers = HeaderMap.new()
    headers.insert(CONTENT_TYPE, HeaderValue.fromStatic("application/json"))
    headers.insert("x-custom", HeaderValue.fromStatic("flibbertigibbet"))
    val client = Client.builder().defaultHeaders(headers).build().expect("client")
    val req = client.get("https://www.example.com").header(CONTENT_TYPE, "text/plain").build().expect("request")
    client.mergeHeaders(req)
    val headers1 = req.headers()
    // confirm that request headers override defaults
    check(headers1.get(CONTENT_TYPE)!! == "text/plain")
    // confirm that request headers don't change client defaults
    val req2 = client.get("https://www.example.com/x").build().expect("req 2")
    client.mergeHeaders(req2)
    val headers2 = req2.headers()
    check(headers2.get(CONTENT_TYPE)!! == "application/json")
}

public fun userAgentHeader() {
    val client = Client.builder().userAgent("FooBar/1.2.3").build().expect("client")
    val req = client.get("https://www.example.com").build().expect("request")
    // Merge the client headers with the request's one.
    client.mergeHeaders(req)
    val headers1 = req.headers()
    // Confirm that we have the `User - Agent` header set
    check(headers1.get(USER_AGENT)!! == "FooBar/1.2.3")
    // Now we try to overwrite the `User - Agent` value
    val req2 = client.get("https://www.example.com").header(USER_AGENT, "Another-User-Agent/42").build().expect("request 2")
    client.mergeHeaders(req2)
    val headers2 = req2.headers()
    check((headers2.get(USER_AGENT) ?: error("headers2 user agent")) == "Another-User-Agent/42")
}
