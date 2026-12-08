// port-lint: source wasm/client.rs
package io.github.kotlinmania.reqwest.wasm.client

import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.TimedOut
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.error.request
import io.github.kotlinmania.reqwest.error.wasm
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.reqwest.intourl.intoUrl
import io.github.kotlinmania.reqwest.wasm.AbortGuard
import io.github.kotlinmania.reqwest.wasm.promise
import io.github.kotlinmania.reqwest.wasm.request.Request
import io.github.kotlinmania.reqwest.wasm.request.RequestBuilder
import io.github.kotlinmania.reqwest.wasm.response.Response
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.future.future.Future
import io.github.kotlinmania.rustlang.core.ptr.ConstPtr
import io.github.kotlinmania.rustlang.core.ptr.constptr.asRef
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public expect fun fetchWithRequest(input: ConstPtr): Promise

public fun jsFetch(req: Request): Promise {
    val global = global()
    return run {
        val matchVal = Reflect.has(global, JsValue.fromStr("ServiceWorkerGlobalScope"))
        if (matchVal is Result.Ok<*, *> && matchVal.okValue() == true) {
            global.uncheckedInto<ServiceWorkerGlobalScope>().fetchWithRequest(req)
        } else {
            // browser
            fetchWithRequest(req)
        }
    }
}

/**
 * An HTTP Client for WebAssembly.
 *
 * Uses the browser's Fetch API to make requests. The `Client` holds
 * configuration that applies to all requests. To configure a `Client`,
 * use `Client.builder()`.
 */
public open class Client(
    public var config: Config,
) {
    public open fun clone(): Client = Client(config)

    /**
     * Convenience method to make a `GET` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> get(url: U): RequestBuilder = this.request(Method.GET, url)

    /**
     * Convenience method to make a `POST` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> post(url: U): RequestBuilder = this.request(Method.POST, url)

    /**
     * Convenience method to make a `PUT` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> put(url: U): RequestBuilder = this.request(Method.PUT, url)

    /**
     * Convenience method to make a `PATCH` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> patch(url: U): RequestBuilder = this.request(Method.PATCH, url)

    /**
     * Convenience method to make a `DELETE` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> delete(url: U): RequestBuilder = this.request(Method.DELETE, url)

    /**
     * Convenience method to make a `HEAD` request to a URL.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> head(url: U): RequestBuilder = this.request(Method.HEAD, url)

    /**
     * Start building a `Request` with the `Method` and `Url`.
     *
     * Returns a `RequestBuilder`, which will allow setting headers and
     * request body before sending.
     *
     * # Errors
     *
     * This method fails whenever supplied `Url` cannot be parsed.
     */
    public open fun <U : IntoUrl> request(method: Method, url: U): RequestBuilder {
        val req = url.intoUrl().map({ url1 -> Request.new(method, url1) })
        return RequestBuilder.new(this.clone(), req)
    }

    /**
     * Executes a `Request`.
     *
     * A `Request` can be built manually with `Request.new()` or obtained
     * from a RequestBuilder with `RequestBuilder.build()`.
     *
     * You should prefer to use the `RequestBuilder` and
     * `RequestBuilder.send()`.
     *
     * # Errors
     *
     * This method fails if there was an error while sending request,
     * redirect loop was detected or redirect limit was exhausted.
     */
    public open fun execute(request: Request): Future<Result<Response, Error>> = this.executeRequest(request)

    // merge request headers with Client defaultHeaders, prior to external http fetch
    public open fun mergeHeaders(req: Request) {
        val headers: HeaderMap = req.headersMut()
        // insert default headers in the request headers
        // without overwriting already appended headers.
        for ((key, value) in this.config.headers.iter()) {
            when (val matchVal = headers.entry(key)) {
                is Entry.Vacant -> {
                    val (entry) = matchVal
                    entry.insert(value.clone())
                }
                else -> {}
            }
        }
    }

    public open fun executeRequest(req: Request): Future<Result<Response>> {
        this.mergeHeaders(req)
        return fetch(req)
    }

    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "Client")
        this.config.fmtFields(builder)
        builder.finish()
    }

    public companion object {
        /**
         * Constructs a new `Client`.
         */
        public fun new(): Client = Client.builder().build().unwrapThrow()

        /**
         * Creates a `ClientBuilder` to configure a `Client`.
         *
         * This is the same as `ClientBuilder.new()`.
         */
        public fun builder(): ClientBuilder = ClientBuilder.new()

        public fun default(): Client = Client.new()
    }
}

/**
 * A `ClientBuilder` can be used to create a `Client` with custom configuration.
 */
