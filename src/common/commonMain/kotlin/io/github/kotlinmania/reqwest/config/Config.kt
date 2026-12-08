// port-lint: source config.rs
package io.github.kotlinmania.reqwest.config

import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.mem.TransparentTypeLayout
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.allocateNativeCell
import io.github.kotlinmania.rustlang.core.ptr.MutPtr
import io.github.kotlinmania.rustlang.core.ptr.mutptr.asRef
import io.github.kotlinmania.rustlang.core.time.Duration

// The `config` module provides a generic mechanism for loading and managing
// request-scoped configuration.
//
// # Design Overview
//
// This module is centered around two abstractions:
//
// - The [RequestConfigValue] trait, used to associate a config key type with its value type.
// - The [RequestConfig] struct, which wraps an optional value of the type linked via [RequestConfigValue].
//
// Under the hood, the [RequestConfig] struct holds a single value for the associated config type.
// This value can be conveniently accessed, inserted, or mutated using [http.Extensions],
// enabling type-safe configuration storage and retrieval on a per-request basis.
//
// # Motivation
//
// The key design benefit is the ability to store multiple config types—potentially even with the same
// value type (e.g., [Duration])—without code duplication or ambiguity. By leveraging trait association,
// each config key is distinct at the type level, while code for storage and access remains totally generic.
//
// # Usage
//
// Implement [RequestConfigValue] for any marker type you wish to use as a config key,
// specifying the associated value type. Then use [RequestConfig.T] in [Extensions]
// to set or retrieve config values for each key type in a uniform way.

public typealias Value = Duration

/**
 * This trait is empty and is only used to associate a configuration key type with its
 * corresponding value type.
 */
public interface RequestConfigValue<out Value>

/**
 * RequestConfig carries a request-scoped configuration value.
 */
public open class RequestConfig<T : RequestConfigValue<Value>, Value> internal constructor(
    public val fieldStorage: MutPtr,
    public val fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout(),
) {
    public var field0: Value?
        get() = value
        set(v) {
            value = v
        }

    public var value: Value?
        get() = fieldLayout.readNative(fieldStorage.rawAddress)
        set(value) { fieldLayout.writeNative(fieldStorage.rawAddress, value) }

    internal constructor(value: Value?, fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout()) : this(allocateNativeCell(value, fieldLayout), fieldLayout)

    public fun pointerLayout(): TypeLayout<RequestConfig<T, Value>> = TransparentTypeLayout(fieldLayout, { ptr, layout -> RequestConfig<T, Value>(ptr, layout) }, { it.value })

    public open fun clone(): RequestConfig<T, Value> = RequestConfig<T, Value>(value, fieldLayout)

    /**
     * format request config value as struct field.
     *
     * We provide this API directly to avoid leak internal value to callers.
     */
    public open fun fmtAsField(f: DebugStruct) {
        when (val matchVal = this.value) {
            null -> {}
            else -> {
                val v = matchVal
                f.field("RequestConfig", v)
            }
        }
    }

    /**
     * Retrieve the value from the request-scoped configuration.
     *
     * If the request specifies a value, use that value; otherwise, attempt to retrieve it from the current instance (typically a client instance).
     */
    public open fun fetch(ext: Extensions): Value? = run { val optRecv0 = (ext.get<RequestConfig<T, Value>>())?.let({ v -> v.value.asRef() }); val optDefault0 = this.value; optRecv0 ?: optDefault0 }

    public companion object {
        public operator fun <T : RequestConfigValue<Value>, Value> invoke(value: Value?, fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout()): RequestConfig<T, Value> = RequestConfig<T, Value>(value, fieldLayout)

        public fun <T : RequestConfigValue<Value>, Value> fromFieldStorage(fieldStorage: MutPtr, fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout()): RequestConfig<T, Value> = RequestConfig<T, Value>(fieldStorage, fieldLayout)

        public fun <Value, T : RequestConfigValue<Value>> default(fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout()): RequestConfig<T, Value> = RequestConfig(null, fieldLayout = fieldLayout)

        public fun <Value, T : RequestConfigValue<Value>> new(v: Value?, fieldLayout: TypeLayout<Value?> = UnresolvedTypeLayout()): RequestConfig<T, Value> where T : RequestConfigValue<Value> = RequestConfig(v, fieldLayout = fieldLayout)

        /**
         * Retrieve the value from the request's Extensions.
         */
        public fun <Value, T : RequestConfigValue<Value>> get(ext: Extensions): Value? where T : RequestConfigValue<Value> = (ext.get<RequestConfig<T, Value>>())?.let({ v -> v.value.asRef() })

        /**
         * Retrieve the mutable value from the request's Extensions.
         */
        public fun <Value, T : RequestConfigValue<Value>> getMut(ext: Extensions): Value? where T : RequestConfigValue<Value> {
            val cfg = ext.getOrInsertDefault<RequestConfig<T, Value>>()
            return cfg.value
        }
    }
}

// ================================
//
// The following sections are all configuration types
// provided by reqwest.
//
// To add a new config:
//
// 1. create a new struct for the config key like `RequestTimeout`.
// 2. implement `RequestConfigValue` for the struct, the `Value` is the config value's type.
//
// ================================
public open class TotalTimeout : RequestConfigValue<Duration> {
    public open fun clone(): TotalTimeout = TotalTimeout()

    public companion object
}
