package com.untangle.feature.todo.presentation.revisit

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.revisitEntry
import com.untangle.feature.todo.revisitRecord
import com.untangle.feature.todo.revisitState
import org.junit.Test

/** 사용자가 실제로 보는 **문장 그대로**를 고정한다 — 표현식 재구현이 아니라 리터럴 대조여야 한다. */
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

        // 음수가 되면 "외 -1개" 같은 줄이 그려진다.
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

        assertThat(state.headline).isEqualTo("3개 다 끝냈어요!")
    }

    @Test
    fun headline_partiallyDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 1, unfinished = 2)))

        assertThat(state.headline).isEqualTo("3개 중 1개를 끝냈어요!")
    }

    @Test
    fun headline_noneDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 0, unfinished = 3)))

        assertThat(state.headline).isEqualTo("어제는 3개를 적어두셨어요")
    }

    @Test
    fun headline_emptyDayIsNotCelebrated() {
        // 0개 중 0개 완료는 "다 끝냈어요"가 아니다 — total > 0 가드가 지키는 지점.
        val state = revisitState(record = revisitRecord(entries = emptyList()))

        assertThat(state.headline).isEqualTo("어제는 0개를 적어두셨어요")
    }

    @Test
    fun caption_allDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 2, unfinished = 0)))

        assertThat(state.caption).isEqualTo("완벽한 하루였어요")
    }

    @Test
    fun caption_partiallyDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 1, unfinished = 1)))

        assertThat(state.caption).isEqualTo("꾸준히 잘하고 있어요")
    }

    @Test
    fun caption_noneDone() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 0, unfinished = 2)))

        assertThat(state.caption).isEqualTo("오늘 다시 시작하면 돼요")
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

        assertThat(state.suggestion)
            .isEqualTo("어제 남은 '설거지'부터 가볍게 시작해볼까요? 잘게 쪼개면 훨씬 쉬워요.")
        assertThat(state.suggestion).doesNotContain("빨래")
    }

    @Test
    fun suggestion_allDone_fallsBackToTheGenericLine() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 2, unfinished = 0)))

        assertThat(state.suggestion).isEqualTo("어제처럼 오늘도 가볍게 시작해볼까요?")
    }

    @Test
    fun greeting_withName() {
        assertThat(revisitState(userName = "탱글").greeting).isEqualTo("다시 만나서 반가워요,\n탱글님")
    }

    @Test
    fun greeting_withoutName() {
        assertThat(revisitState(userName = null).greeting).isEqualTo("다시 만나서 반가워요")
    }

    @Test
    fun greeting_blankNameIsTreatedAsNoName() {
        assertThat(revisitState(userName = "   ").greeting).isEqualTo("다시 만나서 반가워요")
    }

    @Test
    fun noRecord_rendersNothingButTheGenericSuggestion() {
        val state = revisitState(phase = RevisitContract.State.Phase.Deciding, record = null)

        assertThat(state.displayEntries).isEmpty()
        assertThat(state.overflowCount).isEqualTo(0)
        assertThat(state.headline).isEmpty()
        assertThat(state.caption).isEmpty()
        // suggestion만은 빈 문자열이 아니라 일반 격려로 떨어진다.
        assertThat(state.suggestion).isEqualTo("어제처럼 오늘도 가볍게 시작해볼까요?")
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
