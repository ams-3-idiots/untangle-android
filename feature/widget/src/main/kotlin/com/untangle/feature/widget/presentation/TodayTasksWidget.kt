package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.untangle.feature.widget.logWidgetTaskStatusChanged
import com.untangle.feature.widget.data.di.widgetEntryPoint
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class TodayTasksWidget : GlanceAppWidget() {

    /** 가로 리사이즈 중 실제 폭을 받아 2×2와 4×2 배치를 고른다. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        // Glance가 소유한 onUpdate 코루틴 안에서 맞춘다. 여기면 두 번째 인스턴스 추가·복원도 잡고,
        // 수신기에서 Glance와 goAsync()를 두 번 소비하는 경쟁도 생기지 않는다.
        entryPoint.widgetPresence().sync()
        val repository = entryPoint.widgetTasks()
        val planLinks = entryPoint.planLinks()
        // 세션이 사는 동안 이 함수는 다시 불리지 않는다 — 바깥에서 한 번 읽어 두면 그 값이 세션
        // 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다. 그래서 컴포지션이 직접 관찰하고, 첫
        // 프레임만 여기서 읽어 빈 상태가 깜빡이지 않게 한다.
        val initial = repository.load()
        provideContent {
            val tasks by repository.observe().collectAsState(initial)
            val checkAnimation = remember { WidgetCheckAnimationState() }
            val actionScope = rememberCoroutineScope()
            TodayTasksWidgetContent(
                tasks = checkAnimation.mergeWith(tasks),
                checkFrames = checkAnimation.frames,
                planLinks = planLinks,
                onCheckTask = { task, index ->
                    if (checkAnimation.begin(task, index)) {
                        actionScope.launch {
                            // 저장은 탭과 동시에 시작한다. 200ms는 Room 쓰기 대기가 아니라
                            // RemoteViews에 체크 글리프의 크기 프레임을 보내는 시간이다.
                            val write = async { runCatching { repository.markDone(task.id) } }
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
                                    )
                                }
                            } finally {
                                checkAnimation.finish(task.id)
                            }
                        }
                    }
                },
            )
        }
    }
}
