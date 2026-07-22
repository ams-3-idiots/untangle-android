package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.taskEntity
import org.junit.Test

/**
 * Tier 1 — the AI co-planning ACL in `data/remote/dto/ChatDtoMappers.kt` (mock-free): defensive
 * all-nullable server DTOs → non-null feature domain. Pins the load-bearing behaviors: the AI-default
 * LOW importance fallback, blank-memo→null, empty-list defaults, and — critically — that
 * `DecomposeResponse.items` **null is preserved** (the question-turn vs decompose-turn signal).
 */
class ChatDtoMappersTest {

    // ---- Int?.toImportanceOrLow() -------------------------------------------------------------

    @Test
    fun `toImportanceOrLow maps 1-2-3 and falls back to LOW for null and unknown`() {
        assertThat(1.toImportanceOrLow()).isEqualTo(Importance.HIGH)
        assertThat(2.toImportanceOrLow()).isEqualTo(Importance.MEDIUM)
        assertThat(3.toImportanceOrLow()).isEqualTo(Importance.LOW)
        // DIVERGENCE: fromCode null→MEDIUM vs toImportanceOrLow null→LOW (see TaskMapperTest).
        assertThat(null.toImportanceOrLow()).isEqualTo(Importance.LOW)
        assertThat(7.toImportanceOrLow()).isEqualTo(Importance.LOW)
    }

    // ---- TaskDraftDto.toTask() ----------------------------------------------------------------

    @Test
    fun `toTask lifts a populated draft into the domain task`() {
        val task = TaskDraftDto(
            title = "치과 예약하기",
            memo = "오후에",
            importance = 1,
            estimatedMinutes = 15,
        ).toTask()
        assertThat(task.title).isEqualTo("치과 예약하기")
        assertThat(task.memo).isEqualTo("오후에")
        assertThat(task.importance).isEqualTo(Importance.HIGH)
        assertThat(task.estimatedMinutes).isEqualTo(15)
    }

    @Test
    fun `toTask maps a blank memo to null and a null title to empty`() {
        val blankMemo = TaskDraftDto(title = "제목", memo = "   ").toTask()
        assertThat(blankMemo.memo).isNull()

        val emptyMemo = TaskDraftDto(title = "제목", memo = "").toTask()
        assertThat(emptyMemo.memo).isNull()

        val nullTitle = TaskDraftDto(title = null).toTask()
        assertThat(nullTitle.title).isEqualTo("")
        // A null importance code follows the AI default → LOW.
        assertThat(nullTitle.importance).isEqualTo(Importance.LOW)
        assertThat(nullTitle.estimatedMinutes).isNull()
    }

    @Test
    fun `toTask lifts the due, reminder and sourceExcerpt fields the mapper used to drop`() {
        // #157: 예전에는 이 4개가 매퍼에서 버려져 AI가 채운 값이 DB 컬럼(#95)에 닿지 못했다.
        val task = TaskDraftDto(
            title = "치과 예약하기",
            dueDate = "2026-07-25",
            dueTime = "14:30",
            reminderMinutesBefore = 30,
            sourceExcerpt = "다음 주에 치과 예약해야 하는데",
        ).toTask()
        assertThat(task.dueDate).isEqualTo("2026-07-25")
        assertThat(task.dueTime).isEqualTo("14:30")
        assertThat(task.reminderMinutesBefore).isEqualTo(30)
        assertThat(task.sourceExcerpt).isEqualTo("다음 주에 치과 예약해야 하는데")
    }

    @Test
    fun `toTask keeps a server null null and maps blank due-excerpt strings to null`() {
        // 서버가 키를 아예 안 주는 경우 → 도메인도 null (담기 시 sourceExcerpt는 rawInput 폴백).
        val absent = TaskDraftDto(title = "제목").toTask()
        assertThat(absent.dueDate).isNull()
        assertThat(absent.dueTime).isNull()
        assertThat(absent.reminderMinutesBefore).isNull()
        assertThat(absent.sourceExcerpt).isNull()

        // 빈 문자열은 "값 없음"이지 빈 마감일이 아니다 — memo의 방어 관례를 승계한다.
        val blank = TaskDraftDto(
            title = "제목",
            dueDate = "",
            dueTime = "   ",
            sourceExcerpt = " ",
        ).toTask()
        assertThat(blank.dueDate).isNull()
        assertThat(blank.dueTime).isNull()
        assertThat(blank.sourceExcerpt).isNull()
    }

    // ---- DumpResponse.toDumpResult() ----------------------------------------------------------

    @Test
    fun `toDumpResult threads the sessionId, maps tasks, and defaults null assistantText to empty`() {
        val result = DumpResponse(
            tasks = listOf(TaskDraftDto(title = "A"), TaskDraftDto(title = "B")),
            assistantText = null,
        ).toDumpResult(sessionId = "sess-1")
        assertThat(result.sessionId).isEqualTo("sess-1")
        assertThat(result.tasks.map { it.title }).containsExactly("A", "B").inOrder()
        assertThat(result.assistantText).isEqualTo("")
    }

