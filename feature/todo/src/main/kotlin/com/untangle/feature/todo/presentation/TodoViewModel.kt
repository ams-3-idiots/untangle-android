package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ArchiveTodoUseCase
import com.untangle.feature.todo.domain.usecase.DeleteTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.RefreshTodosUseCase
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
 * through use cases and surface back via that same Flow (offline-first, unidirectional). Navigation
 * to the AI chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral
 * core:navigation [ChatRoute]; the app router turns that into the overlay sheet.
 *
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정: init also kicks off exactly one remote → Room
 * sync ([RefreshTodosUseCase]). The `init` block is the dedup guard — it runs once per ViewModel
 * instance, so recompositions and configuration changes never re-trigger the refresh. Success is
 * silent (the Room Flow re-emits the merged todos); failure routing is offline-aware [#83] — see
 * [runSync]: offline is a warm-only snackbar (the offline-first home stays usable), while
 * server/auth/unknown fall back to the cold error view only when there is nothing cached to show.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeHomeTodos: ObserveHomeTodosUseCase,
    private val refreshTodos: RefreshTodosUseCase,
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

        // One-shot sync on entry [TEA-256]. The retry button re-runs the exact same path.
        runSync()
    }

    /**
     * Runs one remote → Room sync [TEA-256] and folds the outcome into state [#77, #83].
     *
     * The result is a [SyncError] value (never a transport exception — the repository already
     * translated it). Routing depends on the kind of failure (iOS PR #36 back-feed, #83):
     *
     * - **[SyncError.OFFLINE]** never blocks the offline-first home. The local Room cache keeps the
     *   list / empty state fully valid with no network, so offline is surfaced **only** as a warm
     *   snackbar (when cached todos are already on screen) and **never** stored in `state.syncError`
     *   — so it can never drive the cold error view. On an empty offline start it is silent (the
     *   empty state stands alone); the snackbar is meant for a later network action, not a cold boot.
     * - **server / auth / unknown** keep the original warm-gated split: stored in `state.syncError`
     *   → cold error view when there is nothing cached to show ([TodoContract.State.isEmpty]);
     *   otherwise a transient warm snackbar over the retained list (never both).
     *
     * The `isEmpty` read happens after any [dispatch] returns — dispatch mutates `uiState`
     * synchronously, so this reads the just-reduced snapshot. On success it clears any lingering
     * `syncError`.
     */
    private fun runSync() {
        viewModelScope.launch {
            when (val error = refreshTodos()) {
                null -> dispatch(TodoContract.Event.SyncSucceeded)

                SyncError.OFFLINE ->
                    if (!currentState.isEmpty) {
                        setSideEffect(TodoContract.SideEffect.ShowMessage(error.toUserMessage()))
                    }

                else ->
                    if (currentState.isEmpty) {
                        dispatch(TodoContract.Event.SyncFailed(error))
                    } else {
                        setSideEffect(TodoContract.SideEffect.ShowMessage(error.toUserMessage()))
                    }
            }
        }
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
                viewModelScope.launch { addTodo(intent.title, intent.importance, intent.estimatedMinutes) }
            }

            is TodoContract.Intent.AddThenEdit -> {
                // §4-C ③: close the add sheet, insert the draft, then open the *new* todo's edit
                // sheet by its returned row id. editTargetId resolves live against the sections —
                // the sheet renders once the Room Flow re-emits with the inserted row (a few ms).
                dispatch(TodoContract.Event.AddSheetClosed)
                viewModelScope.launch {
                    val newId = addTodo(intent.title, intent.importance, intent.estimatedMinutes)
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
                dispatch(TodoContract.Event.OverflowMenuClosed)
                setSideEffect(TodoContract.SideEffect.ShowMessage("설정은 준비 중이에요"))
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))

            TodoContract.Intent.RetrySync ->
                runSync()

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
                // itemId. Chat looks the id up to mount the context card and files subtasks under it.
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = it.toString()))) }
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

            is TodoContract.Event.SyncFailed -> state.copy(syncError = event.error)
            TodoContract.Event.SyncSucceeded -> state.copy(syncError = null)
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
