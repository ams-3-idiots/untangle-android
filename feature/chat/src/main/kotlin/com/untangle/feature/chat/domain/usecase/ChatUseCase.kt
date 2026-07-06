package com.untangle.feature.chat.domain.usecase

/**
 * Feature-scoped use case placeholder for the chat slice, in `domain/usecase/` to mirror
 * the todo slice's `domain/{model,usecase,repository}` convention.
 *
 * [TEA-258] Chat is a scripted mock overlay with **no backend and no real data layer** — the
 * scripted transcript lives in presentation (`ChatMessage.chatScript`, UI-coupled to
 * `ChatContract.State`). A `domain/repository` + `repository/` seam would therefore wrap an
 * empty placeholder with no consumer (pure ceremony), so it is deliberately omitted; only the
 * folder convention (`domain/usecase/`) is aligned. Domain models are still undecided, so this
 * carries no real operation yet. When the product spec lands, concrete use cases live here and
 * a real repository seam is introduced then (see `com.untangle.feature.chat.data`).
 *
 * Stays `internal` — the domain layer never leaks out of the feature.
 */
internal interface ChatUseCase {
    suspend operator fun invoke()
}

/** No-op implementation so the slice compiles before the spec is final. */
internal class NoOpChatUseCase : ChatUseCase {
    override suspend fun invoke() = Unit
}
