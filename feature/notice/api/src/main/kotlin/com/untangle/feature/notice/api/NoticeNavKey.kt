package com.untangle.feature.notice.api

import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

/** 요청이 달라도 같은 목적지다 — `Navigator`가 같은 키로 보아 스택의 소식 목록을 하나로 유지하고, entry 는 contentKey 를 클래스 이름에 고정한다. */
@Serializable
class NoticeNavKey(override val request: NoticeRequest? = null) : RequestKey {
    override fun equals(other: Any?): Boolean = other is NoticeNavKey
    override fun hashCode(): Int = NoticeNavKey::class.hashCode()
}

fun Navigator.navigateToNotice() = navigate(NoticeNavKey())
