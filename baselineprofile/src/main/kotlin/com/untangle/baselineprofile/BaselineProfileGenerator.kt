package com.untangle.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/**
 * Nodes are located with **single-argument** [By.res], not the `pkg:id/name` overload: the app and
 * sheet roots set `testTagsAsResourceId = true`, surfacing raw `testTag` strings as resource names.
 *
 * ### Hardcoded tag duplication — keep in sync
 * A `com.android.test` module cannot depend on any project module, so the constants below are
 * **hardcoded copies** of the originals:
 * - `today_list` / `todo_item` → `feature/todo/.../presentation/TodoScreen.kt`
 * - `chat_fab` (bottom bar chat item) → `app/.../ui/UntangleApp.kt`
 * - `chat_sheet` → `feature/chat/impl/.../ChatOverlay.kt`
 * Renaming a tag there without updating here silently breaks this journey (the wait times out and
 * the profile degrades to startup-only).
 *
 * No `@RunWith(AndroidJUnit4::class)`: this module intentionally omits `androidx.test.ext:junit`,
 * and AndroidJUnitRunner executes plain JUnit4 classes with the default runner.
 */
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)

        // The list may be empty or too short to scroll, so a no-op fling iteration is expected.
        repeat(FLING_COUNT) {
            device.findObject(By.scrollable(true))?.let { list ->
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
        }

        device.findObject(By.res(CHAT_FAB_TAG))?.click()
        device.wait(Until.hasObject(By.res(CHAT_SHEET_TAG)), FIND_TIMEOUT_MS)

        // Dismiss so every collect iteration starts from the same state.
        device.pressBack()
        device.waitForIdle()
    }

    companion object {
        /** Hardcoded copy of `:app` applicationId for the dev flavor (defaultConfig + ".dev" suffix). */
        private const val PACKAGE_NAME = "untangle.ai.kr.dev"

        // Hardcoded copies — originals live in TodoScreen.kt / UntangleApp.kt / ChatOverlay.kt (see class KDoc).
        private const val TODAY_LIST_TAG = "today_list"
        private const val CHAT_FAB_TAG = "chat_fab"
        private const val CHAT_SHEET_TAG = "chat_sheet"

        private const val FIND_TIMEOUT_MS = 10_000L

        private const val FLING_COUNT = 3
    }
}
