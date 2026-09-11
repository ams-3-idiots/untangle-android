package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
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
                TaskDto(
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
                TaskDto(id = "t2", title = "빨래", changeType = "edited"),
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
        assertThat(first.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()
        // 항목·하위 단계가 한 맵을 쓰고, unchanged는 키가 없다.
        assertThat(tasks.changes).containsExactly(
            "t1", ChangeType.CREATED,
            "s1", ChangeType.CREATED,
            "t2", ChangeType.EDITED,
        )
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
                tasks = listOf(TaskDto(id = "t1", title = "빨래")),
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
            ChatTurn.Tasks(TurnOutcome.DUMPED, "다 지웠어요", emptyList(), emptyList(), emptyMap()),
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
                tasks = listOf(TaskDto(id = "t1", title = "빨래")),
            ).toChatTurn(),
        ).isInstanceOf(ChatTurn.Unknown::class.java)
    }

    @Test
    fun `toChatTurn keeps the turn on an unknown outcome or changeType`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "regrouped",
            message = "정리했어요",
            tasks = listOf(TaskDto(id = "t1", title = "빨래", changeType = "reordered")),
        ).toChatTurn()

        // 모르는 값은 실패가 아니다 — 목록은 그대로 쓰고 분류만 포기한다.
        assertThat(turn).isInstanceOf(ChatTurn.Tasks::class.java)
        val tasks = turn as ChatTurn.Tasks
        assertThat(tasks.outcome).isEqualTo(TurnOutcome.UNKNOWN)
        assertThat(tasks.changes).isEmpty()
    }

    @Test
    fun `toChatTurn issues distinct ids to an id-less parent and subtasks and marks them CREATED`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "splited",
            message = "이렇게 쪼갰어요",
            tasks = listOf(
                TaskDto(
                    id = null,
                    title = "이사 준비",
                    changeType = "unchanged",
                    subtasks = listOf(
                        SubtaskDto(id = null, title = "박스 사기"),
                        SubtaskDto(id = " ", title = "짐 싸기", changeType = "edited"),
                    ),
                ),
            ),
        ).toChatTurn()

        assertThat(turn).isInstanceOf(ChatTurn.Tasks::class.java)
        val tasks = turn as ChatTurn.Tasks
        val parent = tasks.tasks.single()
        val ids = listOf(parent.id) + parent.subtasks.map { it.id }
        assertThat(ids.filter { it.isBlank() }).isEmpty()
        assertThat(ids.toSet()).hasSize(3)
        // 키가 발급된 id와 어긋나면 화면이 새 항목을 못 찾아 카드가 빈다.
        assertThat(tasks.changes).containsExactly(
            ids[0], ChangeType.CREATED,
            ids[1], ChangeType.CREATED,
            ids[2], ChangeType.CREATED,
        )
    }

    @Test
    fun `toChatTurn maps a dumped turn whose items all lack ids to Tasks, not Unknown`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "dumped",
            message = "적어 뒀어요",
            tasks = listOf(
                TaskDto(id = null, title = "빨래"),
                TaskDto(id = "", title = "장보기", changeType = "created"),
            ),
        ).toChatTurn()

        assertThat(turn).isInstanceOf(ChatTurn.Tasks::class.java)
        val tasks = turn as ChatTurn.Tasks
        assertThat(tasks.outcome).isEqualTo(TurnOutcome.DUMPED)
        assertThat(tasks.tasks.map { it.title }).containsExactly("빨래", "장보기").inOrder()
        val ids = tasks.tasks.map { it.id }
        assertThat(ids.filter { it.isBlank() }).isEmpty()
        assertThat(ids.toSet()).hasSize(2)
        assertThat(tasks.changes).containsExactly(ids[0], ChangeType.CREATED, ids[1], ChangeType.CREATED)
    }

    @Test
    fun `toChatTurn keeps server ids and changeTypes next to newly issued ones`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            outcome = "splited",
            message = "이렇게 쪼갰어요",
            tasks = listOf(
                TaskDto(
                    id = "t1",
                    title = "이사 준비",
                    changeType = "edited",
                    subtasks = listOf(
                        SubtaskDto(id = "s1", title = "박스 사기", changeType = "unchanged"),
                        SubtaskDto(id = null, title = "짐 싸기", changeType = "unchanged"),
                    ),
                ),
                TaskDto(id = "t2", title = "빨래"),
            ),
        ).toChatTurn()

        val tasks = turn as ChatTurn.Tasks
        assertThat(tasks.tasks.map { it.id }).containsExactly("t1", "t2").inOrder()
        val (kept, issued) = tasks.tasks.first().subtasks.map { it.id }
        assertThat(kept).isEqualTo("s1")
        assertThat(issued).isNotEmpty()
        assertThat(issued).isNotIn(listOf("t1", "t2", "s1"))
        assertThat(tasks.changes).containsExactly("t1", ChangeType.EDITED, issued, ChangeType.CREATED)
    }

    @Test
    fun `toChatTurn drops only the items missing a title and leaves no change key for them`() {
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(
                TaskDto(id = null, title = null, changeType = "created"),
                TaskDto(id = "t1", title = "   ", changeType = "edited"),
                TaskDto(
                    id = "t2",
                    title = "살아남는 항목",
                    subtasks = listOf(
                        SubtaskDto(id = null, title = null),
                        SubtaskDto(id = "s2", title = "살아남는 단계"),
                    ),
                ),
            ),
        ).toChatTurn()

        val tasks = (turn as ChatTurn.Tasks).tasks
        assertThat(tasks.map { it.id }).containsExactly("t2")
        assertThat(tasks.single().subtasks.map { it.id }).containsExactly("s2")
        assertThat(turn.changes).isEmpty()
    }

    @Test
    fun `toChatTurn falls back to Unknown when every item is dropped`() {
        // non-empty였는데 전부 버려졌다 = 그릴 목록이 없다. 빈 스냅샷(전부 삭제)과 구분해야 한다.
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(TaskDto(id = null, title = null), TaskDto(id = "t1", title = "")),
        ).toChatTurn()

        assertThat(turn).isEqualTo(ChatTurn.Unknown("정리했어요"))
    }

    @Test
    fun `toChatTurn does not enforce server length limits`() {
        val longTitle = "가".repeat(140)
        val turn = ChatTurnResponse(
            type = "tasks",
            message = "정리했어요",
            tasks = listOf(TaskDto(id = "t1", title = longTitle)),
        ).toChatTurn()

        // 길이 검증은 서버 몫 — 클라이언트가 자르거나 버리면 사용자가 적은 것이 조용히 사라진다.
        assertThat((turn as ChatTurn.Tasks).tasks.single().title).isEqualTo(longTitle)
    }

    @Test
    fun `toRequestDto carries the subtasks, defaults and optional metadata onto the wire`() {
        val dto = Task(
            id = "t1",
            title = "이사 준비",
            remindAt = "2026-09-11T09:00:00Z",
            estimatedMinutes = 120,
            subtasks = listOf(
                Subtask(id = "s1", title = "박스 사기"),
                Subtask(id = "s2", title = "짐 싸기"),
            ),
        ).toRequestDto()

        assertThat(dto.id).isEqualTo("t1")
        assertThat(dto.title).isEqualTo("이사 준비")
        assertThat(dto.description).isEqualTo("") // 없으면 빈 문자열(서버 계약)
        assertThat(dto.remindAt).isEqualTo("2026-09-11T09:00:00Z")
        assertThat(dto.estimatedMinutes).isEqualTo(120)
        assertThat(dto.subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(dto.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()

        val bare = Task(id = "t2", title = "빨래", description = "흰옷").toRequestDto()
        assertThat(bare.description).isEqualTo("흰옷")
        assertThat(bare.remindAt).isNull()
        assertThat(bare.estimatedMinutes).isNull()
        assertThat(bare.subtasks).isEmpty()
    }
}
