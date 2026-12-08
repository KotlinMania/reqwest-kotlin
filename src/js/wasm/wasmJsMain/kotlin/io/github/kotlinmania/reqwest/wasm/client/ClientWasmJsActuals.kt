@file:OptIn(ExperimentalUnsignedTypes::class, ExperimentalWasmJsInterop::class)

package io.github.kotlinmania.reqwest.wasm.client

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr

public actual fun fetchWithRequest(input: ConstPtr): Promise =
    throw UnsupportedOperationException("Native FFI addon is not available")
