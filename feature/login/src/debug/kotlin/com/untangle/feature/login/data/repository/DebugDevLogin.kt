package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug [DevLogin]: the manual counterpart of [DebugStartupAutoLogin]. Trades
 * `BuildConfig.TEST_KEY` for a real session via `POST auth/test-login` when the developer taps
 * "개발 계정으로 로그인" on the login screen.
 *
 * Availability is keyed on the **test key only** — deliberately NOT on `BuildConfig.AUTH_BYPASS`:
 * the button *is* the opt-in, so the automatic cold-start bypass can stay off (real Google flow on
 * launch) while the dev entry point remains one tap away.
 *
 * Never throws: failures degrade to `null` → the screen stays on login and shows a snackbar
 * (`LoginRepositoryImpl` turns it into the user-facing message).
 */
@Singleton
internal class DebugDevLogin @Inject constructor(
    private val api: DebugTestLoginApi,
) : DevLogin {

    override val isAvailable: Boolean get() = BuildConfig.TEST_KEY.isNotBlank()

    override suspend fun attempt(): TokenResponseDto? {
        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "dev login: TEST_KEY is empty — set it in local.properties")
            return null
        }
        return api.acquireTestSession(testKey, label = "dev login")
    }
}
