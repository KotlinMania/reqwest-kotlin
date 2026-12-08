package io.github.kotlinmania.reqwest.asyncimpl.h3client

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.body.ResponseBody
import io.github.kotlinmania.reqwest.asyncimpl.h3client.connect.H3Connector
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.Connecting
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.Key
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.Pool
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.PoolClient
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.domainAsUri
import io.github.kotlinmania.reqwest.asyncimpl.h3client.pool.extractDomain
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Kind
import io.github.kotlinmania.reqwest.error.request
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.time.Duration

public typealias Response = Response<ResponseBody>

public open class H3Client(
    public var pool: Pool,
    public var connector: H3Connector,
) : Service<Request<Body>> {
    public open fun clone(): H3Client = H3Client(pool, connector)

    public open fun getPooledClient(key: Key): Result<PoolClient, BoxError> {
        when (val matchVal = this.pool.tryPool(key)) {
            null -> {}
            else -> {
                val client = matchVal
                trace("getting client from pool with key {key:?}")
                return Result.Ok<PoolClient, BoxError>(client)
            }
        }
        trace("did not find connection {key:?} in pool so connecting...")
        val dest = domainAsUri(key.clone())
        val lock1 =
            when (val matchVal1 = this.pool.connecting(key)) {
                is Connecting.InProgress -> {
                    val (waiter) = matchVal1
                    trace("connecting to {key:?} is already in progress, subscribing...")
                    when (val matchVal2 = waiter.receive()) {
                        null -> { return Result.Err<PoolClient, BoxError>("failed to establish connection for HTTP/3 request".into()) }
                        else -> {
                            val client1 = matchVal2
                            return Result.Ok<PoolClient, BoxError>(client1)
                        }
                    }
                }
                is Connecting.Acquired -> {
                    val (lock) = matchVal1
                    lock
                }
            }
        trace("connecting to {key:?}...")
        val (driver, tx) = when (val tryResult = this.connector.connect(dest)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<PoolClient, BoxError>(tryResult.errValue()) }
        trace("saving new pooled connection to {key:?}")
        return Result.Ok<PoolClient, BoxError>(this.pool.newConnection(lock1, driver, tx))
    }

    public open fun sendRequest(key: Key, req: Request<Body>): Result<Response<ResponseBody>, Error> {
        var pooled =
            run {
                val matchVal = this.getPooledClient(key)
                when (matchVal) { is Result.Ok<*, *> -> {
                    val client = matchVal.okValue()
                    client
                }; is Result.Err<*, *> -> {
                    val e = matchVal.errValue()
                    return Result.Err<Response<ResponseBody>, Error>(request(e))
                } }
            }
        return pooled.sendRequest(req).mapErr({ e1 -> Error.new(Kind.Request, e1) })
    }

    public open fun request(req: Request<Body>): H3ResponseFuture {
        val poolKey =
            run {
                val matchVal = extractDomain(req.uriMut())
                when (matchVal) { is Result.Ok<*, *> -> {
                    val s = matchVal.okValue()
                    s
                }; is Result.Err<*, *> -> {
                    val e = matchVal.errValue()
                    return H3ResponseFuture(inner = SyncWrapper.new(Box.pin(ready(Result.Err(e)))))
                } }
            }
        return H3ResponseFuture(inner = SyncWrapper.new(Box.pin(this.clone().sendRequest(poolKey, req))))
    }

    public open fun pollReady(cx: Context): Poll<Result<Unit, Error>> = Poll.Ready(Result.Ok(Unit))

    public open fun call(req: Request<Body>): H3ResponseFuture = this.request(req)

    public companion object {
        public fun new(connector: H3Connector, poolTimeout: Duration?): H3Client = H3Client(pool = Pool.new(poolTimeout), connector = connector)
    }
}

public open class H3ResponseFuture internal constructor(
    innerCtorArg: SyncWrapper<Pin<Future<Result<Response<ResponseBody>, Error>>>>,
) : Future<Result<Response<ResponseBody>, Error>> {
    public var inner: SyncWrapper<Pin<Future<Result<Response<ResponseBody>, Error>>>> = innerCtorArg
        internal set

    public open fun poll(cx: Context): Poll<Result<Response<ResponseBody>, Error>> = this.inner.getMut().poll(cx)

    public companion object {
        public operator fun invoke(
            inner: SyncWrapper<Pin<Future<Result<Response<ResponseBody>, Error>>>>,
        ): H3ResponseFuture = H3ResponseFuture(
            innerCtorArg = inner,
        )
    }
}
