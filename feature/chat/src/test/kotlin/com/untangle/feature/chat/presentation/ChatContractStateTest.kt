package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.card
import com.untangle.feature.chat.draft
import com.untangle.feature.chat.savedTodo
import org.junit.Test

/**
 * Tier 1 — the derived read-only properties on `ChatContract.State` (mock-free): the visible
 * transcript composition, per-card commit accounting, and the draft/title fallback resolution.
 */
class ChatContractStateTest {

    @Test
    fun `messages is history followed by the current mode's active segment`() {
        val history = greetingHistory()
        val state = ChatContract.State(
            history = history,
            mode = ChatMode.QuickAdd,
            userText = "치과 예약",
            assistantText = "정리했어요",
            resultCards = listOf(card("ad0")),
        )
        assertThat(state.messages).isEqualTo(history + activeSegment(state))
        // Sanity: history is at the front, active segment appended.
        assertThat(state.messages.take(history.size)).isEqualTo(history)
    }

    @Test
    fun `messages equals just the history when idle (empty active segment)`() {
        val history = greetingHistory()
        val state = ChatContract.State(history = history, mode = ChatMode.None)
        assertThat(state.messages).isEqualTo(history)
    }

    @Test
    fun `visibleCards mirrors resultCards`() {
        val cards = listOf(card("c0"), card("c1"))
        assertThat(ChatContract.State(resultCards = cards).visibleCards).isEqualTo(cards)
    }

    @Test
    fun `isChecked in BrainDump is false by default and true only for a checked id`() {
        // #131: BD picks are opt-in (default unchecked).
        val state = ChatContract.State(mode = ChatMode.BrainDump, checkedCardIds = setOf("c1"))
        assertThat(state.isChecked("c0")).isFalse()
        assertThat(state.isChecked("c1")).isTrue()
    }

    @Test
    fun `isChecked is always true outside BrainDump regardless of checkedCardIds`() {
        // 핵심 회귀 방지 (#131): onCommit의 isChecked 필터가 QuickAdd/Split/WhatNow 카드를 떨구면 안 된다.
        for (mode in listOf(ChatMode.QuickAdd, ChatMode.Split, ChatMode.WhatNow, ChatMode.None)) {
            val state = ChatContract.State(mode = mode, checkedCardIds = emptySet())
            assertThat(state.isChecked("any")).isTrue()
        }
    }

    @Test
    fun `commitCount counts only the checked visible cards in BrainDump`() {
        val state = ChatContract.State(
            mode = ChatMode.BrainDump,
            resultCards = listOf(card("c0"), card("c1"), card("c2")),
            checkedCardIds = setOf("c0", "c2"),
        )
        assertThat(state.commitCount).isEqualTo(2)
    }

    @Test
    fun `commitCount is the full card count outside BrainDump (no checkboxes)`() {
        val state = ChatContract.State(
            mode = ChatMode.Split,
            resultCards = listOf(card("c0"), card("c1")),
        )
        assertThat(state.commitCount).isEqualTo(2)
    }

    @Test
    fun `canStartPick is true only between one and the pick limit`() {
        assertThat(bdState(emptySet()).canStartPick).isFalse() // 0 → disabled
        assertThat(bdState(setOf("c0")).canStartPick).isTrue() // 1
        assertThat(bdState(setOf("c0", "c1", "c2")).canStartPick).isTrue() // BD_PICK_LIMIT(3)
        // 4+ is unreachable through the reducer cap but the property itself stays defensive.
        assertThat(bdState(setOf("c0", "c1", "c2", "c3")).canStartPick).isFalse()
    }

    @Test
    fun `canStartPick follows the session's own pick limit, not the constant`() {
        // #148 — 오늘 이미 1개를 정해 뒀다면 이번 세션 상한은 2다. 상수(3)에 고정돼 있으면 정원을
        // 넘겨 저장할 수 있게 된다.
        val limited = { checked: Set<String> -> bdState(checked).copy(pickLimit = 2) }
        assertThat(limited(setOf("c0", "c1")).canStartPick).isTrue()
        assertThat(limited(setOf("c0", "c1", "c2")).canStartPick).isFalse()
    }

