package com.untangle.feature.timer.domain.repository

internal interface FocusActivityRepository {

    suspend fun setFocusing(focusing: Boolean)
}
