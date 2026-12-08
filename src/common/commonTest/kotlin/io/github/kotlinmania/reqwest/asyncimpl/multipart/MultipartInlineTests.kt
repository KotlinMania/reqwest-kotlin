// port-lint: tests async_impl/multipart.rs
package io.github.kotlinmania.reqwest.asyncimpl.multipart

import io.github.kotlinmania.reqwest.asyncimpl.body.Body
import io.github.kotlinmania.reqwest.error.Error
import io.github.kotlinmania.reqwest.header.HeaderMap
import io.github.kotlinmania.reqwest.retry.Builder
import io.github.kotlinmania.rustlang.core.mem.chunks
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len

// multipart/form-data

public class MultipartInlineTests {
    @kotlin.test.Test
    public fun formEmpty() {
        val form = Form.new()
        val rt = runtime.Builder.newCurrentThread().enableAll().build().expect("new rt")
        val body = form.stream().intoDataStream()
        val s = body.mapOk({ tryC -> tryC.toVec() }).tryConcat()
        val out = rt.blockOn(s)
        check(out.unwrap().isEmpty())
    }

    @kotlin.test.Test
    public fun streamToEnd() {
        val form = Form.new().part("reader1", Part.stream(Body.stream(stream.once(Future.ready<Result<String, Error>>(Result.Ok("part1".toOwned())))))).part("key1", Part.text("value1")).part("key2", Part.text("value2").mime(IMAGE_BMP)).part("reader2", Part.stream(Body.stream(stream.once(Future.ready<Result<String, Error>>(Result.Ok("part2".toOwned())))))).part("key3", Part.text("value3").fileName("filename"))
        form.inner.boundary = "boundary".toString()
        val expected = "--boundary\r\nContent-Disposition: form-data; name=\"reader1\"\r\n\r\npart1\r\n--boundary\r\nContent-Disposition: form-data; name=\"key1\"\r\n\r\nvalue1\r\n--boundary\r\nContent-Disposition: form-data; name=\"key2\"\r\nContent-Type: image/bmp\r\n\r\nvalue2\r\n--boundary\r\nContent-Disposition: form-data; name=\"reader2\"\r\n\r\npart2\r\n--boundary\r\nContent-Disposition: form-data; name=\"key3\"; filename=\"filename\"\r\n\r\nvalue3\r\n--boundary--\r\n"
        val rt = runtime.Builder.newCurrentThread().enableAll().build().expect("new rt")
        val body = form.stream().intoDataStream()
        val s = body.map({ tryC -> tryC.map({ r -> r.toVec() }) }).tryConcat()
        val out = rt.blockOn(s).unwrap()
        // These prints are for debug purposes in case the test fails
        println("START REAL\n${String.fromUtf8(out).unwrap()}\nEND REAL")
        println("START EXPECTED\n$expected\nEND EXPECTED")
        check(String.fromUtf8(out).unwrap() == expected)
    }

    @kotlin.test.Test
    public fun streamToEndWithHeader() {
        var part = Part.text("value2").mime(IMAGE_BMP)
        val headers = HeaderMap.new()
        headers.insert("Hdr3", "/a/b/c".parse().unwrap())
        part = part.headers(headers)
        val form = Form.new().part("key2", part)
        form.inner.boundary = "boundary".toString()
        val expected = "--boundary\r\nContent-Disposition: form-data; name=\"key2\"\r\nContent-Type: image/bmp\r\nhdr3: /a/b/c\r\n\r\nvalue2\r\n--boundary--\r\n"
        val rt = runtime.Builder.newCurrentThread().enableAll().build().expect("new rt")
        val body = form.stream().intoDataStream()
        val s = body.map({ tryC -> tryC.map({ r -> r.toVec() }) }).tryConcat()
        val out = rt.blockOn(s).unwrap()
        // These prints are for debug purposes in case the test fails
        println("START REAL\n${String.fromUtf8(out).unwrap()}\nEND REAL")
        println("START EXPECTED\n$expected\nEND EXPECTED")
        check(String.fromUtf8(out).unwrap() == expected)
    }

    @kotlin.test.Test
    public fun correctContentLength() {
        // Setup an arbitrary data stream
        val streamData = "just some stream data".encodeToByteArray()
        val streamLen = streamData.size
        val streamData1 = streamData.chunks(3).map({ c -> Result.Ok<Any?, Error>(Bytes.from(c)) })
        val theStream = stream.iter(streamData1)
        val bytesData = "some bytes data".encodeToByteArray().toVec()
        val bytesLen = bytesData.len()
        val streamPart = Part.streamWithLength(Body.stream(theStream), streamLen.toULong())
        val bodyPart = Part.bytes(bytesData)
        // A simple check to make sure we get the configured body length
        check(streamPart.valueLen()!! == streamLen.toULong())
        // Make sure it delegates to the underlying body if length is not specified
        check(bodyPart.valueLen()!! == bytesLen.toULong())
    }

    @kotlin.test.Test
    public fun headerPercentEncoding() {
        val name = "start%'\"\r\nßend"
        val field = Part.text("")
        check(PercentEncoding.PathSegment.encodeHeaders(name, field.meta) == "Content-Disposition: form-data; name*=utf-8''start%25'%22%0D%0A%C3%9Fend".encodeToByteArray())
        check(PercentEncoding.AttrChar.encodeHeaders(name, field.meta) == "Content-Disposition: form-data; name*=utf-8''start%25%27%22%0D%0A%C3%9Fend".encodeToByteArray())
    }
}
