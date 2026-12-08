// port-lint: tests blocking/multipart.rs
package io.github.kotlinmania.reqwest.blocking.multipart

import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len

// multipart/form-data
//
// To send a `multipart / form - data` body, a [Form] is built up, adding
// fields or customized [Part]s, and then calling the
// [`multipart`][builder] method on the `RequestBuilder`.
//
// # Example
//
// ```kotlin
// import reqwest.blocking.multipart
//
// val form = multipart.Form.new().text("username", "seanmonstar").file("photo", "/path/to/photo.png").getOrElse { return Result.failure(it) }
// // Customize all the details of a Part if needed...
// val bio = multipart.Part.text("hallo peeps").fileName("bio.txt").mimeStr("text/plain").getOrElse { return Result.failure(it) }
// // Add the custom part to our form...
// val form1 = form.part("biography", bio)
// // And finally, send the form
// val client = Client.new()
// val resp = client.post("http://localhost:8080/user").multipart(form1).send().getOrElse { return Result.failure(it) }
// ```
//
// [builder]: ../struct.RequestBuilder.html#method.multipart

public class MultipartInlineTests {
    @kotlin.test.Test
    public fun formEmpty() {
        val output = mutableListOf()
        val form = Form.new()
        val length = form.computeLength()
        form.reader().readToEnd(output).unwrap()
        check(output == "".encodeToByteArray())
        check(length!! == 0uL)
    }

    @kotlin.test.Test
    public fun readToEnd() {
        val output = mutableListOf()
        val form = Form.new().part("reader1", Part.reader(ArrayDeque())).part("key1", Part.text("value1")).part("key2", Part.text("value2").mime(mimeguess.IMAGE_BMP)).part("reader2", Part.reader(ArrayDeque())).part("key3", Part.text("value3").fileName("filename"))
        form.inner.boundary = "boundary".toString()
        val length = form.computeLength()
        val expected = "--boundary\r\nContent-Disposition: form-data; name=\"reader1\"\r\n\r\n\r\n--boundary\r\nContent-Disposition: form-data; name=\"key1\"\r\n\r\nvalue1\r\n--boundary\r\nContent-Disposition: form-data; name=\"key2\"\r\nContent-Type: image/bmp\r\n\r\nvalue2\r\n--boundary\r\nContent-Disposition: form-data; name=\"reader2\"\r\n\r\n\r\n--boundary\r\nContent-Disposition: form-data; name=\"key3\"; filename=\"filename\"\r\n\r\nvalue3\r\n--boundary--\r\n"
        form.reader().readToEnd(output).unwrap()
        // These prints are for debug purposes in case the test fails
        println("START REAL\n${String.fromUtf8(output).unwrap()}\nEND REAL")
        println("START EXPECTED\n$expected\nEND EXPECTED")
        check(String.fromUtf8(output).unwrap() == expected)
        check(length == null)
    }

    @kotlin.test.Test
    public fun readToEndWithLength() {
        val output = mutableListOf()
        val form = Form.new().text("key1", "value1").part("key2", Part.text("value2").mime(mimeguess.IMAGE_BMP)).part("key3", Part.text("value3").fileName("filename"))
        form.inner.boundary = "boundary".toString()
        val length = form.computeLength()
        val expected = "--boundary\r\nContent-Disposition: form-data; name=\"key1\"\r\n\r\nvalue1\r\n--boundary\r\nContent-Disposition: form-data; name=\"key2\"\r\nContent-Type: image/bmp\r\n\r\nvalue2\r\n--boundary\r\nContent-Disposition: form-data; name=\"key3\"; filename=\"filename\"\r\n\r\nvalue3\r\n--boundary--\r\n"
        form.reader().readToEnd(output).unwrap()
        // These prints are for debug purposes in case the test fails
        println("START REAL\n${String.fromUtf8(output).unwrap()}\nEND REAL")
        println("START EXPECTED\n$expected\nEND EXPECTED")
        check(String.fromUtf8(output).unwrap() == expected)
        check(length!! == expected.len().toULong())
    }

    @kotlin.test.Test
    public fun readToEndWithHeader() {
        val output = mutableListOf()
        var part = Part.text("value2").mime(mimeguess.IMAGE_BMP)
        val headers = HeaderMap.new()
        headers.insert("Hdr3", "/a/b/c".parse().unwrap())
        part = part.headers(headers)
        val form = Form.new().part("key2", part)
        form.inner.boundary = "boundary".toString()
        val expected = "--boundary\r\nContent-Disposition: form-data; name=\"key2\"\r\nContent-Type: image/bmp\r\nhdr3: /a/b/c\r\n\r\nvalue2\r\n--boundary--\r\n"
        form.reader().readToEnd(output).unwrap()
        // These prints are for debug purposes in case the test fails
        println("START REAL\n${String.fromUtf8(output).unwrap()}\nEND REAL")
        println("START EXPECTED\n$expected\nEND EXPECTED")
        check(String.fromUtf8(output).unwrap() == expected)
    }
}
