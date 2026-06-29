package com.untangle.feature.inbox.domain

/**
 * Feature-scoped use case placeholder for the inbox slice.
 *
 * Domain models are undecided, so this carries no real operation yet. When the
 * product spec lands, concrete use cases live here and orchestrate the feature's
 * own [com.untangle.feature.inbox.data] layer (which in turn calls core:data).
 *
 * Stays `internal` — the domain layer never leaks out of the feature.
 */
internal interface InboxUseCase {
    suspend operator fun invoke()
}

/** No-op implementation so the slice compiles before the spec is final. */
internal class NoOpInboxUseCase : InboxUseCase {
    override suspend fun invoke() = Unit
}
