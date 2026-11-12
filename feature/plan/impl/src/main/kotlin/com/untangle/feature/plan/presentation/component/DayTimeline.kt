package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.untangle.core.common.time.formatHour
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.appLocale
import com.untangle.core.ui.component.clockLabel
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.util.COLUMN_GAP_DP
import com.untangle.feature.plan.presentation.util.HOUR_HEIGHT_DP
import com.untangle.feature.plan.presentation.util.MINUTES_PER_DAY
import com.untangle.feature.plan.presentation.util.ResizeEdge
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.blockTopDp
import com.untangle.feature.plan.presentation.util.hasBottomHandle
import com.untangle.feature.plan.presentation.util.minutesToDp
import com.untangle.feature.plan.presentation.util.showsSubtaskMeta
import com.untangle.feature.plan.presentation.util.visibleHourMarks
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val GridLineStart = 58.dp
private val BlockAreaStart = 64.dp
private val HourLabelWidth = 56.dp
private val HourLabelHeight = 14.dp
private val NowLineThickness = 2.dp
private val TimelineHeight = minutesToDp(MINUTES_PER_DAY).dp
private const val HOURS_PER_DAY = MINUTES_PER_DAY / 60

// 끄는 블록의 자동 스크롤만 Figma에 없는 동작 값이다.
private val EdgeScrollBand = 48.dp
private const val EDGE_DWELL_MS = 300L
private val EdgeScrollSpeed = 320.dp
internal const val DRAG_SOURCE_ALPHA = 0.3f
internal val DropZoneStrokeWidth = 1.5.dp
internal val DropZoneDash = 6.dp
internal val DropZoneGap = 4.dp

