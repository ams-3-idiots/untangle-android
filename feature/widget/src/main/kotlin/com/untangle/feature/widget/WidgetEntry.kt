package com.untangle.feature.widget

import android.net.Uri
import androidx.core.net.toUri
import com.untangle.core.common.time.logicalTodayKey

/** URI identity로 동작을 가르며, 알림 탭 계측과 섞이지 않도록 알림 스킴과 분리한다. */
internal const val WIDGET_SCHEME: String = "untangle-widget"

sealed interface WidgetEntry {

    data object Home : WidgetEntry

    data object AddTodo : WidgetEntry

    data class OpenTodo(val taskId: String, val logicalDay: String?) : WidgetEntry {
        val isCurrentLogicalDay: Boolean
            get() = logicalDay == null || logicalDay == logicalTodayKey()
    }
}

private const val HOME_HOST = "home"
private const val ADD_HOST = "add"
private const val TASK_HOST = "task"
private const val DAY_PARAM = "day"

fun widgetEntryFrom(uri: Uri?): WidgetEntry? {
    if (uri?.scheme != WIDGET_SCHEME) return null
    return when (uri.host) {
        HOME_HOST -> WidgetEntry.Home
        ADD_HOST -> WidgetEntry.AddTodo
        TASK_HOST -> uri.lastPathSegment
            ?.takeIf { it.isNotBlank() }
            ?.let { WidgetEntry.OpenTodo(it, uri.getQueryParameter(DAY_PARAM)) }
        else -> null
    }
}

internal fun widgetHomeUri(): Uri = "$WIDGET_SCHEME://$HOME_HOST".toUri()

internal fun widgetAddUri(): Uri = "$WIDGET_SCHEME://$ADD_HOST".toUri()

/** task마다 URI identity가 달라야 PendingIntent가 서로를 덮어쓰지 않는다. */
internal fun widgetTaskUri(taskId: String, logicalDay: String): Uri =
    "$WIDGET_SCHEME://$TASK_HOST/$taskId?$DAY_PARAM=$logicalDay".toUri()
