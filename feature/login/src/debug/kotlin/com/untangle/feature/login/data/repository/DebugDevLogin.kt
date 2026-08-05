package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug [DevLogin]. Availability is keyed on the **test key only** — deliberately NOT on
 * `BuildConfig.AUTH_BYPASS`: the button *is* the opt-in, so the automatic cold-start bypass can
 * stay off while the dev entry point remains one tap away. Failures degrade to `null` (login
 * screen + snackbar); only cancellation propagates.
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
