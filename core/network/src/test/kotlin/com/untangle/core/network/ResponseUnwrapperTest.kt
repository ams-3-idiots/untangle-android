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

class ResponseUnwrapperTest {

    private val jsonMediaType = "application/json".toMediaType()
    private val textMediaType = "text/plain".toMediaType()

    @Test
    fun `generic - 2xx with non-null body returns the body`() {
        val response = Response.success("payload")

        val result = checkResponse(response)

        assertThat(result).isEqualTo("payload")
    }

    @Test
    fun `generic - 2xx with null body throws IllegalStateException`() {
        val response = Response.success<String>(null)

        val ex = assertThrows(IllegalStateException::class.java) { checkResponse(response) }

        assertThat(ex).hasMessageThat().contains("null body")
    }

    @Test
    fun `generic - non-2xx throws HttpResponseException carrying status, rawCode, url, error body`() {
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

    @Test
    fun `unit - 2xx returns without throwing (resolves to Response-Unit overload)`() {
        val response = Response.success(Unit)

        checkResponse(response)
    }

    @Test
    fun `unit - 204 with null body does NOT misfire IllegalStateException`() {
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
}
