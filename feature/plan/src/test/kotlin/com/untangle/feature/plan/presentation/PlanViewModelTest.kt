package com.untangle.feature.plan.presentation

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.TimerRoute
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.domain.usecase.SavePlanEditUseCase
import com.untangle.feature.plan.presentation.contract.PlanContract
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

private val DAY = LocalDate.of(2026, 10, 5)
private const val TOLERANCE = 0.001f

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    private val repository: PlanRepository = mockk(relaxUnitFun = true)
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    private val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    private var today = DAY
    private val tasksByDay = mutableMapOf<LocalDate, MutableStateFlow<List<PlanTask>>>()

    private val parent = detail(
        id = "p1",
        estimated = 45,
        subtasks = listOf(subtask("s1", isDone = true, estimated = 10), subtask("s2", isDone = false, estimated = 5)),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { repository.today() } answers { today }
        every { repository.observeDay(any()) } answers { dayFlow(firstArg()) }
        every { analytics.logEvent(any(), any()) } answers { events += firstArg<String>() to secondArg<Map<String, Any?>>() }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun dayFlow(day: LocalDate) = tasksByDay.getOrPut(day) { MutableStateFlow(emptyList()) }

    private fun viewModel(vararg tasks: PlanTask, day: LocalDate = DAY): PlanViewModel {
        dayFlow(day).value = tasks.toList()
        return PlanViewModel(repository, SavePlanEditUseCase(repository), analytics)
    }

    private val PlanViewModel.blocks get() = uiState.value.blocks

    private fun PlanViewModel.block(id: String) = blocks.single { it.taskId == id }

    @Test
    fun `시작 시각이 없는 할 일은 블록이 없다`() {
        val viewModel = viewModel(task("a", start = null))

        assertThat(viewModel.uiState.value.tasks).hasSize(1)
        assertThat(viewModel.blocks).isEmpty()
    }

    @Test
    fun `01시 시작 블록의 top은 54dp다`() {
        val viewModel = viewModel(task("a", start = "01:00", estimated = 60))

        assertThat(viewModel.block("a").topDp).isWithin(TOLERANCE).of(54f)
        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(48f)
    }

    @Test
    fun `15분 블록은 높이 9dp이고 바로 뒤에 시작하는 블록과 4dp 떨어져 같은 칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", estimated = 15, order = 1),
            task("b", start = "09:15", estimated = 15, order = 2),
        )
        val a = viewModel.block("a")
        val b = viewModel.block("b")

        assertThat(a.heightDp).isWithin(TOLERANCE).of(9f)
        assertThat(b.topDp - (a.topDp + a.heightDp)).isWithin(TOLERANCE).of(4f)
        assertThat(listOf(a.column, b.column)).containsExactly(0, 0)
        assertThat(listOf(a.columnCount, b.columnCount)).containsExactly(1, 1)
    }

    @Test
    fun `상위의 예상 시간이 있으면 하위 합보다 먼저다`() {
        val viewModel = viewModel(task("a", start = "01:00", estimated = 25, subtasks = 2, subtaskMinutes = 30))

        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(heightOf(25))
    }

    @Test
    fun `상위에 예상 시간이 없으면 하위 합이다`() {
        val viewModel = viewModel(task("a", start = "01:00", estimated = null, subtasks = 2, subtaskMinutes = 30))

        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(heightOf(30))
    }

    @Test
    fun `예상 시간이 어디에도 없으면 60분이다`() {
        val viewModel = viewModel(task("a", start = "01:00", estimated = null))

        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(heightOf(60))
    }

    @Test
    fun `상위의 0분은 없는 값으로 보고 하위 합이나 60분을 쓴다`() {
        val viewModel = viewModel(
            task("withSubtasks", start = "01:00", estimated = 0, subtasks = 1, subtaskMinutes = 15, order = 1),
            task("alone", start = "03:00", estimated = 0, order = 2),
        )

        assertThat(viewModel.block("withSubtasks").heightDp).isWithin(TOLERANCE).of(heightOf(15))
        assertThat(viewModel.block("alone").heightDp).isWithin(TOLERANCE).of(heightOf(60))
    }

    @Test
    fun `넷이 겹치면 4칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", order = 1),
            task("b", start = "09:00", order = 2),
            task("c", start = "09:00", order = 3),
            task("d", start = "09:00", order = 4),
        )

        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(4, 4, 4, 4)
        assertThat(viewModel.blocks.map { it.column }).containsExactly(0, 1, 2, 3)
    }

    @Test
    fun `A와 B가 겹치고 B와 C가 겹치면 C는 A의 칸에 놓여 2칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", estimated = 60, order = 1),
            task("b", start = "09:30", estimated = 60, order = 2),
            task("c", start = "10:00", estimated = 60, order = 3),
        )

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("b").column).isEqualTo(1)
        assertThat(viewModel.block("c").column).isEqualTo(0)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(2, 2, 2)
    }

    @Test
    fun `입력 순서를 뒤집어도 먼저 만든 쪽이 왼쪽이다`() {
        val first = task("z", start = "09:00", order = 1)
        val second = task("a", start = "09:30", order = 2)
        val viewModel = viewModel(first, second)

        assertThat(viewModel.block("z").column).isEqualTo(0)
        assertThat(viewModel.block("a").column).isEqualTo(1)

        dayFlow(DAY).value = listOf(second, first)

        assertThat(viewModel.block("z").column).isEqualTo(0)
        assertThat(viewModel.block("a").column).isEqualTo(1)
    }

    @Test
    fun `맞닿은 두 블록은 각각 1칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", estimated = 60, order = 1),
            task("b", start = "10:00", estimated = 60, order = 2),
        )

        assertThat(viewModel.blocks.map { it.column to it.columnCount }).containsExactly(0 to 1, 0 to 1)
    }

    @Test
    fun `A C B X를 이 순서로 만들면 X가 셋째 칸이고 A와 C가 첫째 칸 B가 둘째 칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", estimated = 120, order = 1),
            task("c", start = "13:00", estimated = 120, order = 2),
            task("b", start = "12:00", estimated = 120, order = 3),
            task("x", start = "10:00", estimated = 150, order = 4),
        )

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("c").column).isEqualTo(0)
        assertThat(viewModel.block("b").column).isEqualTo(1)
        assertThat(viewModel.block("x").column).isEqualTo(2)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3, 3)
    }

    @Test
    fun `23시에 시작한 120분 할 일은 그날은 자정까지 다음 날은 자정부터 한 시간으로 두 조각이다`() {
        val late = task("late", start = "23:00", estimated = 120)
        val viewModel = viewModel(late)
        dayFlow(DAY.plusDays(1)).value = listOf(late)

        assertThat(viewModel.block("late").topDp).isWithin(TOLERANCE).of(1380 * 52f / 60f + 2f)
        assertThat(viewModel.block("late").heightDp).isWithin(TOLERANCE).of(52f - 4f)

        today = DAY.plusDays(1)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        assertThat(viewModel.uiState.value.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.block("late").topDp).isWithin(TOLERANCE).of(2f)
        assertThat(viewModel.block("late").heightDp).isWithin(TOLERANCE).of(52f - 4f)
    }

    @Test
    fun `하위 할 일 메타는 블록 높이가 45dp 이상이고 하위가 있을 때만 보인다`() {
        val viewModel = viewModel(
            task("short", start = "01:00", estimated = 56, subtasks = 2, order = 1),
            task("fits", start = "03:00", estimated = 57, subtasks = 2, order = 2),
            task("noSubtasks", start = "05:00", estimated = 180, subtasks = 0, order = 3),
        )

        assertThat(viewModel.block("short").heightDp).isLessThan(45f)
        assertThat(viewModel.block("short").showsSubtaskMeta).isFalse()
        assertThat(viewModel.block("fits").heightDp).isAtLeast(45f)
        assertThat(viewModel.block("fits").showsSubtaskMeta).isTrue()
        assertThat(viewModel.block("noSubtasks").showsSubtaskMeta).isFalse()
    }

    @Test
    fun `블록은 제목과 완료 여부와 하위 진행을 그대로 싣는다`() {
        val viewModel = viewModel(task("a", start = "09:00", subtasks = 3, completedSubtasks = 1, isDone = true))

        val block = viewModel.block("a")
        assertThat(block.title).isEqualTo("a")
        assertThat(block.isDone).isTrue()
        assertThat(block.subtaskCount).isEqualTo(3)
        assertThat(block.completedSubtaskCount).isEqualTo(1)
    }

    @Test
    fun `체크하면 쓰기 뒤 계측 맵 전체가 todo와 같은 키로 나가고 from은 쓰기 전 상태다`() {
        val item = task("a", subtasks = 3, completedSubtasks = 1, estimated = 25, isSample = true)
        val viewModel = viewModel(item)
        coEvery { repository.setDone("a", DAY, true) } answers {
            dayFlow(DAY).value = listOf(item.copy(isDone = true))
            true
        }

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        assertThat(statusChangedEvent()).containsExactly(
            "task_id", "a",
            "is_sample", true,
            "parent_id", null,
            "from", "active",
            "to", "done",
            "size_at_creation", 25,
            "is_split", true,
            "subtask_count", 3,
            "completed_subtasks", 1,
            "source", "plan",
        )
        verify(exactly = 1) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `되돌리기는 done에서 active로 쓰고 이벤트의 from이 done이다`() {
        val viewModel = viewModel(task("a", isDone = true, estimated = null))
        coEvery { repository.setDone("a", DAY, false) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        val event = statusChangedEvent()
        assertThat(event["from"]).isEqualTo("done")
        assertThat(event["to"]).isEqualTo("active")
        assertThat(event["size_at_creation"]).isNull()
        assertThat(event["is_split"]).isEqualTo(false)
        assertThat(event["subtask_count"]).isEqualTo(0)
    }

    @Test
    fun `쪼갠 할 일의 size_at_creation은 하위 합이 아니라 상위 예상 시간 원본이다`() {
        val viewModel = viewModel(task("a", subtasks = 2, estimated = null, subtaskMinutes = 90))
        coEvery { repository.setDone("a", DAY, true) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        assertThat(statusChangedEvent()["size_at_creation"]).isNull()
    }

    @Test
    fun `전날 할 일은 그 행의 plannedFor로 쓴다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(task("a", start = "23:00", estimated = 120, plannedFor = yesterday))
        coEvery { repository.setDone(any(), any(), any()) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        coVerify(exactly = 1) { repository.setDone("a", yesterday, true) }
    }

    @Test
    fun `바뀐 행이 없으면 계측하지 않는다`() {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setDone(any(), any(), any()) } returns false

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `모르는 id는 쓰지도 계측하지도 않는다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("ghost"))

        coVerify(exactly = 0) { repository.setDone(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `쓰기가 실패하면 메시지를 내고 계측하지 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setDone(any(), any(), any()) } throws IllegalStateException("disk")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `취소는 실패 메시지로 바뀌지 않고 계측도 하지 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setDone(any(), any(), any()) } throws CancellationException("cancelled")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `같은 날로 돌아오면 다시 구독하지 않는다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.Resumed)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        verify(exactly = 1) { repository.observeDay(DAY) }
        assertThat(viewModel.uiState.value.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `날짜가 바뀐 채 돌아오면 새 날짜를 구독해 day와 할 일이 한 번에 바뀐다`() {
        val viewModel = viewModel(task("a"))
        val tomorrow = DAY.plusDays(1)
        dayFlow(tomorrow).value = listOf(task("b", plannedFor = tomorrow))

        today = tomorrow
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        verify(exactly = 1) { repository.observeDay(tomorrow) }
        assertThat(viewModel.uiState.value.day).isEqualTo(tomorrow)
        assertThat(viewModel.uiState.value.tasks.map { it.id }).containsExactly("b")
    }

    @Test
    fun `저장소 방출이 오면 할 일이 갱신된다`() {
        val viewModel = viewModel(task("a"))

        dayFlow(DAY).value = listOf(task("a", isDone = true), task("b"))

        assertThat(viewModel.uiState.value.tasks.map { it.id to it.isDone }).containsExactly("a" to true, "b" to false)
    }

    @Test
    fun `스크롤 위치는 저장하기 전에는 null이고 저장하면 State에 남는다`() {
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.savedScrollPx).isNull()

        viewModel.handleIntent(PlanContract.Intent.SaveScroll(480))

        assertThat(viewModel.uiState.value.savedScrollPx).isEqualTo(480)
    }

    @Test
    fun `다른 날 할 일을 열면 열람 계측 둘이 읽은 할 일의 샘플과 쪼갬 여부와 source plan을 싣는다`() {
        val viewModel = editViewModel(parent.copy(id = "o1", isSample = true, plannedFor = DAY.minusDays(1)))

        viewModel.handleIntent(PlanContract.Intent.OpenTask("o1"))

        val expected = mapOf("task_id" to "o1", "is_sample" to true, "is_split" to true, "source" to "plan")
        assertThat(single("task_detail_viewed")).containsExactlyEntriesIn(expected)
        assertThat(single("todo_edit_opened")).containsExactlyEntriesIn(expected)
    }

    @Test
    fun `지워졌거나 보관된 할 일은 시트를 열지도 계측하지도 않는다`() {
        val viewModel = editViewModel()
        coEvery { repository.getTaskDetail("gone") } returns null

        viewModel.handleIntent(PlanContract.Intent.OpenTask("gone"))

        assertThat(viewModel.uiState.value.edit).isNull()
        assertThat(events).isEmpty()
    }

    @Test
    fun `같은 id로 다시 열면 다시 읽지 않고 편집 중인 초안을 지킨다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        assertThat(viewModel.draft().title).isEqualTo("고친 제목")
        coVerify(exactly = 1) { repository.getTaskDetail("p1") }
        assertThat(eventsOf("task_detail_viewed")).hasSize(1)
    }

    @Test
    fun `다른 할 일을 읽는 중에 원래 할 일로 돌아오면 늦게 온 결과가 초안을 덮지 않는다`() {
        val slowRead = CompletableDeferred<PlanTaskDetail?>()
        val viewModel = editViewModel()
        coEvery { repository.getTaskDetail("p2") } coAnswers { slowRead.await() }
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        viewModel.handleIntent(PlanContract.Intent.OpenTask("p2"))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        slowRead.complete(detail("p2"))

        assertThat(viewModel.draft().title).isEqualTo("고친 제목")
    }

    @Test
    fun `다른 할 일을 읽는 중에 시트를 닫으면 늦게 온 결과가 시트를 다시 열지 않는다`() {
        val slowRead = CompletableDeferred<PlanTaskDetail?>()
        val viewModel = editViewModel()
        coEvery { repository.getTaskDetail("p2") } coAnswers { slowRead.await() }
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.OpenTask("p2"))
        viewModel.handleIntent(PlanContract.Intent.ConfirmDiscard)
        slowRead.complete(detail("p2"))

        assertThat(viewModel.uiState.value.edit).isNull()
        assertThat(eventsOf("task_detail_viewed").map { it["task_id"] }).containsExactly("p1")
    }

    @Test
    fun `시트가 열린 동안 하루 목록이 다시 와도 시트와 초안은 그대로다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        dayFlow(DAY).value = listOf(task("a"))

        assertThat(viewModel.draft().title).isEqualTo("고친 제목")
        assertThat(viewModel.uiState.value.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `바뀐 것만 쓰고 수정 계측은 바뀐 필드와 source plan을 싣는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftMemoChanged("  준비물  "))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.updateDetails("p1", "p1", "준비물", 45) }
        coVerify(exactly = 0) { repository.setDone(any(), any(), any()) }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
        coVerify(exactly = 0) { repository.addSubtask(any(), any()) }
        val edit = single("task_edited")
        assertThat(edit["fields"]).isEqualTo("memo")
        assertThat(edit["memo_length"]).isEqualTo("준비물".length)
        assertThat(edit["is_split"]).isEqualTo(true)
        assertThat(edit["source"]).isEqualTo("plan")
        assertThat(edit["elapsed_ms"] as Long).isAtLeast(0L)
        assertThat(edit.values).doesNotContain("준비물")
        assertThat(events.map { it.first }).containsExactly("task_edited")
        assertThat(viewModel.uiState.value.edit).isNull()
    }

    @Test
    fun `손대지 않았거나 원래 값으로 되돌린 초안은 쓰지도 계측하지도 않는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s2"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s2"))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.getTaskDetail(any()) }
        assertThat(events).isEmpty()
        assertThat(viewModel.uiState.value.edit).isNull()
    }

    @Test
    fun `열린 동안 지워진 할 일은 어떤 쓰기도 부르지 않고 계측과 안내도 없다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        coEvery { repository.getTaskDetail("p1") } returnsMany listOf(parent, null)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftReminderChanged(LocalTime.NOON))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s1"))
        viewModel.handleIntent(PlanContract.Intent.DraftUpdateSubtaskTitle("s2", "고친 단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("새 단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s2"))
        events.clear()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)

            expectNoEvents()
        }

        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setDone(any(), any(), any()) }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
        coVerify(exactly = 0) { repository.addSubtask(any(), any()) }
        coVerify(exactly = 0) { repository.setSubtaskDone(any(), any()) }
        coVerify(exactly = 0) { repository.updateSubtaskTitle(any(), any()) }
        coVerify(exactly = 0) { repository.delete(any()) }
        assertThat(events).isEmpty()
        assertThat(viewModel.uiState.value.edit).isNull()
    }

    @Test
    fun `부모 완료는 저장 직전에 다시 읽은 행의 plannedFor로 쓴다`() {
        val viewModel = editViewModel()
        val moved = parent.copy(plannedFor = DAY.plusDays(1))
        coEvery { repository.getTaskDetail("p1") } returnsMany listOf(parent, moved)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setDone("p1", DAY.plusDays(1), true) }
        coVerify(exactly = 0) { repository.setDone(any(), DAY, any()) }
    }

    @Test
    fun `완료 쓰기가 바뀐 행이 없으면 상태 변경과 수정 계측을 보내지 않는다`() {
        val viewModel = editViewModel()
        coEvery { repository.setDone(any(), any(), any()) } returns false
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setDone("p1", DAY, true) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `전날과 내일 할 일의 알림은 그 할 일의 plannedFor 날짜 위의 시각으로 저장한다`() {
        listOf(DAY.minusDays(1), DAY.plusDays(1)).forEach { planned ->
            val id = "r$planned"
            val viewModel = editViewModel(detail(id, plannedFor = planned))
            listOf(LocalTime.of(15, 0), LocalTime.of(2, 0)).forEach { time ->
                val expected = planned.atTime(time).atZone(ZoneId.systemDefault()).toInstant()
                viewModel.handleIntent(PlanContract.Intent.OpenTask(id))
                viewModel.handleIntent(PlanContract.Intent.DraftReminderChanged(time))
                assertThat(viewModel.draft().remindAt).isEqualTo(expected)

                viewModel.handleIntent(PlanContract.Intent.SaveEdit)

                coVerify(exactly = 1) { repository.setRemindAt(id, expected) }
            }
        }
    }

    @Test
    fun `알림을 정하면 reminder_set을 출처 없이 보내고 지우면 reminder_cancelled를 보낸다`() {
        val viewModel = editViewModel(detail("r1", remindAt = null))
        val expected = DAY.atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderChanged(LocalTime.of(15, 0)))

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        assertThat(single("reminder_set")).containsExactly(
            "task_id", "r1",
            "is_sample", false,
            "reservation_id", "r1:${expected.toEpochMilli()}",
            "previous_reservation_id", null,
            "scheduled_at_ms", expected.toEpochMilli(),
            "previous_scheduled_at_ms", null,
        )

        val withReminder = editViewModel(detail("r2", remindAt = expected))
        withReminder.handleIntent(PlanContract.Intent.OpenTask("r2"))
        withReminder.handleIntent(PlanContract.Intent.DraftReminderChanged(null))
        withReminder.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setRemindAt("r2", null) }
        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("r2")
    }

    @Test
    fun `지난 시각의 알림은 스낵바만 띄우고 함께 저장한 메모만 기록한다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        coEvery { repository.setRemindAt(any(), any()) } returns false
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderChanged(LocalTime.NOON))
        viewModel.handleIntent(PlanContract.Intent.DraftMemoChanged("메모"))
        events.clear()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)

            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_reminder_past)))
            expectNoEvents()
        }

        assertThat(single("task_edited")["fields"]).isEqualTo("memo")
        assertThat(events.map { it.first }).containsExactly("task_edited")
    }

    @Test
    fun `다른 날 할 일의 상태를 시트에서 바꾸면 그 할 일의 샘플과 쪼갬 값과 source plan으로 기록한다`() {
        val viewModel = editViewModel(parent.copy(id = "o1", isSample = true, plannedFor = DAY.plusDays(1)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("o1"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setDone("o1", DAY.plusDays(1), true) }
        val params = single("task_status_changed")
        assertThat(params["task_id"]).isEqualTo("o1")
        assertThat(params["is_sample"]).isEqualTo(true)
        assertThat(params["is_split"]).isEqualTo(true)
        assertThat(params["subtask_count"]).isEqualTo(2)
        assertThat(params["source"]).isEqualTo("plan")
    }

    @Test
    fun `시트 저장은 부모와 기존 하위의 완료 변경을 전이 전 값으로 찍는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s1"))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        val statusEvents = eventsOf("task_status_changed")
        assertThat(statusEvents).hasSize(2)
        assertThat(statusEvents.single { it["task_id"] == "p1" }).containsExactly(
            "task_id", "p1",
            "is_sample", false,
            "parent_id", null,
            "from", "active",
            "to", "done",
            "size_at_creation", 45,
            "is_split", true,
            "subtask_count", 2,
            "completed_subtasks", 1,
            "source", "plan",
        )
        assertThat(statusEvents.single { it["task_id"] == "s1" }).containsExactly(
            "task_id", "s1",
            "is_sample", false,
            "parent_id", "p1",
            "from", "done",
            "to", "active",
            "size_at_creation", 10,
            "is_split", false,
            "subtask_count", 0,
            "completed_subtasks", 0,
            "source", "plan",
        )
    }

    @Test
    fun `새 하위 할 일은 실제 저장 id로 생성과 완료를 기록한다`() {
        coEvery { repository.addSubtask("p1", "새 단계") } returns "persisted-child"
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("  새 단계  "))
        val temporaryId = viewModel.draft().subtasks.last().id
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask(temporaryId))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        assertThat(single("task_created")).containsExactly(
            "task_id", "persisted-child",
            "is_sample", false,
            "parent_id", "p1",
            "onboarding", false,
            "source", "manual",
            "size_at_creation", null,
            "title_length", "새 단계".length,
            "memo_length", 0,
        )
        val status = single("task_status_changed")
        assertThat(status["task_id"]).isEqualTo("persisted-child")
        assertThat(status["parent_id"]).isEqualTo("p1")
        assertThat(status["to"]).isEqualTo("done")
        assertThat(status["source"]).isEqualTo("plan")
        assertThat(single("task_edited")["fields"]).isEqualTo("subtask_added")
        assertThat(events.flatMap { it.second.values }).doesNotContain(temporaryId)
        coVerify(exactly = 1) { repository.addSubtask("p1", "새 단계") }
        coVerify(exactly = 1) { repository.setSubtaskDone("persisted-child", true) }
    }

    @Test
    fun `새 하위 행 삽입과 완료 쓰기가 끝나기 전에는 저장 계측이 없다`() {
        val doneWritten = CompletableDeferred<Unit>()
        coEvery { repository.addSubtask("p1", "단계") } returns "persisted"
        val viewModel = editViewModel()
        coEvery { repository.setSubtaskDone("persisted", true) } coAnswers { doneWritten.await() }
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask(viewModel.draft().subtasks.last().id))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)
        assertThat(events).isEmpty()
        doneWritten.complete(Unit)

        assertThat(single("task_created")["task_id"]).isEqualTo("persisted")
        assertThat(single("task_status_changed")["task_id"]).isEqualTo("persisted")
        assertThat(single("task_edited")["fields"]).isEqualTo("subtask_added")
    }

    @Test
    fun `후속 쓰기가 실패하면 생성 완료 편집 성공 계측을 남기지 않는다`() {
        coEvery { repository.addSubtask("p1", "단계") } returns "persisted"

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.test.runTest {
                val viewModel = editViewModel()
                coEvery { repository.setSubtaskDone("persisted", true) } throws IllegalStateException("write failed")
                viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
                viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("단계"))
                viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask(viewModel.draft().subtasks.last().id))
                events.clear()
                viewModel.handleIntent(PlanContract.Intent.SaveEdit)
                advanceUntilIdle()
            }
        }

        assertThat(events).isEmpty()
    }

    @Test
    fun `초안에서 추가 뒤 지운 하위 행과 공백 제목은 수정으로 세지 않는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask(viewModel.draft().subtasks.last().id))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("  "))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 2) { repository.getTaskDetail("p1") }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `VM이 지워져도 저장의 순차 쓰기를 끝낸다`() {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s2"))

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)
        viewModel.viewModelScope.cancel()
        titleWritten.complete(Unit)

        coVerify(exactly = 1) { repository.setSubtaskDone("s2", true) }
    }

    @Test
    fun `삭제는 시트를 닫고 다시 읽어 있을 때만 지운다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.DeleteFromEdit)

        assertThat(viewModel.uiState.value.edit).isNull()
        coVerify(exactly = 1) { repository.delete("p1") }

        coEvery { repository.getTaskDetail("p1") } returnsMany listOf(parent, null)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DeleteFromEdit)

        coVerify(exactly = 1) { repository.delete("p1") }
    }

    @Test
    fun `VM이 지워져도 삭제 쓰기를 끝낸다`() {
        val deleteGate = CompletableDeferred<Unit>()
        var deleted = false
        val viewModel = editViewModel()
        coEvery { repository.delete("p1") } coAnswers {
            deleteGate.await()
            deleted = true
        }
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.DeleteFromEdit)
        viewModel.viewModelScope.cancel()
        deleteGate.complete(Unit)

        assertThat(deleted).isTrue()
    }

    @Test
    fun `쪼개기는 초안의 하위 유무로 출처를 나눠 챗 키로 이동한다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split_more")),
            )
            assertThat(viewModel.uiState.value.edit).isNull()

            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s2"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split")),
            )
        }
    }

    @Test
    fun `설명용 할 일의 쪼개기는 id 없이 splitIntro로 챗 키를 만든다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel(parent.copy(isSample = true))
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s2"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)

            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.Navigate(ChatRoute(splitIntro = true, source = "detail_split")),
            )
        }
    }

    @Test
    fun `쪼개기는 저장이 끝난 뒤에야 이동하고 시트는 바로 닫힌다`() = kotlinx.coroutines.test.runTest {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)

            assertThat(viewModel.uiState.value.edit).isNull()
            expectNoEvents()

            titleWritten.complete(Unit)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split_more")),
            )
        }
        coVerify(exactly = 1) { repository.updateDetails("p1", "고친 제목", null, 45) }
    }

    @Test
    fun `작업 시작은 저장이 끝난 뒤에야 타이머 키로 이동하고 시트는 바로 닫힌다`() = kotlinx.coroutines.test.runTest {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.StartFocusTimer)

            assertThat(viewModel.uiState.value.edit).isNull()
            expectNoEvents()

            titleWritten.complete(Unit)
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.Navigate(TimerRoute(taskId = "p1")))
        }
        coVerify(exactly = 1) { repository.updateDetails("p1", "고친 제목", null, 45) }
    }

    @Test
    fun `저장 직전 재확인에서 지워진 할 일도 쓰기 없이 이동은 한다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            coEvery { repository.getTaskDetail("p1") } returns null
            viewModel.handleIntent(PlanContract.Intent.StartFocusTimer)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.Navigate(TimerRoute(taskId = "p1")))
        }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun `CloseEdit은 바뀐 초안도 확인 없이 닫고 쓰기도 계측도 하지 않는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.CloseEdit)

        assertThat(viewModel.uiState.value.edit).isNull()
        coVerify(exactly = 1) { repository.getTaskDetail(any()) }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `바뀐 초안을 닫으려 하면 확인을 먼저 묻고 취소하면 시트가 남고 버리면 닫힌다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        viewModel.handleIntent(PlanContract.Intent.RequestCloseEdit)
        assertThat(checkNotNull(viewModel.uiState.value.edit).isDiscardDialogVisible).isTrue()

        viewModel.handleIntent(PlanContract.Intent.DismissDiscardPrompt)
        assertThat(checkNotNull(viewModel.uiState.value.edit).isDiscardDialogVisible).isFalse()

        viewModel.handleIntent(PlanContract.Intent.RequestCloseEdit)
        viewModel.handleIntent(PlanContract.Intent.ConfirmDiscard)
        assertThat(viewModel.uiState.value.edit).isNull()
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun `바뀌지 않은 시트는 확인 없이 닫힌다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.RequestCloseEdit)

        assertThat(viewModel.uiState.value.edit).isNull()
    }

    private fun editViewModel(stored: PlanTaskDetail = parent): PlanViewModel {
        coEvery { repository.getTaskDetail(stored.id) } returns stored
        coEvery { repository.setDone(any(), any(), any()) } returns true
        coEvery { repository.setRemindAt(any(), any()) } returns true
        return viewModel()
    }

    private fun PlanViewModel.draft(): PlanTaskDetail = checkNotNull(uiState.value.edit).draft

    private fun eventsOf(type: String) = events.filter { it.first == type }.map { it.second }

    private fun single(type: String) = eventsOf(type).single()

    private fun detail(
        id: String,
        plannedFor: LocalDate = DAY,
        isSample: Boolean = false,
        estimated: Int? = null,
        remindAt: Instant? = null,
        subtasks: List<PlanSubtask> = emptyList(),
    ) = PlanTaskDetail(
        id = id,
        title = id,
        memo = null,
        estimatedMinutes = estimated,
        isDone = false,
        remindAt = remindAt,
        plannedFor = plannedFor,
        focusedSeconds = 0,
        isSample = isSample,
        subtasks = subtasks,
    )

    private fun subtask(id: String, isDone: Boolean, estimated: Int?) =
        PlanSubtask(id = id, title = id, isDone = isDone, estimatedMinutes = estimated)

    private fun statusChangedEvent(): Map<String, Any?> {
        val params = slot<Map<String, Any?>>()
        verify(exactly = 1) { analytics.logEvent("task_status_changed", capture(params)) }
        return params.captured
    }

    private fun heightOf(minutes: Int) = minutes * 52f / 60f - 4f

    private fun task(
        id: String,
        start: String? = null,
        order: Int = 1,
        plannedFor: LocalDate = DAY,
        isDone: Boolean = false,
        subtasks: Int = 0,
        completedSubtasks: Int = 0,
        estimated: Int? = 60,
        subtaskMinutes: Int = 0,
        isSample: Boolean = false,
    ) = PlanTask(
        id = id,
        title = id,
        plannedFor = plannedFor,
        startTime = start?.let(LocalTime::parse),
        estimatedMinutes = estimated,
        subtaskMinutesSum = subtaskMinutes,
        isSample = isSample,
        createdAt = "2026-10-01T00:00:0$order.000Z",
        isDone = isDone,
        subtaskCount = subtasks,
        completedSubtaskCount = completedSubtasks,
    )
}
