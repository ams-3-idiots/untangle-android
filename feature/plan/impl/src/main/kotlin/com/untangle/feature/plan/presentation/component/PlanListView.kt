package com.untangle.feature.plan.presentation.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxSize
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.ExpandChevron
import com.untangle.core.ui.component.clockRangeLabel
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.presentation.contract.state.PlanListCard
import com.untangle.feature.plan.presentation.contract.state.PlanListUiState
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private val SubtaskRowHeight = 40.dp
private val SubtaskIconSize = 14.dp
private val SubtaskIconGap = 3.dp
private const val SUBTASK_EXPAND_MS = 200

@Composable
internal fun PlanListView(
    list: PlanListUiState,
    // null이면 선택 모드가 아니다.
    selectedIds: Set<String>?,
    selectableIds: Set<String>,
    onToggleSelected: (String) -> Unit,
    onToggleSection: (PlanListSection) -> Unit,
    onToggleDone: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onToggleExpanded: (String) -> Unit,
    onCheckSubtask: (taskId: String, subtaskId: String) -> Unit,
    onReorderAnytime: (taskIds: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (list.isEmptyDay) {
        PlanListEmptyDay(modifier = modifier)
        return
    }
    val dimens = UntangleTheme.dimens
    val listState = rememberLazyListState()
    // 끄는 동안의 아무 때나 순서는 화면이 들고, 놓은 뒤 다음 방출에서 내려놓는다(할 일 탭 보관함과 같다).
    // 순서만 들고 카드는 매 프레임 최신 목록에서 고른다 — 카드를 들면 완료한 카드가 한 프레임 동안 완료됨 섹션과
    // 겹쳐 같은 key가 두 번 쓰인다.
    var dragOrder by remember { mutableStateOf<Map<String, Int>?>(null) }
    val anytime = dragOrder?.let { order -> list.anytime.sortedBy { order[it.task.id] ?: Int.MAX_VALUE } } ?: list.anytime
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val ids = anytime.map { it.task.id }.toMutableList()
        ids.add(ids.indexOf(to.key), ids.removeAt(ids.indexOf(from.key)))
        dragOrder = ids.withIndex().associate { (i, id) -> id to i }
    }
    LaunchedEffect(list.anytime) {
        if (!reorderState.isAnyItemDragging) dragOrder = null
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = dimens.space5, end = dimens.space5, bottom = dimens.space5),
    ) {
        list.sections.forEach { section ->
            item(key = section.section) {
                SectionHeader(
                    section = section.section,
                    isCollapsed = section.isCollapsed,
                    onToggle = { onToggleSection(section.section) },
                    modifier = animateListItem(),
                )
            }
            if (!section.isCollapsed) {
                val isAnytime = section.section == PlanListSection.ANYTIME
                items(if (isAnytime) anytime else section.cards, key = { it.task.id }) { card ->
                    // 꺼진 카드(다른 섹션·선택 모드·체크 중)는 들지도, 그 자리에 놓지도 못한다.
                    val draggable = isAnytime && selectedIds == null && !card.task.isDone && !card.isCompleting
                    ReorderableItem(
                        state = reorderState,
                        key = card.task.id,
                        enabled = draggable,
                        animateItemModifier = animateListItem(),
                    ) { isDragging ->
                        ListCard(
                            card = card,
                            selecting = selectedIds != null,
                            selected = selectedIds?.let { card.task.id in it }?.takeIf { card.task.id in selectableIds },
                            onToggleSelected = { onToggleSelected(card.task.id) },
                            completingSubtaskIds = list.completingSubtaskIds,
                            onToggleDone = { onToggleDone(card.task.id) },
                            onOpen = { onOpenTask(card.task.id) },
                            onToggleExpanded = { onToggleExpanded(card.task.id) },
                            onCheckSubtask = { subtaskId -> onCheckSubtask(card.task.id, subtaskId) },
                            modifier = Modifier
                                .padding(bottom = dimens.space2)
                                .longPressDraggableHandle(
                                    enabled = draggable,
                                    onDragStopped = { onReorderAnytime(anytime.map { it.task.id }) },
                                )
                                .shadow(if (isDragging) dimens.cardElevation else 0.dp, UntangleTheme.shapes.lg)
                                .then(planCardBounds(card.task.id)),
                        )
                    }
                }
            }
        }
    }
}

// 완료됨 섹션으로의 이동은 할 일 탭 목록(InboxList)과 같은 스프링으로 움직인다. 기본 tween은 눈에 잘 띄지 않는다.
private fun LazyItemScope.animateListItem(): Modifier = Modifier.animateItem(
    placementSpec = spring(
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    ),
)

