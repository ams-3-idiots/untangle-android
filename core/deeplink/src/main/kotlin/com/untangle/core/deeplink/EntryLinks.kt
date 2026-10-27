package com.untangle.core.deeplink

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

interface EntryLinkHandler {
    val patterns: List<String>

    fun match(uri: Uri): NavKey?
}

@Serializable
sealed interface Source {
    /** 링크에 싣는 출처 이름. */
    val value: String

    @Serializable
    data class Widget(val remainingCount: Int?, val kind: WidgetKind = WidgetKind.Today) : Source {
        override val value get() = "widget"
    }

    @Serializable
    data class Reminder(val reservationId: String?) : Source {
        override val value get() = "notification"
    }
}
