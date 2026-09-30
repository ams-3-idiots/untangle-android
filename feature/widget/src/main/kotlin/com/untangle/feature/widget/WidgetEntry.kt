package com.untangle.feature.widget

import android.net.Uri
import androidx.core.net.toUri
import com.untangle.core.common.time.logicalTodayKey

/** URI identity로 동작을 가르며, 알림 탭 계측과 섞이지 않도록 알림 스킴과 분리한다. */
internal const val WIDGET_SCHEME: String = "untangle-widget"

sealed interface WidgetEntry {
    /**
     * 진입 시점에 위젯이 들고 있던 **남은 할 일의 전체 개수**(헤더 숫자와 같은 값). 화면에 보이던
     * 행 수를 실으면 위젯 크기에 따라 달라지는 값이 들어가 사용자 사이의 비교가 성립하지 않는다.
     * 옛 URI 로 들어오면 값이 없다.
     */
    val remainingCount: Int?

    /** 헤더·빈 상태·여백 — 앱 홈만 연다. */
    data class Home(override val remainingCount: Int?) : WidgetEntry

    /** `+` — 앱 홈을 열면서 추가 시트를 편다. */
    data class AddTodo(override val remainingCount: Int?) : WidgetEntry

    /** 행의 제목 — 그 할 일의 수정 시트를 연다. [logicalDay] 는 행이 배정된 날이고 옛 URI 에는 없다. */
    data class OpenTodo(
        val taskId: String,
        val logicalDay: String?,
        val isSample: Boolean,
        override val remainingCount: Int?,
    ) : WidgetEntry {
        val isCurrentLogicalDay: Boolean
            get() = logicalDay == null || logicalDay == logicalTodayKey()
    }
}

private const val HOME_HOST = "home"
private const val ADD_HOST = "add"
private const val TASK_HOST = "task"
private const val DAY_PARAM = "day"
private const val IS_SAMPLE_PARAM = "is_sample"
private const val REMAINING_PARAM = "remaining"

fun widgetEntryFrom(uri: Uri?): WidgetEntry? {
    if (uri?.scheme != WIDGET_SCHEME) return null
    val remaining = uri.getQueryParameter(REMAINING_PARAM)?.toIntOrNull()
    return when (uri.host) {
        HOME_HOST -> WidgetEntry.Home(remaining)
        ADD_HOST -> WidgetEntry.AddTodo(remaining)
        TASK_HOST -> uri.lastPathSegment
            ?.takeIf { it.isNotBlank() }
            ?.let {
                WidgetEntry.OpenTodo(
                    taskId = it,
                    logicalDay = uri.getQueryParameter(DAY_PARAM),
                    isSample = uri.getBooleanQueryParameter(IS_SAMPLE_PARAM, false),
                    remainingCount = remaining,
                )
            }
        else -> null
    }
}

internal fun widgetHomeUri(remainingCount: Int): Uri = widgetUri(HOME_HOST, remainingCount)

internal fun widgetAddUri(remainingCount: Int): Uri = widgetUri(ADD_HOST, remainingCount)

/** task마다, 그리고 날짜마다 URI identity가 달라야 PendingIntent가 서로를 덮어쓰지 않는다. */
internal fun widgetTaskUri(taskId: String, logicalDay: String, isSample: Boolean, remainingCount: Int): Uri =
    widgetUri("$TASK_HOST/$taskId", remainingCount)
        .buildUpon()
        .appendQueryParameter(DAY_PARAM, logicalDay)
        .appendQueryParameter(IS_SAMPLE_PARAM, isSample.toString())
        .build()

private fun widgetUri(path: String, remainingCount: Int): Uri =
    "$WIDGET_SCHEME://$path?$REMAINING_PARAM=$remainingCount".toUri()
