package com.untangle.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

class ChatEntryBenchmarks {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun firstChatEntryCompilationBaselineProfile() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        try {
            rule.measureRepeated(
                packageName = PACKAGE_NAME,
                metrics = listOf(FrameTimingMetric()),
                compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
                iterations = ITERATIONS,
                setupBlock = {
                    closeChatIfOpen(device)
                    killProcess()
                    pressHome()
                    startActivityAndWait()
                    check(device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)) {
                        "홈에 도착하지 못했습니다: $TODAY_LIST_TAG"
                    }
                    check(device.wait(Until.hasObject(By.res(CHAT_FAB_TAG)), FIND_TIMEOUT_MS)) {
                        "채팅 진입 버튼을 찾지 못했습니다: $CHAT_FAB_TAG"
                    }
                    device.waitForIdle()
                    check(!device.hasObject(By.res(CHAT_SCREEN_TAG))) {
                        "첫 채팅 진입 측정 전에 채팅 탭이 이미 열려 있습니다"
                    }
                },
            ) {
                checkNotNull(device.findObject(By.res(CHAT_FAB_TAG))) {
                    "측정 시작 시 채팅 진입 버튼이 없습니다: $CHAT_FAB_TAG"
                }.click()
                check(device.wait(Until.hasObject(By.res(CHAT_SCREEN_TAG)), FIND_TIMEOUT_MS)) {
                    "채팅 탭이 열리지 않았습니다: $CHAT_SCREEN_TAG"
                }
                device.waitForIdle()
            }
        } finally {
            closeChatIfOpen(device)
        }
    }

    // 반복별 teardown이 없으므로 닫기는 다음 setup과 최종 정리에서만 수행한다.
    private fun closeChatIfOpen(device: UiDevice) {
        if (!device.hasObject(By.res(CHAT_SCREEN_TAG))) return
        check(device.pressBack()) { "채팅 탭 닫기 back 입력에 실패했습니다" }
        check(device.wait(Until.gone(By.res(CHAT_SCREEN_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 탭이 닫히지 않았습니다: $CHAT_SCREEN_TAG"
        }
        device.waitForIdle()
    }

    companion object {
        // 제품 모듈을 의존할 수 없어 app의 dev applicationId와 TodoScreen·UntangleApp·ChatScreen 태그를 복제한다.
        private const val PACKAGE_NAME = "untangle.ai.kr.dev"
        private const val TODAY_LIST_TAG = "today_list"
        private const val CHAT_FAB_TAG = "chat_fab"
        private const val CHAT_SCREEN_TAG = "chat_screen"
        private const val FIND_TIMEOUT_MS = 10_000L
        private const val ITERATIONS = 5
    }
}
