// port-lint: tests async_impl/request.rs
package io.github.kotlinmania.reqwest.asyncimpl.request

import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.asyncimpl.HttpRequest
import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.asyncimpl.client.Client
import io.github.kotlinmania.reqwest.error.Result
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public class RequestInlineTests {
    @kotlin.test.Test
    public fun addQueryAppend() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.get(someUrl)
        val r1 = r.query(listOf(Pair("foo", "bar")))
        val r2 = r1.query(listOf(Pair("qux", 3)))
        val req = r2.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=3")
    }

    @kotlin.test.Test
    public fun addQueryAppendSame() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.get(someUrl)
        val r1 = r.query(listOf(Pair("foo", "a"), Pair("foo", "b")))
        val req = r1.build().expect("request is valid")
        check(req.url().query() == "foo=a&foo=b")
    }

    @kotlin.test.Test
    public fun addQueryStruct() {
        open class Params(
            public var foo: String,
            public var qux: Int,
        )
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.get(someUrl)
        val params = Params(foo = "bar".into(), qux = 3)
        val r1 = r.query(params)
        val req = r1.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=3")
    }

    @kotlin.test.Test
    public fun addQueryMap() {
        val params = mutableMapOf()
        params.put("foo", "bar")
        params.put("qux", "three")
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.get(someUrl)
        val r1 = r.query(params)
        val req = r1.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=three")
    }

    @kotlin.test.Test
    public fun testReplaceHeaders() {
        val headers = HeaderMap.new()
        headers.insert("foo", "bar".parse().unwrap())
        headers.append("foo", "baz".parse().unwrap())
        val client = Client.new()
        val req = client.get("https://hyper.rs").header("im-a", "keeper").header("foo", "pop me").headers(headers).build().expect("request build")
        check(req.headers()["im-a"] == "keeper")
        val foo = req.headers().getAll("foo").iter().collect<Vec>()
        check(foo.len() == 2)
        check(foo[0] == "bar")
        check(foo[1] == "baz")
    }

    @kotlin.test.Test
    public fun normalizeEmptyQuery() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val emptyQuery: List<Pair<String, String>> = listOf()
        val req = client.get(someUrl).query(emptyQuery).build().expect("request build")
        check(req.url().query() == null)
        check(req.url() == "https://google.com/")
    }

    @kotlin.test.Test
    public fun tryCloneReusable() {
        val client = Client.new()
        val builder = client.post("http://httpbin.org/post").header("foo", "bar").body("from a &str!")
        val req = (builder.tryClone() ?: error("clone successful")).build().expect("request is valid")
        check(req.url() == "http://httpbin.org/post")
        check(req.method() == Method.POST)
        check(req.headers()["foo"] == "bar")
    }

    @kotlin.test.Test
    public fun tryCloneNoBody() {
        val client = Client.new()
        val builder = client.get("http://httpbin.org/get")
        val req = (builder.tryClone() ?: error("clone successful")).build().expect("request is valid")
        check(req.url() == "http://httpbin.org/get")
        check(req.method() == Method.GET)
        check(req.body() == null)
    }

    @kotlin.test.Test
    public fun tryCloneStream() {
        val chunks: List<Result<Error>> = mutableListOf(RustResult.Ok("hello"), RustResult.Ok(" "), RustResult.Ok("world"))
        val stream = iter(chunks)
        val client = Client.new()
        val builder = client.get("http://httpbin.org/get").body(Body.wrapStream(stream))
        val clone = builder.tryClone()
        check(clone == null)
    }

    @kotlin.test.Test
    public fun convertUrlAuthorityIntoBasicAuth() {
        val client = Client.new()
        val someUrl = "https://Aladdin:open sesame@localhost/"
        val req = client.get(someUrl).build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==")
    }

    @kotlin.test.Test
    public fun testBasicAuthSensitiveHeader() {
        val client = Client.new()
        val someUrl = "https://localhost/"
        val req = client.get(someUrl).basicAuth("Aladdin", "open sesame").build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==")
        check(req.headers()["authorization"].isSensitive())
    }

    @kotlin.test.Test
    public fun testBearerAuthSensitiveHeader() {
        val client = Client.new()
        val someUrl = "https://localhost/"
        val req = client.get(someUrl).bearerAuth("Hold my bear").build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Bearer Hold my bear")
        check(req.headers()["authorization"].isSensitive())
    }

    @kotlin.test.Test
    public fun testExplicitSensitiveHeader() {
        val client = Client.new()
        val someUrl = "https://localhost/"
        val header = HeaderValue.fromStatic("in plain sight")
        header.setSensitive(true)
        val req = client.get(someUrl).header("hiding", header).build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["hiding"] == "in plain sight")
        check(req.headers()["hiding"].isSensitive())
    }

    @kotlin.test.Test
    public fun convertFromHttpRequest() {
        val httpRequest = HttpRequest.builder().method("GET").uri("http://localhost/").header("User-Agent", "my-awesome-agent/1.0").body("test test test").unwrap()
        val req: Request = Request.tryFrom(httpRequest).unwrap()
        check(req.body() != null)
        val testData = "test test test".encodeToByteArray()
        check(req.body()!!.asBytes() == testData)
        val headers = req.headers()
        check(headers.get("User-Agent")!! == "my-awesome-agent/1.0")
        check(req.method() == Method.GET)
        check(req.url().asStr() == "http://localhost/")
    }

    @kotlin.test.Test
    public fun setHttpRequestVersion() {
        val httpRequest = HttpRequest.builder().method("GET").uri("http://localhost/").header("User-Agent", "my-awesome-agent/1.0").version(Version.HTTP_11).body("test test test").unwrap()
        val req: Request = Request.tryFrom(httpRequest).unwrap()
        check(req.body() != null)
        val testData = "test test test".encodeToByteArray()
        check(req.body()!!.asBytes() == testData)
        val headers = req.headers()
        check(headers.get("User-Agent")!! == "my-awesome-agent/1.0")
        check(req.method() == Method.GET)
        check(req.url().asStr() == "http://localhost/")
        check(req.version() == Version.HTTP_11)
    }

    @kotlin.test.Test
    public fun builderSplitReassemble() {
        val builder = run {
            val client = Client.new()
            client.get("http://example.com")
        }
        val (client1, inner) = builder.buildSplit()
        val request = inner.unwrap()
        val builder1 = RequestBuilder.fromParts(client1, request)
        builder1.build().unwrap()
    }
}
