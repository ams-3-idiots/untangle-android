package com.untangle.feature.todo.domain.model

import androidx.annotation.StringRes
import com.untangle.feature.todo.R

internal enum class Importance(@StringRes val labelRes: Int) {
    HIGH(R.string.todo_importance_high),
    MEDIUM(R.string.todo_importance_medium),
    LOW(R.string.todo_importance_low),
}
