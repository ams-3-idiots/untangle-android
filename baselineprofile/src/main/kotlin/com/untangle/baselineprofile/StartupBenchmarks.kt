package com.untangle.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test

/**
 * Cold-startup macrobenchmarks quantifying the Baseline Profile effect [TEA-252]:
 * [startupCompilationNone] (JIT only, profile ignored) vs
 * [startupCompilationBaselineProfile] (profile **required** — the run fails instead of
 * silently measuring an unprofiled build). Compare `timeToInitialDisplay` between the two.
 *
 * Run on a **connected device** (benchmark absolute numbers on emulators are untrustworthy —
 * use real hardware for comparison/regression):
 * ```
 * ./gradlew :baselineprofile:connectedBenchmarkAndroidTest
 * ```
 * Requires a generated profile first (for the Partial/Require variant):
 * ```
 * ./gradlew :app:generateReleaseBaselineProfile
 * ```
 * Targets app's `benchmark` build type (release-representative, debug-signed, profileable).
 *
 * Note: no `@RunWith(AndroidJUnit4::class)` — this module intentionally omits
 * `androidx.test.ext:junit`; AndroidJUnitRunner runs plain JUnit4 classes as-is.
 */
class StartupBenchmarks {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun startupCompilationNone() = startup(CompilationMode.None())

    @Test
    fun startupCompilationBaselineProfile() =
        startup(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun startup(compilationMode: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE_NAME,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilationMode,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
    }

    companion object {
        /** Target application id (`:app` defaultConfig.applicationId). */
        private const val PACKAGE_NAME = "com.untangle.app"

        /** 10 cold starts per compilation mode — enough for a stable median. */
        private const val ITERATIONS = 10
    }
}
