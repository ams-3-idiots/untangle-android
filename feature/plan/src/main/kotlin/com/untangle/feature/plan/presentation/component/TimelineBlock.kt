package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.PlanContract

// 팔레트에 대응하는 시맨틱 슬롯이 없는 Figma 값이다.
private val SubtaskMetaColor = Color(0xFF8C8CA0)

private val BarWidth = 4.dp
private val SelectedBorderWidth = 1.5.dp
private val ContentStart = 18.dp
private val ContentEnd = 10.dp
private val ContentTop = 8.dp
private val CheckboxSize = 18.dp
private val MetaIconSize = 14.dp
private val MetaTopGap = 2.dp

@Composable
internal fun TimelineBlockCard(
    block: PlanContract.TimelineBlock,
    onToggleDone: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
    isSelected: Boolean = false,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.md
    val rowModifier = Modifier
        .fillMaxSize()
        .padding(start = ContentStart, end = ContentEnd)

    Box(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .then(dragModifier)
            .then(if (isSelected) Modifier.border(SelectedBorderWidth, colors.staticBlack, shape) else Modifier)
            .background(colors.background.darkgray),
    ) {
        if (!isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(BarWidth)
                    .background(colors.label.alternative),
            )
        }
        Row(
            modifier = if (block.showsSubtaskMeta) {
                rowModifier.padding(top = ContentTop)
            } else {
                rowModifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)
            },
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            verticalAlignment = if (block.showsSubtaskMeta) Alignment.Top else Alignment.CenterVertically,
        ) {
            BlockCheckbox(checked = block.isDone, onToggle = onToggleDone)
            Column(modifier = Modifier.weight(1f)) {
                BlockTitle(title = block.title, isDone = block.isDone)
                if (block.showsSubtaskMeta) {
                    Spacer(Modifier.height(MetaTopGap))
                    SubtaskMeta(completed = block.completedSubtaskCount, total = block.subtaskCount)
                }
            }
        }
    }
}

@Composable
internal fun BlockCheckbox(checked: Boolean, onToggle: () -> Unit, size: Dp = CheckboxSize) {
    val haptic = LocalHapticFeedback.current
    UntangleCheckbox(
        checked = checked,
        onToggle = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        size = size,
        color = UntangleTheme.colors.label.assistive,
    )
}

@Composable
internal fun BlockTitle(
    title: String,
    isDone: Boolean,
    style: TextStyle = UntangleTheme.typography.subtitle1.copy(fontSize = 15.sp, lineHeight = 21.sp),
) {
    val colors = UntangleTheme.colors
    Text(
        text = title,
        style = style,
        color = if (isDone) colors.label.assistive else colors.label.strong,
        textDecoration = if (isDone) TextDecoration.LineThrough else null,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SubtaskMeta(completed: Int, total: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
    ) {
        Icon(
            imageVector = UntangleIcons.Link,
            contentDescription = null,
            tint = SubtaskMetaColor,
            modifier = Modifier.size(MetaIconSize),
        )
        Text(
            text = stringResource(R.string.plan_block_subtask_progress, completed, total),
            style = UntangleTheme.typography.caption2,
            color = SubtaskMetaColor,
        )
    }
}
