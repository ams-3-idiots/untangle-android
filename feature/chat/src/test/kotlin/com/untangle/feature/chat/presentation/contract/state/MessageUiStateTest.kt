package com.untangle.feature.chat.presentation.contract.state

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.GREETING_ID
import com.untangle.feature.chat.presentation.GREETING_TEXT
import com.untangle.feature.chat.presentation.ONB_ASK_ID
import com.untangle.feature.chat.presentation.ONB_ASK_TEXT
import com.untangle.feature.chat.presentation.ONB_DONE_ID
import com.untangle.feature.chat.presentation.ONB_DONE_TEXT
import com.untangle.feature.chat.presentation.ONB_GREETING_ID
import com.untangle.feature.chat.presentation.ONB_GREETING_TEXT
import com.untangle.feature.chat.presentation.RESTART_NOTICE
import com.untangle.feature.chat.presentation.activeSegment
import com.untangle.feature.chat.presentation.greetingHistory
import com.untangle.feature.chat.presentation.onboardingGreetingHistory
import org.junit.Test

/**
 * Tier 1 — pure functions in `presentation/contract/state/MessageUiState.kt` (mock-free): 시드, 턴 스코프 id,
 * live 마커만 붙이는 [activeSegment], 신고 본문 직렬화, 저장 행 형식, 쪼개기 카드 교체.
 */
class MessageUiStateTest {

    // ---- 시드 -----------------------------------------------------------------------------------

