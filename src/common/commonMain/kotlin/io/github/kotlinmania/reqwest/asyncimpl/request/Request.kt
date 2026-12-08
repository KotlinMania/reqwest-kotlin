// port-lint: source async_impl/request.rs
package io.github.kotlinmania.reqwest.asyncimpl.request

import io.github.kotlinmania.reqwest.Header
import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.asyncimpl.client.Pending
import io.github.kotlinmania.reqwest.asyncimpl.multipart.Form
import io.github.kotlinmania.reqwest.asyncimpl.response.Response
import io.github.kotlinmania.reqwest.config.RequestConfig
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.error.Result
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
import io.github.kotlinmania.rustlang.core.future.future.Future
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
    public var version: Version,
    public var extensions: Extensions,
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
     * Get the extensions.
     */
    public open fun extensions(): Extensions = this.extensions

    /**
     * Get a mutable reference to the extensions.
     */
    public open fun extensionsMut(): kotlin.reflect.KMutableProperty0<Extensions> {
        return this::extensions
    }

    /**
     * Get the timeout.
     */
    public open fun timeout(): Duration? = RequestConfig.get(this.extensions)

    /**
     * Get a mutable reference to the timeout.
     */
    public open fun timeoutMut(): Duration? = RequestConfig.getMut(this.extensions)

    /**
     * Get the http version.
     */
    public open fun version(): Version = this.version

    /**
     * Get a mutable reference to the http version.
     */
    public open fun versionMut(): kotlin.reflect.KMutableProperty0<Version> {
        return this::version
    }

    /**
     * Attempt to clone the request.
     *
     * `None` is returned if the request can not be cloned, i.e. if the body is a stream.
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
        val req = Request.new(this.method().clone(), this.url().clone())
        req.timeoutMut() = this.timeout()
        (req.headersMut()).set(this.headers().clone())
        (req.versionMut()).set(this.version())
        (req.extensionsMut()).set(this.extensions().clone())
        req.body = body1
        return req
    }

    public open fun pieces(): List<Any?> = listOf(this.method, this.url, this.headers, this.body, this.version, this.extensions)

    public open fun fmt(f: StringBuilder) {
        fmtRequestFields(DebugStruct(f, "Request"), this).finish()
    }

    public companion object {
        /**
         * Constructs a new request.
         */
        public fun new(method: Method, url: Url): Request = Request(method = method, url = url, headers = HeaderMap.new(), body = null, version = Version.default(), extensions = Extensions.new())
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
     */
    public open fun <K, V> header(key: K, value: V): RequestBuilder = this.headerSensitive(key, value, false)

    /**
     * Add a `Header` to this Request with ability to define if `headerValue` is sensitive.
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
                                // We want to potentially make an non-sensitive header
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
     */
    public open fun <T> bearerAuth(token: T): RequestBuilder {
        val headerValue = "Bearer $token"
        return this.headerSensitive(Header.AUTHORIZATION, headerValue, true)
    }

    /**
     * Set the request body.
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
     * Sends a multipart/form-data body.
     *
     * ```kotlin
     * val client = Client.new()
     * val form = Form.new().text("key3", "value3").text("key4", "value4")
     * val response = client.post("your url").multipart(form).send().getOrElse { return Result.failure(it) }
     * ```
     *
     * In additional the request's body, the Content-Type and Content-Length fields are
     * appropriately set.
     */
    public open fun multipart(multipart: Form): RequestBuilder {
        var builder = this.header(CONTENT_TYPE, "multipart/form-data; boundary=${multipart.boundary()}")
        builder = when (val matchVal = multipart.computeLength()) {
            null -> builder
            else -> {
                val length = matchVal
                builder.header(CONTENT_LENGTH, length)
            }
        }
        when (val matchVal1 = builder.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal1.okValue()
                req.bodyMut() = multipart.stream()
            }
            else -> {}
        }
        return builder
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
     * Set HTTP version
     */
    public open fun version(version: Version): RequestBuilder {
        when (val matchVal = this.request) {
            is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                req.version = version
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
                    val matchVal1 = toString(form)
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
     * # Optional
     *
     * This requires the optional `json` feature enabled.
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

    // This was a shell only meant to help with rendered documentation.
    // However, docs.rs can now show the docs for the wasm platforms, so this
    // is no longer needed.
    //
    // You should not otherwise depend on this function. It's deprecation
    // is just to nudge people to reduce breakage. It may be removed in a
    // future patch version.
    public open fun fetchModeNoCors(): RequestBuilder = this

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
     * This method fails if there was an error while sending request,
     * redirect loop was detected or redirect limit was exhausted.
     *
     * # Example
     *
     * ```kotlin
     * val response = Client.new().get("https://hyper.rs").send().getOrElse { return Result.failure(it) }
     * ```
     */
    public open fun send(): Future<RustResult<Response, Error>> =
        run {
            val matchVal = this.request
            when (matchVal) { is RustResult.Ok<*, *> -> {
                val req = matchVal.okValue()
                this.client.executeRequest(req)
            }; is RustResult.Err<*, *> -> {
                val err = matchVal.errValue()
                Pending.newErr(err)
            } }
        }

    /**
     * Attempt to clone the RequestBuilder.
     *
     * `None` is returned if the RequestBuilder can not be cloned,
     * i.e. if the request body is a stream.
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
    public open fun tryClone(): RequestBuilder? = this.request.asRef().ok()?.let({ req -> req.tryClone() })?.let({ req -> RequestBuilder(client = this.client.clone(), request = RustResult.Ok<Request, Error>(req)) })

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

        public fun new(client: Client, request: Result<Request>): RequestBuilder {
            val builder = RequestBuilder(client = client, request = request)
            val auth = builder.request.asMut().ok()?.let({ req -> extractAuthority(req.url) })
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

public fun fmtRequestFields(f: DebugStruct, req: Request): DebugStruct = f.field("method", req.method).field("url", req.url).field("headers", req.headers)

/**
 * Check the request URL for a "username:password" type authority, and if
 * found, remove it from the URL and return it.
 */
public fun extractAuthority(url: Url): Pair<String, String?>? {
    if (url.hasAuthority()) {
        val username: String = (percentDecode(url.username().encodeToByteArray().map { it.toUByte() }).decodeUtf8().ok() ?: return null).into()
        val password =
            url.password().andThen({ pass ->
                percentDecode(pass.encodeToByteArray().map { it.toUByte() }).decodeUtf8().ok()?.let(String::from)
            })
        if (!username.isEmpty() || password != null) {
            url.setUsername("").expect("has_authority means set_username shouldn't fail")
            url.setPassword(null).expect("has_authority means set_password shouldn't fail")
            return Pair(username, password)
        }
    }
    return null
}

public fun tryFromRequest(req: HttpRequest<Body>): Result<Request> {
    val (parts, body) = req.intoParts()
    val method = parts.method
    val uri = parts.uri
    val headers = parts.headers
    val version = parts.version
    val extensions = parts.extensions
    val url = when (val tryResult = Url.parse(uri.toString()).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<Request, Error>(tryResult.errValue()) }
    return RustResult.Ok<Request, Error>(Request(method = method, url = url, headers = headers, body = body.into(), version = version, extensions = extensions))
}

public fun tryFromHttpRequestBody(req: Request): Result<HttpRequest<Body>> {
    val method = req.method
    val url = req.url
    val headers = req.headers
    val body = req.body
    val version = req.version
    val extensions = req.extensions
    val req1 = when (val tryResult = HttpRequest.builder().version(version).method(method).uri(url.asStr()).body((body ?: Body.empty())).mapErr(builder)) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err<HttpRequest<Body>, Error>(tryResult.errValue()) }
    req1.headersMut() = headers
    req1.extensionsMut() = extensions
    return RustResult.Ok<HttpRequest<Body>, Error>(req1)
}
