package com.untangle.baselineprofile

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test

class ChatSheetInteractionTest {

    @Test
    fun backHidesImeFirst_andCloseWithImeKeepsSheetBoundsUntilDismissal() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val automation = instrumentation.uiAutomation
        val serviceInfo = checkNotNull(automation.serviceInfo) { "UiAutomation serviceInfo가 없습니다" }
        val originalFlags = serviceInfo.flags
        var failure: Throwable? = null
        try {
            serviceInfo.flags = originalFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = serviceInfo
            device.executeShellCommand("am force-stop $PACKAGE_NAME")
            val launch = device.executeShellCommand("am start -W -n $PACKAGE_NAME/$ACTIVITY_NAME")
            check(launch.contains("Status: ok")) { "앱 실행에 실패했습니다: $launch" }
            check(device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)) {
                "홈에 도착하지 못했습니다: $TODAY_LIST_TAG"
            }
            device.waitForIdle()

            openChat(device)
            check(!isImeVisible(automation)) { "채팅 진입만으로 IME가 자동 표시됐습니다" }
            check(device.wait(Until.hasObject(By.clazz(EDIT_TEXT_CLASS)), FIND_TIMEOUT_MS)) {
                "채팅 입력창을 찾지 못했습니다"
            }
            checkNotNull(device.findObject(By.clazz(EDIT_TEXT_CLASS))) {
                "클릭 전에 채팅 입력창이 사라졌습니다"
            }.click()
            waitForIme(automation, visible = true)

            check(device.pressBack()) { "첫 번째 Back 입력에 실패했습니다" }
            waitForIme(automation, visible = false)
            device.waitForIdle()
            check(device.hasObject(By.res(CHAT_SHEET_TAG))) {
                "첫 번째 Back에서 IME와 함께 채팅 시트도 닫혔습니다"
            }

            check(device.pressBack()) { "두 번째 Back 입력에 실패했습니다" }
            check(device.wait(Until.gone(By.res(CHAT_SHEET_TAG)), FIND_TIMEOUT_MS)) {
                "IME를 숨긴 뒤 두 번째 Back으로 채팅 시트가 닫히지 않았습니다"
            }
            device.waitForIdle()

            openChat(device)
            val sheet = checkNotNull(device.findObject(By.res(CHAT_SHEET_TAG))) {
                "다시 연 채팅 시트를 찾지 못했습니다"
            }
            val boundsWithoutIme = sheet.visibleBounds
            checkNotNull(sheet.findObject(By.clazz(EDIT_TEXT_CLASS))) {
                "다시 연 채팅의 입력창을 찾지 못했습니다"
            }.click()
            waitForIme(automation, visible = true)
            device.waitForIdle()
            if (Build.VERSION.SDK_INT >= 30) {
                check(sheet.visibleBounds == boundsWithoutIme) {
                    "IME가 시트 바깥 크기를 바꿨습니다: $boundsWithoutIme → ${sheet.visibleBounds}"
                }
            }
            checkNotNull(sheet.findObject(By.desc(CLOSE_DESCRIPTION))) {
                "채팅 시트 내부의 닫기 버튼을 찾지 못했습니다"
            }.click()
            check(device.wait(Until.gone(By.res(CHAT_SHEET_TAG)), FIND_TIMEOUT_MS)) {
                "IME가 열린 상태에서 닫기 버튼으로 채팅 시트가 닫히지 않았습니다"
            }
            waitForIme(automation, visible = false)
            device.waitForIdle()
            openChat(device)
            check(!isImeVisible(automation)) { "다시 연 채팅에서 IME가 자동 표시됐습니다" }
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            val closeFailure = runCatching { closeRemainingChat(device) }.exceptionOrNull()
            val restoreFailure = runCatching {
                automation.serviceInfo = checkNotNull(automation.serviceInfo).apply { flags = originalFlags }
            }.exceptionOrNull()
            val primary = failure ?: closeFailure ?: restoreFailure
            if (primary != null) {
                listOfNotNull(closeFailure, restoreFailure)
                    .filter { it !== primary }
                    .forEach(primary::addSuppressed)
                if (failure == null) throw primary
            }
        }
    }

    private fun openChat(device: UiDevice) {
        check(!device.hasObject(By.res(CHAT_SHEET_TAG))) { "진입 전에 채팅 시트가 이미 열려 있습니다" }
        check(device.wait(Until.hasObject(By.res(CHAT_FAB_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 진입 버튼을 찾지 못했습니다: $CHAT_FAB_TAG"
        }
        checkNotNull(device.findObject(By.res(CHAT_FAB_TAG))) {
            "클릭 전에 채팅 진입 버튼이 사라졌습니다"
        }.click()
        check(device.wait(Until.hasObject(By.res(CHAT_SHEET_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 시트가 열리지 않았습니다: $CHAT_SHEET_TAG"
        }
        device.waitForIdle()
    }

    private fun isImeVisible(automation: UiAutomation): Boolean =
        automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    private fun waitForIme(automation: UiAutomation, visible: Boolean) {
        val deadline = SystemClock.uptimeMillis() + FIND_TIMEOUT_MS
        while (isImeVisible(automation) != visible && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        check(isImeVisible(automation) == visible) {
            if (visible) "입력창을 눌러도 IME가 표시되지 않았습니다" else "IME가 숨겨지지 않았습니다"
        }
    }

    private fun closeRemainingChat(device: UiDevice) {
        repeat(MAX_CLEANUP_BACK_COUNT) {
            if (!device.hasObject(By.res(CHAT_SHEET_TAG))) return
            check(device.pressBack()) { "정리 중 Back 입력에 실패했습니다" }
            if (device.wait(Until.gone(By.res(CHAT_SHEET_TAG)), CLEANUP_TIMEOUT_MS)) return
            device.waitForIdle()
        }
        check(!device.hasObject(By.res(CHAT_SHEET_TAG))) { "Back 3회 뒤에도 채팅 시트가 남아 있습니다" }
    }

    companion object {
        // 제품 모듈을 의존할 수 없어 dev applicationId·MainActivity·제품 태그와 닫기 접근성 문구를 복제한다.
        private const val PACKAGE_NAME = "untangle.ai.kr.dev"
        private const val ACTIVITY_NAME = "com.untangle.app.MainActivity"
        private const val TODAY_LIST_TAG = "today_list"
        private const val CHAT_FAB_TAG = "chat_fab"
        private const val CHAT_SHEET_TAG = "chat_sheet"
        private const val EDIT_TEXT_CLASS = "android.widget.EditText"
        private const val CLOSE_DESCRIPTION = "닫기"
        private const val FIND_TIMEOUT_MS = 10_000L
        private const val CLEANUP_TIMEOUT_MS = 2_000L
        private const val POLL_INTERVAL_MS = 50L
        private const val MAX_CLEANUP_BACK_COUNT = 3
    }
}
