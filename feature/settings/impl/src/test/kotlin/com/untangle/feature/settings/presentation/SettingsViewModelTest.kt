package com.untangle.feature.settings.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.AccountRepository
import com.untangle.feature.settings.domain.repository.ReportRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val reportRepository: ReportRepository = mockk()
    private val accountRepository: AccountRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = SettingsViewModel(
        reportRepository = reportRepository,
        accountRepository = accountRepository,
        analytics = analytics,
    )

    @Test
    fun `캘린더 연결 행은 연결 화면 열기를 알린다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.NavigateToCalendarLink)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateToCalendarLink)
    }

    @Test
    fun `개인정보 처리 행은 개인정보 처리 열기를 알린다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.NavigateToPrivacy)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateToPrivacy)
    }

    @Test
    fun `계정 삭제 중에는 뒤로가기가 수용되지 않는다`() = runTest {
        coEvery { accountRepository.deleteAccount() } coAnswers { awaitCancellation() }
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.DeleteAccount)
        vm.handleIntent(SettingsContract.Intent.Back)

        assertThat(vm.uiState.value.isDeletingAccount).isTrue()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `삭제 중이 아니면 뒤로가기가 전달된다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.Back)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateBack)
    }

    @Test
    fun `피드백 전송 성공이 확정된 뒤 원문 없이 유형과 입력 길이만 기록한다`() = runTest {
        val response = CompletableDeferred<Unit>()
        val content = "개인적인 피드백 내용"
        coEvery { reportRepository.submit(ReportType.INCOMPLETE_RESPONSE, content) } coAnswers {
            response.await()
        }
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(SettingsContract.Intent.OpenReportSheet)

        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = 1, detailText = content))

        assertThat(vm.uiState.value.isReportSheetOpen).isFalse()
        assertThat(effects).isEmpty()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        response.complete(Unit)

        verify(exactly = 1) {
            analytics.logEvent(
                "feedback_sent",
                mapOf("source" to "settings", "type" to "incomplete_response", "text_length" to content.length),
            )
        }
        assertThat(effects.single()).isInstanceOf(SettingsContract.SideEffect.ShowMessage::class.java)
    }

    @Test
    fun `피드백 전송 실패는 성공 이벤트를 남기지 않고 결과 메시지를 전달한다`() = runTest {
        coEvery { reportRepository.submit(any(), any()) } throws IOException()
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = 0, detailText = "피드백"))

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        assertThat(effects.single()).isInstanceOf(SettingsContract.SideEffect.ShowMessage::class.java)
    }

    @Test
    fun `긴 피드백 성공은 전송 한도인 이천 자까지만 기록하고 저장소 입력은 보존한다`() = runTest {
        val content = "  ${"가".repeat(2100)}  "
        coEvery { reportRepository.submit(ReportType.OTHER, content) } returns Unit
        val vm = viewModel()

        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = 3, detailText = content))

        coVerify(exactly = 1) { reportRepository.submit(ReportType.OTHER, content) }
        verify(exactly = 1) {
            analytics.logEvent(
                "feedback_sent",
                mapOf("source" to "settings", "type" to "other", "text_length" to 2000),
            )
        }
    }

    @Test
    fun `입력 길이는 바깥 공백을 빼고 세며 공백만 있으면 폴백 코드 대신 영을 기록한다`() = runTest {
        coEvery { reportRepository.submit(any(), any()) } returns Unit
        val vm = viewModel()

        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = 3, detailText = "  의견  "))
        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = 3, detailText = "  \n  "))

        verify(exactly = 1) {
            analytics.logEvent(
                "feedback_sent",
                mapOf("source" to "settings", "type" to "other", "text_length" to 2),
            )
        }
        verify(exactly = 1) {
            analytics.logEvent(
                "feedback_sent",
                mapOf("source" to "settings", "type" to "other", "text_length" to 0),
            )
        }
    }

    @Test
    fun `유형 선택은 고정된 wire 값으로 기록하고 내용 생략은 길이 영이다`() = runTest {
        coEvery { reportRepository.submit(any(), any()) } returns Unit
        val vm = viewModel()

        listOf("inaccurate", "incomplete_response", "content_report", "other").forEachIndexed { index, type ->
            vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = index, detailText = null))

            verify(exactly = 1) {
                analytics.logEvent(
                    "feedback_sent",
                    mapOf("source" to "settings", "type" to type, "text_length" to 0),
                )
            }
        }
        coVerify(exactly = 4) { reportRepository.submit(any(), "") }
    }

    @Test
    fun `잘못된 유형 인덱스는 실제 전송하는 기타 유형으로 기록한다`() = runTest {
        coEvery { reportRepository.submit(ReportType.OTHER, "") } returns Unit
        val vm = viewModel()

        vm.handleIntent(SettingsContract.Intent.SubmitFeedback(typeIndex = -1, detailText = null))

        verify(exactly = 1) {
            analytics.logEvent(
                "feedback_sent",
                mapOf("source" to "settings", "type" to "other", "text_length" to 0),
            )
        }
    }

    @Test
    fun `문의 탭만 문의 이벤트를 기록한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(SettingsContract.Intent.OpenReportSheet)
        vm.handleIntent(SettingsContract.Intent.CloseReportSheet)
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        vm.handleIntent(SettingsContract.Intent.ContactTapped)

        verify(exactly = 1) { analytics.logEvent("settings_contact_tapped", emptyMap()) }
        coVerify(exactly = 0) { reportRepository.submit(any(), any()) }
    }

    @Test
    fun `삭제 실패는 진행 상태를 풀고 재시도를 허용한다`() = runTest {
        coEvery { accountRepository.deleteAccount() } throws IOException()
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.DeleteAccount)
        assertThat(vm.uiState.value.isDeletingAccount).isFalse()
        assertThat(effects.single()).isInstanceOf(SettingsContract.SideEffect.ShowMessage::class.java)
        vm.handleIntent(SettingsContract.Intent.DeleteAccount)

        coVerify(exactly = 2) { accountRepository.deleteAccount() }
    }

    private fun TestScope.collectSideEffects(vm: SettingsViewModel): List<SettingsContract.SideEffect> {
        val effects = mutableListOf<SettingsContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
