// port-lint: source blocking/request.rs
package io.github.kotlinmania.reqwest.blocking.request

import io.github.kotlinmania.reqwest.Header
import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.asyncimpl.request.extractAuthority
import io.github.kotlinmania.reqwest.blocking.body.Body
import io.github.kotlinmania.reqwest.blocking.client.Client
import io.github.kotlinmania.reqwest.blocking.multipart.Form
import io.github.kotlinmania.reqwest.blocking.response.Response
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.Sender
import io.github.kotlinmania.reqwest.error.body
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.header.CONTENT_LENGTH
import io.github.kotlinmania.reqwest.header.CONTENT_TYPE
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderName
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.reqwest.util.replaceHeaders
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A request which can be executed with `Client.execute()`.
 */
public open class Request(
    public var body: Body?,
    public var inner: io.github.kotlinmania.reqwest.asyncimpl.request.Request,
) {
    /**
     * Get the method.
     */
    public open fun method(): Method = this.inner.method()

    /**
     * Get a mutable reference to the method.
     */
    public open fun methodMut(): Method = this.inner.methodMut()

    /**
     * Get the url.
     */
    public open fun url(): Url = this.inner.url()

    /**
     * Get a mutable reference to the url.
     */
    public open fun urlMut(): Url = this.inner.urlMut()

    /**
     * Get the headers.
     */
    public open fun headers(): HeaderMap = this.inner.headers()

    /**
     * Get a mutable reference to the headers.
     */
    public open fun headersMut(): HeaderMap = this.inner.headersMut()

    /**
     * Get the http version.
     */
    public open fun version(): Version = this.inner.version()

    /**
     * Get a mutable reference to the http version.
     */
    public open fun versionMut(): Version = this.inner.versionMut()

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
    public open fun timeout(): Duration? = this.inner.timeout()

    /**
     * Get a mutable reference to the timeout.
     */
    public open fun timeoutMut(): Duration? = this.inner.timeoutMut()

    /**
     * Attempts to clone the `Request`.
     *
     * None is returned if a body is which can not be cloned. This can be because the body is a
     * stream.
     */
    public open fun tryClone(): Request? {
        val body2 =
            when (val matchVal = this.body) {
                null -> {
                    null
                }
                else -> {
                    val body = matchVal
                    when (val matchVal1 = body.tryClone()) {
                        null -> {
                            return null
                        }
                        else -> {
                            val body1 = matchVal1
                            body1
                        }
                    }
                }
            }
        val req = Request.new(this.method().clone(), this.url().clone())
        req.timeoutMut() = this.timeout()
        req.headersMut() = this.headers().clone()
        req.versionMut() = this.version().clone()
        req.body = body2
        return req
    }

    public open fun intoAsync(): Pair<io.github.kotlinmania.reqwest.asyncimpl.request.Request, Sender?> {
        val reqAsync = this.inner
        val body =
            this.body?.let({ body ->
                val (tx, body1, len) = body.intoAsync()
                if (len != null) {
                    val len1 = len
                    reqAsync.headersMut().insert(CONTENT_LENGTH, len1.into())
                }
                (reqAsync.bodyMut()).set(body1)
                tx
            })
        return Pair(reqAsync, body)
    }

    public open fun fmt(f: StringBuilder) {
        fmtRequestFields(DebugStruct(f, "Request"), this).finish()
    }

    public companion object {
        /**
         * Constructs a new request.
         */
        public fun new(method: Method, url: Url): Request = Request(body = null, inner = io.github.kotlinmania.reqwest.asyncimpl.request.Request.new(method, url))
    }
}

/**
 * A builder to construct the properties of a `Request`.
 *
 * To construct a `RequestBuilder`, refer to the `Client` documentation.
 */
