package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.HomeSnapshot

/**
 * 챗을 열었을 때(그리고 저장/스킵으로 한 단계가 끝났을 때) **어떤 대화로 시작할지**의 진입 분기.
 * "무엇을 할지 고르라"는 질문 자체가 ADHD 사용자에게 또 하나의 결정이라, 4모드 칩 picker 대신
 * **오늘 배정된 할 일 개수**([HomeSnapshot])로 플로우를 자동으로 연다 — 기준선은 [BD_PICK_LIMIT].
 * 판정은 순수 함수 [toChatEntry] 하나로 끝난다(경계값은 ChatEntryTest가 고정).
 */
internal sealed interface ChatEntry {

    /**
     * 진입 정책 미개입 경로 — 온보딩·컨텍스트 진입(`itemId`)·BD 직행(`startMode`)은 각자 진입
     * 계약이 있어 개수 판정이 그 위에 대화를 얹으면 안 된다.
     */
    data object Standard : ChatEntry

    /** 오늘 배정 **0개** — 인사 후 곧바로 생각 쏟아내기를 시작한다(픽 상한 3). */
    data object FreshStart : ChatEntry

    /**
     * 오늘 배정 **1~2개** — [remaining]개를 더 고르도록 권한다. 남은 할 일 제목은 담지 않는다(안내가
     * 목록을 다시 읊지 않는다 — 방금 홈에서 보고 온 것이다).
     *
     * @param remaining 3개를 채우기까지 더 고를 수 있는 수 = 이 세션의 BD 픽 상한.
     * @param canSplit 미완료가 있어 [쪼개기] 칩을 띄울 수 있는가(전부 완료면 [쏟아내기]만 남고 안내
     *   문구가 그 사실을 짚는다).
     */
    data class Refill(
        val remaining: Int,
        val canSplit: Boolean,
    ) : ChatEntry

    /** 오늘 배정 **3개 이상 + 미완료 있음** — 담기 대신 쪼개기만 제안(대상 선택 카드 + 입력바 비활성). */
    data object SplitOnly : ChatEntry

    /** 오늘 배정 **3개 이상 + 전부 완료** — 축하만 하고 대화를 열지 않는다(입력바 비활성). */
    data object AllDone : ChatEntry
}

/** 오늘 홈 스냅샷 → 진입 5분기 — `when`의 순서가 곧 정책이다. 경계값은 ChatEntryTest가 고정한다. */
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
 * 이 세션의 BD 픽 상한 = 3 − 오늘 배정 수(0..3). **0 = 오늘 자리가 없다**는 뜻이고, 그러면
 * [ChatContract.State.canStartPick]의 `1..0`이 빈 범위가 되어 저장 CTA가 처음부터 비활성이다 —
 * 정원이 찬 날 BD로 직행하는 경로(`startMode`)도 이 값 하나로 담기가 막힌다.
 */
internal fun HomeSnapshot.pickLimit(): Int = (BD_PICK_LIMIT - total).coerceIn(0, BD_PICK_LIMIT)
