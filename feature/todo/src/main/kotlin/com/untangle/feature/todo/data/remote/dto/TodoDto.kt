package com.untangle.feature.todo.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Envelope of `GET /todos`, modeled **explicitly on this feature's DTO** — there is no
 * shared success wrapper / `.data` unwrap in core:network (#25). Defensive shape
 * (api-dto-code-gen §3): every response field is nullable with a `null` default, so
 * neither a missing key nor an explicit `null` can crash deserialization while the
 * server contract is fluid. Unknown keys are already ignored by the shared
 * `Json { ignoreUnknownKeys = true }` (core:network) — the nullable defaults guard the
 * *other* direction (absent/null values). Stays `internal` and never leaves `data/remote/dto/`.
 */
@Serializable
internal data class TodoListDto(
    @SerialName("todos") val todos: List<TodoDto>? = null,
)

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * A single server-shaped todo. All fields nullable + defaulted (defensive DTO);
 * the null-defense itself happens in one place, the `toEntity()` mapper
 * ([TodoSyncDtoMappers]). `@SerialName` is always explicit (snake_case ↔ camelCase
 * mapping + rename safety).
 */
@Serializable
internal data class TodoDto(
    /** Server-side identifier, e.g. `"server-1"` in the demo fixture. */
    @SerialName("id") val id: String? = null,
    @SerialName("title") val title: String? = null,
    /** Priority bucket as an enum string ("P1".."P4") — mapped with a P4 fallback. */
    @SerialName("priority") val priority: String? = null,
    @SerialName("done") val done: Boolean? = null,
)
