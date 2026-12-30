package com.untangle.feature.timer.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.data.local.SessionLocalDataSource
import com.untangle.feature.timer.domain.repository.FocusRecordRepository
import com.untangle.feature.timer.data.repository.SessionRepositoryImpl
import com.untangle.feature.timer.domain.repository.TaskRepository
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.model.FocusSegment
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
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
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
    private val focusRecordRepository: FocusRecordRepository = mockk(relaxed = true)
    private val timerCommands: TimerCommands = mockk(relaxed = true)
    private val sessionRepository = SessionRepositoryImpl(SessionLocalDataSource())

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
        sessionRepository = sessionRepository,
        taskRepository = taskRepository,
        focusRecordRepository = focusRecordRepository,
        timerCommands = timerCommands,
    )

    /** 25분 포모를 0에서 시작시키고 [elapsed]만큼 흘려 보낸다. */
    private fun runningSession(elapsed: Long) {
        val planned = 25 * MILLIS_PER_MINUTE
        sessionRepository.set(
            session(plannedMillis = planned, anchorElapsed = planned),
            nowElapsed = 0L,
        )
        sessionRepository.tick(elapsed)
    }

    @Test
    fun `시작은 준비 상태에서 고른 모드로 들어간다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.Start)
        vm.handleIntent(TimerContract.Intent.PickMode(TimerMode.STOPWATCH))
        vm.handleIntent(TimerContract.Intent.Start)

        verify { timerCommands.start("t1", 25 * MILLIS_PER_MINUTE, TimerMode.POMODORO) }
        // 스톱워치에는 정한 시간이 없다.
        verify { timerCommands.start("t1", 0L, TimerMode.STOPWATCH) }
    }

    @Test
    fun `하위 작업 체크는 그 행을 done으로 쓴다`() = runTest {
        stored.value = task(subtask("s1"), subtask("s2"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        coVerify(exactly = 1) { taskRepository.setStatus("s1", true) }
    }

    @Test
    fun `체크를 풀면 그 행을 active로 쓴다`() = runTest {
        stored.value = task(subtask("s1", isDone = true), subtask("s2"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        coVerify(exactly = 1) { taskRepository.setStatus("s1", false) }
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
    fun `하위 작업을 체크하면 그 작업에 귀속된 구간이 저장되고 확정 지점이 옮겨진다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        val record = slot<FocusRecord>()
        coVerify(exactly = 1) { focusRecordRepository.save(capture(record)) }
        assertThat(record.captured.taskId).isEqualTo("s1")
        assertThat(record.captured.rootTaskId).isEqualTo("t1")
        assertThat(record.captured.seconds).isEqualTo(600)
        assertThat(sessionRepository.session.value?.segment?.startedAtElapsed)
            .isEqualTo(10 * MILLIS_PER_MINUTE)
    }

    @Test
    fun `확정한 구간의 끝 시각이 다음 구간의 시작 시각이 된다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        val record = slot<FocusRecord>()
        coVerify(exactly = 1) { focusRecordRepository.save(capture(record)) }
        assertThat(sessionRepository.session.value?.segment?.startedAt).isEqualTo(record.captured.endedAt)
    }

    @Test
    fun `체크를 푸는 경우에는 구간을 저장하지 않는다`() = runTest {
        stored.value = task(subtask("s1", isDone = true))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.ToggleSubtask("s1"))

        coVerify(exactly = 0) { focusRecordRepository.save(any()) }
    }

    @Test
    fun `완료하지 않고 끝내면 마지막 구간이 할 일 자신에게 귀속된다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.EndSession)

        val record = slot<FocusRecord>()
        coVerify(exactly = 1) { focusRecordRepository.save(capture(record)) }
        assertThat(record.captured.taskId).isEqualTo("t1")
        assertThat(record.captured.rootTaskId).isEqualTo("t1")
    }

    @Test
    fun `초기화도 마지막 구간을 할 일 자신에게 남기고 세션을 내린다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.BackToReady)

        val record = slot<FocusRecord>()
        coVerify(exactly = 1) { focusRecordRepository.save(capture(record)) }
        assertThat(record.captured.taskId).isEqualTo("t1")
        assertThat(record.captured.seconds).isEqualTo(600)
        verify { timerCommands.finish() }
    }

    @Test
    fun `휴식을 끝내면 남길 구간이 없어 아무것도 저장하지 않는다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        sessionRepository.set(session(mode = TimerMode.BREAK), nowElapsed = 0L)
        sessionRepository.tick(5 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.BackToReady)

        coVerify(exactly = 0) { focusRecordRepository.save(any()) }
        verify { timerCommands.finish() }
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
    fun `우상단 완료 버튼은 휴식과 시간 종료에만 없다`() {
        assertThat(states.map { it.isCompleteChipVisible })
            .containsExactly(true, true, true, false, false).inOrder()
    }

    @Test
    fun `화면 항상 켜짐 토글은 시간이 흐르는 상태에만 있다`() {
        assertThat(states.map { it.isKeepScreenOnToggleVisible })
            .containsExactly(false, true, true, false, true).inOrder()
    }

    @Test
    fun `화면 항상 켜짐은 누를 때마다 뒤집히고 그때마다 안내를 띄운다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(TimerContract.Intent.ToggleKeepScreenOn)
        assertThat(vm.uiState.value.isKeepScreenOn).isTrue()
        vm.handleIntent(TimerContract.Intent.ToggleKeepScreenOn)
        assertThat(vm.uiState.value.isKeepScreenOn).isFalse()

        assertThat(effects.filterIsInstance<TimerContract.SideEffect.ShowSnackbar>()).hasSize(2)
    }

    @Test
    fun `진행 중 할 일 완료는 지금까지의 구간을 할 일 자신에게 남긴다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.CompleteTask)

        val record = slot<FocusRecord>()
        coVerify(exactly = 1) { focusRecordRepository.save(capture(record)) }
        assertThat(record.captured.taskId).isEqualTo("t1")
        assertThat(record.captured.seconds).isEqualTo(600)
        coVerify(exactly = 1) { taskRepository.setStatus("t1", true) }
        verify { timerCommands.finish() }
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
    fun `포모의 경과 비율은 정한 시간에 대한 비율이고 정한 시간이 없으면 0이다`() {
        val quarter = TimerContract.State(session = session(), nowElapsed = 15_000L)
        val unbounded = TimerContract.State(session = session(plannedMillis = null), nowElapsed = 15_000L)

        assertThat(states.map { it.elapsedFraction }).containsExactly(0f, 0f, 0.5f, 1f, 0f).inOrder()
        assertThat(quarter.elapsedFraction).isEqualTo(0.25f)
        assertThat(unbounded.elapsedFraction).isEqualTo(0f)
    }

    @Test
    fun `물을 상태의 이탈 요청은 확인만 띄우고 세션을 건드리지 않는다`() = runTest {
        runningSession(elapsed = 3 * MILLIS_PER_MINUTE)
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(TimerContract.Intent.RequestExit)

        assertThat(vm.uiState.value.isExitDialogVisible).isTrue()
        assertThat(effects).isEmpty()
        verify(exactly = 0) { timerCommands.finish() }
    }

    @Test
    fun `묻지 않을 상태의 이탈 요청은 그대로 세션을 끝낸다`() = runTest {
        sessionRepository.set(session(mode = TimerMode.BREAK), nowElapsed = 0L)
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(TimerContract.Intent.RequestExit)

        assertThat(vm.uiState.value.isExitDialogVisible).isFalse()
        assertThat(effects).containsExactly(TimerContract.SideEffect.NavigateBack)
        verify { timerCommands.finish() }
    }

    @Test
    fun `확인을 물린 뒤에는 세션이 그대로 남는다`() = runTest {
        runningSession(elapsed = 3 * MILLIS_PER_MINUTE)
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.RequestExit)

        vm.handleIntent(TimerContract.Intent.DismissExitDialog)

        assertThat(vm.uiState.value.isExitDialogVisible).isFalse()
        assertThat(sessionRepository.session.value).isNotNull()
        verify(exactly = 0) { timerCommands.finish() }
    }

    @Test
    fun `저장 중 두 번째 종료 요청이 와도 집중 구간은 한 번만 저장한다`() = runTest {
        val saved = CompletableDeferred<Unit>()
        coEvery { focusRecordRepository.save(any()) } coAnswers { saved.await() }
        stored.value = task()
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)
        vm.handleIntent(TimerContract.Intent.BackToReady)
        vm.handleIntent(TimerContract.Intent.BackToReady)
        coVerify(exactly = 1) { focusRecordRepository.save(any()) }
        saved.complete(Unit)
        coVerify(exactly = 1) { focusRecordRepository.save(any()) }
    }

    @Test
    fun `자동 완료 전에 늦은 틱을 받아도 포모 목표를 넘어 기록하지 않는다`() = runTest {
        stored.value = task()
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        sessionRepository.set(session(), nowElapsed = 120_000)
        vm.handleIntent(TimerContract.Intent.BackToReady)
        coVerify(exactly = 1) { focusRecordRepository.save(match { it.seconds == 60 }) }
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
        anchorElapsed: Long = 60_000L,
    ) = TimerSession(
        mode = mode,
        anchorElapsed = anchorElapsed,
        pausedAtElapsed = pausedAtElapsed,
        plannedMillis = plannedMillis,
        // 휴식은 남길 구간이 없다.
        segment = FocusSegment(
            sessionId = "session",
            rootTaskId = "t1",
            startedAtElapsed = 0L,
            startedAt = Instant.EPOCH,
        ).takeIf { mode != TimerMode.BREAK },
    )

    private fun task(vararg subtasks: Subtask) =
        Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks.toList())

    private fun subtask(id: String, isDone: Boolean = false) =
        Subtask(id = id, title = id, isDone = isDone, completedAt = null)
}
