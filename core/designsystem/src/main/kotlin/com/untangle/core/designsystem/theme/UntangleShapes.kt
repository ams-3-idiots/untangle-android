package com.untangle.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Corner radius tokens, pinned to the designer's Round scale ("[Design] UX-UI" Figma:
 * **Basic 0/5/10/15/20/25/30/35/40 + Extra 4/12**). Slot names stay app-side
 * (`xs..pill`); each slot documents whether its step was measured on a component node
 * or snapped to the nearest scale step (근사 스냅 — 디자이너 확인 대기,
 * `docs/design/designer-token-mapping-confirmation.md`). Read via `UntangleTheme.shapes`.
 *
 * Typed as [CornerBasedShape] so they are usable anywhere a `Shape` is expected.
 */
@Immutable
data class UntangleShapes(
    /** Basic 5 — 실측: Btn/Checkbox_b `110:876`(rx5)·Chip(Btn)/Level `82:932`(r5). */
    val xs: CornerBasedShape = RoundedCornerShape(5.dp),
    /** Basic 10 — 근사 스냅(스케일에 8 없음). */
    val sm: CornerBasedShape = RoundedCornerShape(10.dp),
    /** Extra 12 — 스케일에 정의된 예외 스텝. */
    val md: CornerBasedShape = RoundedCornerShape(12.dp),
    /** Basic 15 — 근사 스냅(스케일에 16 없음). */
    val lg: CornerBasedShape = RoundedCornerShape(15.dp),
    /** Basic 20 — 실측: 컴포넌트 시트 카드류 r20. */
    val card: CornerBasedShape = RoundedCornerShape(20.dp),
    /** Basic 20 — [card]와 동치(별도 실측 없음, card에 연동). */
    val xl: CornerBasedShape = RoundedCornerShape(20.dp),
    /** Basic 30 — 근사 스냅. Bottom-sheet: top corners only. */
    val sheet: CornerBasedShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    /** Fully rounded pill (chips, tabs, fab, avatars, buttons) — 스케일 밖 percent 형태. */
    val pill: CornerBasedShape = RoundedCornerShape(percent = 50),
)

val LocalUntangleShapes = staticCompositionLocalOf { UntangleShapes() }
