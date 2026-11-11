package com.untangle.feature.settings.presentation.calendar

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.SideEffect
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Step
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class CalendarLinkViewModelTest {

    private val calendarLinkRepository: CalendarLinkRepository = mockk(relaxUnitFun = true) {
        coEvery { linkedCalendarId() } returns null
        coEvery { loadCalendars() } returns listOf(GOOGLE_PRIMARY, GOOGLE_OTHER)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = CalendarLinkViewModel(calendarLinkRepository)

    @Test
    fun `켜기는 안내 화면에서 시작하고 연동하기를 누르기 전에는 권한을 요청하지 않는다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Start(changeCalendar = false))
        assertThat(vm.uiState.value.step).isEqualTo(Step.Consent)
        assertThat(effects).isEmpty()

        vm.handleIntent(Intent.Agree)
        assertThat(effects).containsExactly(SideEffect.RequestPermission)
    }

    @Test
    fun `권한 창이 떠 있는 동안 연동하기를 다시 눌러도 권한을 한 번만 요청한다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Start(changeCalendar = false))

        vm.handleIntent(Intent.Agree)
        vm.handleIntent(Intent.Agree)

        assertThat(effects).containsExactly(SideEffect.RequestPermission)
    }

    @Test
    fun `다시 보낸 시작은 흐름을 처음부터 다시 돌리지 않는다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Start(changeCalendar = true))
        vm.handleIntent(Intent.Start(changeCalendar = true))

        assertThat(effects).containsExactly(SideEffect.RequestPermission)
    }

    @Test
    fun `권한을 허락하면 캘린더 고르기가 뜬다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(Intent.Start(changeCalendar = false))
        vm.handleIntent(Intent.Agree)

        vm.handleIntent(Intent.PermissionResult(granted = true, canAskAgain = true))

        assertThat(vm.uiState.value.step).isEqualTo(Step.Picker)
        assertThat(vm.uiState.value.calendars).containsExactly(GOOGLE_PRIMARY, GOOGLE_OTHER).inOrder()
    }

    @Test
    fun `창으로 거절하면 연동을 켜지 않고 나간다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Start(changeCalendar = false))

        vm.handleIntent(Intent.PermissionResult(granted = false, canAskAgain = true))

        assertThat(effects).containsExactly(SideEffect.Close)
        coVerify(exactly = 0) { calendarLinkRepository.link(any()) }
    }

    @Test
    fun `창 없이 거절로 돌아오면 시스템 설정 안내를 띄우고 허락하고 돌아오면 고르기가 뜬다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Start(changeCalendar = false))
        vm.handleIntent(Intent.Agree)

        vm.handleIntent(Intent.PermissionResult(granted = false, canAskAgain = false))
        assertThat(vm.uiState.value.isSettingsGuideOpen).isTrue()

        vm.handleIntent(Intent.OpenAppSettings)
        vm.handleIntent(Intent.Resumed(granted = true))

        assertThat(effects).containsExactly(SideEffect.RequestPermission, SideEffect.OpenAppSettings).inOrder()
        assertThat(vm.uiState.value.isSettingsGuideOpen).isFalse()
        assertThat(vm.uiState.value.step).isEqualTo(Step.Picker)
    }

    @Test
    fun `시스템 설정에서 허락하지 않고 돌아오면 연동을 켜지 않고 나간다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Start(changeCalendar = false))
        vm.handleIntent(Intent.PermissionResult(granted = false, canAskAgain = false))
        vm.handleIntent(Intent.OpenAppSettings)

        vm.handleIntent(Intent.Resumed(granted = false))

        assertThat(effects).containsExactly(SideEffect.OpenAppSettings, SideEffect.Close).inOrder()
    }

    @Test
    fun `시스템 설정으로 보내기 전의 화면 복귀는 무시한다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Start(changeCalendar = false))

        vm.handleIntent(Intent.Resumed(granted = true))

        assertThat(vm.uiState.value.step).isEqualTo(Step.Consent)
        assertThat(effects).isEmpty()
    }

    @Test
    fun `첫 계정의 기본 캘린더를 미리 골라 둔다`() = runTest {
        val vm = pickerWith(listOf(GOOGLE_OTHER, GOOGLE_PRIMARY, OTHER_PRIMARY))

        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_PRIMARY.id)
    }

    @Test
    fun `기본 캘린더가 여럿이면 목록 맨 처음 계정의 기본 캘린더를 로컬이나 읽기 전용이어도 골라 둔다`() = runTest {
        val vm = pickerWith(listOf(LOCAL_OTHER, LOCAL_READ_ONLY_PRIMARY, GOOGLE_PRIMARY))

        assertThat(vm.uiState.value.selectedId).isEqualTo(LOCAL_READ_ONLY_PRIMARY.id)
    }

    @Test
    fun `첫 계정에 기본 캘린더가 없으면 목록 맨 처음 캘린더를 골라 둔다`() = runTest {
        val vm = pickerWith(listOf(LOCAL_OTHER, GOOGLE_PRIMARY))

        assertThat(vm.uiState.value.selectedId).isEqualTo(LOCAL_OTHER.id)
    }

    @Test
    fun `캘린더를 바꿀 때는 지금 연결한 캘린더를 골라 둔다`() = runTest {
        coEvery { calendarLinkRepository.linkedCalendarId() } returns GOOGLE_OTHER.id

        val vm = pickerWith(listOf(GOOGLE_PRIMARY, GOOGLE_OTHER))

        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_OTHER.id)
    }

    @Test
    fun `캘린더가 하나도 없으면 고른 것 없이 빈 목록이다`() = runTest {
        val vm = pickerWith(emptyList())

        assertThat(vm.uiState.value.step).isEqualTo(Step.Picker)
        assertThat(vm.uiState.value.selectedId).isNull()
    }

    @Test
    fun `읽기 전용 캘린더를 고르면 그 캘린더의 값 그대로 연동을 켜고 나간다`() = runTest {
        val vm = pickerWith(listOf(GOOGLE_PRIMARY, HOLIDAYS))
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Select(HOLIDAYS.id))
        vm.handleIntent(Intent.Confirm)

        coVerify(exactly = 1) { calendarLinkRepository.link(HOLIDAYS) }
        assertThat(effects).containsExactly(SideEffect.Close)
    }

    @Test
    fun `연결하지 못하면 안내하고 고르기에 남는다`() = runTest {
        coEvery { calendarLinkRepository.link(any()) } throws IOException("disk")
        val vm = pickerWith(listOf(GOOGLE_PRIMARY))
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Confirm)

        assertThat(effects.single()).isInstanceOf(SideEffect.ShowMessage::class.java)
        assertThat(vm.uiState.value.isLinking).isFalse()
    }

    private fun pickerWith(calendars: List<DeviceCalendar>): CalendarLinkViewModel {
        coEvery { calendarLinkRepository.loadCalendars() } returns calendars
        // 안내 화면 시작은 효과를 내지 않아, 뒤에서 모은 효과에 권한 요청이 섞이지 않는다.
        return viewModel().apply {
            handleIntent(Intent.Start(changeCalendar = false))
            handleIntent(Intent.PermissionResult(granted = true, canAskAgain = true))
        }
    }

    private fun TestScope.collectSideEffects(vm: CalendarLinkViewModel): List<SideEffect> {
        val effects = mutableListOf<SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }

    private companion object {
        fun calendar(id: Long, account: String, type: String, primary: Boolean, writable: Boolean = true) = DeviceCalendar(
            id = id,
            accountName = account,
            accountType = type,
            syncId = "sync-$id".takeIf { type != LOCAL },
            displayName = "캘린더 $id",
            color = null,
            isWritable = writable,
            isPrimary = primary,
        )

        const val GOOGLE = "com.google"
        const val LOCAL = "LOCAL"
        val GOOGLE_PRIMARY = calendar(1, "me@gmail.com", GOOGLE, primary = true)
        val GOOGLE_OTHER = calendar(2, "me@gmail.com", GOOGLE, primary = false)
        val OTHER_PRIMARY = calendar(3, "me@outlook.com", "com.microsoft", primary = true)
        val LOCAL_OTHER = calendar(4, "Phone", LOCAL, primary = false)
        val LOCAL_READ_ONLY_PRIMARY = calendar(5, "Phone", LOCAL, primary = true, writable = false)
        val HOLIDAYS = calendar(6, "me@gmail.com", GOOGLE, primary = false, writable = false)
    }
}
