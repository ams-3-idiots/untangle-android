package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import org.junit.Test

/**
 * Tier 1 — pure functions in `presentation/ChatMessage.kt` (mock-free): 시드, 인사 개인화, 턴 스코프 id,
 * live 마커만 붙이는 [activeSegment], 신고 본문 직렬화, 저장 행 형식, 쪼개기 카드 교체.
 */
class ChatMessageTest {

    // ---- 시드 -----------------------------------------------------------------------------------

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

    private val done = ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT)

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
        val finished = ChatContract.State(onboarding = true, history = listOf(done))
        val stuck = ChatContract.State(onboarding = true, onboardingStuck = true)

        assertThat(activeSegment(finished)).containsExactly(ChatMessage.HomeCta)
        assertThat(activeSegment(stuck)).containsExactly(ChatMessage.HomeCta)
    }

    @Test
    fun `the CTA is a live marker — it never lands in the stored transcript`() {
        // 저장되면 옛 State를 읽어 다시 확장된다. State가 유일한 출처다.
        val state = ChatContract.State(onboarding = true, history = onboardingGreetingHistory() + done)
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

    // ---- 저장 행 -------------------------------------------------------------------------------

    private fun row(payload: String) = StoredRow(seq = 0, messageId = "", payload = payload)

    @Test
    fun `every kind survives the stored-row round trip`() {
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
                sessionId = "sess-1",
            ),
            ChatMessage.SplitCard(
                id = "split#p1#1",
                parent = CardTask("p1", "이사 준비"),
                subtasks = listOf(CardSubtask("s1", "박스 사기", isDone = true)),
                sessionId = "sess-1",
                baseline = CardTask("p1", "이사 준비", estimatedMinutes = 30),
            ),
        )
        for (original in samples) {
            val stored = original.toStored()
            assertThat(StoredRow(0, stored.messageId, stored.payload).toChatMessage()).isEqualTo(original)
        }
    }

    @Test
    fun `the stored kind names are a storage contract, not class names`() {
        assertThat(ChatMessage.User("네").toStored().payload).isEqualTo("{\"type\":\"user\",\"text\":\"네\"}")
        listOf(
            ChatMessage.Ai("a", "t") to "ai",
            ChatMessage.User("t") to "user",
            ChatMessage.Typing to "typing",
            ChatMessage.HomeCta to "home_cta",
            ChatMessage.DumpCard("d", emptyList(), emptySet()) to "dump_card",
            ChatMessage.SplitCard("s", CardTask("p", "t"), emptyList()) to "split_card",
            ChatMessage.System("t") to "system",
        ).forEach { (message, name) ->
            assertThat(message.toStored().payload).startsWith("{\"type\":\"$name\"")
        }
    }

    @Test
    fun `stored rows are edited by message id — user and system lines carry none`() {
        assertThat(ChatMessage.Ai("turn#1", "t").toStored().messageId).isEqualTo("turn#1")
        assertThat(ChatMessage.DumpCard("dump#1", emptyList(), emptySet()).toStored().messageId)
            .isEqualTo("dump#1")
        assertThat(ChatMessage.SplitCard("split#p#1", CardTask("p", "t"), emptyList()).toStored().messageId)
            .isEqualTo("split#p#1")
        assertThat(ChatMessage.User("t").toStored().messageId).isEmpty()
        assertThat(ChatMessage.System("t").toStored().messageId).isEmpty()
    }

    @Test
    fun `a row from another app version reads with unknown keys dropped and missing fields defaulted`() {
        assertThat(row("""{"type":"ai","id":"a","text":"t","mood":"happy"}""").toChatMessage())
            .isEqualTo(ChatMessage.Ai("a", "t"))
        assertThat(
            row("""{"type":"dump_card","id":"d","items":[{"id":"t1","title":"빨래"}],"checked":["t1"]}""")
                .toChatMessage(),
        ).isEqualTo(
            ChatMessage.DumpCard("d", listOf(CardTask("t1", "빨래")), setOf("t1"), saved = false, sessionId = null),
        )
    }

    @Test
    fun `a row that cannot be read is skipped instead of failing`() {
        assertThat(row("{broken").toChatMessage()).isNull()
        assertThat(row("""{"type":"poll","question":"?"}""").toChatMessage()).isNull()
        assertThat(row("""{"type":"ai","text":"id가 없다"}""").toChatMessage()).isNull()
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
        val saved = ChatMessage.SplitCard(
            id = "split#p1#1",
            parent = CardTask("p1", "이사 준비"),
            subtasks = listOf(CardSubtask("s1", "박스 사기")),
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

        val (_, card) = emptyList<ChatMessage>().splitCard(splitTurn, 1, null, "sess-1", listOf(sent))!!

        assertThat(card.baseline).isEqualTo(CardTask("p1", "이사 준비", estimatedMinutes = 30))
        assertThat(card.sessionId).isEqualTo("sess-1")
        // 보낸 스냅샷에 없던 부모는 새 초안이라 기준선이 없다.
        assertThat(emptyList<ChatMessage>().splitCard(splitTurn, 1, null, "sess-1", emptyList())!!.second.baseline)
            .isNull()
    }
}
