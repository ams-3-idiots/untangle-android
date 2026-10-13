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
    fun `알람 키 형식을 바꾸면 지난 빌드가 건 알람을 잃으므로 문자열을 고정한다`() {
        assertThat(taskReminderUri("t1").toString()).isEqualTo("untangle-reminder://task/t1")
    }

    @Test
    fun `스킴이 다른 URI 는 알림 인텐트가 아니다`() {
        assertThat(taskIdFromReminderUri("https://untangle.ai.kr/task/t1".toUri())).isNull()
    }

    @Test
    fun `data 가 없는 실행은 알림 인텐트가 아니다`() {
        assertThat(taskIdFromReminderUri(null)).isNull()
    }
}
