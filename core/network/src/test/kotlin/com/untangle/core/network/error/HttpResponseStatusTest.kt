package com.untangle.core.network.error

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HttpResponseStatusTest {

    @Test
    fun `create maps every known code to its status`() {
        val expected = mapOf(
            200 to HttpResponseStatus.Ok,
            201 to HttpResponseStatus.Created,
            202 to HttpResponseStatus.Accepted,
            204 to HttpResponseStatus.NoContent,
            400 to HttpResponseStatus.BadRequest,
            401 to HttpResponseStatus.Unauthorized,
            403 to HttpResponseStatus.Forbidden,
            404 to HttpResponseStatus.NotFound,
            405 to HttpResponseStatus.MethodNotAllowed,
            408 to HttpResponseStatus.RequestTimeout,
            409 to HttpResponseStatus.Conflict,
            410 to HttpResponseStatus.Gone,
            422 to HttpResponseStatus.UnprocessableEntity,
            429 to HttpResponseStatus.TooManyRequests,
            500 to HttpResponseStatus.InternalServerError,
            501 to HttpResponseStatus.NotImplemented,
            502 to HttpResponseStatus.BadGateway,
            503 to HttpResponseStatus.ServiceUnavailable,
            504 to HttpResponseStatus.GatewayTimeout,
        )

        expected.forEach { (code, status) ->
            assertThat(HttpResponseStatus.create(code)).isEqualTo(status)
        }
    }

    @Test
    fun `create round-trips every defined status through its own code`() {
        HttpResponseStatus.entries
            .filter { it != HttpResponseStatus.Unknown }
            .forEach { status ->
                assertThat(HttpResponseStatus.create(status.code)).isEqualTo(status)
            }
    }

    @Test
    fun `create falls back to Unknown for unmodeled codes`() {
        listOf(0, 100, 300, 307, 418, 599, 999, -5).forEach { code ->
            assertThat(HttpResponseStatus.create(code)).isEqualTo(HttpResponseStatus.Unknown)
        }
    }

    @Test
    fun `Unknown carries the -1 sentinel code`() {
        assertThat(HttpResponseStatus.Unknown.code).isEqualTo(-1)
    }

    @Test
    fun `httpCodeOrNull drops the Unknown sentinel and a missing response`() {
        assertThat(HttpResponseStatus.ServiceUnavailable.httpCodeOrNull()).isEqualTo(503)
        assertThat(HttpResponseStatus.Unknown.httpCodeOrNull()).isNull()
        assertThat((null as HttpResponseStatus?).httpCodeOrNull()).isNull()
    }
}
