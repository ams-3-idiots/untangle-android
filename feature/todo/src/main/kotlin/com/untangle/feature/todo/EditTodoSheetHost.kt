package com.untangle.feature.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.untangle.core.ui.component.resolve
import com.untangle.feature.todo.presentation.component.EditTodoSheet
import com.untangle.feature.todo.presentation.edit.EditTodoContract
import com.untangle.feature.todo.presentation.edit.EditTodoViewModel
import kotlinx.coroutines.launch

/** 호출자는 [todoId]가 null이어도 이 호스트를 늘 컴포즈한다 — 알림 거부 안내가 시트가 닫힌 뒤 비동기 저장에서 나온다. */
@Composable
fun EditTodoSheetHost(
    todoId: String?,
    onDismiss: () -> Unit,
    onNavigate: (NavKey) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    val viewModel: EditTodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(todoId) {
        viewModel.handleIntent(
            if (todoId == null) EditTodoContract.Intent.Close else EditTodoContract.Intent.Open(todoId),
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is EditTodoContract.SideEffect.Navigate -> onNavigate(effect.key)
                // 스낵바가 사라질 때까지 기다리면 뒤의 Dismissed가 밀려 열린 id가 비지 않는다.
                is EditTodoContract.SideEffect.ShowMessage ->
                    launch { onShowSnackbar(effect.message.resolve(context), null) }
                EditTodoContract.SideEffect.Dismissed -> currentOnDismiss()
            }
        }
    }

    state.edit?.takeIf { it.origin.id == todoId }?.let { edit ->
        EditTodoSheet(
            draft = edit.draft,
            isDiscardDialogVisible = edit.isDiscardDialogVisible,
            isDirty = edit.isDirty,
            onIntent = viewModel::handleIntent,
        )
    }
}
