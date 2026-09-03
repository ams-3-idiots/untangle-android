package com.untangle.core.analytics.attribution

import com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ClassifyResponseTest {

    @Test
    fun ok_withReferrer_isAvailable() {
        val result = classifyResponse(InstallReferrerResponse.OK) { "utm_source=google-play&utm_medium=organic" }
        assertThat(result).isEqualTo(InstallReferrerResult.Available("utm_source=google-play&utm_medium=organic"))
    }

    /** `OK`인데 본문 조회가 던지면(RemoteException) 답이 없는 것이지 답이 정해진 것이 아니다. */
    @Test
    fun ok_whenReferrerReadThrows_isTransient() {
        val result = classifyResponse(InstallReferrerResponse.OK) { throw IllegalStateException("remote") }
        assertThat(result).isEqualTo(InstallReferrerResult.Transient(InstallReferrerResponse.OK))
    }

    @Test
    fun ok_withNullReferrer_isTransient() {
        val result = classifyResponse(InstallReferrerResponse.OK) { null }
        assertThat(result).isEqualTo(InstallReferrerResult.Transient(InstallReferrerResponse.OK))
    }

    @Test
    fun featureNotSupported_andDeveloperError_areTerminal() {
        assertThat(classifyResponse(InstallReferrerResponse.FEATURE_NOT_SUPPORTED) { "x" })
            .isEqualTo(InstallReferrerResult.Terminal(InstallReferrerResponse.FEATURE_NOT_SUPPORTED))
        assertThat(classifyResponse(InstallReferrerResponse.DEVELOPER_ERROR) { "x" })
            .isEqualTo(InstallReferrerResult.Terminal(InstallReferrerResponse.DEVELOPER_ERROR))
    }

    @Test
    fun serviceUnavailable_serviceDisconnected_andUnknownCodes_areTransient() {
        assertThat(classifyResponse(InstallReferrerResponse.SERVICE_UNAVAILABLE) { "x" })
            .isEqualTo(InstallReferrerResult.Transient(InstallReferrerResponse.SERVICE_UNAVAILABLE))
        assertThat(classifyResponse(InstallReferrerResponse.SERVICE_DISCONNECTED) { "x" })
            .isEqualTo(InstallReferrerResult.Transient(InstallReferrerResponse.SERVICE_DISCONNECTED))
        assertThat(classifyResponse(42) { "x" }).isEqualTo(InstallReferrerResult.Transient(42))
    }

    /** `OK`가 아니면 본문을 읽지 않는다 — 읽으면 SDK가 IllegalStateException을 던진다. */
    @Test
    fun nonOk_neverReadsReferrer() {
        var read = false
        classifyResponse(InstallReferrerResponse.SERVICE_UNAVAILABLE) { read = true; "x" }
        assertThat(read).isFalse()
    }
}
