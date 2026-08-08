package com.untangle.core.network.error

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class CommonErrorHandlingTest {

    private fun httpError(rawCode: Int): HttpResponseException = HttpResponseException(
        status = HttpResponseStatus.create(rawCode),
        rawCode = rawCode,
        errorRequestUrl = "https://api.example.com/v1/resource",
        msg = "Http Request Failed ($rawCode)",
    )

    @Test
    fun `isCommonErrorHandling is true only for 401, 404, and 5xx`() {
        val expectations = mapOf(
            400 to false,
            401 to true,
            403 to false,
            404 to true,
            422 to false,
            429 to false,
            499 to false,
            500 to true,
            502 to true,
            503 to true,
            504 to true,
        )

        expectations.forEach { (code, expected) ->
            assertWithMessage("rawCode=$code")
                .that(httpError(code).isCommonErrorHandling())
                .isEqualTo(expected)
        }
    }
}
