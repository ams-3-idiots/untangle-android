package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ArchiveTodoUseCase
import com.untangle.feature.todo.domain.usecase.DeleteTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.RestoreTodoUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * "할 일"(홈) MVI ViewModel (TEA-295). Inherits the project's own [BaseViewModel] (core:common)
 * — no external MVI library.
 *
 * On init it subscribes to the home aggregate (Room = SSOT) and reduces each emission into the
 * three sections of [TodoContract.State]. Writes (toggle / archive / restore / delete / add) go
 * through use cases and surface back via that same Flow (offline-first, unidirectional). Todo is
 * **offline-only** — Room is the single source of truth, there is no remote sync (#92). Navigation
 * to the AI chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral
 * core:navigation [ChatRoute]; the app router turns that into the overlay sheet.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeHomeTodos: ObserveHomeTodosUseCase,
    private val addTodo: AddTodoUseCase,
    private val addSubtask: AddSubtaskUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val updateTodo: UpdateTodoUseCase,
    private val archiveTodo: ArchiveTodoUseCase,
    private val restoreTodo: RestoreTodoUseCase,
    private val deleteTodo: DeleteTodoUseCase,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(TodoContract.State()) {

    init {
        observeHomeTodos()
            .onEach { home -> dispatch(TodoContract.Event.HomeLoaded(home)) }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            is TodoContract.Intent.ToggleDone ->
                viewModelScope.launch { toggleTodo(intent.todo) }

            is TodoContract.Intent.LongPress ->
                dispatch(TodoContract.Event.OptionsOpened(intent.todo))

            TodoContract.Intent.CloseOptions ->
                dispatch(TodoContract.Event.OptionsClosed)

            TodoContract.Intent.ArchiveTarget -> {
                val target = currentState.optionsTarget
                dispatch(TodoContract.Event.OptionsClosed)
                target?.let { todo -> viewModelScope.launch { archiveTodo(todo.id) } }
            }

            TodoContract.Intent.DeleteTarget -> {
                val target = currentState.optionsTarget
                dispatch(TodoContract.Event.OptionsClosed)
                target?.let { todo -> viewModelScope.launch { deleteTodo(todo.id) } }
            }

            is TodoContract.Intent.RestoreArchived ->
                viewModelScope.launch { restoreTodo(intent.todo.id) }

            TodoContract.Intent.ToggleActiveSection ->
                dispatch(TodoContract.Event.ActiveSectionToggled)

            TodoContract.Intent.ToggleDoneSection ->
                dispatch(TodoContract.Event.DoneSectionToggled)

            TodoContract.Intent.ToggleArchivedSection ->
                dispatch(TodoContract.Event.ArchivedSectionToggled)

            TodoContract.Intent.OpenAddSheet ->
                dispatch(TodoContract.Event.AddSheetOpened)

            TodoContract.Intent.CloseAddSheet ->
                dispatch(TodoContract.Event.AddSheetClosed)

            is TodoContract.Intent.SubmitNewTodo -> {
                dispatch(TodoContract.Event.AddSheetClosed)
                viewModelScope.launch {
                    addTodo(intent.title, intent.importance, intent.estimatedMinutes, intent.memo)
                }
            }

            is TodoContract.Intent.AddThenEdit -> {
                // §4-C ③: close the add sheet, insert the draft, then open the *new* todo's edit
                // sheet by its returned row id. editTargetId resolves live against the sections —
                // the sheet renders once the Room Flow re-emits with the inserted row (a few ms).
                dispatch(TodoContract.Event.AddSheetClosed)
                viewModelScope.launch {
                    val newId = addTodo(intent.title, intent.importance, intent.estimatedMinutes, intent.memo)
                    dispatch(TodoContract.Event.EditOpened(newId))
                }
            }

            TodoContract.Intent.OpenOverflowMenu ->
                dispatch(TodoContract.Event.OverflowMenuOpened)

            TodoContract.Intent.CloseOverflowMenu ->
                dispatch(TodoContract.Event.OverflowMenuClosed)

            TodoContract.Intent.AutoClassify -> {
                dispatch(TodoContract.Event.OverflowMenuClosed)
                setSideEffect(TodoContract.SideEffect.ShowMessage("우선순위 자동 분류는 준비 중이에요"))
            }

            TodoContract.Intent.OpenSettings -> {
                // Close the overflow menu, then navigate to the settings back-stack destination
                // (#91). Carries the neutral core:navigation [SettingsRoute] NavKey — the app router
                // pushes it on top of home (feature:todo never references feature:settings).
                dispatch(TodoContract.Event.OverflowMenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(SettingsRoute))
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))

            is TodoContract.Intent.ToggleExpand ->
                dispatch(TodoContract.Event.ExpandToggled(intent.id))

            is TodoContract.Intent.ToggleSubtask ->
                viewModelScope.launch { toggleTodo(intent.subtask.id, intent.subtask.isDone) }

            TodoContract.Intent.EditTarget -> {
                val target = currentState.optionsTarget
                dispatch(TodoContract.Event.OptionsClosed)
                target?.let { todo -> dispatch(TodoContract.Event.EditOpened(todo.id)) }
            }

            TodoContract.Intent.CloseEdit ->
                dispatch(TodoContract.Event.EditClosed)

            is TodoContract.Intent.UpdateDetails ->
                viewModelScope.launch {
                    updateTodo(intent.id, intent.title, intent.memo, intent.importance, intent.estimatedMinutes)
                }

            is TodoContract.Intent.AddSubtask ->
                currentState.editTargetId?.let { parentId ->
                    viewModelScope.launch { addSubtask(parentId, intent.title) }
                } ?: Unit

            TodoContract.Intent.SplitTodo -> {
                // Open the Chat overlay in 쪼개기 with this todo as context (§5 (b), picker skipped):
                // close the edit sheet first (an open ModalBottomSheet is a separate window that
                // would sit over the overlay), then navigate carrying the target id as ChatRoute
                // itemId (the UUID string as-is, #95 — no conversion). Chat looks the id up to
                // mount the context card and files subtasks under it.
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = it))) }
            }

            TodoContract.Intent.ArchiveFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { archiveTodo(it) } }
            }

            TodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { deleteTodo(it) } }
            }
        }
    }

    override fun reduce(state: TodoContract.State, event: TodoContract.Event): TodoContract.State =
        when (event) {
            is TodoContract.Event.HomeLoaded -> state.copy(
                active = event.home.active,
                done = event.home.done,
                archived = event.home.archived,
                isLoading = false,
            )

            is TodoContract.Event.OptionsOpened -> state.copy(optionsTarget = event.todo)
            TodoContract.Event.OptionsClosed -> state.copy(optionsTarget = null)

            TodoContract.Event.ActiveSectionToggled -> state.copy(activeExpanded = !state.activeExpanded)
            TodoContract.Event.DoneSectionToggled -> state.copy(doneExpanded = !state.doneExpanded)
            TodoContract.Event.ArchivedSectionToggled -> state.copy(archivedExpanded = !state.archivedExpanded)

            TodoContract.Event.AddSheetOpened -> state.copy(isAddSheetOpen = true)
            TodoContract.Event.AddSheetClosed -> state.copy(isAddSheetOpen = false)

            TodoContract.Event.OverflowMenuOpened -> state.copy(isOverflowMenuOpen = true)
            TodoContract.Event.OverflowMenuClosed -> state.copy(isOverflowMenuOpen = false)

            is TodoContract.Event.ExpandToggled -> state.copy(
                expandedIds = if (event.id in state.expandedIds) {
                    state.expandedIds - event.id
                } else {
                    state.expandedIds + event.id
                },
            )

            is TodoContract.Event.EditOpened -> state.copy(editTargetId = event.id)
            TodoContract.Event.EditClosed -> state.copy(editTargetId = null)
        }
}
