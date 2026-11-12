package com.untangle.core.calendar

import android.app.Application
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarProviderObserverTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `일정이 바뀌면 내용 없이 신호만 내놓는다`() = runTest {
        CalendarProviderObserver(app).observeChanges().test {
            app.contentResolver.notifyChange(CalendarContract.CONTENT_URI, null)
            assertThat(awaitItem()).isEqualTo(Unit)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
