// port-lint: source wasm/request.rs
package io.github.kotlinmania.reqwest.wasm.request

import io.github.kotlinmania.reqwest.Header
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.header.CONTENT_TYPE
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderName
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.util.replaceHeaders
import io.github.kotlinmania.reqwest.wasm.body.Body
import io.github.kotlinmania.reqwest.wasm.client.Client
import io.github.kotlinmania.reqwest.wasm.multipart.Form
import io.github.kotlinmania.reqwest.wasm.response.Response
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A request which can be executed with `Client.execute()`.
 */
public open class Request(
    public var method: Method,
    public var url: Url,
    public var headers: HeaderMap,
    public var body: Body?,
    public var timeout: Duration?,
    public var cors: Boolean,
    public var credentials: RequestCredentials?,
    public var cache: RequestCache?,
) {
    /**
     * Get the method.
     */
    public open fun method(): Method = this.method

    /**
     * Get a mutable reference to the method.
     */
    public open fun methodMut(): kotlin.reflect.KMutableProperty0<Method> {
        return this::method
    }

    /**
     * Get the url.
     */
    public open fun url(): Url = this.url

    /**
     * Get a mutable reference to the url.
     */
    public open fun urlMut(): kotlin.reflect.KMutableProperty0<Url> {
        return this::url
    }

    /**
     * Get the headers.
     */
    public open fun headers(): HeaderMap = this.headers

    /**
     * Get a mutable reference to the headers.
     */
    public open fun headersMut(): kotlin.reflect.KMutableProperty0<HeaderMap> {
        return this::headers
    }

    /**
     * Get the body.
     */
    public open fun body(): Body? = this.body

    /**
     * Get a mutable reference to the body.
     */
    public open fun bodyMut(): kotlin.reflect.KMutableProperty0<Body?> {
        return this::body
    }

    /**
     * Get the timeout.
     */
    public open fun timeout(): Duration? = this.timeout

    /**
     * Get a mutable reference to the timeout.
     */
    public open fun timeoutMut(): kotlin.reflect.KMutableProperty0<Duration?> {
        return this::timeout
    }

    /**
     * Attempts to clone the `Request`.
     *
     * None is returned if a body is which can not be cloned.
     */
    public open fun tryClone(): Request? {
        val body1 =
            when (val matchVal = this.body) {
                null -> null
                else -> {
                    val body = matchVal
                    (body.tryClone() ?: return null)
                }
            }
        return Request(method = this.method.clone(), url = this.url.clone(), headers = this.headers.clone(), body = body1, timeout = this.timeout, cors = this.cors, credentials = this.credentials, cache = this.cache)
    }

    public open fun fmt(f: StringBuilder) {
        fmtRequestFields(DebugStruct(f, "Request"), this).finish()
    }

    public companion object {
        /**
         * Constructs a new request.
         */
        public fun new(method: Method, url: Url): Request = Request(method = method, url = url, headers = HeaderMap.new(), body = null, timeout = null, cors = true, credentials = null, cache = null)
    }
}

/**
 * A builder to construct the properties of a `Request`.
 */
