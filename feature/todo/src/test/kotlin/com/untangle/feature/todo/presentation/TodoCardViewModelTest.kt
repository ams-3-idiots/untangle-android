package com.untangle.feature.todo.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.RenegotiationChoice
import com.untangle.feature.todo.presentation.contract.state.PickSheetUiState
import com.untangle.feature.todo.presentation.contract.state.RenegotiateSheetUiState
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodoCardViewModelTest {

    private val todoRepository = mockk<TodoRepository>(relaxed = true)
    private val toggleTodo = mockk<ToggleTodoUseCase>(relaxed = true)
    private val cardState = MutableStateFlow(HomeCardState.Derived)
    private val analytics = RecordingAnalyticsHelper()
    private val checkFeedbackDue = mockk<CheckFeedbackDueUseCase>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // relaxed 목은 String? 에 "" 를 돌려줘 부모가 완료된 것으로 읽힌다 — 기본은 "부모 완료 없음".
        coEvery { toggleTodo(any<String>(), any()) } returns null
        coEvery { toggleTodo(any<Todo>()) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `완료하면 다음이 지금이 되고 다음은 비워진다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 화면이 들고 있던 다음이 지금이 되고, 새 다음은 다음 방출에서 파생된다.
        coVerify(exactly = 1) { todoRepository.setNowNext("p2", null, null) }
        coVerify(exactly = 1) { toggleTodo(match<Todo> { it.id == "p1" }) }
    }

    @Test
    fun `다음이 없을 때 완료하면 지금도 비워져 다음 방출에서 파생된다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        coVerify(exactly = 1) { todoRepository.setNowNext(null, null, null) }
    }

    @Test
    fun `하위 작업이 지금이면 그 하위 행을 쓴다`() = runTest {
        val parent = todo(id = "p1", subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(parent)

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 부모를 쓰면 하위 하나를 끝낸 것이 할 일 전체를 끝낸 것이 된다.
        coVerify(exactly = 1) { toggleTodo("s1", currentlyDone = false) }
        coVerify(exactly = 0) { toggleTodo(any<Todo>()) }
    }

    @Test
    fun `마지막 하위를 완료해 부모까지 완료되면 부모의 완료 이벤트도 전이 전 값으로 찍는다`() = runTest {
        val parent = todo(id = "p1", estimatedMinutes = 30, subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(parent)
        coEvery { toggleTodo("s1", currentlyDone = false) } returns "p1"

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        val events = analytics.ofType("task_status_changed")
        assertThat(events.map { it["task_id"] }).containsExactly("s1", "p1")
        val parentEvent = events.first { it["task_id"] == "p1" }
        assertThat(parentEvent["from"]).isEqualTo("active")
        assertThat(parentEvent["to"]).isEqualTo("done")
        assertThat(parentEvent["subtask_count"]).isEqualTo(1)
        // 카드에서 끝낸 마지막 하위로 완료된 부모도 카드 완료다.
        assertThat(parentEvent["source"]).isEqualTo("card")
    }

    @Test
    fun `Room 쓰기가 실패하면 덮어쓰기 값이 직전 값으로 돌아간다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(
            nowActionId = "p1",
            nextActionId = "p2",
            nextOrigin = NextOrigin.SENT_BACK,
        )
        coEvery { toggleTodo(any<Todo>()) } throws RuntimeException("write failed")
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 되돌리지 않으면 완료되지 않은 행동이 다음 자리로 밀린 채 남는다.
        coVerify(exactly = 1) { todoRepository.setNowNext("p1", "p2", NextOrigin.SENT_BACK) }
    }

    @Test
    fun `교환하면 두 id가 바뀌고 출처가 뒤로 보냄이다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        // 맞바꿈과 뒤로 보내진 행동의 횟수 +1 이 한 번의 쓰기다.
        coVerify(exactly = 1) { todoRepository.setNowNext("p2", "p1", NextOrigin.SENT_BACK, mapOf("p1" to 1)) }
    }

    @Test
    fun `다음이 없으면 교환을 받지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        coVerify(exactly = 0) { todoRepository.setNowNext(any(), any(), any(), any()) }
    }

    @Test
    fun `고르기는 지금을 건드리지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"), todo(id = "p3"))

        vm.handleIntent(TodoContract.Intent.PickNext("p3"))

        // 저장된 지금이 비어 있으면 비운 채로 다시 쓴다 — 화면이 파생으로 들고 있던 값을 적으면
        // 고르기가 지금까지 고정해 버린다.
        coVerify(exactly = 1) { todoRepository.setNowNext(null, "p3", NextOrigin.PICKED) }
    }

    @Test
    fun `저장된 지금이 있으면 고르기가 그 값을 그대로 다시 쓴다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(nowActionId = "p2")
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"), todo(id = "p3"))

        vm.handleIntent(TodoContract.Intent.PickNext("p3"))

        coVerify(exactly = 1) { todoRepository.setNowNext("p2", "p3", NextOrigin.PICKED) }
    }

    @Test
    fun `고른 행동이 지금과 같으면 쓰지 않고 시트만 닫는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        vm.handleIntent(TodoContract.Intent.PickNext("p1"))

        coVerify(exactly = 0) { todoRepository.setNowNext(any(), any(), any(), any()) }
        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `시트는 세트를 펼치거나 단독을 고르고 둘 중 하나만 남는다`() = runTest {
        // s1 이 지금이라 p1 은 s2 를 고를 세트로 남는다.
        val set = todo(
            id = "p1",
            subtasks = listOf(subtask(id = "s1", parentId = "p1"), subtask(id = "s2", parentId = "p1")),
        )
        val vm = viewModel(set, todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        vm.handleIntent(TodoContract.Intent.SelectPickRow("p1"))
        assertThat(vm.uiState.value.pick?.expandedSetId).isEqualTo("p1")
        assertThat(vm.uiState.value.pick?.selectedSingleId).isNull()

        vm.handleIntent(TodoContract.Intent.SelectPickRow("p2"))
        assertThat(vm.uiState.value.pick?.expandedSetId).isNull()
        assertThat(vm.uiState.value.pick?.selectedSingleId).isEqualTo("p2")
    }

    @Test
    fun `후보가 하나도 없으면 시트를 열지 않는다`() = runTest {
        // 지금이 부모 자신인 할 일 하나뿐이라 고를 것이 없다.
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        assertThat(vm.uiState.value.pickCandidates).isEmpty()
        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `후보에 없는 행은 시트의 선택으로 받지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        // p1 은 지금 행동이라 후보가 아니다.
        vm.handleIntent(TodoContract.Intent.SelectPickRow("p1"))

        assertThat(vm.uiState.value.pick).isEqualTo(PickSheetUiState())
    }

    @Test
    fun `시트가 열린 사이 펼친 세트가 후보에서 사라지면 펼침만 푼다`() = runTest {
        val set = todo(id = "p1", subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val single = todo(id = "p2")
        val other = todo(id = "p3")
        val todos = MutableStateFlow(listOf(single, set, other))
        val vm = viewModel(todos)
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)
        vm.handleIntent(TodoContract.Intent.SelectPickRow("p1"))
        assertThat(vm.uiState.value.pick?.expandedSetId).isEqualTo("p1")

        // 유일한 미완료 하위가 다른 경로에서 완료되면 p1 은 후보에서 빠진다 — 하위가 있는 부모는 자기
        // 카드로 오르지 않는다. 남은 후보(p3)가 있어 시트는 열린 채 펼침만 풀린다.
        todos.value = listOf(single, set.copy(subtasks = listOf(subtask(id = "s1", parentId = "p1", isDone = true))), other)

        assertThat(vm.uiState.value.pick).isEqualTo(PickSheetUiState())
        assertThat(vm.uiState.value.pickCandidates.map { it.parentId }).containsExactly("p3")
    }

    @Test
    fun `시트가 닫힌 뒤 도착한 행 탭은 시트를 되살리지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"), todo(id = "p3"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)
        vm.handleIntent(TodoContract.Intent.PickNext("p2"))
        assertThat(vm.uiState.value.pick).isNull()

        // '다음으로'와 거의 동시에 누른 다른 행.
        vm.handleIntent(TodoContract.Intent.SelectPickRow("p3"))

        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `시트가 열린 사이 후보가 하나도 남지 않으면 시트를 닫는다`() = runTest {
        val todos = MutableStateFlow(listOf(todo(id = "p1"), todo(id = "p2")))
        val vm = viewModel(todos)
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)
        assertThat(vm.uiState.value.pick).isNotNull()

        // 유일한 후보 p2 가 다른 경로(위젯 등)에서 완료된다.
        todos.value = listOf(todo(id = "p1"), todo(id = "p2", status = TaskStatus.DONE))

        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `수정 시트가 열리면 고르기 시트는 닫힌다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        // 알림 탭 진입은 시트가 열린 채 올 수 있다 — 시트 둘을 겹치지 않는다.
        vm.handleIntent(TodoContract.Intent.OpenFromReminder("p2"))

        assertThat(vm.uiState.value.edit?.origin?.id).isEqualTo("p2")
        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `시트가 없으면 같은 경로가 피드백을 연다`() = runTest {
        coEvery { checkFeedbackDue() } returns true
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        // 위 테스트가 vacuous 하지 않다는 대조군 — 막는 것은 시트이지 경로가 아니다.
        assertThat(vm.uiState.value.feedbackStage).isNotNull()
    }

    @Test
    fun `고르기 시트가 열려 있으면 피드백을 묻지 않는다`() = runTest {
        coEvery { checkFeedbackDue() } returns true
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        // 두 ModalBottomSheet 가 겹치면 피드백을 닫아야 고르던 시트가 다시 보인다.
        assertThat(vm.uiState.value.feedbackStage).isNull()
        assertThat(vm.uiState.value.pick).isNotNull()
    }

    @Test
    fun `카드 완료는 출처 card 를 싣고 목록 완료는 출처를 싣지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)
        val fromCard = analytics.single("task_status_changed")
        assertThat(fromCard["task_id"]).isEqualTo("p1")
        assertThat(fromCard["to"]).isEqualTo("done")
        assertThat(fromCard["source"]).isEqualTo("card")

        // 한 완료가 두 값으로 나가면 코호트가 겹친다 — 목록 뷰의 체크는 출처가 없다.
        analytics.events.clear()
        vm.handleIntent(TodoContract.Intent.ToggleDone(todo(id = "p2")))
        advanceUntilIdle()
        val fromList = analytics.single("task_status_changed")
        assertThat(fromList["task_id"]).isEqualTo("p2")
        assertThat(fromList["source"]).isNull()
    }

    @Test
    fun `카드 완료 이벤트는 Room 재방출이 먼저 와도 전이 전 값을 싣는다`() = runTest {
        // 하위가 없는 할 일만 부모 자신이 행동이다 — 하위를 다 끝낸 부모는 카드에 오르지 않는다.
        val parent = todo(id = "p1", estimatedMinutes = 30)
        val todos = MutableStateFlow(listOf(parent))
        // 쓰기가 돌아오기 전에 완료된 행이 방출된다 — 이벤트는 쓰기 성공 뒤에 찍히므로 이 순서가 가능하다.
        coEvery { toggleTodo(any<Todo>()) } answers {
            todos.value = listOf(parent.copy(status = TaskStatus.DONE))
            null
        }
        val vm = viewModel(todos)

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        assertThat(analytics.single("task_status_changed")).containsExactly(
            "task_id", "p1",
            "is_sample", false,
            "parent_id", null,
            "from", "active",
            "to", "done",
            "size_at_creation", 30,
            "is_split", false,
            "subtask_count", 0,
            "completed_subtasks", 0,
            "reset_date", null,
            "source", "card",
        )
    }

    @Test
    fun `교환 이벤트의 task_id 는 뒤로 보내진 행동이고 parent_id 는 그 부모다`() = runTest {
        val set = todo(id = "p1", isSample = true, subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(set, todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        // 올라온 행동(p2)을 실으면 회피의 대상이 바뀐다.
        assertThat(analytics.single("now_card_swapped")).containsExactly(
            "task_id", "s1",
            "is_sample", true,
            "parent_id", "p1",
            "sent_back_count", 1,
        )
    }

    @Test
    fun `같은 행동을 세 번 뒤로 보내면 세 번째 탭에서 시트가 열리고 카드는 이미 바뀌어 있다`() = runTest {
        persistWrites()
        val vm = viewModel(todo(id = "a"), todo(id = "b"))

        // a ↔ b 를 오가며 a 를 세 번 뒤로 보낸다(탭마다 지금이 바뀐다).
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=1)
        assertThat(vm.uiState.value.renegotiate).isNull()
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // b 뒤로 (b=1)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=2)
        assertThat(vm.uiState.value.renegotiate).isNull()
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // b 뒤로 (b=2)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=3)

        // 사이에 다른 행동을 보내도 횟수가 남는다 — 판정은 연속이 아니라 누적이다.
        assertThat(vm.uiState.value.renegotiate).isEqualTo(RenegotiateSheetUiState(actionId = "a", todoId = "a"))
        assertThat(vm.uiState.value.card?.now?.id).isEqualTo("b")
        assertThat(vm.uiState.value.card?.next?.id).isEqualTo("a")
        assertThat(vm.uiState.value.card?.isNextSentBack).isTrue()
        assertThat(analytics.ofType("now_card_swapped").last()["sent_back_count"]).isEqualTo(3)
    }

    @Test
    fun `시트를 닫으면 그 행동의 횟수만 0이고 카드는 바뀐 채이며 아무것도 되돌리지 않는다`() = runTest {
        persistWrites()
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("a" to 2, "b" to 1))
        val vm = viewModel(todo(id = "a"), todo(id = "b"))
        vm.handleIntent(TodoContract.Intent.SwapNowNext)
        assertThat(vm.uiState.value.renegotiate?.actionId).isEqualTo("a")
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.CloseRenegotiation)

        assertThat(vm.uiState.value.renegotiate).isNull()
        assertThat(vm.uiState.value.cardState.sentBackCounts).containsExactly("b", 1)
        assertThat(vm.uiState.value.card?.now?.id).isEqualTo("b")
        coVerify(exactly = 1) { todoRepository.setNowNext(any(), any(), any(), any()) }
        coVerify(exactly = 0) { toggleTodo(any<Todo>()) }
        assertThat(analytics.single("now_card_renegotiated")).containsExactly(
            "task_id", "a",
            "is_sample", false,
            "parent_id", null,
            "choice", "dismissed",
        )

        // 세 번을 더 보내야 다시 뜬다 — 두 번까지는 잠잠하고 셋째에 같은 행동으로 다시 열린다.
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // b 뒤로 (b=2)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=1)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // b 뒤로 (b=3) → b 의 시트
        assertThat(vm.uiState.value.renegotiate?.actionId).isEqualTo("b")
        vm.handleIntent(TodoContract.Intent.CloseRenegotiation)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=2)
        assertThat(vm.uiState.value.renegotiate).isNull()
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // b 뒤로 (b=1)
        vm.handleIntent(TodoContract.Intent.SwapNowNext) // a 뒤로 (a=3)
        assertThat(vm.uiState.value.renegotiate?.actionId).isEqualTo("a")
    }

    @Test
    fun `그냥 뒤로는 횟수만 돌리고 쓰지 않는다`() = runTest {
        persistWrites()
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("a" to 2))
        val vm = viewModel(todo(id = "a"), todo(id = "b"))
        val effects = collectSideEffects(vm)
        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        vm.handleIntent(TodoContract.Intent.AnswerRenegotiation(RenegotiationChoice.KEEP))

        assertThat(vm.uiState.value.renegotiate).isNull()
        assertThat(effects).isEmpty()
        coVerify(exactly = 1) { todoRepository.setSentBackCounts(emptyMap()) }
        assertThat(analytics.single("now_card_renegotiated")["choice"]).isEqualTo("keep")
    }

    @Test
    fun `하위 행동의 쪼개기는 부모 id 로 chat 을 연다`() = runTest {
        persistWrites()
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("s1" to 2))
        val set = todo(id = "p1", subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(set, todo(id = "p2"))
        val effects = collectSideEffects(vm)
        vm.handleIntent(TodoContract.Intent.SwapNowNext)
        assertThat(vm.uiState.value.renegotiate).isEqualTo(RenegotiateSheetUiState(actionId = "s1", todoId = "p1"))

        vm.handleIntent(TodoContract.Intent.AnswerRenegotiation(RenegotiationChoice.SPLIT))

        // chat 쪼개기는 최상위 할 일을 받는다 — 하위 작업 id 로 열지 않는다.
        assertThat(effects).containsExactly(TodoContract.SideEffect.Navigate(ChatRoute(itemId = "p1")))
        assertThat(analytics.single("now_card_renegotiated")).containsExactly(
            "task_id", "s1",
            "is_sample", false,
            "parent_id", "p1",
            "choice", "split",
        )
    }

    @Test
    fun `시트가 열린 사이 그 행동이 큐에서 사라지면 시트를 닫는다`() = runTest {
        persistWrites()
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("a" to 2))
        val todos = MutableStateFlow(listOf(todo(id = "a"), todo(id = "b")))
        val vm = viewModel(todos)
        vm.handleIntent(TodoContract.Intent.SwapNowNext)
        assertThat(vm.uiState.value.renegotiate).isNotNull()

        // 없는 행을 쪼개지 않는다. 답과 같이 횟수도 0 으로 돌린다 — 남겨 두면 그 행동이 큐로 돌아온 뒤
        // 한 번만 보내도 4 로 세어 시트가 곧장 다시 뜬다.
        todos.value = listOf(todo(id = "b"))

        assertThat(vm.uiState.value.renegotiate).isNull()
        coVerify(exactly = 1) { todoRepository.setSentBackCounts(emptyMap()) }
        assertThat(analytics.ofType("now_card_renegotiated")).isEmpty()
    }

    @Test
    fun `큐에 없는 id 의 횟수는 다음 쓰기에서 지운다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("사라진-행동" to 2, "b" to 1))
        val vm = viewModel(todo(id = "a"), todo(id = "b"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        coVerify(exactly = 1) { todoRepository.setNowNext("b", "a", NextOrigin.SENT_BACK, mapOf("b" to 1, "a" to 1)) }
    }

    /** DataStore 왕복을 흉내 낸다 — 쓴 값이 관찰 스트림으로 되돌아와야 다음 탭이 그 횟수를 본다. */
    private fun persistWrites() {
        coEvery { todoRepository.setNowNext(any(), any(), any(), any()) } answers {
            cardState.value = cardState.value.copy(
                nowActionId = arg(0),
                nextActionId = arg(1),
                nextOrigin = arg(2),
                sentBackCounts = arg<Map<String, Int>?>(3) ?: cardState.value.sentBackCounts,
            )
        }
        coEvery { todoRepository.setSentBackCounts(any()) } answers {
            cardState.value = cardState.value.copy(sentBackCounts = arg(0))
        }
    }

    private fun TestScope.collectSideEffects(vm: TodoViewModel): List<TodoContract.SideEffect> {
        val effects = mutableListOf<TodoContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    @Test
    fun `단독 고르기는 parent_id 가 비어 있고 세트 고르기는 부모를 싣는다`() = runTest {
        val set = todo(id = "p2", subtasks = listOf(subtask(id = "s1", parentId = "p2")))
        val vm = viewModel(todo(id = "p1"), set, todo(id = "p3"))

        vm.handleIntent(TodoContract.Intent.PickNext("p3"))
        assertThat(analytics.single("next_picked")).containsExactly(
            "task_id", "p3",
            "is_sample", false,
            "parent_id", null,
            "kind", "single",
        )

        analytics.events.clear()
        vm.handleIntent(TodoContract.Intent.PickNext("s1"))
        assertThat(analytics.single("next_picked")).containsExactly(
            "task_id", "s1",
            "is_sample", false,
            "parent_id", "p2",
            "kind", "set",
        )
    }

    @Test
    fun `저장된 뷰 모드로 시작하면 전환 이벤트가 없고 진입 이벤트가 그 뷰를 싣는다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(viewMode = HomeViewMode.LIST)
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.Enter)

        assertThat(analytics.ofType("home_view_changed")).isEmpty()
        assertThat(analytics.single("task_list_viewed")["view"]).isEqualTo("list")
    }

    @Test
    fun `토글은 값이 바뀔 때만 쓰고 찍는다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(viewMode = HomeViewMode.LIST)
        val vm = viewModel(todo(id = "p1"))

        // 이미 선택된 칸을 다시 누른 것은 전환이 아니다.
        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST))
        coVerify(exactly = 0) { todoRepository.setViewMode(any()) }
        assertThat(analytics.ofType("home_view_changed")).isEmpty()

        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.CARD))
        coVerify(exactly = 1) { todoRepository.setViewMode(HomeViewMode.CARD) }
        assertThat(analytics.single("home_view_changed")).containsExactly("to", "card")
    }

    @Test
    fun `오늘 0개면 진입 이벤트에 뷰가 없다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(viewMode = HomeViewMode.LIST)
        val vm = viewModel(flowOf(emptyList()))

        vm.handleIntent(TodoContract.Intent.Enter)

        // 빈 본문은 뷰 모드와 무관한 한 벌이라, 여기에 list 를 실으면 보지 않은 화면이 기록된다.
        assertThat(analytics.single("task_list_viewed")["view"]).isNull()
    }

    @Test
    fun `저장이 돌아오기 전에 다른 뷰를 누르면 마지막 요청이 남는다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        // cardState 는 아직 card 다 — 저장된 값만 보면 둘째 입력이 \'같은 값\' 으로 버려진다.
        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST))
        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.CARD))

        coVerify(exactly = 1) { todoRepository.setViewMode(HomeViewMode.LIST) }
        coVerify(exactly = 1) { todoRepository.setViewMode(HomeViewMode.CARD) }
        assertThat(analytics.ofType("home_view_changed").map { it["to"] })
            .containsExactly("list", "card").inOrder()
    }

    @Test
    fun `저장이 돌아오기 전에 같은 뷰를 다시 누르면 한 번만 쓴다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST))
        vm.handleIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST))

        coVerify(exactly = 1) { todoRepository.setViewMode(HomeViewMode.LIST) }
        assertThat(analytics.ofType("home_view_changed")).hasSize(1)
    }

    @Test
    fun `완료 쓰기가 실패하면 상태 이벤트를 찍지 않는다`() = runTest {
        coEvery { toggleTodo(any<Todo>()) } throws IllegalStateException("write failed")
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)
        advanceUntilIdle()

        // 되돌린 완료가 남으면 카드 완료 코호트와 to=done 분자가 부풀린다.
        assertThat(analytics.ofType("task_status_changed")).isEmpty()
    }

    @Test
    fun `답한 뒤 저장이 돌아오기 전에 다시 보내도 시트가 곧바로 열리지 않는다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("p1" to 2))
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.SwapNowNext)
        assertThat(vm.uiState.value.renegotiate).isNotNull()

        vm.handleIntent(TodoContract.Intent.AnswerRenegotiation(RenegotiationChoice.KEEP))
        // 저장은 아직 돌아오지 않아 cardState 에는 3 이 남아 있다.
        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        // 옛 횟수로 세면 4 가 되어 방금 답한 시트가 곧바로 다시 뜬다.
        assertThat(vm.uiState.value.renegotiate).isNull()
    }

    @Test
    fun `재협상 시트가 열려 있으면 피드백을 묻지 않는다`() = runTest {
        coEvery { checkFeedbackDue() } returns true
        cardState.value = HomeCardState.Derived.copy(sentBackCounts = mapOf("p1" to 2))
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.SwapNowNext)
        assertThat(vm.uiState.value.renegotiate).isNotNull()

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        assertThat(vm.uiState.value.feedbackStage).isNull()
    }

    private fun viewModel(vararg todos: Todo): TodoViewModel = viewModel(flowOf(todos.toList()))

    private fun viewModel(todos: Flow<List<Todo>>): TodoViewModel {
        every { todoRepository.observeHomeTasks() } returns todos
        every { todoRepository.observeHomeCardState() } returns cardState
        return TodoViewModel(
            addTodoUseCase = mockk<AddTodoUseCase>(relaxed = true),
            toggleTodoUseCase = toggleTodo,
            saveTodoEditUseCase = mockk<SaveTodoEditUseCase>(relaxed = true),
            todoRepository = todoRepository,
            checkFeedbackDueUseCase = checkFeedbackDue,
            feedbackRepository = mockk<FeedbackRepository>(relaxed = true),
            chatAutoOpenGate = ChatAutoOpenGate(),
            analyticsHelper = analytics,
        )
    }
}
