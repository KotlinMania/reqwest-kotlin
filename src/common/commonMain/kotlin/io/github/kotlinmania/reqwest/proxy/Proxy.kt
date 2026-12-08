// port-lint: source proxy.rs
package io.github.kotlinmania.reqwest.proxy

import io.github.kotlinmania.reqwest.Url
import io.github.kotlinmania.reqwest.error.BadScheme
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.error.builder
import io.github.kotlinmania.reqwest.intourl.IntoUrl
import io.github.kotlinmania.reqwest.intourl.intoUrl
import io.github.kotlinmania.reqwest.util.basicAuth
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// # Internals
//
// This module is a couple pieces:
//
// - The public builder API
// - The internal built types that our Connector knows how to use.
//
// The user creates a builder (`reqwest.Proxy`), and configures any extras.
// Once that type is passed to the `ClientBuilder`, we convert it into the
// built matcher types, making use of `hyper - util`s matchers.

/**
 * Configuration of a proxy that a `Client` should pass requests to.
 *
 * A `Proxy` has a couple pieces to it:
 *
 * - a URL of how to talk to the proxy
 * - rules on what `Client` requests should be directed to the proxy
 *
 * For instance, let's look at `Proxy.http`:
 *
 * ```kotlin
 * val proxy = Proxy.http("https://secure.example").getOrElse { return Result.failure(it) }
 * ```
 *
 * This proxy will intercept all HTTP requests, and make use of the proxy
 * at `https:`. A request to `http:` will talk
 * to your proxy. A request to `https:` will not.
 *
 * Multiple `Proxy` rules can be configured for a `Client`. The `Client` will
 * check each `Proxy` in the order it was added. This could mean that a
 * `Proxy` added first with eager intercept rules, such as `Proxy.all`,
 * would prevent a `Proxy` later in the list from ever working, so take care.
 *
 * By enabling the `"socks"` feature it is possible to use a socks proxy:
 * ```kotlin
 * val proxy = Proxy.http("socks5://192.168.1.1:9000").getOrElse { return Result.failure(it) }
 * ```
 */
