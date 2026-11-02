package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

class ShapeTokenHygieneTest {

    private data class Usage(
        val path: String,
        val lineNumber: Int,
        val line: String,
        val expression: String,
    )

    @Test
    fun `화면 표면은 숫자 기반 RoundedCornerShape 대신 디자인 토큰을 사용한다`() {
        val root = repoRoot()
        val sources = root.walkTopDown()
            .onEnter { it.name !in excludedDirectories }
            .filter { it.isFile && it.extension == "kt" && "/src/main/" in it.invariantSeparatorsPath }
            .toList()

        assertThat(sources).isNotEmpty()

        val usages = sources.flatMap { file ->
            findUsages(
                path = file.relativeTo(root).invariantSeparatorsPath,
                content = file.readText(),
            )
        }

        // 토큰 선언까지 탐색하지 못한 잘못된 루트나 정규식은 vacuous green으로 통과시키지 않는다.
        assertThat(usages).isNotEmpty()

        val timerGlyphUsages = usages.filter(::isTimerResetGlyph)
        assertThat(timerGlyphUsages).hasSize(1)

        val offenders = usages.filterNot { usage ->
            usage.path == SHAPE_TOKEN_FILE ||
                isTimerResetGlyph(usage) ||
                (usage.path to usage.expression) in allowedShapes
        }
        val report = offenders.joinToString("\n") { usage ->
            "${usage.path}:${usage.lineNumber}: ${usage.line}"
        }

        assertWithMessage(
            "일반 화면 표면은 UntangleTheme.shapes 토큰을 사용해야 한다.\n$report",
        ).that(offenders).isEmpty()
    }

    @Test
    fun `여러 줄 RoundedCornerShape 호출도 찾는다`() {
        val usages = findUsages(
            path = "feature/example/src/main/Example.kt",
            content = """
                val shape = RoundedCornerShape(
                    topStart = 6.dp,
                )
            """.trimIndent(),
        )

        assertThat(usages).hasSize(1)
        assertThat(usages.single().lineNumber).isEqualTo(1)
        assertThat(usages.single().expression)
            .isEqualTo("RoundedCornerShape(topStart=6.dp,)")
    }

    @Test
    fun `위젯 바깥 모서리는 Rounding 25를 사용한다`() {
        val root = repoRoot()
        val widgetComponents = File(root, WIDGET_COMPONENTS_FILE).readText()
        val inboxContent = File(root, WIDGET_INBOX_CONTENT_FILE).readText()
        val widgetSources = File(root, WIDGET_SOURCE_ROOT).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

        assertThat(widgetCornerRadiusDeclaration.findAll(widgetComponents).toList()).hasSize(1)
        assertThat(widgetCornerRadiusUsage.findAll(inboxContent).toList()).hasSize(1)
        assertThat(widgetSources).isNotEmpty()

        val numericCornerRadii = widgetSources.flatMap { file ->
            widgetNumericCornerRadius.findAll(file.readText()).map { match ->
                "${file.relativeTo(root).invariantSeparatorsPath}: ${match.value}"
            }.toList()
        }
        assertWithMessage("위젯 표면도 숫자 리터럴 대신 검증된 반경 상수나 아이콘 기하를 사용해야 한다.")
            .that(numericCornerRadii)
            .isEmpty()
    }

    private fun findUsages(path: String, content: String): List<Usage> {
        val lines = content.lines()
        return roundedCornerShapeCall.findAll(content).map { match ->
            val lineNumber = content.take(match.range.first).count { it == '\n' } + 1
            Usage(
                path = path,
                lineNumber = lineNumber,
                line = lines[lineNumber - 1].trim(),
                expression = match.value.filterNot(Char::isWhitespace),
            )
        }.toList()
    }

    private fun isTimerResetGlyph(usage: Usage): Boolean =
        usage.path == TIMER_RESET_GLYPH_FILE &&
            usage.expression == "RoundedCornerShape(RESET_GLYPH_CORNER)"

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts를 찾지 못했다 — 저장소 루트 탐색 실패")
        }
        return dir
    }

    private companion object {
        val excludedDirectories = setOf("build", ".git", ".gradle")
        val roundedCornerShapeCall = Regex("""\bRoundedCornerShape\s*\([^)]*\)""")
        const val SHAPE_TOKEN_FILE =
            "core/designsystem/src/main/kotlin/com/untangle/core/designsystem/theme/UntangleShapes.kt"
        const val TIMER_RESET_GLYPH_FILE =
            "feature/timer/impl/src/main/kotlin/com/untangle/feature/timer/presentation/component/TimerControls.kt"
        // 입력 바·녹음 바는 1줄 높이의 절반에 고정하고(pill이면 여러 줄일 때 모서리가 커진다), 녹음 막대는 글리프다.
        val allowedShapes = setOf(
            "feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/component/ChatInputBar.kt" to
                "RoundedCornerShape(UntangleTheme.dimens.space14/2)",
            "feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/component/ChatBottomBar.kt" to
                "RoundedCornerShape(UntangleTheme.dimens.space7)",
            "feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/component/ChatBottomBar.kt" to
                "RoundedCornerShape(1.dp)",
        )
        const val WIDGET_COMPONENTS_FILE =
            "feature/widget/src/main/kotlin/com/untangle/feature/widget/presentation/component/WidgetComponents.kt"
        const val WIDGET_INBOX_CONTENT_FILE =
            "feature/widget/src/main/kotlin/com/untangle/feature/widget/presentation/inbox/component/InboxWidgetContent.kt"
        const val WIDGET_SOURCE_ROOT = "feature/widget/src/main"
        val widgetCornerRadiusDeclaration =
            Regex("""(?m)^internal val WIDGET_CORNER_RADIUS = 25\.dp$""")
        val widgetCornerRadiusUsage = Regex("""\.cornerRadius\(WIDGET_CORNER_RADIUS\)""")
        val widgetNumericCornerRadius = Regex("""\.cornerRadius\(\s*\d+(?:\.\d+)?\.dp\s*\)""")
    }
}
