package com.untangle.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test

/**
 * [BaselineProfileMode.Require] makes the run fail rather than silently measure an unprofiled
 * build, so `:app:generateReleaseBaselineProfile` must have run first. Run on a connected device —
 * absolute benchmark numbers from emulators are untrustworthy.
 *
 * No `@RunWith(AndroidJUnit4::class)`: this module intentionally omits `androidx.test.ext:junit`,
 * and AndroidJUnitRunner runs plain JUnit4 classes as-is.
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
        /** Hardcoded copy of `:app` applicationId for the dev flavor (defaultConfig + ".dev" suffix). */
        private const val PACKAGE_NAME = "untangle.ai.kr.dev"

        private const val ITERATIONS = 10
    }
}