    @Test
    fun `greetingHistory seeds only the greeting bubble`() {
        // 진입 칩은 메시지가 아니라 State를 읽는 대화 꼬리 item이다.
        assertThat(greetingHistory()).containsExactly(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
    }

    @Test
    fun `onboardingGreetingHistory seeds the greeting and the first question`() {
        assertThat(onboardingGreetingHistory()).containsExactly(
            MessageUiState.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
            MessageUiState.Ai(ONB_ASK_ID, ONB_ASK_TEXT),
        ).inOrder()
    }

    // ---- resultId() ----------------------------------------------------------------------------

    @Test
    fun `resultId scopes a base id to the turn sequence and is deterministic`() {
        assertThat(resultId(TURN_RESULT_BASE, 0)).isEqualTo("turn#0")
        // 같은 입력 → 같은 출력(순수·결정적: 렌더마다 재계산해도 id가 흔들리면 안 된다).
        assertThat(resultId(TURN_RESULT_BASE, 3)).isEqualTo(resultId(TURN_RESULT_BASE, 3))
        // 턴이 다르면 id가 다르다 — 새 턴이 직전 턴의 👍를 물려받지 않는 근거.
        assertThat(resultId(TURN_RESULT_BASE, 3)).isNotEqualTo(resultId(TURN_RESULT_BASE, 4))
    }

    // ---- activeSegment() -----------------------------------------------------------------------

    private val done = MessageUiState.Ai(ONB_DONE_ID, ONB_DONE_TEXT)

    @Test
    fun `activeSegment is empty while the conversation just sits there`() {
        assertThat(activeSegment(ChatContract.State(history = greetingHistory()))).isEmpty()
    }

    @Test
    fun `activeSegment shows the typing indicator while a turn is in flight`() {
        assertThat(activeSegment(ChatContract.State(thinking = true)))
            .containsExactly(MessageUiState.Typing)
    }

    @Test
    fun `activeSegment opens the way home once onboarding is finished or stuck`() {
        val finished = ChatContract.State(onboarding = true, history = listOf(done))
        val stuck = ChatContract.State(onboarding = true, onboardingStuck = true)

        assertThat(activeSegment(finished)).containsExactly(MessageUiState.HomeCta)
        assertThat(activeSegment(stuck)).containsExactly(MessageUiState.HomeCta)
    }

    @Test
    fun `the CTA is a live marker — it never lands in the stored transcript`() {
        // 저장되면 옛 State를 읽어 다시 확장된다. State가 유일한 출처다.
        val state = ChatContract.State(onboarding = true, history = onboardingGreetingHistory() + done)
        assertThat(state.history).doesNotContain(MessageUiState.HomeCta)
        assertThat(state.messages.last()).isEqualTo(MessageUiState.HomeCta)
    }

    // ---- serializeTranscript() -----------------------------------------------------------------

    @Test
    fun `serializeTranscript carries the card contents so a report shows what was seen`() {
        val messages = listOf(
            MessageUiState.System(RESTART_NOTICE),
            MessageUiState.Ai("turn#1", "정리했어요"),
            MessageUiState.DumpCard(
                id = "dump#1",
                items = listOf(TaskUiState("t1", "빨래"), TaskUiState("t2", "설거지")),
                checked = setOf("t1"),
            ),
            MessageUiState.SplitCard(
                id = "split#p1#1",
                parent = TaskUiState(id = "p1", title = "이사 준비"),
                subtasks = listOf(SubtaskUiState("s1", "박스 사기")),
            ),
        )

        assertThat(serializeTranscript(messages, targetId = "turn#1")).isEqualTo(
            """
            안내: $RESTART_NOTICE
            [신고 대상] AI: 정리했어요
            AI: - 빨래
            AI: - 설거지
            AI: 이사 준비
            - 박스 사기
            """.trimIndent(),
        )
    }

    @Test
    fun `serializeTranscript renders one line per text turn and flags the reported AI line`() {
        val messages = listOf(
            MessageUiState.Ai("a", "안녕하세요"),
            MessageUiState.User("도와주세요"),
            MessageUiState.Typing,
            MessageUiState.Ai("b", "이렇게 정리했어요"),
            MessageUiState.HomeCta,
        )
        val text = serializeTranscript(messages, targetId = "b")
        assertThat(text).isEqualTo(
            "AI: 안녕하세요\n" +
                "사용자: 도와주세요\n" +
                "[신고 대상] AI: 이렇게 정리했어요",
        )
    }

    @Test
    fun `serializeTranscript adds no report prefix when targetId is null`() {
        val messages = listOf(MessageUiState.Ai("a", "안녕하세요"), MessageUiState.User("네"))
        assertThat(serializeTranscript(messages, targetId = null))
            .isEqualTo("AI: 안녕하세요\n사용자: 네")
    }

    // ---- 저장 행 -------------------------------------------------------------------------------

    private fun row(payload: String) = StoredRow(seq = 0, messageId = "", payload = payload)

    @Test
    fun `every kind survives the stored-row round trip`() {
        val samples: List<MessageUiState> = listOf(
            MessageUiState.Ai(resultId(TURN_RESULT_BASE, 2), "정리 완료"),
            MessageUiState.User("사용자 입력"),
            MessageUiState.Typing,
            MessageUiState.HomeCta,
            MessageUiState.System(RESTART_NOTICE),
            MessageUiState.DumpCard(
                id = "dump#1",
                items = listOf(TaskUiState("t1", "빨래", estimatedMinutes = 15)),
                checked = setOf("t1"),
                saved = true,
                sessionId = "sess-1",
            ),
            MessageUiState.SplitCard(
                id = "split#p1#1",
                parent = TaskUiState("p1", "이사 준비"),
                subtasks = listOf(SubtaskUiState("s1", "박스 사기", isDone = true)),
                sessionId = "sess-1",
                baseline = TaskUiState("p1", "이사 준비", estimatedMinutes = 30),
            ),
        )
        for (original in samples) {
            val stored = original.toStored()
            assertThat(StoredRow(0, stored.messageId, stored.payload).toUiState()).isEqualTo(original)
        }
    }

    @Test
    fun `the stored kind names are a storage contract, not class names`() {
        assertThat(MessageUiState.User("네").toStored().payload).isEqualTo("{\"type\":\"user\",\"text\":\"네\"}")
        listOf(
            MessageUiState.Ai("a", "t") to "ai",
            MessageUiState.User("t") to "user",
            MessageUiState.Typing to "typing",
            MessageUiState.HomeCta to "home_cta",
            MessageUiState.DumpCard("d", emptyList(), emptySet()) to "dump_card",
            MessageUiState.SplitCard("s", TaskUiState("p", "t"), emptyList()) to "split_card",
            MessageUiState.System("t") to "system",
        ).forEach { (message, name) ->
            assertThat(message.toStored().payload).startsWith("{\"type\":\"$name\"")
        }
    }

    @Test
    fun `stored rows are edited by message id — user and system lines carry none`() {
        assertThat(MessageUiState.Ai("turn#1", "t").toStored().messageId).isEqualTo("turn#1")
        assertThat(MessageUiState.DumpCard("dump#1", emptyList(), emptySet()).toStored().messageId)
            .isEqualTo("dump#1")
        assertThat(MessageUiState.SplitCard("split#p#1", TaskUiState("p", "t"), emptyList()).toStored().messageId)
            .isEqualTo("split#p#1")
        assertThat(MessageUiState.User("t").toStored().messageId).isEmpty()
        assertThat(MessageUiState.System("t").toStored().messageId).isEmpty()
    }

    @Test
    fun `a row from another app version reads with unknown keys dropped and missing fields defaulted`() {
        assertThat(row("""{"type":"ai","id":"a","text":"t","mood":"happy"}""").toUiState())
            .isEqualTo(MessageUiState.Ai("a", "t"))
        assertThat(
            row("""{"type":"dump_card","id":"d","items":[{"id":"t1","title":"빨래"}],"checked":["t1"]}""")
                .toUiState(),
        ).isEqualTo(
            MessageUiState.DumpCard("d", listOf(TaskUiState("t1", "빨래")), setOf("t1"), saved = false, sessionId = null),
        )
    }

    @Test
    fun `a row that cannot be read is skipped instead of failing`() {
        assertThat(row("{broken").toUiState()).isNull()
        assertThat(row("""{"type":"poll","question":"?"}""").toUiState()).isNull()
        assertThat(row("""{"type":"ai","text":"id가 없다"}""").toUiState()).isNull()
    }

    // ---- splitCard() ---------------------------------------------------------------------------

    private val splitTurn = ChatTurn.Tasks(
        outcome = TurnOutcome.SPLIT,
        message = "쪼갰어요",
        options = emptyList(),
        tasks = listOf(Task("p1", "이사 준비", subtasks = listOf(Subtask("s2", "짐 싸기")))),
        changes = emptyMap(),
    )

    @Test
    fun `a saved card is never swapped out, even the one the regenerate button pressed`() {
        val saved = MessageUiState.SplitCard(
            id = "split#p1#1",
            parent = TaskUiState("p1", "이사 준비"),
            subtasks = listOf(SubtaskUiState("s1", "박스 사기")),
            saved = true,
        )

        // 누른 카드이자 같은 부모의 카드 — 두 교체 규칙 어느 쪽으로도 저장된 카드는 대상이 아니다.
        val (replacedId, card) = listOf(saved).splitCard(
            splitTurn,
            turnSeq = 2,
            regenerateCardId = saved.id,
            sessionId = "sess-1",
            sent = emptyList(),
        )!!

        assertThat(replacedId).isNull()
        assertThat(card.regenerated).isFalse()
    }

    @Test
    fun `a split of a task that was sent keeps the sent value, without steps, as its baseline`() {
        val sent = Task("p1", "이사 준비", estimatedMinutes = 30, subtasks = listOf(Subtask("s0", "견적 받기")))

        val (_, card) = emptyList<MessageUiState>().splitCard(splitTurn, 1, null, "sess-1", listOf(sent))!!

        assertThat(card.baseline).isEqualTo(TaskUiState("p1", "이사 준비", estimatedMinutes = 30))
        assertThat(card.sessionId).isEqualTo("sess-1")
        // 보낸 스냅샷에 없던 부모는 새 초안이라 기준선이 없다.
        assertThat(emptyList<MessageUiState>().splitCard(splitTurn, 1, null, "sess-1", emptyList())!!.second.baseline)
            .isNull()
    }
}