public open class Proxy(
    public var extra: Extra,
    public var intercept: Intercept,
    public var noProxy: NoProxy?,
) {
    public open fun clone(): Proxy = Proxy(extra, intercept, noProxy)

    /**
     * Set the `Proxy - Authorization` header using Basic auth.
     *
     * # Example
     *
     * ```kotlin
     * val proxy = Proxy.https("http://localhost:1234").getOrElse { return Result.failure(it) }.basicAuth("Aladdin", "open sesame")
     * ```
     */
    public open fun basicAuth(username: String, password: String): Proxy {
        when (val matchVal = this.intercept) {
            is Intercept.All -> {
                val (s) = matchVal
                urlAuth(s, username, password)
            }
            is Intercept.Http -> {
                val (s1) = matchVal
                urlAuth(s1, username, password)
            }
            is Intercept.Https -> {
                val (s2) = matchVal
                urlAuth(s2, username, password)
            }
            is Intercept.Custom -> {
                val header = encodeBasicAuth(username, password)
                this.extra.auth = header
            }
        }
        return this
    }

    /**
     * Set the `Proxy - Authorization` header to a specified value.
     *
     * # Example
     *
     * ```kotlin
     * val proxy = Proxy.https("http://localhost:1234").getOrElse { return Result.failure(it) }.customHttpAuth(HeaderValue.fromStatic("justletmeinalreadyplease"))
     * ```
     */
    public open fun customHttpAuth(headerValue: HeaderValue): Proxy {
        this.extra.auth = headerValue
        return this
    }

    /**
     * Adds a Custom Headers to Proxy
     * Adds custom headers to this Proxy
     *
     * # Example
     * ```kotlin
     * var headers = HeaderMap.new()
     * headers.insert(USER_AGENT, "reqwest".parse().unwrap())
     * val proxy = Proxy.https("http://localhost:1234").getOrElse { return Result.failure(it) }.headers(headers)
     * ```
     */
    public open fun headers(headers: HeaderMap): Proxy {
        when (val matchVal = this.intercept) {
            is Intercept.All -> {
                this.extra.misc = headers
            }
            is Intercept.Http -> {
                this.extra.misc = headers
            }
            is Intercept.Https -> {
                this.extra.misc = headers
            }
            is Intercept.Custom -> {
                this.extra.misc = headers
            }
        }
        return this
    }

    /**
     * Adds a `No Proxy` exclusion list to this Proxy
     *
     * # Example
     *
     * ```kotlin
     * val proxy = Proxy.https("http://localhost:1234").getOrElse { return Result.failure(it) }.noProxy(NoProxy.fromString("direct.tld, sub.direct2.tld"))
     * ```
     */
    public open fun noProxy(noProxy: NoProxy?): Proxy {
        this.noProxy = noProxy
        return this
    }

    public open fun intoMatcher(): Matcher {
        val intercept = this.intercept
        val extra = this.extra
        val noProxy = this.noProxy
        val maybeHasHttpAuth: Any?
        val maybeHasHttpCustomHeaders: Any?
        val inner =
            when (intercept) {
                is Intercept.All -> {
                    val (url) = intercept
                    maybeHasHttpAuth = cacheMaybeHasHttpAuth(url, extra.auth)
                    maybeHasHttpCustomHeaders = cacheMaybeHasHttpCustomHeaders(url, extra.misc)
                    Matcher.Util(Matcher.Matcher.builder().all((url).toString()).no((noProxy?.let({ n -> n.inner.asRef() }) ?: "")).build())
                }
                is Intercept.Http -> {
                    val (url1) = intercept
                    maybeHasHttpAuth = cacheMaybeHasHttpAuth(url1, extra.auth)
                    maybeHasHttpCustomHeaders = cacheMaybeHasHttpCustomHeaders(url1, extra.misc)
                    Matcher.Util(Matcher.Matcher.builder().http((url1).toString()).no((noProxy?.let({ n -> n.inner.asRef() }) ?: "")).build())
                }
                is Intercept.Https -> {
                    val (url2) = intercept
                    maybeHasHttpAuth = cacheMaybeHasHttpAuth(url2, extra.auth)
                    maybeHasHttpCustomHeaders = cacheMaybeHasHttpCustomHeaders(url2, extra.misc)
                    Matcher.Util(Matcher.Matcher.builder().https((url2).toString()).no((noProxy?.let({ n -> n.inner.asRef() }) ?: "")).build())
                }
                is Intercept.Custom -> {
                    val (custom) = intercept
                    maybeHasHttpAuth = true
                    // never know
                    maybeHasHttpCustomHeaders = true
                    custom.noProxy = noProxy
                    Matcher.Custom(custom)
                }
            }
        return Matcher(inner = inner, extra = extra, maybeHasHttpAuth = maybeHasHttpAuth, maybeHasHttpCustomHeaders = maybeHasHttpCustomHeaders)
    }

    public open fun fmt(f: StringBuilder) {
        DebugTuple(f, "Proxy").field(this.intercept).field(this.noProxy).finish()
    }

    public companion object {
        /**
         * Proxy all HTTP traffic to the passed URL.
         *
         * # Example
         *
         * ```kotlin
         * val client = Client.builder().proxy(Proxy.http("https://my.prox").getOrElse { return Result.failure(it) }).build().getOrElse { return Result.failure(it) }
         * ```
         */
        public fun <U : IntoProxy> http(proxyScheme: U): Result<Proxy> {
            return RustResult.Ok(Proxy.new(Intercept.Http(when (val tryResult = proxyScheme.intoProxy()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })))
        }

        /**
         * Proxy all HTTPS traffic to the passed URL.
         *
         * # Example
         *
         * ```kotlin
         * val client = Client.builder().proxy(Proxy.https("https://example.prox:4545").getOrElse { return Result.failure(it) }).build().getOrElse { return Result.failure(it) }
         * ```
         */
        public fun <U : IntoProxy> https(proxyScheme: U): Result<Proxy> {
            return RustResult.Ok(Proxy.new(Intercept.Https(when (val tryResult = proxyScheme.intoProxy()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })))
        }

        /**
         * Proxy **all** traffic to the passed URL.
         *
         * "All" refers to `https` and `http` URLs. Other schemes are not
         * recognized by reqwest.
         *
         * # Example
         *
         * ```kotlin
         * val client = Client.builder().proxy(Proxy.all("http://pro.xy").getOrElse { return Result.failure(it) }).build().getOrElse { return Result.failure(it) }
         * ```
         */
        public fun <U : IntoProxy> all(proxyScheme: U): Result<Proxy> {
            return RustResult.Ok(Proxy.new(Intercept.All(when (val tryResult = proxyScheme.intoProxy()) { is RustResult.Ok<*, *> -> tryResult.okValue(); is RustResult.Err<*, *> -> return RustResult.Err(tryResult.errValue()) })))
        }

        /**
         * Provide a custom function to determine what traffic to proxy to where.
         *
         * # Example
         *
         * ```kotlin
         * val target = Url.parse("https://my.prox").getOrElse { return Result.failure(it) }
         * val client = Client.builder().proxy(Proxy.custom({ url ->
         *     if (url.hostStr() == "hyper.rs") {
         *         target.clone()
         *     } else {
         *         null
         *     }
         * })).build().getOrElse { return Result.failure(it) }
         * ```
         */
        public fun <U : IntoProxy> custom(fn: (Url) -> U?): Proxy = Proxy.new(Intercept.Custom(Custom(func = { url -> fn(url).map({ IntoProxy.intoProxy(it) }) }, noProxy = null)))

        public fun new(intercept: Intercept): Proxy = Proxy(extra = Extra(auth = null, misc = null), intercept = intercept, noProxy = null)
    }
}

