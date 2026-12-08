@file:OptIn(ExperimentalForeignApi::class, ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.reqwest.wasm

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr
import kotlinx.cinterop.ExperimentalForeignApi

public actual fun setTimeout(handler: ConstPtr, timeout: Int): JsValue =
    null as JsValue

public actual fun clearTimeout(handle: JsValue): JsValue =
    null as JsValue
