package com.untangle.core.deeplink

import android.net.Uri

/** 출처는 링크 문자열도 탭 키도 모른다. */
interface PlanLinks {
    fun today(source: Source.Widget): Uri

    fun add(source: Source.Widget): Uri

    fun task(taskId: String, isSample: Boolean, source: Source): Uri
}