/**
 * A configuration for filtering out requests that shouldn't be proxied
 */
public open class NoProxy(
    public var inner: String,
) {
    public open fun clone(): NoProxy = NoProxy(inner)

    public companion object {
        /**
         * Returns a new no-proxy configuration based on environment variables (or `None` if no variables are set)
         * see [NoProxy.fromString] for the string format
         */
        public fun fromEnv(): NoProxy? {
            val raw = (variable("NO_PROXY").orElse({ variable("no_proxy") }).ok() ?: return null)
            // Per the docs, this returns `None` if no environment variable is set. We can only reach
            // here if an env var is set, so we return `Some(NoProxy.default)` if `fromString`
            // returns None, which occurs with an empty string.
            return NoProxy.fromString(raw).unwrapOrDefault()
        }

        /**
         * Returns a new no-proxy configuration based on a `noProxy` string (or `None` if no variables
         * are set)
         * The rules are as follows:
         * * The environment variable `NO_PROXY` is checked, if it is not set, `noProxy` is checked
         * * If neither environment variable is set, `None` is returned
         * * Entries are expected to be comma-separated (whitespace between entries is ignored)
         * * IP addresses (both IPv4 and IPv6) are allowed, as are optional subnet masks (by adding /size,
         *   for example "`192.168.1.0 / 24`").
         * * An entry "`*`" matches all hostnames (this is the only wildcard allowed)
         * * Any other entry is considered a domain name (and may contain a leading dot, for example `google.com`
         *   and `.google.com` are equivalent) and would match both that domain AND all subdomains.
         *
         * For example, if `"NO_PROXY=google.com, 192.168.1.0/24"` was set, all the following would match
         * (and therefore would bypass the proxy):
         * * `http:`
         * * `http:`
         * * `http:`
         *
         * The URL `http:` would not match.
         */
        public fun fromString(noProxyList: String): NoProxy? {
            // lazy parsed, to not make the type public in hyper-util
            return NoProxy(inner = noProxyList.into())
        }
    }
}

public open class Extra(
    public var auth: HeaderValue?,
    public var misc: HeaderMap?,
) {
    public open fun clone(): Extra = Extra(auth, misc)

    public companion object
}

