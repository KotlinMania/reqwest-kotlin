// port-lint: source dns/gai.rs
package io.github.kotlinmania.reqwest.dns.gai

import io.github.kotlinmania.reqwest.dns.resolve.Addrs
import io.github.kotlinmania.reqwest.dns.resolve.Name
import io.github.kotlinmania.reqwest.dns.resolve.Resolve
import io.github.kotlinmania.reqwest.dns.resolve.Resolving
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.rustlang.core.clone.clone

public open class GaiResolver(
    public var value: HyperGaiResolver,
) : Resolve<Any, Any, Any> {
    public var field0: HyperGaiResolver
        get() = value
        set(v) {
            value = v
        }

    public override fun resolve(name: Name): Resolving {
        val thisRef = this.value.clone()
        return Box.pin(thisRef.call(name.value).map({ addrs -> ((addrs as Any?) as Addrs) }).mapErr({ err -> ((err as Any?) as BoxError) }))
    }

    public companion object {
        public fun new(): GaiResolver = GaiResolver(HyperGaiResolver.new())

        public fun default(): GaiResolver = GaiResolver.new()
    }
}