@Composable
private fun SectionHeader(
    section: PlanListSection,
    isCollapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(section.nameRes)
    val action = if (isCollapsed) {
        stringResource(R.string.plan_list_section_cd_expand, name)
    } else {
        stringResource(R.string.plan_list_section_cd_collapse, name)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = action,
                role = Role.Button,
                onClick = onToggle,
            )
            .padding(
                start = UntangleTheme.dimens.space1,
                end = UntangleTheme.dimens.space1,
                top = UntangleTheme.dimens.space4,
                bottom = UntangleTheme.dimens.space2,
            ),
    ) {
        Text(
            text = name,
            style = UntangleTheme.typography.subtitle2,
            color = UntangleTheme.colors.label.neutral,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (isCollapsed) UntangleIcons.ArrowDown else UntangleIcons.ArrowUp,
            contentDescription = null,
            tint = UntangleTheme.colors.label.assistive,
            modifier = Modifier.size(UntangleIconSize.small),
        )
    }
}

private val PlanListSection.nameRes: Int
    get() = when (this) {
        PlanListSection.ANYTIME -> R.string.plan_list_section_anytime
        PlanListSection.PLANNED -> R.string.plan_list_section_planned
        PlanListSection.DONE -> R.string.plan_list_section_done
    }

@Composable
private fun ListCard(
    card: PlanListCard,
    selecting: Boolean,
    // null이면 고를 수 없는 카드다(선택 모드가 아니거나 전날에서 넘어온 조각).
    selected: Boolean?,
    onToggleSelected: () -> Unit,
    completingSubtaskIds: Set<String>,
    onToggleDone: () -> Unit,
    onOpen: () -> Unit,
    onToggleExpanded: () -> Unit,
    onCheckSubtask: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val isDone = card.task.isDone
    val looksDone = isDone || card.isCompleting
    val metaLine = card.metaLine()
    val expandable = !isDone && card.task.subtaskCount > 0
    val backgroundColor by animateColorAsState(
        targetValue = when {
            selected == true -> colors.line.normal
            isDone -> colors.background.darkgray
            else -> colors.background.basic
        },
        label = "planListCardBackground",
    )
    val titleColor by animateColorAsState(
        targetValue = if (looksDone) colors.label.alternative else colors.label.strong,
        label = "planListCardTitle",
    )
    val selectionCd = selected?.let {
        stringResource(if (it) R.string.plan_card_cd_selected else R.string.plan_card_cd_unselected)
    }
    // 그림자·padding·누름 효과는 할 일 탭 카드와 같다.
    UntangleCard(
        onClick = when {
            selected != null -> onToggleSelected
            selecting -> null
            else -> onOpen
        },
        shape = UntangleTheme.shapes.lg,
        backgroundColor = backgroundColor,
        contentPadding = PaddingValues(
            start = dimens.space4,
            end = dimens.space4,
            top = dimens.space2,
            bottom = dimens.space2,
        ),
        // 카드의 클릭 노드와 같은 노드여야 TalkBack이 선택 상태를 읽는다.
        modifier = modifier
            .fillMaxWidth()
            .semantics { selectionCd?.let { stateDescription = it } },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) {
                // 고르지 않은 원은 기본 테두리여야 해서 고를 때만 색을 넘긴다(할 일 탭 카드와 같다).
                UntangleCheckbox(
                    checked = selected,
                    onToggle = null,
                    size = UntangleCheckboxSize.medium,
                    color = if (selected) colors.label.strong else null,
                )
            } else {
                BlockCheckbox(
                    checked = looksDone,
                    onToggle = onToggleDone.takeUnless { selecting },
                    size = UntangleCheckboxSize.medium,
                )
            }
            Spacer(Modifier.width(dimens.space2))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.task.title,
                    style = if (isDone) UntangleTheme.typography.body1 else UntangleTheme.typography.subtitle1,
                    color = titleColor,
                    textDecoration = if (looksDone) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metaLine != null) MetaLine(metaLine, isDone)
            }
            if (expandable && !selecting) {
                Spacer(Modifier.width(dimens.space2))
                ExpandChevron(
                    expanded = card.isExpanded,
                    onToggle = onToggleExpanded,
                    contentDescription = if (card.isExpanded) {
                        stringResource(R.string.plan_list_card_cd_collapse_subtasks)
                    } else {
                        stringResource(R.string.plan_list_card_cd_expand_subtasks)
                    },
                    size = UntangleIconSize.medium,
                    collapsedTint = colors.label.strong,
                    expandedTint = colors.label.strong,
                )
            }
        }
        if (expandable) {
            AnimatedVisibility(
                visible = card.isExpanded,
                enter = expandVertically(tween(durationMillis = SUBTASK_EXPAND_MS, easing = FastOutSlowInEasing)),
                exit = ExitTransition.None,
            ) {
                Column {
                    Spacer(Modifier.height(dimens.space3))
                    SubtaskRows(
                        subtasks = card.remainingSubtasks,
                        completingIds = completingSubtaskIds,
                        onCheck = onCheckSubtask.takeUnless { selecting },
                        modifier = Modifier.padding(start = UntangleCheckboxSize.medium + dimens.space2),
                    )
                }
            }
        }
    }
}

private class CardMeta(val range: String?, val minutes: String?, val progress: String?)

@Composable
private fun PlanListCard.metaLine(): CardMeta? {
    val context = LocalContext.current
    val range = timeRange?.let { context.clockRangeLabel(it.start, it.end) }
    val minutes = minutes?.let { estimateLabel(it) }
    val progress = progress?.let { stringResource(R.string.plan_block_subtask_progress, it.completed, it.total) }
    return if (range == null && minutes == null && progress == null) null else CardMeta(range, minutes, progress)
}

