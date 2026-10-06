package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import kotlin.math.roundToInt

private val OpenWidth = 128.dp

private enum class SwipeValue { Closed, Open }

@Composable
internal fun TodoSwipeBox(
    open: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onMoveDate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = UntangleTheme.colors
    val snapSpec = UntangleTheme.motion.spec<Float>()
    val openOffsetPx = with(LocalDensity.current) { -OpenWidth.toPx() }
    val state = remember(openOffsetPx) {
        AnchoredDraggableState(
            initialValue = if (open) SwipeValue.Open else SwipeValue.Closed,
            anchors = DraggableAnchors {
                SwipeValue.Closed at 0f
                SwipeValue.Open at openOffsetPx
            },
        )
    }
    val currentOpen by rememberUpdatedState(open)
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnClose by rememberUpdatedState(onClose)

    LaunchedEffect(state, open) {
        val target = if (open) SwipeValue.Open else SwipeValue.Closed
        if (state.settledValue != target) state.animateTo(target, snapSpec)
    }
    // currentValue는 애니메이션 도중 중간 지점에서 먼저 바뀌므로 자리가 잡힌 뒤에만 알린다.
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }.collect { settled ->
            when (settled) {
                SwipeValue.Open -> if (!currentOpen) currentOnOpen()
                SwipeValue.Closed -> if (currentOpen) currentOnClose()
            }
        }
    }
    // 닫힌 카드 뒤에 가려진 버튼이 TalkBack 포커스를 받지 않게 그리지 않는다.
    val buttonsVisible by remember(state) { derivedStateOf { state.offset < 0f } }

    Box(modifier = modifier) {
        if (buttonsVisible) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                SwipeButton(
                    icon = UntangleIcons.Trash,
                    contentDescription = stringResource(R.string.todo_delete),
                    background = colors.redVivid,
                    onClick = onDelete,
                )
                SwipeButton(
                    icon = UntangleIcons.Calendar,
                    contentDescription = stringResource(R.string.todo_card_cd_move_date),
                    background = colors.primary.strong,
                    onClick = onMoveDate,
                )
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(state.requireOffset().roundToInt(), 0) }
                .anchoredDraggable(
                    state = state,
                    orientation = Orientation.Horizontal,
                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(state, animationSpec = snapSpec),
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun SwipeButton(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    onClick: () -> Unit,
) {
    UntangleIconCircle(
        modifier = Modifier.pressScaleClickable(onClick = onClick),
        backgroundColor = background,
        contentColor = UntangleTheme.colors.staticWhite,
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

@Composable
private fun SwipeBoxPreview(open: Boolean) {
    UntangleTheme {
        Box(
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(horizontal = UntangleTheme.dimens.gutter, vertical = UntangleTheme.dimens.space4),
        ) {
            TodoSwipeBox(
                open = open,
                onOpen = {},
                onClose = {},
                onMoveDate = {},
                onDelete = {},
            ) {
                UntangleCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.todo_home_title),
                        style = UntangleTheme.typography.body1,
                        color = UntangleTheme.colors.label.strong,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun TodoSwipeBoxClosedPreview() {
    SwipeBoxPreview(open = false)
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun TodoSwipeBoxOpenPreview() {
    SwipeBoxPreview(open = true)
}
