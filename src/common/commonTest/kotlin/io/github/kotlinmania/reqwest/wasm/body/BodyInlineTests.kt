// port-lint: tests wasm/body.rs
package io.github.kotlinmania.reqwest.wasm.body

import io.github.kotlinmania.reqwest.wasm.promise
import io.github.kotlinmania.reqwest.wasm.request.Request
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// Use `jsNamespace` here to bind `console.log(..)` instead of just
// `log(..)`
public expect fun log(s: String)

public fun testBody() {
    val body = Body.from("TEST")
    check(listOf(84, 69, 83, 84) == body.asBytes().unwrap())
}

public fun testBodyJsStaticStr() {
    val bodyValue = "TEST"
    val body = Body.from(bodyValue)
    val init = RequestInit.new()
    init.method("POST")
    init.body(body.toJsValue().expect("could not convert body to JsValue").asRef())
    val jsReq = Request.newWithStrAndInit("", init).expect("could not create JS request")
    val textPromise = jsReq.text().expect("could not get text promise")
    val text = promise<JsValue>(textPromise).expect("could not get request body as text")
    check(text.asString().expect("text is not a string") == bodyValue)
}

public fun testBodyJsString() {
    val bodyValue = "TEST".toString()
    val body = Body.from(bodyValue.clone())
    val init = RequestInit.new()
    init.method("POST")
    init.body(body.toJsValue().expect("could not convert body to JsValue").asRef())
    val jsReq = Request.newWithStrAndInit("", init).expect("could not create JS request")
    val textPromise = jsReq.text().expect("could not get text promise")
    val text = promise<JsValue>(textPromise).expect("could not get request body as text")
    check(text.asString().expect("text is not a string") == bodyValue)
}

public fun testBodyJsStaticU8Slice() {
    val bodyValue: List<UByte> = "\u0000B".encodeToByteArray().map { it.toUByte() }
    val body = Body.from(bodyValue)
    val init = RequestInit.new()
    init.method("POST")
    init.body(body.toJsValue().expect("could not convert body to JsValue").asRef())
    val jsReq = Request.newWithStrAndInit("", init).expect("could not create JS request")
    val arrayBufferPromise = jsReq.arrayBuffer().expect("could not get array_buffer promise")
    val arrayBuffer = promise<JsValue>(arrayBufferPromise).expect("could not get request body as array buffer")
    val v = Uint8Array.new(arrayBuffer).toVec()
    check(v == bodyValue)
}

public fun testBodyJsVecU8() {
    val bodyValue = mutableListOf(0u.toUByte(), 42)
    val body = Body.from(bodyValue.toMutableList())
    val init = RequestInit.new()
    init.method("POST")
    init.body(body.toJsValue().expect("could not convert body to JsValue").asRef())
    val jsReq = Request.newWithStrAndInit("", init).expect("could not create JS request")
    val arrayBufferPromise = jsReq.arrayBuffer().expect("could not get array_buffer promise")
    val arrayBuffer = promise<JsValue>(arrayBufferPromise).expect("could not get request body as array buffer")
    val v = Uint8Array.new(arrayBuffer).toVec()
    check(v == bodyValue)
}
