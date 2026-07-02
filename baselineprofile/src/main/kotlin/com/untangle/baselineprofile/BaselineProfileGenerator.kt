package com.untangle.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/**
 * Baseline Profile generator for the Untangle representative user journey [TEA-252]:
 *
 * **cold start → wait for the Today list → fling-scroll it → open the Chat overlay via
 * the AI FAB → dismiss** — the ADHD-core "open fast, see today, reach the AI" path.
 *
 * Run (headless, Gradle Managed Device `pixel6Api34` declared in this module's build file):
 * ```
 * ./gradlew :app:generateReleaseBaselineProfile
 * ```
 * The captured rules land in `app/src/release/generated/baselineProfiles/` and are packaged
 * into release artifacts by the androidx.baselineprofile plugin (installed at runtime by
 * app's profileinstaller dependency).
 *
 * ### Tag lookup contract
 * Compose nodes are located with **single-argument** [By.res] (`By.res("today_list")`, not
 * the `pkg:id/name` overload): the app root and the sheet root set
 * `Modifier.semantics { testTagsAsResourceId = true }`, which surfaces each raw
 * `Modifier.testTag(...)` string as the node's resource name.
 *
 * ### Hardcoded tag duplication — keep in sync
 * A `com.android.test` module cannot depend on any project module, so the tag constants
 * below are **hardcoded copies** of the originals:
 * - `today_list` / `todo_item` / `chat_fab` → `feature/todo/.../presentation/TodoScreen.kt`
 * - `chat_sheet` → `app/.../MainActivity.kt`
 * Renaming a tag there without updating here silently breaks this journey (the wait times
 * out and the profile degrades to startup-only) — sync both sides.
 *
 * Note: no `@RunWith(AndroidJUnit4::class)` — this module intentionally omits
 * `androidx.test.ext:junit` from its dependencies; AndroidJUnitRunner executes plain
 * JUnit4 classes with the default runner.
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
        // 1) Cold start → wait until the Today list is composed (first frame alone is not
        //    enough: the list appears after the Room seed flow emits).
        startActivityAndWait()
        device.wait(Until.hasObject(By.res(TODAY_LIST_TAG)), FIND_TIMEOUT_MS)

        // 2) Fling the Today list to capture scroll-path compilation (LazyColumn item
        //    composition, prefetch, card drawing). The seed data set is small, so the list
        //    may not be scrollable at all — By.scrollable(true) is matched null-safely and
        //    a no-op fling iteration is simply skipped (AndroidArchi pattern).
        repeat(FLING_COUNT) {
            device.findObject(By.scrollable(true))?.let { list ->
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
        }

        // 3) Open the Chat overlay through the AI FAB and wait for the sheet root — this
        //    compiles the ModalBottomSheet + feature:chat composition path.
        device.findObject(By.res(CHAT_FAB_TAG))?.click()
        device.wait(Until.hasObject(By.res(CHAT_SHEET_TAG)), FIND_TIMEOUT_MS)

        // 4) Dismiss the sheet so every collect iteration starts from the same state.
        device.pressBack()
        device.waitForIdle()
    }

    companion object {
        /** Target application id (`:app` defaultConfig.applicationId). */
        private const val PACKAGE_NAME = "com.untangle.app"

        // Hardcoded copies — originals live in TodoScreen.kt / MainActivity.kt (see class KDoc).
        private const val TODAY_LIST_TAG = "today_list"
        private const val CHAT_FAB_TAG = "chat_fab"
        private const val CHAT_SHEET_TAG = "chat_sheet"

        /** Generous single-wait budget: cold start on a cold GMD can be slow. */
        private const val FIND_TIMEOUT_MS = 10_000L

        /** Fling passes over the Today list (2–3 is enough to cover the scroll path). */
        private const val FLING_COUNT = 3
    }
}
