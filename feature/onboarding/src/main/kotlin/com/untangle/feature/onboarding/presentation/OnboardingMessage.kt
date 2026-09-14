package com.untangle.feature.onboarding.presentation

import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.domain.model.ChangeType
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.Task

internal sealed interface OnboardingMessage {

    /** [id]는 👍/신고 대상 키다 — 결과 버블은 턴마다 달라야 새 턴이 직전 턴의 표시를 물려받지 않는다. */
    data class Ai(val id: String, val text: UiText) : OnboardingMessage

    data class User(val text: String) : OnboardingMessage

    data object Typing : OnboardingMessage

    data object HomeCta : OnboardingMessage

    /** [sessionId]는 카드를 만든 턴의 서버 세션이다 — 그 뒤 세션이 바뀌어도 저장은 이 값을 쓴다. */
    data class DumpCard(
        val id: String,
        val items: List<Task>,
        val checked: Set<String>,
        val sessionId: String,
        val saved: Boolean = false,
    ) : OnboardingMessage

    /** [baseline] = 이미 할 일 목록에 있던 부모를 이 턴에 보낸 값 — 저장이 `sent`로 넘겨야 그 사이 고친 값이 이긴다. */
    data class SplitCard(
        val id: String,
        val parent: Task,
        val sessionId: String,
        val baseline: Task?,
        val saved: Boolean = false,
    ) : OnboardingMessage
}

internal const val DONE_ID = "onb_done"

/** 고르면 [splitRequestText] 턴으로 서버에 간다 — 화면 라벨이 곧 페이로드라 리소스가 아니다. */
internal val ONBOARDING_PICKS: List<String> = listOf("방 청소하기", "밀린 메일 답장하기", "여행 계획 세우기")

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun seedHistory(): List<OnboardingMessage> = listOf(
    OnboardingMessage.Ai("onb_greeting", uiText(R.string.onboarding_bubble_greeting)),
    OnboardingMessage.Ai("onb_ask", uiText(R.string.onboarding_bubble_ask)),
)

internal fun doneBubble(): OnboardingMessage.Ai = OnboardingMessage.Ai(DONE_ID, uiText(R.string.onboarding_bubble_done))

internal fun resultBubble(turnSeq: Int, turn: ChatTurn): OnboardingMessage.Ai = OnboardingMessage.Ai(
    id = "turn#$turnSeq",
    text = when (turn) {
        is ChatTurn.Chat -> UiText.Raw(turn.message)
        is ChatTurn.Tasks -> UiText.Raw(turn.message)
        is ChatTurn.Unknown -> uiText(R.string.onboarding_bubble_unknown_turn)
    },
)

/** CREATED만 싣는다 — EDITED는 턴 수신 때 이미 조용히 반영됐다. */
internal fun dumpCard(turn: ChatTurn.Tasks, turnSeq: Int, sessionId: String): OnboardingMessage.DumpCard? {
    val created = turn.tasks.filter { turn.changes[it.id] == ChangeType.CREATED }
    if (created.isEmpty()) return null
    return OnboardingMessage.DumpCard(
        id = "dump#$turnSeq",
        items = created.map { it.copy(subtasks = emptyList()) },
        checked = created.map { it.id }.toSet(),
        sessionId = sessionId,
    )
}

internal fun splitCard(turn: ChatTurn.Tasks, turnSeq: Int, sessionId: String, sent: List<Task>): OnboardingMessage.SplitCard? {
    val parent = turn.tasks.firstOrNull { it.subtasks.isNotEmpty() } ?: return null
    return OnboardingMessage.SplitCard(
        id = "split#$turnSeq",
        parent = parent,
        sessionId = sessionId,
        baseline = sent.find { it.id == parent.id }?.copy(subtasks = emptyList()),
    )
}

/**
 * 신고 본문 — 서버로 가는 페이로드라 접두 문구는 코드 상수다. 리소스 문구(시드·완주·업데이트 안내)는
 * AI 답변이 아니고 ViewModel이 풀 수 없어 싣지 않는다.
 */
internal fun serializeTranscript(messages: List<OnboardingMessage>, targetId: String): String =
    messages.mapNotNull { message ->
        when (message) {
            is OnboardingMessage.Ai -> (message.text as? UiText.Raw)?.let {
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${it.value}"
            }
            is OnboardingMessage.User -> "사용자: ${message.text}"
            OnboardingMessage.Typing, OnboardingMessage.HomeCta -> null
            is OnboardingMessage.DumpCard -> message.items.joinToString("\n") { "AI: - ${it.title}" }
            is OnboardingMessage.SplitCard ->
                (listOf("AI: ${message.parent.title}") + message.parent.subtasks.map { "- ${it.title}" })
                    .joinToString("\n")
        }
    }.joinToString("\n")
