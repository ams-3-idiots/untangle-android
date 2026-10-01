package com.untangle.feature.todo.domain.model

/**
 * 사용자가 카드 뷰에서 바꾼 것만 담는다. 기본 순서는 홈 목록에서 파생하므로 여기 없고, 여기 있는
 * 값은 그 파생을 덮어쓰는 지시다.
 *
 * 날짜 경계는 이 타입에 없다 — 논리적 오늘과 비교해 걸러 내는 일은 `data/repository/`가 한다.
 * 저장된 id 가 오늘 큐에 실제로 있는지는 presentation 의 파생이 한 번 더 본다.
 */
internal data class HomeCardState(
    val nowActionId: String?,
    val nextActionId: String?,
    val nextOrigin: NextOrigin?,
    val viewMode: HomeViewMode,
    /**
     * 행동 id → 그날 뒤로 보낸 누적 횟수. 연속이 아니라 누적이다 — 마지막 id 하나와 횟수 하나만 두면
     * 두 카드를 번갈아 미루는 사용자에게는 재협상이 영영 뜨지 않는다. 큐에 없는 id 의 항목은 읽을 때
     * 무시하고 다음 쓰기에서 지운다.
     */
    val sentBackCounts: Map<String, Int>,
) {
    internal companion object {
        /** 아무것도 정해지지 않은 상태 — 지금·다음이 전부 파생이고 리스트 뷰로 연다. */
        val Derived = HomeCardState(
            nowActionId = null,
            nextActionId = null,
            nextOrigin = null,
            viewMode = HomeViewMode.LIST,
            sentBackCounts = emptyMap(),
        )
    }
}

/** 다음 자리가 어떻게 정해졌는가. 뒷 카드의 라벨이 이 값으로 갈린다. */
internal enum class NextOrigin {
    /** 뒷 카드 탭으로 뒤로 밀린 행동. */
    SENT_BACK,

    /** 다음 작업 고르기에서 지정된 행동. */
    PICKED,
}

internal enum class HomeViewMode { CARD, LIST }