@Composable
internal fun DayTimeline(
    state: PlanContract.State,
    onIntent: (PlanContract.Intent) -> Unit,
    onOpenTask: (String) -> Unit,
    drag: BlockDragState,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(state.day, state.tasks, state.events, state.pendingStarts, state.pendingDroppedAt, state.pendingResizes) { state.blocks }
    val eventBlocks = remember(state.day, state.tasks, state.events, state.pendingStarts, state.pendingDroppedAt, state.pendingResizes) { state.eventBlocks }
    val now = rememberNow()
    val nowDate = now.toLocalDate()
    val nowMinute = state.nowMinute(now)
    val density = LocalDensity.current
    val timelineVerticalPadding = UntangleTheme.dimens.space4
    val currentOnIntent by rememberUpdatedState(onIntent)

    // 화면을 켠 채 자정을 넘기면 RESUMED가 다시 오지 않으므로, 날짜가 바뀐 순간 논리적 오늘을 다시 읽게 한다.
    LaunchedEffect(nowDate) {
        if (nowDate != state.today) currentOnIntent(PlanContract.Intent.Resumed)
    }

    BoxWithConstraints(modifier = modifier.onGloballyPositioned { drag.viewport = it.boundsInRoot() }) {
        val viewportPx = constraints.maxHeight
        // 날짜가 바뀌면 ScrollState를 새로 만들어 새 날의 초기 위치에서 시작한다.
        key(state.day) {
            val day = state.day
            val initialScroll = state.restoredScrollPx
                ?: density.scrollPxFor(state.scrollTarget(now), viewportPx, timelineVerticalPadding)
            // 설정 화면으로 나가는 전환 중에는 하단 바가 사라져 뷰포트가 커지고 값이 낮아진 maxValue로 깎인다.
            // 그래서 떠날 때 값(onDispose·rememberSaveable)을 쓰지 않고, 스크롤이 멈출 때마다 저장한 값만 복원한다.
            val scrollState = remember { ScrollState(initialScroll) }
            val cardViewport = rememberPlanCardViewport()
            val visibleHours = remember(scrollState, viewportPx, density, timelineVerticalPadding) {
                derivedStateOf {
                    with(density) {
                        visibleHourMarks(
                            scrollDp = scrollState.value.toDp().value,
                            viewportDp = viewportPx.toDp().value,
                            paddingDp = timelineVerticalPadding.value,
                        )
                    }
                }
            }

            LaunchedEffect(scrollState) {
                snapshotFlow { scrollState.isScrollInProgress }
                    .filter { !it }
                    .collect { currentOnIntent(PlanContract.Intent.SaveScroll(day, scrollState.value)) }
            }

            DisposableEffect(Unit) {
                onDispose {
                    drag.clear()
                    drag.clearResize()
                    drag.clearSelection()
                }
            }

            DisposableEffect(scrollState) {
                drag.timelineScroll = scrollState
                onDispose { drag.timelineScroll = null }
            }

            // 놓은 블록은 방출이 같은 시각을 실을 때까지 놓은 자리에 둔다. 언제든지 줄에서 온 카드는 방출 전 시각이 null이라 곧바로 지우고 pendingStarts가 그린다(쓰기 실패는 PlanRoute가 지운다).
            LaunchedEffect(state.tasks, drag.placedStartMinute) {
                val placed = drag.placedStartMinute ?: return@LaunchedEffect
                val taskId = drag.lifted?.block?.taskId ?: return@LaunchedEffect
                val startTime = state.tasks.firstOrNull { it.id == taskId }?.startTime
                if (startTime == null || startTime.hour * 60 + startTime.minute == placed) drag.clear()
            }

            // 길이를 놓은 블록은 State가 같은 시작·길이를 그릴 때까지 놓은 값으로 둔다. 쓰기 실패는 PlanRoute가 지운다.
            LaunchedEffect(blocks, drag.placedResize) {
                val placed = drag.placedResize ?: return@LaunchedEffect
                val taskId = drag.resizing?.block?.taskId ?: return@LaunchedEffect
                val block = blocks.firstOrNull { it.taskId == taskId }
                if (block == null || (block.startMinute == placed.startMinute && block.blockMinutes == placed.minutes)) drag.clearResize()
            }

            LaunchedEffect(blocks, drag.selectedTaskId) {
                val selected = drag.selectedTaskId ?: return@LaunchedEffect
                if (blocks.none { it.taskId == selected && it.isSelectable }) drag.clearSelection()
            }

            // 한 번의 scroll { } 안에서 돌려 isScrollInProgress가 띠에 머무는 동안 계속 true이고, SaveScroll은 끝날 때 한 번만 나간다.
            LaunchedEffect(scrollState, density) {
                val bandPx = with(density) { EdgeScrollBand.toPx() }
                val pxPerSecond = with(density) { EdgeScrollSpeed.toPx() }
                snapshotFlow { drag.edge(bandPx) }
                    .distinctUntilChanged()
                    .collectLatest { dir ->
                        if (dir == 0) return@collectLatest
                        delay(EDGE_DWELL_MS)
                        scrollState.scroll {
                            var last = withFrameNanos { it }
                            while (true) {
                                val now = withFrameNanos { it }
                                scrollBy(dir * pxPerSecond * (now - last) / 1_000_000_000f)
                                last = now
                            }
                        }
                    }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(UntangleTheme.colors.background.basic)
                    // 줄 높이가 바뀐 만큼(drag.timelineShiftPx) 배치 전에 스크롤해 같은 프레임에 내용의 화면 위치를 지킨다(화면 y = top - scroll + 오프셋).
                    // 목표는 측정 전 값으로 잡아야 측정이 새 maxValue로 깎은 값과 겹치지 않고, 측정 뒤에 맞춰야 줄이 늘 때 늘어난 maxValue를 쓴다.
                    // ponytail: 레이아웃 중에는 SaveScroll을 보내지 않아 놓은 뒤 스크롤 없이 탭을 떠나면 복원 위치가 줄 높이 변화만큼 다르다.
                    // 스크롤 값은 관찰하지 않고 읽고 써서, 스크롤할 때마다 이 노드가 다시 측정되지 않게 한다.
                    .layout { measurable, constraints ->
                        val shift = drag.timelineShiftPx
                        drag.timelineShiftPx = 0
                        val before = Snapshot.withoutReadObservation { scrollState.value }
                        val placeable = measurable.measure(constraints)
                        if (shift != 0) {
                            Snapshot.withoutReadObservation { scrollState.dispatchRawDelta((before + shift - scrollState.value).toFloat()) }
                        }
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .then(cardViewport.modifier)
                    .verticalScroll(scrollState),
            ) {
                CompositionLocalProvider(LocalPlanCardViewport provides cardViewport) {
                    DayTimelineBody(
                        blocks = blocks,
                        eventBlocks = eventBlocks,
                        visibleHours = { visibleHours.value },
                        nowMinute = nowMinute,
                        drag = drag,
                        onToggleDone = { taskId -> onIntent(PlanContract.Intent.ToggleDone(taskId)) },
                        onDropTask = { taskId, startTime -> onIntent(PlanContract.Intent.DropTask(taskId, startTime)) },
                        onResizeTask = { taskId, startTime, minutes -> onIntent(PlanContract.Intent.ResizeTask(taskId, startTime, minutes)) },
                        onOpenTask = onOpenTask,
                        onOpenEvent = { onIntent(PlanContract.Intent.OpenEvent(it)) },
                    )
                }
            }
        }
    }
}

// ScrollState.maxValue는 레이아웃 전에 Int.MAX_VALUE라 클램프 상한을 직접 계산한다.
// 목표 분의 선은 뷰포트 위에서 viewportFraction 지점에 오되, 0이어도 위 패딩만큼은 내려와 첫 시각 라벨이 잘리지 않는다.
private fun Density.scrollPxFor(target: PlanContract.ScrollTarget, viewportPx: Int, verticalPadding: Dp): Int {
    val lineY = (verticalPadding + minutesToDp(target.minute).dp).roundToPx()
    val lineInViewport = max((viewportPx * target.viewportFraction).toInt(), verticalPadding.roundToPx())
    val contentPx = (verticalPadding * 2 + TimelineHeight).roundToPx()
    return (lineY - lineInViewport).coerceIn(0, max(0, contentPx - viewportPx))
}

@Composable
private fun rememberNow(): LocalDateTime {
    val lifecycleOwner = LocalLifecycleOwner.current
    val now by produceState(LocalDateTime.now(), lifecycleOwner) {
        // delay는 uptime 기준이라 기기가 잠든 동안 흐르지 않으므로, RESUMED에 들어올 때마다 시각을 다시 읽는다.
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value = LocalDateTime.now()
            while (true) {
                val time = LocalTime.now()
                delay(60_000L - (time.second * 1_000L + time.nano / 1_000_000L))
                value = LocalDateTime.now()
            }
        }
    }
    return now
}

