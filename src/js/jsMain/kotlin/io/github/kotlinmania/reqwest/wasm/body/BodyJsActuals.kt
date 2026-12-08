@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.reqwest.wasm.body

public actual fun log(s: String) {
    throw UnsupportedOperationException("Native FFI addon is not available")
}
