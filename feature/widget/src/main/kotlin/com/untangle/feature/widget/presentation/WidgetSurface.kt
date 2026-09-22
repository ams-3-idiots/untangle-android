package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다. */
internal interface WidgetSurface {

    /** 지금 홈 화면에 붙어 있는 이 위젯의 개수. */
    suspend fun attachedCount(): Int

    /** 붙어 있는 위젯 전부를 다시 그린다. */
    suspend fun refreshAll()
}

@Singleton
internal class GlanceWidgetSurface @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WidgetSurface {

    override suspend fun attachedCount(): Int =
        GlanceAppWidgetManager(context).getGlanceIds(TodayTasksWidget::class.java).size

    override suspend fun refreshAll() = TodayTasksWidget().updateAll(context)
}

