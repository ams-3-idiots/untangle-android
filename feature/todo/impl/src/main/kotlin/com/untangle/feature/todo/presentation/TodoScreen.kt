package com.untangle.feature.todo.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.DateSheet
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.core.ui.component.SelectionActionBar
import com.untangle.core.ui.component.SelectionHeader
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.component.AddTodoSheet
import com.untangle.feature.todo.presentation.component.FeedbackSheet
import com.untangle.feature.todo.presentation.component.InboxHeader
import com.untangle.feature.todo.presentation.component.HeaderHeight
import com.untangle.feature.todo.presentation.component.InboxTitle
import com.untangle.feature.todo.presentation.component.PushPermissionSheet
import com.untangle.feature.todo.presentation.component.inboxItems
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
import com.untangle.feature.todo.presentation.contract.state.recentlyCompletedFirst
import com.untangle.feature.todo.presentation.util.dayLabel
import com.untangle.feature.todo.presentation.util.schedule
import kotlinx.coroutines.flow.first
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`·`ChatEntryBenchmarks.kt`가 today_list를 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors

    val listState = rememberLazyListState()
    TrackScrollJank(scrollableState = listState, stateName = "todo:list")
    val selectedIds = state.selectedIds

    BackHandler(enabled = selectedIds != null) { onIntent(TodoContract.Intent.EndSelection) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding(),
    ) {
        if (selectedIds != null) {
            SelectionHeader(
                count = selectedIds.size,
                onClose = { onIntent(TodoContract.Intent.EndSelection) },
                onToggleSelectAll = { onIntent(TodoContract.Intent.ToggleSelectAll) },
            )
            InboxTitle(
                modifier = Modifier
                    .height(HeaderHeight)
                    .padding(start = UntangleTheme.dimens.space6, top = UntangleTheme.dimens.space3),
            )
        } else {
            InboxHeader(
                state = state,
                onIntent = onIntent,
            )
        }

        // contentKey = 변형 종류다 — 같은 Success 안에서 데이터만 바뀌어도(체크 토글 등)
        // 본문이 통째로 교차 페이드되지 않는다.
        val transition = updateTransition(state.inbox, label = "todo_body")
        transition.Crossfade(
            contentKey = { it::class },
            animationSpec = tween(durationMillis = 250),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { inbox ->
            when (inbox) {
                is TodoInboxUiState.Loading -> TodoLoadingBody(modifier = Modifier.fillMaxSize())
                is TodoInboxUiState.Empty -> TodoEmptyBody(
                    onOpenChat = { onIntent(TodoContract.Intent.OpenChat) },
                    modifier = Modifier.fillMaxSize(),
                )
                is TodoInboxUiState.Success -> TodoListBody(
                    inbox = inbox,
                    swipeOpenId = state.swipeOpenId,
                    selectedIds = selectedIds,
                    doneHidden = state.isDoneHidden,
                    onIntent = onIntent,
                    listState = listState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (selectedIds != null) {
            SelectionActionBar(
                enabled = selectedIds.isNotEmpty(),
                chatEnabled = state.selectionChatIds.isNotEmpty(),
                onMoveDate = { onIntent(TodoContract.Intent.OpenSelectionDateSheet) },
                onChat = { onIntent(TodoContract.Intent.SendSelectedToChat) },
                onDelete = { onIntent(TodoContract.Intent.DeleteSelected) },
            )
        }
    }

    if (state.isPushPermissionSheetVisible) {
        PushPermissionSheet(
            onAccept = { onIntent(TodoContract.Intent.AcceptPushPermission) },
            onDecline = { onIntent(TodoContract.Intent.DeclinePushPermission) },
        )
    }

    if (state.isAddSheetVisible) {
        AddTodoSheet(
            onSubmit = { title, minutes, memo ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, minutes, memo))
            },
            onDismiss = { onIntent(TodoContract.Intent.CloseAddSheet) },
        )
    }

    state.feedbackStage?.let { stage ->
        FeedbackSheet(
            stage = stage,
            onSend = { onIntent(TodoContract.Intent.SendFeedback(it)) },
            onDismiss = { onIntent(TodoContract.Intent.CloseFeedbackSheet) },
        )
    }

    state.edit?.let { edit ->
        val draft = edit.draft
        // 삭제 확인처럼 시트 안에 저장되는 상태가 프로세스가 바뀐 뒤 다른 할 일의 시트에 되살아나지 않게 한다.
        key(edit.origin.id) {
            val today = remember { logicalToday() }
            val interval = draft.schedule.reminderInterval()
            EditSheet(
                title = draft.title,
                onTitleChange = { onIntent(TodoContract.Intent.DraftTitleChanged(it)) },
                estimatedMinutes = draft.estimatedMinutes,
                onEstimateChange = { onIntent(TodoContract.Intent.DraftMinutesChanged(it)) },
                // 끌어 놓기 전까지 행 순서는 화면 파티션일 뿐이다. 놓으면 이 순서가 초안이 되고, 저장할 때 그대로 쓴다.
                subtasks = draft.subtasks.partition { !it.isDone }
                    .let { (pending, completed) -> pending + completed.recentlyCompletedFirst { it.completedAt } }
                    .map { EditSheetSubtask(it.id, it.title, it.isDone, it.focusedSeconds) },
                onAddSubtask = { onIntent(TodoContract.Intent.DraftAddSubtask(it)) },
                onRenameSubtask = { id, title -> onIntent(TodoContract.Intent.DraftUpdateSubtaskTitle(id, title)) },
                onToggleSubtask = { onIntent(TodoContract.Intent.DraftToggleSubtask(it)) },
                onDeleteSubtask = { onIntent(TodoContract.Intent.DraftDeleteSubtask(it)) },
                onReorderSubtasks = { onIntent(TodoContract.Intent.DraftReorderSubtasks(it)) },
                memo = draft.memo.orEmpty(),
                onMemoChange = { onIntent(TodoContract.Intent.DraftMemoChanged(it)) },
                isDirty = edit.isDirty,
                isDiscardDialogVisible = edit.isDiscardDialogVisible,
                onRequestClose = { onIntent(TodoContract.Intent.RequestCloseEdit) },
                onSave = { onIntent(TodoContract.Intent.SaveEdit) },
                onDiscard = { onIntent(TodoContract.Intent.ConfirmDiscard) },
                isDone = draft.status == TaskStatus.DONE,
                onToggleDone = { onIntent(TodoContract.Intent.DraftToggleDone) },
                schedule = EditSheetSchedule(
                    day = draft.plannedFor,
                    dayLabel = dayLabel(draft.plannedFor, today),
                    today = today,
                    startTime = draft.startTime,
                    remindBeforeMinutes = interval,
                    remindAt = draft.remindAt?.toWallClockTime(),
                    onChange = { day, time, before ->
                        onIntent(TodoContract.Intent.DraftScheduleChanged(day, time, before))
                    },
                    onStartTimeChange = { time ->
                        onIntent(TodoContract.Intent.DraftScheduleChanged(draft.plannedFor, time, interval))
                    },
                    onReminderChange = { before -> onIntent(TodoContract.Intent.DraftReminderBeforeChanged(before)) },
                    onClear = { onIntent(TodoContract.Intent.DraftScheduleChanged(null, null, null)) },
                ),
                focusedSeconds = draft.focusedSeconds,
                onSplit = if (edit.origin.isSample) null else ({ onIntent(TodoContract.Intent.SplitTodo) }),
                onDelete = { onIntent(TodoContract.Intent.DeleteFromEdit) },
                onStartTimer = { onIntent(TodoContract.Intent.StartFocusTimer) },
            )
        }
    }

    if (state.dateSheetTodoId != null || state.isSelectionDateSheetVisible) {
        key(state.dateSheetKey) {
            DateSheet(
                day = null,
                startTime = null,
                remindBeforeMinutes = null,
                today = remember { logicalToday() },
                onConfirm = { day, startTime, remindBeforeMinutes ->
                    onIntent(TodoContract.Intent.ConfirmDateSheet(day, startTime, remindBeforeMinutes))
                },
                onDismiss = { onIntent(TodoContract.Intent.CloseDateSheet) },
            )
        }
    }
}

@Composable
private fun TodoLoadingBody(modifier: Modifier = Modifier) {
    UntangleLoadingState(modifier = modifier)
}

@Composable
private fun TodoEmptyBody(onOpenChat: () -> Unit, modifier: Modifier = Modifier) {
    UntangleEmptyState(
        // useMascot 기본 true — icon은 마스코트 미사용 시의 폴백일 뿐이다.
        icon = UntangleIcons.Checkboard,
        title = stringResource(R.string.todo_empty_title),
        description = stringResource(R.string.todo_empty_description),
        modifier = modifier,
        action = { UntangleButton(text = stringResource(R.string.todo_empty_open_chat), onClick = onOpenChat) },
    )
}

@Composable
private fun TodoListBody(
    inbox: TodoInboxUiState.Success,
    swipeOpenId: String?,
    selectedIds: Set<String>?,
    doneHidden: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    val swipeOpen = swipeOpenId != null
    LaunchedEffect(listState, swipeOpen) {
        if (!swipeOpen) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.first { it }
        onIntent(TodoContract.Intent.CloseSwipe)
    }
    // LazyColumn은 보이던 첫 카드를 붙잡아 그 위에 들어온 카드를 화면 밖에 둔다 — 맨 위를 보던 중
    // 되돌린 할 일이 맨 위로 돌아오면 보이게 한다. 효과로 미루면 이미 측정이 끝나 늦으므로 컴포지션에서 요청한다.
    val firstId = inbox.items.firstOrNull()?.id
    val shownFirst = remember { arrayOf(firstId) }
    if (shownFirst[0] != firstId) {
        shownFirst[0] = firstId
        Snapshot.withoutReadObservation {
            if (!listState.canScrollBackward) listState.requestScrollToItem(0)
        }
    }
    // 끄는 동안의 순서는 화면이 든다 — Room 재방출을 기다리면 행이 손가락을 따라오지 못한다. 새 방출이 오면 버리되,
    // 끄는 중에 온 방출(다른 카드의 완료 커밋·sync)은 내용만 받고 화면의 순서를 지킨다.
    val inboxCards = inbox.visibleCards(doneHidden)
    var cards by remember { mutableStateOf(inboxCards) }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        cards = cards.toMutableList().apply {
            add(indexOfFirst { it.id == to.key }, removeAt(indexOfFirst { it.id == from.key }))
        }
    }
    LaunchedEffect(inboxCards) {
        val order = cards.withIndex().associate { (i, card) -> card.id to i }
        cards = if (reorderState.isAnyItemDragging) {
            inboxCards.sortedBy { order[it.id] ?: Int.MAX_VALUE }
        } else {
            inboxCards
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier
            .testTag(TODAY_LIST_TEST_TAG)
            // 카드·버튼의 누르기는 자기가 소비하므로 여기 닿는 누르기는 목록의 빈 곳이다.
            .pointerInput(swipeOpen) {
                if (swipeOpen) detectTapGestures { onIntent(TodoContract.Intent.CloseSwipe) }
            },
        contentPadding = PaddingValues(
            start = dimens.gutter,
            end = dimens.gutter,
            top = dimens.space1,
            bottom = dimens.space5,
        ),
    ) {
        inboxItems(
            inbox = inbox,
            cards = cards,
            reorderState = reorderState,
            onDragStopped = { onIntent(TodoContract.Intent.ReorderInbox(cards.filter { it.active }.map { it.id })) },
            swipeOpenId = swipeOpenId,
            selectedIds = selectedIds,
            onIntent = onIntent,
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun TodoScreenSuccessPreview() {
    val report = Todo(
        id = "report",
        title = "주간 보고서 쓰기",
        status = TaskStatus.ACTIVE,
        estimatedMinutes = 60,
        memo = null,
        remindAt = null,
        subtasks = listOf(
            Subtask(id = "outline", title = "목차 잡기", isDone = true, parentId = "report", estimatedMinutes = 10),
            Subtask(id = "draft", title = "초안 쓰기", isDone = false, parentId = "report", estimatedMinutes = 30),
            Subtask(id = "review", title = "다시 읽기", isDone = false, parentId = "report", estimatedMinutes = 20),
        ),
    )
    val laundry = report.copy(id = "laundry", title = "빨래 돌리기", estimatedMinutes = 10, subtasks = emptyList())
    val mail = report.copy(id = "mail", title = "메일 답장하기", status = TaskStatus.DONE, estimatedMinutes = null, subtasks = emptyList())
    UntangleTheme {
        TodoScreen(
            state = TodoContract.State(
                inbox = TodoInboxUiState.Success(active = listOf(report, laundry), done = listOf(mail)),
            ),
            onIntent = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun TodoScreenEmptyPreview() {
    UntangleTheme {
        TodoScreen(state = TodoContract.State(inbox = TodoInboxUiState.Empty), onIntent = {})
    }
}
