package com.untangle.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/**
 * Nodes are located with **single-argument** [By.res], not the `pkg:id/name` overload: since
 * the app root sets `testTagsAsResourceId = true`, which surfaces raw `testTag` strings as resource names.
 *
 * ### Hardcoded tag duplication — keep in sync
 * A `com.android.test` module cannot depend on any project module, so the constants below are
 * **hardcoded copies** of the originals:
 * - `today_list` / `todo_item` → `feature/todo/.../presentation/TodoScreen.kt`
 * - `chat_fab` (bottom bar chat item) → `app/.../ui/UntangleApp.kt`
 * - `chat_screen` → `feature/chat/impl/.../presentation/ChatScreen.kt`
 * - `plan_tab` (bottom bar plan item) → `app/.../ui/UntangleApp.kt`
 * - `plan_body` → `feature/plan/impl/.../presentation/PlanScreen.kt`
 * Renaming a tag requires updating both this journey and ChatEntryBenchmarks.
 *
 * No `@RunWith(AndroidJUnit4::class)`: this module intentionally omits `androidx.test.ext:junit`,
 * and AndroidJUnitRunner executes plain JUnit4 classes with the default runner.
 */
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)) {
            "홈에 도착하지 못했습니다: $TODAY_LIST_TAG"
        }
    }

    @Test
    fun generate() = rule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = false,
    ) {
        pressHome()
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)) {
            "홈에 도착하지 못했습니다: $TODAY_LIST_TAG"
        }

        // The list may be empty or too short to scroll, so a no-op fling iteration is expected.
        repeat(FLING_COUNT) {
            device.findObject(By.scrollable(true))?.let { list ->
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
        }

        check(device.wait(Until.hasObject(By.res(CHAT_FAB_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 진입 버튼을 찾지 못했습니다: $CHAT_FAB_TAG"
        }
        checkNotNull(device.findObject(By.res(CHAT_FAB_TAG))) {
            "채팅 진입 버튼이 사라졌습니다: $CHAT_FAB_TAG"
        }.click()
        check(device.wait(Until.hasObject(By.res(CHAT_SCREEN_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 탭이 열리지 않았습니다: $CHAT_SCREEN_TAG"
        }
        device.waitForIdle()

        // Dismiss so every collect iteration starts from the same state.
        check(device.pressBack()) { "채팅 탭 닫기 back 입력에 실패했습니다" }
        check(device.wait(Until.gone(By.res(CHAT_SCREEN_TAG)), FIND_TIMEOUT_MS)) {
            "채팅 탭이 닫히지 않았습니다: $CHAT_SCREEN_TAG"
        }
        device.waitForIdle()

        checkNotNull(device.findObject(By.res(PLAN_TAB_TAG))) {
            "계획 탭 버튼을 찾지 못했습니다: $PLAN_TAB_TAG"
        }.click()
        check(device.wait(Until.hasObject(By.res(PLAN_BODY_TAG)), FIND_TIMEOUT_MS)) {
            "계획 탭 본문이 그려지지 않았습니다: $PLAN_BODY_TAG"
        }
        device.findObject(By.res(PLAN_BODY_TAG))?.findObject(By.scrollable(true))?.let { timeline ->
            timeline.setGestureMargin(device.displayWidth / 5)
            timeline.fling(Direction.DOWN)
            device.waitForIdle()
        }

        // Back on the plan tab returns to the todo tab, so the next iteration starts from home.
        check(device.pressBack()) { "계획 탭 닫기 back 입력에 실패했습니다" }
        check(device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)) {
            "계획 탭에서 홈으로 돌아오지 못했습니다: $TODAY_LIST_TAG"
        }
        device.waitForIdle()
    }

    companion object {
        /** Hardcoded copy of `:app` applicationId for the dev flavor (defaultConfig + ".dev" suffix). */
        private const val PACKAGE_NAME = "untangle.ai.kr.dev"

        // Hardcoded copies — originals live in TodoScreen.kt / UntangleApp.kt / ChatScreen.kt / PlanScreen.kt (see class KDoc).
        private const val TODAY_LIST_TAG = "today_list"
        private const val CHAT_FAB_TAG = "chat_fab"
        private const val CHAT_SCREEN_TAG = "chat_screen"
        private const val PLAN_TAB_TAG = "plan_tab"
        private const val PLAN_BODY_TAG = "plan_body"

        private const val FIND_TIMEOUT_MS = 10_000L

        private const val FLING_COUNT = 3
    }
}
