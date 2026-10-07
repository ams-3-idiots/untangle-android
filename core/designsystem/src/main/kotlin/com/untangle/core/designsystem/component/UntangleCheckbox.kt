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

/** Figma "[Component] Btn" `79:305` — Btn/Checkbox_r `110:658` · Btn/Checkbox_b `110:876`. */
enum class UntangleCheckboxShape { Circle, Box }

/**
 * [size] 기본값은 `dimens.checkCircle`(28dp)이지만 디자인의 Box는 22dp라 Box 호출부는
 * 크기를 직접 넘겨야 한다.
 *
 * [onToggle]이 null이면 클릭과 "완료됨/미완료" 낭독을 붙이지 않는 장식 표시다. 누름과 상태 낭독은 부모가 맡는다.
 *
 * [color]는 채움과 테두리를 함께 덮어쓴다 — 미완료 테두리도 같은 색이 되므로,
 * 빈 원을 기본 테두리로 두려면 checked일 때만 넘긴다.
 *
 * 터치 영역은 [size]가 48dp 미만이어도 Compose의 포인터 hit test가 `minimumTouchTargetSize`(48dp)까지
 * 레이아웃 변화 없이 넓혀 잡는다. 형제의 직접 hit과 클립된 조상의 경계는 그 확장을 끊는다.
 */
@Composable
fun UntangleCheckbox(
    checked: Boolean,
    onToggle: (() -> Unit)?,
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
            .then(
                if (onToggle != null) {
                    Modifier
                        .pressScaleClickable(onClick = onToggle, role = Role.Checkbox)
                        .semantics { contentDescription = if (checked) checkedCd else uncheckedCd }
                } else {
                    Modifier
                },
            )
            .background(animatedFill, spec.container)
            .border(spec.ringWidth, animatedBorder, spec.container),
    ) {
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

private data class CheckboxShapeSpec(val container: Shape, val ringWidth: Dp, val glyphFraction: Float)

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
