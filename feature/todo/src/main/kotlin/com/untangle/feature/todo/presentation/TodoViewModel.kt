package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.DeleteTodoUseCase
import com.untangle.feature.todo.domain.ObserveGroupedTodosUseCase
import com.untangle.feature.todo.domain.ToggleTodoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Today (오늘) MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common)
 * — no external MVI library.
 *
 * On init it subscribes to the priority-grouped todos (Room = SSOT) and reduces each
 * emission into [TodoState]. Writes (toggle / delete) go through use cases and surface
 * back via that same Flow (offline-first, unidirectional). Navigation to the AI chat is
 * a one-shot [TodoSideEffect.Navigate] carrying a neutral core:navigation [ChatRoute];
 * the app router turns that into the overlay sheet. Splitting passes the target todo's
 * title as [ChatRoute.itemId] so chat can show it as context.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeGroupedTodos: ObserveGroupedTodosUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val deleteTodo: DeleteTodoUseCase,
) : BaseViewModel<TodoState, TodoIntent, TodoSideEffect>(TodoState()) {

    init {
        observeGroupedTodos()
            .onEach { groups -> updateState { copy(groups = groups, isLoading = false) } }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TodoIntent) {
        when (intent) {
            is TodoIntent.ToggleDone ->
                viewModelScope.launch { toggleTodo(intent.todo.id, !intent.todo.done) }

            is TodoIntent.LongPress ->
                updateState { copy(sheetTarget = intent.todo) }

            TodoIntent.CloseSheet ->
                updateState { copy(sheetTarget = null) }

            TodoIntent.SheetSplit -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                setSideEffect(TodoSideEffect.Navigate(ChatRoute(itemId = target?.title)))
            }

            TodoIntent.SheetEdit ->
                // Edit flow is out of scope (TEA-246 renders Today only) — just close.
                updateState { copy(sheetTarget = null) }

            TodoIntent.SheetDelete -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                target?.let { todo -> viewModelScope.launch { deleteTodo(todo.id) } }
            }

            TodoIntent.OpenChatFab ->
                setSideEffect(TodoSideEffect.Navigate(ChatRoute()))
        }
    }
}