public open class RequestBuilder internal constructor(
    public var client: Client,
    requestCtorArg: Result<Request>,
) {
    public var request: Result<Request> = requestCtorArg
        internal set

    /**
     * Add a `Header` to this Request.
     *
     * ```kotlin
     * import reqwest.header.USER_AGENT
     *
     * val client = Client.new()
     * val res = client.get("https://www.rust-lang.org").header(USER_AGENT, "foo").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun <K, V> header(key: K, value: V): RequestBuilder = this.headerSensitive(key, value, false)

    /**
     * Add a `Header` to this Request with ability to define if headerValue is sensitive.
     */
    public open fun <K, V> headerSensitive(key: K, value: V, sensitive: Boolean): RequestBuilder {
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
                                // We want to potentially make an unsensitive header
                                // to be sensitive, not the reverse. So, don't turn off
                                // a previously sensitive header.
                                if (sensitive) {
                                    value1.setSensitive(true)
                                }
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
     *
     * ```kotlin
     * import reqwest.header.CONTENT_TYPE
     * import reqwest.header.HeaderMap
     * import reqwest.header.HeaderValue
     * import reqwest.header.USER_AGENT
     *
     * fun constructHeaders(): HeaderMap {
     *     var headers = HeaderMap.new()
     *     headers.insert(USER_AGENT, HeaderValue.fromStatic("reqwest"))
     *     headers.insert(CONTENT_TYPE, HeaderValue.fromStatic("image/png"))
     *     return headers
     * }
     * val file = File.open("muchBeauty.png").getOrElse { return Result.failure(it) }
     * val client = Client.new()
     * val res = client.post("http://httpbin.org/post").headers(constructHeaders()).body(file).send().getOrElse { return Result.failure(it) }
     * ```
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
     * Enable HTTP basic authentication.
     *
     * ```kotlin
     * val client = Client.new()
     * val resp = client.delete("http://httpbin.org/delete").basicAuth("admin", "good password").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun <U, P> basicAuth(username: U, password: P?): RequestBuilder {
        val headerValue = io.github.kotlinmania.reqwest.util.basicAuth(username, password)
        return this.headerSensitive(Header.AUTHORIZATION, headerValue, true)
    }

    /**
     * Enable HTTP bearer authentication.
     *
     * ```kotlin
     * val client = Client.new()
     * val resp = client.delete("http://httpbin.org/delete").bearerAuth("token").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun <T> bearerAuth(token: T): RequestBuilder {
        val headerValue = "Bearer $token"
        return this.headerSensitive(Header.AUTHORIZATION, headerValue, true)
    }

    /**
     * Set the request body.
     *
     * # Examples
     *
     * Using a string:
     *
     * ```kotlin
     * val client = Client.new()
     * val res = client.post("http://httpbin.org/post").body("from a &str!").send().getOrElse { return Result.failure(it) }
     * ```
     *
     * Using a `File`:
     *
     * ```kotlin
     * val file = File.open("fromAFile.txt").getOrElse { return Result.failure(it) }
     * val client = Client.new()
     * val res = client.post("http://httpbin.org/post").body(file).send().getOrElse { return Result.failure(it) }
     * ```
     *
     * Using arbitrary bytes:
     *
     * ```kotlin
     * // from bytes!
     * val bytes: List<UByte> = mutableListOf(1u.toUByte(), 10u.toUByte(), 100u.toUByte())
     * val client = Client.new()
     * val res = client.post("http://httpbin.org/post").body(bytes).send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun body(body: Body): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.bodyMut() = body
            }
            else -> {}
        }
        return this
    }

    /**
     * Enables a request timeout.
     *
     * The timeout is applied from when the request starts connecting until the
     * response body has finished. It affects only this request and overrides
     * the timeout configured using `ClientBuilder.timeout()`.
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
     * Modify the query string of the URL.
     *
     * Modifies the URL of this request, adding the parameters provided.
     * This method appends and does not overwrite. This means that it can
     * be called multiple times and that existing query parameters are not
     * overwritten if the same key is used. The key will simply show up
     * twice in the query string.
     * Calling `.query([("foo", "a"), ("foo", "b")])` gives `"foo=a&foo=b"`.
     *
     * ```kotlin
     * val client = Client.new()
     * val res = client.get("http://httpbin.org").query(listOf(Pair("lang", "rust"))).send().getOrElse { return Result.failure(it) }
     * ```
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
                val serializer = serdeurlencoded.Serializer.new(pairs)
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
     * Set HTTP version
     */
    public open fun version(version: Version): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.versionMut() = version
            }
            else -> {}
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
     * ```kotlin
     * var params = mutableMapOf()
     * params.put("lang", "rust")
     * val client = Client.new()
     * val res = client.post("http://httpbin.org").form(params).send().getOrElse { return Result.failure(it) }
     * ```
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
                    val matchVal1 = serdeurlencoded.toString(form)
                    when (matchVal1) { is RustResult.Ok<*, *> -> {
                        val body = matchVal1.okValue()
                        req.headersMut().entry(CONTENT_TYPE).orInsert(HeaderValue.fromStatic("application/x-www-form-urlencoded"))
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
     * Send a JSON body.
     *
     * Sets the body to the JSON serialization of the passed value, and
     * also sets the `Content - Type: application / json` header.
     *
     * # Optional
     *
     * This requires the optional `json` feature enabled.
     *
     * # Examples
     *
     * ```kotlin
     * var map = mutableMapOf()
     * map.put("lang", "rust")
     * val client = Client.new()
     * val res = client.post("http://httpbin.org").json(map).send().getOrElse { return Result.failure(it) }
     * ```
     *
     * # Errors
     *
     * Serialization can fail if `T`s implementation of `Serialize` decides to
     * fail, or if `T` contains a map with non-string keys.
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
                        if (!req.headers().containsKey(CONTENT_TYPE)) {
                            req.headersMut().insert(CONTENT_TYPE, HeaderValue.fromStatic("application/json"))
                        }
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
     * Sends a multipart/form-data body.
     *
     * ```kotlin
     * val client = Client.new()
     * val form = Form.new().text("key3", "value3").file("file", "/path/to/field").getOrElse { return Result.failure(it) }
     * val response = client.post("your url").multipart(form).send().getOrElse { return Result.failure(it) }
     * ```
     *
     * See [`multipart`](multipart/) for more examples.
     */
    public open fun multipart(multipart: Form): RequestBuilder {
        val builder = this.header(CONTENT_TYPE, "multipart/form-data; boundary=${multipart.boundary()}")
        when (val matchVal = builder.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.bodyMut() = when (val matchVal1 = multipart.computeLength()) {
                    null -> Body.new(multipart.reader())
                    else -> {
                        val length = matchVal1
                        Body.sized(multipart.reader(), length)
                    }
                }
            }
            else -> {}
        }
        return builder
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
     * Constructs the Request and sends it the target URL, returning a Response.
     *
     * # Errors
     *
     * This method fails if there was an error while sending request,
     * redirect loop was detected or redirect limit was exhausted.
     */
    public open fun send(): Result<Response> {
        return this.client.execute(when (val tryResult = this.request) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })
    }

    /**
     * Attempts to clone the `RequestBuilder`.
     *
     * None is returned if a body is which can not be cloned. This can be because the body is a
     * stream.
     *
     * # Examples
     *
     * With a static body
     *
     * ```kotlin
     * val client = Client.new()
     * val builder = client.post("http://httpbin.org/post").body("from a &str!")
     * val clone = builder.tryClone()
     * check(clone != null)
     * ```
     *
     * Without a body
     *
     * ```kotlin
     * val client = Client.new()
     * val builder = client.get("http://httpbin.org/get")
     * val clone = builder.tryClone()
     * check(clone != null)
     * ```
     *
     * With a non-cloneable body
     *
     * ```kotlin
     * val client = Client.new()
     * val builder = client.get("http://httpbin.org/get").body(Body.new(ArrayDeque()))
     * val clone = builder.tryClone()
     * check(clone == null)
     * ```
     */
    public open fun tryClone(): RequestBuilder? = this.request.asRef().ok()?.let({ req -> req.tryClone() })?.let({ req -> RequestBuilder(client = this.client.clone(), request = RustResult.Ok(req)) })

    public companion object {
        public operator fun invoke(
            client: Client,
            request: Result<Request>,
        ): RequestBuilder = RequestBuilder(
            client = client,
            requestCtorArg = request,
        )

        public fun new(client: Client, request: Result<Request>): RequestBuilder {
            val builder = RequestBuilder(client = client, request = request)
            val auth = builder.request.asMut().ok()?.let({ req -> extractAuthority(req.urlMut()) })
            return if (auth != null) {
                val username = auth.first
                val password = auth.second
                builder.basicAuth(username, password)
            } else {
                builder
            }
        }

        /**
         * Assemble a builder starting from an existing `Client` and a `Request`.
         */
        public fun fromParts(client: Client, request: Request): RequestBuilder = RequestBuilder(client = client, request = RustResult.Ok(request))
    }
}

public fun tryFromRequest(req: HttpRequest<Body>): Result<Request> {
    val (parts, body) = req.intoParts()
    val method = parts.method
    val uri = parts.uri
    val headers = parts.headers
    val url = when (val tryResult = Url.parse(uri.toString()).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) }
    var inner = io.github.kotlinmania.reqwest.asyncimpl.request.Request.new(method, url)
    replaceHeaders(inner.headersMut(), headers)
    return RustResult.Ok(Request(body = body.into(), inner = inner))
}

public fun fmtRequestFields(f: DebugStruct, req: Request): DebugStruct = f.field("method", req.method()).field("url", req.url()).field("headers", req.headers())
