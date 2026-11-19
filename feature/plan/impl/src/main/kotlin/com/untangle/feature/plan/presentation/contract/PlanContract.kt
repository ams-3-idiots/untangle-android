package com.untangle.feature.plan.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.presentation.contract.state.AnytimeUiState
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
import com.untangle.feature.plan.presentation.contract.state.PlanEditUiState
import com.untangle.feature.plan.presentation.contract.state.PlanListUiState
import com.untangle.feature.plan.presentation.contract.state.anytimeUiState
import com.untangle.feature.plan.presentation.contract.state.planListUiState
import com.untangle.feature.plan.presentation.util.BlockPlacement
import com.untangle.feature.plan.presentation.util.MINUTES_PER_DAY
import com.untangle.feature.plan.presentation.util.TimelineItem
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.blockMinutes
import com.untangle.feature.plan.presentation.util.blockTopDp
import com.untangle.feature.plan.presentation.util.placeBlocks
import com.untangle.feature.plan.presentation.util.showsSubtaskMeta
import com.untangle.feature.plan.presentation.util.weekOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.min

private const val NOW_LINE_VIEWPORT_FRACTION = 1f / 3f
private const val DEFAULT_SCROLL_MINUTE = 9 * 60

internal interface PlanContract {
    // selectedDay는 누르는 즉시 바뀌고, day는 tasks가 속한 날이라 DB 방출이 올 때 tasks와 함께 바뀐다.
    data class State(
        val today: LocalDate,
        val selectedDay: LocalDate = today,
        val day: LocalDate = today,
        val tasks: List<PlanTask> = emptyList(),
        val events: List<PlanCalendarEvent> = emptyList(),
        val openEventKey: String? = null,
        val isDayLoaded: Boolean = false,
        val datesWithPlans: Set<LocalDate> = emptySet(),
        val savedScroll: SavedScroll? = null,
        val add: PlanAddUiState? = null,
        val edit: PlanEditUiState? = null,
        // 입력 시트의 rememberSaveable 키다. 프로세스마다 달라 — add는 프로세스 데스 뒤 null로 시작하는데
        // 시트 상태만 복원되면 죽기 전 초안과 열린 날짜 시트가 다음 열림에 되살아난다.
        // AddClosed마다 올린다 — 같은 틱에 닫고 여는 진입에서 중간의 null이 합쳐져도 키가 달라져 초안이 남지 않는다.
        val addSheetKey: Long = System.nanoTime(),
        // addSheetKey와 같은 이유로 수정 시트의 하위 할 일 입력·삭제 확인이 다음 열림에 되살아나지 않게 한다.
        val editSheetKey: Long = System.nanoTime(),
        // addSheetKey와 같은 이유로 선택 날짜 시트의 초안이 다음 열림에 되살아나지 않게 한다.
        val selectionDateSheetKey: Long = System.nanoTime(),
        // 저장하지 않는다 — 탭 entry가 새로 생길 때마다 접힌 채 시작한다.
        val anytimeCollapsed: Boolean = true,
        // null이면 저장된 보기를 아직 읽지 않았다 — 저장값이 목록인 사용자에게 캘린더를 먼저 그리지 않는다.
        // 아래 두 저장값과 함께 도착하므로 null이 아니면 셋 다 읽었다.
        val viewMode: PlanViewMode? = null,
        val collapsedListSections: Set<PlanListSection> = PlanListSection.DEFAULT_COLLAPSED,
        val expandedTaskIds: Set<String> = emptySet(),
        val completingSubtaskIds: Set<String> = emptySet(),
        val completingTaskIds: Set<String> = emptySet(),
        val subtaskCompletionHolds: Set<String> = emptySet(),
        val taskCompletionHolds: Set<String> = emptySet(),
        // 놓은 직후 쓰기 결과가 DB 방출로 오기 전까지 화면에 먼저 반영하는 시작 시각이다(null = 시각 지우기).
        val pendingStarts: Map<String, LocalTime?> = emptyMap(),
        // 대기 중인 놓기가 저장될 때 찍힐 놓은 시각이다. 칸 순서를 방출 전후로 같게 둔다.
        val pendingDroppedAt: Map<String, String> = emptyMap(),
        val pendingResizes: Map<String, PendingResize> = emptyMap(),
        // 반복 회차가 예외 행으로 바뀌어도 사본이 따라올 때까지 같은 회차에 표시한다.
        val pendingEvents: Map<String, EventPlacement> = emptyMap(),
        val writingEventKeys: Set<String> = emptySet(),
        // 쓰기가 돌려준 회차다. 반복 회차는 처음 쓰면 예외 회차가 생겨, 사본이 따라오기 전의 다음 쓰기도 그 회차에 해야 한다.
        val writtenEventRefs: Map<String, PlanCalendarEventRef> = emptyMap(),
        // null이면 선택 모드가 아니다.
        val selectedIds: Set<String>? = null,
        val isSelectionDateSheetVisible: Boolean = false,
    ) : BaseContract.State {
        // 목록 위치는 그대로 둔다 — 줄 순서 키에 시작 시각이 없어 방출 뒤에도 같은 순서다.
        private val shownTasks: List<PlanTask>
            get() = if (pendingStarts.isEmpty() && pendingResizes.isEmpty()) {
                tasks
            } else {
                tasks.map { task ->
                    val dropped = if (task.id in pendingStarts) {
                        val start = pendingStarts[task.id]
                        task.copy(startTime = start, droppedAt = if (start != null) pendingDroppedAt[task.id] ?: task.droppedAt else task.droppedAt)
                    } else {
                        task
                    }
                    pendingResizes[task.id]
                        ?.let { dropped.copy(startTime = it.startTime, estimatedMinutes = it.minutes) }
                        ?: dropped
                }
            }

        val shownEvents: List<PlanCalendarEvent>
            get() = if (pendingEvents.isEmpty()) {
                events
            } else {
                events.map { event -> pendingEvents[event.occurrenceKey]?.let(event::withPlacement) ?: event }
            }

        private val placements: List<BlockPlacement> get() = placeBlocks(day, shownTasks, shownEvents)

        val blocks: List<TimelineBlock>
            get() = placements.map { placement ->
                when (val item = placement.item) {
                    is TimelineItem.Task -> placement.toTimelineBlock(item.task, day)
                    is TimelineItem.Event -> placement.toEventBlock(item.event, day, item.event.occurrenceKey in writingEventKeys)
                }
            }

        val anytime: AnytimeUiState get() = anytimeUiState(day, shownTasks, events, anytimeCollapsed)

        val openEvent: PlanCalendarEvent? get() = openEventKey?.let { key -> shownEvents.firstOrNull { it.key == key } }

        val list: PlanListUiState
            get() = planListUiState(
                day,
                shownTasks,
                collapsedListSections,
                expandedTaskIds,
                completingSubtaskIds,
                completingTaskIds,
            )

        val shownViewMode: PlanViewMode? get() = if (selectedIds != null) PlanViewMode.LIST else viewMode

        val selectableTasks: List<PlanTask> get() = list.selectableTasks(day)

        // 정렬이 안정적이라 아무 때나(null)와 같은 시각은 목록 순서로 남는다.
        val selectionChatIds: List<String>
            get() {
                val selected = selectedIds ?: return emptyList()
                return selectableTasks
                    .filter { it.id in selected && !it.isSample }
                    .sortedWith(compareBy(nullsFirst()) { it.startTime })
                    .map { it.id }
            }

        fun weekDaysOf(day: LocalDate): List<WeekDay> =
            weekOf(day).map { date ->
                WeekDay(
                    date = date,
                    isToday = date == today,
                    isSelected = date == selectedDay,
                    hasDot = date in datesWithPlans && date != selectedDay,
                )
            }

        val restoredScrollPx: Int? get() = savedScroll?.takeIf { it.day == day }?.px

        fun nowMinute(now: LocalDateTime): Int? =
            if (now.toLocalDate() == day) now.hour * 60 + now.minute else null

        fun scrollTarget(now: LocalDateTime): ScrollTarget {
            nowMinute(now)?.let { return ScrollTarget(it, NOW_LINE_VIEWPORT_FRACTION) }
            val firstStart = placeBlocks(day, tasks, events).firstOrNull()?.startMinute ?: DEFAULT_SCROLL_MINUTE
            return ScrollTarget(firstStart, 0f)
        }
    }

