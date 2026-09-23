package com.untangle.feature.todo.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.user.StoredHomeCardState
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import org.junit.Test

class HomeCardStateMapperTest {

    @Test
    fun `날짜 키가 오늘이면 다섯 값을 그대로 읽는다`() {
        val state = stored(day = TODAY, viewMode = "list").toDomain(TODAY)

        assertThat(state.nowActionId).isEqualTo("now")
        assertThat(state.nextActionId).isEqualTo("next")
        assertThat(state.nextOrigin).isEqualTo(NextOrigin.SENT_BACK)
        assertThat(state.viewMode).isEqualTo(HomeViewMode.LIST)
    }

    @Test
    fun `날짜 키가 어제면 뷰 모드까지 다섯 값을 모두 무시한다`() {
        val state = stored(day = YESTERDAY, viewMode = "list").toDomain(TODAY)

        // 하루가 바뀌면 지금·다음도 뷰 모드도 기본으로 돌아간다.
        assertThat(state).isEqualTo(HomeCardState.Derived)
    }

    @Test
    fun `저장된 적이 없으면 파생이고 카드 뷰다`() {
        val empty = StoredHomeCardState(null, null, null, null, null)

        assertThat(empty.toDomain(TODAY)).isEqualTo(HomeCardState.Derived)
    }

    @Test
    fun `모르는 출처 코드는 출처가 없는 것으로 읽는다`() {
        val state = stored(day = TODAY, origin = "무언가").toDomain(TODAY)

        assertThat(state.nextActionId).isEqualTo("next")
        assertThat(state.nextOrigin).isNull()
    }

    @Test
    fun `모르는 뷰 모드 코드는 카드다`() {
        assertThat(stored(day = TODAY, viewMode = "무언가").toDomain(TODAY).viewMode)
            .isEqualTo(HomeViewMode.CARD)
    }

    @Test
    fun `뷰 모드 값이 없으면 오늘 키라도 카드다`() {
        // 지금·다음만 쓴 날에는 뷰 모드 키가 비어 있을 수 있다 — 하루의 시작 화면은 카드다.
        assertThat(stored(day = TODAY, viewMode = null).toDomain(TODAY).viewMode)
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
    ) = StoredHomeCardState(
        nowTaskId = "now",
        nextTaskId = "next",
        nextOrigin = origin,
        queueDay = day,
        viewMode = viewMode,
    )

    private companion object {
        const val TODAY = "2026-09-23"
        const val YESTERDAY = "2026-09-22"
    }
}
