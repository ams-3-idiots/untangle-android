package com.untangle.feature.widget.presentation.designsystem

import androidx.glance.unit.ColorProvider
import com.untangle.core.designsystem.theme.UntangleLightColors

/**
 * 위젯이 쓰는 색. 값의 정본은 `core:designsystem` 이고 여기는 Glance 의 색 공급자로 감싸기만
 * 한다 — 색을 복사해 두면 브랜드 색이 바뀔 때 앱만 바뀌고 위젯이 옛 색으로 남는데, 위젯은 홈
 * 화면에서 앱 아이콘과 나란히 놓여 그 어긋남이 그대로 드러난다.
 *
 * 기기 배경에서 뽑은 동적 색을 쓰지 않는다 — 시안이 고정 색을 지정하고 그 색이 앱 홈과 같다.
 * 테마를 컴포지션에서 읽지 않는 것은 Glance 가 `UntangleTheme` 의 CompositionLocal 밖에서
 * 그려지기 때문이다.
 */
internal object WidgetColors {
    private val colors = UntangleLightColors

    val surface = ColorProvider(colors.background.basic)
    val accent = ColorProvider(colors.primary.strong)
    val onAccent = ColorProvider(colors.staticWhite)
    val title = ColorProvider(colors.label.strong)
    val addButton = ColorProvider(colors.background.darkgray)
    val onAddButton = ColorProvider(colors.label.neutral)

    /**
     * 헤더 숫자·시각·빈 상태 안내가 쓰는 보조 색. Inbox 카드의 알림 시각도 같은 슬롯을 쓴다 — 같은
     * 할 일의 시각이 두 자리에서 다른 색으로 읽히지 않는다.
     */
    val secondary = ColorProvider(colors.label.neutral)
    val checkbox = ColorProvider(colors.label.assistive)
    val divider = ColorProvider(colors.line.light)

    val calendarLabel = ColorProvider(colors.label.secondary)
    val calendarBlock = ColorProvider(colors.background.darkgray)
    val calendarBlockMarker = ColorProvider(colors.label.alternative)
}