// ===== Internal =====
public open class Matcher(
    public var inner: Matcher,
    public var extra: Extra,
    public var maybeHasHttpAuth: Boolean,
    public var maybeHasHttpCustomHeaders: Boolean,
) {
    public open fun intercept(dst: Uri): Intercepted? {
        val inner =
            when (val matchVal = this.inner) {
                is Matcher.Util -> {
                    val (m) = matchVal
                    m.intercept(dst)
                }
                is Matcher.Custom -> {
                    val (c) = matchVal
                    c.call(dst)
                }
            }
        return inner.map({ inner1 -> Intercepted(inner = inner1, extra = this.extra.clone()) })
    }

    /**
     * Return whether this matcher might provide HTTP (not s) auth.
     *
     * This is very specific. If this proxy needs auth to be part of a Forward
     * request (instead of a tunnel), this should return true.
     *
     * If it's not sure, this should return true.
     *
     * This is meant as a hint to allow skipping a more expensive check
     * (calling `intercept()`) if it will never need auth when Forwarding.
     */
    public open fun maybeHasHttpAuth(): Boolean = this.maybeHasHttpAuth

    public open fun httpNonTunnelBasicAuth(dst: Uri): HeaderValue? {
        when (val matchVal = this.intercept(dst)) {
            null -> {}
            else -> {
                val proxy = matchVal
                val scheme = proxy.uri().scheme()
                if (scheme == Scheme.HTTP || scheme == Scheme.HTTPS) {
                    return proxy.basicAuth()
                }
            }
        }
        return null
    }

    public open fun maybeHasHttpCustomHeaders(): Boolean = this.maybeHasHttpCustomHeaders

    public open fun httpNonTunnelCustomHeaders(dst: Uri): HeaderMap? {
        when (val matchVal = this.intercept(dst)) {
            null -> {}
            else -> {
                val proxy = matchVal
                val scheme = proxy.uri().scheme()
                if (scheme == Scheme.HTTP || scheme == Scheme.HTTPS) {
                    return proxy.customHeaders()
                }
            }
        }
        return null
    }

    public open fun fmt(f: StringBuilder) {
        when (val matchVal = this.inner) {
            is Matcher.Util -> {
                val (m) = matchVal
                m.fmt(f)
            }
            is Matcher.Custom -> {
                val (m1) = matchVal
                m1.fmt(f)
            }
        }
    }

    public companion object {
        public fun system(): Matcher = Matcher(inner = Matcher.Util(Matcher.Matcher.fromSystem()), extra = Extra(auth = null, misc = null), maybeHasHttpAuth = true, maybeHasHttpCustomHeaders = true)
    }
}

/**
 * Our own type, wrapping an `Intercept`, since we may have a few additional
 * pieces attached thanks to `reqwest`s extra proxy configuration.
 */
public open class Intercepted(
    public var inner: Intercept,
    /**
     * This is because of `reqwest.Proxy`s design which allows configuring
     * an explicit auth, besides what might have been in the URL (or Custom).
     */
    public var extra: Extra,
) {
    public open fun uri(): Uri = this.inner.uri()

    public open fun basicAuth(): HeaderValue? {
        when (val matchVal = this.extra.auth) {
            null -> {}
            else -> {
                val value = matchVal
                return value
            }
        }
        return this.inner.basicAuth()
    }

    public open fun customHeaders(): HeaderMap? {
        when (val matchVal = this.extra.misc) {
            null -> {}
            else -> {
                val value = matchVal
                return value
            }
        }
        return null
    }

    public open fun rawAuth(): Pair<String, String>? = this.inner.rawAuth()

    public open fun fmt(f: StringBuilder) {
        this.inner.uri().fmt(f)
    }

    public companion object
}

//
// impl ProxyScheme (
// fn maybeHttpAuth(&self) -> Option<&HeaderValue> (
// match self (
// ProxyScheme.Http ( auth, .. ) | ProxyScheme.Https ( auth, .. ) => auth.asRef(),
// @cfg(feature = "socks")
// _ => None,
// )
// )
//
// fn maybeHttpCustomHeaders(&self) -> Option<&HeaderMap> (
// match self (
// ProxyScheme.Http ( misc, .. ) | ProxyScheme.Https ( misc, .. ) => misc.asRef(),
// @cfg(feature = "socks")
// _ => None,
// )
// )
// )
//

/**
 * Trait used for converting into a proxy scheme. This trait supports
 * parsing from a URL-like type, whilst also supporting proxy schemes
 * built directly using the factory methods.
 */
public interface IntoProxy {
    public fun intoProxy(): Result<Url>
}

