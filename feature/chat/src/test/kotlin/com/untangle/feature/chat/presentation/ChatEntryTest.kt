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
            ChatEntry.Refill(titles = listOf("빨래"), remaining = 2, canSplit = true),
        )

        val two = homeSnapshot(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2", title = "설거지")),
        ).toChatEntry()
        assertThat(two).isEqualTo(
            ChatEntry.Refill(titles = listOf("빨래", "설거지"), remaining = 1, canSplit = true),
        )
    }

    @Test
    fun `a refill with everything already done offers no split (nothing to split)`() {
        // 1~2개인데 전부 완료 = 채우기는 맞지만 쪼갤 대상이 없다 → [쏟아내기] 칩만.
        val entry = homeSnapshot(active = emptyList(), doneCount = 2).toChatEntry()
        assertThat(entry).isEqualTo(ChatEntry.Refill(titles = emptyList(), remaining = 1, canSplit = false))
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
    fun `pickLimit is the remaining capacity and never leaves the one-to-three range`() {
        assertThat(homeSnapshot().pickLimit()).isEqualTo(BD_PICK_LIMIT) // 0개 → 3
        assertThat(homeSnapshot(active = listOf(savedTodo("t1"))).pickLimit()).isEqualTo(2)
        assertThat(homeSnapshot(doneCount = 2).pickLimit()).isEqualTo(1)
        // 정원이 찼거나 넘친 날도 0/음수로 내려가지 않는다(저장 CTA 영구 비활성 방지).
        assertThat(homeSnapshot(doneCount = 3).pickLimit()).isEqualTo(1)
        assertThat(homeSnapshot(doneCount = 9).pickLimit()).isEqualTo(1)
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
        val turns = entryTurns(ChatEntry.Refill(titles = listOf("빨래"), remaining = 2, canSplit = true))
        assertThat(turns).containsExactly(
            ChatMessage.Ai(ENTRY_REFILL_ID, refillPrompt(listOf("빨래"), 2)),
            ChatMessage.EntryChips(canSplit = true),
        ).inOrder()

        val noSplit = entryTurns(ChatEntry.Refill(titles = emptyList(), remaining = 1, canSplit = false))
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
    fun `refillPrompt quotes the remaining titles and asks for the open slots`() {
        assertThat(refillPrompt(listOf("빨래"), 2))
            .isEqualTo("지금 '빨래'가 남아 있어요.\n오늘 끝낼 일을 2개 더 골라볼까요?")
        assertThat(refillPrompt(listOf("빨래", "설거지"), 1))
            .isEqualTo("지금 '빨래', '설거지'가 남아 있어요.\n오늘 끝낼 일을 1개 더 골라볼까요?")
    }

    @Test
    fun `refillPrompt folds a long list and switches copy when nothing is left`() {
        // 방어적 상한(1~2개 상황이라 실제로는 잘 안 걸린다).
        assertThat(refillPrompt(listOf("a", "b", "c", "d"), 1)).contains("외 2개")
        // 남은 일이 없으면(전부 완료) 남은 일을 언급하지 않는다 — 빈 따옴표가 새지 않는다.
        val allDoneRefill = refillPrompt(emptyList(), 2)
        assertThat(allDoneRefill).doesNotContain("''")
        assertThat(allDoneRefill).contains("2개 더 골라볼까요?")
    }

    @Test
    fun `pickLimitNotice states the session's own cap`() {
        assertThat(pickLimitNotice(3)).isEqualTo("오늘 끝낼 일은 3개까지만 고를 수 있어요")
        assertThat(pickLimitNotice(1)).isEqualTo("오늘 끝낼 일은 1개까지만 고를 수 있어요")
    }
}