public open class RequestBuilder internal constructor(
    public var client: Client,
    requestCtorArg: Result<Request>,
) {
    public var request: Result<Request> = requestCtorArg
        internal set

    /**
     * Modify the query string of the URL.
     *
     * Modifies the URL of this request, adding the parameters provided.
     * This method appends and does not overwrite. This means that it can
     * be called multiple times and that existing query parameters are not
     * overwritten if the same key is used. The key will simply show up
     * twice in the query string.
     * Calling `.query([("foo", "a"), ("foo", "b")])` gives `"foo=a&foo=b"`.
     *
     * # Note
     * This method does not support serializing a single key-value
     * pair. Instead of using `.query(("key", "val"))`, use a sequence, such
     * as `.query([("key", "val")])`. It's also possible to serialize structs
     * and maps into a key-value pair.
     *
     * # Errors
     * This method will fail if the object you provide cannot be serialized
     * into a query string.
     */
    public open fun <T : Serialize> query(query: T): RequestBuilder {
        var error = null
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                val url = req.urlMut()
                val pairs = url.queryPairsMut()
                val serializer = Serializer.new(pairs)
                when (val matchVal1 = query.serialize(serializer)) {
                    is RustResult.Err<*, *> -> {
                        val err = matchVal1.errValue()
                        error = builder(err)
                    }
                    else -> {}
                }
            }
            else -> {}
        }
        when (val matchVal2 = this.request) {
            is RustResult.Ok<*, *> -> {
                val req1 = matchVal2.okValue()
                when (val matchVal3 = req1.url().query()) {
                    is Some<*> -> {
                        req1.urlMut().setQuery(null)
                    }
                    else -> {}
                }
            }
            else -> {}
        }
        if (error != null) {
            val err1 = error
            this.request = RustResult.Err(err1)
        }
        return this
    }

    /**
     * Send a form body.
     *
     * Sets the body to the url encoded serialization of the passed value,
     * and also sets the `Content - Type: application / x - www - form - urlencoded`
     * header.
     *
     * # Errors
     *
     * This method fails if the passed value cannot be serialized into
     * url encoded format
     */
    public open fun <T : Serialize> form(form: T): RequestBuilder {
        var error = null
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                run {
                    val matchVal1 = toString(form)
                    when (matchVal1) { is RustResult.Ok<*, *> -> {
                        val body = matchVal1.okValue()
                        req.headersMut().insert(CONTENT_TYPE, HeaderValue.fromStatic("application/x-www-form-urlencoded"))
                        req.bodyMut() = body.into()
                    }; is RustResult.Err<*, *> -> {
                        val err = matchVal1.errValue()
                        error = builder(err)
                    } }
                }
            }
            else -> {}
        }
        if (error != null) {
            val err1 = error
            this.request = RustResult.Err(err1)
        }
        return this
    }

    /**
     * Set the request json
     */
    public open fun <T : Serialize> json(json: T): RequestBuilder {
        var error = null
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                run {
                    val matchVal1 = serdejson.toVec(json)
                    when (matchVal1) { is RustResult.Ok<*, *> -> {
                        val body = matchVal1.okValue()
                        req.headersMut().insert(CONTENT_TYPE, HeaderValue.fromStatic("application/json"))
                        req.bodyMut() = body.into()
                    }; is RustResult.Err<*, *> -> {
                        val err = matchVal1.errValue()
                        error = builder(err)
                    } }
                }
            }
            else -> {}
        }
        if (error != null) {
            val err1 = error
            this.request = RustResult.Err(err1)
        }
        return this
    }

    /**
     * Enable HTTP basic authentication.
     */
    public open fun <U, P> basicAuth(username: U, password: P?): RequestBuilder {
        val headerValue = io.github.kotlinmania.reqwest.util.basicAuth(username, password)
        return this.header(Header.AUTHORIZATION, headerValue)
    }

    /**
     * Enable HTTP bearer authentication.
     */
    public open fun <T> bearerAuth(token: T): RequestBuilder {
        val headerValue = "Bearer $token"
        return this.header(Header.AUTHORIZATION, headerValue)
    }

    /**
     * Set the request body.
     */
    public open fun body(body: Body): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.body = body
            }
            else -> {}
        }
        return this
    }

    /**
     * Enables a request timeout.
     */
    public open fun timeout(timeout: Duration): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.timeoutMut() = timeout
            }
            else -> {}
        }
        return this
    }

    /**
     * Note
     */
    public open fun multipart(multipart: Form): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.bodyMut() = Body.fromForm(multipart)
            }
            else -> {}
        }
        return this
    }

    /**
     * Add a `Header` to this Request.
     */
    public open fun <K, V> header(key: K, value: V): RequestBuilder {
        var error = null
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                run {
                    val matchVal1 = HeaderName.tryFrom(key)
                    when (matchVal1) { is RustResult.Ok<*, *> -> {
                        val key1 = matchVal1.okValue()
                        run {
                            val matchVal2 = HeaderValue.tryFrom(value)
                            when (matchVal2) { is RustResult.Ok<*, *> -> {
                                val value1 = matchVal2.okValue()
                                req.headersMut().append(key1, value1)
                            }; is RustResult.Err<*, *> -> {
                                val e = matchVal2.errValue()
                                error = builder(e.into())
                            } }
                        }
                    }; is RustResult.Err<*, *> -> {
                        val e1 = matchVal1.errValue()
                        error = builder(e1.into())
                    } }
                }
            }
            else -> {}
        }
        if (error != null) {
            val err = error
            this.request = RustResult.Err(err)
        }
        return this
    }

    /**
     * Add a set of Headers to the existing ones on this Request.
     *
     * The headers will be merged in to any already set.
     */
    public open fun headers(headers: Header.HeaderMap): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                replaceHeaders(req.headersMut(), headers)
            }
            else -> {}
        }
        return this
    }

    /**
     * Disable CORS on fetching the request.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request mode][mdn] will be set to no-cors'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/mode
     */
    public open fun fetchModeNoCors(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cors = false
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch credentials to same-origin'
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request credentials][mdn] will be set to same-origin'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/credentials
     */
    public open fun fetchCredentialsSameOrigin(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.credentials = RequestCredentials.SameOrigin
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch credentials to `include`
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request credentials][mdn] will be set to `include`.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/credentials
     */
    public open fun fetchCredentialsInclude(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.credentials = RequestCredentials.Include
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch credentials to `omit`
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request credentials][mdn] will be set to `omit`.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/credentials
     */
    public open fun fetchCredentialsOmit(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.credentials = RequestCredentials.Omit
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to `default`.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to `default`.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheDefault(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.Default
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to no-store'.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to no-store'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheNoStore(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.NoStore
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to `reload`.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to `reload`.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheReload(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.Reload
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to no-cache'.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to no-cache'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheNoCache(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.NoCache
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to force-cache'.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to force-cache'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheForceCache(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.ForceCache
            }
            else -> {}
        }
        return this
    }

    /**
     * Set fetch cache mode to only-if-cached'.
     *
     * # WASM
     *
     * This option is only effective with WebAssembly target.
     *
     * The [request cache][mdn] will be set to only-if-cached'.
     *
     * [mdn]: https://developer.mozilla.org/en-US/docs/Web/API/Request/cache
     */
    public open fun fetchCacheOnlyIfCached(): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.cache = RequestCache.OnlyIfCached
            }
            else -> {}
        }
        return this
    }

    /**
     * Build a `Request`, which can be inspected, modified and executed with
     * `Client.execute()`.
     */
    public open fun build(): Result<Request> = this.request

    /**
     * Build a `Request`, which can be inspected, modified and executed with
     * `Client.execute()`.
     *
     * This is similar to [RequestBuilder.build], but also returns the
     * embedded `Client`.
     */
    public open fun buildSplit(): Pair<Client, Result<Request>> = Pair(this.client, this.request)

    /**
     * Constructs the Request and sends it to the target URL, returning a
     * future Response.
     *
     * # Errors
     *
     * This method fails if there was an error while sending request.
     *
     * # Example
     *
     * ```kotlin
     * val response = Client.new().get("https://hyper.rs").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun send(): Result<Response> {
        val req = when (val tryResult = this.request) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
        return this.client.executeRequest(req)
    }

    /**
     * Attempt to clone the RequestBuilder.
     *
     * `None` is returned if the RequestBuilder can not be cloned.
     *
     * # Examples
     *
     * ```kotlin
     * val client = Client.new()
     * val builder = client.post("http://httpbin.org/post").body("from a &str!")
     * val clone = builder.tryClone()
     * check(clone != null)
     * ```
     */
    public open fun tryClone(): RequestBuilder? = this.request.asRef().ok()?.let({ req -> req.tryClone() })?.let({ req -> RequestBuilder(client = this.client.clone(), request = RustResult.Ok(req)) })

    public open fun fmt(f: StringBuilder) {
        val builder = DebugStruct(f, "RequestBuilder")
        run {
            val matchVal = this.request
            when (matchVal) { is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                fmtRequestFields(builder, req).finish()
            }; is RustResult.Err<*, *> -> {
                val err = matchVal.errValue()
                builder.field("error", err).finish()
            } }
        }
    }

    public companion object {
        public operator fun invoke(
            client: Client,
            request: Result<Request>,
        ): RequestBuilder = RequestBuilder(
            client = client,
            requestCtorArg = request,
        )

        public fun new(client: Client, request: Result<Request>): RequestBuilder = RequestBuilder(client = client, request = request)

        /**
         * Assemble a builder starting from an existing `Client` and a `Request`.
         */
        public fun fromParts(client: Client, request: Request): RequestBuilder = RequestBuilder(client = client, request = RustResult.Ok(request))
    }
}

public fun fmtRequestFields(f: DebugStruct, req: Request): DebugStruct = f.field("method", req.method).field("url", req.url).field("headers", req.headers)

public fun tryFromRequest(req: HttpRequest<Body>): Result<Request> {
    val (parts, body) = req.intoParts()
    val method = parts.method
    val uri = parts.uri
    val headers = parts.headers
    val url = when (val tryResult = Url.parse(uri.toString()).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
    return RustResult.Ok(Request(method = method, url = url, headers = headers, body = body.into(), timeout = null, cors = true, credentials = null, cache = null))
}

public fun tryFromHttpRequestBody(req: Request): Result<HttpRequest<Body>> {
    val method = req.method
    val url = req.url
    val headers = req.headers
    val body = req.body
    val req1 = when (val tryResult = HttpRequest.builder().method(method).uri(url.asStr()).body((body ?: Body.from(Bytes.default()))).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
    req1.headersMut() = headers
    return RustResult.Ok(req1)
}
