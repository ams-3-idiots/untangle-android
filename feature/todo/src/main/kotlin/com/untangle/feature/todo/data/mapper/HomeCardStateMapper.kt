package com.untangle.feature.todo.data.mapper

import com.untangle.core.datastore.user.StoredHomeCardState
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** 저장 문자열 ↔ 도메인 enum 의 유일한 대응표. 호출부에 문자열을 직접 적지 않는다. */
private const val ORIGIN_SENT_BACK = "sent_back"
private const val ORIGIN_PICKED = "picked"
private const val VIEW_MODE_CARD = "card"
private const val VIEW_MODE_LIST = "list"

/** 횟수 맵의 저장 형식은 JSON 객체(`{"행동 id": 횟수}`)다. Preferences DataStore 에 맵 타입이 없다. */
private val json = Json

/**
 * [today] 와 저장된 날짜 키가 다르면 여섯 값을 **전부** 버린다. 하루가 바뀌면 지금·다음도 뷰 모드도
 * 뒤로 보낸 횟수도 기본으로 돌아간다는 규칙이 이 한 분기에 있다. 읽는 쪽에서 지우지 않는 것은 읽기
 * 경로의 쓰기가 관찰을 다시 부르기 때문이다.
 */
internal fun StoredHomeCardState.toDomain(today: String): HomeCardState {
    if (queueDay != today) return HomeCardState.Derived
    return HomeCardState(
        nowActionId = nowTaskId,
        nextActionId = nextTaskId,
        nextOrigin = nextOrigin?.toNextOrigin(),
        viewMode = viewMode.toViewMode(),
        sentBackCounts = sentBackCounts.toSentBackCounts(),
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

internal fun Map<String, Int>.toCode(): String = json.encodeToString(this)

/** 없거나 읽을 수 없는 값은 빈 맵이다 — 횟수를 잃는 쪽이 재협상을 잘못 띄우는 쪽보다 낫다. */
private fun String?.toSentBackCounts(): Map<String, Int> {
    if (this == null) return emptyMap()
    return try {
        json.decodeFromString<Map<String, Int>>(this)
    } catch (e: SerializationException) {
        emptyMap()
    } catch (e: IllegalArgumentException) {
        emptyMap()
    }
}
