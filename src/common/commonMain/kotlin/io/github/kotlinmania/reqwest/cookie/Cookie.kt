// port-lint: source cookie.rs
package io.github.kotlinmania.reqwest.cookie

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.request.Request
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.header.SET_COOKIE
import io.github.kotlinmania.reqwest.util.addCookieHeader
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context
import io.github.kotlinmania.rustlang.std.sync.nonpoison.rwlock.RwLock
import io.github.kotlinmania.rustlang.std.time.SystemTime

// HTTP Cookies

public typealias Response<ResBody> = Response<ResBody>

/**
 * Actions for a persistent cookie store providing session support.
 */
public interface CookieStore {
    /**
     * Store a set of Set-Cookie header values received from `url`
     */
    public fun setCookies(cookieHeaders: Any, url: Url)

    /**
     * Get any Cookie values in the store for `url`
     */
    public fun cookies(url: Url): HeaderValue?
}

/**
 * A single HTTP cookie.
 */
public open class Cookie(
    public var value: Cookie,
) {
    public var field0: Cookie
        get() = value
        set(v) {
            value = v
        }

    // ===== impl Cookie =====

    /**
     * The name of the cookie.
     */
    public open fun name(): String = this.value.name()

    /**
     * The value of the cookie.
     */
    public open fun value(): String = this.value.value()

    /**
     * Returns true if the `HttpOnly` directive is enabled.
     */
    public open fun httpOnly(): Boolean = this.value.httpOnly().unwrapOr(false)

    /**
     * Returns true if the `Secure` directive is enabled.
     */
    public open fun secure(): Boolean = this.value.secure().unwrapOr(false)

    /**
     * Returns true if  `SameSite` directive is `Lax`.
     */
    public open fun sameSiteLax(): Boolean = this.value.sameSite() == SameSite.Lax

    /**
     * Returns true if  `SameSite` directive is `Strict`.
     */
    public open fun sameSiteStrict(): Boolean = this.value.sameSite() == SameSite.Strict

    /**
     * Returns the path directive of the cookie, if set.
     */
    public open fun path(): String? = this.value.path()

    /**
     * Returns the domain directive of the cookie, if set.
     */
    public open fun domain(): String? = this.value.domain()

    /**
     * Get the Max-Age information.
     */
    public open fun maxAge(): Duration? =
        this.value.maxAge()?.let({ d ->
            d.tryInto().expect("time::Duration into std::time::Duration")
        })

    /**
     * The cookie expiration time.
     */
    public open fun expires(): SystemTime? =
        when (val matchVal = this.value.expires()) {
            is Expiration.DateTime -> {
                val (offset) = matchVal as Expiration.DateTime
                SystemTime.from(offset)
            }
            null -> null
            Expiration.Session -> null
        }

    public open fun fmt(f: StringBuilder) {
        this.value.fmt(f)
    }

    public companion object {
        public fun parse(value: HeaderValue): Result<Cookie, CookieParseError> = String.fromUtf8(value.asBytes()).mapErr(ParseError::from).andThen(Cookie::parse).mapErr({ CookieParseError(it) }).map({ Cookie(it) })
    }
}

/**
 * A good default `CookieStore` implementation.
 *
 * This is the implementation used when simply calling `cookieStore(true)`.
 * This type is exposed to allow creating one and filling it with some
 * existing cookies more easily, before creating a `Client`.
 *
 * For more advanced scenarios, such as needing to serialize the store or
 * manipulate it between requests, you may refer to the
 * [reqwestCookieStore crate](https://crates.io/crates/reqwestCookieStore).
 */
