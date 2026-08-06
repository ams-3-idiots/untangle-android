package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.HomeSnapshot

/**
 * 챗을 열었을 때(그리고 저장/스킵으로 한 단계가 끝났을 때) **어떤 대화로 시작할지**의 진입 분기.
 * "무엇을 할지 고르라"는 질문 자체가 ADHD 사용자에게 또 하나의 결정이라, 4모드 칩 picker 대신
 * 오늘 배정된 할 일([HomeSnapshot])의 상태로 플로우를 자동으로 연다. 판정은 순수 함수
 * [toChatEntry] 하나로 끝난다(경계값은 ChatEntryTest가 고정).
 */
internal sealed interface ChatEntry {

    /**
     * 진입 정책 미개입 경로 — 온보딩·컨텍스트 진입(`itemId`)·BD 직행(`startMode`)은 각자 진입
     * 계약이 있어 개수 판정이 그 위에 대화를 얹으면 안 된다.
     */
    data object Standard : ChatEntry

    /** 오늘 배정 **0개** — 인사 후 곧바로 생각 쏟아내기를 시작한다. */
    data object FreshStart : ChatEntry

    /**
     * 오늘 할 일이 있고 **미완료가 남았다** — 더 담을지 쪼갤지를 2칩으로 묻는다. 남은 할 일 제목은
     * 안내에 담지 않는다(방금 홈에서 보고 온 목록을 다시 읊지 않는다).
     */
    data object Ongoing : ChatEntry

    /** 오늘 정한 일을 **전부 끝냈다** — 축하하되 대화는 열어 둔다(더 하고 싶으면 그대로 적는다). */
    data object AllDone : ChatEntry
}

/** 오늘 홈 스냅샷 → 진입 3분기 — `when`의 순서가 곧 정책이다. 경계값은 ChatEntryTest가 고정한다. */
internal fun HomeSnapshot.toChatEntry(): ChatEntry = when {
    total == 0 -> ChatEntry.FreshStart
    activeTasks.isEmpty() -> ChatEntry.AllDone
    else -> ChatEntry.Ongoing
}
