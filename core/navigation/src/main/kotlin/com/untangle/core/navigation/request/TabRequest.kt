package com.untangle.core.navigation.request

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import java.util.UUID

/** 받는 쪽은 [id]로 같은 요청의 중복 처리를 거른다 — 진입마다 [newRequestId]로 새로 만든다. */
interface TabRequest {
    val id: String
}

/** 요청을 싣는 키. [Navigator]는 [request]가 있는지만 보고 내용은 읽지 않는다. */
interface RequestKey : NavKey {
    val request: TabRequest?
}

fun newRequestId(): String = UUID.randomUUID().toString()
