// port-lint: source async_impl/h3_client/dns.rs
package io.github.kotlinmania.reqwest.asyncimpl.h3client.dns

import io.github.kotlinmania.reqwest.dns.resolve.Name
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.task.poll.Poll
import io.github.kotlinmania.rustlang.core.task.wake.Context

public typealias Addrs<S> = S.Response

public typealias Error<S> = S.Error

public typealias Future<S> = S.Future

// Trait from hyper to implement DNS resolution for HTTP/3 client.
public interface Resolve<Addrs, Error, out Future> {
    public fun pollReady(cx: Context): Poll<Result<Unit, Error>>

    public fun resolve(name: Name): Future
}

public fun <S> S.pollReady(cx: Context): Poll<Result<Unit, Error>> where S : Service<Name> = this.pollReady(cx)

public fun <S> S.resolve(name: Name): Future where S : Service<Name> = this.call(name)

public fun <Addrs, Error, Future, R> resolve(resolver: R, name: Name): Result<Addrs, Error> where R : Resolve<Addrs, Error, Future> {
    when (val tryResult = pollFn({ cx -> resolver.pollReady(cx) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Addrs, Error>(tryResult.errValue()) }
    return resolver.resolve(name)
}
