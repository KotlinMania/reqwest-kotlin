@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.reqwest.wasm.client

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr

public actual fun fetchWithRequest(input: ConstPtr): Promise =
    null as Promise
