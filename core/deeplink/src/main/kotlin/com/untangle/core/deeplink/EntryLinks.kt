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

    /** [kind]는 위젯이 정한 계측 값을 그대로 나른다. 기본값은 종류가 실리기 전에 그려진 오늘 위젯의 링크·백스택을 위한 것이다. */
    @Serializable
    data class Widget(val remainingCount: Int?, val kind: String = "today") : Source {
        override val value get() = "widget"
    }

    @Serializable
    data class Reminder(val reservationId: String?) : Source {
        override val value get() = "notification"
    }

    /** [campaignType]·[notificationId]는 서버가 data 메시지에 실은 값을 그대로 나른다. */
    @Serializable
    data class Push(val campaignType: String, val notificationId: String) : Source {
        override val value get() = "push"
    }
}
