package com.untangle.feature.todo.domain.repository

internal interface EditingActivityRepository {

    suspend fun setEditing(editing: Boolean)
}