@Composable
private fun DayTimelineBody(
    blocks: List<PlanContract.TimelineBlock>,
    eventBlocks: List<PlanContract.EventBlock>,
    nowMinute: Int?,
    drag: BlockDragState,
    onToggleDone: (String) -> Unit,
    onDropTask: (taskId: String, startTime: LocalTime?) -> Unit,
    onResizeTask: (taskId: String, startTime: LocalTime, minutes: Int) -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    modifier: Modifier = Modifier,
    visibleHours: () -> IntRange = { 0..HOURS_PER_DAY },
) {
    // 블록의 clickable이 up을 소비하므로 이 탭은 블록 밖을 눌렀을 때만 선택을 푼다.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(drag) { detectTapGestures(onTap = { drag.clearSelection() }) }
            .padding(horizontal = UntangleTheme.dimens.gutter, vertical = UntangleTheme.dimens.space4)
            .height(TimelineHeight),
    ) {
        HourGrid(visibleHours = visibleHours, modifier = Modifier.matchParentSize())

        BoxWithConstraints(modifier = Modifier.padding(start = BlockAreaStart).fillMaxSize()) {
            DropZone(drag)
            val gap = COLUMN_GAP_DP.dp
            for (block in eventBlocks) {
                key(block.event.key) {
                    val width = (maxWidth - gap * (block.columnCount - 1)) / block.columnCount
                    EventBlockCard(
                        event = block.event,
                        onClick = { onOpenEvent(block.event.key) },
                        modifier = Modifier
                            .offset(x = (width + gap) * block.column, y = block.topDp.dp)
                            .size(width, block.heightDp.dp),
                    )
                }
            }
            // 선택한 블록은 조절 점이 이웃 블록 위에 놓이도록 마지막에 그린다.
            val selectedId = drag.selectedTaskId
            val ordered = remember(blocks, selectedId) { blocks.sortedBy { it.taskId == selectedId } }
            for (block in ordered) {
                key("task:${block.taskId}") {
                    BlockItem(
                        block = block,
                        areaWidth = maxWidth,
                        drag = drag,
                        onToggleDone = onToggleDone,
                        onDropTask = onDropTask,
                        onResizeTask = onResizeTask,
                        onOpenTask = onOpenTask,
                    )
                }
            }
        }

        ResizeTimeLabels(drag)

        if (nowMinute != null) NowLine(nowMinute)
    }
}

