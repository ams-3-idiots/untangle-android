package com.untangle.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleShapes
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Shape axis for [UntangleCheckbox] (#97 — Figma "[Component] Btn" `79:305`):
 * [Circle] mirrors Btn/Checkbox_r `110:658` (할 일 완료 여부 — the pre-existing round
 * check), [Box] mirrors Btn/Checkbox_b `110:876` (AI 쪼개기 생성 후 최종 반영 여부 —
 * a rounded square, 22×22 in the design, checked = primary fill).
 */
enum class UntangleCheckboxShape { Circle, Box }

/**
 * Untangle's checkbox (TEA-293 atom restructure — renamed from `CheckCircle`):
 * unchecked = hollow outline; checked = filled container with a white check glyph.
 * Tapping anywhere on it fires [onToggle] with a press-shrink feedback
 * ([pressScaleClickable], `Role.Checkbox`), and the fill/ring cross-fades on
 * toggle while the ✓ glyph springs in (#147) so the transition reads as a settle
 * rather than a hard swap.
 *
 * Two shapes (#97): the default [UntangleCheckboxShape.Circle] draws a 1px `dimens.hairline`
 * ring (repinned from 2dp per designer Btn/Checkbox_r 24×24·1px, #99/#100), and
 * [UntangleCheckboxShape.Box] renders the Btn/Checkbox_b rounded
 * square (hairline `label.disable` outline ↔ `primary.normal` fill). The design draws
 * the box at 22dp — [size] defaults to `dimens.checkCircle` (28dp) for signature
 * compatibility, so box call sites pass the design size explicitly.
 *
 * [color] tints the control: when `null` the checkbox uses the neutral default slots
 * (`label.disable` ring / `primary.normal` fill); when set, both the unchecked ring and
 * the checked fill use that colour (the check glyph stays white). It is a generic
 * caller-supplied tint seam, so the atom stays domain-free — it never names a domain
 * concept. It was introduced for feature:todo's importance encoding (TEA-295 §4-C —
 * `colors.priority(importance)`, mapping owned by core:ui #110), but **that consumer is
 * gone since #138**: 우선순위 UI가 제품에서 은퇴하며 홈 카드·상세 시트 체크가 전부 중립색으로
 * 돌아가 현재 실호출부는 없다(preview만). The seam — and the `priority*` colour slots it
 * used to read — stay: feature:chat still renders importance through
 * `colors.priority(importance)` on its confirmation-card badge, so a tinted checkbox can
 * come back without an atom change.
 *
 * @param checked whether the box is currently ticked.
 * @param onToggle fired on tap (hoisted — the atom owns no state).
 * @param size overall diameter / edge length; defaults to `dimens.checkCircle` (28dp).
 * @param color optional tint for ring + fill; `null` keeps the default neutral slots.
 * @param shape container geometry; defaults to [UntangleCheckboxShape.Circle].
 */
@Composable
fun UntangleCheckbox(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = UntangleTheme.dimens.checkCircle,
    color: Color? = null,
    shape: UntangleCheckboxShape = UntangleCheckboxShape.Circle,
) {
    val spec = shape.spec(UntangleTheme.shapes, UntangleTheme.dimens)
    val fillColor = color ?: UntangleTheme.colors.primary.normal
    val ringColor = color ?: UntangleTheme.colors.label.disable

    // Cross-fade the fill (transparent ↔ solid) and the border colour so a toggle settles
    // instead of hard-swapping; when checked the border matches the fill → a solid disc.
    val animatedFill by animateColorAsState(
        targetValue = if (checked) fillColor else Color.Transparent,
        label = "checkboxFill",
    )
    val animatedBorder by animateColorAsState(
        targetValue = if (checked) fillColor else ringColor,
        label = "checkboxBorder",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(spec.container)
            .pressScaleClickable(onClick = onToggle, role = Role.Checkbox)
            .semantics { contentDescription = if (checked) "완료됨" else "미완료" }
            .background(animatedFill, spec.container)
            .border(spec.ringWidth, animatedBorder, spec.container),
    ) {
        // The glyph springs in rather than popping (#147) — paired with the fill cross-fade this is
        // what makes a check read as "차오른다". Exit is a short scale-out so un-checking still
        // feels immediate.
        AnimatedVisibility(
            visible = checked,
            enter = scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialScale = 0.4f,
            ) + fadeIn(tween(durationMillis = 90)),
            exit = scaleOut(tween(durationMillis = 90), targetScale = 0.6f) +
                fadeOut(tween(durationMillis = 90)),
        ) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = UntangleTheme.colors.staticWhite,
                modifier = Modifier.size(size * spec.glyphFraction),
            )
        }
    }
}

/** Resolved container geometry for one [UntangleCheckboxShape]. */
private data class CheckboxShapeSpec(val container: Shape, val ringWidth: Dp, val glyphFraction: Float)

/**
 * Resolve shape / unchecked-ring width / glyph proportion per shape axis value.
 * Circle uses a 1px `dimens.hairline` ring (repinned from 2dp — designer Btn/Checkbox_r
 * 24×24·1px, #99/#100); Box follows Btn/Checkbox_b `110:876`
 * (rx5 → `shapes.xs`, 1px ring → `dimens.hairline`, 12px glyph in a 22px box → 12/22).
 */
private fun UntangleCheckboxShape.spec(shapes: UntangleShapes, dimens: UntangleDimens): CheckboxShapeSpec =
    when (this) {
        UntangleCheckboxShape.Circle -> CheckboxShapeSpec(
            container = CircleShape,
            ringWidth = dimens.hairline,
            glyphFraction = 0.6f,
        )

        UntangleCheckboxShape.Box -> CheckboxShapeSpec(
            container = shapes.xs,
            ringWidth = dimens.hairline,
            glyphFraction = 12f / 22f,
        )
    }

@Preview(showBackground = true)
@Composable
private fun UntangleCheckboxPreview() {
    UntangleTheme {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Default neutral slots (label.disable ring / primary.normal fill).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleCheckbox(checked = false, onToggle = {})
                UntangleCheckbox(checked = true, onToggle = {})
            }
            // Importance-coloured (TEA-295 §4-C) — ring + fill tinted per level.
            listOf(
                UntangleTheme.colors.priorityHigh,
                UntangleTheme.colors.priorityMedium,
                UntangleTheme.colors.priorityLow,
            ).forEach { pc ->
                val tint = pc.strong
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UntangleCheckbox(checked = false, onToggle = {}, color = tint)
                    UntangleCheckbox(checked = true, onToggle = {}, color = tint)
                }
            }
            // Box shape (#97 Btn/Checkbox_b) — design size 22dp, passed at the call site.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleCheckbox(
                    checked = false,
                    onToggle = {},
                    size = 22.dp,
                    shape = UntangleCheckboxShape.Box,
                )
                UntangleCheckbox(
                    checked = true,
                    onToggle = {},
                    size = 22.dp,
                    shape = UntangleCheckboxShape.Box,
                )
            }
        }
    }
}
