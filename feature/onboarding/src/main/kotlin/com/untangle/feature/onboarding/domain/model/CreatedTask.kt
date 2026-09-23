package com.untangle.feature.onboarding.domain.model

internal data class CreatedTask(
    val id: String,
    val parentId: String?,
    val titleLength: Int,
    val memoLength: Int,
    val estimatedMinutes: Int?,
)
