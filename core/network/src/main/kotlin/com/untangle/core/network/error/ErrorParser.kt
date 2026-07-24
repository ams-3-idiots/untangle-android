package com.untangle.core.network.error

/**
 * Matches this exception's raw error body (`cause?.message`, set by
 * [com.untangle.core.network.checkResponse]) against a feature-owned [HttpErrorType] enum,
 * or `null` when the feature does not handle the error explicitly. Only entries with
 * [HttpErrorType.isHandledOnDomain] participate.
 */
inline fun <reified E> HttpResponseException.matchErrorTypeOrNull(): E?
    where E : Enum<E>, E : HttpErrorType =
    enumValues<E>().firstOrNull { it.type == cause?.message && it.isHandledOnDomain }

/**
 * True for failures every feature should route through common policy instead of
 * feature-specific handling: 401 (auth), 404 (missing resource), 5xx (server failure).
 */
fun HttpResponseException.isCommonErrorHandling(): Boolean =
    rawCode == 401 || rawCode == 404 || rawCode >= 500
