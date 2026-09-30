package com.untangle.feature.notification

import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `Uri` 는 유닛 테스트 스텁에서 던지므로 실제 파싱이 필요한 이 왕복은 Robolectric 으로 돈다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskReminderIntentsTest {

    @Test
    fun `알림 URI 에서 할 일 id 를 되읽는다`() {
        assertThat(taskIdFromReminderUri(taskReminderUri("t1"))).isEqualTo("t1")
    }

    @Test
    fun `스킴이 다른 URI 는 알림 인텐트가 아니다`() {
        assertThat(taskIdFromReminderUri("https://untangle.ai.kr/task/t1".toUri())).isNull()
    }

    @Test
    fun `data 가 없는 실행은 알림 인텐트가 아니다`() {
        assertThat(taskIdFromReminderUri(null)).isNull()
    }

    @Test
    fun `is_sample 쿼리가 true 인 알림 URI 는 샘플이다`() {
        val uri = taskReminderUri("t1").buildUpon().appendQueryParameter("is_sample", "true").build()
        assertThat(isSampleFromReminderUri(uri)).isTrue()
    }

    @Test
    fun `is_sample 쿼리가 false 이거나 없거나 URI 가 없으면 샘플이 아니다`() {
        val withFalse = taskReminderUri("t1").buildUpon().appendQueryParameter("is_sample", "false").build()
        assertThat(isSampleFromReminderUri(withFalse)).isFalse()
        assertThat(isSampleFromReminderUri(taskReminderUri("t1"))).isFalse()
        assertThat(isSampleFromReminderUri(null)).isFalse()
    }
}
