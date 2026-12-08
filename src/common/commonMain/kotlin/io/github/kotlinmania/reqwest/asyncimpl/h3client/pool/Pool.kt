// port-lint: source async_impl/h3_client/pool.rs
package io.github.kotlinmania.reqwest.asyncimpl.h3client.pool

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.body.ResponseBody
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.asyncimpl.response.Response
import io.github.kotlinmania.reqwest.error.BoxError
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Kind
import io.github.kotlinmania.reqwest.error.body
import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.ops.deref.Receiver
import io.github.kotlinmania.rustlang.core.pin.Pin
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.std.sync.nonpoison.mutex.Mutex

public typealias Data = Bytes

public typealias Key = Pair<Scheme, Authority>

public open class Pool internal constructor(
    innerCtorArg: Mutex<PoolInner>,
) {
    public var inner: Mutex<PoolInner> = innerCtorArg
        internal set

    public open fun clone(): Pool = Pool(inner)

    /**
     * Acquire a connecting lock. This is to ensure that we have only one HTTP3
     * connection per host.
     */
    public open fun connecting(key: Key): Connecting {
        val inner = this.inner.lock().unwrap()
        return when (val matchVal = inner.connecting.get(key)) {
            null -> {
                val (tx, _) = watch.channel(null)
                inner.connecting.insert(key.clone(), tx)
                Connecting.Acquired(ConnectingLock.new(key.clone(), this.inner))
            }
            else -> {
                val sender = matchVal
                Connecting.InProgress(ConnectingWaiter(receiver = sender.subscribe()))
            }
        }
    }

    public open fun tryPool(key: Key): PoolClient? {
        val inner = this.inner.lock().unwrap()
        val timeout = inner.timeout
        when (val matchVal = inner.idleConns.get(key)) {
            null -> {}
            else -> {
                val conn = matchVal
                // We check first if the connection still valid
                // and if not, we remove it from the pool.
                if (conn.isInvalid()) {
                    trace("pooled HTTP/3 connection is invalid so removing it...")
                    inner.idleConns.remove(key)
                    return null
                }
                if (timeout != null) {
                    val duration = timeout
                    if (Instant.now().saturatingDurationSince(conn.idleTimeout) > duration) {
                        trace("pooled connection expired")
                        return null
                    }
                }
            }
        }
        return inner.idleConns.getMut(key)?.let({ conn1 -> conn1.pool() })
    }

    public open fun newConnection(lock: ConnectingLock, driver: Connection<Connection, Bytes>, tx: SendRequest<OpenStreams, Bytes>): PoolClient {
        val (closeTx, closeRx) = channel()
        spawn(run {
            val e = Future.pollFn({ cx -> driver.pollClose(cx) })
            trace("poll_close returned error {e:?}")
            closeTx.send(e).ok()
        })
        val inner = this.inner.lock().unwrap()
        // We clean up "connecting" here so we don't have to acquire the lock again.
        val key = lock.forget()
        val notifier = inner.connecting.remove(key) ?: error("there should be one connecting lock at a time")
        val client = PoolClient.new(tx)
        // Send the client to all our awaiters
        val poolClient =
            run {
                val matchVal = notifier.send(client.clone())
                if (matchVal is Result.Err<*, *> && matchVal.errValue() is watch.error.SendError && (matchVal.errValue() as watch.error.SendError).value != null) {
                    val errValueVal = matchVal.errValue()
                    val unsentClient = (errValueVal as watch.error.SendError).value
                    // If there are no awaiters, the client is returned to us. As a
                    // micro optimisation, let's reuse it and avoid cloning.
                    unsentClient
                } else {
                    client.clone()
                }
            }
        val conn = PoolConnection.new(poolClient, closeRx)
        inner.insert(key, conn)
        return client
    }

    public companion object {
        public operator fun invoke(
            inner: Mutex<PoolInner>,
        ): Pool = Pool(
            innerCtorArg = inner,
        )

        public fun new(timeout: Duration?): Pool = Pool(inner = Mutex.new(PoolInner(connecting = mutableMapOf(), idleConns = mutableMapOf(), timeout = timeout)))
    }
}

