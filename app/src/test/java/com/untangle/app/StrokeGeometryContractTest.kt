package com.untangle.app

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class StrokeGeometryContractTest {

    @Test
    fun `타이머 링 두께는 14dp다`() {
        val source = File(repoRoot(), TIMER_RING_FILE).readText()

        assertThat(Regex("""(?m)^private val RING_STROKE = 14\.dp$""").findAll(source).toList())
            .hasSize(1)
        assertThat(Regex("""Stroke\(width = RING_STROKE\.toPx\(\)""").findAll(source).toList())
            .hasSize(1)
    }

    @Test
    fun `두 드롭존은 1점5dp 두께와 6대4 점선을 함께 사용한다`() {
        val root = repoRoot()
        val timeline = File(root, DAY_TIMELINE_FILE).readText()
        val consumers = timeline + File(root, ANYTIME_ROW_FILE).readText()

        assertThat(Regex("""(?m)^internal val DropZoneStrokeWidth = 1\.5\.dp$""").findAll(timeline).toList())
            .hasSize(1)
        assertThat(Regex("""(?m)^internal val DropZoneDash = 6\.dp$""").findAll(timeline).toList())
            .hasSize(1)
        assertThat(Regex("""(?m)^internal val DropZoneGap = 4\.dp$""").findAll(timeline).toList())
            .hasSize(1)
        assertThat(Regex("""DropZoneStrokeWidth\.toPx\(\)""").findAll(consumers).toList())
            .hasSize(2)
        assertThat(Regex("""DropZoneDash\.toPx\(\)""").findAll(consumers).toList())
            .hasSize(2)
        assertThat(Regex("""DropZoneGap\.toPx\(\)""").findAll(consumers).toList())
            .hasSize(2)
    }

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts를 찾지 못했다 — 저장소 루트 탐색 실패")
        }
        return dir
    }

    private companion object {
        const val TIMER_RING_FILE =
            "feature/timer/impl/src/main/kotlin/com/untangle/feature/timer/presentation/component/TimerRing.kt"
        const val DAY_TIMELINE_FILE =
            "feature/plan/impl/src/main/kotlin/com/untangle/feature/plan/presentation/component/DayTimeline.kt"
        const val ANYTIME_ROW_FILE =
            "feature/plan/impl/src/main/kotlin/com/untangle/feature/plan/presentation/component/AnytimeRow.kt"
    }
}
