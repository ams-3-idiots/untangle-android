package com.untangle.feature.todo.data.mapper

import com.untangle.core.datastore.user.StoredHomeCardState
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin

/** 저장 문자열 ↔ 도메인 enum 의 유일한 대응표. 호출부에 문자열을 직접 적지 않는다. */
private const val ORIGIN_SENT_BACK = "sent_back"
private const val ORIGIN_PICKED = "picked"
private const val VIEW_MODE_CARD = "card"
private const val VIEW_MODE_LIST = "list"

/**
 * [today] 와 저장된 날짜 키가 다르면 다섯 값을 **전부** 버린다. 하루가 바뀌면 지금·다음도 뷰 모드도
 * 기본으로 돌아간다는 규칙이 이 한 분기에 있다. 읽는 쪽에서 지우지 않는 것은 읽기 경로의 쓰기가
 * 관찰을 다시 부르기 때문이다.
 */
internal fun StoredHomeCardState.toDomain(today: String): HomeCardState {
    if (queueDay != today) return HomeCardState.Derived
    return HomeCardState(
        nowActionId = nowTaskId,
        nextActionId = nextTaskId,
        nextOrigin = nextOrigin?.toNextOrigin(),
        viewMode = viewMode.toViewMode(),
    )
}

/** 모르는 값은 null 이다 — 저장된 적 없는 코드가 들어오면 출처가 없는 것으로 그린다. */
private fun String.toNextOrigin(): NextOrigin? = when (this) {
    ORIGIN_SENT_BACK -> NextOrigin.SENT_BACK
    ORIGIN_PICKED -> NextOrigin.PICKED
    else -> null
}

/** 값이 없거나 모르는 값이면 카드다. 하루의 시작 화면이 카드 뷰다. */
private fun String?.toViewMode(): HomeViewMode =
    if (this == VIEW_MODE_LIST) HomeViewMode.LIST else HomeViewMode.CARD

internal fun NextOrigin.toCode(): String = when (this) {
    NextOrigin.SENT_BACK -> ORIGIN_SENT_BACK
    NextOrigin.PICKED -> ORIGIN_PICKED
}

internal fun HomeViewMode.toCode(): String = when (this) {
    HomeViewMode.CARD -> VIEW_MODE_CARD
    HomeViewMode.LIST -> VIEW_MODE_LIST
}
