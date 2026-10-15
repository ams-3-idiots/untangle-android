package com.untangle.feature.todo.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data object TodoNavKey : NavKey

fun Navigator.navigateToTodo() = navigate(TodoNavKey)
