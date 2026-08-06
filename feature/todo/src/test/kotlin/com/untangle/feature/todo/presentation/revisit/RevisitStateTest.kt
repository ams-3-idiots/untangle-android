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
 * Revisit 화면의 순수 파생값 (#141) — ViewModel도 컴포저블도 문구를 조립하지 않으므로 분기와 인자를
 * 여기서 고정한다.
 *
 * ⚠️ 문구가 리소스로 옮겨간 뒤(#229) 이 단언들이 고정하는 것은 **어떤 인자가 실리는가**지 **어떤
 * 문장인가**가 아니다: 라이브러리 모듈의 JVM 유닛 테스트는 값이 비어 있는 스텁 `R.jar`를 타서 모든
 * `R.string.*`이 `0`이라, 인자 모양이 같은 두 분기(예: headline의 "전부 완료" ↔ "하나도 못 함", 인자
 * 없는 caption 3분기)는 서로 구별되지 않는다. 그래도 남는 값은 작지 않다 — `total`을 넣을 자리에
 * `completed`를 넣는 종류의 실수는 그대로 잡힌다. 실제 문장 대조는 화면 검증(verify-screen) 몫이다.
 *
 * 목록 정책([RevisitContract.State.displayEntries]/`overflowCount`)도 presentation 소관이라 여기
 * 있다 — 도메인 `RevisitRecord`는 상한을 모른다. 그 `RevisitRecord`의 파생 프로퍼티(total /
 * completed / firstUnfinishedTitle)는 위 문구들의 소재라 같은 파일 끝에서 함께 고정한다.
 */
class RevisitStateTest {

    // ---- displayEntries (미완료 우선 → 상한 3) ----

    @Test
    fun displayEntries_putUnfinishedFirst() {
        // 회고의 목적이 "오늘 이어서 할 것"을 집어주는 것이라 남은 일이 먼저 보여야 한다.
        val done = revisitEntry(id = "d1", isDone = true)
        val unfinished = revisitEntry(id = "u1", isDone = false)
        val state = revisitState(record = revisitRecord(entries = listOf(done, unfinished)))

        assertThat(state.displayEntries).containsExactly(unfinished, done).inOrder()
    }

    @Test
    fun displayEntries_keepInputOrderWithinTheSameDoneState() {
        // 안정 정렬 — 같은 완료 상태끼리는 DAO 순서(중요도→실행 순서)가 보존된다.
        val u1 = revisitEntry(id = "u1", isDone = false)
        val u2 = revisitEntry(id = "u2", isDone = false)
        val d1 = revisitEntry(id = "d1", isDone = true)
        val d2 = revisitEntry(id = "d2", isDone = true)
        val state = revisitState(record = revisitRecord(entries = listOf(d1, u1, d2, u2)))

        assertThat(state.displayEntries.take(2)).containsExactly(u1, u2).inOrder()
        assertThat(state.displayEntries[2]).isEqualTo(d1) // 완료 그룹도 입력 순서 유지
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

    // ---- overflowCount ("외 N개") ----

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

    // ---- headline (전부 완료 / 일부 완료 / 0개 완료) ----
    //
    // "일부 완료"만 인자가 둘이라 나머지 둘과 구별된다. "전부 완료"↔"하나도 못 함"은 스텁 R 아래에서
    // 같은 값(`Res(0, [total])`)이라 갈리지 않는다 — 여기서 고정되는 것은 실리는 수치다.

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
        // 0개 중 0개 완료는 "다 끝냈어요"가 아니다 — total > 0 가드가 지키는 지점. 그 가드가 어느
        // 분기로 떨어지는지는 스텁 R로 갈리지 않으므로, 여기서 남는 단언은 실리는 수치(0)다.
        val state = revisitState(record = revisitRecord(entries = emptyList()))

        assertThat(state.headline).isEqualTo(uiText(R.string.todo_revisit_headline_none_done, 0))
    }

    // ---- caption (headline과 같은 3분기, 실패감 없는 톤) ----

    @Test
    fun caption_isAnArgFreeLineWheneverThereIsARecord() {
        // 세 분기 전부 인자 없는 리소스라 스텁 R 아래에서는 서로 구별되지 않는다 — 분기별 문장은
        // 화면 검증 몫이고, 여기서 고정할 수 있는 것은 "기록이 있으면 인자 없는 한 줄이 나온다"까지다.
        val branches = listOf(
            doneAndUnfinished(done = 2, unfinished = 0), // 전부 완료
            doneAndUnfinished(done = 1, unfinished = 1), // 일부 완료
            doneAndUnfinished(done = 0, unfinished = 2), // 하나도 못 함
        )

        branches.forEach { entries ->
            val caption = revisitState(record = revisitRecord(entries = entries)).caption

            assertThat(caption).isInstanceOf(UiText.Res::class.java)
            assertThat((caption as UiText.Res).args).isEmpty()
        }
    }

    // ---- suggestion (남은 일 / 전부 완료) ----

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

        // 아무 미완료가 아니라 **첫** 미완료를 집는다(뒤엣것을 집으면 우선순위가 뒤집힌다).
        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion, "설거지"))
    }

    @Test
    fun suggestion_allDone_fallsBackToTheGenericLine() {
        val state = revisitState(record = revisitRecord(entries = doneAndUnfinished(done = 2, unfinished = 0)))

        // 폴백은 인자가 없다 — 제목을 실어 보내는 분기와 여기서 갈린다.
        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion_fallback))
    }

    // ---- greeting ----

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
        // 공백뿐인 이름으로 "  님"이 되지 않도록 — takeIf { it.isNotBlank() }. 이름을 싣는 분기와는
        // 인자 유무로 갈린다.
        assertThat(revisitState(userName = "   ").greeting).isEqualTo(uiText(R.string.todo_revisit_greeting))
    }

    // ---- record == null (Deciding / Skip) ----

    @Test
    fun noRecord_rendersNothingButTheGenericSuggestion() {
        // 판정 전(Deciding)·Skip 상태 — 카드가 그려지지 않으므로 요약 문구는 아예 없다(null).
        val state = revisitState(phase = RevisitContract.State.Phase.Deciding, record = null)

        assertThat(state.displayEntries).isEmpty()
        assertThat(state.overflowCount).isEqualTo(0)
        assertThat(state.headline).isNull()
        assertThat(state.caption).isNull()
        // suggestion만은 null이 아니라 일반 격려로 떨어진다(record?.firstUnfinishedTitle = null).
        assertThat(state.suggestion).isEqualTo(uiText(R.string.todo_revisit_suggestion_fallback))
    }

    // ---- RevisitRecord 파생 프로퍼티 (위 문구들의 소재) ----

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

    /** 완료 [done]개 뒤에 미완료 [unfinished]개 — 개수만 중요한 문구 테스트용. */
    private fun doneAndUnfinished(done: Int, unfinished: Int) =
        (1..done).map { revisitEntry(id = "d$it", isDone = true) } +
            (1..unfinished).map { revisitEntry(id = "u$it", isDone = false) }
}