@Composable
private fun BlockItem(
    block: PlanContract.TimelineBlock,
    areaWidth: Dp,
    drag: BlockDragState,
    onToggleDone: (String) -> Unit,
    onDropTask: (taskId: String, startTime: LocalTime?) -> Unit,
    onResizeTask: (taskId: String, startTime: LocalTime, minutes: Int) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val gap = COLUMN_GAP_DP.dp
    val width = (areaWidth - gap * (block.columnCount - 1)) / block.columnCount
    val resized by remember(block.taskId) { derivedStateOf { drag.resizedFor(block.taskId) } }
    val shown = drag.placedBlock(block).let { placed -> resized?.let { placed.drawn(it.startMinute, it.minutes) } ?: placed }
    val isLifted = drag.placedStartMinute == null && drag.lifted?.block?.taskId == block.taskId
    val isSelected = drag.selectedTaskId == block.taskId && block.isSelectable && !isLifted
    val left = (width + gap) * shown.column

    TimelineBlockCard(
        block = shown,
        onToggleDone = { onToggleDone(block.taskId) },
        onClick = { onOpenTask(block.taskId) },
        modifier = Modifier
            .offset(x = left, y = shown.topDp.dp)
            .then(planCardBounds(block.taskId))
            .size(width, shown.heightDp.dp)
            .graphicsLayer { alpha = if (isLifted) DRAG_SOURCE_ALPHA else 1f }
            .then(if (isSelected) Modifier.raisedShadow(UntangleTheme.shapes.xxs, SELECTED_SHADOW_ALPHA) else Modifier),
        dragModifier = when {
            block.isDraggable -> Modifier.blockDragGesture(
                block = block,
                drag = drag,
                onDrop = { startTime -> onDropTask(block.taskId, startTime) },
                onSelect = { drag.select(block.taskId) },
            )
            block.isSelectable && block.isDone -> Modifier.blockSelectGesture { drag.select(block.taskId) }
            else -> Modifier
        },
        isSelected = isSelected,
    )

    // 점은 블록 밖으로 튀어나오므로 카드의 clip 밖에서 블록 영역의 자식으로 그린다.
    if (!isSelected) return
    val half = ResizeHandleTouchSize / 2
    val inward = minOf(ResizeHandleMaxInward, shown.heightDp.dp / 2)
    val onResize = { startMinute: Int, minutes: Int -> onResizeTask(block.taskId, timeOf(startMinute), minutes) }
    ResizeHandle(
        block = shown,
        edge = ResizeEdge.Top,
        inward = inward,
        drag = drag,
        onResize = onResize,
        modifier = Modifier.offset(
            x = left + width - ResizeHandleInset - half,
            y = shown.topDp.dp - (ResizeHandleTouchSize - inward),
        ),
    )
    if (hasBottomHandle(shown.startMinute, shown.blockMinutes)) {
        ResizeHandle(
            block = shown,
            edge = ResizeEdge.Bottom,
            inward = inward,
            drag = drag,
            onResize = onResize,
            modifier = Modifier.offset(x = left + ResizeHandleInset - half, y = (shown.topDp + shown.heightDp).dp - inward),
        )
    }
}

