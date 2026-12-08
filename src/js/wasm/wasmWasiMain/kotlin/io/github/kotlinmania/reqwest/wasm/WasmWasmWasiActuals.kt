@file:OptIn(ExperimentalUnsignedTypes::class, ExperimentalWasmInterop::class)

package io.github.kotlinmania.reqwest.wasm

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr

// The host must provide the C companion wrapper exports in import module reqwest.
public actual fun setTimeout(handler: ConstPtr, timeout: Int): JsValue =
    throw UnsupportedOperationException("WasmWasi FFI requires a host memory/callback/aggregate or variadic ABI adapter for reqwestWasmSetTimeout")

public actual fun clearTimeout(handle: JsValue): JsValue =
    throw UnsupportedOperationException("WasmWasi FFI requires a host memory/callback/aggregate or variadic ABI adapter for reqwestWasmClearTimeout")