    data class SavedScroll(val day: LocalDate, val px: Int)

    data class PendingResize(val startTime: LocalTime, val minutes: Int)

    data class EventPlacement(val beginMillis: Long, val endMillis: Long)

    data class WeekDay(
        val date: LocalDate,
        val isToday: Boolean,
        val isSelected: Boolean,
        val hasDot: Boolean,
    )

    data class ScrollTarget(val minute: Int, val viewportFraction: Float)

    // 할 일 블록과 캘린더 일정 블록(event != null)이 같은 끌기·선택·길이 조절을 쓴다. id는 할 일 id 또는 일정 키다.
    data class TimelineBlock(
        val id: String,
        val title: String,
        val isDone: Boolean,
        val subtaskCount: Int,
        val completedSubtaskCount: Int,
        val topDp: Float,
        val heightDp: Float,
        val column: Int,
        val columnCount: Int,
        val showsSubtaskMeta: Boolean,
        val startMinute: Int,
        // 자정에서 자르기 전 길이다(heightDp는 자른 길이).
        val blockMinutes: Int,
        // 전날에서 이어 그린 조각만 false다 — 선택과 길이 조절은 완료한 블록도 된다.
        val isSelectable: Boolean,
        val isDraggable: Boolean,
        val event: EventFace? = null,
    )

