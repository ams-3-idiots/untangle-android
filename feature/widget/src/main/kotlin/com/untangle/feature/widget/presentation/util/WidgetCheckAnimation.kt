package com.untangle.feature.widget.presentation.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.data.di.WidgetEntryPoint
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.logWidgetTaskStatusChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val CHECK_ANIMATION_FRAME_COUNT = 5
internal const val CHECK_ANIMATION_FRAME_MILLIS = 40L

private val CHECK_GLYPH_FRACTIONS = floatArrayOf(0.24f, 0.46f, 0.68f, 0.56f, 0.60f)

private data class RunningCheckAnimation(
    val task: WidgetTask,
    val originalIndex: Int,
    val frame: Int = 0,
)

/** Room에서 행이 먼저 빠져도 200ms 프레임이 끝날 때까지 원래 자리에 스냅샷을 유지한다. */
internal class WidgetCheckAnimationState {
    private var animations by mutableStateOf<Map<String, RunningCheckAnimation>>(emptyMap())

    val frames: Map<String, Int>
        get() = animations.mapValues { (_, animation) -> animation.frame }

    fun begin(task: WidgetTask, originalIndex: Int): Boolean {
        if (task.id in animations) return false
        animations += task.id to RunningCheckAnimation(task, originalIndex)
        return true
    }

    fun advance(taskId: String) {
        val current = animations[taskId] ?: return
        if (current.frame >= CHECK_ANIMATION_FRAME_COUNT - 1) return
        animations += taskId to current.copy(frame = current.frame + 1)
    }

    fun finish(taskId: String) {
        animations -= taskId
    }

    fun mergeWith(tasks: List<WidgetTask>): List<WidgetTask> {
        if (animations.isEmpty()) return tasks
        val merged = tasks.toMutableList()
        animations.values.sortedBy(RunningCheckAnimation::originalIndex).forEach { animation ->
            if (merged.none { it.id == animation.task.id }) {
                merged.add(animation.originalIndex.coerceIn(0, merged.size), animation.task)
            }
        }
        return merged
    }
}

/** 저장은 탭과 동시에 시작한다. 200ms는 Room 쓰기 대기가 아니라 RemoteViews에 체크 글리프의 크기 프레임을 보내는 시간이다. */
internal fun CoroutineScope.checkWidgetTask(
    entryPoint: WidgetEntryPoint,
    checkAnimation: WidgetCheckAnimationState,
    task: WidgetTask,
    index: Int,
    kind: WidgetKind,
    complete: suspend (id: String) -> Boolean,
) {
    if (!checkAnimation.begin(task, index)) return
    launch {
        val write = async { runCatching { complete(task.id) } }
        try {
            repeat(CHECK_ANIMATION_FRAME_COUNT - 1) {
                delay(CHECK_ANIMATION_FRAME_MILLIS)
                checkAnimation.advance(task.id)
            }
            delay(CHECK_ANIMATION_FRAME_MILLIS)
            if (write.await().getOrThrow()) {
                entryPoint.analytics().logWidgetTaskStatusChanged(task.id, task.estimatedMinutes, task.isSample, kind)
            }
        } finally {
            checkAnimation.finish(task.id)
        }
    }
}

internal fun checkGlyphFraction(frame: Int): Float =
    CHECK_GLYPH_FRACTIONS[frame.coerceIn(CHECK_GLYPH_FRACTIONS.indices)]