public open class Jar internal constructor(
    valueCtorArg: RwLock<CookieStore>,
) : CookieStore {
    public var value: RwLock<CookieStore> = valueCtorArg
        internal set

    public var field0: RwLock<CookieStore>
        get() = value
        set(v) {
            value = v
        }

    // ===== impl Jar =====

    /**
     * Add a cookie to this jar.
     *
     * # Example
     *
     * ```kotlin
     * import reqwest.Url
     * import reqwest.cookie.Jar
     *
     * val cookie = "foo=bar; Domain=yolo.local"
     * val url = "https://yolo.local".parse<Url>().unwrap()
     * val jar = Jar.default()
     * jar.addCookieStr(cookie, url)
     * // and now add to a `ClientBuilder`?
     * ```
     */
    public open fun addCookieStr(cookie: String, url: Url) {
        val cookies = ArrayDeque(listOfNotNull(Cookie.parse(cookie).ok()?.let({ c -> c.intoOwned() })))
        this.value.write().unwrap().storeResponseCookies(cookies, url)
    }

    public override fun setCookies(cookieHeaders: Any, url: Url) {
        val iter = cookieHeaders.mapNotNull({ value -> Cookie.parse(value).map({ c -> c.value.intoOwned() }).ok() })
        this.value.write().unwrap().storeResponseCookies(iter, url)
    }

    public override fun cookies(url: Url): HeaderValue? {
        val s = this.value.read().unwrap().getRequestValues(url).map({ (name, value) -> "$name=$value" }).collect<Vec>().join("; ")
        if (s.isEmpty()) {
            return null
        }
        return HeaderValue.fromMaybeShared(Bytes.from(s)).ok()
    }

    public companion object {
        public operator fun invoke(
            value: RwLock<CookieStore>,
        ): Jar = Jar(
            valueCtorArg = value,
        )
    }
}

public fun extractResponseCookieHeaders(headers: HeaderMap): Any = headers.getAll(SET_COOKIE).iter()

public fun extractResponseCookies(headers: HeaderMap): Any = headers.getAll(SET_COOKIE).iter().map({ value -> Cookie.parse(value) })

/**
 * Error representing a parse failure of a Set-Cookie' header.
 */
public open class CookieParseError(
    public var value: ParseError,
) : Error {
    public var field0: ParseError
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(f: StringBuilder) {
        this.value.fmt(f)
    }

    public open fun fmtDisplay(f: StringBuilder) {
        this.value.fmt(f)
    }

    public companion object
}

/**
 * A [Service] that adds cookie support to a lower-level [Service].
 */
public open class CookieService<S>(
    public var inner: S,
    public var cookieStore: CookieStore?,
) : Service<Request<ReqBody>> {
    public open fun clone(): CookieService<S> = CookieService(inner, cookieStore)

    public open fun pollReady(cx: Context): Poll<Result<Unit, Error>> = this.inner.pollReady(cx)

    public open fun call(req: Request<ReqBody>): ResponseFuture<S, ReqBody> {
        val clone = this.inner.clone()
        val inner = replace(this.inner, clone)
        val url = Url.parse(req.uri().toString()).expect("invalid URL")
        when (val matchVal = this.cookieStore) {
            null -> {}
            else -> {
                val cookieStore = matchVal
                if (req.headers().get(Cookie) == null) {
                    val headers = req.headersMut()
                    addCookieHeader(headers, cookieStore, url)
                }
            }
        }
        val cookieStore1 = this.cookieStore
        return ResponseFuture(future = inner.call(req), cookieStore = cookieStore1, url = url)
    }

    public companion object {
        /**
         * Create a new [CookieService].
         */
        public fun <S> new(inner: S, cookieStore: CookieStore?): CookieService<S> = CookieService(inner = inner, cookieStore = cookieStore)
    }
}

public fun <S, ReqBody, ResBody> ResponseFuture<S, ReqBody>.poll(cx: Context): Poll<Result<Response<ResBody>, Error>> where S : Service<Request<ReqBody>, Response<ResBody>>, ReqBody : Body {
    val cookieStore = this.cookieStore.clone()
    val url = this.url.clone()
    val res = ready(when (val tryResult = this.project().future.asMut().poll(cx)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()) })
    when (val matchVal = cookieStore.asRef()) {
        null -> {}
        else -> {
            val cookieStore1 = matchVal
            val cookies = extractResponseCookieHeaders(res.headers()).peekable()
            if (cookies.peek() != null) {
                cookieStore1.setCookies(cookies, url)
            }
        }
    }
    return Poll.Ready(Result.Ok(res))
}