public open class ConnectingLockInner internal constructor(
    public var key: Key,
    poolCtorArg: Mutex<PoolInner>,
) {
    public var pool: Mutex<PoolInner> = poolCtorArg
        internal set

    public companion object {
        public operator fun invoke(
            key: Key,
            pool: Mutex<PoolInner>,
        ): ConnectingLockInner = ConnectingLockInner(
            key = key,
            poolCtorArg = pool,
        )
    }
}

/**
 * A lock that ensures only one HTTP/3 connection is established per host at a
 * time. The lock is automatically released when dropped.
 */
public open class ConnectingLock(
    public var value: ConnectingLockInner?,
) : AutoCloseable {
    public var field0: ConnectingLockInner?
        get() = value
        set(v) {
            value = v
        }

    override fun close() {
        this.drop()
    }

    /**
     * Forget the lock and return corresponding Key
     */
    public open fun forget(): Key {
        // Unwrap is safe because the Option can be None only after dropping the
        // lock
        return (this.value.also { this.value = null })!!.key
    }

    public open fun drop() {
        when (val matchVal = this.value.also { this.value = null }) {
            is Some<*> -> {
                val key = matchVal.key
                val pool = matchVal.pool
                val pool1 = pool.lock().unwrap()
                pool1.connecting.remove(key)
                trace("HTTP/3 connecting lock for {:?} is dropped", key)
            }
            else -> {}
        }
    }

    public companion object {
        public fun new(key: Key, pool: Mutex<PoolInner>): ConnectingLock = ConnectingLock(ConnectingLockInner(key = key, pool = pool))
    }
}

/**
 * A waiter that allows subscribers to receive updates when a new connection is
 * established or when the connection attempt fails. For example, when
 * connection lock is dropped due to an error.
 */
public open class ConnectingWaiter internal constructor(
    receiverCtorArg: watch.Receiver<PoolClient?>,
) {
    public var receiver: watch.Receiver<PoolClient?> = receiverCtorArg
        internal set

    public open fun receive(): PoolClient? =
        run {
            val matchVal = this.receiver.waitFor(Option::isSome)
            when (matchVal) { is Result.Ok<*, *> -> {
                val ok = matchVal.okValue()
                ok.asRef().unwrap().toOwned()
            }; is Result.Err<*, *> -> {
                null
            } }
        }

    public companion object {
        public operator fun invoke(
            receiver: watch.Receiver<PoolClient?>,
        ): ConnectingWaiter = ConnectingWaiter(
            receiverCtorArg = receiver,
        )
    }
}

public sealed class Connecting {
    /**
     * A connection attempt is already in progress.
     * You must subscribe to updates instead of initiating a new connection.
     */
    public data class InProgress(public var value: ConnectingWaiter) : Connecting()
    /**
     * The connection lock has been acquired, allowing you to initiate a
     * new connection.
     */
    public data class Acquired(public var value: ConnectingLock) : Connecting()
}

public open class PoolInner internal constructor(
    connectingCtorArg: MutableMap<Key, watch.Sender<PoolClient?>>,
    public var idleConns: MutableMap<Key, PoolConnection>,
    public var timeout: Duration?,
) {
    public var connecting: MutableMap<Key, watch.Sender<PoolClient?>> = connectingCtorArg
        internal set

    public open fun insert(key: Key, conn: PoolConnection) {
        if (this.idleConns.containsKey(key)) {
            trace("connection already exists for key {key:?}")
        }
        this.idleConns.put(key, conn)
    }

    public companion object {
        public operator fun invoke(
            connecting: MutableMap<Key, watch.Sender<PoolClient?>>,
            idleConns: MutableMap<Key, PoolConnection>,
            timeout: Duration?,
        ): PoolInner = PoolInner(
            connectingCtorArg = connecting,
            idleConns = idleConns,
            timeout = timeout,
        )
    }
}

