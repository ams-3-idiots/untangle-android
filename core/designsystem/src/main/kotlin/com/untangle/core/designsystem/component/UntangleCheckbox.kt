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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.R
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleShapes
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Shape axis for [UntangleCheckbox] (Figma "[Component] Btn" `79:305`):
 * [Circle] mirrors Btn/Checkbox_r `110:658` (할 일 완료 여부), [Box] mirrors
 * Btn/Checkbox_b `110:876` (AI 쪼개기 확정 여부 — rounded square, 22×22 in the design).
 */
enum class UntangleCheckboxShape { Circle, Box }

/**
 * Untangle's checkbox: unchecked = hollow outline; checked = filled container with a
 * white check glyph. Tapping anywhere fires [onToggle] (hoisted — the atom owns no
 * state); the fill/ring cross-fades and the ✓ glyph springs in so the transition reads
 * as a settle rather than a hard swap. The design draws the Box shape at 22dp — [size]
 * defaults to `dimens.checkCircle` (28dp), so box call sites pass the design size.
 *
 * [color] tints both the unchecked ring and the checked fill (glyph stays white);
 * `null` keeps the neutral default slots. A generic caller-supplied tint seam — the
 * atom stays domain-free. 현재 실호출부는 없지만(preview만) 시임은 유지: 우선순위
 * 틴트가 아톰 변경 없이 복귀할 수 있다.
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
    // `semantics { }` is not a composable scope — read both labels here and capture them.
    val checkedCd = stringResource(R.string.ds_checkbox_cd_checked)
    val uncheckedCd = stringResource(R.string.ds_checkbox_cd_unchecked)

    // When checked the border matches the fill → a solid disc.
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
            .semantics { contentDescription = if (checked) checkedCd else uncheckedCd }
            .background(animatedFill, spec.container)
            .border(spec.ringWidth, animatedBorder, spec.container),
    ) {
        // Spring-in makes a check read as "차오른다"; exit is a short scale-out so
        // un-checking still feels immediate.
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
 * Circle uses a 1px `dimens.hairline` ring (designer Btn/Checkbox_r 24×24·1px);
 * Box follows Btn/Checkbox_b `110:876` (rx5 → `shapes.xs`, 1px ring, 12/22 glyph).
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleCheckbox(checked = false, onToggle = {})
                UntangleCheckbox(checked = true, onToggle = {})
            }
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
