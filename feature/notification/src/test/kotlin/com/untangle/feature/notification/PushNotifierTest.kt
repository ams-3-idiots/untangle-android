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
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushNotifierTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val todayLink = Uri.parse("untangle://plan?source=push")
    private val planLinks = mockk<PlanLinks> { every { today(any()) } returns todayLink }
    private val noticeLink = Uri.parse("untangle://notice?source=push")
    private val noticeLinks = mockk<NoticeLinks> { every { list(any()) } returns noticeLink }
    private val analytics = RecordingAnalytics()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val notifier = PushNotifier(context, planLinks, noticeLinks, analytics, crashReporter)

    private val planNudge = mapOf("kind" to "plan_nudge", "campaign_id" to "c1")
    private val notice = mapOf("kind" to "notice", "campaign_id" to "n1", "title" to "서버 제목", "body" to "서버 본문")

    @Test
    fun `plan_nudge 메시지는 server_push 채널에 앱 문자열로 그린 알림 하나로 게시되고 push_shown 을 남긴다`() {
        notifier.notify(planNudge + mapOf("title" to "서버 제목", "body" to "서버 본문"))

        val posted = shadowOf(manager).allNotifications.single()
        assertThat(posted.channelId).isEqualTo("server_push")
        assertThat(posted.extras.getCharSequence(Notification.EXTRA_TITLE))
            .isEqualTo(context.getString(R.string.notification_plan_nudge_title))
        assertThat(posted.extras.getCharSequence(Notification.EXTRA_TEXT))
            .isEqualTo(context.getString(R.string.notification_plan_nudge_body))
        assertThat(shadowOf(manager).notificationChannels.map { (it as NotificationChannel).id }).containsExactly("server_push")
        assertThat(analytics.events).containsExactly("push_shown" to mapOf("kind" to "plan_nudge", "campaign_id" to "c1"))
    }

    @Test
    fun `탭 인텐트는 MainActivity 와 푸시 출처로 만든 오늘 링크를 가진다`() {
        notifier.notify(planNudge)

        val intent = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        assertThat(intent.component?.className).isEqualTo("com.untangle.app.MainActivity")
        assertThat(intent.data).isEqualTo(todayLink)
        verify(exactly = 1) { planLinks.today(Source.Push("plan_nudge", "c1")) }
    }

    @Test
    fun `campaign_id 가 없어도 게시되고 출처의 campaignId 는 null 이다`() {
        notifier.notify(mapOf("kind" to "plan_nudge"))

        assertThat(shadowOf(manager).allNotifications).hasSize(1)
        verify(exactly = 1) { planLinks.today(Source.Push("plan_nudge", null)) }
        assertThat(analytics.events).containsExactly("push_shown" to mapOf("kind" to "plan_nudge", "campaign_id" to null))
    }

    @Test
    fun `알림이 꺼져 있으면 게시도 push_shown 도 없다`() {
        shadowOf(manager).setNotificationsEnabled(false)

        notifier.notify(planNudge)

        assertThat(shadowOf(manager).allNotifications).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `채널이 차단돼 있으면 게시도 push_shown 도 없다`() {
        manager.createNotificationChannel(NotificationChannel("server_push", "x", NotificationManager.IMPORTANCE_NONE))

        notifier.notify(planNudge)

        assertThat(shadowOf(manager).allNotifications).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `모르는 kind 나 kind 가 없는 메시지는 버리고 Crashlytics 에만 남긴다`() {
        notifier.notify(mapOf("kind" to "unknown", "title" to "t", "body" to "b"))
        notifier.notify(mapOf("campaign_id" to "c1"))

        assertThat(shadowOf(manager).allNotifications).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 2) { crashReporter.recordException(any()) }
    }

    @Test
    fun `독려 알림이 다시 오면 앞의 알림을 대체한다`() {
        notifier.notify(planNudge)
        notifier.notify(mapOf("kind" to "plan_nudge", "campaign_id" to "c2"))

        assertThat(shadowOf(manager).allNotifications).hasSize(1)
        assertThat(analytics.events.map { it.second["campaign_id"] }).containsExactly("c1", "c2").inOrder()
    }

    @Test
    fun `notice 메시지는 같은 채널에 서버가 실은 제목과 본문 그대로 게시되고 push_shown 을 남긴다`() {
        notifier.notify(notice)

        val posted = shadowOf(manager).allNotifications.single()
        assertThat(posted.channelId).isEqualTo("server_push")
        assertThat(posted.extras.getCharSequence(Notification.EXTRA_TITLE)).isEqualTo("서버 제목")
        assertThat(posted.extras.getCharSequence(Notification.EXTRA_TEXT)).isEqualTo("서버 본문")
        assertThat(analytics.events).containsExactly("push_shown" to mapOf("kind" to "notice", "campaign_id" to "n1"))
    }

    @Test
    fun `소식 알림의 탭 인텐트는 푸시 출처로 만든 소식 목록 링크를 가진다`() {
        notifier.notify(notice)

        val intent = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        assertThat(intent.component?.className).isEqualTo("com.untangle.app.MainActivity")
        assertThat(intent.data).isEqualTo(noticeLink)
        verify(exactly = 1) { noticeLinks.list(Source.Push("notice", "n1")) }
        verify(exactly = 0) { planLinks.today(any()) }
    }

    @Test
    fun `title 이나 body 가 빈 notice 메시지는 게시하지 않고 Crashlytics 에만 남긴다`() {
        notifier.notify(notice - "title")
        notifier.notify(notice + ("body" to " "))

        assertThat(shadowOf(manager).allNotifications).isEmpty()
        assertThat(analytics.events).isEmpty()
        verify(exactly = 2) { crashReporter.recordException(any()) }
    }

    @Test
    fun `소식 알림과 독려 알림은 서로 대체하지 않고 각자 앞의 알림만 대체한다`() {
        notifier.notify(notice)
        notifier.notify(planNudge)
        notifier.notify(notice + ("campaign_id" to "n2"))

        assertThat(shadowOf(manager).allNotifications).hasSize(2)
        assertThat(analytics.events.map { it.second["campaign_id"] }).containsExactly("n1", "c1", "n2").inOrder()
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
