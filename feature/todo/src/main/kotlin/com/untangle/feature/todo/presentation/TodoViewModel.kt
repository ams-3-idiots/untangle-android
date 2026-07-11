package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.navigation.ArchiveRoute
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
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
    // Archive/delete are one-liner status/soft-delete flips with no feature rule of their own, so
    // (#108) the ViewModel calls the repository directly instead of via dedicated use cases.
    private val repository: TodoRepository,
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
                target?.let { todo -> viewModelScope.launch { repository.setStatus(todo.id, TaskStatus.ARCHIVED) } }
            }

            TodoContract.Intent.DeleteTarget -> {
                val target = currentState.optionsTarget
                dispatch(TodoContract.Event.OptionsClosed)
                target?.let { todo -> viewModelScope.launch { repository.delete(todo.id) } }
            }

            is TodoContract.Intent.ToggleSection ->
                dispatch(TodoContract.Event.SectionToggled(intent.section))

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

            TodoContract.Intent.OpenMenu ->
                dispatch(TodoContract.Event.MenuOpened)

            TodoContract.Intent.CloseMenu ->
                dispatch(TodoContract.Event.MenuClosed)

            TodoContract.Intent.OpenArchive -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(ArchiveRoute))
            }

            TodoContract.Intent.OpenSettings -> {
                // Close the hamburger menu, then navigate to the settings back-stack destination
                // (#91). Carries the neutral core:navigation [SettingsRoute] NavKey — the app router
                // pushes it on top of home (feature:todo never references feature:settings).
                dispatch(TodoContract.Event.MenuClosed)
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
                id?.let { viewModelScope.launch { repository.setStatus(it, TaskStatus.ARCHIVED) } }
            }

            TodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { repository.delete(it) } }
            }
        }
    }

    override fun reduce(state: TodoContract.State, event: TodoContract.Event): TodoContract.State =
        when (event) {
            is TodoContract.Event.HomeLoaded -> state.copy(
                active = event.home.active,
                done = event.home.done,
                isLoading = false,
            )

            is TodoContract.Event.OptionsOpened -> state.copy(optionsTarget = event.todo)
            TodoContract.Event.OptionsClosed -> state.copy(optionsTarget = null)

            is TodoContract.Event.SectionToggled -> state.copy(
                expandedSections = if (event.section in state.expandedSections) {
                    state.expandedSections - event.section
                } else {
                    state.expandedSections + event.section
                },
            )

            TodoContract.Event.AddSheetOpened -> state.copy(isAddSheetOpen = true)
            TodoContract.Event.AddSheetClosed -> state.copy(isAddSheetOpen = false)

            TodoContract.Event.MenuOpened -> state.copy(isMenuOpen = true)
            TodoContract.Event.MenuClosed -> state.copy(isMenuOpen = false)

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
