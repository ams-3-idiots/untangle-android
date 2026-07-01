package com.untangle.feature.chat.presentation

/**
 * The four scripted co-planning flows plus the idle [None] state (task picker shown).
 * Each flow renders a fixed sequence of messages/widgets — there is no real AI; the
 * content is a mock script (DESIGN-SPEC §3). Feature-local, `internal`.
 */
internal enum class ChatFlow { None, Brain, Specify, Split, Organize }

/**
 * One item in the chat transcript. The list is **derived** from [ChatContract.State] (see
 * [chatScript]); the screen renders each item with a matching composable. Rich flow
 * widgets ([BrainResult]/[SpecifySummary]/[Split]/[OrganizeSuggestion]) are markers
 * the screen expands into cards. Feature-local, `internal`.
 */
internal sealed interface ChatMessage {

    /** AI co-planner bubble (avatar row + white bubble). */
    data class Ai(val text: String) : ChatMessage

    /** User bubble (right-aligned, sage). */
    data class User(val text: String) : ChatMessage

    /** Task-picker chips shown while [ChatFlow.None] (브레인덤프 / 쪼개기 / 생각 정리). */
    data object Picker : ChatMessage

    /** Inert lavender answer chips (specify flow options — mock, no state change). */
    data class LavenderChips(val options: List<String>) : ChatMessage

    /** Brain-dump result: 3-part 걱정/생각/할 일 card + apply buttons. */
    data object BrainResult : ChatMessage

    /** Specify one-line summary card + apply/edit/split buttons. */
    data object SpecifySummary : ChatMessage

    /**
     * Split flow. Before [answered]: 3 sage answer chips. After: the chosen [answer]
     * bubble + "지금 첫 단계" emphasis card + follow-up steps + start/soften buttons.
     */
    data class Split(val answered: Boolean, val answer: String?) : ChatMessage

    /** Organize flow: priority-reassignment suggestion tiles + apply/save/edit buttons. */
    data object OrganizeSuggestion : ChatMessage
}

/** Default conversation context — matches the design mock's P1 todo. */
internal const val DEFAULT_CONTEXT: String = "포트폴리오 사이트 리뉴얼하기"

/** Mock brain-dump used when the user hasn't typed their own into the input bar. */
internal const val DEFAULT_DUMP: String =
    "해야 할 게 너무 많아서 머리가 터질 것 같아요. 포트폴리오도 고쳐야 하고, 이력서도, 자소서도… 뭐부터 해야 할지 모르겠어요."

/** Split-flow answer options (sage chips). */
internal val SPLIT_ANSWERS: List<String> = listOf("어디서 시작할지 모르겠어요", "시간이 없어요", "완벽하게 하려다 멈춰요")

/**
 * Pure reducer: builds the scripted transcript for the current [state]. Deterministic
 * (same state -> same list), so the derived `ChatContract.State.messages` recomputes safely on
 * every render. All copy is mock (DESIGN-SPEC §3).
 */
internal fun chatScript(state: ChatContract.State): List<ChatMessage> = buildList {
    add(ChatMessage.Ai("무엇을 같이 해볼까요? 머릿속이 복잡하면 그냥 다 쏟아내도 돼요 😊"))

    when (state.currentFlow) {
        ChatFlow.None -> {
            add(ChatMessage.Picker)
        }

        ChatFlow.Brain -> {
            add(ChatMessage.User(state.userDump ?: DEFAULT_DUMP))
            add(ChatMessage.Ai("쏟아내줘서 고마워요. 제가 걱정 · 생각 · 할 일로 나눠볼게요 🤍"))
            add(ChatMessage.BrainResult)
        }

        ChatFlow.Specify -> {
            add(ChatMessage.User("${state.context} — 근데 뭘 어떻게 해야 할지 막막해요."))
            add(ChatMessage.Ai("좋아요, 두 가지만 여쭤볼게요. 먼저, 언제까지 끝내고 싶으세요?"))
            add(ChatMessage.LavenderChips(listOf("이번 주말까지", "다음 주", "아직 몰라요")))
            add(ChatMessage.Ai("가장 먼저 보여주고 싶은 건 무엇인가요?"))
            add(ChatMessage.LavenderChips(listOf("프로젝트 3개", "소개 페이지", "연락처")))
            add(ChatMessage.SpecifySummary)
        }

        ChatFlow.Split -> {
            add(ChatMessage.User("${state.context} — 여기서 자꾸 멈춰요."))
            add(ChatMessage.Ai("어떤 부분이 가장 막히세요? 편하게 골라도 괜찮아요."))
            add(ChatMessage.Split(answered = state.splitAnswered, answer = state.splitAnswer))
        }

        ChatFlow.Organize -> {
            add(ChatMessage.User("할 일이 뒤죽박죽이라 뭐부터 볼지 모르겠어요."))
            add(ChatMessage.Ai("제가 우선순위를 다시 배치해볼게요. 이렇게 옮기면 어떨까요?"))
            add(ChatMessage.OrganizeSuggestion)
        }
    }
}