    @Test
    fun `toDumpResult treats null tasks as an empty list`() {
        val result = DumpResponse(tasks = null, assistantText = "없어요").toDumpResult(sessionId = null)
        assertThat(result.tasks).isEmpty()
        assertThat(result.sessionId).isNull()
        assertThat(result.assistantText).isEqualTo("없어요")
    }

    // ---- SingleAddResponse.toSingleAddResult() ------------------------------------------------

    @Test
    fun `toSingleAddResult maps a present task and preserves a null task`() {
        val withTask = SingleAddResponse(task = TaskDraftDto(title = "하나"), assistantText = "정리")
            .toSingleAddResult(sessionId = "s")
        assertThat(withTask.task?.title).isEqualTo("하나")
        assertThat(withTask.sessionId).isEqualTo("s")
        assertThat(withTask.assistantText).isEqualTo("정리")

        val noTask = SingleAddResponse(task = null, assistantText = null).toSingleAddResult(sessionId = "s")
        assertThat(noTask.task).isNull()
        assertThat(noTask.assistantText).isEqualTo("")
    }

    // ---- DecomposeResponse.toDecomposeResult() ------------------------------------------------

    @Test
    fun `toDecomposeResult PRESERVES null items (the question-turn signal)`() {
        val question = DecomposeResponse(
            sessionId = "d1",
            items = null,
            options = listOf("오늘", "내일"),
            assistantText = "언제까지?",
        ).toDecomposeResult()
        assertThat(question.items).isNull() // question turn — NOT collapsed to emptyList
        assertThat(question.options).containsExactly("오늘", "내일").inOrder()
        assertThat(question.sessionId).isEqualTo("d1")
        assertThat(question.assistantText).isEqualTo("언제까지?")
    }

    @Test
    fun `toDecomposeResult maps a decompose turn with steps, firstStep, and empty option-default`() {
        val decompose = DecomposeResponse(
            sessionId = null,
            items = listOf(TaskDraftDto(title = "1단계"), TaskDraftDto(title = "2단계")),
            options = null,
            firstStep = TaskDraftDto(title = "여기서 시작"),
            assistantText = "이렇게 쪼갰어요",
        ).toDecomposeResult()
        assertThat(decompose.items?.map { it.title }).containsExactly("1단계", "2단계").inOrder()
        assertThat(decompose.firstStep?.title).isEqualTo("여기서 시작")
        assertThat(decompose.options).isEmpty() // null options → empty list
        assertThat(decompose.sessionId).isEqualTo("") // null sessionId → "" (orEmpty)
    }

    // ---- SuggestResponse.toSuggestResult() ----------------------------------------------------

    @Test
    fun `toSuggestResult flattens the nested nowTask`() {
        val result = SuggestResponse(
            nowTask = NowTaskDto(title = "설거지", firstStep = "그릇 담그기", reason = "가장 급해요"),
            assistantText = "이걸 추천해요",
        ).toSuggestResult(sessionId = "s9")
        assertThat(result.sessionId).isEqualTo("s9")
        assertThat(result.nowTaskTitle).isEqualTo("설거지")
        assertThat(result.nowTaskReason).isEqualTo("가장 급해요")
        assertThat(result.nowTaskFirstStep).isEqualTo("그릇 담그기")
        assertThat(result.assistantText).isEqualTo("이걸 추천해요")
    }

    @Test
    fun `toSuggestResult tolerates a missing nowTask (declined pick)`() {
        val result = SuggestResponse(nowTask = null, assistantText = null).toSuggestResult(sessionId = null)
        assertThat(result.nowTaskTitle).isNull()
        assertThat(result.nowTaskReason).isEqualTo("")
        assertThat(result.nowTaskFirstStep).isNull()
        assertThat(result.assistantText).isEqualTo("")
    }

    // ---- TaskEntity.toTodayTaskDto() ----------------------------------------------------------

    @Test
    fun `toTodayTaskDto passes the raw importance code through and stamps the done flag`() {
        val entity = taskEntity(
            id = "uuid-1",
            title = "빨래",
            memo = "흰옷",
            importance = 2, // raw wire code — NOT the domain enum
            estimatedMinutes = 40,
        )
        val dto = entity.toTodayTaskDto(done = true)
        assertThat(dto.clientTaskId).isEqualTo("uuid-1")
        assertThat(dto.title).isEqualTo("빨래")
        assertThat(dto.done).isTrue()
        assertThat(dto.importance).isEqualTo(2)
        assertThat(dto.estimatedMinutes).isEqualTo(40)
        assertThat(dto.memo).isEqualTo("흰옷")
    }
}
