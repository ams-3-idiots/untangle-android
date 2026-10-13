package com.untangle.feature.notice.presentation.detail

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.repository.NoticeRepository
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.concurrent.CancellationException

@OptIn(ExperimentalCoroutinesApi::class)
class NoticeDetailViewModelTest {

    private val noticeRepository: NoticeRepository = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val stored = MutableStateFlow<Notice?>(notice())

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { noticeRepository.observeNotice("notice-1") } returns stored
        coEvery { noticeRepository.markRead(any()) } just Runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `저장된 소식을 열면 표시하고 읽음으로 한 번 저장한다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        assertThat(vm.uiState.value.notice).isEqualTo(stored.value)
        coVerify(exactly = 1) { noticeRepository.markRead("notice-1") }
    }

    @Test
    fun `읽음 상태가 다시 방출돼도 읽음 저장을 반복하지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        stored.value = notice(isRead = true)

        assertThat(vm.uiState.value.notice?.isRead).isTrue()
        coVerify(exactly = 1) { noticeRepository.markRead("notice-1") }
    }

    @Test
    fun `읽음 저장 대기 중 새 소식이 방출돼도 저장을 취소하지 않는다`() = runTest {
        val writeStarted = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        val writeCompleted = CompletableDeferred<Unit>()
        coEvery { noticeRepository.markRead("notice-1") } coAnswers {
            writeStarted.complete(Unit)
            releaseWrite.await()
            writeCompleted.complete(Unit)
            Unit
        }
        val vm = viewModel()
        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))
        assertThat(writeStarted.isCompleted).isTrue()

        val refreshed = notice().copy(title = "갱신된 소식")
        stored.value = refreshed
        releaseWrite.complete(Unit)
        runCurrent()

        assertThat(writeCompleted.isCompleted).isTrue()
        assertThat(vm.uiState.value.notice).isEqualTo(refreshed)
        coVerify(exactly = 1) { noticeRepository.markRead("notice-1") }
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `읽음 저장이 실패해도 소식을 표시하고 실패를 기록한다`() = runTest {
        val failure = IllegalStateException("disk")
        coEvery { noticeRepository.markRead("notice-1") } throws failure
        val vm = viewModel()

        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        assertThat(vm.uiState.value.notice).isEqualTo(stored.value)
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `읽음 저장 취소는 실패로 기록하지 않는다`() = runTest {
        coEvery { noticeRepository.markRead("notice-1") } throws CancellationException("cancel")
        val vm = viewModel()

        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `같은 소식으로 다시 진입해도 관찰을 중복하지 않는다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))
        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        verify(exactly = 1) { noticeRepository.observeNotice("notice-1") }
    }

    @Test
    fun `저장된 목록에 id가 없으면 상세 화면을 닫는다`() = runTest {
        stored.value = null
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        assertThat(effects).containsExactly(NoticeDetailContract.SideEffect.NavigateBack)
        coVerify(exactly = 0) { noticeRepository.markRead(any()) }
    }

    @Test
    fun `표시 중인 소식이 저장 목록에서 사라지면 상세 화면을 닫는다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(NoticeDetailContract.Intent.Enter("notice-1"))

        stored.value = null

        assertThat(effects).containsExactly(NoticeDetailContract.SideEffect.NavigateBack)
    }

    @Test
    fun `뒤로가기는 호스트로 전달된다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeDetailContract.Intent.Back)

        assertThat(effects).containsExactly(NoticeDetailContract.SideEffect.NavigateBack)
    }

    private fun viewModel() = NoticeDetailViewModel(noticeRepository, crashReporter)

    private fun TestScope.collectSideEffects(
        vm: NoticeDetailViewModel,
    ): List<NoticeDetailContract.SideEffect> {
        val effects = mutableListOf<NoticeDetailContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    private fun notice(isRead: Boolean = false) = Notice(
        id = "notice-1",
        title = "업데이트 소식",
        body = "본문",
        imageUrl = null,
        createdAt = Instant.parse("2026-09-29T15:30:00Z"),
        isPersonal = false,
        isRead = isRead,
    )
}
