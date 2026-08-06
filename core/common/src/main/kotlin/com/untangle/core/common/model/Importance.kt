package com.untangle.core.common.model

import androidx.annotation.StringRes
import com.untangle.core.common.R

enum class Importance(@StringRes val labelRes: Int) {
    HIGH(R.string.common_importance_high),
    MEDIUM(R.string.common_importance_medium),
    LOW(R.string.common_importance_low),
}
