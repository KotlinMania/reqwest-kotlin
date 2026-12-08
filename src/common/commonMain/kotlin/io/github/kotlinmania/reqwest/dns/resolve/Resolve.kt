// port-lint: source dns/resolve.rs
package io.github.kotlinmania.reqwest.dns.resolve

import io.github.kotlinmania.reqwest.dns.gai.GaiResolver
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public typealias Response = Addrs

public typealias Future = Resolving

/**
 * Alias for an `Iterator` trait object over `SocketAddr`.
 */
public typealias Addrs = Any

/**
 * Alias for the `Future` type returned by a DNS resolver.
 */
public typealias Resolving = Pin<Future>

/**
 * Trait for customizing DNS resolution in reqwest.
 */
public interface Resolve<Addrs, Error, Future> {
    /**
     * Performs DNS resolution on a `Name`.
     * The return type is a future containing an iterator of `SocketAddr`.
     *
     * It differs from `towerService.Service<Name>` in several ways:
     *  * It is assumed that `resolve` will always be ready to poll.
     *  * It does not need a mutable reference to `self`.
     *  * Since trait objects cannot make use of associated types, it requires
     *    wrapping the returned `Future` and its contained `Iterator` with `Holder`.
     *
     * Explicitly specified port in the URL will override any port in the resolved `SocketAddr`s.
     * Otherwise, port `0` will be replaced by the conventional port for the given scheme (e.g. 80 for http).
     */
    public fun resolve(name: Name): Resolving
}

/**
 * A name that must be resolved to addresses.
 */
public open class Name(
    public var value: HyperName,
) : FromStr<InvalidNameError> {
    public var field0: HyperName
        get() = value
        set(v) {
            value = v
        }

    /**
     * View the name as a string.
     */
    public open fun asStr(): String = this.value.asStr()

    public companion object {
        public fun fromStr(host: String): Result<Name, InvalidNameError> = HyperName.fromStr(host).map({ Name(it) }).mapErr({ InvalidNameError(ext = Unit) })
    }
}

/**
 * A more general trait implemented for types implementing `Resolve`.
 *
 * Unnameable, only exported to aid seeing what implements this.
 */
public interface IntoResolve {
    public fun intoResolve(): Resolve
}

public open class DynResolver(
    public var resolver: Resolve,
) : Service<HyperName> {
    public open fun clone(): DynResolver = DynResolver(resolver)

    /**
     * Resolve an HTTP host and port, not just a domain name.
     *
     * This does the same thing that hyper-util's HttpConnector does, before
     * calling out to its underlying DNS resolver.
     */
    public open fun httpResolve(target: Uri): Result<Any, BoxError> {
        val host = when (val tryResult = target.host().okOr("missing host")) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Any, BoxError>(tryResult.errValue()) }
        val port =
            target.portU16().unwrapOrElse({ when (val matchVal = target.schemeStr()) {
                "https" -> 443
                "socks4" -> 1080
                "socks4a" -> 1080
                "socks5" -> 1080
                "socks5h" -> 1080
                else -> 80
            } })
        val explicitPort = target.port() != null
        val addrs = when (val tryResult = this.resolver.resolve(when (val tryResult = host.parse()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Any, BoxError>(tryResult.errValue()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Any, BoxError>(tryResult.errValue()) }
        return Result.Ok<Any, BoxError>(addrs.map({ addr ->
            if (explicitPort || addr.port() == 0) {
                addr.setPort(port)
            }
            addr
        }))
    }

    public open fun pollReady(arg0: Context): Poll<Result<Unit, BoxError>> = Poll.Ready(Result.Ok(Unit))

    public open fun call(name: HyperName): Resolving = this.resolver.resolve(Name(name))

    public companion object {
        public fun new(resolver: Resolve): DynResolver = DynResolver(resolver = resolver)

        public fun gai(): DynResolver = DynResolver.new(GaiResolver.new())
    }
}

public open class DnsResolverWithOverrides(
    public var dnsResolver: Resolve,
    public var overrides: MutableMap<String, List<SocketAddr>>,
) : Resolve<Any, Any, Any> {
    public override fun resolve(name: Name): Resolving =
        when (val matchVal = this.overrides.get(name.asStr())) {
            null -> this.dnsResolver.resolve(name)
            else -> {
                val dest = matchVal
                val addrs: Addrs = ArrayDeque((dest.clone()).toList())
                Box.pin(Future.ready(Result.Ok(addrs)))
            }
        }

    public companion object {
        public fun new(dnsResolver: Resolve, overrides: MutableMap<String, List<SocketAddr>>): DnsResolverWithOverrides = DnsResolverWithOverrides(dnsResolver = dnsResolver, overrides = overrides)
    }
}

public fun Resolve.intoResolve(): Resolve = this

public fun <Addrs, Error, Future, R> R.intoResolve(): Resolve<Addrs, Error, Future> where R : Resolve<Addrs, Error, Future> = this

public open class InvalidNameError(
    public var ext: Unit,
) : Error {
    public open fun fmt(f: StringBuilder) {
        f.append("invalid DNS name")
    }

    public companion object
}
