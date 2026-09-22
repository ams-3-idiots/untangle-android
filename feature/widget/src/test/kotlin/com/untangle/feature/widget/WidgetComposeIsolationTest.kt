package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

/**
 * 위젯 소스가 가져올 수 있는 Compose·디자인 시스템 심볼의 경계. Glance 는 `RemoteViews` 를
 * 만들어 Compose UI 컴포넌트를 그리지 못하는데, `core:designsystem` 의존으로 그 안의 컴포넌트·
 * 아이콘·테마까지 **컴파일은 된다** — 그 실수는 빌드가 아니라 홈 화면에서 위젯이 안 그려지는
 * 것으로 드러나므로 여기서 막는다.
 */
class WidgetComposeIsolationTest {

    @Test
    fun `위젯 소스는 디자인 시스템에서 색 토큰과 리소스만 가져온다`() {
        val offenders = imports().filter { (_, symbol) ->
            symbol.startsWith("com.untangle.core.designsystem.") && symbol !in DESIGN_SYSTEM_ALLOWED
        }

        assertWithMessage(
            "디자인 시스템의 Compose 컴포넌트·아이콘·테마는 Glance 가 그리지 못한다. 토큰이면 " +
                "DESIGN_SYSTEM_ALLOWED 에 더하고, 컴포넌트면 이 모듈의 드로어블로 다시 만든다.\n" +
                offenders.report(),
        ).that(offenders).isEmpty()
    }

    @Test
    fun `위젯 소스는 Glance 가 그리지 못하는 Compose 패키지를 가져오지 않는다`() {
        val offenders = imports().filter { (_, symbol) ->
            symbol.startsWith("androidx.compose.") && COMPOSE_ALLOWED_PREFIXES.none(symbol::startsWith)
        }

        assertWithMessage(
            "Glance 화면은 androidx.glance 컴포넌트로만 그린다. Compose UI·Material 은 컴파일은 " +
                "되지만 홈 화면에서 실패한다.\n" + offenders.report(),
        ).that(offenders).isEmpty()
    }

    /** (파일 상대 경로, import 한 심볼) 쌍. `as` 별칭은 떼고 본다. */
    private fun imports(): List<Pair<String, String>> {
        val root = File("src/main/kotlin")
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        // 루트 탐색이 틀려 0개를 훑으면 두 검사 모두 vacuous green 이 된다.
        assertThat(files).isNotEmpty()

        return files.flatMap { file ->
            file.readLines()
                .map(String::trim)
                .filter { it.startsWith("import ") }
                .map { line -> file.relativeTo(root).path to line.removePrefix("import ").substringBefore(" as ").trim() }
        }
    }

    private fun List<Pair<String, String>>.report(): String =
        joinToString("\n") { (file, symbol) -> "  $file ← $symbol" }

    private companion object {
        val DESIGN_SYSTEM_ALLOWED = setOf(
            "com.untangle.core.designsystem.R",
            "com.untangle.core.designsystem.theme.UntangleLightColors",
        )

        val COMPOSE_ALLOWED_PREFIXES = listOf(
            "androidx.compose.runtime.",
            "androidx.compose.ui.unit.",
            "androidx.compose.ui.graphics.",
        )
    }
}