@Composable
private fun MetaLine(meta: CardMeta, isDone: Boolean) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        meta.range?.let {
            Text(
                text = it,
                style = typography.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = if (isDone) colors.label.assistive else colors.primary.normal,
                maxLines = 1,
            )
        }
        meta.minutes?.let {
            if (meta.range != null) Spacer(Modifier.width(UntangleTheme.dimens.space2))
            Icon(
                imageVector = UntangleIcons.Time,
                contentDescription = null,
                tint = colors.label.secondary,
                modifier = Modifier.size(SubtaskIconSize),
            )
            Spacer(Modifier.width(SubtaskIconGap))
            Text(text = it, style = typography.caption2, color = colors.label.secondary, maxLines = 1)
        }
        meta.progress?.let {
            if (meta.range != null || meta.minutes != null) Spacer(Modifier.width(UntangleTheme.dimens.space2))
            // 완료한 카드는 진행 숫자를 싣지 않는다.
            val tint = colors.label.secondary
            Icon(
                imageVector = UntangleIcons.Link,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(SubtaskIconSize),
            )
            Spacer(Modifier.width(SubtaskIconGap))
            Text(text = it, style = typography.caption2, color = tint, maxLines = 1)
        }
    }
}

// 저장소가 완료한 행을 빼도 접히는 동안은 그 자리에 체크된 채 그린다. 행은 완료로만 목록을 떠난다고 본다.
@Composable
private fun SubtaskRows(
    subtasks: List<PlanSubtask>,
    completingIds: Set<String>,
    onCheck: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var rendered by remember { mutableStateOf(subtasks) }
    val currentIds = subtasks.mapTo(HashSet()) { it.id }
    val rows = withDepartedRows(rendered, subtasks)
    SideEffect { if (rendered != rows) rendered = rows }

    Column(modifier = modifier) {
        rows.forEach { subtask ->
            key(subtask.id) {
                val present = subtask.id in currentIds
                val checked = !present || subtask.id in completingIds
                val visibility = remember { MutableTransitionState(true) }
                visibility.targetState = present
                AnimatedVisibility(
                    visibleState = visibility,
                    enter = EnterTransition.None,
                    exit = shrinkVertically(),
                ) {
                    SubtaskRow(
                        subtask = subtask,
                        checked = checked,
                        onCheck = onCheck?.let { check -> { if (present) check(subtask.id) } },
                    )
                }
                if (!present) {
                    LaunchedEffect(visibility.isIdle) {
                        if (visibility.isIdle && !visibility.currentState) {
                            rendered = rendered.filterNot { it.id == subtask.id }
                        }
                    }
                }
            }
        }
    }
}

private fun withDepartedRows(previous: List<PlanSubtask>, current: List<PlanSubtask>): List<PlanSubtask> {
    val currentIds = current.mapTo(HashSet()) { it.id }
    if (previous.all { it.id in currentIds }) return current
    val merged = current.toMutableList()
    previous.forEachIndexed { index, row ->
        if (row.id in currentIds) return@forEachIndexed
        val anchor = previous.subList(0, index).lastOrNull { before -> merged.any { it.id == before.id } }
        val at = anchor?.let { before -> merged.indexOfFirst { it.id == before.id } + 1 } ?: 0
        merged.add(at, row)
    }
    return merged
}

@Composable
private fun SubtaskRow(subtask: PlanSubtask, checked: Boolean, onCheck: (() -> Unit)?) {
    val colors = UntangleTheme.colors
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(UntangleTheme.dimens.hairline)
                .background(colors.line.light),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(SubtaskRowHeight),
        ) {
            BlockCheckbox(checked = checked, onToggle = onCheck, size = UntangleCheckboxSize.small)
            Spacer(Modifier.width(UntangleTheme.dimens.space3))
            Text(
                text = subtask.title,
                style = UntangleTheme.typography.body3,
                color = colors.label.normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlanListEmptyDay(modifier: Modifier = Modifier) {
    val dimens = UntangleTheme.dimens
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = dimens.space6),
    ) {
        UntangleIconCircle(
            size = dimens.space16,
            backgroundColor = UntangleTheme.colors.background.lightViolet,
            contentColor = UntangleTheme.colors.primary.strong,
        ) {
            Icon(
                imageVector = UntangleIcons.Menu,
                contentDescription = null,
                modifier = Modifier.size(UntangleIconSize.large),
            )
        }
        Spacer(Modifier.height(dimens.space4))
        Text(
            text = stringResource(R.string.plan_list_empty_title),
            style = UntangleTheme.typography.subtitle1,
            color = UntangleTheme.colors.label.normal,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(dimens.space1))
        Text(
            text = stringResource(R.string.plan_list_empty_description),
            style = UntangleTheme.typography.body4,
            color = UntangleTheme.colors.label.alternative,
            textAlign = TextAlign.Center,
        )
    }
}
