package com.untangle.feature.chat.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

/**
 * 백스택 목적지가 아니라 **오버레이 키** — app 라우터가 가로채 자기 ModalBottomSheet로 연다.
 * [itemId]는 쪼개기 컨텍스트 대상 id(없으면 일반 진입).
 * [splitIntro]가 true면 쪼갤 대상 없이 설명용 할 일의 쪼개기 인사로 연다([itemId]와 함께 쓰지 않는다).
 * [source]는 계측 값일 뿐 챗 동작을 정하지 않는다(진입 방식은 [itemId]·[splitIntro]가 정한다).
 */
@Serializable
data class ChatRoute(
    val itemId: String? = null,
    val source: String = "unknown",
    val splitIntro: Boolean = false,
) : NavKey

fun Navigator.navigateToChat(itemId: String? = null, source: String = "unknown", splitIntro: Boolean = false) =
    navigate(ChatRoute(itemId = itemId, source = source, splitIntro = splitIntro))
