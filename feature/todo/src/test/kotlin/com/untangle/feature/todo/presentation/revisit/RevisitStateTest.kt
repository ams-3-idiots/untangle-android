package com.untangle.feature.todo.presentation.revisit

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.todo.R
import com.untangle.feature.todo.revisitEntry
import com.untangle.feature.todo.revisitRecord
import com.untangle.feature.todo.revisitState
import org.junit.Test

/**
 * ⚠️ 이 단언들이 고정하는 것은 **어떤 인자가 실리는가**지 **어떤 문장인가**가 아니다: 라이브러리
 * 모듈의 JVM 유닛 테스트는 값이 비어 있는 스텁 `R.jar`를 타서 모든 `R.string.*`이 `0`이라, 인자 모양이
 * 같은 두 분기(예: headline의 "전부 완료" ↔ "하나도 못 함", 인자 없는 caption 3분기)는 서로 구별되지
 * 않는다. 실제 문장 대조는 화면 검증(verify-screen) 몫이다.
 */
class RevisitStateTest {

    @Test
    fun displayEntries_putUnfinishedFirst() {
        val done = revisitEntry(id = "d1", isDone = true)
        val unfinished = revisitEntry(id = "u1", isDone = false)
        val state = revisitState(record = revisitRecord(entries = listOf(done, unfinished)))

        assertThat(state.displayEntries).containsExactly(unfinished, done).inOrder()
    }

    @Test
    fun displayEntries_keepInputOrderWithinTheSameDoneState() {
        val u1 = revisitEntry(id = "u1", isDone = false)
        val u2 = revisitEntry(id = "u2", isDone = false)
        val d1 = revisitEntry(id = "d1", isDone = true)
        val d2 = revisitEntry(id = "d2", isDone = true)
        val state = revisitState(record = revisitRecord(entries = listOf(d1, u1, d2, u2)))

        assertThat(state.displayEntries.take(2)).containsExactly(u1, u2).inOrder()
        assertThat(state.displayEntries[2]).isEqualTo(d1)
    }

    @Test
    fun displayEntries_cappedAtThree() {
        val entries = (1..5).map { revisitEntry(id = "u$it", isDone = false) }
        val state = revisitState(record = revisitRecord(entries = entries))

        assertThat(state.displayEntries).hasSize(3)
        assertThat(state.displayEntries.map { it.id }).containsExactly("u1", "u2", "u3").inOrder()
    }

    @Test
    fun displayEntries_capAppliesAfterTheUnfinishedFirstSort() {
        // 상한을 먼저 잘랐다면 앞쪽 완료 항목들만 남아 남은 일이 하나도 안 보였을 것이다.
        val entries = listOf(
            revisitEntry(id = "d1", isDone = true),
            revisitEntry(id = "d2", isDone = true),
            revisitEntry(id = "u1", isDone = false),
            revisitEntry(id = "u2", isDone = false),
            revisitEntry(id = "d3", isDone = true),
            revisitEntry(id = "u3", isDone = false),
        )
        val state = revisitState(record = revisitRecord(entries = entries))

        assertThat(state.displayEntries.map { it.id }).containsExactly("u1", "u2", "u3").inOrder()
    }

    @Test
    fun displayEntries_emptyWhenTheDayHadNoEntries() {
        assertThat(revisitState(record = revisitRecord(entries = emptyList())).displayEntries).isEmpty()
    }

    @Test
    fun overflowCount_isZeroAtOrBelowTheCap() {
        val two = (1..2).map { revisitEntry(id = "u$it") }
        val three = (1..3).map { revisitEntry(id = "u$it") }

        // 음수가 되면 "외 -1개" 같은 줄이 그려진다 — 절대 0 아래로 내려가지 않는다.
        assertThat(revisitState(record = revisitRecord(entries = two)).overflowCount).isEqualTo(0)
        assertThat(revisitState(record = revisitRecord(entries = three)).overflowCount).isEqualTo(0)
    }

    @Test
    fun overflowCount_isTotalMinusShown() {
        val entries = (1..6).map { revisitEntry(id = "u$it") }

        assertThat(revisitState(record = revisitRecord(entries = entries)).overflowCount).isEqualTo(3)
    }

