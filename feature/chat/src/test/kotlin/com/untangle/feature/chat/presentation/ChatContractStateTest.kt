package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.savedTodo
import org.junit.Test

class ChatContractStateTest {

    private val done = ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT)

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
    fun `the entry chips sit under the greeting until the user speaks or picks one`() {
        assertThat(ChatContract.State(history = greetingHistory()).entryChips).isTrue()
        // 되돌리기 뒤의 새 대화 — 시스템 라인이 앞에 있어도 인사 아래 칩이 다시 뜬다.
        assertThat(
            ChatContract.State(history = listOf(ChatMessage.System(RESTART_NOTICE)) + greetingHistory()).entryChips,
        ).isTrue()
        assertThat(ChatContract.State(history = greetingHistory() + ChatMessage.User("이사 준비")).entryChips)
            .isFalse()
        // 칩을 고르면 인사가 안내 문구로 바뀐다.
        assertThat(ChatContract.State(history = listOf(ChatMessage.Ai(DUMP_INTRO_ID, DUMP_INTROS[0]))).entryChips)
            .isFalse()
        assertThat(ChatContract.State(history = onboardingGreetingHistory()).entryChips).isFalse()
    }

    @Test
    fun `the onboarding picks sit under the first question until the user sends something`() {
        val seeded = ChatContract.State(onboarding = true, history = onboardingGreetingHistory())
        assertThat(seeded.onboardingPicksVisible).isTrue()
        assertThat(seeded.copy(history = seeded.history + ChatMessage.User(splitRequestText(ONBOARDING_PICKS[0]))).onboardingPicksVisible)
            .isFalse()
        assertThat(seeded.copy(thinking = true).onboardingPicksVisible).isFalse()
        assertThat(ChatContract.State(history = greetingHistory()).onboardingPicksVisible).isFalse()
    }

    @Test
    fun `the split chip needs both the chip row and something to break down`() {
        val candidates = listOf(savedTodo("t1"))
        assertThat(ChatContract.State(history = greetingHistory(), pickTargets = candidates).splitChipVisible)
            .isTrue()
        // 오늘 활성이 0개면 고를 대상이 없다.
        assertThat(ChatContract.State(history = greetingHistory()).splitChipVisible).isFalse()
        // 칩 행 자체가 내려간 뒤엔 후보가 있어도 뜨지 않는다.
        assertThat(
            ChatContract.State(
                history = greetingHistory() + ChatMessage.User("이사 준비"),
                pickTargets = candidates,
            ).splitChipVisible,
        ).isFalse()
    }

    @Test
    fun `onboarding counts as finished once the completion line is on the transcript`() {
        assertThat(ChatContract.State(onboarding = true, history = onboardingGreetingHistory()).onboardingDone)
            .isFalse()
        assertThat(ChatContract.State(onboarding = true, history = onboardingGreetingHistory() + done).onboardingDone)
            .isTrue()
    }

    @Test
    fun `the way home opens on a finished onboarding and on a stuck one`() {
        assertThat(ChatContract.State().homeCtaVisible).isFalse()
        assertThat(ChatContract.State(onboarding = true).homeCtaVisible).isFalse()
        assertThat(ChatContract.State(onboarding = true, history = listOf(done)).homeCtaVisible).isTrue()
        assertThat(ChatContract.State(onboarding = true, onboardingStuck = true).homeCtaVisible).isTrue()
    }

    @Test
    fun `only a finished onboarding closes the input bar`() {
        assertThat(ChatContract.State().inputEnabled).isTrue()
        assertThat(ChatContract.State(onboarding = true).inputEnabled).isTrue()
        assertThat(ChatContract.State(onboarding = true, history = listOf(done)).inputEnabled).isFalse()
    }

    @Test
    fun `a stuck onboarding keeps the input open — retyping is the only recovery`() {
        val stuck = ChatContract.State(onboarding = true, onboardingStuck = true)
        assertThat(stuck.homeCtaVisible).isTrue()
        assertThat(stuck.inputEnabled).isTrue()
    }
}
