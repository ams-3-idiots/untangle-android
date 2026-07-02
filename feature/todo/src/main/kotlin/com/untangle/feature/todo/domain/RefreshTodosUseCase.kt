package com.untangle.feature.todo.domain

import javax.inject.Inject

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Triggers one remote → Room sync. Thin pass-through to [TodoRepository] (golden
 * use-case style); success is silent — the refreshed todos arrive through the observed
 * Flow, and a non-null [SyncError] is the only signal presentation reacts to (snackbar).
 */
internal class RefreshTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(): SyncError? = repository.refreshTodos()
}