public open class PoolClient internal constructor(
    innerCtorArg: SendRequest<OpenStreams, Bytes>,
) {
    public var inner: SendRequest<OpenStreams, Bytes> = innerCtorArg
        internal set

    public open fun clone(): PoolClient = PoolClient(inner)

    public open fun sendRequest(req: Request<Body>): Result<Response<ResponseBody>, BoxError> {
        var (head, reqBody) = req.intoParts()
        val req1 = Request.fromParts(head, Unit)
        when (val matchVal = reqBody.sizeHint().exact()) {
            null -> {}
            else -> {
                val n = matchVal
                if (n > 0) {
                    req1.headersMut().insert(CONTENT_LENGTH, n.into())
                }
            }
        }
        var (send, recv) = when (val tryResult = this.inner.sendRequest(req1)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Response<ResponseBody>, BoxError>(tryResult.errValue()) }.split()
        var (tx, rx) = oneshot.channel<Result<Unit, BoxError>>()
        spawn(run {
            val reqBody1 = Pin.new(reqBody)
            while (true) {
                when (val matchVal1 = Future.pollFn({ cx -> reqBody1.asMut().pollFrame(cx) })) {
                    is Result.Ok<*, *> -> {
                        val frame = matchVal1.okValue()
                        when (val matchVal2 = frame.intoData()) {
                            is Result.Ok<*, *> -> {
                                val b = matchVal2.okValue()
                                when (val matchVal3 = send.sendData(Bytes.copyFromSlice(b))) {
                                    is Result.Err<*, *> -> {
                                        val e = matchVal3.errValue()
                                        when (val matchVal4 = tx.send(Result.Err<Response<ResponseBody>, BoxError>(e.into()))) {
                                            is Result.Err<*, *> -> {
                                                error("Failed to communicate send.send_data() error: {e:?}")
                                            }
                                            else -> {}
                                        }
                                        return
                                    }
                                    else -> {}
                                }
                            }
                            else -> {}
                        }
                    }
                    is Result.Err<*, *> -> {
                        val e2 = matchVal1.errValue()
                        when (val matchVal5 = tx.send(Result.Err<Response<ResponseBody>, BoxError>(e2.into()))) {
                            is Result.Err<*, *> -> {
                                error("Failed to communicate req_body read error: {e:?}")
                            }
                            else -> {}
                        }
                        return
                    }
                    null -> { break }
                }
            }
            when (val matchVal6 = send.finish()) {
                is Result.Err<*, *> -> {
                    val e4 = matchVal6.errValue()
                    when (val matchVal7 = tx.send(Result.Err<Response<ResponseBody>, BoxError>(e4.into()))) {
                        is Result.Err<*, *> -> {
                            error("Failed to communicate send.finish read error: {e:?}")
                        }
                        else -> {}
                    }
                    return
                }
                else -> {}
            }
            tx.send(Result.Ok<Response<ResponseBody>, BoxError>(Unit))
        })
        return select(Ok, Err, e, rx, Err, e, resp, recv, recvResponse, resp, resp, respBody, asyncImpl, body, boxed, Incoming, new, recv, resp, headers, rx, Ok, resp, map, respBody)
    }

    public companion object {
        public operator fun invoke(
            inner: SendRequest<OpenStreams, Bytes>,
        ): PoolClient = PoolClient(
            innerCtorArg = inner,
        )

        public fun new(tx: SendRequest<OpenStreams, Bytes>): PoolClient = PoolClient(inner = tx)
    }
}

public open class PoolConnection internal constructor(
    closeRxCtorArg: Receiver<error.ConnectionError>,
    public var client: PoolClient,
    public var idleTimeout: Instant,
) {
    // This receives errors from polling h3 driver.
    public var closeRx: Receiver<error.ConnectionError> = closeRxCtorArg
        internal set

    public open fun pool(): PoolClient {
        this.idleTimeout = Instant.now()
        return this.client.clone()
    }

    public open fun isInvalid(): Boolean =
        run {
            val matchVal = this.closeRx.tryRecv()
            when {
                matchVal is Result.Err<*, *> && matchVal.errValue() == TryRecvError.Empty -> {
                    val errValueVal = matchVal.errValue()
                    false
                }
                matchVal is Result.Err<*, *> && matchVal.errValue() == TryRecvError.Disconnected -> {
                    val errValueVal1 = matchVal.errValue()
                    true
                }
                else -> true
            }
        }

    public companion object {
        public operator fun invoke(
            closeRx: Receiver<error.ConnectionError>,
            client: PoolClient,
            idleTimeout: Instant,
        ): PoolConnection = PoolConnection(
            closeRxCtorArg = closeRx,
            client = client,
            idleTimeout = idleTimeout,
        )

        public fun new(client: PoolClient, closeRx: Receiver<error.ConnectionError>): PoolConnection = PoolConnection(closeRx = closeRx, client = client, idleTimeout = Instant.now())
    }
}

