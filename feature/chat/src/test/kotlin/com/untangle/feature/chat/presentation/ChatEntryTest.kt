package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.homeSnapshot
import com.untangle.feature.chat.savedTodo
import org.junit.Test

/**
 * Tier 1 — 재방문 진입 정책의 판정식 (mock-free). 이 순수 함수가 "챗을 열면 무슨 대화가 뜨는가"를
 * 혼자 결정하므로 여기가 정책의 회귀 방지선이다: 분기 축은 오늘 배정 **유무**와 미완료 **유무** 둘뿐,
 * 개수는 더 이상 아무것도 가르지 않는다.
 */
class ChatEntryTest {

    // ---- toChatEntry(): 3분기 -------------------------------------------------------------------

    @Test
    fun `no tasks planned for today starts a fresh brain dump`() {
        assertThat(homeSnapshot().toChatEntry()).isEqualTo(ChatEntry.FreshStart)
    }

    @Test
    fun `a day with unfinished work keeps the conversation going`() {
        assertThat(homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))).toChatEntry())
            .isEqualTo(ChatEntry.Ongoing)
        // 완료가 섞여 있어도, 개수가 몇이든 축은 "미완료가 남았는가" 하나다.
        assertThat(
            homeSnapshot(active = listOf(savedTodo("t1"), savedTodo("t2")), doneCount = 4)
                .toChatEntry(),
        ).isEqualTo(ChatEntry.Ongoing)
    }

    @Test
    fun `a day whose every task is done celebrates instead`() {
        assertThat(homeSnapshot(active = emptyList(), doneCount = 1).toChatEntry())
            .isEqualTo(ChatEntry.AllDone)
        assertThat(homeSnapshot(active = emptyList(), doneCount = 9).toChatEntry())
            .isEqualTo(ChatEntry.AllDone)
    }

    @Test
    fun `the only boundary is whether anything is planned and whether anything is left`() {
        // 오늘 1개짜리 날이 미완료/완료에 따라 갈리는 지점 — 개수는 같고 결과가 다르다.
        assertThat(homeSnapshot(active = listOf(savedTodo("t1"))).toChatEntry())
            .isEqualTo(ChatEntry.Ongoing)
        assertThat(homeSnapshot(doneCount = 1).toChatEntry()).isEqualTo(ChatEntry.AllDone)
        // 아무것도 없는 날만 FreshStart다(완료 0 + 미완료 0).
        assertThat(homeSnapshot().toChatEntry()).isEqualTo(ChatEntry.FreshStart)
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
    fun `entryTurns pairs the ongoing prompt with the two-chip picker`() {
        assertThat(entryTurns(ChatEntry.Ongoing)).containsExactly(
            ChatMessage.Ai(ENTRY_ONGOING_ID, ONGOING_PROMPT),
            ChatMessage.EntryChips(canSplit = true),
        ).inOrder()
    }

    @Test
    fun `entryTurns keeps the finished day open with the dump chip only`() {
        // 축하로 대화를 끝내지 않는다 — 쪼갤 미완료가 없어 칩만 하나로 줄어든다.
        assertThat(entryTurns(ChatEntry.AllDone)).containsExactly(
            ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT),
            ChatMessage.EntryChips(canSplit = false),
        ).inOrder()
    }
}
