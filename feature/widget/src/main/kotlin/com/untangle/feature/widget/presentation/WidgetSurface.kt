package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.untangle.feature.widget.WidgetKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다. */
internal interface WidgetSurface {

    /** 지금 홈 화면에 붙어 있는 위젯의 개수를 종류마다. */
    suspend fun attachedCounts(): Map<WidgetKind, Int>

    /** 할 일을 그리는 종류의 붙어 있는 위젯 전부를 다시 그린다. */
    suspend fun updateAll()
}

@Singleton
internal class GlanceWidgetSurface @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WidgetSurface {

    override suspend fun attachedCounts(): Map<WidgetKind, Int> {
        val manager = GlanceAppWidgetManager(context)
        return WidgetKind.entries.associateWith { kind ->
            glanceWidget(kind)?.let { manager.getGlanceIds(it.javaClass).size } ?: 0
        }
    }

    override suspend fun updateAll() {
        WidgetKind.entries.filter { it.drawsTasks }.forEach { glanceWidget(it)?.updateAll(context) }
    }

    private fun glanceWidget(kind: WidgetKind): GlanceAppWidget? = when (kind) {
        WidgetKind.Today -> TodayTasksWidget()
        WidgetKind.Add -> AddShortcutWidget()
        WidgetKind.Voice -> VoiceShortcutWidget()
        // TODO(#835·#836): 각 종류의 위젯을 만들면 여기에 잇는다.
        WidgetKind.CalendarDay, WidgetKind.Inbox -> null
    }
}
