package com.untangle.feature.chat.domain.model

import androidx.annotation.StringRes
import com.untangle.feature.chat.R

internal enum class Importance(@StringRes val labelRes: Int) {
    HIGH(R.string.chat_importance_high),
    MEDIUM(R.string.chat_importance_medium),
    LOW(R.string.chat_importance_low),
}