private fun BlockDragState.placedBlock(block: PlanContract.TimelineBlock): PlanContract.TimelineBlock {
    val placed = placedStartMinute ?: return block
    if (lifted?.block?.taskId != block.taskId) return block
    return block.drawnAt(placed)
}

// 들리거나 놓인 블록도 타임라인처럼 자정에서 잘라 그린다. 넘는 부분은 다음 날 조각이 된다.
internal fun PlanContract.TimelineBlock.drawnAt(startMinute: Int): PlanContract.TimelineBlock = drawn(startMinute, blockMinutes)

internal fun PlanContract.TimelineBlock.drawn(startMinute: Int, blockMinutes: Int): PlanContract.TimelineBlock {
    val heightDp = blockHeightDp(min(startMinute + blockMinutes, MINUTES_PER_DAY) - startMinute)
    return copy(
        startMinute = startMinute,
        blockMinutes = blockMinutes,
        topDp = blockTopDp(startMinute),
        heightDp = heightDp,
        showsSubtaskMeta = subtaskCount > 0 && showsSubtaskMeta(heightDp),
    )
}

@Composable
private fun ResizeTimeLabels(drag: BlockDragState) {
    val resized by remember(drag) {
        derivedStateOf { if (drag.placedResize == null) drag.resized() else null }
    }
    val current = resized ?: return
    // 오버레이는 타임라인 뷰포트 왼쪽에서 재므로, 좌우 패딩이 있는 바디 좌표로 옮긴다.
    val labelStart = UntangleTheme.dimens.space2 - UntangleTheme.dimens.gutter
    val top = blockTopDp(current.startMinute)
    val bottom = top + blockHeightDp(min(current.endMinute, MINUTES_PER_DAY) - current.startMinute)
    DragTimeLabel(
        text = clockLabel(timeOf(current.startMinute)),
        modifier = Modifier.centeredVerticallyAt { IntOffset(labelStart.roundToPx(), top.dp.roundToPx()) },
    )
    DragTimeLabel(
        text = clockLabel(timeOf(current.endMinute)),
        modifier = Modifier.centeredVerticallyAt { IntOffset(labelStart.roundToPx(), bottom.dp.roundToPx()) },
    )
}

// 손가락 위치는 매 프레임 바뀌므로 맞춰진 분만 derivedStateOf로 읽는다.
@Composable
private fun DropZone(drag: BlockDragState) {
    val startMinute by remember(drag) {
        derivedStateOf {
            if (drag.lifted == null || drag.placedStartMinute != null || !drag.viewport.contains(drag.fingerRoot)) {
                null
            } else {
                drag.startMinute()
            }
        }
    }
    val lifted = drag.lifted
    val minute = startMinute
    if (lifted == null || minute == null) return

    val color = UntangleTheme.colors.label.alternative
    val shape = UntangleTheme.shapes.xxs
    Box(
        modifier = Modifier
            .offset(y = blockTopDp(minute).dp)
            .fillMaxWidth()
            .height(lifted.block.drawnAt(minute).heightDp.dp)
            .drawBehind {
                val dash = DropZoneDash.toPx()
                val gap = DropZoneGap.toPx()
                drawOutline(
                    outline = shape.createOutline(size, layoutDirection, this),
                    color = color,
                    style = Stroke(
                        width = DropZoneStrokeWidth.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap)),
                    ),
                )
            },
    )
}

