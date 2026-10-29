package com.untangle.feature.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.notification.data.local.InstallationIdStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushNotifierTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val todayLink = Uri.parse("untangle://plan?source=push")
    private val addLink = Uri.parse("untangle://plan/tasks/add?source=push")
    private val planLinks = mockk<PlanLinks> {
        every { today(any()) } returns todayLink
        every { add(any()) } returns addLink
    }
    private val installationIdStore = mockk<InstallationIdStore> { coEvery { currentId() } returns "inst-1" }
    private val analytics = RecordingAnalytics()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val now = Instant.parse("2026-10-29T05:00:00Z")
    private val notifier = PushNotifier(
        context,
        planLinks,
        installationIdStore,
        analytics,
        crashReporter,
        Clock.fixed(now, ZoneOffset.UTC),
    )

    private val dailyReturn = mapOf(
        "schemaVersion" to "1",
        "notificationId" to "n1",
        "installationId" to "inst-1",
        "campaignType" to "daily_return",
        "targetDay" to "2026-10-29",
        "expiresAt" to "2026-10-29T06:00:00Z",
        "destination" to "today_tasks",
        "title" to "오늘도 가볍게 시작해요",
        "body" to "지금 필요한 일을 확인해 보세요.",
    )

    private fun posted() = shadowOf(manager).allNotifications

    @Test
    fun `계약에 맞는 메시지는 server_push 채널에 서버 제목·본문으로 게시되고 push_shown 을 남긴다`() = runTest {
        notifier.notify(dailyReturn)

        val notification = posted().single()
        assertThat(notification.channelId).isEqualTo("server_push")
        assertThat(notification.extras.getCharSequence(Notification.EXTRA_TITLE)).isEqualTo("오늘도 가볍게 시작해요")
        assertThat(notification.extras.getCharSequence(Notification.EXTRA_TEXT)).isEqualTo("지금 필요한 일을 확인해 보세요.")
        assertThat(shadowOf(manager).notificationChannels.map { (it as NotificationChannel).id }).containsExactly("server_push")
        assertThat(analytics.events)
            .containsExactly("push_shown" to mapOf("campaign_type" to "daily_return", "notification_id" to "n1"))
    }

    @Test
    fun `today_tasks 는 오늘 링크, today_entry 는 오늘 할 일 추가 링크를 MainActivity 로 여는 탭 인텐트를 가진다`() = runTest {
        notifier.notify(dailyReturn)
        notifier.notify(dailyReturn + mapOf("campaignType" to "today_completion", "notificationId" to "n2", "destination" to "today_entry"))

        val intents = posted().map { shadowOf(it.contentIntent).savedIntent }
        assertThat(intents.map { it.component?.className }).containsExactly("com.untangle.app.MainActivity", "com.untangle.app.MainActivity")
        assertThat(intents.map { it.data }).containsExactly(todayLink, addLink)
        verify(exactly = 1) { planLinks.today(Source.Push("daily_return", "n1")) }
        verify(exactly = 1) { planLinks.add(Source.Push("today_completion", "n2")) }
    }

    @Test
    fun `계획 탭 목적지의 종류 셋은 모두 게시되고 같은 종류의 새 회차는 앞의 알림을 대체한다`() = runTest {
        notifier.notify(dailyReturn + mapOf("campaignType" to "today_completion", "notificationId" to "n1"))
        notifier.notify(dailyReturn + mapOf("campaignType" to "daily_return", "notificationId" to "n2"))
        notifier.notify(dailyReturn + mapOf("campaignType" to "first_completion_return", "notificationId" to "n3"))
        notifier.notify(dailyReturn + mapOf("campaignType" to "daily_return", "notificationId" to "n4"))

        assertThat(posted()).hasSize(3)
        assertThat(analytics.events.map { it.second["notification_id"] }).containsExactly("n1", "n2", "n3", "n4").inOrder()
    }

    @Test
    fun `만료된 메시지는 게시도 push_shown 도 기록도 없이 버린다`() = runTest {
        notifier.notify(dailyReturn + mapOf("expiresAt" to "2026-10-29T05:00:00Z"))
        notifier.notify(dailyReturn + mapOf("expiresAt" to "2026-10-29T13:00:00+09:00"))

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `저장된 설치 id 와 다른 설치로 온 메시지는 기록 없이 버린다`() = runTest {
        notifier.notify(dailyReturn + mapOf("installationId" to "inst-old"))

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `계약을 어긴 메시지는 버리고 Crashlytics 에만 남긴다`() = runTest {
        notifier.notify(dailyReturn + mapOf("schemaVersion" to "2"))
        notifier.notify(dailyReturn + mapOf("campaignType" to "weekly_digest"))
        notifier.notify(dailyReturn + mapOf("destination" to "settings"))
        notifier.notify(dailyReturn + mapOf("destination" to "notices"))
        notifier.notify(dailyReturn + mapOf("title" to " "))
        notifier.notify(dailyReturn - "body")
        notifier.notify(dailyReturn + mapOf("expiresAt" to "tomorrow"))
        notifier.notify(dailyReturn - "notificationId")

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 8) { crashReporter.recordException(any()) }
    }

    @Test
    fun `알림이 꺼져 있으면 게시도 push_shown 도 없다`() = runTest {
        shadowOf(manager).setNotificationsEnabled(false)

        notifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `채널이 차단돼 있으면 게시도 push_shown 도 없다`() = runTest {
        manager.createNotificationChannel(NotificationChannel("server_push", "x", NotificationManager.IMPORTANCE_NONE))

        notifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    private class RecordingAnalytics : AnalyticsHelper {
        val events = mutableListOf<Pair<String, Map<String, Any?>>>()

        override fun logEvent(type: String, params: Map<String, Any?>) {
            events += type to params
        }

        override fun setUserId(id: String?) = Unit

        override fun setUserProperty(name: String, value: String?) = Unit
    }
}
