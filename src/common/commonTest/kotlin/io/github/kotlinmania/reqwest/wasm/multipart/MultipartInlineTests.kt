// port-lint: tests wasm/multipart.rs
package io.github.kotlinmania.reqwest.wasm.multipart

import io.github.kotlinmania.reqwest.wasm.promise
import io.github.kotlinmania.reqwest.wasm.request.Request
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// multipart/form-data

public fun testMultipartJs() {
    val textFileName = "test.txt"
    val textFileType = "text/plain"
    val textContent = "TEST"
    val textPart = Part.text(textContent).fileName(textFileName).mimeStr(textFileType).expect("invalid mime type")
    val binaryFileName = "binary.bin"
    val binaryFileType = "application/octet-stream"
    val binaryContent = mutableListOf(0u.toUByte(), 42)
    val binaryPart = Part.bytes(binaryContent.toMutableList()).fileName(binaryFileName).mimeStr(binaryFileType).expect("invalid mime type")
    val stringName = "string"
    val stringContent = "CONTENT"
    val stringPart = Part.text(stringContent)
    val textName = "text part"
    val binaryName = "binary part"
    val form = Form.new().part(textName, textPart).part(binaryName, binaryPart).part(stringName, stringPart)
    val init = RequestInit.new()
    init.method("POST")
    init.body(form.toFormData().expect("could not convert to FormData").asRef())
    val jsReq = Request.newWithStrAndInit("", init).expect("could not create JS request")
    val formDataPromise = jsReq.formData().expect("could not get form_data promise")
    val formData = promise<FormData>(formDataPromise).expect("could not get body as form data")
    // check text part
    val textFile = File.from(formData.get(textName))
    check(textFile.name() == textFileName)
    check(textFile.type() == textFileType)
    val textPromise = textFile.text()
    val text = promise<JsValue>(textPromise).expect("could not get text body as text")
    check(text.asString().expect("text is not a string") == textContent)
    // check binary part
    val binaryFile = File.from(formData.get(binaryName))
    check(binaryFile.name() == binaryFileName)
    check(binaryFile.type() == binaryFileType)
    // check string part
    val string = formData.get(stringName).asString().expect("content is not a string")
    check(string == stringContent)
    val binaryArrayBufferPromise = binaryFile.arrayBuffer()
    val arrayBuffer = promise<JsValue>(binaryArrayBufferPromise).expect("could not get request body as array buffer")
    val binary = Uint8Array.new(arrayBuffer).toVec()
    check(binary == binaryContent)
}
