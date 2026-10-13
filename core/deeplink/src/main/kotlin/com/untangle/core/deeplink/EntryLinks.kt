package com.untangle.core.deeplink

import android.net.Uri
import androidx.navigation3.runtime.NavKey

enum class EntrySource(val value: String) { WIDGET("widget"), NOTIFICATION("notification") }

/** 출처는 링크 문자열도 탭 키도 모른다. `today`·`add` 는 `WIDGET` 만 받는다(그 밖은 IllegalArgumentException). */
interface PlanLinks {
    fun today(source: EntrySource, remainingCount: Int? = null): Uri

    fun add(source: EntrySource, remainingCount: Int? = null): Uri

    fun task(
        taskId: String,
        source: EntrySource,
        isSample: Boolean = false,
        remainingCount: Int? = null,
        reservationId: String? = null,
    ): Uri
}

/** app 은 Hilt `Set<EntryLinkHandler>` 로 모아 쓴다. */
interface EntryLinkHandler {
    /** 맞추는 패턴 전부. 다른 핸들러와 scheme·host 가 겹치면 같은 링크가 어느 탭으로 갈지 정해지지 않는다. */
    val patterns: List<String>

    /** 맞으면 부를 때마다 새 요청 id 를 만든다. */
    fun match(uri: Uri): NavKey?
}
