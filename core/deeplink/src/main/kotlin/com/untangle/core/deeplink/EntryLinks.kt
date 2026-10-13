package com.untangle.core.deeplink

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

interface EntryLinkHandler {
    val patterns: List<String>

    fun match(uri: Uri): NavKey?
}

/** 출처는 링크 문자열도 탭 키도 모른다. */
interface PlanLinks {
    fun today(source: Source.Widget): Uri

    fun add(source: Source.Widget): Uri

    fun task(taskId: String, isSample: Boolean, source: Source): Uri
}

@Serializable
sealed interface Source {
    /** 링크에 싣는 출처 이름. */
    val value: String

    @Serializable
    data class Widget(val remainingCount: Int?) : Source {
        override val value get() = "widget"
    }

    @Serializable
    data class Reminder(val reservationId: String?) : Source {
        override val value get() = "notification"
    }
}
