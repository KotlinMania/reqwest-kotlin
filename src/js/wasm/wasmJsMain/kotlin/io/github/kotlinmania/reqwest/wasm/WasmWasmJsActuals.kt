@file:OptIn(ExperimentalUnsignedTypes::class, ExperimentalWasmJsInterop::class)

package io.github.kotlinmania.reqwest.wasm

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr

public actual fun setTimeout(handler: ConstPtr, timeout: Int): JsValue =
    throw UnsupportedOperationException("Native FFI addon is not available")

public actual fun clearTimeout(handle: JsValue): JsValue =
    throw UnsupportedOperationException("Native FFI addon is not available")
