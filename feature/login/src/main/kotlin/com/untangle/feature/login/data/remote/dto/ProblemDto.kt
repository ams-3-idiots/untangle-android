package com.untangle.feature.login.data.remote.dto

import kotlinx.serialization.Serializable

/** RFC7807 problem body. */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)
