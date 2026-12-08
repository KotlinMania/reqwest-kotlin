// port-lint: source async_impl/h3_client/connect.rs
package io.github.kotlinmania.reqwest.asyncimpl.h3client.connect

import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.asyncimpl.h3client.dns.resolve
import io.github.kotlinmania.reqwest.dns.resolve.DynResolver
import io.github.kotlinmania.reqwest.dns.resolve.Name
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.rustlang.core.result.Result

public typealias H3Connection = Pair<Connection<Connection, Bytes>, SendRequest<OpenStreams, Bytes>>

/**
 * H3 Client Config
 */
public open class H3ClientConfig(
    /**
     * Set the maximum HTTP/3 header size this client is willing to accept.
     *
     * See [header size constraints] section of the specification for details.
     *
     * [header size constraints]: https://www.rfc-editor.org/rfc/rfc9114.html#name-header-size-constraints
     *
     * Please see docs in [Builder] in [h3].
     *
     * [Builder]: https://docs.rs/h3/latest/h3/client/struct.Builder.html#method.maxFieldSectionSize
     */
    public var maxFieldSectionSize: ULong?,
    /**
     * Enable whether to send HTTP/3 protocol grease on the connections.
     *
     * Just like in HTTP/2, HTTP/3 also uses the concept of "grease"
     *
     * to prevent potential interoperability issues in the future.
     * In HTTP/3, the concept of grease is used to ensure that the protocol can evolve
     * and accommodate future changes without breaking existing implementations.
     *
     * Please see docs in [Builder] in [h3].
     *
     * [Builder]: https://docs.rs/h3/latest/h3/client/struct.Builder.html#method.sendGrease
     */
    public var sendGrease: Boolean?,
) {
    public open fun clone(): H3ClientConfig = H3ClientConfig(maxFieldSectionSize, sendGrease)

    public companion object {
        public fun default(): H3ClientConfig = H3ClientConfig(maxFieldSectionSize = null, sendGrease = null)
    }
}

public open class H3Connector(
    public var resolver: DynResolver,
    public var endpoint: Endpoint,
    public var clientConfig: H3ClientConfig,
) {
    public open fun clone(): H3Connector = H3Connector(resolver, endpoint, clientConfig)

    public open fun connect(dest: Uri): Result<H3Connection, BoxError> {
        val host = when (val tryResult = dest.host().okOr("destination must have a host")) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connection, BoxError>(tryResult.errValue()) }.trimStartMatches('[').trimEndMatches(']')
        val port = dest.portU16().unwrapOr(443)
        val addrs2 =
            when (val matchVal = IpAddr.fromStr(host).ok()) {
                null -> {
                    val addrs = when (val tryResult = resolve(this.resolver, when (val tryResult = Name.fromStr(host)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connection, BoxError>(tryResult.errValue()) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connection, BoxError>(tryResult.errValue()) }
                    val addrs1 =
                        addrs.map({ addr ->
                            addr.setPort(port)
                            addr
                        })
                    addrs1.collect()
                }
                else -> {
                    val addr = matchVal
                    // If the host is already an IP address, skip resolving.
                    mutableListOf(SocketAddr.new(addr, port))
                }
            }
        return this.remoteConnect(addrs2, host)
    }

    public open fun remoteConnect(addrs: List<SocketAddr>, serverName: String): Result<H3Connection, BoxError> {
        var err = null
        for (addr in addrs) {
            run {
                val matchVal = when (val tryResult = this.endpoint.connect(addr, serverName)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connection, BoxError>(tryResult.errValue()) }
                when (matchVal) { is Result.Ok<*, *> -> {
                    val newConn = matchVal.okValue()
                    val quinnConn = Connection.new(newConn)
                    var h3ClientBuilder = Client.builder()
                    when (val matchVal1 = this.clientConfig.maxFieldSectionSize) {
                        null -> {}
                        else -> {
                            val maxFieldSectionSize = matchVal1
                            h3ClientBuilder.maxFieldSectionSize(maxFieldSectionSize)
                        }
                    }
                    when (val matchVal2 = this.clientConfig.sendGrease) {
                        null -> {}
                        else -> {
                            val sendGrease = matchVal2
                            h3ClientBuilder.sendGrease(sendGrease)
                        }
                    }
                    return Result.Ok<H3Connection, BoxError>(when (val tryResult = h3ClientBuilder.build(quinnConn)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connection, BoxError>(tryResult.errValue()) })
                }; is Result.Err<*, *> -> {
                    val e = matchVal.errValue()
                    err = e
                } }
            }
        }
        return when (err) {
            null -> Result.Err<H3Connection, BoxError>("failed to establish connection for HTTP/3 request".into())
            else -> {
                val e1 = err
                Result.Err<H3Connection, BoxError>(((e1 as Any?) as BoxError))
            }
        }
    }

    public companion object {
        public fun new(resolver: DynResolver, tls: ClientConfig, localAddr: IpAddr?, transportConfig: TransportConfig, clientConfig: H3ClientConfig): Result<H3Connector, BoxError> {
            val quicClientConfig = when (val tryResult = QuicClientConfig.tryFrom(tls)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connector, BoxError>(tryResult.errValue()) }
            val config = ClientConfig.new(quicClientConfig)
            // Note: Replace this when there is a setter.
            config.transportConfig(transportConfig)
            val socketAddr =
                when (localAddr) {
                    null -> "[::]:0".parse<SocketAddr>().unwrap()
                    else -> {
                        val ip = localAddr
                        SocketAddr.new(ip, 0)
                    }
                }
            var endpoint = when (val tryResult = Endpoint.client(socketAddr)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<H3Connector, BoxError>(tryResult.errValue()) }
            endpoint.setDefaultClientConfig(config)
            return Result.Ok<H3Connector, BoxError>(H3Connector(resolver = resolver, endpoint = endpoint, clientConfig = clientConfig))
        }
    }
}
