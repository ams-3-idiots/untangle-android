package com.untangle.core.network.model

import kotlinx.serialization.Serializable

/**
 * Placeholder serverless DTO for an Untangle item.
 *
 * Fields are assumptions until the backend contract is finalized; the real
 * schema (AI classify / refine / decompose / prioritize + sync payloads) will
 * replace these. DTOs live in `core:network`; the DTO -> domain/entity mapping
 * (`asExternalModel` etc.) is owned by `core:data` to keep the ACL boundary in
 * one place.
 */
@Serializable
data class NetworkItem(
    val id: String,
    val content: String = "",
)
