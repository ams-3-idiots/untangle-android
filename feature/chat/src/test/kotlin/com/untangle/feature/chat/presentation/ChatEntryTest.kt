package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.homeSnapshot
import com.untangle.feature.chat.savedTodo
import org.junit.Test

/**
 * Tier 1 — 재방문 진입 정책의 판정식 (#148, mock-free). 확정된 5분기와 픽 상한의 **경계값**을
 * 고정한다: 이 두 순수 함수가 "챗을 열면 무슨 대화가 뜨는가"를 혼자 결정하므로, 여기가 정책의
 * 회귀 방지선이다.
 */
class ChatEntryTest {

    // ---- toChatEntry(): 5분기 -------------------------------------------------------------------

    @Test
    fun `no tasks planned for today starts a fresh brain dump`() {
        assertThat(homeSnapshot().toChatEntry()).isEqualTo(ChatEntry.FreshStart)
    }

    @Test
    fun `one or two tasks ask the user to top today up`() {
        val one = homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))).toChatEntry()
        assertThat(one).isEqualTo(
            ChatEntry.Refill(remaining = 2, canSplit = true),
        )

        val two = homeSnapshot(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2", title = "설거지")),
        ).toChatEntry()
        assertThat(two).isEqualTo(
            ChatEntry.Refill(remaining = 1, canSplit = true),
        )
    }

    @Test
    fun `a refill with everything already done offers no split (nothing to split)`() {
        // 1~2개인데 전부 완료 = 채우기는 맞지만 쪼갤 대상이 없다 → [쏟아내기] 칩만.
        val entry = homeSnapshot(active = emptyList(), doneCount = 2).toChatEntry()
        assertThat(entry).isEqualTo(ChatEntry.Refill(remaining = 1, canSplit = false))
    }

    @Test
    fun `a full day with work left offers splitting only`() {
        val entry = homeSnapshot(
            active = listOf(savedTodo("t1"), savedTodo("t2")),
            doneCount = 1,
        ).toChatEntry()
        assertThat(entry).isEqualTo(ChatEntry.SplitOnly)
    }

    @Test
    fun `a full day with everything done only celebrates`() {
        assertThat(homeSnapshot(active = emptyList(), doneCount = 3).toChatEntry())
            .isEqualTo(ChatEntry.AllDone)
        // 정원을 넘겨 담은 날도 같은 취급(3 "이상").
        assertThat(homeSnapshot(active = emptyList(), doneCount = 5).toChatEntry())
            .isEqualTo(ChatEntry.AllDone)
    }

    @Test
    fun `the boundary between refill and a full day is exactly the three-task capacity`() {
        // 2개 = 아직 채울 수 있다 / 3개 = 정원이 찼다 — 완료·미완료 조합이 달라도 기준은 total.
        assertThat(homeSnapshot(active = listOf(savedTodo("t1")), doneCount = 1).toChatEntry())
            .isInstanceOf(ChatEntry.Refill::class.java)
        assertThat(homeSnapshot(active = listOf(savedTodo("t1")), doneCount = 2).toChatEntry())
            .isEqualTo(ChatEntry.SplitOnly)
    }

    // ---- pickLimit(): 남은 자리 ------------------------------------------------------------------

    @Test
    fun `pickLimit is the remaining capacity clamped to the zero-to-three range`() {
        assertThat(homeSnapshot().pickLimit()).isEqualTo(BD_PICK_LIMIT) // 0개 → 3
        assertThat(homeSnapshot(active = listOf(savedTodo("t1"))).pickLimit()).isEqualTo(2)
        assertThat(homeSnapshot(doneCount = 2).pickLimit()).isEqualTo(1)
    }

    @Test
    fun `a full day leaves no picks at all`() {
        // 정원이 찬 날(그리고 넘겨 담은 날)의 상한은 0 — 음수로 내려가지도, 1로 올라오지도 않는다
        // (#192: 하한이 1이면 정원이 3개인 날에도 1개를 더 담을 수 있었다).
        assertThat(homeSnapshot(doneCount = 3).pickLimit()).isEqualTo(0)
        assertThat(homeSnapshot(active = listOf(savedTodo("t1")), doneCount = 3).pickLimit())
            .isEqualTo(0)
        assertThat(homeSnapshot(doneCount = 9).pickLimit()).isEqualTo(0)
    }

    @Test
    fun `the pick limit crosses to zero exactly at the daily cap`() {
        // 경계값 2 / 3 / 4 — 정원 상수 하나가 이 셋의 답을 전부 정한다.
        assertThat(homeSnapshot(doneCount = 2).pickLimit()).isEqualTo(1)
        assertThat(homeSnapshot(doneCount = 3).pickLimit()).isEqualTo(0)
        assertThat(homeSnapshot(doneCount = 4).pickLimit()).isEqualTo(0)
    }

    @Test
    fun `isFull marks the day the cap is reached`() {
        assertThat(homeSnapshot(doneCount = 2).isFull).isFalse()
        assertThat(homeSnapshot(doneCount = 3).isFull).isTrue()
        // 미완료·완료 조합이 달라도 기준은 total 하나다.
        assertThat(homeSnapshot(active = listOf(savedTodo("t1")), doneCount = 2).isFull).isTrue()
        assertThat(homeSnapshot(doneCount = 4).isFull).isTrue()
    }

    @Test
    fun `total counts active and done together`() {
        val snapshot = homeSnapshot(active = listOf(savedTodo("t1"), savedTodo("t2")), doneCount = 3)
        assertThat(snapshot.total).isEqualTo(5)
    }

    // ---- entryTurns(): 분기별 안내 턴 ------------------------------------------------------------

    @Test
    fun `entryTurns adds nothing for the policy-free entries`() {
        // Standard = 정책 미개입 · FreshStart = 뒤이어 activeSegment가 BD 인트로를 그린다(중복 금지).
        assertThat(entryTurns(ChatEntry.Standard)).isEmpty()
        assertThat(entryTurns(ChatEntry.FreshStart)).isEmpty()
    }

    @Test
    fun `entryTurns pairs the refill prompt with the two-chip picker`() {
        val turns = entryTurns(ChatEntry.Refill(remaining = 2, canSplit = true))
        assertThat(turns).containsExactly(
            ChatMessage.Ai(ENTRY_REFILL_ID, refillPrompt(remaining = 2, allDone = false)),
            ChatMessage.EntryChips(canSplit = true),
        ).inOrder()

        val noSplit = entryTurns(ChatEntry.Refill(remaining = 1, canSplit = false))
        assertThat(noSplit.last()).isEqualTo(ChatMessage.EntryChips(canSplit = false))
    }

    @Test
    fun `entryTurns states the split-only and all-done situations with a single bubble`() {
        assertThat(entryTurns(ChatEntry.SplitOnly))
            .containsExactly(ChatMessage.Ai(ENTRY_SPLIT_ID, SPLIT_ONLY_PROMPT))
        assertThat(entryTurns(ChatEntry.AllDone))
            .containsExactly(ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT))
    }

    // ---- 카피 ------------------------------------------------------------------------------------

    @Test
    fun `refillPrompt asks only for the open slots`() {
        // 남은 할 일 목록은 홈에서 방금 보고 온 것이라 다시 읊지 않는다 (#148 사용자 피드백).
        assertThat(refillPrompt(remaining = 2, allDone = false))
            .isEqualTo("오늘 끝낼 일 2개를 더 골라볼까요?")
        assertThat(refillPrompt(remaining = 1, allDone = false))
            .isEqualTo("오늘 끝낼 일 1개를 더 골라볼까요?")
    }

    @Test
    fun `refillPrompt notes the all-done case before asking`() {
        // 정한 일을 다 끝낸 상황(쪼갤 대상이 없어 칩도 하나뿐)에는 그 맥락을 한 줄 덧붙인다.
        val allDoneRefill = refillPrompt(remaining = 2, allDone = true)
        assertThat(allDoneRefill).startsWith("지금까지 정한 일은 모두 끝냈어요.")
        assertThat(allDoneRefill).endsWith("오늘 끝낼 일 2개를 더 골라볼까요?")
    }

    @Test
    fun `pickLimitNotice states the session's own cap`() {
        assertThat(pickLimitNotice(3)).isEqualTo("오늘 끝낼 일은 3개까지만 고를 수 있어요")
        assertThat(pickLimitNotice(1)).isEqualTo("오늘 끝낼 일은 1개까지만 고를 수 있어요")
    }

    @Test
    fun `bdPickPrompt asks for exactly this session's cap`() {
        // 상한이 1인 세션에서 "3가지를 골라볼까요?"라고 물으면 바로 아래 캡션과 서로를 반박한다(#192).
        assertThat(bdPickPrompt(3))
            .isEqualTo("오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 3가지를 골라볼까요?")
        assertThat(bdPickPrompt(1))
            .isEqualTo("오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 1가지를 골라볼까요?")
    }

    @Test
    fun `bdPickPrompt stops asking when there is nothing to pick`() {
        // 상한 0에 "0가지를 골라볼까요?"는 고장으로 읽힌다. 저장을 약속하는 말도 쓰지 않는다 —
        // 이 분기에서는 아무것도 담기지 않는다. 이유는 캡션이 말하므로 되풀이하지 않는다.
        assertThat(bdPickPrompt(0)).isEqualTo("오늘 할 일을 정리해봤어요.")
    }

    @Test
    fun `pickLimitNotice says the day is already full when nothing can be picked`() {
        // 상한 0에 "0개까지만 고를 수 있어요"는 말이 되지 않는다 — 이유를 그대로 말한다.
        assertThat(pickLimitNotice(0)).isEqualTo("오늘 할 일 ${BD_PICK_LIMIT}개가 이미 정해져 있어요")
    }
}
