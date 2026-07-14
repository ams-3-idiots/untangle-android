package com.untangle.core.network.error

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Characterization tests for `ErrorParser.kt` — [HttpResponseException.isCommonErrorHandling]
 * and [matchErrorTypeOrNull]. A file-private fake enum stands in for a feature-owned
 * [HttpErrorType] so [matchErrorTypeOrNull]'s `Enum<E> & HttpErrorType` bound is satisfied.
 */
class ErrorParserTest {

    /** Feature-owned error enum stand-in — mirrors the KDoc example in [HttpErrorType]. */
    private enum class FakeErrorType(
        override val type: String,
        override val errorMsg: String,
        override val isHandledOnDomain: Boolean,
    ) : HttpErrorType {
        Duplicate("api.fake.duplicate", "Already exists", true),
        NotFound("api.fake.not_found", "Not found", true),
        Unhandled("api.fake.unhandled", "Present but not handled on domain", false),
    }

    private fun httpError(
        rawCode: Int,
        errorBody: String? = null,
    ): HttpResponseException = HttpResponseException(
        status = HttpResponseStatus.create(rawCode),
        rawCode = rawCode,
        errorRequestUrl = "https://api.example.com/v1/resource",
        msg = "Http Request Failed ($rawCode)",
        // checkResponse carries the raw error body as cause.message; matchErrorTypeOrNull
        // matches against exactly that.
        cause = errorBody?.let(::Throwable),
    )

    // region isCommonErrorHandling — 401 || 404 || >= 500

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

    // endregion

    // region matchErrorTypeOrNull

    @Test
    fun `matchErrorTypeOrNull returns the entry when body matches a handled type`() {
        val ex = httpError(rawCode = 409, errorBody = "api.fake.duplicate")

        assertThat(ex.matchErrorTypeOrNull<FakeErrorType>()).isEqualTo(FakeErrorType.Duplicate)
    }

    @Test
    fun `matchErrorTypeOrNull returns a later handled entry too`() {
        val ex = httpError(rawCode = 404, errorBody = "api.fake.not_found")

        assertThat(ex.matchErrorTypeOrNull<FakeErrorType>()).isEqualTo(FakeErrorType.NotFound)
    }

    @Test
    fun `matchErrorTypeOrNull returns null when the matched entry is not handled on domain`() {
        // Body equals Unhandled.type, but isHandledOnDomain == false, so it is filtered out.
        val ex = httpError(rawCode = 400, errorBody = "api.fake.unhandled")

        assertThat(ex.matchErrorTypeOrNull<FakeErrorType>()).isNull()
    }

    @Test
    fun `matchErrorTypeOrNull returns null when no type matches`() {
        val ex = httpError(rawCode = 400, errorBody = "api.fake.does_not_exist")

        assertThat(ex.matchErrorTypeOrNull<FakeErrorType>()).isNull()
    }

    @Test
    fun `matchErrorTypeOrNull returns null when there is no error body (null cause)`() {
        val ex = httpError(rawCode = 400, errorBody = null)

        assertThat(ex.matchErrorTypeOrNull<FakeErrorType>()).isNull()
    }

    // endregion
}
