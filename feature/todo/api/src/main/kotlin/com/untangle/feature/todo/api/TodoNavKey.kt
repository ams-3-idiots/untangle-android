package com.untangle.feature.todo.api

import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

/** 같은 탭은 클래스로 찾으므로 할 일 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
@Serializable
data class TodoNavKey(override val request: TodoRequest? = null) : RequestKey

fun Navigator.navigateToTodo() = navigate(TodoNavKey())
