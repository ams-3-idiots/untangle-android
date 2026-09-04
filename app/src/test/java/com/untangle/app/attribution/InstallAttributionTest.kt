package com.untangle.app.attribution

import com.untangle.core.analytics.attribution.InstallReferrer
import com.untangle.core.analytics.attribution.InstallReferrerResult
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.datastore.install.EntryPointCapture
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class InstallAttributionTest {

    private val referrer = mockk<InstallReferrer>()
    private val prefs = mockk<InstallPreferencesDataSource>(relaxUnitFun = true)
    private val analytics = mockk<AnalyticsHelper>(relaxUnitFun = true)
    private val attribution = InstallAttribution(referrer, prefs, analytics)

    private fun stored(captured: Boolean = false, attempts: Int = 0) {
        every { prefs.entryPointCapture } returns flowOf(EntryPointCapture(captured, attempts))
    }

    @Test
    fun available_setsBothPropertiesInOrder_thenMarksCaptured() = runTest {
        stored()
        coEvery { referrer.fetch() } returns InstallReferrerResult.Available("utm_source=threads&utm_medium=social")

        attribution.captureOnce()

        coVerifyOrder {
            analytics.setUserProperty("entry_medium", "referral")
            analytics.setUserProperty("entry_source", "threads")
            prefs.markEntryPointCaptured()
        }
        coVerify(exactly = 0) { prefs.recordEntryPointAttempt() }
    }

    @Test
    fun terminal_setsUnknown_andMarksCaptured() = runTest {
        stored()
        coEvery { referrer.fetch() } returns InstallReferrerResult.Terminal(2)

        attribution.captureOnce()

        verify { analytics.setUserProperty("entry_medium", "unknown") }
        verify { analytics.setUserProperty("entry_source", "unknown") }
        coVerify(exactly = 1) { prefs.markEntryPointCaptured() }
        coVerify(exactly = 0) { prefs.recordEntryPointAttempt() }
    }

    @Test
    fun transient_recordsAttemptOnly_noPropertyNoMarker() = runTest {
        stored(attempts = 0)
        coEvery { referrer.fetch() } returns InstallReferrerResult.Transient(1)

        attribution.captureOnce()

        coVerify(exactly = 1) { prefs.recordEntryPointAttempt() }
        coVerify(exactly = 0) { prefs.markEntryPointCaptured() }
        verify(exactly = 0) { analytics.setUserProperty(any(), any()) }
    }

    /** 세 번째 일시 실패에서 확정한다 — 그 뒤로는 Play에 묻지 않는다. */
    @Test
    fun thirdTransient_finalizesUnknown() = runTest {
        stored(attempts = 2)
        coEvery { referrer.fetch() } returns InstallReferrerResult.Transient(-1)

        attribution.captureOnce()

        coVerify(exactly = 1) { prefs.recordEntryPointAttempt() }
        coVerifyOrder {
            analytics.setUserProperty("entry_medium", "unknown")
            analytics.setUserProperty("entry_source", "unknown")
            prefs.markEntryPointCaptured()
        }
    }

    @Test
    fun alreadyCaptured_neverAsksPlay_norTouchesProperties() = runTest {
        stored(captured = true, attempts = 1)

        attribution.captureOnce()

        coVerify(exactly = 0) { referrer.fetch() }
        verify(exactly = 0) { analytics.setUserProperty(any(), any()) }
        coVerify(exactly = 0) { prefs.markEntryPointCaptured() }
    }

    /** 마커 쓰기 실패는 절차를 깨지 않는다 — 다음 콜드스타트가 같은 값을 다시 세팅할 뿐이다. */
    @Test
    fun markerWriteFailure_isSwallowed_afterPropertiesAreSet() = runTest {
        stored()
        coEvery { referrer.fetch() } returns InstallReferrerResult.Available("utm_source=google-play&utm_medium=organic")
        coEvery { prefs.markEntryPointCaptured() } throws IOException("disk")

        attribution.captureOnce()

        verify { analytics.setUserProperty("entry_medium", "store_organic") }
        verify { analytics.setUserProperty("entry_source", "google-play") }
    }
}
