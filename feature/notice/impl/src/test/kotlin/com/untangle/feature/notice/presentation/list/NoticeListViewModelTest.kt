package com.untangle.feature.notice.presentation.list

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.Source
import com.untangle.feature.notice.api.NoticeRequest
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.CancellationException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoticeListViewModelTest {

    private val noticeRepository: NoticeRepository = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private lateinit var storedNotices: MutableStateFlow<List<Notice>>
    private lateinit var fetchResult: CompletableDeferred<List<Notice>>

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        storedNotices = MutableStateFlow(emptyList())
        fetchResult = CompletableDeferred()
        every { noticeRepository.observeNotices() } returns storedNotices
        coEvery { noticeRepository.fetchNotices() } coAnswers { fetchResult.await() }
        coEvery { noticeRepository.markRead(any()) } just Runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `저장된 소식이 없고 가져오는 중이면 로딩을 표시한다`() = runTest {
        val vm = viewModel()

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Loading)
    }

    @Test
    fun `저장된 소식이 있으면 가져오는 중에도 최신순 목록을 표시한다`() = runTest {
        val older = notice(id = "older", createdAt = "2026-09-28T15:30:00Z")
        val newer = notice(id = "newer", createdAt = "2026-09-29T15:30:00Z")
        storedNotices.value = listOf(older, newer)

        val vm = viewModel()

        assertThat(vm.uiState.value.content).isEqualTo(
            NoticeListContract.Content.Notices(listOf(newer, older)),
        )
    }

    @Test
    fun `처음 가져오기에 실패하면 오류를 표시한다`() = runTest {
        val vm = viewModel()

        fetchResult.completeExceptionally(IllegalStateException("network"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Error)
    }

    @Test
    fun `저장된 소식이 있으면 새로 가져오기에 실패해도 목록을 표시한다`() = runTest {
        val cached = notice()
        storedNotices.value = listOf(cached)
        val vm = viewModel()

        fetchResult.completeExceptionally(IllegalStateException("network"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Notices(listOf(cached)))
    }

    @Test
    fun `저장된 소식이 없고 가져오기에 성공하면 빈 상태를 표시한다`() = runTest {
        val vm = viewModel()

        fetchResult.complete(emptyList())
        advanceUntilIdle()

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Empty)
    }

    @Test
    fun `빈 목록을 받은 뒤 다시 가져오기에 실패하면 오류를 표시한다`() = runTest {
        val vm = viewModel()
        fetchResult.complete(emptyList())
        advanceUntilIdle()
        fetchResult = CompletableDeferred()
        vm.handleIntent(NoticeListContract.Intent.Retry)

        fetchResult.completeExceptionally(IllegalStateException("network"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Error)
    }

    @Test
    fun `빈 목록을 받은 뒤 다시 가져오는 동안에는 로딩을 표시한다`() = runTest {
        val vm = viewModel()
        fetchResult.complete(emptyList())
        advanceUntilIdle()
        fetchResult = CompletableDeferred()

        vm.handleIntent(NoticeListContract.Intent.Retry)

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Loading)
    }

    @Test
    fun `오류에서 다시 시도하면 로딩으로 돌아가고 다시 가져온다`() = runTest {
        val vm = viewModel()
        fetchResult.completeExceptionally(IllegalStateException("network"))
        advanceUntilIdle()
        fetchResult = CompletableDeferred()

        vm.handleIntent(NoticeListContract.Intent.Retry)

        assertThat(vm.uiState.value.content)
            .isEqualTo(NoticeListContract.Content.Loading)
        coVerify(exactly = 2) { noticeRepository.fetchNotices() }
    }

    @Test
    fun `공백과 줄바꿈을 포함해 150자인 소식은 목록에서 펼치고 읽음으로 저장한다`() = runTest {
        val shortNotice = notice(
            body = "a".repeat(148) + " \n",
        )
        storedNotices.value = listOf(shortNotice)
        val vm = viewModel()

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(shortNotice.id)
        val displayed = (vm.uiState.value.content as NoticeListContract.Content.Notices).items.single()
        assertThat(displayed.isRead).isTrue()
        coVerify(exactly = 1) { noticeRepository.markRead(shortNotice.id) }
    }

    @Test
    fun `짧은 글과 사진 있는 긴 글은 서로 독립적으로 펼치고 접는다`() = runTest {
        val first = notice(id = "first")
        val second = notice(id = "second", body = "긴 본문".repeat(100), imageUrl = "https://example.com/notice.png")
        storedNotices.value = listOf(first, second)
        val vm = viewModel()

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(first.id))
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(second.id))
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(first.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(second.id)
        coVerify(exactly = 1) { noticeRepository.markRead(first.id) }
        coVerify(exactly = 1) { noticeRepository.markRead(second.id) }
    }

    @Test
    fun `펼친 소식의 본문과 사진이 갱신돼도 같은 id의 펼침을 유지한다`() = runTest {
        val shortNotice = notice()
        storedNotices.value = listOf(shortNotice)
        val vm = viewModel()
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        storedNotices.value = listOf(shortNotice.copy(body = "a".repeat(151), imageUrl = "https://example.com/notice.png"))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(shortNotice.id)
    }

    @Test
    fun `읽음 저장 실패는 기록하고 펼친 목록을 유지한다`() = runTest {
        val failure = IllegalStateException("disk")
        val shortNotice = notice()
        storedNotices.value = listOf(shortNotice)
        coEvery { noticeRepository.markRead(shortNotice.id) } throws failure
        val vm = viewModel()

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(shortNotice.id)
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `읽음 저장 실패 뒤 안 읽은 저장값이 다시 방출돼도 화면에서는 읽음으로 유지한다`() = runTest {
        val shortNotice = notice()
        storedNotices.value = listOf(shortNotice)
        coEvery { noticeRepository.markRead(shortNotice.id) } throws IllegalStateException("disk")
        val vm = viewModel()
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        storedNotices.value = listOf(shortNotice.copy(title = "갱신된 제목"))

        val displayed = (vm.uiState.value.content as NoticeListContract.Content.Notices).items.single()
        assertThat(displayed.isRead).isTrue()
    }

    @Test
    fun `읽음 저장 취소는 실패로 기록하지 않는다`() = runTest {
        val shortNotice = notice()
        storedNotices.value = listOf(shortNotice)
        coEvery { noticeRepository.markRead(shortNotice.id) } throws CancellationException("cancel")
        val vm = viewModel()

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun `사용자가 한 글자로 보는 이모지 150개는 목록에서 펼친다`() = runTest {
        val familyEmoji = "👨‍👩‍👧‍👦"
        val shortNotice = notice(body = familyEmoji.repeat(150))
        storedNotices.value = listOf(shortNotice)
        val vm = viewModel()

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(shortNotice.id)
    }

    @Test
    fun `이모지 151개도 목록에서 펼치고 읽음으로 저장한다`() = runTest {
        val familyEmoji = "👨‍👩‍👧‍👦"
        val longNotice = notice(body = familyEmoji.repeat(151))
        storedNotices.value = listOf(longNotice)
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(longNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(longNotice.id)
        assertThat(effects).isEmpty()
        coVerify(exactly = 1) { noticeRepository.markRead(longNotice.id) }
    }

    @Test
    fun `본문이 151자여도 목록에서 펼치고 읽음으로 저장한다`() = runTest {
        val longNotice = notice(body = "a".repeat(151))
        storedNotices.value = listOf(longNotice)
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(longNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(longNotice.id)
        assertThat(effects).isEmpty()
        assertThat(vm.uiState.value.notices.single().isRead).isTrue()
        coVerify(exactly = 1) { noticeRepository.markRead(longNotice.id) }
    }

    @Test
    fun `이미지가 있는 소식도 목록에서 펼치고 읽음으로 저장한다`() = runTest {
        val imageNotice = notice(imageUrl = "https://example.com/notice.png")
        storedNotices.value = listOf(imageNotice)
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(imageNotice.id))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(imageNotice.id)
        assertThat(effects).isEmpty()
        assertThat(vm.uiState.value.notices.single().isRead).isTrue()
        coVerify(exactly = 1) { noticeRepository.markRead(imageNotice.id) }
    }

    @Test
    fun `화면을 다시 만들면 펼침 상태를 복원하지 않는다`() = runTest {
        val shortNotice = notice()
        storedNotices.value = listOf(shortNotice)
        val first = viewModel()
        first.handleIntent(NoticeListContract.Intent.NoticeTapped(shortNotice.id))

        val recreated = viewModel()

        assertThat(first.uiState.value.expandedNoticeIds).containsExactly(shortNotice.id)
        assertThat(recreated.uiState.value.expandedNoticeIds).isEmpty()
    }

    @Test
    fun `저장 목록에서 사라진 id만 펼침 상태에서 제거한다`() = runTest {
        val first = notice(id = "first")
        val second = notice(id = "second", body = "a".repeat(200))
        storedNotices.value = listOf(first, second)
        val vm = viewModel()
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(first.id))
        vm.handleIntent(NoticeListContract.Intent.NoticeTapped(second.id))

        storedNotices.value = listOf(second.copy(title = "수정된 제목"))

        assertThat(vm.uiState.value.expandedNoticeIds).containsExactly(second.id)
        assertThat(vm.uiState.value.notices.single().title).isEqualTo("수정된 제목")
    }

    @Test
    fun `뒤로가기는 호스트로 전달된다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NoticeListContract.Intent.Back)

        assertThat(effects).containsExactly(NoticeListContract.SideEffect.NavigateBack)
    }

    @Test
    fun `푸시 요청은 id 당 한 번만 push_opened 를 campaign_type 과 notification_id 로 찍고 새 id 는 다시 찍는다`() = runTest {
        val savedStateHandle = SavedStateHandle()
        val vm = viewModel(savedStateHandle)
        val request = NoticeRequest("r1", Source.Push("personal_notice", "n1"))

        vm.onExternalRequest(request)
        vm.onExternalRequest(request)
        viewModel(savedStateHandle).onExternalRequest(request)
        verify(exactly = 1) { analyticsHelper.logEvent("push_opened", mapOf("campaign_type" to "personal_notice", "notification_id" to "n1")) }

        vm.onExternalRequest(request.copy(id = "r2"))
        verify(exactly = 2) { analyticsHelper.logEvent("push_opened", mapOf("campaign_type" to "personal_notice", "notification_id" to "n1")) }
    }

    @Test
    fun `새 푸시 요청 id 는 소식을 다시 가져오고 같은 id 는 다시 가져오지 않는다`() = runTest {
        val vm = viewModel()
        val request = NoticeRequest("r1", Source.Push("personal_notice", "n1"))
        coVerify(exactly = 1) { noticeRepository.fetchNotices() }

        vm.onExternalRequest(request)
        coVerify(exactly = 2) { noticeRepository.fetchNotices() }

        vm.onExternalRequest(request)
        coVerify(exactly = 2) { noticeRepository.fetchNotices() }
    }

    @Test
    fun `가져오는 중에 다시 가져오면 앞 요청은 취소되고 마지막 응답만 반영된다`() = runTest {
        val vm = viewModel()
        val first = fetchResult
        fetchResult = CompletableDeferred()

        vm.onExternalRequest(NoticeRequest("r1", Source.Push("personal_notice", "n1")))
        first.completeExceptionally(IllegalStateException("network"))
        advanceUntilIdle()
        assertThat(vm.uiState.value.content).isEqualTo(NoticeListContract.Content.Loading)

        fetchResult.complete(emptyList())
        advanceUntilIdle()
        assertThat(vm.uiState.value.content).isEqualTo(NoticeListContract.Content.Empty)
    }

    @Test
    fun `푸시가 아닌 경로로 열리면 push_opened 를 찍지 않는다`() = runTest {
        viewModel()

        verify(exactly = 0) { analyticsHelper.logEvent(any(), any()) }
    }

    private fun viewModel(savedStateHandle: SavedStateHandle = SavedStateHandle()) =
        NoticeListViewModel(noticeRepository, crashReporter, analyticsHelper, savedStateHandle)

    private fun TestScope.collectSideEffects(
        vm: NoticeListViewModel,
    ): List<NoticeListContract.SideEffect> {
        val effects = mutableListOf<NoticeListContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    private fun notice(
        id: String = "notice-1",
        body: String = "본문",
        imageUrl: String? = null,
        createdAt: String = "2026-09-29T15:30:00Z",
    ) = Notice(
        id = id,
        title = "업데이트 소식",
        body = body,
        imageUrl = imageUrl,
        createdAt = Instant.parse(createdAt),
        isPersonal = false,
        isRead = false,
    )
}
