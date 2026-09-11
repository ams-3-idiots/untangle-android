package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Tier 1 — pure functions in `presentation/ChatMessage.kt` (mock-free): 시드 히스토리, 인사 개인화,
 * 턴 스코프 id, live 마커만 붙이는 [activeSegment], 신고 본문 직렬화, 보관 대상 선별, 쪼개기 카드 교체.
 */
class ChatMessageTest {

    // ---- 시드 히스토리 -------------------------------------------------------------------------

    @Test
    fun `greetingHistory seeds only the greeting bubble`() {
        // 진입 칩은 메시지가 아니라 State를 읽는 대화 꼬리 item이다.
        assertThat(greetingHistory()).containsExactly(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
    }

    @Test
    fun `onboardingGreetingHistory seeds the greeting and the first question`() {
        assertThat(onboardingGreetingHistory()).containsExactly(
            ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
            ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT),
        ).inOrder()
    }

    // ---- greeting copy + render substitution ---------------------------------------------------

    @Test
    fun `greetingText personalizes the onboarding greeting and leaves the session greeting alone`() {
        assertThat(greetingText("beom")).isEqualTo("안녕하세요, beom님!\n만나서 반가워요!")
        assertThat(greetingText(null)).isEqualTo("안녕하세요!\n만나서 반가워요!")
        // blank = 미설정과 같은 취급, 그리고 온보딩 시드 상수와 일치한다.
        assertThat(greetingText("   ")).isEqualTo(greetingText(null))
        assertThat(greetingText(null)).isEqualTo(ONB_GREETING_TEXT)
        // 일반 세션 인사는 이름을 부르지 않는다(09/09 개정).
        assertThat(GREETING_TEXT).isEqualTo("안녕하세요!\n오늘 무엇을 함께 계획해볼까요?")
    }

