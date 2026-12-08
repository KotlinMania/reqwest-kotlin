@file:OptIn(ExperimentalForeignApi::class, ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.reqwest.wasm.client

import io.github.kotlinmania.rustlang.core.ptr.ConstPtr
import kotlinx.cinterop.ExperimentalForeignApi

public actual fun fetchWithRequest(input: ConstPtr): Promise =
    null as Promise
