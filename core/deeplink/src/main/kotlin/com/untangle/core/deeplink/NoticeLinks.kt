package com.untangle.core.deeplink

import android.net.Uri

/** 출처는 링크 문자열도 탭 키도 모른다. */
interface NoticeLinks {
    fun list(source: Source.Push): Uri
}
