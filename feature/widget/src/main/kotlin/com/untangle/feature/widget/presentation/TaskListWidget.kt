package com.untangle.feature.widget.presentation

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.untangle.feature.widget.WidgetKind
import com.untangle.feature.widget.data.di.WidgetEntryPoint
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.domain.model.WidgetCompletion
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.logWidgetTaskStatusChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** 목록 위젯 종류마다 다른 것 — 머리 제목과 누르는 자리마다 여는 링크. 인자는 머리 숫자다. */
internal class TaskListWidgetSpec(
    @param:StringRes val title: Int,
    val home: (remainingCount: Int) -> Uri,
    val add: (remainingCount: Int) -> Uri,
    val row: (task: WidgetTask, remainingCount: Int) -> Uri,
)

/**
 * 할 일 목록을 그리는 위젯의 세션. 읽는 행·체크 전이·링크는 종류가 정한다 — 체크가 어느 전이를
 * 쓸지는 행이 들고 있는 날짜가 아니라 체크가 나온 위젯이 정한다.
 */
internal abstract class TaskListWidget(private val kind: WidgetKind) : GlanceAppWidget() {

    /** 가로 리사이즈 중 실제 폭을 받아 2×2와 4×2 배치를 고른다. */
    override val sizeMode: SizeMode = SizeMode.Exact

    protected abstract fun WidgetTasksRepository.observeRows(): Flow<List<WidgetTask>>

    protected abstract suspend fun WidgetTasksRepository.loadRows(): List<WidgetTask>

    protected abstract suspend fun WidgetTasksRepository.complete(id: String): WidgetCompletion?

    protected abstract fun spec(entryPoint: WidgetEntryPoint): TaskListWidgetSpec

    override val previewSizeMode = TASK_LIST_PREVIEW_SIZE_MODE

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val spec = spec(context.widgetEntryPoint())
        val tasks = previewTasks(context, timed = false)
        provideContent { TaskListWidgetContent(tasks, emptyMap(), spec) { _, _ -> } }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        val repository = entryPoint.widgetTasks()
        val spec = spec(entryPoint)
        // 세션이 사는 동안 이 함수는 다시 불리지 않는다 — 바깥에서 한 번 읽어 두면 그 값이 세션
        // 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다. 그래서 컴포지션이 직접 관찰하고, 첫
        // 프레임만 여기서 읽어 빈 상태가 깜빡이지 않게 한다.
        val initial = repository.loadRows()
        provideContent {
            val tasks by repository.observeRows().collectAsState(initial)
            val checkAnimation = remember { WidgetCheckAnimationState() }
            val actionScope = rememberCoroutineScope()
            TaskListWidgetContent(
                tasks = checkAnimation.mergeWith(tasks),
                checkFrames = checkAnimation.frames,
                spec = spec,
                onCheckTask = { task, index ->
                    actionScope.checkWidgetTask(entryPoint, checkAnimation, task, index, kind) { repository.complete(it) }
                },
            )
        }
    }
}

/** 저장은 탭과 동시에 시작한다. 200ms는 Room 쓰기 대기가 아니라 RemoteViews에 체크 글리프의 크기 프레임을 보내는 시간이다. */
internal fun CoroutineScope.checkWidgetTask(
    entryPoint: WidgetEntryPoint,
    checkAnimation: WidgetCheckAnimationState,
    task: WidgetTask,
    index: Int,
    kind: WidgetKind,
    complete: suspend (id: String) -> WidgetCompletion?,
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
            val transitioned = write.await().getOrThrow()
            if (transitioned != null) {
                entryPoint.analytics().logWidgetTaskStatusChanged(
                    task.id,
                    transitioned.sizeAtCreation,
                    transitioned.isSample,
                    kind,
                )
            }
        } finally {
            checkAnimation.finish(task.id)
        }
    }
}
