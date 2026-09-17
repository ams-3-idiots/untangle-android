package com.untangle.feature.timer.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.data.local.SessionLocalDataSource
import com.untangle.feature.timer.data.repository.FocusRecordRepository
import com.untangle.feature.timer.data.repository.SessionRepository
import com.untangle.feature.timer.data.repository.TaskRepository
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.FocusSegment
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.service.TimerCommands
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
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
    private val commands: TimerCommands = mockk(relaxed = true)
    private val sessionRepository = SessionRepository(SessionLocalDataSource())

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
        commands = commands,
    )

    /** 25분 포모를 0에서 시작시키고 [elapsed]만큼 흘려 보낸다. */
    private fun runningSession(elapsed: Long) {
        sessionRepository.set(
            TimerSession(
                mode = TimerMode.POMODORO,
                endsAtElapsed = 25 * MILLIS_PER_MINUTE,
                plannedMillis = 25 * MILLIS_PER_MINUTE,
                segment = FocusSegment(
                    sessionId = "s1",
                    rootTaskId = "t1",
                    startedAtElapsed = 0L,
                    startedAt = Instant.EPOCH,
                ),
            ),
            nowElapsed = 0L,
        )
        sessionRepository.tick(elapsed)
    }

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
    fun `초기화는 구간을 저장하지 않고 세션을 내린다`() = runTest {
        stored.value = task(subtask("s1"))
        val vm = viewModel()
        vm.handleIntent(TimerContract.Intent.Enter("t1"))
        runningSession(elapsed = 10 * MILLIS_PER_MINUTE)

        vm.handleIntent(TimerContract.Intent.BackToReady)

        coVerify(exactly = 0) { focusRecordRepository.save(any()) }
        verify { commands.finish() }
    }

    private fun TestScope.collectSideEffects(vm: TimerViewModel): List<TimerContract.SideEffect> {
        val effects = mutableListOf<TimerContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    private fun task(vararg subtasks: Subtask) =
        Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks.toList())

    private fun subtask(id: String, isDone: Boolean = false) =
        Subtask(id = id, title = id, isDone = isDone)
}
