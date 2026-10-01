package com.untangle.feature.todo.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.user.StoredHomeCardState
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import org.junit.Test

class HomeCardStateMapperTest {

    @Test
    fun `날짜 키가 오늘이면 여섯 값을 그대로 읽는다`() {
        val state = stored(day = TODAY, viewMode = "list", counts = """{"a":2,"b":1}""").toDomain(TODAY)

        assertThat(state.nowActionId).isEqualTo("now")
        assertThat(state.nextActionId).isEqualTo("next")
        assertThat(state.nextOrigin).isEqualTo(NextOrigin.SENT_BACK)
        assertThat(state.viewMode).isEqualTo(HomeViewMode.LIST)
        assertThat(state.sentBackCounts).containsExactly("a", 2, "b", 1)
    }

    @Test
    fun `날짜 키가 어제면 뷰 모드와 횟수 맵까지 여섯 값을 모두 무시한다`() {
        val state = stored(day = YESTERDAY, viewMode = "list", counts = """{"a":3}""").toDomain(TODAY)

        // 하루가 바뀌면 지금·다음도 뷰 모드도 뒤로 보낸 횟수도 기본으로 돌아간다.
        assertThat(state).isEqualTo(HomeCardState.Derived)
        assertThat(state.sentBackCounts).isEmpty()
    }

    @Test
    fun `저장된 적이 없으면 파생이고 카드 뷰다`() {
        val empty = StoredHomeCardState(null, null, null, null, null, null)

        assertThat(empty.toDomain(TODAY)).isEqualTo(HomeCardState.Derived)
    }

    @Test
    fun `횟수 맵은 저장 문자열과 왕복하고 읽을 수 없는 값은 빈 맵이다`() {
        val counts = mapOf("a" to 3, "b" to 1)

        assertThat(stored(day = TODAY, counts = counts.toCode()).toDomain(TODAY).sentBackCounts)
            .isEqualTo(counts)
        // 횟수를 잃는 쪽이 재협상을 잘못 띄우는 쪽보다 낫다.
        assertThat(stored(day = TODAY, counts = "not json").toDomain(TODAY).sentBackCounts).isEmpty()
        assertThat(stored(day = TODAY, counts = """{"a":"셋"}""").toDomain(TODAY).sentBackCounts).isEmpty()
    }

    @Test
    fun `모르는 출처 코드는 출처가 없는 것으로 읽는다`() {
        val state = stored(day = TODAY, origin = "무언가").toDomain(TODAY)

        assertThat(state.nextActionId).isEqualTo("next")
        assertThat(state.nextOrigin).isNull()
    }

    @Test
    fun `모르는 뷰 모드 코드는 리스트다`() {
        assertThat(stored(day = TODAY, viewMode = "무언가").toDomain(TODAY).viewMode)
            .isEqualTo(HomeViewMode.LIST)
    }

    @Test
    fun `뷰 모드 값이 없으면 오늘 키라도 리스트다`() {
        // 지금·다음만 쓴 날에는 뷰 모드 키가 비어 있을 수 있다 — 하루의 시작 화면은 리스트다.
        assertThat(stored(day = TODAY, viewMode = null).toDomain(TODAY).viewMode)
            .isEqualTo(HomeViewMode.LIST)
    }

    @Test
    fun `오늘 고른 카드는 유지된다`() {
        assertThat(stored(day = TODAY, viewMode = HomeViewMode.CARD.toCode()).toDomain(TODAY).viewMode)
            .isEqualTo(HomeViewMode.CARD)
    }

    @Test
    fun `도메인 값과 저장 코드가 왕복한다`() {
        // 호출부가 문자열을 직접 적지 않도록 대응표를 한 곳에 두었다는 사실을 잠근다.
        assertThat(NextOrigin.SENT_BACK.toCode()).isEqualTo("sent_back")
        assertThat(NextOrigin.PICKED.toCode()).isEqualTo("picked")
        assertThat(HomeViewMode.CARD.toCode()).isEqualTo("card")
        assertThat(HomeViewMode.LIST.toCode()).isEqualTo("list")
        val roundTrip = stored(day = TODAY, origin = NextOrigin.PICKED.toCode()).toDomain(TODAY)
        assertThat(roundTrip.nextOrigin).isEqualTo(NextOrigin.PICKED)
    }

    private fun stored(
        day: String,
        origin: String = "sent_back",
        viewMode: String? = null,
        counts: String? = null,
    ) = StoredHomeCardState(
        nowTaskId = "now",
        nextTaskId = "next",
        nextOrigin = origin,
        queueDay = day,
        viewMode = viewMode,
        sentBackCounts = counts,
    )

    private companion object {
        const val TODAY = "2026-09-23"
        const val YESTERDAY = "2026-09-22"
    }
}
