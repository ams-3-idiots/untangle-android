package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Test
import org.w3c.dom.Element

class StringResourceHygieneTest {

    private data class Entry(val module: String, val name: String, val value: String)

    @Test
    fun `한 모듈 안에 값이 같은 문자열 리소스가 둘 이상 있으면 안 된다`() {
        val offenders = entries()
            .groupBy { it.module }
            .mapValues { (_, rows) ->
                rows.groupBy { it.value }.filterValues { it.size > 1 }
            }
            .filterValues { it.isNotEmpty() }

        val report = offenders.entries.joinToString("\n") { (module, dupes) ->
            val lines = dupes.entries.joinToString("\n") { (value, rows) ->
                "    \"$value\" ← ${rows.joinToString(", ") { it.name }}"
            }
            "  $module\n$lines"
        }

        assertWithMessage(
            "같은 값의 키가 둘 이상인 모듈. 하나로 합치거나, 갈라져야 할 이유가 있으면 값을 다르게 하라.\n$report",
        ).that(offenders.keys).isEmpty()
    }

    @Test
    fun `모듈 간 동일 값은 실패가 아니라 목록으로 보고한다`() {
        val shared = entries()
            .groupBy { it.value }
            .filterValues { rows -> rows.map { it.module }.distinct().size > 1 }

        // 모듈별 소유가 결정이라 모듈 간 중복은 위반이 아니다 — 단언 없이 목록만 남긴다.
        println("모듈 간 동일 값 ${shared.size}건")
        shared.forEach { (value, rows) ->
            println("  \"$value\" ← ${rows.joinToString(", ") { "${it.module}:${it.name}" }}")
        }
        assertThat(shared.keys).isNotNull()
    }

    private fun entries(): List<Entry> {
        val files = repoRoot().walkTopDown()
            .onEnter { it.name != "build" && it.name != ".git" }
            .filter { it.isFile && it.path.endsWith("src/main/res/values/strings.xml") }
            .toList()

        // 루트 탐색이 틀려 0개를 훑으면 두 검사 모두 vacuous green 이 된다.
        assertThat(files).isNotEmpty()

        return files.flatMap { file ->
            val module = file.relativeTo(repoRoot()).path.removeSuffix("/src/main/res/values/strings.xml")
            parse(file).map { (name, value) -> Entry(module, name, value) }
        }
    }

    private fun parse(file: File): List<Pair<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { it.getAttribute("translatable") != "false" }
            .map { it.getAttribute("name") to it.textContent }
    }

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts를 찾지 못했다 — 저장소 루트 탐색 실패")
        }
        return dir
    }
}
