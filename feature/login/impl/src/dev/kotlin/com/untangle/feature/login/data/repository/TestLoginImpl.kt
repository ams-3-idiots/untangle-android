package com.untangle.feature.login.data.repository

import android.os.Build
import android.util.Log
import com.untangle.core.auth.AuthTokens
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.checkResponse
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.toAuthTokens
import com.untangle.feature.login.data.remote.service.TestLoginRequestDto
import com.untangle.feature.login.data.remote.service.TestLoginService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 가용성은 **테스트 키 존재**만 본다 — 키를 넣어 둔 개발 기기에서만 버튼이 보인다.
 *
 * 호출이 하나뿐이라 RemoteDataSource 층을 따로 두지 않는다 — service 호출과 `checkResponse`
 * 언랩이 여기서 끝난다.
 */
@Singleton
internal class TestLoginImpl @Inject constructor(
    private val service: TestLoginService,
) : TestLogin {

    override val isAvailable: Boolean get() = BuildConfig.TEST_KEY.isNotBlank()

    override suspend fun attempt(): AuthTokens? {
        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "dev login: TEST_KEY is empty — set it in local.properties")
            return null
        }
        return runCatchingCancellable {
            checkResponse(
                service.testLogin(
                    TestLoginRequestDto(testKey = testKey, deviceInfo = DEVICE_INFO),
                ),
            ).toAuthTokens()
        }.fold(
            onSuccess = { tokens ->
                Log.i(AUTH_LOG_TAG, "dev login: test-login session acquired")
                tokens
            },
            onFailure = { e ->
                // 메시지에 요청·응답 내용이 실릴 수 있어 타입만 남긴다.
                Log.w(AUTH_LOG_TAG, "dev login: test-login failed (${e.javaClass.simpleName})")
                null
            },
        )
    }
}

private const val AUTH_LOG_TAG = "UntangleAuth"

// core:auth `TokenManager`와 같은 포맷이어야 서버 세션 목록에서 한 기기로 읽힌다.
private val DEVICE_INFO = "Android ${Build.VERSION.RELEASE} / ${Build.MODEL}"