@Composable
private fun HourGrid(
    visibleHours: () -> IntRange,
    modifier: Modifier = Modifier,
) {
    val labels = (0..HOURS_PER_DAY).map { AnnotatedString(hourLabel(it)) }
    val textMeasurer = rememberTextMeasurer(cacheSize = HOURS_PER_DAY + 1)
    val textStyle = UntangleTheme.typography.caption2
    val textColor = UntangleTheme.colors.label.time
    val lineColor = UntangleTheme.colors.line.grid
    val lineThickness = UntangleTheme.dimens.hairline
    Box(
        modifier = modifier.drawWithCache {
            val labelWidth = HourLabelWidth.roundToPx()
            val labelHeight = HourLabelHeight.roundToPx()
            val lineStart = GridLineStart.roundToPx().toFloat()
            val lineSize = Size((size.width - lineStart).coerceAtLeast(0f), lineThickness.roundToPx().toFloat())
            val labelX = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - labelWidth
            val lineX = if (layoutDirection == LayoutDirection.Ltr) lineStart else 0f
            val layouts = arrayOfNulls<TextLayoutResult>(labels.size)
            val linePositions = labels.indices.map { hour ->
                Offset(lineX, minutesToDp(hour * 60).dp.roundToPx().toFloat())
            }
            val labelTops = labels.indices.map { hour ->
                (minutesToDp(hour * 60).dp - HourLabelHeight / 2).roundToPx()
            }
            onDrawBehind {
                for (hour in visibleHours()) {
                    val result = layouts[hour] ?: textMeasurer.measure(
                        text = labels[hour],
                        style = textStyle,
                        constraints = Constraints.fixedWidth(labelWidth),
                        density = this,
                        layoutDirection = layoutDirection,
                    ).also { layouts[hour] = it }
                    // offset과 wrapContentHeight의 픽셀 반올림을 각각 유지한다.
                    val centered = Alignment.CenterVertically.align(result.size.height, labelHeight)
                    val labelPosition = Offset(labelX, (labelTops[hour] + centered).toFloat())
                    drawRect(lineColor, topLeft = linePositions[hour], size = lineSize)
                    drawText(result, color = textColor, topLeft = labelPosition)
                }
            }
        },
    ) {
        labels.forEachIndexed { hour, label ->
            Box(
                modifier = Modifier
                    .offset(y = minutesToDp(hour * 60).dp - HourLabelHeight / 2)
                    .size(HourLabelWidth, HourLabelHeight)
                    .semantics { text = label },
            )
        }
    }
}

@Composable
private fun hourLabel(hour: Int): String = formatHour(hour % 24, appLocale())

@Composable
private fun NowLine(nowMinute: Int) {
    val nowDotSize = UntangleTheme.dimens.space2
    Box(
        modifier = Modifier
            .offset(y = minutesToDp(nowMinute).dp - nowDotSize / 2)
            .fillMaxWidth()
            .height(nowDotSize),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = GridLineStart)
                .fillMaxWidth()
                .height(NowLineThickness)
                .background(UntangleTheme.colors.redVivid),
        )
        Box(
            modifier = Modifier
                .padding(start = GridLineStart - nowDotSize / 2)
                .size(nowDotSize)
                .background(UntangleTheme.colors.redVivid, CircleShape),
        )
    }
}

private val PreviewDay: LocalDate = LocalDate.of(2026, 1, 15)

private fun previewTask(
    id: String,
    title: String,
    start: LocalTime,
    minutes: Int,
    day: LocalDate = PreviewDay,
    isDone: Boolean = false,
    subtaskCount: Int = 0,
    completedSubtaskCount: Int = 0,
) = PlanTask(
    id = id,
    title = title,
    plannedFor = day,
    startTime = start,
    remindAt = null,
    estimatedMinutes = minutes,
    subtaskMinutesSum = 0,
    isSample = false,
    createdAt = "2026-01-14T00:00:00.000Z",
    droppedAt = null,
    isDone = isDone,
    importance = null,
    sortOrder = 0,
    subtasks = List(subtaskCount) { index ->
        PlanSubtask(id = "$id-$index", title = "", isDone = index < completedSubtaskCount, estimatedMinutes = null)
    },
)

