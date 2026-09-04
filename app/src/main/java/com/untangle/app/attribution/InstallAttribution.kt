package com.untangle.app.attribution

import com.untangle.core.analytics.attribution.InstallReferrer
import com.untangle.core.analytics.attribution.InstallReferrerResult
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject

/**
 * 설치당 1회. 마커가 서 있으면 Play에 묻지 않는다 — referrer는 90일만 보존되고 그 뒤 응답은 문서에 없어,
 * 재조회는 첫 답을 덮어쓸 위험만 있다. 일시 실패는 [MAX_ATTEMPTS]까지 다음 콜드스타트에 미루고, 그
 * 다음엔 `unknown`으로 확정한다.
 */
internal class InstallAttribution @Inject constructor(
    private val referrer: InstallReferrer,
    private val prefs: InstallPreferencesDataSource,
    private val analytics: AnalyticsHelper,
) {

    suspend fun captureOnce() {
        val state = prefs.entryPointCapture.first()
        if (state.captured) return

        val entryPoint = when (val result = referrer.fetch()) {
            is InstallReferrerResult.Available -> EntryPoint.from(result.referrer)
            is InstallReferrerResult.Terminal -> EntryPoint.Unknown
            is InstallReferrerResult.Transient -> {
                writeQuietly { prefs.recordEntryPointAttempt() }
                if (state.attempts + 1 < MAX_ATTEMPTS) return
                EntryPoint.Unknown
            }
        }

        // 마커보다 먼저 — 마커가 먼저 서고 쓰기가 죽으면 그 설치는 영영 property 없이 남는다.
        analytics.setUserProperty(EntryPoint.PROP_MEDIUM, entryPoint.medium)
        analytics.setUserProperty(EntryPoint.PROP_SOURCE, entryPoint.source)
        writeQuietly { prefs.markEntryPointCaptured() }
    }

    /** 쓰기 실패는 다음 콜드스타트가 같은 절차를 밟아 흡수한다 — 여기서 던지면 루트 스코프가 죽는다. */
    private suspend fun writeQuietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (ignored: IOException) {
            // 의도적으로 무시
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
