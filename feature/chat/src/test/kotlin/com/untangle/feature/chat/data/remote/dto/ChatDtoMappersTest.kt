package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SessionSubtaskInput
import com.untangle.feature.chat.domain.model.SessionTaskInput
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.taskEntity
import org.junit.Test

class ChatDtoMappersTest {

    @Test
    fun `toImportanceOrLow maps 1-2-3 and falls back to LOW for null and unknown`() {
        assertThat(1.toImportanceOrLow()).isEqualTo(Importance.HIGH)
        assertThat(2.toImportanceOrLow()).isEqualTo(Importance.MEDIUM)
        assertThat(3.toImportanceOrLow()).isEqualTo(Importance.LOW)
        // DIVERGENCE: fromCode null→MEDIUM vs toImportanceOrLow null→LOW (see TaskMapperTest).
        assertThat(null.toImportanceOrLow()).isEqualTo(Importance.LOW)
        assertThat(7.toImportanceOrLow()).isEqualTo(Importance.LOW)
    }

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
        assertThat(nullTitle.importance).isEqualTo(Importance.LOW)
        assertThat(nullTitle.estimatedMinutes).isNull()
    }

    @Test
    fun `toTask lifts the due, reminder and sourceExcerpt fields the mapper used to drop`() {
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
        val absent = TaskDraftDto(title = "제목").toTask()
        assertThat(absent.dueDate).isNull()
        assertThat(absent.dueTime).isNull()
        assertThat(absent.reminderMinutesBefore).isNull()
        assertThat(absent.sourceExcerpt).isNull()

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

    @Test
    fun `toChatTurn maps a chat turn and defaults missing options to an empty list`() {
        val turn = ChatTurnResponse(type = "chat", message = "어떤 일부터 할까요?").toChatTurn()

        assertThat(turn).isEqualTo(ChatTurn.Chat("어떤 일부터 할까요?", emptyList()))

        val withOptions = ChatTurnResponse(
            type = "chat",
            message = "언제까지?",
            options = listOf("오늘", "내일"),
        ).toChatTurn()
        assertThat((withOptions as ChatTurn.Chat).options).containsExactly("오늘", "내일").inOrder()
    }

    @Test
    fun `toChatTurn maps a tasks turn with its subtasks, metadata and array order`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "splited",
            message = "이렇게 쪼갰어요",
            tasks = listOf(
                SessionTaskDto(
                    id = "t1",
                    title = "이사 준비",
                    description = "주말까지",
                    remindAt = "2026-09-11T09:00:00Z",
                    estimatedMinutes = 120,
                    changeType = "created",
                    subtasks = listOf(
                        SubtaskDto(id = "s1", title = "박스 사기", changeType = "created"),
                        SubtaskDto(id = "s2", title = "짐 싸기", changeType = "unchanged"),
                    ),
                ),
                SessionTaskDto(id = "t2", title = "빨래", changeType = "edited"),
            ),
        ).toChatTurn()

        assertThat(turn).isInstanceOf(ChatTurn.Tasks::class.java)
        val tasks = turn as ChatTurn.Tasks
        assertThat(tasks.outcome).isEqualTo(TurnOutcome.SPLIT)
        assertThat(tasks.message).isEqualTo("이렇게 쪼갰어요")
        // 배열 순서 = 실행 순서 — 재정렬하면 서버가 정한 순서를 잃는다.
        assertThat(tasks.tasks.map { it.id }).containsExactly("t1", "t2").inOrder()
        val first = tasks.tasks.first()
        assertThat(first.description).isEqualTo("주말까지")
        assertThat(first.remindAt).isEqualTo("2026-09-11T09:00:00Z")
        assertThat(first.estimatedMinutes).isEqualTo(120)
        assertThat(first.changeType).isEqualTo(ChangeType.CREATED)
        assertThat(first.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()
        assertThat(first.subtasks.map { it.changeType })
            .containsExactly(ChangeType.CREATED, ChangeType.UNCHANGED).inOrder()
        assertThat(tasks.tasks[1].changeType).isEqualTo(ChangeType.EDITED)
        assertThat(tasks.tasks[1].description).isEqualTo("")
        assertThat(tasks.tasks[1].subtasks).isEmpty()
    }

    @Test
    fun `toChatTurn maps a missing or unknown type to Unknown`() {
        assertThat(ChatTurnResponse(type = null, message = "뭐라도").toChatTurn())
            .isEqualTo(ChatTurn.Unknown("뭐라도"))
        // 다른 필드 유무로 종류를 추론하지 않는다 — tasks가 실려도 type이 모르는 값이면 Unknown이다.
        assertThat(
            ChatTurnResponse(
                type = "plan",
                message = "뭐라도",
                tasks = listOf(SessionTaskDto(id = "t1", title = "빨래")),
            ).toChatTurn(),
        ).isEqualTo(ChatTurn.Unknown("뭐라도"))
    }

    @Test
    fun `toChatTurn distinguishes null tasks from an empty snapshot`() {
        // null = 목록이 없는 응답. 이걸 빈 스냅샷으로 접으면 기기의 할 일이 지워진다.
        assertThat(ChatTurnResponse(type = "tasks", message = "정리했어요", tasks = null).toChatTurn())
            .isEqualTo(ChatTurn.Unknown("정리했어요"))

        val emptySnapshot = ChatTurnResponse(
            type = "tasks",
            outcome = "dumped",
            message = "다 지웠어요",
            tasks = emptyList(),
        ).toChatTurn()
        assertThat(emptySnapshot).isEqualTo(
            ChatTurn.Tasks(TurnOutcome.DUMPED, "다 지웠어요", emptyList(), emptyList()),
        )
    }

    @Test
    fun `toChatTurn maps a missing or blank message to Unknown (no empty bubble)`() {
        assertThat(ChatTurnResponse(type = "chat", message = null).toChatTurn())
            .isInstanceOf(ChatTurn.Unknown::class.java)
        assertThat(
            ChatTurnResponse(
                type = "tasks",
                message = "   ",
                tasks = listOf(SessionTaskDto(id = "t1", title = "빨래")),
            ).toChatTurn(),
        ).isInstanceOf(ChatTurn.Unknown::class.java)
    }

    @Test
    fun `toChatTurn keeps the turn on an unknown outcome or changeType`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "regrouped",
            message = "정리했어요",
            tasks = listOf(SessionTaskDto(id = "t1", title = "빨래", changeType = "reordered")),
        ).toChatTurn()

        // 모르는 값은 실패가 아니다 — 목록은 그대로 쓰고 분류만 포기한다.
        assertThat(turn).isInstanceOf(ChatTurn.Tasks::class.java)
        val tasks = turn as ChatTurn.Tasks
        assertThat(tasks.outcome).isEqualTo(TurnOutcome.UNKNOWN)
        assertThat(tasks.tasks.single().changeType).isEqualTo(ChangeType.UNCHANGED)
    }

    @Test
    fun `toChatTurn drops only the items missing an id or title`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(
                SessionTaskDto(id = null, title = "id 없음"),
                SessionTaskDto(id = "t1", title = "   "),
                SessionTaskDto(
                    id = "t2",
                    title = "살아남는 항목",
                    subtasks = listOf(
                        SubtaskDto(id = "s1", title = null),
                        SubtaskDto(id = "s2", title = "살아남는 단계"),
                    ),
                ),
            ),
        ).toChatTurn()

        val tasks = (turn as ChatTurn.Tasks).tasks
        assertThat(tasks.map { it.id }).containsExactly("t2")
        assertThat(tasks.single().subtasks.map { it.id }).containsExactly("s2")
    }

    @Test
    fun `toChatTurn falls back to Unknown when every item is dropped`() {
        // non-empty였는데 전부 버려졌다 = 그릴 목록이 없다. 빈 스냅샷(전부 삭제)과 구분해야 한다.
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(SessionTaskDto(id = null, title = null), SessionTaskDto(id = "t1", title = "")),
        ).toChatTurn()

        assertThat(turn).isEqualTo(ChatTurn.Unknown("정리했어요"))
    }

    @Test
    fun `toChatTurn does not enforce server length limits`() {
        val longTitle = "가".repeat(140)
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(SessionTaskDto(id = "t1", title = longTitle)),
        ).toChatTurn()

        // 길이 검증은 서버 몫 — 클라이언트가 자르거나 버리면 사용자가 적은 것이 조용히 사라진다.
        assertThat((turn as ChatTurn.Tasks).tasks.single().title).isEqualTo(longTitle)
    }

    @Test
    fun `toRequestDto carries the subtasks, defaults and optional metadata onto the wire`() {
        val dto = SessionTaskInput(
            id = "t1",
            title = "이사 준비",
            remindAt = "2026-09-11T09:00:00Z",
            estimatedMinutes = 120,
            subtasks = listOf(
                SessionSubtaskInput(id = "s1", title = "박스 사기"),
                SessionSubtaskInput(id = "s2", title = "짐 싸기"),
            ),
        ).toRequestDto()

        assertThat(dto.id).isEqualTo("t1")
        assertThat(dto.title).isEqualTo("이사 준비")
        assertThat(dto.description).isEqualTo("") // 없으면 빈 문자열(서버 계약)
        assertThat(dto.remindAt).isEqualTo("2026-09-11T09:00:00Z")
        assertThat(dto.estimatedMinutes).isEqualTo(120)
        assertThat(dto.subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(dto.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()

        val bare = SessionTaskInput(id = "t2", title = "빨래", description = "흰옷").toRequestDto()
        assertThat(bare.description).isEqualTo("흰옷")
        assertThat(bare.remindAt).isNull()
        assertThat(bare.estimatedMinutes).isNull()
        assertThat(bare.subtasks).isEmpty()
    }
}