    @Test
    fun headline_allDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 3, unfinished = 0)))

        assertThat(state.headline).isEqualTo(uiText(R.string.todo_revisit_headline_all_done, 3))
    }

    @Test
    fun headline_partiallyDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 1, unfinished = 2)))

        // 인자 순서가 (총 개수, 완료 개수)임을 함께 고정한다 — 뒤집히면 "1개 중 3개"가 된다.
        assertThat(state.headline).isEqualTo(uiText(R.string.todo_revisit_headline_partial, 3, 1))
    }

    @Test
    fun headline_noneDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 0, unfinished = 3)))

        assertThat(state.headline).isEqualTo(uiText(R.string.todo_revisit_headline_none_done, 3))
    }

    @Test
    fun headline_emptyDayIsNotCelebrated() {
        // 0개 중 0개 완료는 "다 끝냈어요"가 아니다 — `total > 0` 가드가 지키는 지점.
        val state = revisitState(record = revisitRecord(entries = emptyList()))

        assertThat(state.headline).isEqualTo(uiText(R.string.todo_revisit_headline_none_done, 0))
    }

    @Test
    fun caption_isAnArgFreeLineWheneverThereIsARecord() {
        val branches = listOf(
            doneAndUnfinished(done = 2, unfinished = 0),
            doneAndUnfinished(done = 1, unfinished = 1),
            doneAndUnfinished(done = 0, unfinished = 2),
        )

        branches.forEach { entries ->
            val caption = revisitState(record = revisitRecord(entries = entries)).caption

            assertThat(caption).isInstanceOf(UiText.Res::class.java)
            assertThat((caption as UiText.Res).args).isEmpty()
        }
    }

    @Test
    fun suggestion_namesTheFirstUnfinishedEntry() {
        val state = revisitState(
            record = revisitRecord(
                entries = listOf(
                    revisitEntry(id = "d1", title = "장보기", isDone = true),
                    revisitEntry(id = "u1", title = "설거지", isDone = false),
                    revisitEntry(id = "u2", title = "빨래", isDone = false),
                ),
            ),
        )

        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion, "설거지"))
    }

    @Test
    fun suggestion_allDone_fallsBackToTheGenericLine() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 2, unfinished = 0)))

        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion_fallback))
    }

    @Test
    fun greeting_withName() {
        assertThat(revisitState(userName = "탱글").greeting)
            .isEqualTo(uiText(R.string.todo_revisit_greeting_named, "탱글"))
    }

    @Test
    fun greeting_withoutName() {
        assertThat(revisitState(userName = null).greeting).isEqualTo(uiText(R.string.todo_revisit_greeting))
    }

    @Test
    fun greeting_blankNameIsTreatedAsNoName() {
        assertThat(revisitState(userName = "   ").greeting).isEqualTo(uiText(R.string.todo_revisit_greeting))
    }

    @Test
    fun noRecord_rendersNothingButTheGenericSuggestion() {
        val state = revisitState(phase = RevisitContract.State.Phase.Deciding, record = null)

        assertThat(state.displayEntries).isEmpty()
        assertThat(state.overflowCount).isEqualTo(0)
        assertThat(state.headline).isNull()
        assertThat(state.caption).isNull()
        // suggestion만은 null이 아니라 일반 격려로 떨어진다(record?.firstUnfinishedTitle = null).
        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion_fallback))
    }

    @Test
    fun record_totalAndCompletedCountEntries() {
        val record = revisitRecord(entries = doneAndUnfinished(done = 2, unfinished = 3))

        assertThat(record.total).isEqualTo(5)
        assertThat(record.completed).isEqualTo(2)
    }

    @Test
    fun record_emptyDayHasZeroTotals_andNoUnfinishedTitle() {
        val record = revisitRecord(entries = emptyList())

        assertThat(record.total).isEqualTo(0)
        assertThat(record.completed).isEqualTo(0)
        assertThat(record.firstUnfinishedTitle).isNull()
    }

    @Test
    fun record_firstUnfinishedTitle_isTheFirstNotDoneInInputOrder() {
        val record = revisitRecord(
            entries = listOf(
                revisitEntry(id = "d1", title = "장보기", isDone = true),
                revisitEntry(id = "u1", title = "설거지", isDone = false),
                revisitEntry(id = "u2", title = "빨래", isDone = false),
            ),
        )

        assertThat(record.firstUnfinishedTitle).isEqualTo("설거지")
    }

    @Test
    fun record_firstUnfinishedTitle_isNullWhenEverythingIsDone() {
        val record = revisitRecord(entries = doneAndUnfinished(done = 3, unfinished = 0))

        assertThat(record.firstUnfinishedTitle).isNull()
    }

    private fun doneAndUnfinished(done: Int, unfinished: Int) =
        (1..done).map { revisitEntry(id = "d$it", isDone = true) } +
            (1..unfinished).map { revisitEntry(id = "u$it", isDone = false) }
}
