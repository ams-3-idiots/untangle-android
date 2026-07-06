package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ArchiveTodoUseCase
import com.untangle.feature.todo.domain.usecase.DeleteTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.RefreshTodosUseCase
import com.untangle.feature.todo.domain.usecase.RestoreTodoUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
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
 * through use cases and surface back via that same Flow (offline-first, unidirectional). Navigation
 * to the AI chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral
 * core:navigation [ChatRoute]; the app router turns that into the overlay sheet.
 *
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정: init also kicks off exactly one remote → Room
 * sync ([RefreshTodosUseCase]). The `init` block is the dedup guard — it runs once per ViewModel
 * instance, so recompositions and configuration changes never re-trigger the refresh. Success is
 * silent (the Room Flow re-emits the merged todos); failure surfaces once as a
 * [TodoContract.SideEffect.ShowMessage] snackbar while the cached todos stay on screen.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeHomeTodos: ObserveHomeTodosUseCase,
    refreshTodos: RefreshTodosUseCase,
    private val addTodo: AddTodoUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val archiveTodo: ArchiveTodoUseCase,
    private val restoreTodo: RestoreTodoUseCase,
    private val deleteTodo: DeleteTodoUseCase,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.SideEffect>(TodoContract.State()) {

    init {
        observeHomeTodos()
            .onEach { home ->
                updateState {
                    copy(
                        active = home.active,
                        done = home.done,
                        archived = home.archived,
                        isLoading = false,
                    )
                }
            }
            .launchIn(viewModelScope)

        // One-shot sync on entry [TEA-256]. Errors come back as SyncError values (never transport
        // exceptions) — map to user copy here, presentation's job.
        viewModelScope.launch {
            refreshTodos()?.let { error ->
                setSideEffect(TodoContract.SideEffect.ShowMessage(error.toUserMessage()))
            }
        }
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            is TodoContract.Intent.ToggleDone ->
                viewModelScope.launch { toggleTodo(intent.todo) }

            is TodoContract.Intent.LongPress ->
                updateState { copy(optionsTarget = intent.todo) }

            TodoContract.Intent.CloseOptions ->
                updateState { copy(optionsTarget = null) }

            TodoContract.Intent.ArchiveTarget -> {
                val target = currentState.optionsTarget
                updateState { copy(optionsTarget = null) }
                target?.let { todo -> viewModelScope.launch { archiveTodo(todo.id) } }
            }

            TodoContract.Intent.DeleteTarget -> {
                val target = currentState.optionsTarget
                updateState { copy(optionsTarget = null) }
                target?.let { todo -> viewModelScope.launch { deleteTodo(todo.id) } }
            }

            is TodoContract.Intent.RestoreArchived ->
                viewModelScope.launch { restoreTodo(intent.todo.id) }

            TodoContract.Intent.ToggleActiveSection ->
                updateState { copy(activeExpanded = !activeExpanded) }

            TodoContract.Intent.ToggleDoneSection ->
                updateState { copy(doneExpanded = !doneExpanded) }

            TodoContract.Intent.ToggleArchivedSection ->
                updateState { copy(archivedExpanded = !archivedExpanded) }

            TodoContract.Intent.OpenAddSheet ->
                updateState { copy(isAddSheetOpen = true) }

            TodoContract.Intent.CloseAddSheet ->
                updateState { copy(isAddSheetOpen = false) }

            is TodoContract.Intent.SubmitNewTodo -> {
                updateState { copy(isAddSheetOpen = false) }
                viewModelScope.launch { addTodo(intent.title, intent.estimatedMinutes) }
            }

            TodoContract.Intent.OpenOverflowMenu ->
                updateState { copy(isOverflowMenuOpen = true) }

            TodoContract.Intent.CloseOverflowMenu ->
                updateState { copy(isOverflowMenuOpen = false) }

            TodoContract.Intent.AutoClassify -> {
                updateState { copy(isOverflowMenuOpen = false) }
                setSideEffect(TodoContract.SideEffect.ShowMessage("우선순위 자동 분류는 준비 중이에요"))
            }

            TodoContract.Intent.OpenSettings -> {
                updateState { copy(isOverflowMenuOpen = false) }
                setSideEffect(TodoContract.SideEffect.ShowMessage("설정은 준비 중이에요"))
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))
        }
    }
}

/**
 * Domain sync error → user-facing copy [TEA-256 예시/데모]. Lives in presentation — domain
 * carries classification only, never user strings (api-dto-code-gen §7).
 */
private fun SyncError.toUserMessage(): String = when (this) {
    SyncError.OFFLINE -> "오프라인이에요 — 저장된 할일을 보여드릴게요"
    SyncError.SERVER -> "서버가 잠시 불안정해요 — 나중에 다시 시도해 주세요"
    SyncError.UNAUTHORIZED -> "로그인이 필요해요 (데모: 세션 흐름 미확정)"
    SyncError.UNKNOWN -> "동기화 중 문제가 생겼어요 — 저장된 할일은 그대로예요"
}
