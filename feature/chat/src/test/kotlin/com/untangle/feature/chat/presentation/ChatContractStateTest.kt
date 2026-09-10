package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.savedTodo
import org.junit.Test

class ChatContractStateTest {

    @Test
    fun `messages is the history followed by the live markers`() {
        val history = greetingHistory()
        val state = ChatContract.State(history = history, thinking = true)

        assertThat(state.messages).isEqualTo(history + activeSegment(state))
        assertThat(state.messages.take(history.size)).isEqualTo(history)
    }

    @Test
    fun `messages equals just the history while nothing is in flight`() {
        val history = greetingHistory()
        assertThat(ChatContract.State(history = history).messages).isEqualTo(history)
    }

    @Test
    fun `undoVisible waits for something of the user's to undo`() {
        assertThat(ChatContract.State(history = greetingHistory()).undoVisible).isFalse()
        assertThat(
            ChatContract.State(history = greetingHistory() + ChatMessage.User("이사 준비")).undoVisible,
        ).isTrue()
    }

    @Test
    fun `the split chip needs both the chip row and something to break down`() {
        val candidates = listOf(savedTodo("t1"))
        assertThat(ChatContract.State(entryChips = true, pickTargets = candidates).splitChipVisible)
            .isTrue()
        // 오늘 활성이 0개면 고를 대상이 없다.
        assertThat(ChatContract.State(entryChips = true).splitChipVisible).isFalse()
        // 칩 행 자체가 내려간 뒤엔 후보가 있어도 뜨지 않는다.
        assertThat(ChatContract.State(entryChips = false, pickTargets = candidates).splitChipVisible)
            .isFalse()
    }

    @Test
    fun `the way home opens on a finished onboarding and on a stuck one`() {
        assertThat(ChatContract.State().homeCtaVisible).isFalse()
        assertThat(ChatContract.State(onboarding = true).homeCtaVisible).isFalse()
        assertThat(ChatContract.State(onboarding = true, onboardingDone = true).homeCtaVisible).isTrue()
        assertThat(ChatContract.State(onboarding = true, onboardingStuck = true).homeCtaVisible).isTrue()
    }

    @Test
    fun `only a finished onboarding closes the input bar`() {
        assertThat(ChatContract.State().inputEnabled).isTrue()
        assertThat(ChatContract.State(onboarding = true).inputEnabled).isTrue()
        assertThat(ChatContract.State(onboarding = true, onboardingDone = true).inputEnabled).isFalse()
    }

    @Test
    fun `a stuck onboarding keeps the input open — retyping is the only recovery`() {
        val stuck = ChatContract.State(onboarding = true, onboardingStuck = true)
        assertThat(stuck.homeCtaVisible).isTrue()
        assertThat(stuck.inputEnabled).isTrue()
    }
}
