package com.untangle.feature.settings.domain.model

internal data class DeviceCalendar(
    val id: Long,
    val accountName: String,
    val accountType: String,
    val syncId: String?,
    val displayName: String?,
    val color: Int?,
    val isWritable: Boolean,
    val isPrimary: Boolean,
)

internal data class LinkedCalendar(
    val id: Long,
    val accountName: String,
    val displayName: String?,
)
