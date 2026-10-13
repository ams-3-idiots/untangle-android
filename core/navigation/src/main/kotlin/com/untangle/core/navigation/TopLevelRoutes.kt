package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import java.util.UUID

/** 하단 바 탭 키. [Navigator]는 클래스로 같은 목적지를 찾고, 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
sealed interface TabRoute : NavKey {
    val request: TabRequest?
}

/** [id]에 기본값을 두지 않는다 — 기본값 필드는 savedstate에 저장되지 않아 복원 때 id가 새로 만들어진다. */
@Serializable
sealed interface TabRequest {
    val id: String
}

@Serializable
sealed interface PlanRequest : TabRequest {
    @Serializable
    data class ShowToday(override val id: String) : PlanRequest

    @Serializable
    data class AddToday(override val id: String) : PlanRequest

    @Serializable
    data class OpenTask(val taskId: String, override val id: String) : PlanRequest
}

fun newRequestId(): String = UUID.randomUUID().toString()

@Serializable
data object TodoRoute : TabRoute {
    override val request: TabRequest? get() = null
}

@Serializable
data class PlanRoute(override val request: PlanRequest? = null) : TabRoute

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

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey

/** [taskId]는 시간을 잴 할 일의 `tasks.id` — 할 일 없이 여는 경로는 이번 범위에 없다. */
@Serializable
data class TimerRoute(
    val taskId: String,
) : NavKey
