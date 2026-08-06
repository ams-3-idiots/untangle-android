package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.HomeSnapshot

internal sealed interface ChatEntry {

    /** 진입 정책 미개입 — 온보딩·컨텍스트 진입·BD 직행은 각자 진입 계약이 있어 판정이 얹히면 안 된다. */
    data object Standard : ChatEntry

    data object FreshStart : ChatEntry

    data object Ongoing : ChatEntry

    data object AllDone : ChatEntry
}

internal fun HomeSnapshot.toChatEntry(): ChatEntry = when {
    total == 0 -> ChatEntry.FreshStart
    activeTasks.isEmpty() -> ChatEntry.AllDone
    else -> ChatEntry.Ongoing
}
