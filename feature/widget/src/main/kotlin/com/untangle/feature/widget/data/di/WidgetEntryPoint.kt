package com.untangle.feature.widget.data.di

import android.content.Context
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.ChatLinks
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.TodoLinks
import com.untangle.feature.widget.TodayTasksWidgetUpdates
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.GlanceWidgetSurface
import com.untangle.feature.widget.presentation.WidgetSurface
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.untangle.feature.widget.presentation.calendarday.CalendarDayRefreshAlarm
import com.untangle.feature.widget.presentation.calendarday.SystemCalendarDayRefreshAlarm
import com.untangle.feature.widget.presentation.util.CalendarDayTimeline

/**
 * Glance 는 위젯과 동작 콜백 인스턴스를 **직접** 만든다 — 생성자 주입이 성립하지 않아 의존을 여기서
 * 꺼낸다.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WidgetEntryPoint {
    fun widgetTasks(): WidgetTasksRepository
    fun calendarDayTimeline(): CalendarDayTimeline
    fun widgetUpdates(): TodayTasksWidgetUpdates
    fun analytics(): AnalyticsHelper
    fun planLinks(): PlanLinks
    fun chatLinks(): ChatLinks
    fun todoLinks(): TodoLinks
}

internal fun Context.widgetEntryPoint(): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

@Module
@InstallIn(SingletonComponent::class)
internal abstract class WidgetModule {

    @Binds
    abstract fun bindWidgetSurface(surface: GlanceWidgetSurface): WidgetSurface

    @Binds
    abstract fun bindCalendarDayRefreshAlarm(alarm: SystemCalendarDayRefreshAlarm): CalendarDayRefreshAlarm
}
