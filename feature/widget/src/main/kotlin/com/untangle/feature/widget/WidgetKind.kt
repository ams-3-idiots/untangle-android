package com.untangle.feature.widget

/** 위젯을 세고 다시 그리고 계측하는 범위는 이 목록 하나가 정한다. [wire]는 두 플랫폼이 같은 계측 값이라 릴리스 뒤 바꾸지 않는다. */
internal enum class WidgetKind(val wire: String, val drawsTasks: Boolean) {
    Today("today", drawsTasks = true),
    CalendarDay("calendar_day", drawsTasks = true),
    Inbox("inbox", drawsTasks = true),
    Add("add", drawsTasks = false),
    Voice("voice", drawsTasks = false),
}