public fun <S : IntoUrl> S.intoProxy(): Result<Url> {
    return run {
        val matchVal = this.asStr().intoUrl()
        when (matchVal) { is RustResult.Ok<*, *> -> {
            val url = matchVal.okValue()
            // If the scheme is a SOCKS protocol and no port is specified, set the default
            if (url.port() == null &&
                when (url.scheme()) {
                    "socks4", "socks4a", "socks5", "socks5h" -> true
                    else -> false
                }) {
                url.setPort(1080)
            }
            RustResult.Ok(url)
        }; is RustResult.Err<*, *> -> {
            val e = matchVal.errValue()
            var presumedToHaveScheme = true
            var source = e.source()
            while (source != null) {
                val err = source
                when (val matchVal1 = err.downcastRef<ParseError>()) {
                    null -> {
                        if (err.downcastRef<BadScheme>() != null) {
                            presumedToHaveScheme = false
                            break
                        }
                    }
                    else -> {
                        val parseError = matchVal1
                        if (parseError == ParseError.RelativeUrlWithoutBase) {
                            presumedToHaveScheme = false
                            break
                        }
                    }
                }
                source = err.source()
            }
            if (presumedToHaveScheme) {
                return RustResult.Err(builder(e))
            }
            // the issue could have been caused by a missing scheme, so we try adding http://
            val tryThis = "http://${this.asStr()}"
            tryThis.intoUrl().mapErr({
                // return the original error
                builder(e)
            })
        } }
    }
}

// These bounds are accidentally leaked by the blanket impl of IntoProxy
// for all types that implement IntoUrl. So, this function exists to detect
// if we were to break those bounds for a user.
public fun impliedBounds() {
    fun <T : IntoProxy> prox(t: T) {}
    fun <T : IntoUrl> url(t: T) {
        prox(t)
    }
}

public fun cacheMaybeHasHttpAuth(url: Url, extra: HeaderValue?): Boolean = (url.scheme() == "http" || url.scheme() == "https") && (url.username().len() > 0 || url.password() != null || extra != null)

public fun cacheMaybeHasHttpCustomHeaders(url: Url, extra: HeaderMap?): Boolean = (url.scheme() == "http" || url.scheme() == "https") && extra != null

