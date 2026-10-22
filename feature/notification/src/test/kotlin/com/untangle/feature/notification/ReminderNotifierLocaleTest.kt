package com.untangle.feature.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.PlanLinks
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderNotifierLocaleTest {
    @Test
    fun `German notification uses 24 hour time for scheduled start and fallback reminder time`() {
        assertThat(body(Locale.GERMANY, ReminderStart(LocalTime.of(14, 5), 0, false)))
            .isEqualTo("Jetzt starten | 14:05")
        assertThat(body(Locale.GERMANY, null)).isEqualTo("Jetzt starten | 14:05")
        assertThat(body(Locale.GERMANY, ReminderStart(LocalTime.of(0, 5), 30, true)))
            .isEqualTo("Start in 30 Min. · Morgen 00:05")
    }

    @Test
    fun `notification time follows supported app locale independently of process locale`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.KOREA)
            for ((tag, expected) in listOf(
                "en-US" to "Start now | 2:05 PM",
                "ko-KR" to "지금 시작 | 오후 2:05",
                "ja-JP" to "今から始めよう | 14:05",
                "de-DE" to "Jetzt starten | 14:05",
                "es-ES" to "Empieza ahora | 14:05",
                "fr-FR" to "Start now | 2:05 PM",
            )) {
                assertThat(body(Locale.forLanguageTag(tag), ReminderStart(LocalTime.of(14, 5), 0, false)).replace('\u202f', ' '))
                    .isEqualTo(expected)
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    private fun body(locale: Locale, start: ReminderStart?): String {
        val application: Context = RuntimeEnvironment.getApplication()
        val context = application.createConfigurationContext(Configuration(application.resources.configuration).apply {
            setLocale(locale)
        })
        val links = mockk<PlanLinks>()
        every { links.task(any(), any(), any()) } returns Uri.parse("untangle://plan/tasks/t1")
        val notifier = SystemReminderNotifier(context, links)
        val remindAt = LocalTime.of(14, 5).atDate(java.time.LocalDate.of(2026, 10, 22))
            .atZone(ZoneId.systemDefault()).toInstant()
        assertThat(notifier.notify("t1", "Task", remindAt, start, false)).isTrue()
        val manager = context.getSystemService(NotificationManager::class.java)
        return shadowOf(manager).getNotification("t1".hashCode()).extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    }
}
