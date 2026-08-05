package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.HomeSnapshot

internal sealed interface ChatEntry {

    /** 개수 판정 미개입 — 온보딩·컨텍스트 진입·BD 직행은 각자의 진입 계약이 우선한다. */
    data object Standard : ChatEntry

    data object FreshStart : ChatEntry

    /**
     * @param remaining 정원을 채우기까지 더 고를 수 있는 수 = 이 세션의 BD 픽 상한.
     * @param canSplit 미완료가 있어 [쪼개기] 칩을 띄울 수 있는가.
     */
    data class Refill(
        val remaining: Int,
        val canSplit: Boolean,
    ) : ChatEntry

    data object SplitOnly : ChatEntry

    data object AllDone : ChatEntry
}

/** `when`의 순서가 곧 정책이다. 경계값은 ChatEntryTest가 고정한다. */
internal fun HomeSnapshot.toChatEntry(): ChatEntry = when {
    total == 0 -> ChatEntry.FreshStart
    total >= BD_PICK_LIMIT && activeTasks.isEmpty() -> ChatEntry.AllDone
    total >= BD_PICK_LIMIT -> ChatEntry.SplitOnly
    else -> ChatEntry.Refill(
        remaining = BD_PICK_LIMIT - total,
        canSplit = activeTasks.isNotEmpty(),
    )
}

/**
 * 하한이 **0**인 것이 중요하다 — 0이면 [ChatContract.State.canStartPick]의 `1..0`이 빈 범위가 되어
 * 저장 CTA가 처음부터 비활성이고, 정원이 찬 날 BD로 직행하는 경로도 이 값 하나로 담기가 막힌다.
 */
internal fun HomeSnapshot.pickLimit(): Int = (BD_PICK_LIMIT - total).coerceIn(0, BD_PICK_LIMIT)
