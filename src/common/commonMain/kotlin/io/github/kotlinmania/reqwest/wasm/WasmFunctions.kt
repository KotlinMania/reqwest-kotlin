package io.github.kotlinmania.reqwest.wasm

import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.reqwest.error.wasm
import io.github.kotlinmania.rustlang.core.ptr.ConstPtr
import io.github.kotlinmania.rustlang.core.result.Result

public expect fun setTimeout(handler: ConstPtr, timeout: Int): JsValue

public expect fun clearTimeout(handle: JsValue): JsValue

public fun <T> promise(promise: Promise): Result<T, BoxError> where T : JsCast {
    val jsVal = when (val tryResult = JsFuture.from(promise).mapErr(wasm)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<T, BoxError>(tryResult.errValue()) }
    return jsVal.dynInto<T>().mapErr({ jsVal -> "promise resolved to unexpected type".into() })
}
