package com.untangle.feature.plan.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.feature.plan.data.repository.PlanEngagementRepository
import com.untangle.core.common.ui.uiText
import com.untangle.core.database.model.PlanDayRow
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.deeplink.Source
import com.untangle.feature.plan.R
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.data.mapper.toPlanTasks
import com.untangle.feature.plan.domain.model.AddedPlanTask
import com.untangle.feature.plan.domain.model.DroppedAtWrite
import com.untangle.feature.plan.domain.model.EstimatedMinutesWrite
import com.untangle.feature.plan.domain.model.PlacedPlanTask
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException
import com.untangle.feature.plan.domain.model.PlanDeletion
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.model.PlanScheduleChange
import com.untangle.feature.plan.domain.model.PlanTaskSchedule
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.domain.model.ReminderMove
import com.untangle.feature.plan.domain.repository.EventRepository
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.domain.usecase.SavePlanEditUseCase
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.contract.state.ClockRange
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
import com.untangle.feature.plan.presentation.contract.state.SubtaskProgress
import com.untangle.feature.plan.presentation.util.RelativeDay
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.blockTopDp
import com.untangle.feature.plan.presentation.util.relativeDay
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

private val DAY = LocalDate.of(2026, 10, 5)
private const val LOGICAL_DAY = "com.untangle.core.common.time.LogicalDayKt"
private const val TOLERANCE = 0.001f

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    private val repository: PlanRepository = mockk(relaxUnitFun = true)
    private val eventRepository: EventRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val engagement: PlanEngagementRepository = mockk(relaxed = true)

    private val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    private var today = DAY
    private val tasksByDay = mutableMapOf<LocalDate, MutableStateFlow<List<PlanTask>>>()
    private val eventsByDay = mutableMapOf<LocalDate, MutableStateFlow<List<PlanCalendarEvent>>>()
    private val taskDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    private val eventDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    private val viewModeFlow = MutableStateFlow(PlanViewMode.CALENDAR)
    private val listSectionsFlow = MutableStateFlow(PlanListSection.DEFAULT_COLLAPSED)
    private val expandedFlow = MutableStateFlow(emptySet<String>())

    private val parent = detail(
        id = "p1",
        estimated = 45,
        subtasks = listOf(subtask("s1", isDone = true, estimated = 10), subtask("s2", isDone = false, estimated = 5)),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(LOGICAL_DAY)
        every { logicalToday(any()) } answers { today }
        every { logicalTodayKey(any()) } answers { today.toString() }
        every { repository.observeDay(any()) } answers { dayFlow(firstArg()) }
        every { eventRepository.observeEvents(any()) } answers { eventFlow(firstArg()) }
        every { eventRepository.observeDaysWithEvents(any(), any()) } returns eventDates
        every { repository.observeDaysWithTasks(any(), any()) } returns taskDates
        every { repository.observeViewMode() } returns viewModeFlow
        every { repository.observeCollapsedListSections() } returns listSectionsFlow
        every { repository.observeExpandedTaskIds() } returns expandedFlow
        every { analytics.logEvent(any(), any()) } answers { events += firstArg<String>() to secondArg<Map<String, Any?>>() }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(LOGICAL_DAY)
    }

    private fun dayFlow(day: LocalDate) = tasksByDay.getOrPut(day) { MutableStateFlow(emptyList()) }

    private fun eventFlow(day: LocalDate) = eventsByDay.getOrPut(day) { MutableStateFlow(emptyList()) }

    private fun viewModel(
        vararg tasks: PlanTask,
        day: LocalDate = DAY,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): PlanViewModel {
        dayFlow(day).value = tasks.toList()
        return PlanViewModel(repository, eventRepository, engagement, SavePlanEditUseCase(repository), analytics, crashReporter, savedStateHandle)
    }

    private fun holdDay(day: LocalDate) = MutableSharedFlow<List<PlanTask>>(extraBufferCapacity = 1).also {
        every { repository.observeDay(day) } returns it
    }

    private val PlanViewModel.state get() = uiState.value

    private val PlanViewModel.blocks get() = uiState.value.blocks

    private val PlanViewModel.eventBlocks get() = uiState.value.blocks.filter { it.event != null }

    private val PlanViewModel.visibleWeek get() = state.weekDaysOf(state.selectedDay)

    private fun PlanViewModel.block(id: String) = blocks.single { it.id == id }

    @Test
    fun `시작 시각이 없는 할 일은 블록이 없다`() {
        val viewModel = viewModel(task("a", start = null))

        assertThat(viewModel.uiState.value.tasks).hasSize(1)
        assertThat(viewModel.blocks).isEmpty()
    }

    @Test
    fun `01시 시작 블록은 96dp 격자선에서 1dp 안쪽에 그려진다`() {
        val viewModel = viewModel(task("a", start = "01:00", estimated = 60))

        assertThat(viewModel.block("a").topDp).isWithin(TOLERANCE).of(97f)
        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(94f)
    }

    @Test
    fun `15분 블록은 높이 22dp이고 바로 뒤에 시작하는 블록과 2dp 떨어져 같은 칸이다`() {
        val viewModel = viewModel(
            task("a", start = "09:00", estimated = 15, order = 1),
            task("b", start = "09:15", estimated = 15, order = 2),
        )
        val a = viewModel.block("a")
        val b = viewModel.block("b")

        assertThat(a.heightDp).isWithin(TOLERANCE).of(22f)
        assertThat(b.topDp - (a.topDp + a.heightDp)).isWithin(TOLERANCE).of(2f)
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
    fun `겹친 A와 B 옆에 가장 먼저 만든 C를 나중에 끌어 놓으면 C가 오른쪽 끝 칸이고 A와 B의 칸은 그대로다`() {
        val viewModel = viewModel(
            task("a", start = "10:00", estimated = 60, order = 1),
            task("b", start = "10:00", estimated = 60, order = 2),
            task("c", start = "10:00", estimated = 60, order = 0, droppedAt = "2026-10-05T01:00:00.000Z"),
        )

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("b").column).isEqualTo(1)
        assertThat(viewModel.block("c").column).isEqualTo(2)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3)
    }

    @Test
    fun `끌어 놓은 시각이 없는 할 일끼리는 만든 시각 순으로 칸을 채운다`() {
        val viewModel = viewModel(
            task("a", start = "10:00", estimated = 60, order = 1),
            task("b", start = "10:00", estimated = 60, order = 2),
            task("c", start = "10:00", estimated = 60, order = 0),
        )

        assertThat(viewModel.block("c").column).isEqualTo(0)
        assertThat(viewModel.block("a").column).isEqualTo(1)
        assertThat(viewModel.block("b").column).isEqualTo(2)
    }

    @Test
    fun `23시에 시작한 120분 할 일은 그날은 자정까지 다음 날은 자정부터 한 시간으로 두 조각이다`() {
        val late = task("late", start = "23:00", estimated = 120)
        val viewModel = viewModel(late)
        dayFlow(DAY.plusDays(1)).value = listOf(late)

        assertThat(viewModel.block("late").topDp).isWithin(TOLERANCE).of(2209f)
        assertThat(viewModel.block("late").heightDp).isWithin(TOLERANCE).of(94f)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.uiState.value.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.block("late").topDp).isWithin(TOLERANCE).of(1f)
        assertThat(viewModel.block("late").heightDp).isWithin(TOLERANCE).of(94f)
    }

    @Test
    fun `하위 할 일 메타는 블록 높이가 50dp 이상이고 하위가 있을 때만 보인다`() {
        val viewModel = viewModel(
            task("short", start = "01:00", estimated = 32, subtasks = 2, order = 1),
            task("fits", start = "03:00", estimated = 33, subtasks = 2, order = 2),
            task("noSubtasks", start = "05:00", estimated = 180, subtasks = 0, order = 3),
        )

        assertThat(viewModel.block("short").heightDp).isLessThan(50f)
        assertThat(viewModel.block("short").showsSubtaskMeta).isFalse()
        assertThat(viewModel.block("fits").heightDp).isAtLeast(50f)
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
    fun `일반 할 일과 샘플 할 일은 선택하고 옮길 수 있고 블록 길이는 예상 시간이다`() {
        val viewModel = viewModel(
            task("a", start = "10:05", estimated = 50, order = 1),
            task("b", start = "14:00", isSample = true, order = 2),
        )

        assertThat(viewModel.block("a").isSelectable).isTrue()
        assertThat(viewModel.block("a").isDraggable).isTrue()
        assertThat(viewModel.block("a").startMinute).isEqualTo(605)
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(50)
        assertThat(viewModel.block("b").isSelectable).isTrue()
        assertThat(viewModel.block("b").isDraggable).isTrue()
    }

    @Test
    fun `지난 날의 할 일도 옮길 수 있다`() {
        val viewModel = viewModel()
        val yesterday = DAY.minusDays(1)
        dayFlow(yesterday).value = listOf(task("a", start = "10:00", plannedFor = yesterday))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(yesterday))

        assertThat(viewModel.block("a").isDraggable).isTrue()
    }

    @Test
    fun `완료한 할 일은 선택할 수 있지만 옮길 수 없다`() {
        val viewModel = viewModel(task("a", start = "10:00", isDone = true))

        assertThat(viewModel.block("a").isSelectable).isTrue()
        assertThat(viewModel.block("a").isDraggable).isFalse()
    }

    @Test
    fun `전날에서 자정을 넘겨 이어진 조각은 선택도 옮기기도 안 되고 길이는 자르기 전 값이다`() {
        val viewModel = viewModel(task("a", start = "23:00", estimated = 120, plannedFor = DAY.minusDays(1)))

        assertThat(viewModel.block("a").isSelectable).isFalse()
        assertThat(viewModel.block("a").isDraggable).isFalse()
        assertThat(viewModel.block("a").startMinute).isEqualTo(0)
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(120)
    }

    @Test
    fun `체크하면 쓰기 뒤 계측 맵 전체가 todo와 같은 키로 나가고 from은 쓰기 전 상태다`() {
        val item = task("a", subtasks = 3, completedSubtasks = 1, estimated = 25, isSample = true)
        val viewModel = viewModel(item)
        coEvery { repository.setTaskDone("a", DAY, true) } answers {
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
        coEvery { repository.setTaskDone("a", DAY, false) } returns true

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
        coEvery { repository.setTaskDone("a", DAY, true) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        assertThat(statusChangedEvent()["size_at_creation"]).isNull()
    }

    @Test
    fun `전날 할 일은 그 행의 plannedFor로 쓴다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(task("a", start = "23:00", estimated = 120, plannedFor = yesterday))
        coEvery { repository.setTaskDone(any(), any(), any()) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        coVerify(exactly = 1) { repository.setTaskDone("a", yesterday, true) }
    }

    @Test
    fun `바뀐 행이 없으면 계측하지 않는다`() {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setTaskDone(any(), any(), any()) } returns false

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `모르는 id는 쓰지도 계측하지도 않는다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("ghost"))

        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `쓰기가 실패하면 메시지를 내고 계측하지 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setTaskDone(any(), any(), any()) } throws IllegalStateException("disk")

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
        coEvery { repository.setTaskDone(any(), any(), any()) } throws CancellationException("cancelled")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `놓으면 새 시각으로 쓰고 예상 시간은 두고 알림은 옮기고 놓은 시각을 찍는다`() {
        val viewModel = viewModel(task("a", start = "10:05"))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(11, 15),
                EstimatedMinutesWrite.Keep,
                ReminderMove.Shift,
                DroppedAtWrite.Stamp,
            )
        }
    }

    @Test
    fun `하위 합으로 그려지는 할 일을 놓으면 소요시간을 쓰지 않는다`() {
        val viewModel = viewModel(task("a", estimated = null, subtaskMinutes = 30))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(14, 0)))

        coVerify(exactly = 1) { repository.placeTask("a", DAY, LocalTime.of(14, 0), EstimatedMinutesWrite.Keep, any(), any()) }
    }

    @Test
    fun `소요시간 없는 할 일을 언제든지 줄에 놓으면 소요시간을 쓰지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = null))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))

        coVerify(exactly = 1) { repository.placeTask("a", DAY, null, EstimatedMinutesWrite.Keep, any(), any()) }
    }

    @Test
    fun `놓기는 그 행의 plannedFor로 쓴다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(task("a", start = "23:00", estimated = 120, plannedFor = yesterday))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(22, 0)))

        coVerify(exactly = 1) {
            repository.placeTask("a", yesterday, LocalTime.of(22, 0), any(), any(), any())
        }
    }

    @Test
    fun `아래쪽 점을 놓으면 새 길이로 쓰고 알림은 옮기고 놓은 시각은 건드리지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(10, 0),
                EstimatedMinutesWrite.Set(90),
                ReminderMove.Shift,
                DroppedAtWrite.Keep,
            )
        }
    }

    @Test
    fun `위쪽 점을 놓으면 바뀐 시작 시각과 새 길이로 쓴다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(9, 30), 90))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(9, 30),
                EstimatedMinutesWrite.Set(90),
                ReminderMove.Shift,
                DroppedAtWrite.Keep,
            )
        }
    }

    @Test
    fun `길이 조절은 그 행의 plannedFor로 쓴다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(task("a", start = "23:00", estimated = 120, plannedFor = yesterday))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(23, 0), 90))

        coVerify(exactly = 1) {
            repository.placeTask("a", yesterday, LocalTime.of(23, 0), any(), any(), any())
        }
    }

    @Test
    fun `모르는 id는 길이를 조절해도 쓰지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:00"))

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("ghost", LocalTime.of(10, 0), 90))

        coVerify(exactly = 0) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
        assertThat(viewModel.state.pendingResizes).isEmpty()
    }

    @Test
    fun `놓기 의도 하나는 실행 취소 효과 하나만 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        stubPlace(placedBefore(start = "10:05"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.Moved(LocalTime.of(11, 15))))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `놓기 쓰기가 실패하면 기록하고 말없이 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        val failure = IllegalStateException("disk")
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } throws failure

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `놓을 행이 없으면 기록 없이 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns null

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `놓기 취소는 돌아가는 사이드 이펙트도 기록도 내지 않는다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } throws CancellationException("cancelled")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `모르는 id는 놓아도 쓰지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:05"))

        viewModel.handleIntent(PlanContract.Intent.DropTask("ghost", LocalTime.of(11, 15)))

        coVerify(exactly = 0) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    private fun stubPlace(placed: PlacedPlanTask) {
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns placed
    }

    private fun placedBefore(
        start: String? = null,
        estimated: Int? = null,
        remindAt: Instant? = null,
        droppedAt: String? = null,
    ) = PlacedPlanTask(start?.let(LocalTime::parse), estimated, remindAt, droppedAt)

    @Test
    fun `되돌리기는 놓기 전 넷으로 쓰기를 한 번 부른다`() {
        val remindAt = instant(DAY, 9, 30)
        val viewModel = viewModel(task("a", start = "10:05"))
        stubPlace(placedBefore(start = "10:05", estimated = 45, remindAt = remindAt, droppedAt = "2026-10-01T00:00:00.000Z"))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(10, 5),
                EstimatedMinutesWrite.Set(45),
                ReminderMove.Restore(remindAt),
                DroppedAtWrite.Set("2026-10-01T00:00:00.000Z"),
            )
        }
        coVerify(exactly = 2) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `놓기 전에 끌어 놓은 시각이 없던 할 일은 그 기록을 지우게 넘긴다`() {
        val viewModel = viewModel(task("a", start = "10:05"))
        stubPlace(placedBefore(start = "10:05", estimated = 45))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(10, 5),
                EstimatedMinutesWrite.Set(45),
                ReminderMove.Restore(null),
                DroppedAtWrite.Set(null),
            )
        }
    }

    @Test
    fun `되돌리기는 그 행의 plannedFor로 쓴다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(task("a", start = "22:00", plannedFor = yesterday))
        stubPlace(placedBefore(start = "22:00"))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(21, 0)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask("a", yesterday, LocalTime.of(22, 0), EstimatedMinutesWrite.Set(null), any(), any())
        }
    }

    @Test
    fun `앞 놓기의 id로 온 되돌리기는 쓰지 않고 마지막 놓기만 되돌린다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"), task("b", start = "12:00"))
        stubPlace(placedBefore(start = "10:00"))
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 0)))
            viewModel.handleIntent(PlanContract.Intent.DropTask("b", LocalTime.of(13, 0)))
            assertThat((awaitItem() as PlanContract.SideEffect.ShowUndo).actionId).isEqualTo(1)
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            assertThat((awaitItem() as PlanContract.SideEffect.ShowUndo).actionId).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 2) { repository.placeTask(any(), any(), any(), any(), any(), any()) }

        viewModel.handleIntent(PlanContract.Intent.Undo(2))

        coVerify(exactly = 1) { repository.placeTask("b", DAY, any(), EstimatedMinutesWrite.Set(null), any(), any()) }
        coVerify(exactly = 3) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `새 놓기가 저장 중이어도 앞 놓기의 되돌리기는 쓰지 않고 안내를 닫는다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"), task("b", start = "12:00"))
        val second = CompletableDeferred<PlacedPlanTask?>()
        var calls = 0
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } coAnswers {
            if (++calls == 1) placedBefore(start = "10:00") else second.await()
        }

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 0)))
            assertThat((awaitItem() as PlanContract.SideEffect.ShowUndo).actionId).isEqualTo(1)

            viewModel.handleIntent(PlanContract.Intent.DropTask("b", LocalTime.of(13, 0)))
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            viewModel.handleIntent(PlanContract.Intent.Undo(1))

            coVerify(exactly = 2) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
            second.complete(placedBefore(start = "12:00"))
            assertThat((awaitItem() as PlanContract.SideEffect.ShowUndo).actionId).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `두 놓기의 저장 완료 순서가 뒤집혀도 마지막 놓기만 실행 취소 효과를 내고 되돌릴 수 있다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"), task("b", start = "12:00"))
        val first = CompletableDeferred<PlacedPlanTask?>()
        val second = CompletableDeferred<PlacedPlanTask?>()
        coEvery { repository.placeTask("a", any(), any(), any(), any(), any()) } coAnswers { first.await() }
        coEvery { repository.placeTask("b", any(), any(), any(), any(), any()) } coAnswers { second.await() }

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 0)))
            viewModel.handleIntent(PlanContract.Intent.DropTask("b", LocalTime.of(13, 0)))

            second.complete(placedBefore(start = "12:00"))
            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(2, PlanContract.UndoMessage.Moved(LocalTime.of(13, 0))))
            first.complete(placedBefore(start = "10:00"))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 2) { repository.placeTask(any(), any(), any(), any(), any(), any()) }

        viewModel.handleIntent(PlanContract.Intent.Undo(2))

        coVerify(exactly = 1) {
            repository.placeTask("b", DAY, LocalTime.of(12, 0), EstimatedMinutesWrite.Set(null), any(), any())
        }
    }

    @Test
    fun `같은 id의 두 번째 되돌리기는 쓰지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:05"))
        stubPlace(placedBefore(start = "10:05"))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 2) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `놓기가 실패하면 되돌릴 기록이 없어 되돌리기는 쓰지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:05"))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns null
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `넣기는 제목과 시작 시각을 싣고 되돌리면 시작 시각이 없어지고 알림은 놓기 전 값이다`() = runTest {
        val remindAt = instant(DAY, 14, 30)
        val viewModel = viewModel(task("a", estimated = null))
        stubPlace(placedBefore(remindAt = remindAt))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.Placed("a", LocalTime.of(15, 0))))
            cancelAndIgnoreRemainingEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask("a", DAY, null, EstimatedMinutesWrite.Set(null), ReminderMove.Restore(remindAt), DroppedAtWrite.Set(null))
        }
    }

    @Test
    fun `시각 지우기는 언제든지로 옮겼다고 하고 되돌리면 놓기 전 시각의 블록이다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"))
        stubPlace(placedBefore(start = "10:00", estimated = 60, droppedAt = "2026-10-01T00:00:00.000Z"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))

            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.ToAnytime))
            cancelAndIgnoreRemainingEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(10, 0),
                EstimatedMinutesWrite.Set(60),
                ReminderMove.Restore(null),
                DroppedAtWrite.Set("2026-10-01T00:00:00.000Z"),
            )
        }
    }

    @Test
    fun `아래쪽 점으로 소요시간 없던 블록을 90분으로 늘리면 30분 늘림과 끝 시각을 싣고 되돌리면 소요시간이 없어진다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = null))
        stubPlace(placedBefore(start = "10:00"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(
                    1,
                    PlanContract.UndoMessage.Resized(minutesDelta = 30, edge = LocalTime.of(11, 30), fromTop = false),
                ),
            )
            cancelAndIgnoreRemainingEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask("a", DAY, LocalTime.of(10, 0), EstimatedMinutesWrite.Set(null), ReminderMove.Restore(null), DroppedAtWrite.Set(null))
        }
    }

    @Test
    fun `하위 합이 길이인 블록의 늘린 분은 놓기 전 하위 합에서 센다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = null, subtaskMinutes = 30))
        stubPlace(placedBefore(start = "10:00"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 45))

            assertThat((awaitItem() as PlanContract.SideEffect.ShowUndo).message)
                .isEqualTo(PlanContract.UndoMessage.Resized(minutesDelta = 15, edge = LocalTime.of(10, 45), fromTop = false))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `위쪽 점으로 줄이면 줄인 분과 새 시작 시각을 싣고 되돌리면 시작 시각과 알림도 놓기 전 값이다`() = runTest {
        val remindAt = instant(DAY, 9, 45)
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        stubPlace(placedBefore(start = "10:00", estimated = 60, remindAt = remindAt))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 30), 30))

            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(
                    1,
                    PlanContract.UndoMessage.Resized(minutesDelta = -30, edge = LocalTime.of(10, 30), fromTop = true),
                ),
            )
            cancelAndIgnoreRemainingEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(10, 0),
                EstimatedMinutesWrite.Set(60),
                ReminderMove.Restore(remindAt),
                DroppedAtWrite.Set(null),
            )
        }
    }

    @Test
    fun `되돌린 값이 방출되면 블록은 놓기 전 자리에 있고 대기 값은 비어 있다`() {
        val viewModel = viewModel(task("a", start = "10:00"))
        stubPlace(placedBefore(start = "10:00", estimated = 60))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
        dayFlow(DAY).value = listOf(task("a", start = "15:00", droppedAt = "2026-10-06T00:00:00.000Z"))
        assertThat(viewModel.block("a").startMinute).isEqualTo(900)

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.state.pendingResizes).isEmpty()
        dayFlow(DAY).value = listOf(task("a", start = "10:00"))
        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(600)
    }

    @Test
    fun `되돌리기 쓰기가 실패하면 크래시 리포트를 남기고 되돌리지 못했다고 알린다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        val failure = IllegalStateException("disk")
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returnsMany
            listOf(placedBefore(start = "10:05")) andThenThrows failure

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

            viewModel.handleIntent(PlanContract.Intent.Undo(1))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.UndoFailed)
            expectNoEvents()
        }
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `되돌리기 쓰기가 null이면 크래시 기록 없이 되돌리지 못했다고 알린다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:05"))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returnsMany
            listOf(placedBefore(start = "10:05"), null)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

            viewModel.handleIntent(PlanContract.Intent.Undo(1))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.UndoFailed)
            expectNoEvents()
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `VM이 지워져도 되돌리기 쓰기를 끝낸다`() {
        val gate = CompletableDeferred<Unit>()
        var finished = false
        var calls = 0
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } coAnswers {
            if (++calls > 1) {
                gate.await()
                finished = true
            }
            placedBefore(start = "10:05")
        }
        val viewModel = viewModel(task("a", start = "10:05"))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))
        viewModel.viewModelScope.cancel()
        gate.complete(Unit)

        assertThat(finished).isTrue()
    }

    @Test
    fun `수정 시트 저장은 실행 취소 안내를 닫고 뒤따른 되돌리기는 쓰지 않는다`() = runTest {
        val viewModel = editViewModel(detail("a", startTime = LocalTime.of(10, 5), estimated = 60))
        dayFlow(DAY).value = listOf(task("a", start = "10:05"))
        stubPlace(placedBefore(start = "10:05", estimated = 60))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)
            viewModel.handleIntent(PlanContract.Intent.OpenTask("a"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) { repository.updateTaskDetails("a", "고친 제목", any(), any()) }
        coVerify(exactly = 1) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    private fun stubSchedules(rejected: Set<String> = emptySet(), before: Map<String, PlanTaskSchedule> = emptyMap()) =
        mutableListOf<List<PlanTaskSchedule>>().also { writes ->
            coEvery { repository.setSchedules(capture(writes)) } answers {
                firstArg<List<PlanTaskSchedule>>().map {
                    PlanScheduleChange(before[it.id] ?: PlanTaskSchedule(it.id, DAY, null, null), isReminderRejected = it.id in rejected)
                }
            }
        }

    @Test
    fun `시작 시각 없이 옮기면 모두 고른 날짜의 시작 시각 없는 할 일이 되고 각자의 알림은 그대로다`() {
        val remindA = instant(DAY, 9, 0)
        val viewModel = viewModel(task("a", start = "10:00", remindAt = remindA), task("b"), task("c", start = "15:00"))
        val writes = stubSchedules()

        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b", "c"), DAY.plusDays(2), null, 10))

        assertThat(writes.single()).containsExactly(
            PlanTaskSchedule("a", DAY.plusDays(2), null, remindA),
            PlanTaskSchedule("b", DAY.plusDays(2), null, null),
            PlanTaskSchedule("c", DAY.plusDays(2), null, null),
        )
    }

    @Test
    fun `시작 시각과 간격을 골라 옮기면 모두 같은 시작 시각이고 알림은 간격만큼 앞선다`() {
        val viewModel = viewModel(task("a", remindAt = instant(DAY, 8, 0)), task("b"), task("c"))
        val writes = stubSchedules()
        val day = DAY.plusDays(1)

        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b", "c"), day, LocalTime.of(14, 0), 30))

        assertThat(writes.single().map { it.startTime }.toSet()).containsExactly(LocalTime.of(14, 0))
        assertThat(writes.single().map { it.remindAt }.toSet()).containsExactly(instant(day, 13, 30))
    }

    @Test
    fun `시작 시각만 고르고 간격을 고르지 않으면 모든 알림을 지운다`() {
        val viewModel = viewModel(task("a", remindAt = instant(DAY, 8, 0)), task("b", remindAt = instant(DAY, 9, 0)))
        val writes = stubSchedules()

        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b"), DAY, LocalTime.of(14, 0), null))

        assertThat(writes.single().map { it.remindAt }).containsExactly(null, null)
    }

    @Test
    fun `일괄 옮기기는 개수와 알림 거절 여부를 담은 실행 취소 안내를 낸다`() = runTest {
        val viewModel = viewModel(task("a"), task("b"))
        stubSchedules(rejected = setOf("a"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b"), DAY, LocalTime.of(9, 0), 10))

            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.TasksMoved(DAY, count = 2, isReminderRejected = true)),
            )
        }
    }

    @Test
    fun `일괄 옮기기는 그새 사라진 할 일을 빼고 세며 옮긴 할 일이 없으면 안내를 내지 않는다`() = runTest {
        val viewModel = viewModel(task("a"), task("b"), task("c"))
        coEvery { repository.setSchedules(any()) } returnsMany listOf(
            listOf(PlanScheduleChange(PlanTaskSchedule("a", DAY, null, null), isReminderRejected = false)),
            emptyList(),
        )

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b", "c"), DAY, null, null))
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.TasksMoved(DAY, count = 1, isReminderRejected = false)),
            )

            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("b", "c"), DAY, null, null))
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            expectNoEvents()
        }
    }

    @Test
    fun `일괄 옮기기의 실행 취소가 되돌린 할 일이 없으면 되돌리지 못했다고 알린다`() = runTest {
        val viewModel = viewModel(task("a"))
        coEvery { repository.setSchedules(any()) } returnsMany listOf(
            listOf(PlanScheduleChange(PlanTaskSchedule("a", DAY, null, null), isReminderRejected = false)),
            emptyList(),
        )

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a"), DAY.plusDays(1), null, null))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

            viewModel.handleIntent(PlanContract.Intent.Undo(1))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.UndoFailed)
            expectNoEvents()
        }
    }

    @Test
    fun `일괄 옮기기의 실행 취소는 저장소가 쓰기 직전에 읽은 날짜와 시작 시각과 알림으로 한 번에 쓴다`() {
        val remindA = instant(DAY, 9, 0)
        // 앞선 놓기의 방출이 아직 오지 않아 화면 상태는 10시지만 행은 이미 11시다.
        val viewModel = viewModel(task("a", start = "10:00"), task("b"))
        val writes = stubSchedules(
            before = mapOf(
                "a" to PlanTaskSchedule("a", DAY, LocalTime.of(11, 0), remindA),
                "b" to PlanTaskSchedule("b", DAY, null, null),
            ),
        )
        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b"), DAY.plusDays(3), LocalTime.of(14, 0), 10))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        assertThat(writes).hasSize(2)
        assertThat(writes[1]).containsExactly(
            PlanTaskSchedule("a", DAY, LocalTime.of(11, 0), remindA),
            PlanTaskSchedule("b", DAY, null, null),
        )
    }

    @Test
    fun `일괄 삭제는 개수를 담은 안내를 내고 실행 취소는 지운 할 일을 그 삭제 시각으로 모두 되살린다`() = runTest {
        val viewModel = viewModel(task("a"), task("b"), task("c"))
        coEvery { repository.deleteAll(any()) } returns PlanDeletion(listOf("a", "b", "c"), "2026-10-05T03:00:00.000Z")
        coEvery { repository.restoreAll(any(), any()) } returns 3

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DeleteTasks(listOf("a", "b", "c")))
            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.TasksDeleted(count = 3)))
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) { repository.deleteAll(listOf("a", "b", "c")) }
        coVerify(exactly = 1) { repository.restoreAll(listOf("a", "b", "c"), "2026-10-05T03:00:00.000Z") }
    }

    @Test
    fun `일괄 삭제는 실제로 지운 할 일만 세고 실행 취소가 되살린 할 일이 없으면 되돌리지 못했다고 알린다`() = runTest {
        val viewModel = viewModel(task("a"), task("b"), task("c"))
        coEvery { repository.deleteAll(any()) } returns PlanDeletion(listOf("a", "c"), "2026-10-05T03:00:00.000Z")
        coEvery { repository.restoreAll(any(), any()) } returns 0

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DeleteTasks(listOf("a", "b", "c")))
            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.TasksDeleted(count = 2)))

            viewModel.handleIntent(PlanContract.Intent.Undo(1))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.UndoFailed)
            expectNoEvents()
        }
        coVerify(exactly = 1) { repository.restoreAll(listOf("a", "c"), "2026-10-05T03:00:00.000Z") }
    }

    @Test
    fun `놓기 뒤에 일괄 삭제를 하면 실행 취소는 일괄 삭제만 되돌리고 놓기는 남긴다`() {
        val viewModel = viewModel(task("a", start = "10:05"), task("b"))
        stubPlace(placedBefore(start = "10:05", estimated = 60))
        coEvery { repository.deleteAll(any()) } returns PlanDeletion(listOf("b"), "2026-10-05T03:00:00.000Z")
        coEvery { repository.restoreAll(any(), any()) } returns 1
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))
        viewModel.handleIntent(PlanContract.Intent.DeleteTasks(listOf("b")))

        viewModel.handleIntent(PlanContract.Intent.Undo(1))
        viewModel.handleIntent(PlanContract.Intent.Undo(2))

        coVerify(exactly = 1) { repository.restoreAll(listOf("b"), any()) }
        coVerify(exactly = 1) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `일괄 옮기기 뒤 수정 시트 저장은 안내를 닫고 그 일괄 옮기기는 되돌릴 수 없다`() = runTest {
        val viewModel = editViewModel(detail("a", startTime = LocalTime.of(10, 5), estimated = 60))
        dayFlow(DAY).value = listOf(task("a", start = "10:05"))
        val writes = stubSchedules()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a"), DAY.plusDays(1), null, null))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)
            viewModel.handleIntent(PlanContract.Intent.OpenTask("a"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        assertThat(writes).hasSize(1)
    }

    @Test
    fun `수정 시트 저장 때 쓰는 중이던 놓기는 끝나도 되돌릴 기록을 남기지 않는다`() = runTest {
        val viewModel = editViewModel(detail("a", startTime = LocalTime.of(10, 5), estimated = 60))
        dayFlow(DAY).value = listOf(task("a", start = "10:05"))
        val write = holdWrite()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))
            viewModel.handleIntent(PlanContract.Intent.OpenTask("a"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)
            write.complete(placedBefore(start = "10:05", estimated = 60))

            expectNoEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) { repository.placeTask(any(), any(), any(), any(), any(), any()) }
    }

    private fun holdWrite() = CompletableDeferred<PlacedPlanTask?>().also { write ->
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } coAnswers { write.await() }
    }

    @Test
    fun `소요시간 없는 카드를 놓으면 쓰기 전에 60분 블록이 생기고 줄에서 빠지며 60분을 소요시간으로 쓴다`() {
        val viewModel = viewModel(task("a", estimated = null))
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        assertThat(viewModel.block("a").startMinute).isEqualTo(900)
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(60)
        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(heightOf(60))
        assertThat(viewModel.anytimeRow.tasks).isEmpty()
        coVerify(exactly = 1) {
            repository.placeTask(
                "a",
                DAY,
                LocalTime.of(15, 0),
                EstimatedMinutesWrite.Set(60),
                ReminderMove.Shift,
                DroppedAtWrite.Stamp,
            )
        }
    }

    @Test
    fun `블록을 줄에 놓으면 쓰기 전에 블록이 사라지고 줄의 원래 자리에 선다`() {
        val viewModel = viewModel(
            task("b", sortOrder = 1024),
            task("a", start = "10:00", sortOrder = 2048),
            task("c", sortOrder = 3072),
        )
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))

        assertThat(viewModel.blocks).isEmpty()
        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("b", "a", "c").inOrder()
        coVerify(exactly = 1) {
            repository.placeTask("a", DAY, null, EstimatedMinutesWrite.Keep, ReminderMove.Shift, DroppedAtWrite.Keep)
        }
    }

    @Test
    fun `다른 할 일의 방출이 먼저 와도 놓은 자리를 지킨다`() {
        val viewModel = viewModel(task("a"), task("b", start = "09:00"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        dayFlow(DAY).value = listOf(task("a"), task("b", start = "09:00", isDone = true))

        assertThat(viewModel.block("a").startMinute).isEqualTo(900)
        assertThat(viewModel.anytimeRow.tasks).isEmpty()
        assertThat(viewModel.state.pendingStarts).containsExactly("a", LocalTime.of(15, 0))
    }

    @Test
    fun `놓은 시각이 방출되면 대기 값이 비고 블록은 방출된 값으로 남는다`() {
        val viewModel = viewModel(task("a"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        dayFlow(DAY).value = listOf(task("a", start = "15:00", droppedAt = "2026-10-06T00:00:00.000Z"))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(900)
        assertThat(viewModel.anytimeRow.tasks).isEmpty()
    }

    @Test
    fun `같은 할 일을 일괄 옮기면 앞선 놓기와 조절의 대기 값이 빈다`() {
        val viewModel = viewModel(task("a"), task("b", start = "09:00"))
        holdWrite()
        stubSchedules()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
        viewModel.handleIntent(PlanContract.Intent.ResizeTask("b", LocalTime.of(9, 0), 90))

        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a", "b"), DAY, LocalTime.of(16, 0), null))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.state.pendingResizes).isEmpty()
    }

    @Test
    fun `시각을 지운 방출이 오면 대기 값이 빈다`() {
        val viewModel = viewModel(task("a", start = "10:00"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))

        dayFlow(DAY).value = listOf(task("a"))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.blocks).isEmpty()
        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `놓기 쓰기가 실패하면 원래 자리로 돌아가고 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a"))
        val write = holdWrite()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
            assertThat(viewModel.block("a").startMinute).isEqualTo(900)

            write.completeExceptionally(IllegalStateException("disk"))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.blocks).isEmpty()
        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `놓을 행이 없으면 원래 자리로 돌아가고 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"))
        val write = holdWrite()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))
            assertThat(viewModel.blocks).isEmpty()

            write.complete(null)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(600)
        assertThat(viewModel.anytimeRow.tasks).isEmpty()
    }

    @Test
    fun `같은 할 일을 다시 놓은 뒤 앞선 놓기가 실패해도 뒤의 놓은 자리를 지킨다`() = runTest {
        val viewModel = viewModel(task("a"))
        val firstWrite = holdWrite()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
            holdWrite()
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(16, 0)))

            firstWrite.completeExceptionally(IllegalStateException("disk"))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.pendingStarts).containsExactly("a", LocalTime.of(16, 0))
        assertThat(viewModel.block("a").startMinute).isEqualTo(960)
        assertThat(viewModel.anytimeRow.tasks).isEmpty()
    }

    @Test
    fun `줄에 다시 놓은 뒤 앞선 시각 놓기가 실패해도 줄에 놓은 자리를 지킨다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00"))
        val firstWrite = holdWrite()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
            holdWrite()
            viewModel.handleIntent(PlanContract.Intent.DropTask("a", null))

            firstWrite.complete(null)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.pendingStarts).containsExactly("a", null)
        assertThat(viewModel.blocks).isEmpty()
        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `대기 중인 할 일이 방출에서 사라지면 대기 값이 빈다`() {
        val viewModel = viewModel(task("a"), task("b", start = "09:00"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        dayFlow(DAY).value = listOf(task("b", start = "09:00"))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.blocks.map { it.id }).containsExactly("b")
    }

    @Test
    fun `날짜가 바뀌면 대기 값을 비운다`() {
        val viewModel = viewModel(task("a"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.pendingStarts).isEmpty()
    }

    @Test
    fun `겹친 블록 사이에 놓으면 놓은 블록이 마지막 칸에 서고 방출 뒤에도 칸이 같다`() {
        val viewModel = viewModel(
            task("a", order = 0),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(10, 30)))

        assertThat(viewModel.block("x").column).isEqualTo(0)
        assertThat(viewModel.block("y").column).isEqualTo(1)
        assertThat(viewModel.block("a").column).isEqualTo(2)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3)

        dayFlow(DAY).value = listOf(
            task("a", start = "10:30", order = 0, droppedAt = "2026-10-06T00:00:00.000Z"),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").column).isEqualTo(2)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3)
    }

    @Test
    fun `길이를 조절하면 쓰기 전에 블록이 새 시작과 길이로 그려진다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(9, 30), 90))

        assertThat(viewModel.block("a").startMinute).isEqualTo(570)
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(90)
        assertThat(viewModel.block("a").heightDp).isWithin(TOLERANCE).of(heightOf(90))
        assertThat(viewModel.state.pendingResizes)
            .containsExactly("a", PlanContract.PendingResize(LocalTime.of(9, 30), 90))
    }

    @Test
    fun `아래쪽 점을 놓은 뒤 옛 길이를 실은 방출이 와도 새 길이를 유지하고 새 길이가 방출되면 대기 값이 빈다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        dayFlow(DAY).value = listOf(task("a", start = "10:00", estimated = 60), task("b", start = "12:00"))

        assertThat(viewModel.state.pendingResizes)
            .containsExactly("a", PlanContract.PendingResize(LocalTime.of(10, 0), 90))
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(90)

        dayFlow(DAY).value = listOf(task("a", start = "10:00", estimated = 90), task("b", start = "12:00"))

        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(90)
    }

    @Test
    fun `겹친 블록 셋 중 0번 칸 블록의 길이를 아래쪽 점으로 바꿔도 0번 칸에 남고 방출 뒤에도 같다`() {
        val viewModel = viewModel(
            task("a", start = "10:00", order = 0),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("x").column).isEqualTo(1)
        assertThat(viewModel.block("y").column).isEqualTo(2)

        dayFlow(DAY).value = listOf(
            task("a", start = "10:00", estimated = 90, order = 0),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )

        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3)
    }

    @Test
    fun `겹친 블록 셋 중 0번 칸 블록의 길이를 위쪽 점으로 바꿔도 0번 칸에 남고 방출 뒤에도 같다`() {
        val viewModel = viewModel(
            task("a", start = "10:00", order = 0),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(9, 30), 90))

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("x").column).isEqualTo(1)
        assertThat(viewModel.block("y").column).isEqualTo(2)

        dayFlow(DAY).value = listOf(
            task("a", start = "09:30", estimated = 90, order = 0),
            task("x", start = "10:00", order = 1),
            task("y", start = "10:00", order = 2),
        )

        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.blocks.map { it.columnCount }).containsExactly(3, 3, 3)
    }

    @Test
    fun `길이 조절 쓰기가 실패하면 기록하고 옛 길이로 돌아가고 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        val write = holdWrite()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(9, 30), 90))
            assertThat(viewModel.block("a").blockMinutes).isEqualTo(90)

            write.completeExceptionally(IllegalStateException("disk"))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.ResizeFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        // await()가 던질 때 예외를 복제하므로 인스턴스가 아니라 타입으로 맞춘다.
        verify(exactly = 1) { crashReporter.recordException(ofType<IllegalStateException>()) }
        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(600)
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(60)
    }

    @Test
    fun `길이를 조절할 행이 없으면 기록 없이 옛 길이로 돌아가고 돌아가는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        val write = holdWrite()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))
            assertThat(viewModel.block("a").blockMinutes).isEqualTo(90)

            write.complete(null)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.ResizeFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(60)
    }

    @Test
    fun `길이 조절 취소는 돌아가는 사이드 이펙트도 기록도 내지 않는다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } throws CancellationException("cancelled")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `같은 할 일을 다시 조절한 뒤 앞선 조절이 실패해도 뒤의 대기 값을 지킨다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        val firstWrite = holdWrite()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))
            holdWrite()
            viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 120))

            firstWrite.completeExceptionally(IllegalStateException("disk"))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.ResizeFailed("a"))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.pendingResizes)
            .containsExactly("a", PlanContract.PendingResize(LocalTime.of(10, 0), 120))
        assertThat(viewModel.block("a").blockMinutes).isEqualTo(120)
    }

    @Test
    fun `조절 대기 중인 할 일이 방출에서 사라지면 대기 값이 빈다`() {
        val viewModel = viewModel(task("a", start = "10:00"), task("b", start = "09:00"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        dayFlow(DAY).value = listOf(task("b", start = "09:00"))

        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.blocks.map { it.id }).containsExactly("b")
    }

    @Test
    fun `날짜가 바뀌면 조절 대기 값을 비운다`() {
        val viewModel = viewModel(task("a", start = "10:00"))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.pendingResizes).isEmpty()
    }

    @Test
    fun `조절 대기 중인 할 일을 놓으면 조절 대기 값이 지워져 놓은 자리를 덮지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(10, 0), 90))

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        assertThat(viewModel.state.pendingResizes).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(900)
    }

    @Test
    fun `놓기 대기 중인 할 일의 길이를 조절하면 놓기 대기 값이 지워져 조절이 끝난 뒤 옛 놓기 자리로 돌아가지 않는다`() {
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60))
        holdWrite()
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))

        viewModel.handleIntent(PlanContract.Intent.ResizeTask("a", LocalTime.of(14, 0), 120))

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").startMinute).isEqualTo(840)
    }

    @Test
    fun `NavigateToSettings는 설정 화면으로 이동하는 사이드 이펙트를 낸다`() = kotlinx.coroutines.test.runTest {
        val viewModel = viewModel(task("a"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.NavigateToSettings)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.NavigateToSettings)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `NavigateToNotice는 소식 목록으로 이동하는 사이드 이펙트를 낸다`() = runTest {
        val viewModel = viewModel(task("a"))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.NavigateToNotice)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.NavigateToNotice)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `추가 시트를 열면 editing을 켜고 닫으면 끈다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        coVerify { engagement.setEditing(true) }

        viewModel.handleIntent(PlanContract.Intent.CloseAdd)
        coVerify { engagement.setEditing(false) }
    }

    @Test
    fun `오늘 복귀 때 한 번 남기고 Room 재방출에는 남기지 않는다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.Resumed)
        dayFlow(DAY).value = listOf(task("a"), task("b"))

        coVerify(exactly = 1) { engagement.recordTodayTasksViewed(DAY.toString()) }
    }

    @Test
    fun `다른 날을 보는 중 복귀하면 남기지 않고 오늘로 돌아와 로드되면 남긴다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(2)))
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        coVerify(exactly = 0) { engagement.recordTodayTasksViewed(any()) }

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))
        coVerify(exactly = 1) { engagement.recordTodayTasksViewed(DAY.toString()) }
    }

    @Test
    fun `첫 로드 전에 화면을 떠나면 로드가 끝나도 남기지 않는다`() {
        val held = holdDay(DAY)
        val viewModel = PlanViewModel(repository, eventRepository, engagement, SavePlanEditUseCase(repository), analytics, crashReporter, SavedStateHandle())

        viewModel.handleIntent(PlanContract.Intent.Resumed)
        viewModel.handleIntent(PlanContract.Intent.Paused)
        held.tryEmit(listOf(task("a")))

        assertThat(viewModel.state.isDayLoaded).isTrue()
        coVerify(exactly = 0) { engagement.recordTodayTasksViewed(any()) }
    }

    @Test
    fun `Resumed를 반복해도 같은 날을 다시 구독하지 않는다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.Resumed)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        verify(exactly = 1) { repository.observeDay(DAY) }
        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("a")
    }

    @Test
    fun `자정 뒤 Resumed는 today만 바꾸고 고른 날짜와 할 일은 그대로이며 새 날을 구독하지 않는다`() {
        val viewModel = viewModel(task("a"))
        val tomorrow = DAY.plusDays(1)

        today = tomorrow
        viewModel.handleIntent(PlanContract.Intent.Resumed)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        assertThat(viewModel.state.today).isEqualTo(tomorrow)
        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.day).isEqualTo(DAY)
        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("a")
        verify(exactly = 0) { repository.observeDay(tomorrow) }
        verify(exactly = 1) { repository.observeDay(DAY) }
    }

    @Test
    fun `다른 날을 고른 뒤 Resumed가 와도 고른 날짜는 오늘로 돌아가지 않는다`() {
        val viewModel = viewModel(task("a"))
        val other = DAY.plusDays(2)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(other))
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        assertThat(viewModel.state.selectedDay).isEqualTo(other)
        assertThat(viewModel.state.day).isEqualTo(other)
        verify(exactly = 1) { repository.observeDay(DAY) }
    }

    @Test
    fun `날짜 줄은 수요일이면 그 주 월요일부터 일요일이다`() {
        today = LocalDate.of(2026, 10, 7)
        val viewModel = viewModel(day = today)

        val week = viewModel.visibleWeek

        assertThat(week.map { it.date }).containsExactlyElementsIn(weekFrom(LocalDate.of(2026, 10, 5))).inOrder()
        assertThat(week.filter { it.isToday }.map { it.date }).containsExactly(today)
        assertThat(week.filter { it.isSelected }.map { it.date }).containsExactly(today)
        verify(exactly = 1) { repository.observeDaysWithTasks(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 18)) }
    }

    @Test
    fun `일요일은 그 주의 마지막 칸이다`() {
        today = LocalDate.of(2026, 10, 4)
        val viewModel = viewModel(day = today)

        assertThat(viewModel.visibleWeek.map { it.date })
            .containsExactlyElementsIn(weekFrom(LocalDate.of(2026, 9, 28)))
            .inOrder()
        assertThat(viewModel.visibleWeek.last().isToday).isTrue()
    }

    @Test
    fun `월요일은 그 주의 첫 칸이다`() {
        val viewModel = viewModel()

        assertThat(viewModel.visibleWeek.map { it.date }).containsExactlyElementsIn(weekFrom(DAY)).inOrder()
        assertThat(viewModel.visibleWeek.first().isToday).isTrue()
    }

    @Test
    fun `일요일을 고른 채 자정을 넘겨 Resumed가 와도 그 주의 날짜 줄이 그대로이고 점을 다시 구독하지 않는다`() {
        val sunday = LocalDate.of(2026, 10, 4)
        today = sunday
        val viewModel = viewModel(day = sunday)

        today = sunday.plusDays(1)
        viewModel.handleIntent(PlanContract.Intent.Resumed)

        assertThat(viewModel.state.selectedDay).isEqualTo(sunday)
        assertThat(viewModel.visibleWeek.map { it.date }).containsExactlyElementsIn(weekFrom(LocalDate.of(2026, 9, 28))).inOrder()
        assertThat(viewModel.visibleWeek.single { it.isSelected }.date).isEqualTo(sunday)
        verify(exactly = 1) { repository.observeDaysWithTasks(any(), any()) }
    }

    @Test
    fun `방출된 날짜에는 점이 있고 고른 날은 점이 없다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)

        taskDates.value = setOf(DAY, tuesday)

        assertThat(viewModel.visibleWeek.filter { it.hasDot }.map { it.date }).containsExactly(tuesday)
    }

    @Test
    fun `할 일이 없고 캘린더 일정만 있는 날도 점이 있다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        val wednesday = DAY.plusDays(2)

        taskDates.value = setOf(tuesday)
        eventDates.value = setOf(wednesday)

        assertThat(viewModel.visibleWeek.filter { it.hasDot }.map { it.date }).containsExactly(tuesday, wednesday)
        verify { eventRepository.observeDaysWithEvents(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 18)) }
    }

    @Test
    fun `날짜를 누르면 점이 즉시 옮겨간다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        holdDay(tuesday)
        taskDates.value = setOf(DAY, tuesday)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.visibleWeek.filter { it.hasDot }.map { it.date }).containsExactly(DAY)
    }

    @Test
    fun `완료한 할 일만 있는 날도 점이 있다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        dayFlow(tuesday).value = listOf(task("done", plannedFor = tuesday, isDone = true))
        taskDates.value = setOf(tuesday)

        assertThat(viewModel.visibleWeek.single { it.date == tuesday }.hasDot).isTrue()
    }

    @Test
    fun `날짜 줄을 다음 주로 넘겨 멈추면 그 주 월요일을 고르고 그날을 읽는다`() {
        val viewModel = viewModel()
        val nextMonday = DAY.plusWeeks(1)
        dayFlow(nextMonday).value = listOf(task("n", plannedFor = nextMonday))

        viewModel.handleIntent(PlanContract.Intent.ShowWeek(nextMonday))

        assertThat(viewModel.state.selectedDay).isEqualTo(nextMonday)
        assertThat(viewModel.state.day).isEqualTo(nextMonday)
        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("n")
        verify(exactly = 1) { repository.observeDay(nextMonday) }
    }

    @Test
    fun `날짜 줄을 지난 주로 넘겨 멈추면 그 주 월요일을 고른다`() {
        val viewModel = viewModel()
        val lastMonday = DAY.minusWeeks(1)

        viewModel.handleIntent(PlanContract.Intent.ShowWeek(lastMonday))

        assertThat(viewModel.state.selectedDay).isEqualTo(lastMonday)
        verify(exactly = 1) { repository.observeDay(lastMonday) }
    }

    @Test
    fun `날짜 줄을 이번 주로 되돌려 멈추면 월요일이 아니라 오늘을 고른다`() {
        today = LocalDate.of(2026, 10, 7)
        val viewModel = viewModel(day = today)
        val thisMonday = LocalDate.of(2026, 10, 5)
        viewModel.handleIntent(PlanContract.Intent.ShowWeek(thisMonday.plusWeeks(1)))

        viewModel.handleIntent(PlanContract.Intent.ShowWeek(thisMonday))

        assertThat(viewModel.state.selectedDay).isEqualTo(today)
        assertThat(viewModel.state.day).isEqualTo(today)
    }

    @Test
    fun `날짜 줄이 고른 날과 같은 주에서 멈추면 아무것도 바뀌지 않는다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        viewModel.handleIntent(PlanContract.Intent.ShowWeek(DAY))

        assertThat(viewModel.state.selectedDay).isEqualTo(tuesday)
        verify(exactly = 1) { repository.observeDay(DAY) }
        verify(exactly = 1) { repository.observeDay(tuesday) }
    }

    @Test
    fun `날짜 줄을 넘기면 점을 새 주의 앞뒤 한 주로 다시 구독한다`() {
        val viewModel = viewModel()
        verify(exactly = 1) { repository.observeDaysWithTasks(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 18)) }

        viewModel.handleIntent(PlanContract.Intent.ShowWeek(DAY.plusWeeks(1)))

        verify(exactly = 1) { repository.observeDaysWithTasks(DAY, LocalDate.of(2026, 10, 25)) }
        verify(exactly = 2) { repository.observeDaysWithTasks(any(), any()) }
    }

    @Test
    fun `옆 주의 날짜 줄에도 점이 있다`() {
        today = LocalDate.of(2026, 10, 7)
        val viewModel = viewModel(day = today)
        val lastThursday = LocalDate.of(2026, 10, 1)
        val nextTuesday = LocalDate.of(2026, 10, 13)
        taskDates.value = setOf(lastThursday, nextTuesday)

        val lastWeek = viewModel.state.weekDaysOf(LocalDate.of(2026, 9, 28))
        val nextWeek = viewModel.state.weekDaysOf(LocalDate.of(2026, 10, 12))

        assertThat(lastWeek.filter { it.hasDot }.map { it.date }).containsExactly(lastThursday)
        assertThat(nextWeek.filter { it.hasDot }.map { it.date }).containsExactly(nextTuesday)
        assertThat(nextWeek.none { it.isToday || it.isSelected }).isTrue()
    }

    @Test
    fun `다른 주를 보다가 오늘을 고르면 이번 주의 오늘로 돌아온다`() {
        today = LocalDate.of(2026, 10, 7)
        val viewModel = viewModel(day = today)
        viewModel.handleIntent(PlanContract.Intent.ShowWeek(LocalDate.of(2026, 10, 12)))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(viewModel.state.today))

        assertThat(viewModel.visibleWeek.first().date).isEqualTo(LocalDate.of(2026, 10, 5))
        assertThat(viewModel.visibleWeek.single { it.isSelected }.isToday).isTrue()
        assertThat(viewModel.state.day).isEqualTo(today)
    }

    @Test
    fun `지난 주 날을 골라도 입력 시트가 그 날짜로 열린다`() {
        val viewModel = viewModel()
        val lastWednesday = DAY.minusDays(5)
        viewModel.handleIntent(PlanContract.Intent.ShowWeek(DAY.minusWeeks(1)))
        viewModel.handleIntent(PlanContract.Intent.SelectDay(lastWednesday))

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        assertThat(viewModel.state.add?.day).isEqualTo(lastWednesday)
    }

    @Test
    fun `지난 주 날을 골라도 그날의 할 일을 놓기로 옮길 수 있다`() {
        val viewModel = viewModel()
        val lastWednesday = DAY.minusDays(5)
        dayFlow(lastWednesday).value = listOf(task("a", start = "10:05", plannedFor = lastWednesday))
        coEvery { repository.placeTask(any(), any(), any(), any(), any(), any()) } returns PlacedPlanTask()
        viewModel.handleIntent(PlanContract.Intent.ShowWeek(DAY.minusWeeks(1)))
        viewModel.handleIntent(PlanContract.Intent.SelectDay(lastWednesday))

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(11, 15)))

        coVerify(exactly = 1) {
            repository.placeTask("a", lastWednesday, LocalTime.of(11, 15), any(), any(), any())
        }
    }

    @Test
    fun `날짜를 누르면 selectedDay는 즉시 바뀌고 day와 할 일은 새 날의 방출이 와야 함께 바뀐다`() {
        val viewModel = viewModel(task("a"))
        val tuesday = DAY.plusDays(1)
        val gate = holdDay(tuesday)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.state.selectedDay).isEqualTo(tuesday)
        assertThat(viewModel.state.day).isEqualTo(DAY)
        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("a")

        gate.tryEmit(listOf(task("b", plannedFor = tuesday)))

        assertThat(viewModel.state.day).isEqualTo(tuesday)
        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("b")
    }

    @Test
    fun `지난 날을 누르면 그날 완료한 할 일도 할 일에 담긴다`() {
        val viewModel = viewModel()
        val yesterday = DAY.minusDays(1)
        dayFlow(yesterday).value = listOf(task("a", plannedFor = yesterday, isDone = true))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(yesterday))

        assertThat(viewModel.state.day).isEqualTo(yesterday)
        assertThat(viewModel.state.tasks.map { it.id to it.isDone }).containsExactly("a" to true)
    }

    @Test
    fun `같은 날을 다시 누르면 무시하고 저장한 스크롤도 지우지 않는다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SaveScroll(DAY, 480))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))

        assertThat(viewModel.state.restoredScrollPx).isEqualTo(480)
        verify(exactly = 1) { repository.observeDay(DAY) }
    }

    @Test
    fun `저장소 방출이 오면 할 일이 갱신된다`() {
        val viewModel = viewModel(task("a"))

        dayFlow(DAY).value = listOf(task("a", isDone = true), task("b"))

        assertThat(viewModel.uiState.value.tasks.map { it.id to it.isDone }).containsExactly("a" to true, "b" to false)
    }

    @Test
    fun `스크롤 위치는 저장하기 전에는 null이고 저장하면 복원값이 된다`() {
        val viewModel = viewModel()
        assertThat(viewModel.state.restoredScrollPx).isNull()

        viewModel.handleIntent(PlanContract.Intent.SaveScroll(DAY, 480))

        assertThat(viewModel.state.restoredScrollPx).isEqualTo(480)
    }

    @Test
    fun `다른 날을 골랐다가 돌아오면 저장한 스크롤 대신 스크롤 목표에서 시작한다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SaveScroll(DAY, 480))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))

        assertThat(viewModel.state.restoredScrollPx).isNull()
    }

    @Test
    fun `저장한 스크롤의 날짜가 day와 다르면 복원하지 않는다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        val gate = holdDay(tuesday)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))
        viewModel.handleIntent(PlanContract.Intent.SaveScroll(tuesday, 300))

        assertThat(viewModel.state.restoredScrollPx).isNull()

        gate.tryEmit(emptyList())

        assertThat(viewModel.state.restoredScrollPx).isEqualTo(300)
    }

    @Test
    fun `오늘의 스크롤 목표는 지금 분과 뷰포트의 3분의 1이고 지금 선이 그려진다`() {
        val viewModel = viewModel()
        val now = LocalDateTime.of(DAY, LocalTime.of(10, 20))

        val target = viewModel.state.scrollTarget(now)

        assertThat(target.minute).isEqualTo(620)
        assertThat(target.viewportFraction).isWithin(TOLERANCE).of(1f / 3f)
        assertThat(viewModel.state.nowMinute(now)).isEqualTo(620)
    }

    @Test
    fun `다른 날의 스크롤 목표는 첫 블록의 시작 분이 맨 위이고 지금 선은 없다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        dayFlow(tuesday).value = listOf(
            task("late", start = "14:00", plannedFor = tuesday, order = 2),
            task("early", start = "09:30", plannedFor = tuesday, order = 1),
        )
        val now = LocalDateTime.of(DAY, LocalTime.of(10, 20))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.state.scrollTarget(now)).isEqualTo(PlanContract.ScrollTarget(570, 0f))
        assertThat(viewModel.state.nowMinute(now)).isNull()
    }

    @Test
    fun `블록이 없는 날의 스크롤 목표는 오전 9시가 맨 위다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        val now = LocalDateTime.of(DAY, LocalTime.of(10, 20))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.state.scrollTarget(now)).isEqualTo(PlanContract.ScrollTarget(540, 0f))
    }

    @Test
    fun `+ 는 보고 있는 날짜로 열리고 시작 시각은 비고 소요시간은 15분이다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        assertThat(viewModel.uiState.value.add)
            .isEqualTo(PlanAddUiState(day = DAY, today = DAY, startTime = null, estimatedMinutes = 15))
    }

    @Test
    fun `지난 날을 보고 있어도 그 날짜로 열린다`() {
        val viewModel = viewModel()
        today = DAY.plusDays(1)

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        assertThat(viewModel.uiState.value.add?.day).isEqualTo(DAY)
        assertThat(viewModel.uiState.value.add?.today).isEqualTo(DAY.plusDays(1))
    }

    @Test
    fun `날짜 줄에서 고른 날짜로 열린다 그날의 방출이 오기 전이어도 그렇다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        holdDay(tuesday)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        assertThat(viewModel.uiState.value.add?.day).isEqualTo(tuesday)
    }

    @Test
    fun `열려 있을 때 다시 열어도 고른 소요시간이 남는다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ChangeAddMinutes(45))

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        assertThat(viewModel.uiState.value.add?.estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun `칩은 전날 당일 다음 날이면 어제 오늘 내일이고 그 밖의 날은 월일이다`() {
        val chips = (-2L..2L).map { offset ->
            today = DAY
            val viewModel = viewModel()
            today = DAY.minusDays(offset)
            viewModel.handleIntent(PlanContract.Intent.OpenAdd)
            viewModel.uiState.value.add?.let { relativeDay(checkNotNull(it.day), it.today) }
        }

        assertThat(chips)
            .containsExactly(null, RelativeDay.YESTERDAY, RelativeDay.TODAY, RelativeDay.TOMORROW, null)
            .inOrder()
    }

    @Test
    fun `보내면 날짜 시작 시각 소요시간 알림을 쓰기 한 번으로 저장한다`() = runTest {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", "메모"))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 1) { repository.addTask("제목", "메모", DAY, null, 15, null) }
    }

    @Test
    fun `소요시간을 바꾸면 그 값으로 저장한다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ChangeAddMinutes(45))

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY, null, 45, null) }
    }

    @Test
    fun `일정을 확정하면 날짜와 시작 시각이 바뀌고 소요시간은 그대로다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ChangeAddMinutes(45))

        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(2), LocalTime.of(14, 30), null))

        assertThat(viewModel.uiState.value.add)
            .isEqualTo(PlanAddUiState(day = DAY.plusDays(2), today = DAY, startTime = LocalTime.of(14, 30), estimatedMinutes = 45))
    }

    @Test
    fun `시작 시각 없이 확정하면 이전에 고른 시작 시각이 비워진다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY, LocalTime.of(9, 0), null))

        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(1), null, null))

        assertThat(viewModel.uiState.value.add?.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.uiState.value.add?.startTime).isNull()
    }

    @Test
    fun `날짜를 없음으로 확정해 보내면 날짜 없이 저장하고 is_today와 has_start_time이 false다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY, LocalTime.of(9, 0), 10))

        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(null, null, null))
        assertThat(viewModel.uiState.value.add).isEqualTo(PlanAddUiState(day = null, today = DAY))
        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, null, null, 15, null) }
        verify(exactly = 1) {
            analytics.logEvent("task_created", match { it["has_start_time"] == false && it["is_today"] == false })
        }
        assertThat(eventsOf("reminder_set")).isEmpty()
    }

    @Test
    fun `확정한 일정으로 보내면 그 날짜와 시작 시각으로 저장하고 has_start_time이 true다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(2), LocalTime.of(14, 30), null))

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY.plusDays(2), LocalTime.of(14, 30), 15, null) }
        verify(exactly = 1) {
            analytics.logEvent("task_created", match { it["has_start_time"] == true && it["is_today"] == false })
        }
    }

    @Test
    fun `0시와 23시 59분도 확정한 날짜의 시각으로 저장한다`() {
        val viewModel = viewModel()
        stubAdd()
        val times = listOf(LocalTime.MIDNIGHT, LocalTime.of(23, 59))

        times.forEach { time ->
            viewModel.handleIntent(PlanContract.Intent.OpenAdd)
            viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(1), time, null))
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))
        }

        times.forEach { time ->
            coVerify(exactly = 1) { repository.addTask("제목", null, DAY.plusDays(1), time, 15, null) }
        }
    }

    @Test
    fun `시작 시각과 알림 간격을 확정하면 그 간격만큼 앞선 시각으로 저장하고 reminder_set을 남긴다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(1), LocalTime.of(14, 30), 30))
        val expected = DAY.plusDays(1).atTime(14, 0).atZone(ZoneId.systemDefault()).toInstant()
        assertThat(viewModel.uiState.value.add?.remindBeforeMinutes).isEqualTo(30)

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY.plusDays(1), LocalTime.of(14, 30), 15, expected) }
        assertThat(single("reminder_set")).containsEntry("scheduled_at_ms", expected.toEpochMilli())
        assertThat(single("reminder_set")).containsEntry("task_id", "new")
    }

    @Test
    fun `간격 0분이면 시작 시각 그대로 저장한다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY, LocalTime.of(1, 0), 0))
        val expected = DAY.atTime(1, 0).atZone(ZoneId.systemDefault()).toInstant()

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY, LocalTime.of(1, 0), 15, expected) }
    }

    @Test
    fun `자정 직후 시작에 간격을 빼면 전날 시각으로 저장한다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(1), LocalTime.of(0, 10), 30))
        val expected = DAY.atTime(23, 40).atZone(ZoneId.systemDefault()).toInstant()

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY.plusDays(1), LocalTime.of(0, 10), 15, expected) }
    }

    @Test
    fun `알림을 저장소가 거절하면 스낵바만 띄우고 reminder_set은 남기지 않는다`() = runTest {
        val viewModel = viewModel()
        stubAdd(AddedPlanTask("new", isReminderRejected = true))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY, LocalTime.of(9, 0), 5))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

            assertThat(awaitItem())
                .isEqualTo(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_reminder_past)))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(eventsOf("reminder_set")).isEmpty()
    }

    @Test
    fun `시작 시각이 없으면 간격이 있어도 알림 없이 저장하고 reminder_set은 남기지 않는다`() {
        val viewModel = viewModel()
        stubAdd()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY, null, 30))

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 1) { repository.addTask("제목", null, DAY, null, 15, null) }
        assertThat(eventsOf("reminder_set")).isEmpty()
    }

    @Test
    fun `시트가 닫혀 있을 때의 일정 확정은 무시된다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ConfirmAddSchedule(DAY.plusDays(1), LocalTime.of(9, 0), null))

        assertThat(viewModel.uiState.value.add).isNull()
    }

    @Test
    fun `오늘이 아닌 날짜로 보내도 저장이 끝나면 시트가 닫히고 다시 열 수 있다`() {
        val viewModel = viewModel()
        stubAdd()
        today = DAY.plusDays(1)
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        assertThat(viewModel.uiState.value.add).isNull()
        verify(exactly = 1) { analytics.logEvent("task_created", match { it["is_today"] == false }) }
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        assertThat(viewModel.uiState.value.add?.day).isEqualTo(DAY)
    }

    @Test
    fun `제목이 공백뿐이면 저장하지 않는다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("   ", "메모"))

        coVerify(exactly = 0) { repository.addTask(any(), any(), any(), any(), any(), any()) }
        assertThat(viewModel.uiState.value.add).isNotNull()
    }

    @Test
    fun `저장 중 다시 보내도 한 번만 쓴다`() {
        val viewModel = viewModel()
        val gate = CompletableDeferred<Unit>()
        coEvery { repository.addTask(any(), any(), any(), any(), any(), any()) } coAnswers {
            gate.await()
            AddedPlanTask("new", isReminderRejected = false)
        }
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))
        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))
        gate.complete(Unit)

        coVerify(exactly = 1) { repository.addTask(any(), any(), any(), any(), any(), any()) }
        assertThat(viewModel.uiState.value.add).isNull()
    }

    @Test
    fun `저장이 실패하면 시트가 닫히고 메시지를 내며 계측하지 않는다`() = runTest {
        val viewModel = viewModel()
        val failure = IllegalStateException("disk")
        coEvery { repository.addTask(any(), any(), any(), any(), any(), any()) } throws failure
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.uiState.value.add).isNull()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `지난 알림으로 거절되면 시트가 닫히고 알림 문구를 낸다`() = runTest {
        val viewModel = viewModel()
        stubAdd(AddedPlanTask("new", isReminderRejected = true))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.uiState.value.add).isNull()
    }

    @Test
    fun `저장이 끝난 뒤 다시 열어 보내면 한 번 더 쓴다`() {
        val viewModel = viewModel()
        stubAdd()

        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

        coVerify(exactly = 2) { repository.addTask(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `저장이 취소되면 실패 메시지도 계측도 없고 시트가 남는다`() = runTest {
        val viewModel = viewModel()
        coEvery { repository.addTask(any(), any(), any(), any(), any(), any()) } throws CancellationException("cancelled")
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SubmitAdd("제목", null))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.uiState.value.add).isNotNull()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `저장 성공 뒤 task_created를 source plan과 is_today has_start_time으로 보낸다`() {
        val viewModel = viewModel()
        stubAdd(AddedPlanTask("new", isReminderRejected = false))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.handleIntent(PlanContract.Intent.SubmitAdd("  제목 ", " 메모입니다 "))

        val params = slot<Map<String, Any?>>()
        verify(exactly = 1) { analytics.logEvent("task_created", capture(params)) }
        assertThat(params.captured).containsExactlyEntriesIn(
            mapOf(
                "task_id" to "new",
                "is_sample" to false,
                "parent_id" to null,
                "onboarding" to false,
                "source" to "plan",
                "size_at_creation" to 15,
                "title_length" to 2,
                "memo_length" to 5,
                "is_today" to true,
                "has_start_time" to false,
            ),
        )
    }

    @Test
    fun `언제든지 줄은 고른 날에 배정되고 시작 시각이 없는 할 일만 중요도와 상관없이 sortOrder 순으로 담는다`() {
        val viewModel = viewModel(
            task("a", importance = 1, sortOrder = 2048, order = 1),
            task("timed", start = "09:00"),
            task("prev", plannedFor = DAY.minusDays(1)),
            task("b", importance = 3, sortOrder = 1024, order = 2),
        )

        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("b", "a").inOrder()
    }

    @Test
    fun `담을 할 일이 없어도 언제든지 줄은 빈 채로 있고 접힌 채 시작해도 접히지 않는다`() {
        val viewModel = viewModel(task("timed", start = "09:00"), task("prev", plannedFor = DAY.minusDays(1)))

        assertThat(viewModel.anytimeRow.tasks).isEmpty()
        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(0)
        assertThat(viewModel.anytimeRow.showsToggle).isFalse()
        assertThat(viewModel.anytimeRow.isCollapsed).isFalse()
        assertThat(viewModel().anytimeRow.tasks).isEmpty()
    }

    @Test
    fun `카드가 하나면 완료 여부와 관계없이 토글이 없고 접힌 채 시작해도 접히지 않는다`() {
        val viewModel = viewModel(task("a"))

        assertThat(viewModel.anytimeRow.showsToggle).isFalse()
        assertThat(viewModel.anytimeRow.isCollapsed).isFalse()

        dayFlow(DAY).value = listOf(task("a", isDone = true))

        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(0)
        assertThat(viewModel.anytimeRow.showsToggle).isFalse()
        assertThat(viewModel.anytimeRow.isCollapsed).isFalse()
    }

    @Test
    fun `카드가 둘 이상이면 접힌 채 시작하고 ToggleAnytime이 저장 없이 펼치고 접는다`() {
        val viewModel = viewModel(task("a"), task("b"))

        assertThat(viewModel.anytimeRow.showsToggle).isTrue()
        assertThat(viewModel.anytimeRow.isCollapsed).isTrue()

        viewModel.handleIntent(PlanContract.Intent.ToggleAnytime)

        assertThat(viewModel.anytimeRow.isCollapsed).isFalse()

        viewModel.handleIntent(PlanContract.Intent.ToggleAnytime)

        assertThat(viewModel.anytimeRow.isCollapsed).isTrue()
    }

    @Test
    fun `남은 수는 완료한 할 일을 세지 않는다`() {
        val viewModel = viewModel(task("a"), task("b"), task("c", isDone = true))

        assertThat(viewModel.anytimeRow.tasks).hasSize(3)
        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(2)
        assertThat(viewModel.anytimeRow.showsToggle).isTrue()
    }

    @Test
    fun `완료한 할 일만 있는 날도 줄이 있고 남은 수는 0이며 접을 수 있다`() {
        val viewModel = viewModel(task("a", isDone = true), task("b", isDone = true))

        assertThat(viewModel.anytimeRow.tasks).hasSize(2)
        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(0)
        assertThat(viewModel.anytimeRow.showsToggle).isTrue()
        assertThat(viewModel.anytimeRow.isCollapsed).isTrue()
    }

    @Test
    fun `넷 중 셋을 완료해 남은 할 일이 하나여도 토글이 남아 접을 수 있다`() {
        val viewModel = viewModel(task("a"), task("b", isDone = true), task("c", isDone = true), task("d", isDone = true))

        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(1)
        assertThat(viewModel.anytimeRow.showsToggle).isTrue()
        assertThat(viewModel.anytimeRow.isCollapsed).isTrue()
    }

    @Test
    fun `날짜를 바꿔도 펼친 언제든지 줄이 펼친 채로 남는다`() {
        val viewModel = viewModel(task("a"), task("b"))
        val tuesday = DAY.plusDays(1)
        dayFlow(tuesday).value = listOf(task("c", plannedFor = tuesday), task("d", plannedFor = tuesday))
        viewModel.handleIntent(PlanContract.Intent.ToggleAnytime)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.state.day).isEqualTo(tuesday)
        assertThat(viewModel.anytimeRow.tasks.map { it.id }).containsExactly("c", "d")
        assertThat(viewModel.anytimeRow.isCollapsed).isFalse()
    }

    @Test
    fun `시작 시각 없는 할 일을 체크하면 그 행만 쓰고 source plan으로 계측하며 남은 수가 준다`() {
        val viewModel = viewModel(task("timed", start = "09:00"), task("a"), task("b"))
        coEvery { repository.setTaskDone("a", DAY, true) } answers {
            dayFlow(DAY).value = listOf(task("timed", start = "09:00"), task("a", isDone = true), task("b"))
            true
        }

        viewModel.handleIntent(PlanContract.Intent.ToggleDone(viewModel.anytimeRow.tasks.first().id))

        coVerify(exactly = 1) { repository.setTaskDone(any(), any(), any()) }
        val event = statusChangedEvent()
        assertThat(event).containsEntry("task_id", "a")
        assertThat(event).containsEntry("source", "plan")
        assertThat(viewModel.anytimeRow.remainingCount).isEqualTo(1)
    }

    private val PlanViewModel.anytimeRow get() = state.anytime

    private fun stubAdd(result: AddedPlanTask = AddedPlanTask("new", isReminderRejected = false)) {
        coEvery { repository.addTask(any(), any(), any(), any(), any(), any()) } returns result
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
    fun `알림으로 다른 주 할 일을 열면 수정 시트가 열리고 고른 날짜가 그 날짜로 옮겨진다`() {
        val nextWeek = DAY.plusDays(7)
        val viewModel = editViewModel(parent.copy(id = "r1", plannedFor = nextWeek))

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "r1", id = "a"))

        assertThat(viewModel.uiState.value.edit?.origin?.id).isEqualTo("r1")
        assertThat(viewModel.state.selectedDay).isEqualTo(nextWeek)
        assertThat(viewModel.state.day).isEqualTo(nextWeek)
        assertThat(viewModel.visibleWeek.first().date).isEqualTo(nextWeek)
        assertThat(viewModel.visibleWeek.single { it.isSelected }.date).isEqualTo(nextWeek)
    }

    @Test
    fun `알림으로 지난 주 할 일을 열면 날짜 줄이 그 주로 옮겨진다`() {
        val lastFriday = DAY.minusDays(3)
        val viewModel = editViewModel(parent.copy(id = "r1", plannedFor = lastFriday))

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "r1", id = "a"))

        assertThat(viewModel.visibleWeek.first().date).isEqualTo(DAY.minusWeeks(1))
        assertThat(viewModel.visibleWeek.single { it.isSelected }.date).isEqualTo(lastFriday)
    }

    @Test
    fun `알림으로 연 할 일이 읽히지 않으면 상태와 부수 효과가 바뀌지 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        coEvery { repository.getTaskDetail("gone") } returns null
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(2)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        val before = viewModel.state

        viewModel.sideEffect.test {
            viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "gone", id = "a"))

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(before.add).isNotNull()
        assertThat(viewModel.state.add).isEqualTo(before.add)
        assertThat(viewModel.state.edit?.origin?.id).isEqualTo("p1")
        assertThat(viewModel.state.selectedDay).isEqualTo(DAY.plusDays(2))
    }

    @Test
    fun `입력 시트가 열린 채 알림이 오면 입력 시트가 닫히고 수정 시트가 열린다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "a"))

        assertThat(viewModel.uiState.value.add).isNull()
        assertThat(viewModel.uiState.value.edit?.origin?.id).isEqualTo("p1")
    }

    @Test
    fun `알림으로 열어도 열람 계측 둘이 블록을 눌러 열 때와 같이 나간다`() {
        val viewModel = editViewModel(parent.copy(id = "r1", isSample = true, plannedFor = DAY.plusDays(1)))

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "r1", id = "a"))

        val expected = mapOf("task_id" to "r1", "is_sample" to true, "is_split" to true, "source" to "plan")
        assertThat(single("task_detail_viewed")).containsExactlyEntriesIn(expected)
        assertThat(single("todo_edit_opened")).containsExactlyEntriesIn(expected)
    }

    @Test
    fun `알림이 같은 할 일로 다시 오면 다시 읽지 않고 편집 중인 초안을 지킨다`() {
        val viewModel = editViewModel()
        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "a"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "b"))

        assertThat(viewModel.draft().title).isEqualTo("고친 제목")
        coVerify(exactly = 1) { repository.getTaskDetail("p1") }
        assertThat(eventsOf("task_detail_viewed")).hasSize(1)
    }

    @Test
    fun `같은 id의 외부 요청은 한 번만 처리한다`() {
        val viewModel = viewModel()
        viewModel.onExternalRequest(PlanRequest.ShowToday("a"))
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        viewModel.onExternalRequest(PlanRequest.ShowToday("a"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY.plusDays(3))
    }

    @Test
    fun `id가 다른 외부 요청은 다시 처리한다`() {
        val viewModel = viewModel()
        viewModel.onExternalRequest(PlanRequest.ShowToday("a"))
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        viewModel.onExternalRequest(PlanRequest.AddToday("b"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.add?.day).isEqualTo(DAY)
    }

    @Test
    fun `오늘 보기 외부 요청은 다른 날을 보고 있어도 오늘을 고른다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        viewModel.onExternalRequest(PlanRequest.ShowToday("a"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.add).isNull()
    }

    @Test
    fun `날짜 보기 외부 요청은 열린 시트를 닫고 그 날짜를 고르며 진입 이벤트를 남기지 않는다`() {
        val viewModel = viewModel()
        viewModel.onExternalRequest(PlanRequest.AddToday("a"))

        viewModel.onExternalRequest(PlanRequest.ShowDay(DAY.plusDays(5).toString(), "b"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY.plusDays(5))
        assertThat(viewModel.state.add).isNull()
        assertThat(viewModel.state.edit).isNull()
        assertThat(eventsOf("widget_opened")).isEmpty()
    }

    @Test
    fun `할 일 열기 외부 요청은 그 할 일의 날짜를 고르고 수정 시트를 연다`() {
        val nextWeek = DAY.plusDays(7)
        val viewModel = editViewModel(parent.copy(id = "r1", plannedFor = nextWeek))

        viewModel.onExternalRequest(PlanRequest.OpenTask(taskId = "r1", id = "a"))

        assertThat(viewModel.state.selectedDay).isEqualTo(nextWeek)
        assertThat(viewModel.state.edit?.origin?.id).isEqualTo("r1")
    }

    @Test
    fun `저장된 마지막 요청 id와 같은 요청은 ViewModel을 다시 만들어도 처리하지 않는다`() {
        val savedStateHandle = SavedStateHandle()
        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(PlanRequest.ShowToday("a"))
        val recreated = viewModel(savedStateHandle = savedStateHandle)
        recreated.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        recreated.onExternalRequest(PlanRequest.ShowToday("a"))

        assertThat(recreated.state.selectedDay).isEqualTo(DAY.plusDays(3))
    }

    @Test
    fun `위젯 머리 요청은 widget_opened를 home과 남은 개수로 한 번 기록한다`() {
        val viewModel = viewModel()

        viewModel.onExternalRequest(PlanRequest.ShowToday("a", Source.Widget(remainingCount = 3)))

        assertThat(single("widget_opened")).containsExactly("target", "home", "remaining_count", 3, "widget_kind", "today").inOrder()
    }

    @Test
    fun `위젯 더하기 요청은 남은 개수를 모르면 키는 두고 값만 비워 widget_add_opened를 기록한다`() {
        val viewModel = viewModel()

        viewModel.onExternalRequest(PlanRequest.AddToday("a", Source.Widget(remainingCount = null)))

        assertThat(single("widget_add_opened")).containsExactly("remaining_count", null, "widget_kind", "today", "add_target", "today")
        assertThat(eventsOf("widget_opened")).isEmpty()
    }

    @Test
    fun `위젯 진입은 그 위젯의 종류와 그 위젯이 그리는 목록의 길이를 싣는다`() {
        val viewModel = viewModel()

        viewModel.onExternalRequest(PlanRequest.ShowToday("a", Source.Widget(5, "today_plan")))
        viewModel.onExternalRequest(PlanRequest.AddToday("b", Source.Widget(null, "add")))

        assertThat(single("widget_opened"))
            .containsExactly("target", "home", "remaining_count", 5, "widget_kind", "today_plan").inOrder()
        // 목록이 없는 위젯은 남은 개수를 비우고, null 파라미터는 전송 단계에서 빠진다.
        assertThat(single("widget_add_opened")).containsExactly("remaining_count", null, "widget_kind", "add", "add_target", "today")
    }

    @Test
    fun `위젯 행 요청은 시트가 열린 뒤 widget_opened를 요청이 실은 is_sample로 기록한다`() {
        val viewModel = editViewModel(parent.copy(id = "t", isSample = false))

        viewModel.onExternalRequest(
            PlanRequest.OpenTask("t", "a", isSample = true, source = Source.Widget(remainingCount = 3)),
        )

        assertThat(viewModel.state.edit?.origin?.id).isEqualTo("t")
        assertThat(single("widget_opened"))
            .containsExactly("target", "task", "task_id", "t", "is_sample", true, "remaining_count", 3, "widget_kind", "today")
            .inOrder()
        assertThat(eventsOf("reminder_opened")).isEmpty()
    }

    @Test
    fun `알림 요청은 reminder_opened를 상세 계측보다 앞서 기록한다`() {
        val viewModel = editViewModel(parent.copy(id = "t", isSample = false))

        viewModel.onExternalRequest(
            PlanRequest.OpenTask("t", "a", isSample = true, source = Source.Reminder(reservationId = "t:123")),
        )

        assertThat(single("reminder_opened"))
            .containsExactly("task_id", "t", "is_sample", true, "reservation_id", "t:123")
            .inOrder()
        assertThat(eventsOf("widget_opened")).isEmpty()
        assertThat(events.map { it.first }.filter { it in setOf("reminder_opened", "task_detail_viewed", "todo_edit_opened") })
            .containsExactly("reminder_opened", "task_detail_viewed", "todo_edit_opened")
            .inOrder()
    }

    @Test
    fun `같은 id의 요청을 두 번 받아도 진입 이벤트는 한 번이다`() {
        val viewModel = viewModel()
        val request = PlanRequest.ShowToday("a", Source.Widget(remainingCount = 3))

        viewModel.onExternalRequest(request)
        viewModel.onExternalRequest(request)

        assertThat(eventsOf("widget_opened")).hasSize(1)
    }

    @Test
    fun `이미 처리한 요청 id가 저장된 ViewModel은 같은 요청에 진입 이벤트를 남기지 않는다`() {
        val savedStateHandle = SavedStateHandle()
        val request = PlanRequest.ShowToday("a", Source.Widget(remainingCount = 3))
        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(request)
        events.clear()

        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(request)

        assertThat(eventsOf("widget_opened")).isEmpty()
    }

    @Test
    fun `id만 다른 같은 위젯 요청은 진입 이벤트를 각각 남긴다`() {
        val viewModel = viewModel()

        viewModel.onExternalRequest(PlanRequest.ShowToday("a", Source.Widget(remainingCount = 3)))
        viewModel.onExternalRequest(PlanRequest.ShowToday("b", Source.Widget(remainingCount = 3)))

        assertThat(eventsOf("widget_opened")).hasSize(2)
    }

    @Test
    fun `찾지 못한 할 일을 여는 요청은 진입 이벤트를 남기지 않는다`() {
        val viewModel = viewModel()
        coEvery { repository.getTaskDetail("gone") } returns null

        viewModel.onExternalRequest(PlanRequest.OpenTask("gone", "a", source = Source.Widget(remainingCount = 3)))
        viewModel.onExternalRequest(PlanRequest.OpenTask("gone", "b", source = Source.Reminder(reservationId = null)))

        assertThat(viewModel.state.edit).isNull()
        assertThat(eventsOf("widget_opened")).isEmpty()
        assertThat(eventsOf("reminder_opened")).isEmpty()
    }

    @Test
    fun `블록을 눌러 이미 열린 할 일을 알림 요청이 다시 열면 다시 읽지 않고 진입 이벤트만 남긴다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        assertThat(eventsOf("reminder_opened")).isEmpty()

        viewModel.onExternalRequest(
            PlanRequest.OpenTask("p1", "a", source = Source.Reminder(reservationId = "p1:123")),
        )

        assertThat(eventsOf("reminder_opened")).hasSize(1)
        coVerify(exactly = 1) { repository.getTaskDetail("p1") }
    }

    @Test
    fun `출처가 없는 요청은 진입 이벤트 없이 화면만 연다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        viewModel.onExternalRequest(PlanRequest.ShowToday("a"))
        viewModel.onExternalRequest(PlanRequest.OpenTask("p1", "b"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.edit?.origin?.id).isEqualTo("p1")
        assertThat(eventsOf("widget_opened") + eventsOf("widget_add_opened") + eventsOf("reminder_opened")).isEmpty()
    }

    @Test
    fun `읽는 중에 시트를 닫아 취소하면 읽기가 끝나도 진입 이벤트를 남기지 않는다`() {
        val slowRead = CompletableDeferred<PlanTaskDetail?>()
        val viewModel = viewModel()
        coEvery { repository.getTaskDetail("p1") } coAnswers { slowRead.await() }
        viewModel.onExternalRequest(PlanRequest.OpenTask("p1", "a", source = Source.Widget(remainingCount = 3)))

        viewModel.handleIntent(PlanContract.Intent.CloseEdit)
        slowRead.complete(parent)

        assertThat(viewModel.state.edit).isNull()
        assertThat(eventsOf("widget_opened")).isEmpty()
    }

    @Test
    fun `읽는 중에 다른 할 일 요청이 오면 앞 요청의 읽기가 끝나도 앞 요청의 진입 이벤트를 남기지 않는다`() {
        val slowRead = CompletableDeferred<PlanTaskDetail?>()
        val viewModel = viewModel()
        coEvery { repository.getTaskDetail("p1") } coAnswers { slowRead.await() }
        coEvery { repository.getTaskDetail("p2") } returns detail("p2")
        viewModel.onExternalRequest(PlanRequest.OpenTask("p1", "a", source = Source.Widget(remainingCount = 3)))

        viewModel.onExternalRequest(PlanRequest.OpenTask("p2", "b", source = Source.Widget(remainingCount = 2)))
        slowRead.complete(parent)

        assertThat(viewModel.state.edit?.origin?.id).isEqualTo("p2")
        assertThat(eventsOf("widget_opened").map { it["task_id"] }).containsExactly("p2")
    }

    @Test
    fun `읽는 중에 위젯 머리 요청이 오면 앞 요청의 읽기가 끝나도 시트를 열지 않고 머리 진입만 남긴다`() {
        val slowRead = CompletableDeferred<PlanTaskDetail?>()
        val viewModel = viewModel()
        coEvery { repository.getTaskDetail("p1") } coAnswers { slowRead.await() }
        viewModel.onExternalRequest(PlanRequest.OpenTask("p1", "a", source = Source.Widget(remainingCount = 3)))

        viewModel.onExternalRequest(PlanRequest.ShowToday("b", Source.Widget(remainingCount = 3)))
        slowRead.complete(parent)

        assertThat(viewModel.state.edit).isNull()
        assertThat(single("widget_opened")).containsExactly("target", "home", "remaining_count", 3, "widget_kind", "today").inOrder()
    }

    @Test
    fun `할 일 열기 요청은 읽는 중에 ViewModel이 다시 만들어져도 복원 때 다시 처리한다`() {
        val savedStateHandle = SavedStateHandle()
        coEvery { repository.getTaskDetail("p1") } coAnswers { CompletableDeferred<PlanTaskDetail?>().await() }
        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "a"))
        coEvery { repository.getTaskDetail("p1") } returns parent
        val recreated = viewModel(savedStateHandle = savedStateHandle)

        recreated.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "a"))

        assertThat(recreated.state.edit?.origin?.id).isEqualTo("p1")
    }

    @Test
    fun `찾지 못한 할 일 열기 요청도 처리한 것으로 기록해 복원 때 다시 읽지 않는다`() {
        val savedStateHandle = SavedStateHandle()
        coEvery { repository.getTaskDetail("gone") } returns null
        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(PlanRequest.OpenTask(taskId = "gone", id = "a"))
        val recreated = viewModel(savedStateHandle = savedStateHandle)

        recreated.onExternalRequest(PlanRequest.OpenTask(taskId = "gone", id = "a"))

        coVerify(exactly = 1) { repository.getTaskDetail("gone") }
    }

    @Test
    fun `이미 열린 할 일의 열기 요청도 처리한 것으로 기록해 복원 때 다시 열지 않는다`() {
        val savedStateHandle = SavedStateHandle()
        coEvery { repository.getTaskDetail("p1") } returns parent
        val opened = viewModel(savedStateHandle = savedStateHandle)
        opened.handleIntent(PlanContract.Intent.OpenTask("p1"))
        opened.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "x"))
        opened.handleIntent(PlanContract.Intent.CloseEdit)
        val recreated = viewModel(savedStateHandle = savedStateHandle)

        recreated.onExternalRequest(PlanRequest.OpenTask(taskId = "p1", id = "x"))

        assertThat(recreated.state.edit).isNull()
    }

    @Test
    fun `위젯 머리 진입은 다른 날을 보고 있어도 오늘로 옮기고 입력 시트는 열지 않는다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(3)))

        viewModel.handleIntent(PlanContract.Intent.OpenToday)

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.day).isEqualTo(DAY)
        assertThat(viewModel.state.add).isNull()
    }

    @Test
    fun `위젯 머리 진입은 State의 today가 낡아도 처리 순간의 오늘을 고른다`() {
        val viewModel = viewModel()
        today = DAY.plusDays(1)

        viewModel.handleIntent(PlanContract.Intent.OpenToday)

        assertThat(viewModel.state.today).isEqualTo(DAY)
        assertThat(viewModel.state.selectedDay).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
    }

    @Test
    fun `위젯 머리 진입은 열린 입력 시트와 수정 시트를 닫는다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)

        viewModel.handleIntent(PlanContract.Intent.OpenToday)

        assertThat(viewModel.state.add).isNull()
        assertThat(viewModel.state.edit).isNull()
    }

    @Test
    fun `위젯 머리 진입은 고친 수정 초안을 저장하지 않고 버린다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)

        viewModel.handleIntent(PlanContract.Intent.OpenToday)

        assertThat(viewModel.state.edit).isNull()
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
    }

    @Test
    fun `위젯 + 진입은 오늘 날짜의 시작 시각 없는 입력 시트를 소요시간 15분으로 연다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.OpenAddToday)

        assertThat(viewModel.state.add)
            .isEqualTo(PlanAddUiState(day = DAY, today = DAY, startTime = null, estimatedMinutes = 15))
        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
    }

    @Test
    fun `위젯 + 진입은 다른 날을 보고 있고 State의 today가 낡아도 처리 순간의 오늘로 연다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.minusDays(2)))
        today = DAY.plusDays(1)

        viewModel.handleIntent(PlanContract.Intent.OpenAddToday)

        assertThat(viewModel.state.today).isEqualTo(DAY)
        assertThat(viewModel.state.selectedDay).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.add)
            .isEqualTo(PlanAddUiState(day = DAY.plusDays(1), today = DAY.plusDays(1), startTime = null, estimatedMinutes = 15))
    }

    @Test
    fun `위젯 + 진입은 입력 시트가 이미 열려 있으면 초안을 버리고 키가 바뀐 새 시트를 연다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ChangeAddMinutes(45))
        val keyBefore = viewModel.state.addSheetKey

        viewModel.handleIntent(PlanContract.Intent.OpenAddToday)

        assertThat(viewModel.state.addSheetKey).isNotEqualTo(keyBefore)
        assertThat(viewModel.state.add?.estimatedMinutes).isEqualTo(15)
    }

    @Test
    fun `위젯 + 진입은 수정 시트가 열려 있으면 닫고 입력 시트를 연다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))

        viewModel.handleIntent(PlanContract.Intent.OpenAddToday)

        assertThat(viewModel.state.edit).isNull()
        assertThat(viewModel.state.add?.day).isEqualTo(DAY)
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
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

        coVerify(exactly = 1) { repository.updateTaskDetails("p1", "p1", "준비물", 45) }
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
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
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), LocalTime.NOON, null))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleSubtask("s1"))
        viewModel.handleIntent(PlanContract.Intent.DraftUpdateSubtaskTitle("s2", "고친 단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("새 단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s2"))
        events.clear()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SaveEdit)

            expectNoEvents()
        }

        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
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

        coVerify(exactly = 1) { repository.setTaskDone("p1", DAY.plusDays(1), true) }
        coVerify(exactly = 0) { repository.setTaskDone(any(), DAY, any()) }
    }

    @Test
    fun `완료 쓰기가 바뀐 행이 없으면 상태 변경과 수정 계측을 보내지 않는다`() {
        val viewModel = editViewModel()
        coEvery { repository.setTaskDone(any(), any(), any()) } returns false
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setTaskDone("p1", DAY, true) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `알림 간격을 정하면 그 할 일의 plannedFor 날짜 위의 시작 시각에서 앞선 시각으로 저장한다`() {
        listOf(DAY.minusDays(1), DAY.plusDays(1)).forEach { planned ->
            listOf(LocalTime.of(15, 0), LocalTime.of(2, 0)).forEach { start ->
                val id = "r$planned$start"
                val viewModel = editViewModel(detail(id, plannedFor = planned, startTime = start))
                val expected = instant(planned, start.hour, start.minute)
                viewModel.handleIntent(PlanContract.Intent.OpenTask(id))
                viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(0))
                assertThat(viewModel.draft().remindAt).isEqualTo(expected)

                viewModel.handleIntent(PlanContract.Intent.SaveEdit)

                coVerify(exactly = 1) { repository.setSchedule(id, planned, start, expected) }
            }
        }
    }

    @Test
    fun `자정 직후 시작에 30분 일찍이면 전날 23시 40분에 저장한다`() {
        val viewModel = editViewModel(detail("r1", startTime = LocalTime.of(0, 10)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(30))

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) {
            repository.setSchedule("r1", DAY, LocalTime.of(0, 10), instant(DAY.minusDays(1), 23, 40))
        }
    }

    @Test
    fun `알림 간격을 정하면 reminder_set을 출처 없이 보내고 지우면 reminder_cancelled를 보낸다`() {
        val start = LocalTime.of(10, 0)
        val viewModel = editViewModel(detail("r1", startTime = start))
        val expected = instant(DAY, 9, 30)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(30))

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r1", DAY, start, expected) }
        assertThat(single("reminder_set")).containsExactly(
            "task_id", "r1",
            "is_sample", false,
            "reservation_id", "r1:${expected.toEpochMilli()}",
            "previous_reservation_id", null,
            "scheduled_at_ms", expected.toEpochMilli(),
            "previous_scheduled_at_ms", null,
        )

        val withReminder = editViewModel(detail("r2", startTime = start, remindAt = expected))
        withReminder.handleIntent(PlanContract.Intent.OpenTask("r2"))
        withReminder.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(null))
        withReminder.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r2", DAY, start, null) }
        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("r2")
    }

    @Test
    fun `시간을 지우면 알림도 함께 지워지고 reminder_cancelled를 보낸다`() {
        val start = LocalTime.of(10, 0)
        val viewModel = editViewModel(detail("r1", startTime = start, remindAt = instant(DAY, 9, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY, null, 30))
        assertThat(viewModel.draft().remindAt).isNull()
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r1", DAY, null, null) }
        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("r1")
    }

    @Test
    fun `시작 시각을 옮기면 알림이 같은 간격으로 따라가고 초도 보존한다`() {
        val viewModel = editViewModel(detail("r1", startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY, LocalTime.of(16, 0), 30))
        assertThat(viewModel.draft().remindAt).isEqualTo(instant(DAY, 15, 30, 30))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) {
            repository.setSchedule("r1", DAY, LocalTime.of(16, 0), instant(DAY, 15, 30, 30))
        }
        assertThat(single("reminder_updated")["scheduled_at_ms"]).isEqualTo(instant(DAY, 15, 30, 30).toEpochMilli())
    }

    @Test
    fun `날짜를 하루 옮기면 알림도 하루 뒤로 간다`() {
        val viewModel = editViewModel(detail("r1", startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), LocalTime.of(14, 0), 30))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) {
            repository.setSchedule("r1", DAY.plusDays(1), LocalTime.of(14, 0), instant(DAY.plusDays(1), 13, 30, 30))
        }
    }

    @Test
    fun `날짜 시트에서 다른 간격이나 없음을 고르면 옮긴 일정 위에서 그 값으로 다시 계산한다`() {
        val start = LocalTime.of(14, 0)
        val viewModel = editViewModel(detail("r1", startTime = start, remindAt = instant(DAY, 13, 30, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), start, 5))
        assertThat(viewModel.draft().remindAt).isEqualTo(instant(DAY.plusDays(1), 13, 55))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), start, null))
        assertThat(viewModel.draft().remindAt).isNull()
    }

    @Test
    fun `시작 시각 없는 할 일에는 알림 간격을 새로 걸 수 없다`() {
        val viewModel = editViewModel(detail("r1"))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(30))
        viewModel.handleIntent(PlanContract.Intent.DraftMemoChanged("메모"))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        assertThat(viewModel.uiState.value.edit).isNull()
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
        assertThat(eventsOf("reminder_set")).isEmpty()
    }

    @Test
    fun `시작 시각 없이 걸린 알림은 null을 보내면 지워진다`() {
        val viewModel = editViewModel(detail("w1", remindAt = instant(DAY, 9, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("w1"))

        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(null))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("w1", DAY, null, null) }
        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("w1")
    }

    @Test
    fun `시작 시각 없이 걸린 알림은 날짜를 바꿔도 날짜 시트를 그대로 확인해도 시작 시각을 새로 정해도 남는다`() {
        val wallClock = instant(DAY, 9, 30)
        val viewModel = editViewModel(detail("w1", remindAt = wallClock))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("w1"))

        // 날짜 시트에는 간격 null이 들어갔다가 null로 돌아온다.
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY, null, null))
        assertThat(viewModel.draft().remindAt).isEqualTo(wallClock)

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), null, null))
        assertThat(viewModel.draft().remindAt).isEqualTo(wallClock)

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), LocalTime.of(10, 0), null))
        assertThat(viewModel.draft().remindAt).isEqualTo(wallClock)

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("w1", DAY.plusDays(1), LocalTime.of(10, 0), wallClock) }
    }

    @Test
    fun `일정이 그대로면 setSchedule을 부르지 않는다`() {
        val start = LocalTime.of(14, 0)
        val viewModel = editViewModel(detail("r1", startTime = start, remindAt = instant(DAY, 13, 30, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), LocalTime.of(16, 0), 30))
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY, start, 30))
        viewModel.handleIntent(PlanContract.Intent.DraftMemoChanged("메모"))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.updateTaskDetails("r1", "r1", "메모", null) }
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
        assertThat(eventsOf("reminder_updated")).isEmpty()
    }

    @Test
    fun `완료 토글과 날짜 변경을 함께 저장하면 완료를 옮기기 전의 날짜로 먼저 쓴다`() {
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), null, null))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerifyOrder {
            repository.setTaskDone("p1", DAY, true)
            repository.setSchedule("p1", DAY.plusDays(1), null, null)
        }
    }

    @Test
    fun `다시 읽은 행이 origin과 다르면 바뀐 칸만 초안 값으로 쓰고 나머지는 다시 읽은 값으로 쓴다`() {
        val origin = detail("r1")
        val reread = origin.copy(startTime = LocalTime.of(10, 0))
        val viewModel = editViewModel(origin)
        coEvery { repository.getTaskDetail("r1") } returnsMany listOf(origin, reread)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(DAY.plusDays(1), null, null))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r1", DAY.plusDays(1), LocalTime.of(10, 0), null) }
    }

    @Test
    fun `날짜를 없음으로 저장하면 날짜와 시작 시각과 알림을 모두 null로 쓰고 알림 해제를 기록한다`() {
        val viewModel = editViewModel(detail("r1", startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(null, null, null))
        val draft = viewModel.draft()
        assertThat(listOf(draft.plannedFor, draft.startTime, draft.remindAt)).containsExactly(null, null, null)
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r1", null, null, null) }
        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("r1")
    }

    @Test
    fun `날짜를 지운 초안에는 시작 시각과 알림을 새로 걸 수 없다`() {
        val viewModel = editViewModel(detail("r1", startTime = LocalTime.of(14, 0)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(null, null, null))

        // 수정 시트의 시작 시각 줄은 초안의 날짜(null)를 그대로 싣는다.
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(null, LocalTime.of(10, 0), null))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(30))

        assertThat(viewModel.draft().startTime).isNull()
        assertThat(viewModel.draft().remindAt).isNull()
    }

    @Test
    fun `날짜를 지운 저장은 다시 읽은 행에 생긴 시작 시각과 알림도 비운다`() {
        val origin = detail("r1")
        val reread = origin.copy(startTime = LocalTime.of(10, 0), remindAt = instant(DAY, 9, 50))
        val viewModel = editViewModel(origin)
        coEvery { repository.getTaskDetail("r1") } returnsMany listOf(origin, reread)
        viewModel.handleIntent(PlanContract.Intent.OpenTask("r1"))

        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(null, null, null))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setSchedule("r1", null, null, null) }
    }

    @Test
    fun `날짜를 지운 저장은 완료를 옮기기 전 날짜로 먼저 쓰고 새 하위 할 일은 일정을 쓴 뒤에 더한다`() {
        coEvery { repository.addSubtask("p1", "단계") } returns "c1"
        val viewModel = editViewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.DraftAddSubtask("단계"))
        viewModel.handleIntent(PlanContract.Intent.DraftScheduleChanged(null, null, null))
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerifyOrder {
            repository.setTaskDone("p1", DAY, true)
            repository.setSchedule("p1", null, null, null)
            repository.addSubtask("p1", "단계")
        }
    }

    @Test
    fun `지난 시각의 알림은 스낵바만 띄우고 저장한 알림은 비며 함께 저장한 메모만 기록한다`() = kotlinx.coroutines.test.runTest {
        val stored = parent.copy(startTime = LocalTime.of(10, 0))
        val viewModel = editViewModel(stored)
        coEvery { repository.setSchedule(any(), any(), any(), any()) } returns false
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(30))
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
    fun `열 때 있던 알림이 거절로 지워지면 reminder_cancelled를 보낸다`() {
        val stored = parent.copy(startTime = LocalTime.of(10, 0), remindAt = instant(DAY, 9, 30))
        val viewModel = editViewModel(stored)
        coEvery { repository.setSchedule(any(), any(), any(), any()) } returns false
        viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
        viewModel.handleIntent(PlanContract.Intent.DraftReminderBeforeChanged(10))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        assertThat(single("reminder_cancelled")["task_id"]).isEqualTo("p1")
    }

    @Test
    fun `간격으로 건 알림이 지난 시각이면 저장 결과의 알림은 null이고 거절로 표시된다`() = kotlinx.coroutines.test.runTest {
        val stored = detail("r1", startTime = LocalTime.of(10, 0))
        coEvery { repository.getTaskDetail("r1") } returns stored
        coEvery { repository.setSchedule(any(), any(), any(), any()) } returns false
        val draft = stored.copy(remindAt = instant(DAY, 9, 30))

        val saved = SavePlanEditUseCase(repository)(stored, draft)

        assertThat(saved?.isReminderRejected).isTrue()
        assertThat(saved?.task?.remindAt).isNull()
    }

    @Test
    fun `시트가 열린 사이 다른 경로가 바꾼 알림은 손대지 않았으면 쓰지도 돌려주지도 않는다`() = kotlinx.coroutines.test.runTest {
        val origin = detail("r1", startTime = LocalTime.of(10, 0)).copy(remindAt = instant(DAY, 9, 30))
        coEvery { repository.getTaskDetail("r1") } returns origin.copy(remindAt = instant(DAY, 9, 0))

        val saved = SavePlanEditUseCase(repository)(origin, origin.copy(title = "새 제목"))

        assertThat(saved?.task?.remindAt).isEqualTo(origin.remindAt)
        coVerify(exactly = 0) { repository.setSchedule(any(), any(), any(), any()) }
    }

    @Test
    fun `다른 날 할 일의 상태를 시트에서 바꾸면 그 할 일의 샘플과 쪼갬 값과 source plan으로 기록한다`() {
        val viewModel = editViewModel(parent.copy(id = "o1", isSample = true, plannedFor = DAY.plusDays(1)))
        viewModel.handleIntent(PlanContract.Intent.OpenTask("o1"))
        events.clear()

        viewModel.handleIntent(PlanContract.Intent.DraftToggleDone)
        viewModel.handleIntent(PlanContract.Intent.SaveEdit)

        coVerify(exactly = 1) { repository.setTaskDone("o1", DAY.plusDays(1), true) }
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
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `VM이 지워져도 저장의 순차 쓰기를 끝낸다`() {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateTaskDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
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
                PlanContract.SideEffect.NavigateToChat.SplitTask(taskId = "p1", source = "detail_split_more"),
            )
            assertThat(viewModel.uiState.value.edit).isNull()

            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s1"))
            viewModel.handleIntent(PlanContract.Intent.DraftDeleteSubtask("s2"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.NavigateToChat.SplitTask(taskId = "p1", source = "detail_split"),
            )
        }
    }

    @Test
    fun `설명용 할 일의 쪼개기는 시트를 닫지 않고 챗도 열지 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel(parent.copy(isSample = true))
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)

            assertThat(viewModel.uiState.value.edit?.origin?.id).isEqualTo("p1")
            expectNoEvents()
        }
    }

    @Test
    fun `쪼개기는 저장이 끝난 뒤에야 이동하고 시트는 바로 닫힌다`() = kotlinx.coroutines.test.runTest {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateTaskDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.SplitTask)

            assertThat(viewModel.uiState.value.edit).isNull()
            expectNoEvents()

            titleWritten.complete(Unit)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.NavigateToChat.SplitTask(taskId = "p1", source = "detail_split_more"),
            )
        }
        coVerify(exactly = 1) { repository.updateTaskDetails("p1", "고친 제목", null, 45) }
    }

    @Test
    fun `작업 시작은 저장이 끝난 뒤에야 타이머 키로 이동하고 시트는 바로 닫힌다`() = kotlinx.coroutines.test.runTest {
        val titleWritten = CompletableDeferred<Unit>()
        val viewModel = editViewModel()
        coEvery { repository.updateTaskDetails(any(), any(), any(), any()) } coAnswers { titleWritten.await() }
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            viewModel.handleIntent(PlanContract.Intent.StartFocusTimer)

            assertThat(viewModel.uiState.value.edit).isNull()
            expectNoEvents()

            titleWritten.complete(Unit)
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.NavigateToTimer(taskId = "p1"))
        }
        coVerify(exactly = 1) { repository.updateTaskDetails("p1", "고친 제목", null, 45) }
    }

    @Test
    fun `저장 직전 재확인에서 지워진 할 일은 쓰지도 이동하지도 않는다`() = kotlinx.coroutines.test.runTest {
        val viewModel = editViewModel()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenTask("p1"))
            viewModel.handleIntent(PlanContract.Intent.DraftTitleChanged("고친 제목"))
            coEvery { repository.getTaskDetail("p1") } returns null
            viewModel.handleIntent(PlanContract.Intent.StartFocusTimer)

            assertThat(viewModel.uiState.value.edit).isNull()
            expectNoEvents()
        }
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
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
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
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
        coVerify(exactly = 0) { repository.updateTaskDetails(any(), any(), any(), any()) }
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
        coEvery { repository.setTaskDone(any(), any(), any()) } returns true
        coEvery { repository.setSchedule(any(), any(), any(), any()) } returns true
        return viewModel()
    }

    private fun PlanViewModel.draft(): PlanTaskDetail = checkNotNull(uiState.value.edit).draft

    private fun eventsOf(type: String) = events.filter { it.first == type }.map { it.second }

    private fun single(type: String) = eventsOf(type).single()

    @Test
    fun `하위 작업 다섯 가운데 둘을 끝낸 할 일의 진행 숫자는 목록 카드와 타임라인 블록에서 모두 2와 5다`() {
        val viewModel = viewModel(
            task("timed", start = "10:00", subtasks = 5, completedSubtasks = 2, order = 1),
            task("anytime", subtasks = 5, completedSubtasks = 2, order = 2),
        )

        val planned = viewModel.list.planned.single()
        assertThat(planned.progress).isEqualTo(SubtaskProgress(completed = 2, total = 5))
        assertThat(viewModel.list.anytime.single().progress).isEqualTo(SubtaskProgress(completed = 2, total = 5))
        val block = viewModel.block("timed")
        assertThat(block.completedSubtaskCount to block.subtaskCount).isEqualTo(2 to 5)
        assertThat(planned.remainingSubtasks.map { it.id }).containsExactly("timed-s2", "timed-s3", "timed-s4").inOrder()
    }

    @Test
    fun `하위 작업이 없는 할 일은 진행 숫자를 갖지 않는다`() {
        val viewModel = viewModel(task("timed", start = "10:00", order = 1), task("anytime", order = 2))

        assertThat(viewModel.list.planned.single().progress).isNull()
        assertThat(viewModel.list.anytime.single().progress).isNull()
        assertThat(viewModel.block("timed").showsSubtaskMeta).isFalse()
    }

    @Test
    fun `목록의 할 일 집합은 같은 날 언제든지 줄과 타임라인 블록의 할 일 집합과 같고 할 일마다 섹션 하나에만 있다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(
            task("anytime", order = 1),
            task("anytimeDone", isDone = true, order = 2),
            task("timed", start = "09:00", order = 3),
            task("timedDone", start = "13:00", isDone = true, order = 4),
            task("overnight", start = "23:30", estimated = 90, plannedFor = yesterday, order = 5),
            task("overnightDone", start = "23:00", estimated = 120, plannedFor = yesterday, isDone = true, order = 6),
            task("yesterdayMorning", start = "10:00", plannedFor = yesterday, order = 7),
            task("yesterdayAnytime", plannedFor = yesterday, order = 8),
        )

        val list = viewModel.list
        val listIds = (list.anytime + list.planned + list.done).map { it.task.id }
        val calendarIds = viewModel.anytimeRow.tasks.map { it.id } + viewModel.blocks.map { it.id }
        assertThat(listIds).containsNoDuplicates()
        assertThat(listIds).containsExactlyElementsIn(calendarIds)
        assertThat(list.anytime.map { it.task.id }).containsExactly("anytime")
        assertThat(list.planned.map { it.task.id }).containsExactly("overnight", "timed").inOrder()
        assertThat(list.done.map { it.task.id }).containsExactly("anytimeDone", "timedDone", "overnightDone")
    }

    @Test
    fun `시작 시각이 있는 할 일을 끝내면 계획됨에서 빠지고 완료됨에만 있으며 최근에 끝낸 할 일이 위에 있다`() {
        val viewModel = viewModel(
            *rows(
                entity("a", plannedTime = "09:00"),
                entity("b", plannedTime = "10:00", status = "done", completedAt = "2026-10-05T01:00:00.000Z"),
            ),
        )
        coEvery { repository.setTaskDone("a", DAY, true) } answers {
            dayFlow(DAY).value = rows(
                entity("a", plannedTime = "09:00", status = "done", completedAt = "2026-10-05T02:00:00.000Z"),
                entity("b", plannedTime = "10:00", status = "done", completedAt = "2026-10-05T01:00:00.000Z"),
            ).toList()
            true
        }
        assertThat(viewModel.list.planned.map { it.task.id }).containsExactly("a")

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        assertThat(viewModel.list.planned).isEmpty()
        assertThat(viewModel.list.anytime).isEmpty()
        assertThat(viewModel.list.done.map { it.task.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `전날 오후 11시 30분에 시작한 90분짜리 할 일은 계획됨 맨 위에 있고 전날 오전 10시의 60분짜리 할 일은 어느 섹션에도 없다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(
            task("earlyToday", start = "00:15", order = 1),
            task("overnight", start = "23:30", estimated = 90, plannedFor = yesterday, order = 2),
            task("yesterdayMorning", start = "10:00", estimated = 60, plannedFor = yesterday, order = 3),
        )

        val list = viewModel.list
        assertThat(list.planned.map { it.task.id }).containsExactly("overnight", "earlyToday").inOrder()
        assertThat((list.anytime + list.planned + list.done).map { it.task.id }).doesNotContain("yesterdayMorning")
    }

    @Test
    fun `전날에서 넘어온 할 일이 둘 이상이면 그 사이도 시작 시각 다음 중요도 순이다`() {
        val yesterday = DAY.minusDays(1)
        val viewModel = viewModel(
            task("lateLow", start = "23:00", estimated = 120, plannedFor = yesterday, importance = 3, order = 1),
            task("lateHigh", start = "23:00", estimated = 120, plannedFor = yesterday, importance = 1, order = 2),
            task("earlier", start = "22:30", estimated = 180, plannedFor = yesterday, order = 3),
            task("today", start = "00:00", importance = 1, order = 4),
        )

        assertThat(viewModel.list.planned.map { it.task.id })
            .containsExactly("earlier", "lateHigh", "lateLow", "today").inOrder()
    }

    @Test
    fun `시작 시각이 같은 할 일은 중요도 순이고 중요도가 같으면 sortOrder와 id 순이다`() {
        val viewModel = viewModel(
            task("low", start = "10:00", importance = 3, order = 1),
            task("none", start = "10:00", importance = null, order = 2),
            task("highLater", start = "10:00", importance = 1, sortOrder = 2048, order = 3),
            task("highB", start = "10:00", importance = 1, sortOrder = 1024, order = 4),
            task("highA", start = "10:00", importance = 1, sortOrder = 1024, order = 5),
            task("early", start = "09:00", importance = 3, order = 6),
        )

        assertThat(viewModel.list.planned.map { it.task.id })
            .containsExactly("early", "highA", "highB", "highLater", "low", "none").inOrder()
    }

    @Test
    fun `목록 아무 때나 카드는 알림 시각·중요도와 상관없이 sortOrder와 id 순이다`() {
        val viewModel = viewModel(
            task("reminded", importance = 1, sortOrder = 3072, remindAt = Instant.parse("2026-10-05T00:30:00Z"), order = 1),
            task("high", importance = 1, sortOrder = 2048, order = 2),
            task("lowB", importance = 3, sortOrder = 1024, order = 3),
            task("lowA", importance = 3, sortOrder = 1024, order = 4),
        )

        assertThat(viewModel.list.anytime.map { it.task.id })
            .containsExactly("lowA", "lowB", "high", "reminded").inOrder()
    }

    @Test
    fun `아무 때나 카드를 끌어 놓으면 놓은 순서를 쓰고 선택 모드에서는 쓰지 않는다`() {
        val viewModel = viewModel(task("a", order = 1), task("b", order = 2))

        viewModel.handleIntent(PlanContract.Intent.ReorderAnytime(listOf("b", "a")))

        coVerify(exactly = 1) { repository.reorder(listOf("b", "a")) }

        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        viewModel.handleIntent(PlanContract.Intent.ReorderAnytime(listOf("a", "b")))

        coVerify(exactly = 0) { repository.reorder(listOf("a", "b")) }
    }

    @Test
    fun `시작 시각이 같고 알림 시각만 다른 두 할 일은 알림 시각과 상관없이 중요도 순이다`() {
        val viewModel = viewModel(
            *rows(
                entity("aLow", plannedTime = "10:00", importance = 3, remindAt = "2026-10-05T00:30:00.000Z"),
                entity("zHigh", plannedTime = "10:00", importance = 1, remindAt = "2026-10-05T00:50:00.000Z"),
            ),
        )

        assertThat(viewModel.state.tasks.map { it.id }).containsExactly("aLow", "zHigh").inOrder()
        assertThat(viewModel.list.planned.map { it.task.id }).containsExactly("zHigh", "aLow").inOrder()
    }

    @Test
    fun `계획됨 카드의 끝 시각은 타임라인 블록의 길이로 정한다`() {
        val viewModel = viewModel(
            task("ninety", start = "10:00", estimated = 90, order = 1),
            task("noLength", start = "11:30", estimated = null, order = 2),
            task("subtaskSum", start = "14:00", estimated = null, subtasks = 2, subtaskMinutes = 45, order = 3),
        )

        val ranges = viewModel.list.planned.associate { it.task.id to it.timeRange }
        assertThat(ranges["ninety"]).isEqualTo(ClockRange(LocalTime.of(10, 0), LocalTime.of(11, 30)))
        assertThat(ranges["noLength"]).isEqualTo(ClockRange(LocalTime.of(11, 30), LocalTime.of(12, 30)))
        assertThat(ranges["subtaskSum"]).isEqualTo(ClockRange(LocalTime.of(14, 0), LocalTime.of(14, 45)))
        viewModel.list.planned.forEach { card ->
            val block = viewModel.block(card.task.id)
            assertThat(card.timeRange?.end).isEqualTo(card.timeRange?.start?.plusMinutes(block.blockMinutes.toLong()))
        }
    }

    @Test
    fun `전날 오후 11시에 시작한 120분짜리 할 일의 범위는 자정에서 자르지 않고 원래 시작부터 적는다`() {
        val viewModel = viewModel(task("overnight", start = "23:00", estimated = 120, plannedFor = DAY.minusDays(1)))

        assertThat(viewModel.list.planned.single().timeRange)
            .isEqualTo(ClockRange(LocalTime.of(23, 0), LocalTime.of(1, 0)))
    }

    @Test
    fun `아무 때나 섹션은 같은 날 언제든지 줄의 남은 카드와 같은 순서다`() {
        val viewModel = viewModel(
            task("a", importance = 1, sortOrder = 2048, order = 1),
            task("done", isDone = true, order = 3),
            task("timed", start = "09:00"),
            task("b", importance = 3, sortOrder = 1024, order = 2),
        )

        val anytimeIds = viewModel.list.anytime.map { it.task.id }
        assertThat(anytimeIds).containsExactly("b", "a").inOrder()
        assertThat(anytimeIds).isEqualTo(viewModel.anytimeRow.tasks.filterNot { it.isDone }.map { it.id })
        assertThat(viewModel.list.anytime.map { it.timeRange }).containsExactly(null, null)
    }

    @Test
    fun `저장된 보기를 읽기 전에는 보기가 없고 읽으면 그 보기다`() {
        val stored = MutableSharedFlow<PlanViewMode>(extraBufferCapacity = 1)
        every { repository.observeViewMode() } returns stored
        val viewModel = viewModel()

        assertThat(viewModel.state.viewMode).isNull()

        stored.tryEmit(PlanViewMode.LIST)

        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.LIST)
    }

    @Test
    fun `저장값 셋은 모두 읽어야 함께 반영된다`() {
        val expanded = MutableSharedFlow<Set<String>>(extraBufferCapacity = 1)
        every { repository.observeExpandedTaskIds() } returns expanded
        listSectionsFlow.value = emptySet()
        val viewModel = viewModel()

        assertThat(viewModel.state.viewMode).isNull()
        assertThat(viewModel.state.collapsedListSections).isEqualTo(PlanListSection.DEFAULT_COLLAPSED)

        expanded.tryEmit(setOf("p1"))

        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(viewModel.state.collapsedListSections).isEmpty()
        assertThat(viewModel.state.expandedTaskIds).containsExactly("p1")
    }

    @Test
    fun `그날 할 일을 읽기 전에는 isDayLoaded가 false이고 읽으면 true다`() {
        val held = holdDay(DAY)
        val viewModel = viewModel()

        assertThat(viewModel.state.isDayLoaded).isFalse()

        held.tryEmit(emptyList())

        assertThat(viewModel.state.isDayLoaded).isTrue()
    }

    @Test
    fun `보기를 바꾸면 저장하고 스토어가 방출하기 전까지 state를 바꾸지 않는다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))

        coVerify(exactly = 1) { repository.setViewMode(PlanViewMode.LIST) }
        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)

        viewModeFlow.value = PlanViewMode.LIST

        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.LIST)
    }

    @Test
    fun `지금 보기와 같은 보기로 바꾸면 쓰지 않는다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.CALENDAR, isDragging = false))

        coVerify(exactly = 0) { repository.setViewMode(any()) }
    }

    @Test
    fun `보기 버튼으로 보기를 바꿀 때마다 보기 전환 이벤트가 한 번 나간다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))
        viewModeFlow.value = PlanViewMode.LIST
        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.CALENDAR, isDragging = false))

        assertThat(events).containsExactly(
            "plan_view_changed" to mapOf("to" to "list"),
            "plan_view_changed" to mapOf("to" to "calendar"),
        ).inOrder()
    }

    @Test
    fun `블록을 끄는 동안 누르면 보기·저장·계측이 그대로이고 놓은 뒤 누르면 바뀐다`() {
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = true))

        coVerify(exactly = 0) { repository.setViewMode(any()) }
        assertThat(events).isEmpty()
        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))

        coVerify(exactly = 1) { repository.setViewMode(PlanViewMode.LIST) }
        assertThat(events.map { it.first }).containsExactly("plan_view_changed")
    }

    @Test
    fun `저장된 보기를 읽기 전에 누르면 쓰지도 계측하지도 않는다`() {
        every { repository.observeViewMode() } returns MutableSharedFlow()
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))

        coVerify(exactly = 0) { repository.setViewMode(any()) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `앱을 열어 저장된 보기를 읽을 때와 스토어가 방출할 때는 계측하지 않는다`() {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel()

        viewModeFlow.value = PlanViewMode.CALENDAR

        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(events.map { it.first }).doesNotContain("plan_view_changed")
    }

    @Test
    fun `같은 날에 목록 보기에 다녀오면 캘린더를 떠날 때의 스크롤이 복원값으로 남는다`() {
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SaveScroll(DAY, 1080))

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))
        viewModeFlow.value = PlanViewMode.LIST
        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.CALENDAR, isDragging = false))
        viewModeFlow.value = PlanViewMode.CALENDAR

        assertThat(viewModel.state.restoredScrollPx).isEqualTo(1080)
    }

    @Test
    fun `목록 보기에서 날을 바꾸고 캘린더로 오면 복원값이 없고 그 날의 스크롤 목표에서 시작한다`() {
        val viewModel = viewModel()
        val tuesday = DAY.plusDays(1)
        dayFlow(tuesday).value = listOf(task("early", start = "09:30", plannedFor = tuesday))
        val now = LocalDateTime.of(DAY, LocalTime.of(10, 20))
        viewModel.handleIntent(PlanContract.Intent.SaveScroll(DAY, 1080))

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))
        viewModeFlow.value = PlanViewMode.LIST
        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))
        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.CALENDAR, isDragging = false))
        viewModeFlow.value = PlanViewMode.CALENDAR

        assertThat(viewModel.state.restoredScrollPx).isNull()
        assertThat(viewModel.state.scrollTarget(now)).isEqualTo(PlanContract.ScrollTarget(570, 0f))
    }

    @Test
    fun `처음에는 목록의 완료됨 섹션만 접혀 있다`() {
        val viewModel = viewModel(task("a"))

        assertThat(viewModel.state.list.collapsedSections).containsExactly(PlanListSection.DONE)
    }

    @Test
    fun `섹션 머리 토글은 그 섹션의 반대 값을 쓰고 스토어가 방출하면 목록에 반영된다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.ToggleListSection(PlanListSection.DONE))
        viewModel.handleIntent(PlanContract.Intent.ToggleListSection(PlanListSection.PLANNED))

        coVerify(exactly = 1) { repository.setListSectionCollapsed(PlanListSection.DONE, false) }
        coVerify(exactly = 1) { repository.setListSectionCollapsed(PlanListSection.PLANNED, true) }
        assertThat(viewModel.state.list.collapsedSections).containsExactly(PlanListSection.DONE)

        listSectionsFlow.value = setOf(PlanListSection.PLANNED)

        assertThat(viewModel.state.list.collapsedSections).containsExactly(PlanListSection.PLANNED)
    }

    @Test
    fun `목록 아무 때나 섹션 토글과 언제든지 줄 토글은 서로의 값을 쓰지 않는다`() {
        val viewModel = viewModel(task("a"), task("b"))

        viewModel.handleIntent(PlanContract.Intent.ToggleListSection(PlanListSection.ANYTIME))
        listSectionsFlow.value = setOf(PlanListSection.ANYTIME, PlanListSection.DONE)

        assertThat(viewModel.state.anytimeCollapsed).isTrue()

        viewModel.handleIntent(PlanContract.Intent.ToggleAnytime)

        assertThat(viewModel.state.anytimeCollapsed).isFalse()
        coVerify(exactly = 1) { repository.setListSectionCollapsed(PlanListSection.ANYTIME, true) }
        assertThat(viewModel.state.list.collapsedSections).containsExactly(PlanListSection.ANYTIME, PlanListSection.DONE)
    }

    @Test
    fun `꺾쇠 토글은 접힌 카드의 id를 더하고 펼친 카드의 id를 뺀다`() {
        val viewModel = viewModel(task("a", subtasks = 2), task("b", subtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))

        coVerify(exactly = 1) { repository.setTaskExpanded("a", true) }
        assertThat(viewModel.list.anytime.first { it.task.id == "a" }.isExpanded).isFalse()

        expandedFlow.value = setOf("a")

        assertThat(viewModel.list.anytime.associate { it.task.id to it.isExpanded })
            .containsExactly("a", true, "b", false)

        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))

        coVerify(exactly = 1) { repository.setTaskExpanded("a", false) }
    }

    @Test
    fun `완료한 할 일과 모르는 id는 펼치지 않는다`() {
        val viewModel = viewModel(task("done", isDone = true, subtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("done"))
        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("missing"))

        coVerify(exactly = 0) { repository.setTaskExpanded(any(), any()) }
    }

    @Test
    fun `집합에 남은 id라도 완료한 카드는 접혀 있다`() {
        expandedFlow.value = setOf("a")
        val viewModel = viewModel(task("a", isDone = true, subtasks = 1))

        assertThat(viewModel.list.done.single().isExpanded).isFalse()
    }

    @Test
    fun `펼친 카드는 날짜를 바꿔도 펼친 채이고 집합을 쓰지 않는다`() {
        expandedFlow.value = setOf("a", "c")
        val viewModel = viewModel(task("a", subtasks = 1))
        val tuesday = DAY.plusDays(1)
        dayFlow(tuesday).value = listOf(task("c", plannedFor = tuesday, start = "09:00", subtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(tuesday))

        assertThat(viewModel.state.expandedTaskIds).containsExactly("a", "c")
        assertThat(viewModel.list.planned.single().isExpanded).isTrue()

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))

        assertThat(viewModel.list.anytime.single().isExpanded).isTrue()
        coVerify(exactly = 0) { repository.setTaskExpanded(any(), any()) }
    }

    @Test
    fun `보기·섹션·펼침 쓰기가 실패하면 크래시 리포트만 남기고 state는 그대로다`() {
        val failure = IllegalStateException("disk")
        coEvery { repository.setViewMode(any()) } throws failure
        coEvery { repository.setListSectionCollapsed(any(), any()) } throws failure
        coEvery { repository.setTaskExpanded(any(), any()) } throws failure
        val viewModel = viewModel(task("a", subtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))
        viewModel.handleIntent(PlanContract.Intent.ToggleListSection(PlanListSection.DONE))
        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))

        verify(exactly = 3) { crashReporter.recordException(failure) }
        assertThat(events).isEmpty()
        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(viewModel.state.collapsedListSections).containsExactly(PlanListSection.DONE)
        assertThat(viewModel.state.expandedTaskIds).isEmpty()
    }

    @Test
    fun `목록 섹션은 할 일이 있는 것만 아무 때나·계획됨·완료됨 순서로 접힘 값과 함께 낸다`() {
        val viewModel = viewModel(task("timed", start = "10:00", order = 1), task("done", isDone = true, order = 2))

        assertThat(viewModel.list.sections.map { it.section to it.isCollapsed })
            .containsExactly(PlanListSection.PLANNED to false, PlanListSection.DONE to true)
            .inOrder()

        dayFlow(DAY).value = listOf(task("anytime", order = 3), task("timed", start = "10:00", order = 1))

        assertThat(viewModel.list.sections.map { it.section })
            .containsExactly(PlanListSection.ANYTIME, PlanListSection.PLANNED)
            .inOrder()
    }

    @Test
    fun `빈 날 안내는 그날 할 일이 하나도 없을 때만이고 완료됨만 접혀 있어도 내지 않는다`() {
        val viewModel = viewModel()

        assertThat(viewModel.list.isEmptyDay).isTrue()
        assertThat(viewModel.list.sections).isEmpty()

        dayFlow(DAY).value = listOf(task("done", isDone = true))

        assertThat(viewModel.list.isEmptyDay).isFalse()
        assertThat(viewModel.list.sections.single().isCollapsed).isTrue()
    }

    @Test
    fun `하위 작업 체크 유예 중 다른 날짜에 다녀와 다시 누르면 체크를 풀고 쓰지 않는다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", subtasks = 2))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(50)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
        assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))

        assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
        assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS * 2)

        assertThat(viewModel.state.completingSubtaskIds).isEmpty()
        assertThat(viewModel.state.subtaskCompletionHolds).isEmpty()
        coVerify(exactly = 0) { repository.setSubtaskDone(any(), any()) }
        assertThat(eventsOf("task_status_changed")).isEmpty()
    }

    @Test
    fun `하위 작업 체크 유예 중 날짜를 왕복해도 한 번 쓰고 완료 방출에서 체크 표시를 정리한다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", subtasks = 2))
        coEvery { repository.setSubtaskDone("a-s0", true) } answers {
            dayFlow(DAY).value = listOf(task("a", subtasks = 2, completedSubtasks = 1))
        }

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(50)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
        assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))
        assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
        assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS)

        coVerify(exactly = 1) { repository.setSubtaskDone("a-s0", true) }
        assertThat(viewModel.state.completingSubtaskIds).isEmpty()
        assertThat(viewModel.state.subtaskCompletionHolds).isEmpty()
        assertThat(eventsOf("task_status_changed")).hasSize(1)
    }

    @Test
    fun `하위 작업 체크 유예 중 다른 날짜에서 쓰기가 실패하면 돌아와 다시 체크할 수 있다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", subtasks = 2))
        coEvery { repository.setSubtaskDone("a-s0", true) } throws IllegalStateException("disk")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
            advanceTimeBy(50)
            viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

            assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
            assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
            assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")

            advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS)

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            assertThat(viewModel.state.completingSubtaskIds).isEmpty()
            assertThat(viewModel.state.subtaskCompletionHolds).isEmpty()
            viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))
            viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
            assertThat(viewModel.state.completingSubtaskIds).containsExactly("a-s0")
            assertThat(viewModel.state.subtaskCompletionHolds).containsExactly("a-s0")
            advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            assertThat(viewModel.state.completingSubtaskIds).isEmpty()
            assertThat(viewModel.state.subtaskCompletionHolds).isEmpty()
        }
        coVerify(exactly = 2) { repository.setSubtaskDone("a-s0", true) }
        assertThat(eventsOf("task_status_changed")).isEmpty()
    }

    @Test
    fun `목록 할 일 체크 유예 중 다른 날짜에 다녀와 다시 누르면 체크를 풀고 쓰지 않는다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        advanceTimeBy(50)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.completingTaskIds).containsExactly("a")
        assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))

        assertThat(viewModel.state.completingTaskIds).containsExactly("a")
        assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")
        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS * 2)

        assertThat(viewModel.state.completingTaskIds).isEmpty()
        assertThat(viewModel.state.taskCompletionHolds).isEmpty()
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        assertThat(eventsOf("task_status_changed")).isEmpty()
    }

    @Test
    fun `목록 할 일 체크 유예 중 날짜를 왕복해도 한 번 쓰고 완료 방출에서 체크 표시를 정리한다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a"))
        coEvery { repository.setTaskDone("a", DAY, true) } answers {
            dayFlow(DAY).value = listOf(task("a", isDone = true))
            true
        }

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        advanceTimeBy(50)
        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
        assertThat(viewModel.state.completingTaskIds).containsExactly("a")
        assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))
        assertThat(viewModel.state.completingTaskIds).containsExactly("a")
        assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")
        advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS)

        coVerify(exactly = 1) { repository.setTaskDone("a", DAY, true) }
        assertThat(viewModel.state.completingTaskIds).isEmpty()
        assertThat(viewModel.state.taskCompletionHolds).isEmpty()
        assertThat(eventsOf("task_status_changed")).hasSize(1)
    }

    @Test
    fun `목록 할 일 체크 유예 중 다른 날짜에서 쓰기가 실패하면 돌아와 다시 체크할 수 있다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a"))
        coEvery { repository.setTaskDone("a", DAY, true) } throws IllegalStateException("disk")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
            advanceTimeBy(50)
            viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

            assertThat(viewModel.state.day).isEqualTo(DAY.plusDays(1))
            assertThat(viewModel.state.completingTaskIds).containsExactly("a")
            assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")

            advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS)

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            assertThat(viewModel.state.completingTaskIds).isEmpty()
            assertThat(viewModel.state.taskCompletionHolds).isEmpty()
            viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY))
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
            assertThat(viewModel.state.completingTaskIds).containsExactly("a")
            assertThat(viewModel.state.taskCompletionHolds).containsExactly("a")
            advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS + 1)

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            assertThat(viewModel.state.completingTaskIds).isEmpty()
            assertThat(viewModel.state.taskCompletionHolds).isEmpty()
        }
        coVerify(exactly = 2) { repository.setTaskDone("a", DAY, true) }
        assertThat(eventsOf("task_status_changed")).isEmpty()
    }

    @Test
    fun `하위 작업을 체크하면 미루는 동안 체크된 채 남고 그 뒤에 한 번 쓴다`() = runTest {
        val viewModel = viewModel(task("a", start = "10:00", subtasks = 3, completedSubtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s1"))

        assertThat(viewModel.list.completingSubtaskIds).containsExactly("a-s1")
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS - 1)
        coVerify(exactly = 0) { repository.setSubtaskDone(any(), any()) }

        advanceTimeBy(2)
        coVerify(exactly = 1) { repository.setSubtaskDone("a-s1", true) }
        assertThat(viewModel.list.completingSubtaskIds).containsExactly("a-s1")

        dayFlow(DAY).value = listOf(task("a", start = "10:00", subtasks = 3, completedSubtasks = 2))

        val card = viewModel.list.planned.single()
        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
        assertThat(card.remainingSubtasks.map { it.id }).containsExactly("a-s2")
        assertThat(card.progress).isEqualTo(SubtaskProgress(completed = 2, total = 3))
    }

    @Test
    fun `하위 작업이 유예 중인 부모를 먼저 완료해도 부모 체크를 다시 취소할 수 있다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", subtasks = 1))
        coEvery { repository.setSubtaskDone("a-s0", true) } answers {
            dayFlow(DAY).value = listOf(task("a", subtasks = 1, completedSubtasks = 1, isDone = true))
        }
        coEvery { repository.setTaskDone("a", DAY, true) } returns false

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(400)
        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        advanceTimeBy(201)

        assertThat(viewModel.state.tasks.single().isDone).isTrue()
        assertThat(viewModel.state.completingTaskIds).isEmpty()
        assertThat(viewModel.state.taskCompletionHolds).isEmpty()
        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        coVerify(exactly = 1) { repository.setTaskDone("a", DAY, false) }
    }

    @Test
    fun `목록에서 할 일을 체크하면 미루는 동안 제자리에 완료 모양으로 남고 그 뒤에 한 번 쓴다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", start = "10:00"))
        coEvery { repository.setTaskDone("a", DAY, true) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        assertThat(viewModel.list.planned.single().isCompleting).isTrue()
        assertThat(viewModel.list.done).isEmpty()
        advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS - 1)
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }

        advanceTimeBy(2)
        coVerify(exactly = 1) { repository.setTaskDone("a", DAY, true) }
        assertThat(eventsOf("task_status_changed")).hasSize(1)

        dayFlow(DAY).value = listOf(task("a", start = "10:00", isDone = true))

        assertThat(viewModel.state.completingTaskIds).isEmpty()
        assertThat(viewModel.list.planned).isEmpty()
        assertThat(viewModel.list.done.single().isCompleting).isFalse()
    }

    @Test
    fun `목록에서 미루는 동안 같은 할 일을 다시 누르면 쓰지 않고 체크를 푼다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS * 2)

        assertThat(viewModel.list.anytime.single().isCompleting).isFalse()
        coVerify(exactly = 0) { repository.setTaskDone(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `목록에서 할 일 체크 쓰기가 실패하면 완료 모양을 풀고 메시지를 낸다`() = runTest {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a"))
        coEvery { repository.setTaskDone(any(), any(), any()) } throws IllegalStateException("disk")

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
            advanceTimeBy(PlanViewModel.TASK_COMPLETION_HOLD_MS + 1)

            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.completingTaskIds).isEmpty()
    }

    @Test
    fun `목록에서도 완료를 되돌리는 체크는 미루지 않고 바로 쓴다`() {
        viewModeFlow.value = PlanViewMode.LIST
        val viewModel = viewModel(task("a", isDone = true))
        coEvery { repository.setTaskDone("a", DAY, false) } returns true

        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))

        coVerify(exactly = 1) { repository.setTaskDone("a", DAY, false) }
        assertThat(viewModel.state.completingTaskIds).isEmpty()
    }

    @Test
    fun `섹션 접기와 카드 펼침·접기는 계측하지 않는다`() {
        val viewModel = viewModel(task("a", subtasks = 2))

        viewModel.handleIntent(PlanContract.Intent.ToggleListSection(PlanListSection.ANYTIME))
        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))
        expandedFlow.value = setOf("a")
        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `미루는 동안 같은 행을 다시 누르면 쓰지 않고 체크를 푼다`() = runTest {
        val viewModel = viewModel(task("a", subtasks = 2))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS * 2)

        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
        coVerify(exactly = 0) { repository.setSubtaskDone(any(), any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `미루기가 끝난 뒤에는 다시 눌러도 쓰기를 끊거나 한 번 더 쓰지 않는다`() = runTest {
        val written = CompletableDeferred<Unit>()
        coEvery { repository.setSubtaskDone("a-s0", true) } coAnswers { written.await() }
        val viewModel = viewModel(task("a", subtasks = 2))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        written.complete(Unit)
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS * 2)

        coVerify(exactly = 1) { repository.setSubtaskDone("a-s0", true) }
        assertThat(eventsOf("task_status_changed")).hasSize(1)
        assertThat(viewModel.list.completingSubtaskIds).containsExactly("a-s0")
    }

    @Test
    fun `하위 작업 체크는 상위 id를 실어 시트와 같은 키로 계측한다`() = runTest {
        val viewModel = viewModel(task("a", subtasks = 2, isSample = true))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s1"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)

        assertThat(statusChangedEvent()).containsExactly(
            "task_id", "a-s1",
            "is_sample", true,
            "parent_id", "a",
            "from", "active",
            "to", "done",
            "size_at_creation", null,
            "is_split", false,
            "subtask_count", 0,
            "completed_subtasks", 0,
            "source", "plan",
        )
    }

    @Test
    fun `하위 작업 쓰기가 실패하면 실패 안내를 내고 행은 체크 없이 남으며 계측하지 않는다`() = runTest {
        coEvery { repository.setSubtaskDone(any(), any()) } throws IllegalStateException("disk")
        val viewModel = viewModel(task("a", subtasks = 2))

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
            advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)

            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_check_failed)),
            )
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
        assertThat(viewModel.list.anytime.single().remainingSubtasks.map { it.id }).containsExactly("a-s0", "a-s1")
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `완료한 할 일, 이미 끝낸 하위 작업, 모르는 id는 체크하지 않는다`() = runTest {
        val viewModel = viewModel(task("done", isDone = true, subtasks = 1), task("a", subtasks = 2, completedSubtasks = 1))

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("done", "done-s0"))
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "ghost"))
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("ghost", "a-s1"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)

        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
        coVerify(exactly = 0) { repository.setSubtaskDone(any(), any()) }
    }

    @Test
    fun `마지막 하위 작업을 끝내 상위가 완료되면 카드는 완료됨으로 옮겨 가고 진행 숫자와 펼침이 없다`() = runTest {
        expandedFlow.value = setOf("a")
        val viewModel = viewModel(task("a", start = "10:00", subtasks = 2, completedSubtasks = 1))
        coEvery { repository.setSubtaskDone("a-s1", true) } answers {
            dayFlow(DAY).value = listOf(task("a", start = "10:00", isDone = true, subtasks = 2, completedSubtasks = 2))
        }

        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s1"))
        advanceTimeBy(PlanViewModel.SUBTASK_COMPLETION_HOLD_MS + 1)

        assertThat(viewModel.list.planned).isEmpty()
        val done = viewModel.list.done.single()
        assertThat(done.task.id).isEqualTo("a")
        assertThat(done.isExpanded).isFalse()
        assertThat(done.progress).isNull()
        assertThat(done.remainingSubtasks).isEmpty()
        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
    }

    private val PlanViewModel.list get() = state.list

    private fun rows(vararg entities: TaskEntity): Array<PlanTask> =
        entities.map { PlanDayRow(it, droppedAt = null) }.toPlanTasks().toTypedArray()

    private fun entity(
        id: String,
        plannedTime: String? = null,
        status: String = "active",
        importance: Int? = null,
        remindAt: String? = null,
        completedAt: String? = null,
    ) = TaskEntity(
        id = id,
        title = id,
        importance = importance,
        plannedTime = plannedTime,
        plannedFor = DAY.toString(),
        remindAt = remindAt,
        status = status,
        completedAt = completedAt,
        sortOrder = 1024,
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T00:00:00.000Z",
    )

    private fun detail(
        id: String,
        plannedFor: LocalDate = DAY,
        isSample: Boolean = false,
        estimated: Int? = null,
        remindAt: Instant? = null,
        startTime: LocalTime? = null,
        subtasks: List<PlanSubtask> = emptyList(),
    ) = PlanTaskDetail(
        id = id,
        title = id,
        memo = null,
        estimatedMinutes = estimated,
        isDone = false,
        remindAt = remindAt,
        plannedFor = plannedFor,
        startTime = startTime,
        focusedSeconds = 0,
        isSample = isSample,
        subtasks = subtasks,
    )

    private fun instant(day: LocalDate, hour: Int, minute: Int, second: Int = 0): Instant =
        day.atTime(hour, minute, second).atZone(ZoneId.systemDefault()).toInstant()

    private fun subtask(id: String, isDone: Boolean, estimated: Int?) =
        PlanSubtask(id = id, title = id, isDone = isDone, estimatedMinutes = estimated)

    private fun statusChangedEvent(): Map<String, Any?> {
        val params = slot<Map<String, Any?>>()
        verify(exactly = 1) { analytics.logEvent("task_status_changed", capture(params)) }
        return params.captured
    }

    private fun weekFrom(monday: LocalDate) = (0L..6L).map { monday.plusDays(it) }

    private fun heightOf(minutes: Int) = minutes * 96f / 60f - 2f

    @Test
    fun `고를 수 있는 할 일은 펼친 묶음에 보이는 그날의 할 일이고 전날에서 넘어온 조각은 빠진다`() {
        val viewModel = viewModel(
            task("anytime"),
            task("planned", start = "10:00"),
            task("carried", start = "23:30", plannedFor = DAY.minusDays(1), estimated = 120),
            task("done", start = "09:00", isDone = true),
        )
        dayFlow(DAY.minusDays(1)).value = listOf(task("carried", start = "23:30", plannedFor = DAY.minusDays(1), estimated = 120))

        assertThat(viewModel.state.list.planned.map { it.task.id }).contains("carried")
        assertThat(viewModel.state.selectableTasks.map { it.id }).containsExactly("anytime", "planned")

        listSectionsFlow.value = emptySet()

        assertThat(viewModel.state.selectableTasks.map { it.id }).containsExactly("anytime", "planned", "done")
    }

    @Test
    fun `상세 읽기가 끝나기 전에 선택을 시작하면 늦은 결과가 수정 시트를 열지 않는다`() = runTest {
        val loaded = CompletableDeferred<PlanTaskDetail>()
        coEvery { repository.getTaskDetail("a") } coAnswers { loaded.await() }
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.OpenTask("a"))
        coVerify(exactly = 1) { repository.getTaskDetail("a") }
        assertThat(viewModel.state.edit).isNull()
        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        loaded.complete(detail("a"))
        advanceUntilIdle()

        assertThat(viewModel.state.selectedIds).isEmpty()
        assertThat(viewModel.state.edit).isNull()
        assertThat(eventsOf("task_detail_viewed")).isEmpty()
        assertThat(eventsOf("todo_edit_opened")).isEmpty()
    }

    @Test
    fun `선택 모드는 저장된 보기를 바꾸지 않고 목록으로 그린다`() {
        val viewModel = viewModel(task("a"))

        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        assertThat(viewModel.state.selectedIds).isEmpty()
        assertThat(viewModel.state.viewMode).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(viewModel.state.shownViewMode).isEqualTo(PlanViewMode.LIST)
        coVerify(exactly = 0) { repository.setViewMode(any()) }
        assertThat(events.map { it.first }).doesNotContain("plan_view_changed")

        viewModel.handleIntent(PlanContract.Intent.EndSelection)

        assertThat(viewModel.state.selectedIds).isNull()
        assertThat(viewModel.state.shownViewMode).isEqualTo(PlanViewMode.CALENDAR)
    }

    @Test
    fun `선택 중에는 고를 수 있는 할 일만 고르고 다시 누르면 뺀다`() {
        val viewModel = viewModel(task("a"), task("b", start = "10:00"), task("done", isDone = true))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        viewModel.handleIntent(PlanContract.Intent.ToggleSelected("a"))
        viewModel.handleIntent(PlanContract.Intent.ToggleSelected("b"))
        viewModel.handleIntent(PlanContract.Intent.ToggleSelected("done"))
        viewModel.handleIntent(PlanContract.Intent.ToggleSelected("a"))

        assertThat(viewModel.state.selectedIds).containsExactly("b")
    }

    @Test
    fun `모두 선택은 고를 수 있는 할 일을 모두 고르고 이미 모두 골랐으면 비운다`() {
        val viewModel = viewModel(task("a"), task("b", start = "10:00"), task("done", isDone = true))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        viewModel.handleIntent(PlanContract.Intent.ToggleSelectAll)
        assertThat(viewModel.state.selectedIds).containsExactly("a", "b")

        viewModel.handleIntent(PlanContract.Intent.ToggleSelectAll)
        assertThat(viewModel.state.selectedIds).isEmpty()
    }

    @Test
    fun `선택 중에는 날짜 고르기와 완료 체크와 보기 바꾸기와 추가와 하위 작업 펼치기·체크를 받지 않는다`() {
        val viewModel = viewModel(task("a", subtasks = 1))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))
        viewModel.handleIntent(PlanContract.Intent.ToggleDone("a"))
        viewModel.handleIntent(PlanContract.Intent.ChangeViewMode(PlanViewMode.LIST, isDragging = false))
        viewModel.handleIntent(PlanContract.Intent.OpenAdd)
        viewModel.handleIntent(PlanContract.Intent.ToggleTaskExpanded("a"))
        viewModel.handleIntent(PlanContract.Intent.CheckSubtask("a", "a-s0"))

        assertThat(viewModel.state.selectedDay).isEqualTo(DAY)
        assertThat(viewModel.state.add).isNull()
        assertThat(viewModel.state.selectedIds).isEmpty()
        coVerify(exactly = 0) { repository.setViewMode(any()) }
        coVerify(exactly = 0) { repository.setTaskExpanded(any(), any()) }
        assertThat(viewModel.list.completingSubtaskIds).isEmpty()
    }

    @Test
    fun `방출에서 사라진 할 일은 고른 집합에서 빠지고 고를 할 일이 없어지면 선택이 끝난다`() {
        val viewModel = viewModel(task("a"), task("b"))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        viewModel.handleIntent(PlanContract.Intent.ToggleSelectAll)

        dayFlow(DAY).value = listOf(task("b"))
        assertThat(viewModel.state.selectedIds).containsExactly("b")

        dayFlow(DAY).value = emptyList()
        assertThat(viewModel.state.selectedIds).isNull()
    }

    @Test
    fun `고른 할 일의 날짜를 옮기거나 지우면 선택이 끝난다`() {
        val viewModel = viewModel(task("a"), task("b"))
        stubSchedules()
        coEvery { repository.deleteAll(any()) } returns PlanDeletion(listOf("b"), "2026-10-05T03:00:00.000Z")

        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        viewModel.handleIntent(PlanContract.Intent.ToggleSelected("a"))
        viewModel.handleIntent(PlanContract.Intent.OpenSelectionDateSheet)
        assertThat(viewModel.state.isSelectionDateSheetVisible).isTrue()
        viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a"), DAY.plusDays(1), null, null))
        assertThat(viewModel.state.selectedIds).isNull()
        assertThat(viewModel.state.isSelectionDateSheetVisible).isFalse()

        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        viewModel.handleIntent(PlanContract.Intent.DeleteTasks(listOf("b")))
        assertThat(viewModel.state.selectedIds).isNull()
    }

    @Test
    fun `고른 할 일이 없으면 날짜 시트를 열지 않는다`() {
        val viewModel = viewModel(task("a"))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        viewModel.handleIntent(PlanContract.Intent.OpenSelectionDateSheet)

        assertThat(viewModel.state.isSelectionDateSheetVisible).isFalse()
    }

    @Test
    fun `채팅으로는 샘플을 뺀 고른 할 일을 아무 때나 먼저 시작 시각 순으로 열 개까지 plan_select로 넘기고 선택을 끝낸다`() = runTest {
        val planned = (0 until 11).map { task("p$it", start = "%02d:00".format(12 - it)) }
        val viewModel = viewModel(*(planned + task("anytime") + task("sample", isSample = true)).toTypedArray())
        viewModel.handleIntent(PlanContract.Intent.StartSelection)
        viewModel.handleIntent(PlanContract.Intent.ToggleSelectAll)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.SendSelectedToChat)

            val effect = awaitItem() as PlanContract.SideEffect.NavigateToChat.AttachTasks
            assertThat(effect.source).isEqualTo("plan_select")
            assertThat(effect.taskIds).containsExactly("anytime", "p10", "p9", "p8", "p7", "p6", "p5", "p4", "p3", "p2").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.selectedIds).isNull()
    }

    @Test
    fun `선택 모드를 시작하면 떠 있는 실행 취소를 닫는다`() = runTest {
        val viewModel = viewModel(task("a"), task("b"))
        stubSchedules()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.MoveTasks(listOf("a"), DAY, LocalTime.of(9, 0), null))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

            viewModel.handleIntent(PlanContract.Intent.StartSelection)

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            cancelAndIgnoreRemainingEvents()
        }
        viewModel.handleIntent(PlanContract.Intent.Undo(1))
        coVerify(exactly = 1) { repository.setSchedules(any()) }
    }

    @Test
    fun `외부 진입은 선택 모드를 끝낸다`() {
        val viewModel = viewModel(task("a"))
        viewModel.handleIntent(PlanContract.Intent.StartSelection)

        viewModel.onExternalRequest(PlanRequest.ShowToday("r"))

        assertThat(viewModel.state.selectedIds).isNull()
    }

    @Test
    fun `캘린더 일정과 겹치는 할 일은 칸을 나누고 겹치지 않는 블록은 전체 폭이다`() {
        eventFlow(DAY).value = listOf(event(1, "${DAY}T10:30", "${DAY}T11:30"))
        val viewModel = viewModel(task("a", start = "10:00", estimated = 60), task("b", start = "12:00", estimated = 30))

        val event = viewModel.eventBlocks.single()
        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.block("a").columnCount).isEqualTo(2)
        assertThat(event.column).isEqualTo(1)
        assertThat(event.columnCount).isEqualTo(2)
        assertThat(event.topDp).isWithin(TOLERANCE).of(blockTopDp(10 * 60 + 30))
        assertThat(event.heightDp).isWithin(TOLERANCE).of(blockHeightDp(60))
        assertThat(viewModel.block("b").columnCount).isEqualTo(1)
    }

    @Test
    fun `칸 순서는 할 일의 끌어 놓은 시각과 일정의 시작 시각을 함께 비교한다`() {
        eventFlow(DAY).value = listOf(event(1, "${DAY}T10:00", "${DAY}T11:00"))
        val viewModel = viewModel(task("a", start = "10:00", droppedAt = "2026-10-07T00:00:00.000Z"))

        assertThat(viewModel.eventBlocks.single().column).isEqualTo(0)
        assertThat(viewModel.block("a").column).isEqualTo(1)
    }

    @Test
    fun `길이가 0인 일정은 15분 높이로 그리고 겹침도 그 길이로 본다`() {
        eventFlow(DAY).value = listOf(event(1, "${DAY}T09:00", "${DAY}T09:00"))
        val viewModel = viewModel(task("a", start = "09:10", estimated = 30))

        val event = viewModel.eventBlocks.single()
        assertThat(event.heightDp).isWithin(TOLERANCE).of(blockHeightDp(15))
        assertThat(event.columnCount).isEqualTo(2)
    }

    @Test
    fun `자정을 넘기는 일정은 다음 날 0시부터 이어 그린다`() {
        val crossing = event(1, "${DAY}T23:00", "${DAY.plusDays(1)}T01:00")
        eventFlow(DAY).value = listOf(crossing)
        eventFlow(DAY.plusDays(1)).value = listOf(crossing)
        val viewModel = viewModel()

        val first = viewModel.eventBlocks.single()
        assertThat(first.topDp).isWithin(TOLERANCE).of(blockTopDp(23 * 60))
        assertThat(first.heightDp).isWithin(TOLERANCE).of(blockHeightDp(60))

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        val next = viewModel.eventBlocks.single()
        assertThat(next.topDp).isWithin(TOLERANCE).of(blockTopDp(0))
        assertThat(next.heightDp).isWithin(TOLERANCE).of(blockHeightDp(60))
    }

    @Test
    fun `여러 날 종일 일정은 걸친 날마다 언제든지 줄에 놓이고 시간 축에는 놓이지 않는다`() {
        val allDay = event(1, "${DAY}T00:00", "${DAY.plusDays(2)}T00:00", allDay = true)
        listOf(DAY, DAY.plusDays(1), DAY.plusDays(2)).forEach { eventFlow(it).value = listOf(allDay) }
        val viewModel = viewModel(task("a"))

        assertThat(viewModel.eventBlocks).isEmpty()
        assertThat(viewModel.state.anytime.events).containsExactly(allDay)
        assertThat(viewModel.state.anytime.showsToggle).isTrue()
        assertThat(viewModel.state.anytime.remainingCount).isEqualTo(1)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))
        assertThat(viewModel.state.anytime.events).containsExactly(allDay)

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(2)))
        assertThat(viewModel.state.anytime.events).isEmpty()
    }

    @Test
    fun `일정을 누르면 시트가 열리고 캘린더 앱 열기는 그 회차의 시각을 낸다`() = runTest {
        val shown = event(7, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.OpenEvent(shown.key))
        assertThat(viewModel.state.openEvent).isEqualTo(shown)

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.OpenEventInCalendar)
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.OpenCalendarEvent(7, shown.beginMillis, shown.endMillis))
        }

        viewModel.handleIntent(PlanContract.Intent.CloseEvent)
        assertThat(viewModel.state.openEvent).isNull()
    }

    @Test
    fun `열린 일정이 사본에서 사라지면 시트가 닫힌다`() {
        val shown = event(7, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenEvent(shown.key))

        eventFlow(DAY).value = emptyList()
        eventFlow(DAY).value = listOf(shown)

        assertThat(viewModel.state.openEventKey).isNull()
    }

    @Test
    fun `일정을 놓으면 그 회차의 시작과 끝을 기기 시간대로 쓰고 놓은 자리에 그린 뒤 옮김 실행 취소를 띄운다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))

            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.Moved(LocalTime.of(14, 0))))
        }
        coVerify { eventRepository.setEventTime(shown.ref, millis("${DAY}T14:00"), millis("${DAY}T15:00")) }
        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(14 * 60)
    }

    @Test
    fun `일정의 위쪽 점은 시작과 길이를, 아래쪽 점은 끝만 바꾸고 바뀐 길이를 알린다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.ResizeEvent(shown.key, LocalTime.of(9, 30), 90))
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(1, PlanContract.UndoMessage.Resized(30, LocalTime.of(9, 30), fromTop = true)),
            )
            coVerify { eventRepository.setEventTime(shown.ref, millis("${DAY}T09:30"), millis("${DAY}T11:00")) }

            // 아래쪽 점은 놓은 값(09:30, 90분)에서 잰다.
            viewModel.handleIntent(PlanContract.Intent.ResizeEvent(shown.key, LocalTime.of(9, 30), 60))
            assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DismissUndo)
            assertThat(awaitItem()).isEqualTo(
                PlanContract.SideEffect.ShowUndo(2, PlanContract.UndoMessage.Resized(-30, LocalTime.of(10, 30), fromTop = false)),
            )
        }
        coVerify { eventRepository.setEventTime(shown.ref, millis("${DAY}T09:30"), millis("${DAY}T10:30")) }
    }

    @Test
    fun `반복 회차를 옮긴 뒤 실행 취소는 쓰기가 돌려준 예외 회차에 끌기 전 시각을 쓴다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        val exception = PlanCalendarEventRef(eventId = 9, originalStartMillis = shown.originalStartMillis, originalEventId = 1)
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(shown.ref, any(), any()) } returns exception
        coEvery { eventRepository.setEventTime(exception, any(), any()) } returns exception
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify { eventRepository.setEventTime(exception, shown.beginMillis, shown.endMillis) }
    }

    @Test
    fun `일정 놓기 뒤 할 일을 놓으면 일정 실행 취소는 쓰지 않는다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        stubPlace(PlacedPlanTask())
        val viewModel = viewModel(task("a", start = "12:00"))

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(15, 0)))
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        coVerify(exactly = 1) { eventRepository.setEventTime(any(), any(), any()) }
    }

    @Test
    fun `일정 쓰기가 실패하면 원래 자리로 돌리고 이유를 알리며 예상 밖 실패만 기록한다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()
        val failures = PlanCalendarWriteException.Reason.entries.map(::PlanCalendarWriteException) +
            SecurityException("permission") + IllegalStateException("provider")

        viewModel.sideEffect.test {
            failures.forEach { failure ->
                coEvery { eventRepository.setEventTime(any(), any(), any()) } throws failure
                viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))

                assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.DropFailed(shown.key, isEvent = true))
                assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
                assertThat(viewModel.state.pendingEvents).isEmpty()
                assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(10 * 60)
            }
        }
        verify(exactly = 1) { crashReporter.recordException(any()) }
        verify { crashReporter.recordException(failures.last()) }
    }

    @Test
    fun `사본이 놓은 시각을 싣기 전에 일정을 되돌려도 블록이 원래 자리로 돌아온다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

            viewModel.handleIntent(PlanContract.Intent.Undo(1))
            expectNoEvents()
        }
        coVerify { eventRepository.setEventTime(shown.ref, shown.beginMillis, shown.endMillis) }
        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(10 * 60)
    }

    @Test
    fun `일정 되돌리기 쓰기가 실패하면 놓은 자리에 두고 되돌리지 못했다고 알리며 권한 실패는 기록하지 않는다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()
        val failures = listOf(PlanCalendarWriteException(PlanCalendarWriteException.Reason.EVENT_MISSING), SecurityException("permission"))

        viewModel.sideEffect.test {
            failures.forEachIndexed { index, failure ->
                coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
                val hour = 14 + index
                viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(hour, 0)))
                assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowUndo::class.java)

                coEvery { eventRepository.setEventTime(any(), any(), any()) } throws failure
                viewModel.handleIntent(PlanContract.Intent.Undo(index + 1L))

                assertThat(awaitItem()).isEqualTo(PlanContract.SideEffect.UndoFailed)
                assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(hour * 60)
            }
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `반복 회차를 옮긴 뒤 사본이 따라오기 전에 다시 옮기면 쓰기가 돌려준 예외 회차에 쓴다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        val exception = PlanCalendarEventRef(eventId = 9, originalStartMillis = shown.originalStartMillis, originalEventId = 1)
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns exception
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        viewModel.handleIntent(PlanContract.Intent.ResizeEvent(shown.key, LocalTime.of(14, 0), 90))

        coVerify { eventRepository.setEventTime(exception, millis("${DAY}T14:00"), millis("${DAY}T15:30")) }
    }

    @Test
    fun `첫 쓰기 도중에는 다시 끌 수 없고 완료 뒤 예외 회차에 쓴다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        val exception = PlanCalendarEventRef(9, shown.originalStartMillis, 1)
        val firstWrite = CompletableDeferred<PlanCalendarEventRef>()
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(shown.ref, any(), any()) } coAnswers { firstWrite.await() }
        coEvery { eventRepository.setEventTime(exception, any(), any()) } returns exception
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(15, 0)))

        coVerify(exactly = 1) { eventRepository.setEventTime(shown.ref, any(), any()) }
        coVerify(exactly = 0) { eventRepository.setEventTime(exception, any(), any()) }
        assertThat(viewModel.eventBlocks.single().isDraggable).isFalse()
        firstWrite.complete(exception)
        assertThat(viewModel.eventBlocks.single().isDraggable).isTrue()
        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(15, 0)))

        coVerify(exactly = 1) { eventRepository.setEventTime(exception, millis("${DAY}T15:00"), millis("${DAY}T16:00")) }
    }

    @Test
    fun `예외 회차가 사본에 들어온 뒤에도 실행 취소 시 블록을 즉시 되돌린다`() {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        val moved = event(9, "${DAY}T14:00", "${DAY}T15:00", originalStartMillis = shown.originalStartMillis)
            .copy(originalEventId = shown.eventId)
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns moved.ref
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        eventFlow(DAY).value = listOf(moved)
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(10 * 60)
        coVerify { eventRepository.setEventTime(moved.ref, shown.beginMillis, shown.endMillis) }
    }

    @Test
    fun `자정 전에 끝나도록 이동을 제한하고 일정 시트에 이동 시각을 보인다`() {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(23, 45)))
        viewModel.handleIntent(PlanContract.Intent.OpenEvent(shown.key))

        assertThat(viewModel.eventBlocks.single().isDraggable).isTrue()
        assertThat(viewModel.state.openEvent?.start).isEqualTo(DAY.atTime(23, 0))
        coVerify { eventRepository.setEventTime(shown.ref, millis("${DAY}T23:00"), millis("${DAY.plusDays(1)}T00:00")) }
    }

    @Test
    fun `서머타임이 끝나는 구간의 일정을 옮겨도 실제 길이를 보존한다`() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            val day = LocalDate.of(2026, 11, 1)
            val shown = event(1, "${day}T01:30", "${day}T02:30")
            eventFlow(day).value = listOf(shown)
            coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
            val viewModel = viewModel()
            viewModel.handleIntent(PlanContract.Intent.SelectDay(day))

            viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(10, 0)))

            coVerify { eventRepository.setEventTime(shown.ref, millis("${day}T10:00"), millis("${day}T12:00")) }
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun `이어서 옮긴 일정의 쓰기가 실패하면 직전에 놓은 자리로 돌아간다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        coEvery { eventRepository.setEventTime(any(), any(), any()) } throws PlanCalendarWriteException(PlanCalendarWriteException.Reason.SYNC_OFF)
        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(15, 0)))

        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(14 * 60)
    }

    @Test
    fun `사본이 놓은 시각을 실은 뒤 되돌리기가 실패하면 대기 값을 남기지 않아 다른 앱의 변경이 보인다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        eventFlow(DAY).value = listOf(event(1, "${DAY}T14:00", "${DAY}T15:00", originalStartMillis = shown.originalStartMillis))
        coEvery { eventRepository.setEventTime(any(), any(), any()) } throws SecurityException("permission")
        viewModel.handleIntent(PlanContract.Intent.Undo(1))

        assertThat(viewModel.state.pendingEvents).isEmpty()
        eventFlow(DAY).value = listOf(event(1, "${DAY}T16:00", "${DAY}T17:00", originalStartMillis = shown.originalStartMillis))
        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(16 * 60)
    }

    @Test
    fun `서머타임으로 없는 시각에 놓으면 밀린 시작에서 길이를 재어 쓰고 그 자리에 그린다`() = runTest {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            val day = LocalDate.of(2026, 3, 8)
            val shown = event(1, "${day}T10:00", "${day}T11:00")
            eventFlow(day).value = listOf(shown)
            coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
            val viewModel = viewModel()
            viewModel.handleIntent(PlanContract.Intent.SelectDay(day))

            viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(2, 30)))

            coVerify { eventRepository.setEventTime(shown.ref, millis("${day}T03:30"), millis("${day}T04:30")) }
            assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(3 * 60 + 30)
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun `읽기 전용 캘린더의 일정은 끌거나 고르지 못하고 길게 누르면 옮길 수 없다고 알린다`() = runTest {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00", isWritable = false)
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()

        val block = viewModel.eventBlocks.single()
        assertThat(block.isDraggable).isFalse()
        assertThat(block.isSelectable).isFalse()
        assertThat(block.event?.isReadOnly).isTrue()
        viewModel.sideEffect.test {
            viewModel.handleIntent(PlanContract.Intent.PressReadOnlyEvent)
            assertThat(awaitItem()).isInstanceOf(PlanContract.SideEffect.ShowMessage::class.java)
        }
    }

    @Test
    fun `고른 날 안에서 시작하고 끝나지 않는 일정은 끌지 못한다`() {
        val crossing = event(1, "${DAY}T23:00", "${DAY.plusDays(1)}T01:00")
        val inDay = event(2, "${DAY}T10:00", "${DAY.plusDays(1)}T00:00")
        eventFlow(DAY).value = listOf(crossing, inDay)
        eventFlow(DAY.plusDays(1)).value = listOf(crossing)
        val viewModel = viewModel()

        assertThat(viewModel.eventBlocks.single { it.id == crossing.key }.isDraggable).isFalse()
        assertThat(viewModel.eventBlocks.single { it.id == inDay.key }.isDraggable).isTrue()

        viewModel.handleIntent(PlanContract.Intent.SelectDay(DAY.plusDays(1)))

        assertThat(viewModel.eventBlocks.single().isSelectable).isFalse()
    }

    @Test
    fun `놓은 일정은 사본이 같은 시각을 실을 때까지 놓은 자리에 두고, 회차 키가 바뀌어도 대기 값을 뺀다`() {
        val shown = event(1, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        coEvery { eventRepository.setEventTime(any(), any(), any()) } returns shown.ref
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(14, 0)))
        eventFlow(DAY).value = listOf(shown.copy(title = "renamed"))
        assertThat(viewModel.eventBlocks.single().startMinute).isEqualTo(14 * 60)

        eventFlow(DAY).value = listOf(event(1, "${DAY}T14:00", "${DAY}T15:00", originalStartMillis = shown.originalStartMillis))
        assertThat(viewModel.state.pendingEvents).isEmpty()

        viewModel.handleIntent(PlanContract.Intent.DropEvent(shown.key, LocalTime.of(16, 0)))
        eventFlow(DAY).value = listOf(event(9, "${DAY}T16:00", "${DAY}T17:00"))
        assertThat(viewModel.state.pendingEvents).isEmpty()
    }

    @Test
    fun `연동을 끌 때 남긴 회차는 그리기만 하고 눌러도 시트가 열리지 않는다`() {
        val retained = event(7, "${DAY}T10:00", "${DAY}T11:00").copy(isRetained = true)
        eventFlow(DAY).value = listOf(retained)
        val viewModel = viewModel()

        viewModel.handleIntent(PlanContract.Intent.OpenEvent(retained.key))

        assertThat(viewModel.eventBlocks.map { it.event?.event }).containsExactly(retained)
        assertThat(viewModel.state.openEventKey).isNull()
    }

    @Test
    fun `연동을 끌 때 남긴 회차는 끌거나 고르지 못하고 길게 눌러도 안내하지 않으며 쓰지 않는다`() {
        val retained = event(7, "${DAY}T10:00", "${DAY}T11:00", isWritable = false).copy(isRetained = true)
        eventFlow(DAY).value = listOf(retained)
        val viewModel = viewModel()

        val block = viewModel.eventBlocks.single()
        assertThat(block.isDraggable).isFalse()
        assertThat(block.isSelectable).isFalse()
        assertThat(block.event?.isReadOnly).isFalse()
        viewModel.handleIntent(PlanContract.Intent.DropEvent(retained.key, LocalTime.of(14, 0)))
        coVerify(exactly = 0) { eventRepository.setEventTime(any(), any(), any()) }
    }

    @Test
    fun `외부 요청이 오면 열린 일정 시트를 닫는다`() {
        val shown = event(7, "${DAY}T10:00", "${DAY}T11:00")
        eventFlow(DAY).value = listOf(shown)
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.OpenEvent(shown.key))

        viewModel.onExternalRequest(PlanRequest.ShowToday("r1"))

        assertThat(viewModel.state.openEventKey).isNull()
    }

    @Test
    fun `나중에 시작하는 일정과 겹치게 놓은 할 일은 저장 전후 모두 일정보다 앞 칸이다`() {
        val future = LocalDate.of(2099, 1, 5)
        dayFlow(future).value = listOf(task("a", order = 0, plannedFor = future))
        eventFlow(future).value = listOf(event(1, "${future}T10:00", "${future}T11:00"))
        val viewModel = viewModel()
        viewModel.handleIntent(PlanContract.Intent.SelectDay(future))
        holdWrite()

        viewModel.handleIntent(PlanContract.Intent.DropTask("a", LocalTime.of(10, 0)))

        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.eventBlocks.single().column).isEqualTo(1)

        dayFlow(future).value = listOf(
            task("a", start = "10:00", order = 0, plannedFor = future, droppedAt = Instant.now().toUtcIsoMillis()),
        )

        assertThat(viewModel.state.pendingStarts).isEmpty()
        assertThat(viewModel.block("a").column).isEqualTo(0)
        assertThat(viewModel.eventBlocks.single().column).isEqualTo(1)
    }

    // 종일 일정의 시각은 UTC 날짜의 0시이고, 그 밖의 일정은 기기 시간대의 벽시계다.
    private fun event(
        id: Long,
        start: String,
        end: String,
        allDay: Boolean = false,
        isWritable: Boolean = true,
        originalStartMillis: Long? = null,
    ): PlanCalendarEvent {
        val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
        val startAt = LocalDateTime.parse(start)
        val endAt = LocalDateTime.parse(end)
        val beginMillis = startAt.atZone(zone).toInstant().toEpochMilli()
        return PlanCalendarEvent(
            eventId = id,
            originalStartMillis = originalStartMillis ?: beginMillis,
            originalEventId = null,
            beginMillis = beginMillis,
            endMillis = endAt.atZone(zone).toInstant().toEpochMilli(),
            start = startAt,
            end = endAt,
            isAllDay = allDay,
            title = "e$id",
            location = null,
            description = null,
            color = null,
            isWritable = isWritable,
            isRecurring = false,
        )
    }

    private fun millis(at: String): Long = LocalDateTime.parse(at).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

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
        droppedAt: String? = null,
        importance: Int? = null,
        sortOrder: Long = 1024,
        remindAt: Instant? = null,
    ) = PlanTask(
        id = id,
        title = id,
        plannedFor = plannedFor,
        startTime = start?.let(LocalTime::parse),
        remindAt = remindAt,
        estimatedMinutes = estimated,
        subtaskMinutesSum = subtaskMinutes,
        isSample = isSample,
        createdAt = "2026-10-01T00:00:0$order.000Z",
        droppedAt = droppedAt,
        isDone = isDone,
        importance = importance,
        sortOrder = sortOrder,
        subtasks = List(subtasks) { index ->
            subtask("$id-s$index", isDone = index < completedSubtasks, estimated = null)
        },
    )
}
