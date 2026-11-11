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

/** [displayName]은 캘린더 목록을 읽지 못하면(권한 없음, 캘린더 사라짐) null이다. */
internal data class LinkedCalendar(
    val id: Long,
    val accountName: String,
    val displayName: String?,
)