    @Test
    fun `displayText substitutes the personalized greeting for the onboarding greeting bubble only`() {
        assertThat(GREETING_IDS).containsExactly(ONB_GREETING_ID)
        // 일반 세션 인사는 시드 카피 그대로 — 이름을 부르지 않는다.
        assertThat(ChatMessage.Ai(GREETING_ID, GREETING_TEXT).displayText("beom"))
            .isEqualTo(GREETING_TEXT)
        assertThat(ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT).displayText("beom"))
            .isEqualTo(greetingText("beom"))
        // 이름이 없으면 시드 카피 그대로.
        assertThat(ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT).displayText(null))
            .isEqualTo(ONB_GREETING_TEXT)
        // 인사가 아닌 버블은 절대 치환하지 않는다.
        assertThat(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT).displayText("beom")).isEqualTo(ONB_ASK_TEXT)
        assertThat(ChatMessage.Ai("turn#1", "AI 답변").displayText("beom")).isEqualTo("AI 답변")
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

    @Test
    fun `activeSegment is empty while the conversation just sits there`() {
        assertThat(activeSegment(ChatContract.State(history = greetingHistory()))).isEmpty()
    }

    @Test
    fun `activeSegment shows the typing indicator while a turn is in flight`() {
        assertThat(activeSegment(ChatContract.State(thinking = true)))
            .containsExactly(ChatMessage.Typing)
    }

    @Test
    fun `activeSegment opens the way home once onboarding is finished or stuck`() {
        val finished = ChatContract.State(onboarding = true, onboardingDone = true)
        val stuck = ChatContract.State(onboarding = true, onboardingStuck = true)

        assertThat(activeSegment(finished)).containsExactly(ChatMessage.HomeCta)
        assertThat(activeSegment(stuck)).containsExactly(ChatMessage.HomeCta)
    }

    @Test
    fun `the CTA is a live marker — it never lands in the stored history`() {
        // 히스토리에 얼려지면 옛 State를 읽어 다시 확장된다. State가 유일한 출처다.
        val state = ChatContract.State(history = greetingHistory(), onboardingDone = true, onboarding = true)
        assertThat(state.history).doesNotContain(ChatMessage.HomeCta)
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
    }

    // ---- serializeTranscript() -----------------------------------------------------------------

    @Test
    fun `serializeTranscript carries the card contents so a report shows what was seen`() {
        val messages = listOf(
            ChatMessage.System(RESTART_NOTICE),
            ChatMessage.Ai("turn#1", "정리했어요"),
            ChatMessage.DumpCard(
                id = "dump#1",
                items = listOf(CardTask("t1", "빨래"), CardTask("t2", "설거지")),
                checked = setOf("t1"),
            ),
            ChatMessage.SplitCard(
                id = "split#p1#1",
                parent = CardTask(id = "p1", title = "이사 준비"),
                subtasks = listOf(CardSubtask("s1", "박스 사기")),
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
            ChatMessage.Ai("a", "안녕하세요"),
            ChatMessage.User("도와주세요"),
            ChatMessage.Typing,
            ChatMessage.Ai("b", "이렇게 정리했어요"),
            ChatMessage.HomeCta,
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
        val messages = listOf(ChatMessage.Ai("a", "안녕하세요"), ChatMessage.User("네"))
        assertThat(serializeTranscript(messages, targetId = null))
            .isEqualTo("AI: 안녕하세요\n사용자: 네")
    }

    // ---- @Serializable round-trip ---------------------------------------------------------------

    @Test
    fun `ChatMessage subtypes survive a kotlinx JSON round-trip (closed polymorphism)`() {
        val samples: List<ChatMessage> = listOf(
            ChatMessage.Ai(resultId(TURN_RESULT_BASE, 2), "정리 완료"),
            ChatMessage.User("사용자 입력"),
            ChatMessage.Typing,
            ChatMessage.HomeCta,
            ChatMessage.System(RESTART_NOTICE),
            ChatMessage.DumpCard(
                id = "dump#1",
                items = listOf(CardTask("t1", "빨래", estimatedMinutes = 15)),
                checked = setOf("t1"),
                saved = true,
            ),
            ChatMessage.SplitCard(
                id = "split#p1#1",
                parent = CardTask("p1", "이사 준비"),
                subtasks = listOf(CardSubtask("s1", "박스 사기", isDone = true)),
            ),
        )
        for (original in samples) {
            val encoded = Json.encodeToString(ChatMessage.serializer(), original)
            val decoded = Json.decodeFromString(ChatMessage.serializer(), encoded)
            assertThat(decoded).isEqualTo(original)
        }
    }

    // ---- toRecordMessages() ----------------------------------------------------------------------

    @Test
    fun `the record keeps user turns, turn answers and the entry-chip intros only`() {
        val record = listOf(
            ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
            ChatMessage.Ai(DUMP_INTRO_ID, DUMP_INTROS[0]),
            ChatMessage.User("리포트 써야 해"),
            ChatMessage.Ai(resultId(TURN_RESULT_BASE, 1), "정리해봤어요"),
            ChatMessage.Ai(SPLIT_INTRO_ID, SPLIT_INTRO_TEXT),
            ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT),
            ChatMessage.HomeCta,
        ).toRecordMessages()

        assertThat(record.map { it.id }).containsExactly(
            DUMP_INTRO_ID,
            "",
            resultId(TURN_RESULT_BASE, 1),
            SPLIT_INTRO_ID,
        ).inOrder()
    }

    // ---- withSplitCard() -------------------------------------------------------------------------

    @Test
    fun `a saved card is never swapped out, even the one the regenerate button pressed`() {
        val saved = ChatMessage.SplitCard(
            id = "split#p1#1",
            parent = CardTask("p1", "이사 준비"),
            subtasks = listOf(CardSubtask("s1", "박스 사기")),
            saved = true,
        )
        val turn = ChatTurn.Tasks(
            outcome = TurnOutcome.SPLIT,
            message = "쪼갰어요",
            options = emptyList(),
            tasks = listOf(Task("p1", "이사 준비", subtasks = listOf(Subtask("s2", "짐 싸기")))),
            changes = emptyMap(),
        )

        // 누른 카드이자 같은 부모의 카드 — 두 교체 규칙 어느 쪽으로도 저장된 카드는 대상이 아니다.
        val history = listOf(saved).withSplitCard(turn, turnSeq = 2, regenerateCardId = saved.id)

        assertThat(history).hasSize(2)
        assertThat(history.first()).isEqualTo(saved)
        assertThat((history.last() as ChatMessage.SplitCard).regenerated).isFalse()
    }
}