//
// impl ProxyScheme (
// /// Use a username and password when connecting to the proxy server
// fn withBasicAuth<T: Into<String>, U: Into<String>>(
// mut self,
// username: T,
// password: U,
// ) -> Self (
// self.setBasicAuth(username, password);
// self
// )
//
// fn setBasicAuth<T: Into<String>, U: Into<String>>(self, username: T, password: U) (
// match *self (
// ProxyScheme.Http ( ref mut auth, .. ) => (
// let header = encodeBasicAuth(&username.into(), &password.into());
// auth = Some(header);
// )
// ProxyScheme.Https ( ref mut auth, .. ) => (
// let header = encodeBasicAuth(&username.into(), &password.into());
// auth = Some(header);
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks4 ( .. ) => (
// panic("Socks4 is not supported for this method")
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks5 ( ref mut auth, .. ) => (
// auth = Some((username.into(), password.into()));
// )
// )
// )
//
// fn setCustomHttpAuth(self, headerValue: HeaderValue) (
// match *self (
// ProxyScheme.Http ( ref mut auth, .. ) => (
// auth = Some(headerValue);
// )
// ProxyScheme.Https ( ref mut auth, .. ) => (
// auth = Some(headerValue);
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks4 ( .. ) => (
// panic("Socks4 is not supported for this method")
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks5 ( .. ) => (
// panic("Socks5 is not supported for this method")
// )
// )
// )
//
// fn setCustomHeaders(self, headers: HeaderMap) (
// match *self (
// ProxyScheme.Http ( ref mut misc, .. ) => (
// misc.getOrInsertWith(HeaderMap.new).extend(headers)
// )
// ProxyScheme.Https ( ref mut misc, .. ) => (
// misc.getOrInsertWith(HeaderMap.new).extend(headers)
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks4 ( .. ) => (
// panic("Socks4 is not supported for this method")
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks5 ( .. ) => (
// panic("Socks5 is not supported for this method")
// )
// )
// )
//
// fn ifNoAuth(mut self, update: &Option<HeaderValue>) -> Self (
// match self (
// ProxyScheme.Http ( ref mut auth, .. ) => (
// if auth.isNone() (
// auth = update.clone();
// )
// )
// ProxyScheme.Https ( ref mut auth, .. ) => (
// if auth.isNone() (
// auth = update.clone();
// )
// )
// @cfg(feature = "socks")
// ProxyScheme.Socks4 ( .. ) => ()
// @cfg(feature = "socks")
// ProxyScheme.Socks5 ( .. ) => ()
// )
//
// self
// )
//
// /// Convert a URL into a proxy scheme
// ///
// /// Supported schemes: HTTP, HTTPS, (SOCKS4, SOCKS5, SOCKS5H if `socks` feature is enabled).
// // Private for now...
// fn parse(url: Url) -> Result<Self> (
// use url.Position;
//
// // Resolve URL to a host and port
// @cfg(feature = "socks")
// let toAddr = || (
// let addrs = url
// .socketAddrs(|| match url.scheme() (
// "socks4" | "socks4a" | "socks5" | "socks5h" => Some(1080),
// _ => None,
// ))
// .mapErr(error.builder)?;
// addrs
// .intoIter()
// .next()
// .okOrElse(|| error.builder("unknown proxy scheme"))
// );
//
// let mut scheme = match url.scheme() (
// "http" => Self.http(&url[Position.BeforeHost..Position.AfterPort])?,
// "https" => Self.https(&url[Position.BeforeHost..Position.AfterPort])?,
// @cfg(feature = "socks")
// "socks4" => Self.socks4(toAddr()?)?,
// @cfg(feature = "socks")
// "socks4a" => Self.socks4a(toAddr()?)?,
// @cfg(feature = "socks")
// "socks5" => Self.socks5(toAddr()?)?,
// @cfg(feature = "socks")
// "socks5h" => Self.socks5h(toAddr()?)?,
// _ => return Err(error.builder("unknown proxy scheme")),
// );
//
// if let Some(pwd) = url.password() (
// let decodedUsername = percentDecode(url.username().asBytes()).decodeUtf8Lossy();
// let decodedPassword = percentDecode(pwd.asBytes()).decodeUtf8Lossy();
// scheme = scheme.withBasicAuth(decodedUsername, decodedPassword);
// )
//
// Ok(scheme)
// )
// )
//
public sealed class Intercept {
    public data class All(public var value: Url) : Intercept()
    public data class Http(public var value: Url) : Intercept()
    public data class Https(public var value: Url) : Intercept()
    public data class Custom(public var value: io.github.kotlinmania.reqwest.proxy.Custom) : Intercept()
}

public fun urlAuth(url: Url, username: String, password: String) {
    url.setUsername(username).expect("is a base")
    url.setPassword(password).expect("is a base")
}

public open class Custom internal constructor(
    funcCtorArg: (Url) -> Result<Url>?,
    public var noProxy: NoProxy?,
) {
    public var func: (Url) -> Result<Url>? = funcCtorArg
        internal set

    public open fun clone(): Custom = Custom(func, noProxy)

    public open fun call(uri: Uri): Intercept? {
        val url = ((uri.scheme() ?: return null)).toString() + "://" + ((uri.host() ?: return null)).toString() + (uri.port().mapOr("", { ":" })).toString() + (uri.port().mapOr("", { p -> p.toString() })).toString().parse().expect("should be valid Url")
        return (this.func)(url).andThen({ result -> result.ok() }).andThen({ target ->
            val m = Matcher.Matcher.builder().all((target).toString()).build()
            m.intercept(uri)
        })
        // .map(|scheme| scheme.ifNoAuth(&self.auth))
    }

    public open fun fmt(f: StringBuilder) {
        f.append("_")
    }

    public companion object {
        public operator fun invoke(
            func: (Url) -> Result<Url>?,
            noProxy: NoProxy?,
        ): Custom = Custom(
            funcCtorArg = func,
            noProxy = noProxy,
        )
    }
}

public fun encodeBasicAuth(username: String, password: String): HeaderValue = basicAuth(username, password)