@Composable
private fun TimelinePreviewFrame(
    tasks: List<PlanTask>,
    fromHour: Int,
    hours: Int,
    day: LocalDate = PreviewDay,
    nowMinute: Int? = null,
) {
    val state = remember(day, tasks) { PlanContract.State(today = day, tasks = tasks) }
    val fromPx = with(LocalDensity.current) { (fromHour * HOUR_HEIGHT_DP).dp.roundToPx() }
    val scrollState = rememberScrollState(fromPx)
    val drag = remember { BlockDragState() }
    UntangleTheme {
        Box(
            modifier = Modifier
                .height((hours * HOUR_HEIGHT_DP).dp + UntangleTheme.dimens.space4 * 2)
                .background(UntangleTheme.colors.background.basic)
                .verticalScroll(scrollState, enabled = false),
        ) {
            DayTimelineBody(
                blocks = state.blocks,
                eventBlocks = state.eventBlocks,
                nowMinute = nowMinute,
                drag = drag,
                onToggleDone = {},
                onDropTask = { _, _ -> },
                onResizeTask = { _, _, _ -> },
                onOpenTask = {},
                onOpenEvent = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DayTimelineOverlapPreview() {
    TimelinePreviewFrame(
        fromHour = 9,
        hours = 7,
        nowMinute = 10 * 60 + 20,
        tasks = listOf(
            previewTask("a1", "기획서 초안", LocalTime.of(9, 0), 60),
            previewTask("a2", "디자인 리뷰", LocalTime.of(9, 30), 60),
            previewTask("b1", "A 블록", LocalTime.of(11, 0), 60),
            previewTask("b2", "B 블록", LocalTime.of(11, 30), 60),
            previewTask("b3", "C 블록", LocalTime.of(12, 15), 45),
            previewTask("c1", "하나", LocalTime.of(14, 0), 60),
            previewTask("c2", "둘", LocalTime.of(14, 15), 60),
            previewTask("c3", "셋", LocalTime.of(14, 30), 60),
            previewTask("c4", "넷", LocalTime.of(14, 45), 60),
        ),
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DayTimelineHeightsPreview() {
    TimelinePreviewFrame(
        fromHour = 10,
        hours = 4,
        tasks = listOf(
            previewTask("h15", "15분짜리 할 일", LocalTime.of(10, 0), 15, subtaskCount = 3, completedSubtaskCount = 1),
            previewTask("h30", "30분짜리 할 일", LocalTime.of(10, 30), 30, subtaskCount = 3, completedSubtaskCount = 1),
            previewTask("h45", "45분짜리 할 일", LocalTime.of(11, 15), 45, subtaskCount = 3, completedSubtaskCount = 1),
            previewTask("h60", "한 시간짜리 할 일", LocalTime.of(12, 15), 60, subtaskCount = 4, completedSubtaskCount = 1),
        ),
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DayTimelineDonePreview() {
    TimelinePreviewFrame(
        fromHour = 15,
        hours = 3,
        tasks = listOf(
            previewTask("d1", "끝낸 할 일", LocalTime.of(15, 0), 60, isDone = true, subtaskCount = 2, completedSubtaskCount = 2),
            previewTask("d2", "끝낸 짧은 할 일", LocalTime.of(16, 30), 30, isDone = true),
        ),
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DayTimelineMidnightStartDayPreview() {
    TimelinePreviewFrame(
        fromHour = 21,
        hours = 3,
        tasks = listOf(previewTask("m", "밤샘 작업", LocalTime.of(23, 0), 120)),
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DayTimelineMidnightNextDayPreview() {
    TimelinePreviewFrame(
        fromHour = 0,
        hours = 3,
        day = PreviewDay.plusDays(1),
        tasks = listOf(previewTask("m", "밤샘 작업", LocalTime.of(23, 0), 120)),
    )
}