    @Test
    fun `canStartPick is false at a zero pick limit no matter how many cards are checked`() {
        // #192 — 정원이 찬 날의 상한은 0이고, `1..0`은 빈 범위라 저장 CTA가 처음부터 비활성이다.
        val full = { checked: Set<String> -> bdState(checked).copy(pickLimit = 0) }
        assertThat(full(emptySet()).canStartPick).isFalse()
        assertThat(full(setOf("c0")).canStartPick).isFalse()
        assertThat(full(setOf("c0", "c1", "c2")).canStartPick).isFalse()
    }

    private fun bdState(checked: Set<String>) = ChatContract.State(
        mode = ChatMode.BrainDump,
        resultCards = listOf(card("c0"), card("c1"), card("c2"), card("c3"), card("c4")),
        checkedCardIds = checked,
    )

    // ---- inputEnabled (#148) --------------------------------------------------------------------

    @Test
    fun `inputEnabled is true in every ordinary conversation state`() {
        assertThat(ChatContract.State().inputEnabled).isTrue() // idle
        assertThat(ChatContract.State(mode = ChatMode.BrainDump).inputEnabled).isTrue()
        // Split write-first: 후보가 없으니 직접 적어야 한다 → 입력이 열려 있어야 한다.
        assertThat(
            ChatContract.State(mode = ChatMode.Split, splitTarget = null).inputEnabled,
        ).isTrue()
        // 대상이 정해진 뒤(질문 답변·더 쪼개기)에는 후보가 남아 있어도 다시 열린다.
        assertThat(
            ChatContract.State(
                mode = ChatMode.Split,
                splitTarget = "이사 준비",
                pickTargets = listOf(savedTodo("t1")),
            ).inputEnabled,
        ).isTrue()
    }

    @Test
    fun `inputEnabled is false while the user must pick a split target from the card`() {
        val state = ChatContract.State(
            mode = ChatMode.Split,
            splitTarget = null,
            pickTargets = listOf(savedTodo("t1")),
        )
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `inputEnabled is false once today is finished`() {
        assertThat(ChatContract.State(entry = ChatEntry.AllDone).inputEnabled).isFalse()
    }

    @Test
    fun `effectiveDraft returns the user's draft when one exists for the card`() {
        val theCard = card("c0", title = "AI 제목", memo = "AI 메모", importance = Importance.LOW, estimateMinutes = 10)
        val userDraft = draft(title = "내가 고친 제목", memo = "내 메모", importance = Importance.HIGH, minutes = 45)
        val state = ChatContract.State(
            resultCards = listOf(theCard),
            cardDrafts = mapOf("c0" to userDraft),
        )
        assertThat(state.effectiveDraft(theCard)).isEqualTo(userDraft)
        assertThat(state.effectiveTitle(theCard)).isEqualTo("내가 고친 제목")
    }

    @Test
    fun `effectiveDraft falls back to the AI card values when there is no draft`() {
        val theCard = card("c0", title = "AI 제목", memo = "AI 메모", importance = Importance.HIGH, estimateMinutes = 30)
        val state = ChatContract.State(resultCards = listOf(theCard))
        assertThat(state.effectiveDraft(theCard)).isEqualTo(
            CardDraft(title = "AI 제목", memo = "AI 메모", importance = Importance.HIGH, minutes = 30),
        )
        assertThat(state.effectiveTitle(theCard)).isEqualTo("AI 제목")
    }

    @Test
    fun `effectiveDraft maps a null AI memo to an empty string in the fallback`() {
        val theCard = card("c0", title = "제목만", memo = null, importance = Importance.MEDIUM, estimateMinutes = null)
        val fallback = ChatContract.State(resultCards = listOf(theCard)).effectiveDraft(theCard)
        assertThat(fallback.memo).isEqualTo("")
        assertThat(fallback.minutes).isNull()
    }
}
