package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.usecase.DeleteTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveGroupedTodosUseCase
import com.untangle.feature.todo.domain.usecase.RefreshTodosUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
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
 * emission into [TodoContract.State]. Writes (toggle / delete) go through use cases and
 * surface back via that same Flow (offline-first, unidirectional). Navigation to the AI
 * chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral core:navigation
 * [ChatRoute]; the app router turns that into the overlay sheet. Splitting passes the
 * target todo's title as [ChatRoute.itemId] so chat can show it as context.
 *
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정: init also kicks off exactly one remote →
 * Room sync ([RefreshTodosUseCase]). The `init` block is the dedup guard — it runs once
 * per ViewModel instance, so recompositions and configuration changes never re-trigger
 * the refresh. Success is silent (the Room Flow above re-emits the merged todos);
 * failure surfaces once as a [TodoContract.SideEffect.ShowMessage] snackbar while the
 * cached todos stay on screen (offline-first).
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeGroupedTodos: ObserveGroupedTodosUseCase,
    refreshTodos: RefreshTodosUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val deleteTodo: DeleteTodoUseCase,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.SideEffect>(TodoContract.State()) {

    init {
        observeGroupedTodos()
            .onEach { groups -> updateState { copy(groups = groups, isLoading = false) } }
            .launchIn(viewModelScope)

        // One-shot sync on entry [TEA-256]. Errors come back as SyncError values (never
        // transport exceptions) — map to user copy here, presentation's job.
        viewModelScope.launch {
            refreshTodos()?.let { error ->
                setSideEffect(TodoContract.SideEffect.ShowMessage(error.toUserMessage()))
            }
        }
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            is TodoContract.Intent.ToggleDone ->
                viewModelScope.launch { toggleTodo(intent.todo.id, !intent.todo.done) }

            is TodoContract.Intent.LongPress ->
                updateState { copy(sheetTarget = intent.todo) }

            TodoContract.Intent.CloseSheet ->
                updateState { copy(sheetTarget = null) }

            TodoContract.Intent.SheetSplit -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = target?.title)))
            }

            TodoContract.Intent.SheetEdit ->
                // Edit flow is out of scope (TEA-246 renders Today only) — just close.
                updateState { copy(sheetTarget = null) }

            TodoContract.Intent.SheetDelete -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                target?.let { todo -> viewModelScope.launch { deleteTodo(todo.id) } }
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))
        }
    }
}

/**
 * Domain sync error → user-facing copy [TEA-256 예시/데모]. Lives in presentation —
 * domain carries classification only, never user strings (api-dto-code-gen §7).
 */
private fun SyncError.toUserMessage(): String = when (this) {
    SyncError.OFFLINE -> "오프라인이에요 — 저장된 할일을 보여드릴게요"
    SyncError.SERVER -> "서버가 잠시 불안정해요 — 나중에 다시 시도해 주세요"
    SyncError.UNAUTHORIZED -> "로그인이 필요해요 (데모: 세션 흐름 미확정)"
    SyncError.UNKNOWN -> "동기화 중 문제가 생겼어요 — 저장된 할일은 그대로예요"
}
