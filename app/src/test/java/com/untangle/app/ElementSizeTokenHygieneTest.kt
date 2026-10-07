package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

class ElementSizeTokenHygieneTest {

    private val prohibitedAccessPattern = Regex(
        """(?<![\w.])(?:UntangleTheme\s*\.\s*)?dimens\s*\.\s*(checkCircle|fabSize|sendButton|iconTile|avatar)\b""",
    )

    @Test
    fun `제거된 크기 토큰 접근이 production Kotlin에 남으면 안 된다`() {
        val files = productionKotlinFiles()
        val offenders = files.flatMap { file ->
            prohibitedAccesses(file.readText()).map { access ->
                "${file.relativeTo(repoRoot()).path}: $access"
            }
        }

        assertWithMessage(
            "제거된 semantic size token을 새 토큰으로 교체해야 한다.\n${offenders.joinToString("\n")}",
        ).that(offenders).isEmpty()
    }

    @Test
    fun `검사는 금지된 property access만 찾는다`() {
        val source = """
            val first = UntangleTheme.dimens.checkCircle
            val second = dimens.fabSize
            val third = UntangleTheme
                .dimens
                .sendButton
            val fourth = dimens.iconTile
            val fifth = UntangleTheme.dimens.avatar

            val checkCircle = true
            val fabSize = 56
            val sendButton = Unit
            val iconTile = Any()
            val avatar = profile.avatar
        """.trimIndent()

        assertThat(prohibitedAccesses(source)).containsExactly(
            "checkCircle",
            "fabSize",
            "sendButton",
            "iconTile",
            "avatar",
        ).inOrder()
    }

    private fun productionKotlinFiles(): List<File> {
        val files = repoRoot().walkTopDown()
            .onEnter { it.name != "build" && it.name != ".git" }
            .filter { file ->
                file.isFile && file.extension == "kt" && "/src/main/" in file.invariantSeparatorsPath
            }
            .toList()

        assertThat(files).isNotEmpty()
        return files
    }

    private fun prohibitedAccesses(source: String): List<String> =
        prohibitedAccessPattern.findAll(source).map { it.groupValues[1] }.toList()

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts를 찾지 못했다 — 저장소 루트 탐색 실패")
        }
        return dir
    }
}
