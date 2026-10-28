package com.untangle.feature.widget.presentation

import android.content.Context
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import com.untangle.feature.widget.WidgetKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import com.untangle.feature.widget.presentation.calendarday.CalendarDayWidget
import com.untangle.feature.widget.presentation.calendarday.CalendarDayWidgetReceiver
import com.untangle.feature.widget.presentation.inbox.InboxTasksWidget
import com.untangle.feature.widget.presentation.inbox.InboxTasksWidgetReceiver
import com.untangle.feature.widget.presentation.shortcut.AddShortcutWidget
import com.untangle.feature.widget.presentation.shortcut.AddShortcutWidgetReceiver
import com.untangle.feature.widget.presentation.shortcut.VoiceShortcutWidget
import com.untangle.feature.widget.presentation.shortcut.VoiceShortcutWidgetReceiver
import kotlin.reflect.KClass

/** 플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다. */
internal interface WidgetSurface {

    /** 지금 홈 화면에 붙어 있는 위젯의 개수를 종류마다. */
    suspend fun attachedCounts(): Map<WidgetKind, Int>

    /** 할 일을 그리는 종류의 붙어 있는 위젯 전부를 다시 그린다. */
    suspend fun updateAll()

    /** 위젯 선택 목록에 실제 모양 미리보기를 올린다. Android 15 미만은 런처가 생성 미리보기를 받지 않는다. */
    suspend fun publishPreviews()
}

@Singleton
internal class GlanceWidgetSurface @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WidgetSurface {

    override suspend fun attachedCounts(): Map<WidgetKind, Int> {
        val manager = GlanceAppWidgetManager(context)
        return WidgetKind.entries.associateWith { kind ->
            manager.getGlanceIds(glanceWidget(kind).javaClass).size
        }
    }

    override suspend fun updateAll() {
        WidgetKind.entries.filter { it.drawsTasks }.forEach { glanceWidget(it).updateAll(context) }
    }

    override suspend fun publishPreviews() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val manager = GlanceAppWidgetManager(context)
        // ponytail: 실행마다 다시 올리고 플랫폼의 호출 제한에 걸리면 버린다 — 미리보기는 언어가 바뀔 때만 달라진다.
        WidgetKind.entries.forEach { manager.setWidgetPreviews(receiver(it)) }
    }

    private fun receiver(kind: WidgetKind): KClass<out GlanceAppWidgetReceiver> = when (kind) {
        WidgetKind.Inbox -> InboxTasksWidgetReceiver::class
        WidgetKind.CalendarDay -> CalendarDayWidgetReceiver::class
        WidgetKind.Add -> AddShortcutWidgetReceiver::class
        WidgetKind.Voice -> VoiceShortcutWidgetReceiver::class
    }

    private fun glanceWidget(kind: WidgetKind): GlanceAppWidget = when (kind) {
        WidgetKind.Inbox -> InboxTasksWidget()
        WidgetKind.CalendarDay -> CalendarDayWidget()
        WidgetKind.Add -> AddShortcutWidget()
        WidgetKind.Voice -> VoiceShortcutWidget()
    }
}
