// port-lint: tests async_impl/body.rs
package io.github.kotlinmania.reqwest.asyncimpl.body

public class BodyInlineTests {
    @kotlin.test.Test
    public fun testAsBytes() {
        val testData = "Test body".encodeToByteArray()
        val body = Body.from(testData)
        check(body.asBytes() == testData)
    }

    @kotlin.test.Test
    public fun bodyExactLength() {
        val emptyBody = Body.empty()
        check(emptyBody.isEndStream())
        check(emptyBody.sizeHint().exact() == 0)
        val bytesBody = Body.reusable("abc".into())
        check(!bytesBody.isEndStream())
        check(bytesBody.sizeHint().exact() == 3)
        // can delegate even when wrapped
        val streamBody = Body.wrap(emptyBody)
        check(streamBody.isEndStream())
        check(streamBody.sizeHint().exact() == 0)
    }
}
