package com.untangle.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Corner radius tokens, pinned to the designer's Round scale (#97 — "[Design] UX-UI"
 * Figma): **Basic 0/5/10/15/20/25/30/35/40 + Extra 4/12**. Slot names stay app-side
 * (`xs..pill`); each slot documents which scale step it pins and whether that step was
 * measured on a component node or snapped to the nearest scale step (근사 스냅 —
 * 디자이너 확인 대기, `docs/design/designer-token-mapping-confirmation.md` #97 절).
 * Read via `UntangleTheme.shapes`.
 *
 * Typed as [CornerBasedShape] so they are usable anywhere a `Shape` is expected.
 */
@Immutable
data class UntangleShapes(
    /**
     * Basic 5 — 실측: Btn/Checkbox_b `110:876`(rx5)·Chip(Btn)/Level `82:932`(r5)·
     * 카드 "다음 작업" 행. 최소 라운드 스텝 (#97 신설).
     */
    val xs: CornerBasedShape = RoundedCornerShape(5.dp),
    /** Basic 10 — 근사 스냅(구 8dp, 스케일에 8 없음 → 10). */
    val sm: CornerBasedShape = RoundedCornerShape(10.dp),
    /** Extra 12 — 스케일에 정의된 예외 스텝 그대로 유지. */
    val md: CornerBasedShape = RoundedCornerShape(12.dp),
    /** Basic 15 — 근사 스냅(구 16dp, 스케일에 16 없음 → 15). */
    val lg: CornerBasedShape = RoundedCornerShape(15.dp),
    /** Basic 20 — 실측: 컴포넌트 시트 카드류 r20 (구 24dp). */
    val card: CornerBasedShape = RoundedCornerShape(20.dp),
    /** Basic 20 — [card]와 동치 유지(별도 실측 없음, card 재피닝에 연동). */
    val xl: CornerBasedShape = RoundedCornerShape(20.dp),
    /** Basic 30 — 근사 스냅(구 32dp). Bottom-sheet: top corners only. */
    val sheet: CornerBasedShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    /** Fully rounded pill (chips, tabs, fab, avatars, buttons) — 스케일 밖 percent 형태 유지. */
    val pill: CornerBasedShape = RoundedCornerShape(percent = 50),
)

val LocalUntangleShapes = staticCompositionLocalOf { UntangleShapes() }
