@file:OptIn(ExperimentalUnsignedTypes::class, ExperimentalWasmInterop::class)

package io.github.kotlinmania.reqwest.wasm.body

// The host must provide the C companion wrapper exports in import module reqwest.
public actual fun log(s: String) {
    throw UnsupportedOperationException("WasmWasi FFI requires a host memory/callback/aggregate or variadic ABI adapter for reqwestWasmBodyLog")
}
