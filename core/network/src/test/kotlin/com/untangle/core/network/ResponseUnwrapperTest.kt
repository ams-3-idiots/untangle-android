package com.untangle.core.network

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

/**
 * Characterization tests for [checkResponse] — the transport-level unwrap contract of
 * `:core:network` (TEA-250). These pin the CURRENT behavior of all three overloads; they
 * are not a redesign.
 *
 * Inputs are built with Retrofit's own [Response.success]/[Response.error] factories. For
 * the one case that asserts [HttpResponseException.errorRequestUrl] we build a raw okhttp3
 * [okhttp3.Response] with an explicit request URL, because `checkResponse` derives the URL
 * from `response.raw().request.url`. Cases that don't assert the URL rely on Retrofit's
 * default factory raw response (URL `http://localhost/`), so they don't couple to it.
 */
class ResponseUnwrapperTest {

    private val jsonMediaType = "application/json".toMediaType()
    private val textMediaType = "text/plain".toMediaType()

    // region checkResponse(Response<T>): T

    @Test
    fun `generic - 2xx with non-null body returns the body`() {
        val response = Response.success("payload")

        val result = checkResponse(response)

        assertThat(result).isEqualTo("payload")
    }

    @Test
    fun `generic - 2xx with null body throws IllegalStateException`() {
        // 200 OK but a null body — the generic overload treats this as a bug and throws.
        val response = Response.success<String>(null)

        val ex = assertThrows(IllegalStateException::class.java) { checkResponse(response) }

        assertThat(ex).hasMessageThat().contains("null body")
    }

    @Test
    fun `generic - non-2xx throws HttpResponseException carrying status, rawCode, url, error body`() {
        // Build a raw response with an explicit request URL so errorRequestUrl is meaningful
        // (checkResponse reads response.raw().request.url).
        val requestUrl = "https://api.example.com/v1/todos"
        val raw = okhttp3.Response.Builder()
            .request(Request.Builder().url(requestUrl).build())
            .protocol(Protocol.HTTP_1_1)
            .code(404)
            .message("Not Found")
            .build()
        val errorJson = """{"type":"api.todo.not_found"}"""
        val response: Response<String> =
            Response.error(errorJson.toResponseBody(jsonMediaType), raw)

        val ex = assertThrows(HttpResponseException::class.java) { checkResponse(response) }

        assertThat(ex.rawCode).isEqualTo(404)
        assertThat(ex.status).isEqualTo(HttpResponseStatus.NotFound)
        assertThat(ex.errorRequestUrl).isEqualTo(requestUrl)
        // Raw error body is transported as cause.message.
        assertThat(ex.cause?.message).isEqualTo(errorJson)
    }

    @Test
    fun `generic - non-2xx maps status via HttpResponseStatus_create (500 - InternalServerError)`() {
        val response: Response<String> =
            Response.error(500, "boom".toResponseBody(textMediaType))

        val ex = assertThrows(HttpResponseException::class.java) { checkResponse(response) }

        assertThat(ex.rawCode).isEqualTo(500)
        assertThat(ex.status).isEqualTo(HttpResponseStatus.InternalServerError)
        assertThat(ex.cause?.message).isEqualTo("boom")
    }

    // endregion

    // region checkResponse(Response<T>, transform): R

    @Test
    fun `transform - 2xx applies the transform to the unwrapped body`() {
        val response = Response.success("hello")

        val length = checkResponse(response) { it.length }

        assertThat(length).isEqualTo(5)
    }

    @Test
    fun `transform - non-2xx throws and never runs the transform`() {
        val response: Response<String> =
            Response.error(400, "err".toResponseBody(textMediaType))
        var transformRan = false

        val ex = assertThrows(HttpResponseException::class.java) {
            checkResponse(response) { transformRan = true; it.length }
        }

        assertThat(transformRan).isFalse()
        assertThat(ex.rawCode).isEqualTo(400)
        assertThat(ex.status).isEqualTo(HttpResponseStatus.BadRequest)
    }

    // endregion

    // region checkResponse(Response<Unit>) — overload resolution

    @Test
    fun `unit - 2xx returns without throwing (resolves to Response-Unit overload)`() {
        // Passing Response<Unit> must select the non-generic overload. No exception = pass.
        val response = Response.success(Unit)

        checkResponse(response)
    }

    @Test
    fun `unit - 204 with null body does NOT misfire IllegalStateException`() {
        // A legitimate 204 No Content has no body. If this routed to the generic
        // checkResponse<T>, the null body would throw IllegalStateException. The
        // Response<Unit> overload must be selected instead, so this returns cleanly.
        val response = Response.success<Unit>(204, null)

        checkResponse(response)
    }

    @Test
    fun `unit - non-2xx throws HttpResponseException like the generic overload`() {
        val errorJson = """{"type":"api.report.invalid"}"""
        val response: Response<Unit> =
            Response.error(422, errorJson.toResponseBody(jsonMediaType))

        val ex = assertThrows(HttpResponseException::class.java) { checkResponse(response) }

        assertThat(ex.rawCode).isEqualTo(422)
        assertThat(ex.status).isEqualTo(HttpResponseStatus.UnprocessableEntity)
        assertThat(ex.cause?.message).isEqualTo(errorJson)
    }

    // endregion
}
