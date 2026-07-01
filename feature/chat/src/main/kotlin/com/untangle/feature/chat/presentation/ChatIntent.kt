package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * User inputs for the chat screen (DESIGN-SPEC §3). All flows are mock scripts, so
 * intents just reduce state ([currentFlow]/[ChatState.splitAnswered]) or ask the host
 * to dismiss the overlay. Stays `internal` (vertical slice).
 */
internal sealed interface ChatIntent : BaseContract.Intent {

    /** Task picker (or specify's "쪼개기" button): switch to a scripted flow. */
    data class PickTask(val flow: ChatFlow) : ChatIntent

    /** Input-bar send (mock): from the picker this starts a brain dump; otherwise inert. */
    data class Send(val text: String) : ChatIntent

    /** Split flow: user picked "가장 막히는 부분" → reveal the first-step card. */
    data class SplitAnswer(val answer: String) : ChatIntent

    /** Split flow: "첫 단계만 시작" → apply (mock) and dismiss the overlay. */
    data object ApplySplit : ChatIntent

    /** Any flow's primary/save button (오늘에 올리기 · 정리함에 저장 · 이대로 적용) → dismiss. */
    data object Apply : ChatIntent

    /** Split "더 가볍게": re-open the answer chips (clear the chosen answer). */
    data object Soften : ChatIntent

    /** Header reset (or a flow's "수정"): return to the intro/task picker. */
    data object Reset : ChatIntent

    /** Header back: dismiss the overlay. */
    data object Close : ChatIntent
}