    // 읽기 전용 캘린더의 일정은 길게 누르면 옮길 수 없다는 안내만 띄운다.
    data class EventFace(val event: PlanCalendarEvent, val isReadOnly: Boolean)

    sealed interface Intent : BaseContract.Intent {
        data object Resumed : Intent
        data object Paused : Intent

        data class SelectDay(val day: LocalDate) : Intent

        data class ShowWeek(val monday: LocalDate) : Intent

        data class ToggleDone(val taskId: String) : Intent

        data class DropTask(val taskId: String, val startTime: LocalTime?) : Intent

        data class ResizeTask(val taskId: String, val startTime: LocalTime, val minutes: Int) : Intent

        data class DropEvent(val key: String, val startTime: LocalTime) : Intent

        data class ResizeEvent(val key: String, val startTime: LocalTime, val minutes: Int) : Intent

        data object PressReadOnlyEvent : Intent

        data class MoveTasks(
            val taskIds: List<String>,
            val day: LocalDate,
            val startTime: LocalTime?,
            val remindBeforeMinutes: Int?,
        ) : Intent

        data class DeleteTasks(val taskIds: List<String>) : Intent

        data object StartSelection : Intent

        data object EndSelection : Intent

        data class ToggleSelected(val taskId: String) : Intent

        data object ToggleSelectAll : Intent

        data object OpenSelectionDateSheet : Intent

        data object CloseSelectionDateSheet : Intent

        data object SendSelectedToChat : Intent

        data class Undo(val actionId: Long) : Intent

        data class SaveScroll(val day: LocalDate, val px: Int) : Intent

        data object NavigateToNotice : Intent

        data object NavigateToSettings : Intent

        data object OpenAdd : Intent

        data object OpenToday : Intent

        data object OpenAddToday : Intent

        data object CloseAdd : Intent

        data class ChangeAddMinutes(val minutes: Int?) : Intent

        data class SubmitAdd(val title: String, val memo: String?) : Intent

        data class ConfirmAddSchedule(
            val day: LocalDate?,
            val startTime: LocalTime?,
            val remindBeforeMinutes: Int?,
        ) : Intent
        data object ToggleAnytime : Intent

        // 끌기 상태는 PlanRoute가 쥐므로 누른 순간의 값을 싣는다.
        data class ChangeViewMode(val mode: PlanViewMode, val isDragging: Boolean) : Intent

        data class ToggleListSection(val section: PlanListSection) : Intent

        data class ToggleTaskExpanded(val taskId: String) : Intent

        // 목록 보기 아무 때나 섹션의 미완료 카드를 끌어 놓은 뒤의 순서다.
        data class ReorderAnytime(val taskIds: List<String>) : Intent

        data class CheckSubtask(val taskId: String, val subtaskId: String) : Intent

        data class OpenTask(val id: String) : Intent

        data class OpenEvent(val key: String) : Intent

        data object CloseEvent : Intent

        data object OpenEventInCalendar : Intent

        data class DraftTitleChanged(val title: String) : Intent

        data class DraftMemoChanged(val memo: String) : Intent

        data class DraftMinutesChanged(val minutes: Int?) : Intent

        data class DraftScheduleChanged(
            val day: LocalDate?,
            val startTime: LocalTime?,
            val remindBeforeMinutes: Int?,
        ) : Intent

        data class DraftReminderBeforeChanged(val minutes: Int?) : Intent

        data object DraftToggleDone : Intent

        data class DraftAddSubtask(val title: String) : Intent

        data class DraftUpdateSubtaskTitle(val id: String, val title: String) : Intent

        data class DraftToggleSubtask(val id: String) : Intent

