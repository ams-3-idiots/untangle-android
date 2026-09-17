package com.untangle.feature.timer.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.data.local.SessionLocalDataSource
import com.untangle.feature.timer.data.repository.SessionRepository
import com.untangle.feature.timer.data.repository.TaskRepository
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.service.TimerCommands
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TimerViewModelTest {

    private val taskRepository: TaskRepository = mockk(relaxed = true)
    private val timerCommands: TimerCommands = mockk(relaxed = true)

    private val stored = MutableStateFlow<Task?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { taskRepository.observeTask("t1") } returns stored
        coEvery { taskRepository.setStatus(any(), any()) } answers {
            val id = firstArg<String>()
            val isDone = secondArg<Boolean>()
            stored.value = stored.value?.let { task ->
                task.copy(subtasks = task.subtasks.map { if (it.id == id) it.copy(isDone = isDone) else it })
            }
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = TimerViewModel(
        sessionRepository = SessionRepository(SessionLocalDataSource()),
        taskRepository = taskRepository,
        timerCommands = timerCommands,
    )

    @Test
    fun `체크한 하위 작업은 미완료 아래로 내려가고 나중에 체크한 것이 그중 위에 온다`() = runTest {
        stored.value = task(subtask("s0", isDone = true), subtask("s1"), subtask("s2"), subtask("s3"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))
        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s3"))

        // s0은 세션 전부터 완료라 체크 순서가 없어 맨 아래다.
        assertThat(vm.uiState.value.orderedSubtasks.map { it.id })
            .containsExactly("s2", "s3", "s1", "s0").inOrder()
    }

    @Test
    fun `체크를 해제하면 미완료 자리로 돌아온다`() = runTest {
        stored.value = task(subtask("s1"), subtask("s2"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))
        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        assertThat(vm.uiState.value.orderedSubtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(vm.uiState.value.checkedOrder).isEmpty()
    }

    @Test
    fun `완료하지 않고 끝내기는 할 일 상태를 바꾸지 않는다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.EndSession)

        coVerify(exactly = 0) { taskRepository.setStatus(any(), any()) }
        assertThat(effects).containsExactly(TimerContract.SideEffect.NavigateBack)
    }

    @Test
    fun `할 일 완료는 그 행을 done으로 쓴다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.CompleteTask)

        coVerify(exactly = 1) { taskRepository.setStatus("t1", true) }
        assertThat(effects).containsExactly(TimerContract.SideEffect.NavigateBack)
    }

    @Test
    fun `다섯 상태의 표본은 각 phase를 가리킨다`() {
        assertThat(states.map { it.phase })
            .containsExactly(
                TimerPhase.READY,
                TimerPhase.RUNNING,
                TimerPhase.PAUSED,
                TimerPhase.FINISHED,
                TimerPhase.BREAK,
            )
            .inOrder()
    }

    @Test
    fun `우상단 완료 버튼은 준비 상태에만 있다`() {
        assertThat(states.map { it.isCompleteChipVisible })
            .containsExactly(true, false, false, false, false).inOrder()
    }

    @Test
    fun `숫자 아래 문구는 정지 상태에만 있다`() {
        assertThat(states.map { it.isPausedLabelVisible })
            .containsExactly(false, false, true, false, false).inOrder()
    }

    @Test
    fun `하위 작업 목록은 완료와 휴식에서 감춘다`() {
        assertThat(states.map { it.isSubtasksVisible })
            .containsExactly(true, true, true, false, false).inOrder()
    }

    @Test
    fun `초기화 확인은 흐른 시간이 1분에 이르렀을 때만 필요하다`() {
        val justBefore = TimerContract.State(session = session(), nowElapsed = 59_999L)

        // 표본 중 완료만 정한 시간 60초를 다 써 1분에 이르렀다.
        assertThat(states.map { it.isResetConfirmRequired })
            .containsExactly(false, false, false, true, false).inOrder()
        assertThat(justBefore.isResetConfirmRequired).isFalse()
    }

    @Test
    fun `경과 비율은 정한 시간에 대한 비율이고 정한 시간이 없으면 0이다`() {
        val quarter = TimerContract.State(session = session(), nowElapsed = 15_000L)
        val unbounded = TimerContract.State(session = session(plannedMillis = null), nowElapsed = 15_000L)

        assertThat(states.map { it.elapsedFraction }).containsExactly(0f, 0f, 0.5f, 1f, 0f).inOrder()
        assertThat(quarter.elapsedFraction).isEqualTo(0.25f)
        assertThat(unbounded.elapsedFraction).isEqualTo(0f)
    }

    private fun TestScope.collectSideEffects(vm: TimerViewModel): List<TimerContract.SideEffect> {
        val effects = mutableListOf<TimerContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    /** 정한 시간 60초·종료 60_000의 표본 — 경과 비율 기대값이 이 두 값에서 나온다. */
    private val states = listOf(
        TimerContract.State(),
        TimerContract.State(session = session(), nowElapsed = 0L),
        TimerContract.State(session = session(pausedAtElapsed = 30_000L), nowElapsed = 40_000L),
        TimerContract.State(session = session(), nowElapsed = 60_000L),
        TimerContract.State(session = session(mode = TimerMode.BREAK), nowElapsed = 0L),
    )

    private fun session(
        mode: TimerMode = TimerMode.POMODORO,
        pausedAtElapsed: Long? = null,
        plannedMillis: Long? = 60_000L,
    ) = TimerSession(
        id = "session",
        taskId = "t1",
        mode = mode,
        endsAtElapsed = 60_000L,
        pausedAtElapsed = pausedAtElapsed,
        startedAt = Instant.EPOCH,
        plannedMillis = plannedMillis,
    )

    private fun task(vararg subtasks: Subtask) =
        Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks.toList())

    private fun subtask(id: String, isDone: Boolean = false) =
        Subtask(id = id, title = id, isDone = isDone)
}
