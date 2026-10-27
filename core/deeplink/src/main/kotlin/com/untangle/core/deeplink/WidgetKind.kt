package com.untangle.core.deeplink

import kotlinx.serialization.Serializable

/**
 * 위젯을 세고 다시 그리고 계측하는 범위는 이 목록 하나가 정한다. [wire]는 두 플랫폼이 같은 계측 값이고,
 * 항목 이름은 저장되는 백스택에 남는다 — 릴리스에 실린 뒤에는 둘 다 바꾸지 않는다.
 */
@Serializable
enum class WidgetKind(val wire: String, val drawsTasks: Boolean) {
    Today("today", drawsTasks = true),
    CalendarDay("calendar_day", drawsTasks = true),
    Inbox("inbox", drawsTasks = true),
    Add("add", drawsTasks = false),
    Voice("voice", drawsTasks = false),
    ;

    companion object {
        fun fromWire(wire: String): WidgetKind? = entries.firstOrNull { it.wire == wire }
    }
}
