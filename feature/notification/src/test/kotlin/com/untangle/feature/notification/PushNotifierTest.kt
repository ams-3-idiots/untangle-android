package com.untangle.feature.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.NoticeLinks
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.notification.data.local.NotificationDataStore
import io.mockk.coEvery
import kotlinx.coroutines.CompletableDeferred
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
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
    private val noticesLink = Uri.parse("untangle://notices?source=push")
    private val noticeLinks = mockk<NoticeLinks> { every { list(any()) } returns noticesLink }
    private val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
    private val userId = MutableStateFlow<String?>("acct-1")
    private val tokenManager = mockk<TokenManager> {
        every { authState } returns this@PushNotifierTest.authState
        every { userId } returns this@PushNotifierTest.userId
    }
    private val store = mockk<NotificationDataStore> {
        coEvery { currentId() } returns "inst-1"
    }
    private val analytics = RecordingAnalytics()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val now = Instant.parse("2026-10-29T05:00:00Z")
    private val notifier = PushNotifier(
        context,
        planLinks,
        noticeLinks,
        tokenManager,
        store,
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

    private val personalNotice = dailyReturn + mapOf(
        "notificationId" to "p1",
        "campaignType" to "personal_notice",
        "destination" to "notices",
        "noticeId" to "notice-a",
        "title" to "새 소식이 있어요",
        "body" to "언탱글이 전하는 이야기를 확인해 보세요.",
    )

    private fun posted() = shadowOf(manager).allNotifications

    @Test
    fun `personal_notice 는 서버 제목·본문 그대로 게시되고 탭 인텐트는 noticeLinks 의 소식 목록 링크다`() = runTest {
        notifier.notify(personalNotice)

        val notification = posted().single()
        assertThat(notification.extras.getCharSequence(Notification.EXTRA_TITLE)).isEqualTo("새 소식이 있어요")
        assertThat(notification.extras.getCharSequence(Notification.EXTRA_TEXT)).isEqualTo("언탱글이 전하는 이야기를 확인해 보세요.")
        assertThat(shadowOf(notification.contentIntent).savedIntent.data).isEqualTo(noticesLink)
        verify(exactly = 1) { noticeLinks.list(Source.Push("personal_notice", "p1")) }
        verify(exactly = 0) { planLinks.today(any()) }
        assertThat(analytics.events)
            .containsExactly("push_shown" to mapOf("campaign_type" to "personal_notice", "notification_id" to "p1"))
    }

    @Test
    fun `personal_notice 의 빈 문구는 버리고 Crashlytics 에만 남긴다`() = runTest {
        notifier.notify(personalNotice + mapOf("title" to " "))
        notifier.notify(personalNotice - "body")

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 2) { crashReporter.recordException(any()) }
    }

    @Test
    fun `personal_notice 는 noticeId 마다 쌓이고 같은 noticeId 는 대체하며 noticeId 가 없으면 notificationId 로 가른다`() = runTest {
        assertThat("Aa".hashCode()).isEqualTo("BB".hashCode())
        notifier.notify(personalNotice + mapOf("noticeId" to "Aa"))
        notifier.notify(personalNotice + mapOf("notificationId" to "p2", "noticeId" to "BB"))
        notifier.notify(personalNotice + mapOf("notificationId" to "p3", "noticeId" to "Aa"))
        notifier.notify(personalNotice - "noticeId" + mapOf("notificationId" to "p4"))
        notifier.notify(personalNotice - "noticeId" + mapOf("notificationId" to "p4"))
        notifier.notify(dailyReturn)

        assertThat(posted()).hasSize(4)
        assertThat(analytics.events.map { it.second["notification_id"] }).containsExactly("p1", "p2", "p3", "p4", "p4", "n1").inOrder()
    }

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
    fun `대기 중에 만료되면 잠금 안의 재판정이 게시도 push_shown 도 막는다`() = runTest {
        val clock = mockk<Clock> {
            every { instant() } returnsMany listOf(now, Instant.parse("2026-10-29T06:00:00Z"))
        }
        val lateNotifier = PushNotifier(context, planLinks, noticeLinks, tokenManager, store, analytics, crashReporter, clock)

        lateNotifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `저장된 설치 id 와 다르거나 저장된 id 가 없는 설치로 온 메시지는 기록 없이 버린다`() = runTest {
        notifier.notify(dailyReturn + mapOf("installationId" to "inst-old"))
        coEvery { store.currentId() } returns null
        notifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `로그아웃 상태면 설치 id 가 맞아도 기록 없이 버린다`() = runTest {
        userId.value = null
        notifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `세션을 아직 읽는 중이면 읽기가 끝난 뒤 판정한다`() = runTest {
        authState.value = AuthState.Loading
        val job = launch { notifier.notify(dailyReturn) }
        runCurrent()
        assertThat(posted()).isEmpty()

        authState.value = AuthState.Authenticated
        job.join()

        assertThat(posted()).hasSize(1)
    }

    @Test
    fun `설치 id 를 읽지 못하면 Crashlytics 에 남기고 버린다`() = runTest {
        coEvery { store.currentId() } throws IOException("disk")

        notifier.notify(dailyReturn)

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 1) { crashReporter.recordException(ofType(IOException::class)) }
    }

    @Test
    fun `설치 id 를 읽는 동안 계정이 바뀌어 취소가 먼저 지나가면 재개된 게시는 버린다`() = runTest {
        val storeRead = CompletableDeferred<Unit>()
        coEvery { store.currentId() } coAnswers { storeRead.await(); "inst-1" }
        val job = launch { notifier.notify(dailyReturn) }
        runCurrent()

        userId.value = "acct-2"
        notifier.cancelAll()
        storeRead.complete(Unit)
        job.join()

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `모든 푸시 알림은 tag 를 가져 리마인더와 id 가 같아도 서로 교체하지 않는다`() = runTest {
        notifier.notify(dailyReturn)
        notifier.notify(personalNotice)
        val pushIds = shadowOf(manager).activeNotifications.map { it.id }.distinct()
        manager.createNotificationChannel(NotificationChannel("task_reminder", "x", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(pushIds.single(), androidx.core.app.NotificationCompat.Builder(context, "task_reminder").setSmallIcon(R.drawable.ic_notification_reminder).build())

        assertThat(shadowOf(manager).activeNotifications.map { it.tag to it.notification.channelId })
            .containsExactly("push:daily_return" to "server_push", "push:notice-a" to "server_push", null to "task_reminder")
    }

    @Test
    fun `cancelAll 은 server_push 알림만 지우고 리마인더 채널 알림은 남긴다`() = runTest {
        notifier.notify(dailyReturn)
        notifier.notify(dailyReturn + mapOf("campaignType" to "today_completion", "notificationId" to "n2"))
        manager.createNotificationChannel(NotificationChannel("task_reminder", "x", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(7, androidx.core.app.NotificationCompat.Builder(context, "task_reminder").setSmallIcon(R.drawable.ic_notification_reminder).build())
        assertThat(posted()).hasSize(3)

        notifier.cancelAll()

        assertThat(posted().map { it.channelId }).containsExactly("task_reminder")
    }

    @Test
    fun `계약을 어긴 메시지는 버리고 Crashlytics 에만 남긴다`() = runTest {
        notifier.notify(dailyReturn + mapOf("schemaVersion" to "2"))
        notifier.notify(dailyReturn + mapOf("campaignType" to "weekly_digest"))
        notifier.notify(dailyReturn + mapOf("destination" to "settings"))
        notifier.notify(dailyReturn + mapOf("title" to " "))
        notifier.notify(dailyReturn - "body")
        notifier.notify(dailyReturn + mapOf("title" to "가".repeat(81)))
        notifier.notify(dailyReturn + mapOf("body" to "나".repeat(301)))
        notifier.notify(dailyReturn + mapOf("expiresAt" to "tomorrow"))
        notifier.notify(dailyReturn - "notificationId")

        assertThat(posted()).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 9) { crashReporter.recordException(any()) }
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
