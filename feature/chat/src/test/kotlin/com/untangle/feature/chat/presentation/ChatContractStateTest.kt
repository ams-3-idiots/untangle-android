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
    fun `isChecked in BrainDump reads the checked set, nothing else`() {
        // 실제 화면은 전부 체크된 채로 시작하지만(시드는 AiCardsRevealed) 이 파생값은 세트만 본다.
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
    fun `canStartPick only requires at least one checked card`() {
        assertThat(bdState(emptySet()).canStartPick).isFalse() // 빈 저장은 막는다
        assertThat(bdState(setOf("c0")).canStartPick).isTrue()
        // 상한이 없다 — 결과로 온 카드를 전부 담아도 저장 CTA는 살아 있다.
        assertThat(bdState(setOf("c0", "c1", "c2", "c3", "c4")).canStartPick).isTrue()
    }

    private fun bdState(checked: Set<String>) = ChatContract.State(
        mode = ChatMode.BrainDump,
        resultCards = listOf(card("c0"), card("c1"), card("c2"), card("c3"), card("c4")),
        checkedCardIds = checked,
    )

    // ---- inputEnabled ---------------------------------------------------------------------------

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
    fun `inputEnabled stays true on a finished day`() {
        // 오늘 할 일을 다 끝냈다는 것이 대화를 닫을 이유는 아니다 — 더 하고 싶으면 그대로 적는다.
        assertThat(ChatContract.State(entry = ChatEntry.AllDone).inputEnabled).isTrue()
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
