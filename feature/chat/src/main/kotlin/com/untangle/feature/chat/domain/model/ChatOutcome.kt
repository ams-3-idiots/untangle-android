package com.untangle.feature.chat.domain.model

/**
 * The result of an AI co-planning call [#120] — either a domain [Success] value or a domain
 * [Failure] carrying a [ChatError]. This is the feature-owned result type api-dto-code-gen §6
 * sanctions for non-caching remote calls: it keeps the transport exceptions confined to
 * `data/repository/`'s `runCatching` (they are translated to [ChatError] there), so the ViewModel
 * never sees `HttpResponseException`/`IOException`. Feature-local, `internal`.
 */
internal sealed interface ChatOutcome<out T> {

    /** The call succeeded — [value] is the domain result. */
    data class Success<T>(val value: T) : ChatOutcome<T>

    /** The call failed — [error] is the translated domain error (the source exception is dropped). */
    data class Failure(val error: ChatError) : ChatOutcome<Nothing>
}
