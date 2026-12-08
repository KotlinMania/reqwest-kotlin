// port-lint: tests blocking/request.rs
package io.github.kotlinmania.reqwest.blocking.request

import io.github.kotlinmania.reqwest.Method
import io.github.kotlinmania.reqwest.blocking.HttpRequest
import io.github.kotlinmania.reqwest.blocking.client.Client
import io.github.kotlinmania.reqwest.error.body
import io.github.kotlinmania.reqwest.error.readToString
import io.github.kotlinmania.reqwest.header.ACCEPT
import io.github.kotlinmania.reqwest.header.CONTENT_TYPE
import io.github.kotlinmania.reqwest.header.HOST
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.header.HeaderValue
import io.github.kotlinmania.reqwest.tls.Version
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.time.Duration
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public class RequestInlineTests {
    @kotlin.test.Test
    public fun basicGetRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.get(someUrl).build().unwrap()
        check(r.method() == Method.GET)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun basicHeadRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.head(someUrl).build().unwrap()
        check(r.method() == Method.HEAD)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun basicPostRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl).build().unwrap()
        check(r.method() == Method.POST)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun basicPutRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.put(someUrl).build().unwrap()
        check(r.method() == Method.PUT)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun basicPatchRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.patch(someUrl).build().unwrap()
        check(r.method() == Method.PATCH)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun basicDeleteRequest() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.delete(someUrl).build().unwrap()
        check(r.method() == Method.DELETE)
        check(r.url() == someUrl)
    }

    @kotlin.test.Test
    public fun addHeader() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val header = HeaderValue.fromStatic("google.com")
        // Add a copy of the header to the request builder
        val r1 = r.header(HOST, header.clone()).build().unwrap()
        // then check it was actually added
        check(r1.headers().get(HOST) == header)
    }

    @kotlin.test.Test
    public fun addHeaders() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val header = HeaderValue.fromStatic("google.com")
        val headers = HeaderMap.new()
        headers.insert(HOST, header)
        // Add a copy of the headers to the request builder
        val r1 = r.headers(headers.clone()).build().unwrap()
        // then make sure they were added correctly
        check(r1.headers() == headers)
    }

    @kotlin.test.Test
    public fun addHeadersMulti() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val headerJson = HeaderValue.fromStatic("application/json")
        val headerXml = HeaderValue.fromStatic("application/xml")
        val headers = HeaderMap.new()
        headers.append(ACCEPT, headerJson)
        headers.append(ACCEPT, headerXml)
        // Add a copy of the headers to the request builder
        val r1 = r.headers(headers.clone()).build().unwrap()
        // then make sure they were added correctly
        check(r1.headers() == headers)
        val allValues = r1.headers().getAll(ACCEPT).iter()
        check(allValues.next()!! == "application/json")
        check(allValues.next()!! == "application/xml")
        check(allValues.next() == null)
    }

    @kotlin.test.Test
    public fun addBody() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val body = "Some interesting content"
        val r1 = r.body(body).build().unwrap()
        val buf = readToString(r1.bodyMut().take()!!).unwrap()
        check(buf == body)
    }

    @kotlin.test.Test
    public fun addQueryAppend() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        var r = client.get(someUrl)
        r = r.query(listOf(Pair("foo", "bar")))
        r = r.query(listOf(Pair("qux", 3)))
        val req = r.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=3")
    }

    @kotlin.test.Test
    public fun addQueryAppendSame() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        var r = client.get(someUrl)
        r = r.query(listOf(Pair("foo", "a"), Pair("foo", "b")))
        val req = r.build().expect("request is valid")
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
        var r = client.get(someUrl)
        val params = Params(foo = "bar".into(), qux = 3)
        r = r.query(params)
        val req = r.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=3")
    }

    @kotlin.test.Test
    public fun addQueryMap() {
        val params = mutableMapOf()
        params.put("foo", "bar")
        params.put("qux", "three")
        val client = Client.new()
        val someUrl = "https://google.com/"
        var r = client.get(someUrl)
        r = r.query(params)
        val req = r.build().expect("request is valid")
        check(req.url().query() == "foo=bar&qux=three")
    }

    @kotlin.test.Test
    public fun addForm() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val formData = mutableMapOf()
        formData.put("foo", "bar")
        val r1 = r.form(formData).build().unwrap()
        // Make sure the content type was set
        check(r1.headers().get(CONTENT_TYPE)!! == "application/x-www-form-urlencoded")
        val buf = readToString(r1.bodyMut().take()!!).unwrap()
        val bodyShouldBe = serdeurlencoded.toString(formData).unwrap()
        check(buf == bodyShouldBe)
    }

    @kotlin.test.Test
    public fun addJson() {
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val jsonData = mutableMapOf()
        jsonData.put("foo", "bar")
        val r1 = r.json(jsonData).build().unwrap()
        // Make sure the content type was set
        check(r1.headers().get(CONTENT_TYPE)!! == "application/json")
        val buf = readToString(r1.bodyMut().take()!!).unwrap()
        val bodyShouldBe = serdejson.toString(jsonData).unwrap()
        check(buf == bodyShouldBe)
    }

    @kotlin.test.Test
    public fun addJsonFail() {
        open class MyStruct : Serialize {
            public open fun <S> serialize(serializer: S): RustResult<Ok, Error> where S : Serializer = RustResult.Err<Ok, Error>(S.Error.custom("nope"))
        }
        val client = Client.new()
        val someUrl = "https://google.com/"
        val r = client.post(someUrl)
        val jsonData = MyStruct()
        val err = r.json(jsonData).build().unwrapErr()
        check(err.isBuilder())
        // well, duh ;)
        check(err.source().unwrap().isMatch<serdejson.Error>())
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
    public fun convertUrlAuthorityIntoBasicAuth() {
        val client = Client.new()
        val someUrl = "https://Aladdin:open sesame@localhost/"
        val req = client.get(someUrl).build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==")
    }

    @kotlin.test.Test
    public fun convertFromHttpRequest() {
        val httpRequest = HttpRequest.builder().method("GET").uri("http://localhost/").header("User-Agent", "my-awesome-agent/1.0").body("test test test").unwrap()
        val req: Request = Request.tryFrom(httpRequest).unwrap()
        check(req.body() == null == false)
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
        check(req.body() == null == false)
        val testData = "test test test".encodeToByteArray()
        check(req.body()!!.asBytes() == testData)
        val headers = req.headers()
        check(headers.get("User-Agent")!! == "my-awesome-agent/1.0")
        check(req.method() == Method.GET)
        check(req.url().asStr() == "http://localhost/")
        check(req.version() == Version.HTTP_11)
    }

    @kotlin.test.Test
    public fun testBasicAuthSensitiveHeader() {
        val client = Client.new()
        val someUrl = "https://localhost/"
        val req = client.get(someUrl).basicAuth("Aladdin", "open sesame").build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==")
        check(req.headers()["authorization"].isSensitive() == true)
    }

    @kotlin.test.Test
    public fun testBearerAuthSensitiveHeader() {
        val client = Client.new()
        val someUrl = "https://localhost/"
        val req = client.get(someUrl).bearerAuth("Hold my bear").build().expect("request build")
        check(req.url() == "https://localhost/")
        check(req.headers()["authorization"] == "Bearer Hold my bear")
        check(req.headers()["authorization"].isSensitive() == true)
    }

    @kotlin.test.Test
    public fun testRequestCloning() {
        val request = Request.new(Method.GET, "https://example.com".tryInto().unwrap())
        request.timeoutMut() = Duration.fromSecs(42)
        request.versionMut() = Version.HTTP_11
        val clone = request.tryClone()!!
        check(request.version() == clone.version())
        check(request.headers() == clone.headers())
        check(request.timeout() == clone.timeout())
    }
}
