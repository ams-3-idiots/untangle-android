package com.untangle.feature.settings.presentation.calendar

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.ui.UiText
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.UnlinkScope
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.SideEffect
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
    fun `들어가자마자 권한을 묻고 연결이 없으면 꺼진 채 고른 것이 없다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.PermissionResult(granted = true))

        assertThat(effects).containsExactly(SideEffect.RequestPermission)
        assertThat(vm.uiState.value.isEnabled).isFalse()
        assertThat(vm.uiState.value.selectedId).isNull()
    }

    @Test
    fun `연결돼 있고 권한을 허락하면 켜진 채 연결한 캘린더를 골라 둔다`() = runTest {
        coEvery { calendarLinkRepository.linkedCalendarId() } returns GOOGLE_OTHER.id
        val vm = viewModel()

        vm.handleIntent(Intent.PermissionResult(granted = true))

        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_OTHER.id)
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(GOOGLE_OTHER)
        assertThat(vm.uiState.value.canSave).isFalse()
    }

    @Test
    fun `권한을 허락하면 연결한 캘린더를 다시 찾아 바뀐 번호로 골라 둔다`() = runTest {
        coEvery { calendarLinkRepository.linkedCalendarId() } returnsMany listOf(99L, GOOGLE_OTHER.id)
        val vm = viewModel()

        vm.handleIntent(Intent.PermissionResult(granted = true))

        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_OTHER.id)
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(GOOGLE_OTHER)
    }

    @Test
    fun `권한을 거절해도 기존 연결을 해제할 수 있다`() = runTest {
        coEvery { calendarLinkRepository.linkedCalendarId() } returns GOOGLE_OTHER.id
        val vm = viewModel()

        vm.handleIntent(Intent.PermissionResult(granted = false))

        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.isPermissionDenied).isTrue()
        vm.handleIntent(Intent.Toggle(checked = false, granted = false, isOnline = true))
        assertThat(vm.uiState.value.isUnlinkDialogOpen).isTrue()
        vm.handleIntent(Intent.Unlink(UnlinkScope.ALL))
        coVerify(exactly = 1) { calendarLinkRepository.unlink(UnlinkScope.ALL) }
    }

    @Test
    fun `시스템 설정에서 권한을 허용하면 바뀐 연결 캘린더 번호를 다시 찾는다`() = runTest {
        coEvery { calendarLinkRepository.linkedCalendarId() } returnsMany listOf(99L, GOOGLE_OTHER.id)
        val vm = viewModel()
        vm.handleIntent(Intent.PermissionResult(granted = false))
        vm.handleIntent(Intent.RequestPermissionGuide)
        vm.handleIntent(Intent.OpenAppSettings)

        vm.handleIntent(Intent.Resumed(granted = true))

        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(GOOGLE_OTHER)
        assertThat(vm.uiState.value.canSave).isFalse()
    }

    @Test
    fun `권한이 있을 때 켜면 아무것도 고르지 않은 목록이 열리고 저장은 꺼져 있다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(Intent.Toggle(checked = true, granted = true, isOnline = true))

        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.calendars).containsExactly(GOOGLE_PRIMARY, GOOGLE_OTHER).inOrder()
        assertThat(vm.uiState.value.selectedId).isNull()
        assertThat(vm.uiState.value.canSave).isFalse()
    }

    @Test
    fun `권한 없이 켜면 시스템 설정 안내를 띄우고 취소하면 꺼진 채 남는다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(Intent.Toggle(checked = true, granted = false, isOnline = true))
        assertThat(vm.uiState.value.isSettingsGuideOpen).isTrue()

        vm.handleIntent(Intent.DismissSettingsGuide)
        assertThat(vm.uiState.value.isSettingsGuideOpen).isFalse()
        assertThat(vm.uiState.value.isEnabled).isFalse()
    }

    @Test
    fun `시스템 설정에서 허락하고 돌아오면 목록이 열린다`() = runTest {
        val vm = viewModel()
        val effects = collectSideEffects(vm)
        vm.handleIntent(Intent.Toggle(checked = true, granted = false, isOnline = true))

        vm.handleIntent(Intent.OpenAppSettings)
        vm.handleIntent(Intent.Resumed(granted = true))

        assertThat(effects.last()).isEqualTo(SideEffect.OpenAppSettings)
        assertThat(vm.uiState.value.isEnabled).isTrue()
    }

    @Test
    fun `시스템 설정에서 허락하지 않고 돌아오면 꺼진 채 남는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(Intent.Toggle(checked = true, granted = false, isOnline = true))
        vm.handleIntent(Intent.OpenAppSettings)

        vm.handleIntent(Intent.Resumed(granted = false))

        assertThat(vm.uiState.value.isEnabled).isFalse()
        assertThat(vm.uiState.value.isAwaitingSettingsReturn).isFalse()
    }

    @Test
    fun `시스템 설정으로 보내기 전의 화면 복귀는 무시한다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(Intent.Resumed(granted = true))

        assertThat(vm.uiState.value.isEnabled).isFalse()
        coVerify(exactly = 0) { calendarLinkRepository.loadCalendars() }
    }

    @Test
    fun `목록을 다시 읽어도 사용자가 고른 캘린더를 덮지 않는다`() = runTest {
        val vm = openedWith(listOf(GOOGLE_PRIMARY, GOOGLE_OTHER))
        vm.handleIntent(Intent.Select(GOOGLE_OTHER.id))

        vm.handleIntent(Intent.Toggle(checked = true, granted = true, isOnline = true))

        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_OTHER.id)
    }

    @Test
    fun `읽기 전용 캘린더를 골라 저장하면 그 값 그대로 연결하고 화면에 남아 알린다`() = runTest {
        val vm = openedWith(listOf(GOOGLE_PRIMARY, HOLIDAYS))
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Select(HOLIDAYS.id))
        assertThat(vm.uiState.value.canSave).isTrue()
        vm.handleIntent(Intent.Save)

        coVerify(exactly = 1) { calendarLinkRepository.link(HOLIDAYS) }
        val message = (effects.last() as SideEffect.ShowMessage).message
        assertThat(message).isInstanceOf(UiText.Res::class.java)
        assertThat((message as UiText.Res).args).containsExactly(requireNotNull(HOLIDAYS.displayName))
        assertThat(vm.uiState.value.linkedCalendar).isEqualTo(HOLIDAYS)
        assertThat(vm.uiState.value.canSave).isFalse()
    }

    @Test
    fun `저장하는 동안 끄면 무시하고 켜진 채 남는다`() = runTest {
        coEvery { calendarLinkRepository.link(any()) } coAnswers { awaitCancellation() }
        val vm = openedWith(listOf(GOOGLE_PRIMARY))
        vm.handleIntent(Intent.Select(GOOGLE_PRIMARY.id))
        vm.handleIntent(Intent.Save)

        vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = true))

        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.selectedId).isEqualTo(GOOGLE_PRIMARY.id)
    }

    @Test
    fun `연결하지 못하면 안내하고 다시 저장할 수 있다`() = runTest {
        coEvery { calendarLinkRepository.link(any()) } throws IOException("disk")
        val vm = openedWith(listOf(GOOGLE_PRIMARY))
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Select(GOOGLE_PRIMARY.id))
        vm.handleIntent(Intent.Save)

        assertNoArgumentMessage(effects.last())
        assertThat(vm.uiState.value.linkedId).isNull()
        assertThat(vm.uiState.value.canSave).isTrue()
    }

    @Test
    fun `연결이 없을 때 끄면 목록만 닫고 고른 것을 비운다`() = runTest {
        val vm = openedWith(listOf(GOOGLE_PRIMARY))
        vm.handleIntent(Intent.Select(GOOGLE_PRIMARY.id))

        vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = false))

        assertThat(vm.uiState.value.isEnabled).isFalse()
        assertThat(vm.uiState.value.selectedId).isNull()
        coVerify(exactly = 0) { calendarLinkRepository.unlink(any()) }
    }

    @Test
    fun `연결돼 있을 때 끄면 지우기 전에 남길 일정을 묻는다`() = runTest {
        val vm = linkedTo(GOOGLE_OTHER)

        vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = true))

        assertThat(vm.uiState.value.isUnlinkDialogOpen).isTrue()
        assertThat(vm.uiState.value.isEnabled).isTrue()
        coVerify(exactly = 0) { calendarLinkRepository.unlink(any()) }
    }

    @Test
    fun `고른 범위로 연결을 지우고 꺼진 뒤 알린다`() = runTest {
        for (scope in UnlinkScope.entries) {
            val vm = linkedTo(GOOGLE_OTHER)
            val effects = collectSideEffects(vm)
            vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = true))

            vm.handleIntent(Intent.Unlink(scope))

            coVerify(exactly = 1) { calendarLinkRepository.unlink(scope) }
            assertThat(vm.uiState.value.isUnlinkDialogOpen).isFalse()
            assertThat(vm.uiState.value.isEnabled).isFalse()
            assertThat(vm.uiState.value.linkedId).isNull()
            assertNoArgumentMessage(effects.last())
        }
    }

    @Test
    fun `끄기를 취소하면 연결을 지우지 않고 켜진 채 남는다`() = runTest {
        val vm = linkedTo(GOOGLE_OTHER)
        vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = true))

        vm.handleIntent(Intent.DismissUnlinkDialog)

        assertThat(vm.uiState.value.isUnlinkDialogOpen).isFalse()
        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.linkedId).isEqualTo(GOOGLE_OTHER.id)
        coVerify(exactly = 0) { calendarLinkRepository.unlink(any()) }
    }

    @Test
    fun `오프라인이면 연결을 지우지 않고 안내만 한다`() = runTest {
        val vm = linkedTo(GOOGLE_OTHER)
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Toggle(checked = false, granted = true, isOnline = false))

        coVerify(exactly = 0) { calendarLinkRepository.unlink(any()) }
        assertNoArgumentMessage(effects.last())
        assertThat(vm.uiState.value.isEnabled).isTrue()
    }

    @Test
    fun `연결을 지우지 못하면 안내하고 켜진 채 남는다`() = runTest {
        coEvery { calendarLinkRepository.unlink(any()) } throws IOException("disk")
        val vm = linkedTo(GOOGLE_OTHER)
        val effects = collectSideEffects(vm)

        vm.handleIntent(Intent.Unlink(UnlinkScope.FROM_NOW))

        assertNoArgumentMessage(effects.last())
        assertThat(vm.uiState.value.linkedId).isEqualTo(GOOGLE_OTHER.id)
    }

    @Test
    fun `목록을 읽지 못하면 켜진 채 실패를 보인다`() = runTest {
        coEvery { calendarLinkRepository.loadCalendars() } throws SecurityException("revoked")
        val vm = viewModel()

        vm.handleIntent(Intent.Toggle(checked = true, granted = true, isOnline = true))

        assertThat(vm.uiState.value.isEnabled).isTrue()
        assertThat(vm.uiState.value.isLoadFailed).isTrue()
    }

    private fun assertNoArgumentMessage(effect: SideEffect) {
        val message = (effect as SideEffect.ShowMessage).message
        assertThat(message).isInstanceOf(UiText.Res::class.java)
        assertThat((message as UiText.Res).args).isEmpty()
    }

    private fun linkedTo(calendar: DeviceCalendar): CalendarLinkViewModel {
        coEvery { calendarLinkRepository.linkedCalendarId() } returns calendar.id
        coEvery { calendarLinkRepository.loadCalendars() } returns listOf(GOOGLE_PRIMARY, calendar)
        return viewModel().apply { handleIntent(Intent.PermissionResult(granted = true)) }
    }

    private fun openedWith(calendars: List<DeviceCalendar>): CalendarLinkViewModel {
        coEvery { calendarLinkRepository.loadCalendars() } returns calendars
        return viewModel().apply {
            handleIntent(Intent.Toggle(checked = true, granted = true, isOnline = true))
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
        fun calendar(id: Long, account: String, type: String, writable: Boolean = true) = DeviceCalendar(
            id = id,
            accountName = account,
            accountType = type,
            syncId = "sync-$id".takeIf { type != LOCAL },
            displayName = "캘린더 $id",
            color = null,
            isWritable = writable,
        )

        const val GOOGLE = "com.google"
        const val LOCAL = "LOCAL"
        val GOOGLE_PRIMARY = calendar(1, "me@gmail.com", GOOGLE)
        val GOOGLE_OTHER = calendar(2, "me@gmail.com", GOOGLE)
        val HOLIDAYS = calendar(6, "me@gmail.com", GOOGLE, writable = false)
    }
}