        data class DraftDeleteSubtask(val id: String) : Intent

        data class DraftReorderSubtasks(val ids: List<String>) : Intent

        data object SaveEdit : Intent

        data object RequestCloseEdit : Intent

        /** 확인 없이 닫는다 — 되돌릴 값이 있는지 묻는 경로는 [RequestCloseEdit]다. */
        data object CloseEdit : Intent

        data object ConfirmDiscard : Intent

        data object DismissDiscardPrompt : Intent

        data object SplitTask : Intent

        data object StartFocusTimer : Intent

        data object DeleteFromEdit : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class DayLoaded(
            val day: LocalDate,
            val tasks: List<PlanTask>,
            val events: List<PlanCalendarEvent> = emptyList(),
        ) : Event

        data class EventSheetChanged(val key: String?) : Event

        data class DaySelected(val day: LocalDate) : Event

        data class TodayRefreshed(val today: LocalDate) : Event

        data class DatesWithPlansLoaded(val dates: Set<LocalDate>) : Event

        data class ScrollSaved(val day: LocalDate, val px: Int) : Event

        data class AddOpened(val add: PlanAddUiState) : Event

        data object AddClosed : Event

        data class AddMinutesChanged(val minutes: Int?) : Event

        data class AddScheduleChanged(
            val day: LocalDate?,
            val startTime: LocalTime?,
            val remindBeforeMinutes: Int?,
        ) : Event
        data object AnytimeToggled : Event

        data class PreferencesLoaded(
            val mode: PlanViewMode,
            val sections: Set<PlanListSection>,
            val taskIds: Set<String>,
        ) : Event

        data class SubtaskCompletionStarted(val subtaskId: String) : Event

        data class SubtaskCompletionHoldEnded(val subtaskId: String) : Event

        data class SubtaskCompletionCancelled(val subtaskId: String) : Event

        data class TaskCompletionStarted(val taskId: String) : Event

        data class TaskCompletionHoldEnded(val taskId: String) : Event

        data class TaskCompletionCancelled(val taskId: String) : Event

        data class TaskDropped(val taskId: String, val startTime: LocalTime?, val droppedAt: String) : Event

        data class DropReverted(val taskId: String, val startTime: LocalTime?) : Event

        data class TaskResized(val taskId: String, val resize: PendingResize) : Event

        data class ResizeReverted(val taskId: String, val resize: PendingResize) : Event

        data class PendingPlacementsCleared(val taskIds: Set<String>) : Event

        data class EventPlaced(val key: String, val placed: EventPlacement) : Event

        // previous는 이 쓰기 전의 대기 값이다. 놓은 값이 그대로 남아 있을 때만 그 값으로 되돌린다.
        data class EventPlacementReverted(val key: String, val placed: EventPlacement, val previous: EventPlacement?) : Event

        data class EventWritten(val key: String, val ref: PlanCalendarEventRef) : Event

        data class EventWriting(val key: String, val isWriting: Boolean) : Event

        data class EditOpened(val edit: PlanEditUiState) : Event

        data object EditClosed : Event

        data class DraftChanged(val draft: PlanTaskDetail) : Event

        data object DiscardPromptOpened : Event

        data object DiscardPromptClosed : Event

        data object SelectionStarted : Event

        data object SelectionEnded : Event

        data class SelectionChanged(val ids: Set<String>) : Event

        data class SelectionDateSheetChanged(val visible: Boolean) : Event
    }

    sealed interface UndoMessage {
        data class Placed(val title: String, val startTime: LocalTime) : UndoMessage

        data class Moved(val startTime: LocalTime) : UndoMessage

        data object ToAnytime : UndoMessage

        /** [edge]는 위쪽 점이면 새 시작 시각, 아래쪽 점이면 새 끝 시각이다. */
        data class Resized(val minutesDelta: Int, val edge: LocalTime, val fromTop: Boolean) : UndoMessage

        data class TasksMoved(val day: LocalDate, val count: Int, val isReminderRejected: Boolean) : UndoMessage

        data class TasksDeleted(val count: Int) : UndoMessage
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect

        data object NavigateToNotice : SideEffect

        data object NavigateToSettings : SideEffect

        sealed interface NavigateToChat : SideEffect {
            val source: String

            data class SplitTask(val taskId: String, override val source: String) : NavigateToChat

            data class AttachTasks(val taskIds: List<String>, override val source: String) : NavigateToChat
        }

        data class NavigateToTimer(val taskId: String) : SideEffect

