package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Test
import org.w3c.dom.Element

/**
 * 저장소 전역 문자열 리소스 위생. app에 두는 이유는 모든 모듈의 리소스가 실제로 병합되는 지점이
 * 여기이고, 루트에서 훑으므로 나중에 생기는 모듈도 별도 배선 없이 커버되기 때문이다.
 *
 * 고정하는 불변식: **한 모듈 안에서 같은 값을 가진 키가 둘 이상 있으면 안 된다.** 값이 같은 키가
 * 둘이면 다음 사람이 어느 쪽을 쓸지 알 수 없고, 문구를 고칠 때 한쪽만 고쳐져 같은 말이 화면마다
 * 갈린다. 모듈을 넘나드는 중복은 [모듈별로 각자 소유한다]는 결정(#227)이라 실패시키지 않고
 * 목록으로만 남긴다.
 */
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

        // 실패시키지 않는다 — 모듈별 소유가 결정(#227)이라 중복 자체는 위반이 아니다.
        // 목록을 남기는 것은 "값을 고칠 때 몇 군데를 함께 봐야 하는지"를 드러내기 위해서다.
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

        // 파일을 하나도 못 찾았다면 루트 탐색이 틀린 것이다 — 조용히 통과하면 검사가 무력해진다.
        assertThat(files).isNotEmpty()

        return files.flatMap { file ->
            val module = file.relativeTo(repoRoot()).path.removeSuffix("/src/main/res/values/strings.xml")
            parse(file).map { (name, value) -> Entry(module, name, value) }
        }
    }

    /** `translatable="false"`는 사용자에게 보이는 카피가 아니라 설정값이라 위생 대상이 아니다. */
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
