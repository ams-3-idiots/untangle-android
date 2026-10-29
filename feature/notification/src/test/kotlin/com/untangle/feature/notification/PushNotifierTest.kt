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
    private val analytics = RecordingAnalytics()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val notifier = PushNotifier(context, planLinks, analytics, crashReporter)

    private val planNudge = mapOf("kind" to "plan_nudge", "campaign_id" to "c1")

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
        notifier.notify(mapOf("kind" to "notice", "title" to "t", "body" to "b"))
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

    private class RecordingAnalytics : AnalyticsHelper {
        val events = mutableListOf<Pair<String, Map<String, Any?>>>()

        override fun logEvent(type: String, params: Map<String, Any?>) {
            events += type to params
        }

        override fun setUserId(id: String?) = Unit

        override fun setUserProperty(name: String, value: String?) = Unit
    }
}
