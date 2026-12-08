// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.socks

import io.github.kotlinmania.reqwest.connect.HttpConnector
import io.github.kotlinmania.reqwest.dns.resolve.DynResolver
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.reqwest.proxy.Intercepted
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result

public sealed class DnsResolve {
    public data object Local : DnsResolve()
    public data object Proxy : DnsResolve()

    private fun kmDiscriminant(): Int =
        when (this) {
        Local -> 0
        Proxy -> 1
        }

    public fun toByte(): Byte = kmDiscriminant().toByte()

    public fun toUByte(): UByte = kmDiscriminant().toUByte()

    public fun toShort(): Short = kmDiscriminant().toShort()

    public fun toUShort(): UShort = kmDiscriminant().toUShort()

    public fun toInt(): Int = kmDiscriminant()

    public fun toUInt(): UInt = kmDiscriminant().toUInt()

    public fun toLong(): Long = kmDiscriminant().toLong()

    public fun toULong(): ULong = kmDiscriminant().toULong()
}

public sealed class SocksProxyError : Error {
    public data object SocksNoHostInUrl : SocksProxyError()
    public data class SocksLocalResolve(public var value: BoxError) : SocksProxyError()
    public data class SocksConnect(public var value: BoxError) : SocksProxyError()

    public open fun fmt(f: StringBuilder) {
        when (this) {
            SocksProxyError.SocksNoHostInUrl -> f.append("socks proxy destination has no host")
            is SocksLocalResolve -> f.append("error resolving for socks proxy")
            is SocksConnect -> f.append("error connecting to socks proxy")
        }
    }

    public override fun source(): Error? =
        when (this) {
            SocksProxyError.SocksNoHostInUrl -> null
            is SocksLocalResolve -> {
                val (e) = this as SocksLocalResolve
                e
            }
            is SocksConnect -> {
                val (e1) = this as SocksConnect
                e1
            }
        }
}

public fun connect(proxy: Intercepted, dst: Uri, dnsMode: DnsResolve, resolver: DynResolver, httpConnector: HttpConnector): Result<TcpStream, SocksProxyError> {
    val https = dst.scheme() == Scheme.HTTPS
    val originalHost = when (val tryResult = dst.host().okOr(SocksProxyError.SocksNoHostInUrl)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
    var host = originalHost.toOwned()
    val port =
        run {
            val matchVal = dst.port()
            when {
                matchVal != null -> {
                    val p = matchVal
                    p.asU16()
                }
                matchVal == null && https -> 443u.toUShort()
                else -> 80u.toUShort()
            }
        }
    if (dnsMode == DnsResolve.Local) {
        val maybeNewTarget = when (val tryResult = resolver.httpResolve(dst).mapErr({ SocksProxyError.SocksLocalResolve(it) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }.next()
        if (maybeNewTarget != null) {
            val newTarget = maybeNewTarget
            trace("socks local dns resolved {new_target:?}")
            // If the resolved IP is IPv6, wrap it in brackets for URI formatting
            val ip = newTarget.ip()
            if (ip.isIpv6()) {
                host = "[$ip]"
            } else {
                host = ip.toString()
            }
        }
    }
    val proxyUri = proxy.uri().clone()
    // Build a Uri for the destination
    val dstUri =
        when (val tryResult = (if (https) {
            "https"
        } else {
            "http"
        }).toString() + "://" + (host).toString() + ":" + (port).toString().parse<Uri>().mapErr({ e -> SocksProxyError.SocksConnect(e.into()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
    // Note: can `Scheme.fromStatic()` be const fn, compare with a SOCKS5 constant?
    return when (val matchVal1 = proxy.uri().schemeStr()) {
        "socks4" -> {
            val svc = SocksV4.new(proxyUri, httpConnector)
            val stream = when (val tryResult = Service.call(svc, dstUri).mapErr({ e -> SocksProxyError.SocksConnect(e.into()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
            Result.Ok<TcpStream, SocksProxyError>(stream.intoInner())
        }
        "socks4a" -> {
            val svc1 = SocksV4.new(proxyUri, httpConnector)
            val stream1 = when (val tryResult = Service.call(svc1, dstUri).mapErr({ e -> SocksProxyError.SocksConnect(e.into()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
            Result.Ok<TcpStream, SocksProxyError>(stream1.intoInner())
        }
        "socks5" -> {
            var svc2 =
                when (val matchVal2 = proxy.rawAuth()) {
                    null -> {
                        SocksV5.new(proxyUri, httpConnector)
                    }
                    else -> {
                        val username = matchVal2.first
                        val password = matchVal2.second
                        SocksV5.new(proxyUri, httpConnector).withAuth(username.toString(), password.toString())
                    }
                }
            val stream2 = when (val tryResult = Service.call(svc2, dstUri).mapErr({ e -> SocksProxyError.SocksConnect(e.into()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
            Result.Ok<TcpStream, SocksProxyError>(stream2.intoInner())
        }
        "socks5h" -> {
            var svc3 =
                when (val matchVal3 = proxy.rawAuth()) {
                    null -> {
                        SocksV5.new(proxyUri, httpConnector)
                    }
                    else -> {
                        val username1 = matchVal3.first
                        val password1 = matchVal3.second
                        SocksV5.new(proxyUri, httpConnector).withAuth(username1.toString(), password1.toString())
                    }
                }
            val stream3 = when (val tryResult = Service.call(svc3, dstUri).mapErr({ e -> SocksProxyError.SocksConnect(e.into()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<TcpStream, SocksProxyError>(tryResult.errValue()) }
            Result.Ok<TcpStream, SocksProxyError>(stream3.intoInner())
        }
        else -> error("unreachable")
    }
}
