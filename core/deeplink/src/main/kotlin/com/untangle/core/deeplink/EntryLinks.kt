package com.untangle.core.deeplink

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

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

/** 출처는 링크 문자열도 탭 키도 모른다. */
interface PlanLinks {
    fun today(source: Source.Widget): Uri

    fun add(source: Source.Widget): Uri

    fun task(taskId: String, isSample: Boolean, source: Source): Uri
}

/** app 은 Hilt `Set<EntryLinkHandler>` 로 모아 쓴다. */
interface EntryLinkHandler {
    /** 맞추는 패턴 전부. 다른 핸들러와 scheme·host 가 겹치면 같은 링크가 어느 탭으로 갈지 정해지지 않는다. */
    val patterns: List<String>

    /** 맞으면 부를 때마다 새 요청 id 를 만든다. */
    fun match(uri: Uri): NavKey?
}
