package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.card
import com.untangle.feature.chat.savedTodo
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Tier 1 — pure functions in `presentation/ChatMessage.kt` (mock-free). These pin the current
 * transcript-building behavior: mode-entry echo, intro→result→confirmation→feedback ordering, the
 * "Feedback only under a result card" rule (#117), `freeze()` marker-dropping, and the small pure
 * helpers (`chipLabel`, `serializeTranscript`, `greetingHistory`).
 */
class ChatMessageTest {

    // ---- ChatMode.chipLabel() -----------------------------------------------------------------

    @Test
    fun `chipLabel returns the canonical label for every mode`() {
        assertThat(ChatMode.None.chipLabel()).isEqualTo("")
        assertThat(ChatMode.QuickAdd.chipLabel()).isEqualTo("할 일 추가")
        assertThat(ChatMode.BrainDump.chipLabel()).isEqualTo("할 일 쏟아내기")
        assertThat(ChatMode.WhatNow.chipLabel()).isEqualTo("지금 한 개 정하기")
        assertThat(ChatMode.Split.chipLabel()).isEqualTo("쪼개기")
    }

    // 예상 시간 포맷(구 `minutesText`)의 경계 테스트는 여기 없다: 포맷터가 core:ui
    // `estimateLabel`로 합쳐졌고 그쪽은 `@Composable`이라 JVM 유닛 테스트로 부를 수 없다.
    // 리소스 id로 분기를 단언하는 대체도 불가능하다 — 라이브러리 유닛 테스트에서 `R.string.*`은
    // 전부 `0`이라 "1시간"과 "45분"을 구분하지 못한다(#227). 이 커버리지가 막던 회귀는
    // "챗과 나머지 화면의 표기가 갈린다"였는데, 구현이 하나로 줄어 그 갈림 자체가 사라졌다.

    // ---- greetingHistory() --------------------------------------------------------------------

    @Test
    fun `greetingHistory seeds only the greeting bubble`() {
        // #148 — 4모드 칩 시드 제거: 인사 다음에 오는 것은 진입 판정이 얹는 안내([entryTurns])다.
        assertThat(greetingHistory()).containsExactly(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(greetingHistory()).doesNotContain(ChatMessage.ModeChips)
    }

    // ---- greeting copy + render substitution (#129 · #131 후속) --------------------------------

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
        assertThat(ChatMessage.Ai("bd_intro", BD_INTRO).displayText("beom")).isEqualTo(BD_INTRO)
        assertThat(ChatMessage.Ai("bd_result", "AI 답변").displayText("beom")).isEqualTo("AI 답변")
    }

    @Test
    fun `BrainDump prompt copy matches the confirmed script including the line break`() {
        assertThat(BD_INTRO).isEqualTo("오늘 해야 할 일은 무엇인가요?\n생각나는 대로 적어주시면 정리해드릴게요.")
        // 고르는 개수를 묻지 않는다 — 결과는 전부 체크된 채 오고 사용자는 빼는 쪽으로 고른다.
        assertThat(BD_RESULT_PROMPT).isEqualTo("오늘 할 일을 정리해봤어요.")
    }

    @Test
    fun `split-pick question copy matches the confirmed script`() {
        assertThat(SPLIT_PICK_PROMPT).isEqualTo("이 중에 함께 구체화하고 싶은 일이 있나요?")
    }

    // ---- resultId() / turn-scoped result ids (#131 후속) ---------------------------------------

    @Test
    fun `resultId scopes a base id to the turn sequence and is deterministic`() {
        assertThat(resultId(BD_RESULT_BASE, 0)).isEqualTo("bd_result#0")
        assertThat(resultId(BD_RESULT_BASE, 3)).isEqualTo("bd_result#3")
        // 같은 입력 → 같은 출력(순수·결정적: activeSegment가 매 렌더 재계산해도 id가 흔들리면 안 된다).
        assertThat(resultId(BD_RESULT_BASE, 3)).isEqualTo(resultId(BD_RESULT_BASE, 3))
        // 턴이 다르면 id가 다르고, 모드가 다르면 base가 다르다.
        assertThat(resultId(BD_RESULT_BASE, 3)).isNotEqualTo(resultId(BD_RESULT_BASE, 4))
        assertThat(resultId(AD_RESULT_BASE, 1)).isNotEqualTo(resultId(BD_RESULT_BASE, 1))
        assertThat(resultId(SP_TURN_BASE, 1)).isEqualTo("sp_turn#1")
        assertThat(resultId(CV_RESULT_BASE, 1)).isEqualTo("cv_result#1")
    }

    @Test
    fun `cardId scopes the per-card key to the turn and reuses the resultId format`() {
        assertThat(cardId("bd", 0, 3)).isEqualTo("bd0#3")
        assertThat(cardId("sp", 2, 7)).isEqualTo(resultId("sp2", 7)) // 포맷 단일 출처
        // 턴이 다르거나 인덱스가 다르면 키가 다르다 — 카드 편집값(cardDrafts)이 섞이지 않는 근거.
        assertThat(cardId("bd", 0, 3)).isNotEqualTo(cardId("bd", 0, 4))
        assertThat(cardId("bd", 0, 3)).isNotEqualTo(cardId("bd", 1, 3))
        assertThat(cardId("bd", 0, 3)).isEqualTo(cardId("bd", 0, 3)) // 결정적
    }

    @Test
    fun `each mode's result bubble and its Feedback marker share the same turn-scoped id`() {
        for ((state, base) in resultStatesByMode(turnSeq = 5)) {
            val segment = activeSegment(state)
            val feedback = segment.filterIsInstance<ChatMessage.Feedback>().single()
            val aiIds = segment.filterIsInstance<ChatMessage.Ai>().map { it.id }
            // 짝이 어긋나면 👍/신고가 엉뚱한 버블에 붙는다.
            assertThat(aiIds).contains(feedback.id)
            assertThat(feedback.id).isEqualTo(resultId(base, 5))
        }
    }

    @Test
    fun `activeSegment result ids are stable across repeated calls and change with the turn`() {
        for ((state, base) in resultStatesByMode(turnSeq = 2)) {
            // 결정적: 같은 State로 두 번 만들어도 완전히 동일한 리스트.
            assertThat(activeSegment(state)).isEqualTo(activeSegment(state))
            assertThat(activeSegment(state)).contains(ChatMessage.Feedback(resultId(base, 2)))
            // 새 턴(시퀀스 +1)이면 반드시 다른 id.
            val next = activeSegment(state.copy(turnSeq = 3))
            assertThat(next).contains(ChatMessage.Feedback(resultId(base, 3)))
            assertThat(next).doesNotContain(ChatMessage.Feedback(resultId(base, 2)))
        }
    }

    /** One "result shown" state per mode, paired with the result bubble's base id. */
    private fun resultStatesByMode(turnSeq: Int): List<Pair<ChatContract.State, String>> = listOf(
        ChatContract.State(
            mode = ChatMode.BrainDump,
            turnSeq = turnSeq,
            userText = "정리할 것 많아요",
            assistantText = "정리했어요",
            resultCards = listOf(card("bd0")),
        ) to BD_RESULT_BASE,
        ChatContract.State(
            mode = ChatMode.QuickAdd,
            turnSeq = turnSeq,
            userText = "치과 예약하기",
            assistantText = "정리했어요",
            resultCards = listOf(card("ad0")),
        ) to AD_RESULT_BASE,
        ChatContract.State(
            mode = ChatMode.Split,
            turnSeq = turnSeq,
            fromContext = true,
            splitTarget = "이사 준비",
            splitTargetId = "id-1",
            assistantText = "이렇게 쪼갰어요",
            resultVisible = true,
            resultCards = listOf(card("sp0")),
        ) to SP_TURN_BASE,
        ChatContract.State(
            mode = ChatMode.WhatNow,
            turnSeq = turnSeq,
            userText = "뭐부터 하죠",
            assistantText = "이걸 추천해요",
            whatNowRec = WhatNowRecommendation(taskTitle = "설거지", reason = "가장 급해요", firstStep = null),
        ) to CV_RESULT_BASE,
    )

    // ---- activeSegment(): None ----------------------------------------------------------------

    @Test
    fun `activeSegment is empty in the idle None mode`() {
        assertThat(activeSegment(ChatContract.State(mode = ChatMode.None))).isEmpty()
    }

    // ---- activeSegment(): mode-entry echo -----------------------------------------------------

    @Test
    fun `activeSegment prepends the user echo plus mode-switch label for a chip-entered mode`() {
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.BrainDump, chipEntered = true, fromContext = false),
        )
        assertThat(segment).containsExactly(
            ChatMessage.User("할 일 쏟아내기"),
            ChatMessage.ModeSwitch("할 일 쏟아내기"),
            ChatMessage.Ai("bd_intro", BD_INTRO),
        ).inOrder()
    }

    @Test
    fun `activeSegment omits the mode intro once it is already frozen into history (introShown)`() {
        // #131 후속: 같은 세션에서 새 턴을 이어 붙이면 직전 세그먼트가 freeze로 히스토리에 실리므로
        // 인트로가 이미 위에 있다 — 다시 붙이면 인트로가 두 번 보인다.
        assertThat(
            activeSegment(
                ChatContract.State(mode = ChatMode.BrainDump, introShown = true, userText = "다시 적을게요"),
            ),
        ).containsExactly(ChatMessage.User("다시 적을게요"))

        assertThat(
            activeSegment(
                ChatContract.State(mode = ChatMode.QuickAdd, introShown = true, userText = "치과 예약"),
            ),
        ).containsExactly(ChatMessage.User("치과 예약"))

        assertThat(
            activeSegment(
                ChatContract.State(mode = ChatMode.WhatNow, introShown = true, userText = "막막해요"),
            ),
        ).containsExactly(ChatMessage.User("막막해요"))
    }

    @Test
    fun `activeSegment omits the echo for a typed-into (non chip-entered) mode`() {
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.BrainDump, chipEntered = false, userText = "빨래 개기"),
        )
        // First message is the intro, NOT a User echo / ModeSwitch.
        assertThat(segment.first()).isEqualTo(ChatMessage.Ai("bd_intro", BD_INTRO))
        assertThat(segment).doesNotContain(ChatMessage.ModeSwitch("할 일 쏟아내기"))
    }

    // ---- activeSegment(): BrainDump full flow -------------------------------------------------

    @Test
    fun `activeSegment BrainDump thinking shows intro, user turn, then typing`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.BrainDump,
                userText = "정리할 것 많아요",
                thinking = true,
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai("bd_intro", BD_INTRO),
            ChatMessage.User("정리할 것 많아요"),
            ChatMessage.Typing,
        ).inOrder()
    }

    @Test
    fun `activeSegment BrainDump result uses the fixed pick-prompt copy and attaches Feedback after the card`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.BrainDump,
                userText = "정리할 것 많아요",
                assistantText = "서버가 보낸 자유 문구", // reveal 트리거로만 쓰이고 버블 카피는 스크립트 고정 (#131)
                resultCards = listOf(card("bd0"), card("bd1")),
            ),
        )
        // 결과 버블 id는 턴 스코프 (#131 후속) — 기본 State는 turnSeq = 0.
        assertThat(segment).containsExactly(
            ChatMessage.Ai("bd_intro", BD_INTRO),
            ChatMessage.User("정리할 것 많아요"),
            ChatMessage.Ai(resultId(BD_RESULT_BASE, 0), BD_RESULT_PROMPT),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(BD_RESULT_BASE, 0)),
        ).inOrder()
    }

    @Test
    fun `activeSegment BrainDump with zero cards shows the server clarify text instead of the pick prompt`() {
        // AI가 실행할 일을 못 뽑은 턴 — 픽 카피("…골라볼까요?")면 카드 없는 모순 화면이 되므로
        // 서버의 재입력 안내를 그대로 노출한다(실기기 발견 #131 후속).
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.BrainDump,
                userText = "짧게",
                assistantText = "입력 내용이 잘 파악되지 않아요. 조금만 더 구체적으로 적어주세요.",
                resultCards = emptyList(),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai("bd_intro", BD_INTRO),
            ChatMessage.User("짧게"),
            ChatMessage.Ai(resultId(BD_RESULT_BASE, 0), "입력 내용이 잘 파악되지 않아요. 조금만 더 구체적으로 적어주세요."),
        ).inOrder()
        assertThat(segment.filterIsInstance<ChatMessage.Feedback>()).isEmpty()
    }

    @Test
    fun `startLabel carries the pick count and falls back to the plain save label at zero`() {
        // 디자인 정본: 버튼·echo 모두 선택 개수를 담는다("3가지 저장하기"). 0개(비활성)만 폴백.
        assertThat(startLabel(3)).isEqualTo("3가지 저장하기")
        assertThat(startLabel(1)).isEqualTo("1가지 저장하기")
        assertThat(startLabel(0)).isEqualTo(SAVE_LABEL)
    }

    @Test
    fun `activeSegment BrainDump committed appends start-echo, saved copy, split switch, split question and the pick card`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.BrainDump,
                userText = "정리할 것 많아요",
                assistantText = "정리했어요",
                resultCards = listOf(card("bd0")),
                committed = true,
                savedCount = 3,
                savedTasks = listOf(savedTodo("t1"), savedTodo("t2"), savedTodo("t3")),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai("bd_intro", BD_INTRO),
            ChatMessage.User("정리할 것 많아요"),
            ChatMessage.Ai(resultId(BD_RESULT_BASE, 0), BD_RESULT_PROMPT),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(BD_RESULT_BASE, 0)),
            ChatMessage.User(startLabel(3)),
            ChatMessage.Ai("bd_saved", "오늘 할 3가지 일을 저장했어요."),
            ChatMessage.ModeSwitch("쪼개기"),
            ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT),
            ChatMessage.SplitPick,
        ).inOrder()
        // #131: "더 필요한 일" 프롬프트·모드 칩은 이 분기에서 제거됐다.
        assertThat(segment).doesNotContain(ChatMessage.Ai("bd_more", MORE_PROMPT))
        assertThat(segment).doesNotContain(ChatMessage.ModeChips)
        // #117: Feedback attaches ONLY to the result card — not to the intro / saved turns.
        assertThat(segment.filterIsInstance<ChatMessage.Feedback>()).hasSize(1)
    }

    // ---- onboarding history (#131 · 재개 시드 은퇴 #152) ---------------------------------------

    @Test
    fun `onboardingGreetingHistory seeds a single greeting bubble with no mode chips`() {
        assertThat(onboardingGreetingHistory()).containsExactly(
            ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
        )
        assertThat(onboardingGreetingHistory()).doesNotContain(ChatMessage.ModeChips)
    }

    // ---- activeSegment(): QuickAdd ------------------------------------------------------------

    @Test
    fun `activeSegment QuickAdd result uses the ad_result id for the Feedback marker`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.QuickAdd,
                userText = "치과 예약하기",
                assistantText = "정리했어요",
                resultCards = listOf(card("ad0")),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai("ad_intro", AD_INTRO),
            ChatMessage.User("치과 예약하기"),
            ChatMessage.Ai(resultId(AD_RESULT_BASE, 0), "정리했어요"),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(AD_RESULT_BASE, 0)),
        ).inOrder()
    }

    // ---- activeSegment(): WhatNow -------------------------------------------------------------

    @Test
    fun `activeSegment WhatNow shows the pick card and Feedback when a recommendation is present`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.WhatNow,
                userText = "뭐부터 하죠",
                assistantText = "이걸 추천해요",
                whatNowRec = WhatNowRecommendation(taskTitle = "설거지", reason = "가장 급해요", firstStep = "그릇 담그기"),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai("cv_intro", CV_INTRO),
            ChatMessage.User("뭐부터 하죠"),
            ChatMessage.Ai(resultId(CV_RESULT_BASE, 0), "이걸 추천해요"),
            ChatMessage.WhatNowPick,
            ChatMessage.Feedback(resultId(CV_RESULT_BASE, 0)),
        ).inOrder()
    }

    // ---- activeSegment(): Split ---------------------------------------------------------------

    @Test
    fun `activeSegment Split with no target and no candidates shows the write prompt`() {
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.Split, chipEntered = true, splitTarget = null),
        )
        assertThat(segment).containsExactly(
            ChatMessage.User("쪼개기"),
            ChatMessage.ModeSwitch("쪼개기"),
            ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT),
        ).inOrder()
    }

    @Test
    fun `activeSegment Split with candidates shows the pick card instead of the write prompt`() {
        // #148 — 오늘 이미 정해진 할 일이 있으면 같은 일을 다시 적게 하지 않는다.
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.Split,
                chipEntered = true,
                splitTarget = null,
                pickTargets = listOf(savedTodo("t1"), savedTodo("t2")),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.User("쪼개기"),
            ChatMessage.ModeSwitch("쪼개기"),
            ChatMessage.Ai("sp_pick_prompt", SPLIT_PICK_PROMPT),
            ChatMessage.SplitPick,
        ).inOrder()
        assertThat(segment).doesNotContain(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
    }

    @Test
    fun `activeSegment Split not entered by a chip renders the pick card without repeating the question`() {
        // 칩을 거치지 않고 이 단계에 서 있으면 무엇을 고르라는 안내가 이미 히스토리에 있다 —
        // 세그먼트가 또 물으면 같은 질문이 두 번 나온다.
        val segment = activeSegment(
            ChatContract.State(
                history = greetingHistory() + entryTurns(ChatEntry.Ongoing),
                mode = ChatMode.Split,
                chipEntered = false,
                splitTarget = null,
                entry = ChatEntry.Ongoing,
                pickTargets = listOf(savedTodo("t1")),
            ),
        )
        assertThat(segment).containsExactly(ChatMessage.SplitPick)
    }

    @Test
    fun `activeSegment Split question turn shows only the AI turn (context entry skips echo)`() {
        // 응답 선택지(splitOptions)는 transcript 마커가 아니라 입력 스트립 위 고정 패널이 State를
        // 직접 읽어 그린다 — 세그먼트에는 질문 버블만 남는다.
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.Split,
                fromContext = true, // context-entered → no chip echo even if chipEntered were true
                chipEntered = true,
                splitTarget = "이사 준비",
                splitTargetId = "id-1",
                assistantText = "언제까지 끝내야 하나요?",
                splitOptions = listOf("오늘", "이번 주"),
                resultVisible = false,
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(resultId(SP_TURN_BASE, 0), "언제까지 끝내야 하나요?"),
        )
    }

    @Test
    fun `activeSegment Split decompose turn shows the steps confirmation and Feedback keyed to sp_turn`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.Split,
                fromContext = true,
                splitTarget = "이사 준비",
                splitTargetId = "id-1",
                assistantText = "이렇게 쪼갰어요",
                splitOptions = emptyList(),
                resultVisible = true,
                resultCards = listOf(card("sp0"), card("sp1")),
            ),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(resultId(SP_TURN_BASE, 0), "이렇게 쪼갰어요"),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(SP_TURN_BASE, 0)),
        ).inOrder()
    }

    @Test
    fun `activeSegment Split thinking shows only the typing indicator`() {
        val segment = activeSegment(
            ChatContract.State(
                mode = ChatMode.Split,
                fromContext = true,
                splitTarget = "이사 준비",
                splitTargetId = "id-1",
                thinking = true,
            ),
        )
        assertThat(segment).containsExactly(ChatMessage.Typing)
    }

    @Test
    fun `activeSegment Split committed ends at the saved copy outside onboarding`() {
        val segment = activeSegment(
            splitCommittedState(onboarding = false),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(resultId(SP_TURN_BASE, 0), "이렇게 쪼갰어요"),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(SP_TURN_BASE, 0)),
            ChatMessage.User(SAVE_LABEL),
            ChatMessage.Ai("sp_saved", "'이사 준비' 할 일에 2가지의 하위 항목을 추가했어요."),
        ).inOrder()
        // #148 — 다음 안내는 저장 후 재판정([Event.EntryResolved])이 붙인다. 옛 "더 필요한 일" +
        // 4모드 칩 마무리는 진입점 은퇴와 함께 제거됐다.
        assertThat(segment).doesNotContain(ChatMessage.Ai("sp_more", MORE_PROMPT))
        assertThat(segment).doesNotContain(ChatMessage.ModeChips)
        assertThat(segment).doesNotContain(ChatMessage.HomeCta)
    }

    @Test
    fun `activeSegment Split committed during onboarding ends with onb_done plus the home CTA and no chips`() {
        val segment = activeSegment(
            splitCommittedState(onboarding = true),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(resultId(SP_TURN_BASE, 0), "이렇게 쪼갰어요"),
            ChatMessage.Confirmation,
            ChatMessage.Feedback(resultId(SP_TURN_BASE, 0)),
            ChatMessage.User(SAVE_LABEL),
            ChatMessage.Ai("sp_saved", "'이사 준비' 할 일에 2가지의 하위 항목을 추가했어요."),
            ChatMessage.Ai("onb_done", ONB_DONE_TEXT),
            ChatMessage.HomeCta,
        ).inOrder()
        assertThat(segment).doesNotContain(ChatMessage.Ai("sp_more", MORE_PROMPT))
        assertThat(segment).doesNotContain(ChatMessage.ModeChips)
    }

    // ---- activeSegment(): 온보딩 write-first · 실패 안내 (#219) --------------------------------

    @Test
    fun `activeSegment asks the onboarding question instead of the split write prompt`() {
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.Split, onboarding = true, splitTarget = null),
        )
        assertThat(segment).containsExactly(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        assertThat(segment).doesNotContain(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
    }

    @Test
    fun `a retrying onboarding failure shows the notice above the typing indicator`() {
        val segment = activeSegment(
            onboardingFailureState(OnboardingAiFailure.Retrying, thinking = true),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT),
            ChatMessage.Typing,
        ).inOrder()
        // 재시도 중엔 나가는 문을 열지 않는다 — 아직 이 턴이 끝나지 않았다.
        assertThat(segment).doesNotContain(ChatMessage.HomeCta)
    }

    @Test
    fun `an exhausted onboarding failure opens the way home`() {
        val segment = activeSegment(
            onboardingFailureState(OnboardingAiFailure.Exhausted, thinking = false),
        )
        assertThat(segment).containsExactly(
            ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT),
            ChatMessage.HomeCta,
        ).inOrder()
    }

    @Test
    fun `the onboarding failure notice is frozen once and never redrawn`() {
        // freeze는 Ai 버블을 히스토리에 **보존**한다 — 플래그가 다음 턴으로 승계되면 같은 안내가 두
        // 번 그려진다(리듀서가 명시 리셋하는 이유). CTA는 live 마커라 얼려지지 않는다.
        val failed = onboardingFailureState(OnboardingAiFailure.Exhausted, thinking = false)
        val frozen = failed.freeze()
        assertThat(frozen).contains(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
        assertThat(frozen).doesNotContain(ChatMessage.HomeCta)

        val nextTurn = failed.copy(history = frozen, onboardingFailure = null, thinking = true)
        assertThat(activeSegment(nextTurn)).doesNotContain(
            ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT),
        )
        assertThat(nextTurn.messages.filterIsInstance<ChatMessage.Ai>().count {
            it.id == ONB_AI_FAILED_ID
        }).isEqualTo(1)
    }

    @Test
    fun `an onboarding day that is already finished still offers the way home`() {
        // 정원 폴백이 축하 분기로 끝나면 대화도 입력도 닫힌다 — 강제 시트엔 CTA 말고 나갈 문이 없다.
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.None, onboarding = true, entry = ChatEntry.AllDone),
        )
        assertThat(segment).containsExactly(ChatMessage.HomeCta)
    }

    @Test
    fun `a finished day outside onboarding stays idle with no CTA`() {
        val segment = activeSegment(
            ChatContract.State(mode = ChatMode.None, entry = ChatEntry.AllDone),
        )
        assertThat(segment).isEmpty()
    }

    /** An onboarding Split turn whose decompose call failed — [stage] picks the notice's shape. */
    private fun onboardingFailureState(stage: OnboardingAiFailure, thinking: Boolean) =
        ChatContract.State(
            mode = ChatMode.Split,
            onboarding = true,
            splitTarget = "이사 준비",
            splitTargetId = "id-1",
            thinking = thinking,
            onboardingFailure = stage,
        )

    /** A committed Split state (steps shown + saved) — [onboarding] toggles the #131 ending. */
    private fun splitCommittedState(onboarding: Boolean) = ChatContract.State(
        mode = ChatMode.Split,
        fromContext = true,
        onboarding = onboarding,
        splitTarget = "이사 준비",
        splitTargetId = "id-1",
        assistantText = "이렇게 쪼갰어요",
        resultVisible = true,
        resultCards = listOf(card("sp0"), card("sp1")),
        committed = true,
        savedCount = 2,
    )

    // ---- freeze() -----------------------------------------------------------------------------

    @Test
    fun `freeze keeps history and the non-interactive turns while dropping the live markers`() {
        val state = ChatContract.State(
            history = greetingHistory(),
            mode = ChatMode.BrainDump,
            userText = "정리할 것 많아요",
            assistantText = "정리했어요",
            resultCards = listOf(card("bd0")),
            committed = true,
            savedCount = 3,
            savedTasks = listOf(savedTodo("t1")),
        )
        val frozen = state.freeze()

        // History is preserved at the front.
        assertThat(frozen.first()).isEqualTo(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        // Live markers are dropped — including the #131 split-pick card.
        assertThat(frozen).doesNotContain(ChatMessage.Typing)
        assertThat(frozen).doesNotContain(ChatMessage.Confirmation)
        assertThat(frozen).doesNotContain(ChatMessage.SplitPick)
        assertThat(frozen.filterIsInstance<ChatMessage.Feedback>()).isEmpty()
        // The frozen result kept only Ai / User / ModeSwitch / ModeChips / EntryChips turns.
        assertThat(frozen.all {
            it is ChatMessage.Ai || it is ChatMessage.User ||
                it is ChatMessage.ModeSwitch || it is ChatMessage.ModeChips ||
                it is ChatMessage.EntryChips
        }).isTrue()
        // And it still carries the substantive turns (#131 카피).
        assertThat(frozen).contains(
            ChatMessage.Ai(resultId(BD_RESULT_BASE, 0), BD_RESULT_PROMPT),
        )
        assertThat(frozen).contains(ChatMessage.User(startLabel(3)))
        assertThat(frozen).contains(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
    }

    @Test
    fun `freeze keeps the cards and the system line — they are the conversation, not markers`() {
        val card = ChatMessage.DumpCard(
            id = "dump#1",
            items = listOf(CardTask(id = "t1", title = "빨래")),
            checked = setOf("t1"),
        )
        val split = ChatMessage.SplitCard(
            id = "split#p1",
            parentId = "p1",
            parentTitle = "이사 준비",
            subtasks = listOf(CardSubtask("s1", "박스 사기")),
        )
        val system = ChatMessage.System(RESTART_NOTICE)
        val state = ChatContract.State(
            history = listOf(system) + greetingHistory() + listOf(card, split),
            mode = ChatMode.None,
        )

        assertThat(state.freeze()).containsAtLeast(system, card, split)
    }

    @Test
    fun `freeze drops the onboarding home CTA marker`() {
        val state = ChatContract.State(
            history = onboardingGreetingHistory(),
            mode = ChatMode.Split,
            fromContext = true,
            onboarding = true,
            splitTarget = "이사 준비",
            splitTargetId = "id-1",
            assistantText = "이렇게 쪼갰어요",
            resultVisible = true,
            resultCards = listOf(card("sp0")),
            committed = true,
            savedCount = 1,
        )
        val frozen = state.freeze()
        assertThat(frozen).doesNotContain(ChatMessage.HomeCta)
        assertThat(frozen).contains(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
    }

    @Test
    fun `freeze keeps the entry chips like the mode chips (static picker, #148)`() {
        // 진입 칩은 히스토리에 남아야 위로 스크롤했을 때 "여기서 이걸 골랐다"가 보인다 — 정적
        // 피커라 현재 상태를 다시 읽어 확장될 위험이 없다.
        val history = greetingHistory() + entryTurns(ChatEntry.Ongoing)
        val state = ChatContract.State(history = history, mode = ChatMode.None)
        assertThat(state.freeze()).containsAtLeast(
            ChatMessage.Ai(ENTRY_ONGOING_ID, ONGOING_PROMPT),
            ChatMessage.EntryChips(canSplit = true),
        ).inOrder()
    }

    @Test
    fun `freeze on an idle None state returns exactly the history`() {
        val history = greetingHistory()
        val state = ChatContract.State(history = history, mode = ChatMode.None)
        assertThat(state.freeze()).isEqualTo(history)
    }

    // ---- serializeTranscript() ----------------------------------------------------------------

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
                id = "split#p1",
                parentId = "p1",
                parentTitle = "이사 준비",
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
            ChatMessage.ModeSwitch("할 일 추가"),
            ChatMessage.Ai("b", "이렇게 정리했어요"),
            ChatMessage.Confirmation,
            ChatMessage.Feedback("b"),
            ChatMessage.ModeChips,
            // #131 markers are non-text — ignored like the other markers.
            ChatMessage.SplitPick,
            ChatMessage.HomeCta,
            // #148 진입 칩도 마커라 신고 본문에 실리지 않는다.
            ChatMessage.EntryChips(canSplit = true),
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

    // ---- @Serializable round-trip -------------------------------------------------------------

    @Test
    fun `ChatMessage subtypes survive a kotlinx JSON round-trip (closed polymorphism)`() {
        val samples: List<ChatMessage> = listOf(
            // 히스토리에 실리는 결과 버블은 턴 스코프 id("bd_result#2") — 직렬화도 평범한 문자열이다.
            ChatMessage.Ai(resultId(BD_RESULT_BASE, 2), "정리 완료"),
            ChatMessage.User("사용자 입력"),
            ChatMessage.ModeSwitch("쪼개기"),
            ChatMessage.Feedback(resultId(CV_RESULT_BASE, 1)),
            ChatMessage.Typing,
            ChatMessage.ModeChips,
            ChatMessage.SplitPick,
            ChatMessage.HomeCta,
            // #148 — 히스토리에 얼려지므로 프로세스 데스 복원 경로를 탄다.
            ChatMessage.EntryChips(canSplit = false),
        )
        for (original in samples) {
            val encoded = Json.encodeToString(ChatMessage.serializer(), original)
            val decoded = Json.decodeFromString(ChatMessage.serializer(), encoded)
            assertThat(decoded).isEqualTo(original)
        }
    }

    // ---- toRecordMessages() -------------------------------------------------------------------

    @Test
    fun `the record keeps user turns, turn answers and the entry-chip intros only`() {
        val record = listOf(
            ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
            ChatMessage.Ai(DUMP_INTRO_ID, DUMP_INTROS[0]),
            ChatMessage.User("리포트 써야 해"),
            ChatMessage.Ai(resultId(TURN_RESULT_BASE, 1), "정리해봤어요"),
            ChatMessage.Ai(SPLIT_INTRO_ID, SPLIT_INTRO_TEXT),
            ChatMessage.Ai(BD_INTRO_ID, BD_INTRO),
            ChatMessage.EntryChips(canSplit = true),
        ).toRecordMessages()

        assertThat(record.map { it.id }).containsExactly(
            DUMP_INTRO_ID,
            "",
            resultId(TURN_RESULT_BASE, 1),
            SPLIT_INTRO_ID,
        ).inOrder()
    }
}
