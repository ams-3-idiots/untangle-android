package com.untangle.feature.settings.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.model.LinkedCalendar
import com.untangle.feature.settings.domain.repository.AccountRepository
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import com.untangle.feature.settings.domain.repository.ReportRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val reportRepository: ReportRepository = mockk()
    private val accountRepository: AccountRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val linkedCalendar = MutableStateFlow<LinkedCalendar?>(null)
    private val calendarLinkRepository: CalendarLinkRepository = mockk {
        every { observeLinkedCalendar() } returns linkedCalendar
    }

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
        calendarLinkRepository = calendarLinkRepository,
        analytics = analytics,
    )

    @Test
    fun `꺼진 연동을 켜면 안내 화면부터 시작하는 연동 화면으로 간다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.CalendarLinkToggled(checked = true, isOnline = false))

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateToCalendarLink(changeCalendar = false))
    }

    @Test
    fun `켜진 연동의 항목을 누르면 캘린더 바꾸기로 간다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.ChangeCalendar)

        assertThat(effects).containsExactly(SettingsContract.SideEffect.NavigateToCalendarLink(changeCalendar = true))
    }

    @Test
    fun `토글은 연결한 캘린더를 관찰해 켜지고 끄는 처리가 성공한 뒤에 꺼진다`() = runTest {
        linkedCalendar.value = LINKED
        coEvery { calendarLinkRepository.unlink() } coAnswers { linkedCalendar.value = null }
        val vm = viewModel()
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(LINKED)

        vm.handleIntent(SettingsContract.Intent.CalendarLinkToggled(checked = false, isOnline = true))

        coVerify(exactly = 1) { calendarLinkRepository.unlink() }
        assertThat(vm.uiState.value.linkedCalendar).isNull()
    }

    @Test
    fun `오프라인에서 끄면 처리를 부르지 않고 안내하며 토글은 그대로다`() = runTest {
        linkedCalendar.value = LINKED
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.CalendarLinkToggled(checked = false, isOnline = false))

        coVerify(exactly = 0) { calendarLinkRepository.unlink() }
        assertThat(effects.single()).isInstanceOf(SettingsContract.SideEffect.ShowMessage::class.java)
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(LINKED)
    }

    @Test
    fun `끄는 처리가 실패하면 다시 시도하라고 안내하고 토글은 켜진 채다`() = runTest {
        linkedCalendar.value = LINKED
        coEvery { calendarLinkRepository.unlink() } throws IOException("disk")
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(SettingsContract.Intent.CalendarLinkToggled(checked = false, isOnline = true))

        assertThat(effects.single()).isInstanceOf(SettingsContract.SideEffect.ShowMessage::class.java)
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(LINKED)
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

    private companion object {
        val LINKED = LinkedCalendar(id = 7, accountName = "me@example.com", displayName = "내 캘린더")
    }
}
