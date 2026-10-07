package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.state.AnytimeUiState
import com.untangle.feature.plan.presentation.contract.toLiftedBlock
import java.time.LocalTime

private val RowHorizontalPadding = 24.dp
private val RowVerticalPadding = 4.dp
private val LeadWidth = 56.dp
private val LeadHeight = 34.dp
private val ToggleSize = 28.dp
private val ArrowSize = 14.dp
private val ArrowOverlap = (-6).dp
private val CardGap = 4.dp
private val CardListMaxHeight = 148.dp
private val SummaryHeight = 29.dp
private val CardBarWidth = 4.dp
private val CardContentStart = 10.dp
private val CardContentEnd = 10.dp
private val CardCheckboxSize = 20.dp
private val DropZoneInsetX = 12.dp
private val DropZoneInsetY = 2.dp

internal val AnytimeCardHeight = 34.dp
internal val AnytimeCardShape = RoundedCornerShape(8.dp)
internal val AnytimeCardEnd = RowHorizontalPadding

internal val AnytimeCardStart: Dp
    @Composable get() = RowHorizontalPadding + LeadWidth + UntangleTheme.dimens.space2

@Composable
internal fun AnytimeRow(
    anytime: AnytimeUiState,
    drag: BlockDragState,
    onToggleCollapsed: () -> Unit,
    onToggleDone: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onDropTask: (String, LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dropZoneShape = UntangleTheme.shapes.md
    val dropZoneFill = colors.background.lightViolet
    val dropZoneStroke = colors.primary.light
    val hairline = UntangleTheme.dimens.hairline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { drag.anytimeArea = it.boundsInRoot() }
            .drawBehind {
                if (drag.lifted?.fromAnytime == false && drag.placedStartMinute == null) {
                    val dash = DropZoneDash.toPx()
                    inset(
                        left = DropZoneInsetX.toPx(),
                        top = DropZoneInsetY.toPx(),
                        right = DropZoneInsetX.toPx(),
                        bottom = DropZoneInsetY.toPx() + hairline.toPx(),
                    ) {
                        val outline = dropZoneShape.createOutline(size, layoutDirection, this)
                        drawOutline(outline = outline, color = dropZoneFill)
                        drawOutline(
                            outline = outline,
                            color = dropZoneStroke,
                            style = Stroke(
                                width = DropZoneStrokeWidth.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                            ),
                        )
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = RowHorizontalPadding, vertical = RowVerticalPadding),
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            verticalAlignment = Alignment.Top,
        ) {
            if (anytime.showsToggle) {
                CollapseToggle(isCollapsed = anytime.isCollapsed, onClick = onToggleCollapsed)
            } else {
                Spacer(Modifier.size(LeadWidth, LeadHeight))
            }
            if (anytime.isCollapsed) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(SummaryHeight)
                        .pressScaleClickable(onClick = onToggleCollapsed),
                ) {
                    Text(
                        text = stringResource(R.string.plan_anytime_summary, anytime.remainingCount),
                        style = UntangleTheme.typography.body3,
                        color = colors.label.neutral,
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(CardGap),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(max = CardListMaxHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    anytime.tasks.forEach { task ->
                        key(task.id) {
                            AnytimeCard(
                                title = task.title,
                                isDone = task.isDone,
                                onToggleDone = { onToggleDone(task.id) },
                                onClick = { onOpenTask(task.id) },
                                modifier = Modifier.graphicsLayer {
                                    alpha = if (drag.placedStartMinute == null && drag.lifted?.block?.taskId == task.id) {
                                        DRAG_SOURCE_ALPHA
                                    } else {
                                        1f
                                    }
                                },
                                dragModifier = if (task.isDone) {
                                    Modifier
                                } else {
                                    Modifier.blockDragGesture(
                                        block = remember(task) { task.toLiftedBlock() },
                                        drag = drag,
                                        onDrop = { startTime -> startTime?.let { onDropTask(task.id, it) } },
                                        fromAnytime = true,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(UntangleTheme.dimens.hairline)
                .background(colors.line.normal),
        )
    }
}

@Composable
private fun CollapseToggle(isCollapsed: Boolean, onClick: () -> Unit) {
    val description = stringResource(
        if (isCollapsed) R.string.plan_anytime_cd_expand else R.string.plan_anytime_cd_collapse,
    )
    val tint = UntangleTheme.colors.label.neutral
    val upper = if (isCollapsed) UntangleIcons.ArrowUp else UntangleIcons.ArrowDown
    val lower = if (isCollapsed) UntangleIcons.ArrowDown else UntangleIcons.ArrowUp

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(LeadWidth, LeadHeight)
            .pressScaleClickable(onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ArrowOverlap, Alignment.CenterVertically),
            modifier = Modifier.size(ToggleSize),
        ) {
            Icon(imageVector = upper, contentDescription = null, tint = tint, modifier = Modifier.size(ArrowSize))
            Icon(imageVector = lower, contentDescription = null, tint = tint, modifier = Modifier.size(ArrowSize))
        }
    }
}

@Composable
internal fun AnytimeCard(
    title: String,
    isDone: Boolean,
    onToggleDone: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(AnytimeCardHeight)
            .clip(AnytimeCardShape)
            .clickable(onClick = onClick)
            .then(dragModifier)
            .background(colors.background.darkgray),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(CardBarWidth)
                .background(colors.label.alternative),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            modifier = Modifier
                .weight(1f)
                .padding(start = CardContentStart, end = CardContentEnd),
        ) {
            BlockCheckbox(checked = isDone, onToggle = onToggleDone, size = CardCheckboxSize)
            Box(modifier = Modifier.weight(1f)) {
                BlockTitle(title = title, isDone = isDone, style = UntangleTheme.typography.body3)
            }
        }
    }
}
