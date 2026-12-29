package msnet

import okcronet.http.ForwardingRequestBody
import okcronet.http.HttpUrl.Companion.toHttpUrl
import okcronet.http.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.chromium.net.UrlRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestBuilderTest {
    @Test
    fun contentTypeOverride_preservesOneShotUpload() {
        val body = object : ForwardingRequestBody("hello".toRequestBody()) {
            override fun isOneShot() = true
        }
        val builder = RequestBuilder(
            "POST", UrlRequest.Builder.REQUEST_PRIORITY_MEDIUM, false,
            "https://example.com/".toHttpUrl(), "upload", null, null, true, false, false
        )
        builder.addHeader("Content-Type", "text/plain", false)
        builder.setBody(body)

        val request = builder.get().build()
        val upload = requireNotNull(request.body)
        assertTrue(upload.isOneShot())
        assertEquals("text/plain", request.header("Content-Type"))
        assertEquals("5", request.header("Content-Length"))
        val sink = Buffer()
        upload.writeTo(sink)
        assertEquals("hello", sink.readUtf8())
    }
}