        data class OpenCalendarEvent(val eventId: Long, val beginMillis: Long, val endMillis: Long) : SideEffect

        // 일정은 언제든지 줄을 오가지 않아 되돌려도 줄 높이가 그대로다.
        data class DropFailed(val id: String, val isEvent: Boolean = false) : SideEffect
        data class ResizeFailed(val id: String) : SideEffect

        /** [Intent.Undo]는 [actionId]가 아직 마지막 동작일 때만 되돌리고 아니면 무시된다. */
        data class ShowUndo(val actionId: Long, val message: UndoMessage) : SideEffect

        data object DismissUndo : SideEffect

        data object UndoFailed : SideEffect
    }
}

// 고른 날 안에서 시작하고 끝나는 일정만 끈다. 여러 날에 걸친 일정은 들리지 않는다.
private fun BlockPlacement.toEventBlock(event: PlanCalendarEvent, day: LocalDate, isWriting: Boolean): PlanContract.TimelineBlock {
    val isInDay = event.start.toLocalDate() == day && event.end <= day.plusDays(1).atStartOfDay()
    val isMovable = isInDay && event.isWritable && !isWriting
    return PlanContract.TimelineBlock(
        id = event.key,
        title = event.title.orEmpty(),
        isDone = false,
        subtaskCount = 0,
        completedSubtaskCount = 0,
        topDp = blockTopDp(startMinute),
        heightDp = blockHeightDp(endMinute - startMinute),
        column = column,
        columnCount = columnCount,
        showsSubtaskMeta = false,
        startMinute = startMinute,
        blockMinutes = event.minutes,
        isSelectable = isMovable,
        isDraggable = isMovable,
        // 남긴 회차는 누를 수 없는 사본이라 길게 눌러도 안내하지 않는다.
        event = PlanContract.EventFace(event, isReadOnly = !event.isWritable && !event.isRetained),
    )
}

internal val PlanCalendarEvent.minutes: Int get() = Duration.between(start, end).toMinutes().toInt()

internal val PlanCalendarEvent.elapsedDuration: Duration get() = Duration.ofMillis(endMillis - beginMillis)

internal fun PlanCalendarEvent.moveStart(startTime: LocalTime, zone: ZoneId): Instant {
    val day = start.toLocalDate()
    val requested = day.atTime(startTime).atZone(zone).toInstant()
    val latest = day.plusDays(1).atStartOfDay(zone).toInstant().minus(elapsedDuration)
    return minOf(requested, latest)
}

internal val PlanCalendarEvent.placement: PlanContract.EventPlacement
    get() = PlanContract.EventPlacement(beginMillis, endMillis)

internal fun PlanCalendarEvent.withPlacement(placement: PlanContract.EventPlacement): PlanCalendarEvent {
    val zone = ZoneId.systemDefault()
    return copy(
        start = Instant.ofEpochMilli(placement.beginMillis).atZone(zone).toLocalDateTime(),
        end = Instant.ofEpochMilli(placement.endMillis).atZone(zone).toLocalDateTime(),
        beginMillis = placement.beginMillis,
        endMillis = placement.endMillis,
    )
}

private fun BlockPlacement.toTimelineBlock(task: PlanTask, day: LocalDate): PlanContract.TimelineBlock {
    val heightDp = blockHeightDp(endMinute - startMinute)
    val isSelectable = task.plannedFor == day
    return PlanContract.TimelineBlock(
        id = task.id,
        title = task.title,
        isDone = task.isDone,
        subtaskCount = task.subtaskCount,
        completedSubtaskCount = task.completedSubtaskCount,
        topDp = blockTopDp(startMinute),
        heightDp = heightDp,
        column = column,
        columnCount = columnCount,
        showsSubtaskMeta = task.subtaskCount > 0 && showsSubtaskMeta(heightDp),
        startMinute = startMinute,
        blockMinutes = blockMinutes(task.estimatedMinutes, task.subtaskMinutesSum),
        isSelectable = isSelectable,
        isDraggable = isSelectable && !task.isDone,
    )
}

internal fun PlanTask.toLiftedBlock(): PlanContract.TimelineBlock {
    val minutes = min(blockMinutes(estimatedMinutes, subtaskMinutesSum), MINUTES_PER_DAY)
    return BlockPlacement(TimelineItem.Task(this), startMinute = 0, endMinute = minutes, column = 0, columnCount = 1)
        .toTimelineBlock(this, plannedFor)
}
