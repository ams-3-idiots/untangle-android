package com.untangle.core.designsystem.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

private val TOGGLE_THUMB_INSET = 2.dp

/**
 * Figma Etc/Toggle `740:514`. Material3 `Switch`는 쓰지 않는다 — thumb 크기가 상태별로
 * 달라지고 outline이 강제돼, 정본의 고정 28dp 원·무테 트랙과 어긋난다.
 */
@Composable
fun UntangleToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackWidth = UntangleTheme.dimens.space13
    val trackHeight = UntangleTheme.dimens.space8
    val thumbSize = trackHeight - TOGGLE_THUMB_INSET * 2
    val trackColor = if (checked) UntangleTheme.colors.primary.normal else UntangleTheme.colors.background.darkgray
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - thumbSize - TOGGLE_THUMB_INSET else TOGGLE_THUMB_INSET,
        label = "toggleThumbOffset",
    )

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(UntangleTheme.shapes.pill)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = thumbOffset)
                .size(thumbSize)
                .background(UntangleTheme.colors.staticWhite, CircleShape),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleTogglePreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleToggle(checked = false, onCheckedChange = {})
            UntangleToggle(checked = true, onCheckedChange = {})
        }
    }
}
