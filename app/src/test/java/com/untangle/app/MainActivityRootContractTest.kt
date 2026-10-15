package com.untangle.app

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class MainActivityRootContractTest {

    @Test
    fun `MainActivity는 루트 게이트 없이 앱 셸을 부르기만 한다`() {
        val source = File(repoRoot(), MAIN_ACTIVITY_FILE).readText()

        assertThat(source).doesNotContain("MainActivityUiState")
        assertThat(source).doesNotContain("AnimatedContent(")
        assertThat(source).doesNotContain("com.untangle.app.ui.SplashScreen")
        assertThat(source).doesNotContain("NavDisplay")
        assertThat(source).doesNotContain("entryProvider")
        assertThat(source).doesNotContain("UntangleBottomBar")
        assertThat(source).contains("import com.untangle.app.ui.UntangleApp\n")
        assertThat(source).contains("UntangleApp(")
    }

    @Test
    fun `MainActivityViewModel은 인증 화면 상태를 만들지 않는다`() {
        val source = File(repoRoot(), MAIN_ACTIVITY_VIEW_MODEL_FILE).readText()

        assertThat(source).doesNotContain("MainActivityUiState")
        assertThat(source).doesNotContain("AuthState.Loading ->")
        assertThat(source).doesNotContain("AuthState.Unauthenticated ->")
    }

    @Test
    fun `app은 별도 Splash 화면을 소유하지 않는다`() {
        assertThat(File(repoRoot(), LEGACY_SPLASH_FILE).exists()).isFalse()
    }

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts를 찾지 못했다 — 저장소 루트 탐색 실패")
        }
        return dir
    }

    private companion object {
        const val MAIN_ACTIVITY_FILE = "app/src/main/java/com/untangle/app/MainActivity.kt"
        const val MAIN_ACTIVITY_VIEW_MODEL_FILE =
            "app/src/main/java/com/untangle/app/MainActivityViewModel.kt"
        const val LEGACY_SPLASH_FILE = "app/src/main/java/com/untangle/app/ui/SplashScreen.kt"
    }
}