public open class Incoming<S, B> internal constructor(
    public var inner: RequestStream<S, B>,
    public var contentLength: ULong?,
    sendRxCtorArg: oneshot.Receiver<Result<Unit, BoxError>>,
) {
    public var sendRx: oneshot.Receiver<Result<Unit, BoxError>> = sendRxCtorArg
        internal set

    public companion object {
        public operator fun <S, B> invoke(
            inner: RequestStream<S, B>,
            contentLength: ULong?,
            sendRx: oneshot.Receiver<Result<Unit, BoxError>>,
        ): Incoming<S, B> = Incoming<S, B>(
            inner = inner,
            contentLength = contentLength,
            sendRxCtorArg = sendRx,
        )

        public fun <S, B> new(stream: RequestStream<S, B>, headers: HeaderMap, sendRx: oneshot.Receiver<Result<Unit, BoxError>>): Incoming<S, B> = Incoming(inner = stream, contentLength = headers.get(CONTENT_LENGTH)?.let({ h -> h.toStr().ok() })?.let({ v -> (v.toULongOrNull()?.let { Result.Ok<ULong, String>(it) } ?: Result.Err<ULong, String>("failed to parse ULong")).ok() }), sendRx = sendRx)
    }
}

public fun <S, B> Incoming<S, B>.pollFrame(cx: Context): Poll<Result<Frame<Bytes>, Error>?> where S : RecvStream {
    run {
        val matchVal = this.sendRx.tryRecv()
        if (matchVal is Result.Ok<*, *> && matchVal.okValue() is Result.Err<*, *>) {
            val okValueVal = matchVal.okValue()
            val e = okValueVal.errValue()
            return Poll.Ready(Result.Err(body(e)))
        }
    }
    return run {
        val matchVal1 = ready(this.inner.pollRecvData(cx))
        when {
            matchVal1 is Result.Ok<*, *> && matchVal1.okValue() != null -> {
                val okValueVal1 = matchVal1.okValue()
                val b = okValueVal1
                Poll.Ready(Result.Ok(Body.Frame.data(b.copyToBytes(b.remaining()))))
            }
            matchVal1 is Result.Ok<*, *> && matchVal1.okValue() == null -> {
                val None = matchVal1.okValue()
                Poll.Ready(null)
            }
            else -> {
                val e1 = matchVal1.errValue()
                Poll.Ready(Result.Err(body(e1)))
            }
        }
    }
}

public fun <S, B> Incoming<S, B>.sizeHint(): SizeHint where S : RecvStream =
    when (val matchVal = this.contentLength) {
        null -> {
            Body.SizeHint.default()
        }
        else -> {
            val contentLength = matchVal
            Body.SizeHint.withExact(contentLength)
        }
    }

public fun extractDomain(uri: Uri): Result<Key, Error> {
    val uriClone = uri.clone()
    return run {
        val matchVal = Pair(uriClone.scheme(), uriClone.authority())
        when {
            matchVal.first != null && matchVal.second != null -> {
                val scheme = matchVal.first
                val auth = matchVal.second
                Result.Ok<Key, Error>(Pair(scheme.clone(), auth.clone()))
            }
            else -> Result.Err<Key, Error>(Error.new(Kind.Request, null))
        }
    }
}

public fun domainAsUri(tupleArg0: Key): Uri {
    val (scheme, auth) = tupleArg0
    return Builder.new().scheme(scheme).authority(auth).pathAndQuery("/").build().expect("domain is valid Uri")
}