public open class ClientBuilder(
    public var config: Config,
) {
    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "ClientBuilder")
        this.config.fmtFields(builder)
        builder.finish()
    }

    // ===== impl ClientBuilder =====

    /**
     * Returns a `Client` that uses this ClientBuilder configuration
     */
    public open fun build(): RustResult<Client, Error> {
        when (val matchVal = this.config.error) {
            null -> {}
            else -> {
                val err = matchVal
                return RustResult.Err<Client, Error>(err)
            }
        }
        val config = take(this.config)
        return RustResult.Ok<Client, Error>(Client(config = config))
    }

    /**
     * Sets the `User - Agent` header to be used by this client.
     */
    public open fun <V> userAgent(value: V): ClientBuilder {
        run {
            val matchVal = value.tryInto()
            when (matchVal) { is RustResult.Ok<*, *> -> {
                val value1 = matchVal.okValue()
                this.config.headers.insert(USER_AGENT, value1)
            }; is RustResult.Err<*, *> -> {
                val e = matchVal.errValue()
                this.config.error = builder(e.into())
            } }
        }
        return this
    }

    /**
     * Sets the default headers for every request
     */
    public open fun defaultHeaders(headers: HeaderMap): ClientBuilder {
        for ((key, value) in headers.iter()) {
            this.config.headers.insert(key, value.clone())
        }
        return this
    }

    public companion object {
        /**
         * Constructs a new `ClientBuilder`.
         *
         * This is the same as `Client.builder()`.
         */
        public fun new(): ClientBuilder = ClientBuilder(config = Config.default())

        public fun default(): ClientBuilder = ClientBuilder.new()
    }
}

// Can use new methods in web-sys when requiring v0.2.93.
// > `init.method(m)` to `init.setMethod(m)`
// For now, ignore their deprecation.
public fun fetch(req: Request): Result<Response> {
    // Build the js Request
    val init = RequestInit.new()
    init.method(req.method())
    // convert HeaderMap to Headers
    val jsHeaders = when (val tryResult = Headers.new().mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }
    for ((name, value) in req.headers()) {
        when (val tryResult = jsHeaders.append(name, when (val tryResult = value.toStr().mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }).mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }
    }
    init.headers(jsHeaders.into())
    // When req.cors is true, do nothing because the default mode is `cors`
    if (!req.cors) {
        init.mode(RequestMode.NoCors)
    }
    when (val matchVal = req.credentials) {
        null -> {}
        else -> {
            val creds = matchVal
            init.credentials(creds)
        }
    }
    when (val matchVal1 = req.cache) {
        null -> {}
        else -> {
            val cache = matchVal1
            init.setCache(cache)
        }
    }
    when (val matchVal2 = req.body()) {
        null -> {}
        else -> {
            val body = matchVal2
            if (!body.isEmpty()) {
                init.body(when (val tryResult = body.toJsValue()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }.asRef())
            }
        }
    }
    val abort = when (val tryResult = AbortGuard.new()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }
    when (val matchVal3 = req.timeout()) {
        null -> {}
        else -> {
            val timeout = matchVal3
            abort.timeout(timeout)
        }
    }
    init.signal(abort.signal())
    val jsReq = when (val tryResult = Request.newWithStrAndInit(req.url(), init).mapErr(wasm).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }
    // Await the fetch() promise
    val p = jsFetch(jsReq)
    val jsResp =
        when (val tryResult = promise<Response>(p).mapErr({ error ->
            if (error.toString() == "JsValue(\"reqwest::errors::TimedOut\")") {
                TimedOut.into()
            } else {
                error
            }
        }).mapErr(request)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Response, Error>(tryResult.errValue()) }
    // Convert from the js Response
    var resp = Response.builder().status(jsResp.status())
    val url = Url.parse(jsResp.url()).expectThrow("url parse")
    val jsHeaders1 = jsResp.headers()
    val jsIter = tryIter(jsHeaders1).expectThrow("headers try_iter").expectThrow("headers have an iterator")
    for (item in jsIter) {
        val item1 = item.expectThrow("headers iterator doesn't throw")
        val serializedHeaders: String = Json.stringify(item1).expectThrow("serialized headers").into()
        val (name1, value1) = fromStr(serializedHeaders).expectThrow("deserializable serialized headers")
        resp = resp.header(name1, value1)
    }
    return resp.body(jsResp).map({ resp1 -> Response.new(resp1, url, abort) }).mapErr(request)
}

public open class Config(
    public var headers: HeaderMap,
    public var error: Error?,
) {
    public open fun fmtFields(f: DebugStruct) {
        f.field("default_headers", this.headers)
    }

    public companion object {
        public fun default(): Config = Config(headers = HeaderMap.new(), error = null)
    }
}
