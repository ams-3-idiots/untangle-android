package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class TimeZoneRequestDto(val timeZone: String)

@Serializable
internal data class LocaleRequestDto(val locale: String)
