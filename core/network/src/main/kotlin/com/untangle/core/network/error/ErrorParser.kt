package com.untangle.core.network.error

/**
 * Matches this exception's raw error body (`cause?.message`, set by
 * [com.untangle.core.network.checkResponse]) against a feature-owned [HttpErrorType]
 * enum, returning the matching entry or `null` when the error is not one the feature
 * handles explicitly. Only entries with [HttpErrorType.isHandledOnDomain] participate.
 *
 * Adapted from the AndroidArchi reference (`handlingErrorOnUseCase`), renamed
 * neutrally — Untangle features may call this from any error-translation point
 * (typically the Repository in `data/`), not just a UseCase.
 */
inline fun <reified E> HttpResponseException.matchErrorTypeOrNull(): E?
    where E : Enum<E>, E : HttpErrorType =
    enumValues<E>().firstOrNull { it.type == cause?.message && it.isHandledOnDomain }

/**
 * True for failures every feature should route through common policy instead of
 * feature-specific handling: 401 (auth), 404 (missing resource), 5xx (server failure).
 *
 * Adapted from the AndroidArchi reference (`isCommonErrorHandling`).
 */
fun HttpResponseException.isCommonErrorHandling(): Boolean =
    rawCode == 401 || rawCode == 404 || rawCode >= 500
