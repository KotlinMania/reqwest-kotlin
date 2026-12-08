// port-lint: source response.rs
package io.github.kotlinmania.reqwest.response

public open class ResponseUrl(
    public var value: Url,
) {
    public var field0: Url
        get() = value
        set(v) {
            value = v
        }

    public open fun clone(): ResponseUrl = ResponseUrl(value)

    public companion object
}

/**
 * Extension trait for http.response.Builder objects
 *
 * Allows the user to add a `Url` to the http.Response
 */
public interface ResponseBuilderExt<T> {
    /**
     * A builder method for the `http.response.Builder` type that allows the user to add a `Url`
     * to the `http.Response`
     */
    public fun url(url: Url): T
}

public fun Builder.url(url: Url): Builder = this.extension(ResponseUrl(url))
