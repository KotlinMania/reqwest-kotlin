// port-lint: source dns/hickory.rs
package io.github.kotlinmania.reqwest.dns.hickory

import io.github.kotlinmania.reqwest.dns.resolve.Addrs
import io.github.kotlinmania.reqwest.dns.resolve.Name
import io.github.kotlinmania.reqwest.dns.resolve.Resolve
import io.github.kotlinmania.reqwest.dns.resolve.Resolving
import io.github.kotlinmania.rustlang.core.cell.once.OnceCell
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result

// DNS resolution via the [hickory-resolver](https://github.com/hickory-dns/hickory-dns) crate

/**
 * Wrapper around an `AsyncResolver`, which implements the `Resolve` trait.
 */
public open class HickoryDnsResolver internal constructor(
    stateCtorArg: OnceCell<TokioResolver>,
) : Resolve<Any, Any, Any> {
    /**
     * Since we might not have been called in the context of a
     * Tokio Runtime in initialization, so we must delay the actual
     * construction of the resolver.
     */
    public var state: OnceCell<TokioResolver> = stateCtorArg
        internal set

    public open fun clone(): HickoryDnsResolver = HickoryDnsResolver(state)

    public override fun resolve(name: Name): Resolving {
        val resolver = this.clone()
        return Box.pin(run {
            val resolver1 = when (val tryResult = resolver.state.getOrTryInit(::newResolver)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()) }
            val lookup = when (val tryResult = resolver1.lookupIp(name.asStr())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()) }
            val addrs: Addrs = SocketAddrs(iter = lookup.intoIter())
            Result.Ok(addrs)
        })
    }

    public companion object {
        public operator fun invoke(
            state: OnceCell<TokioResolver>,
        ): HickoryDnsResolver = HickoryDnsResolver(
            stateCtorArg = state,
        )
    }
}

public open class SocketAddrs(
    public var iter: LookupIpIntoIter,
) : Iterable<SocketAddr> {
    override fun iterator(): Iterator<SocketAddr> = object : AbstractIterator<SocketAddr>() {
        override fun computeNext() {
            when (val v = this@SocketAddrs.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun next(): SocketAddr? = this.iter.next()?.let({ ipAddr -> SocketAddr.new(ipAddr, 0) })

    public companion object
}

public open class HickoryDnsSystemConfError(
    public var value: ResolveError,
) : Error {
    public var field0: ResolveError
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(f: StringBuilder) {
        f.append("error reading DNS system conf for hickory-dns")
    }

    public override fun source(): Error? = this.value

    public companion object
}

/**
 * Create a new resolver with the default configuration,
 * which reads from `/ etc / resolve.conf`. The options are
 * overridden to look up for both IPv4 and IPv6 addresses
 * to work with "happy eyeballs" algorithm.
 */
public fun newResolver(): Result<TokioResolver, HickoryDnsSystemConfError> {
    val builder = when (val tryResult = TokioResolver.builderTokio().mapErr({ HickoryDnsSystemConfError(it) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TokioResolver, HickoryDnsSystemConfError>(tryResult.errValue()) }
    builder.optionsMut().ipStrategy = LookupIpStrategy.Ipv4AndIpv6
    return Result.Ok<TokioResolver, HickoryDnsSystemConfError>(builder.build())
}
