package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import java.util.UUID

/** 하단 바 탭 키. [Navigator]는 클래스로 같은 목적지를 찾고, 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
sealed interface TabRoute : NavKey {
    val request: TabRequest?
}

/** 받는 쪽은 [id]로 같은 요청의 중복 처리를 거른다 — 진입마다 [newRequestId]로 새로 만든다. */
@Serializable
sealed interface TabRequest {
    val id: String
}

/** 외부 진입의 출처 — 진입 이벤트에 싣는 값이다. 요청의 origin이 null이면 진입 이벤트를 기록하지 않는다. */
@Serializable
sealed interface EntryOrigin {
    @Serializable
    data class Widget(val remainingCount: Int?) : EntryOrigin

    @Serializable
    data class Reminder(val reservationId: String?) : EntryOrigin
}

/** [origin]·[OpenTask.isSample]의 기본값은 이 필드가 없던 빌드가 저장한 백스택을 복원하기 위한 것이다. */
@Serializable
sealed interface PlanRequest : TabRequest {
    val origin: EntryOrigin?

    @Serializable
    data class ShowToday(
        override val id: String,
        override val origin: EntryOrigin? = null,
    ) : PlanRequest

    @Serializable
    data class AddToday(
        override val id: String,
        override val origin: EntryOrigin? = null,
    ) : PlanRequest

    @Serializable
    data class OpenTask(
        val taskId: String,
        override val id: String,
        val isSample: Boolean = false,
        override val origin: EntryOrigin? = null,
    ) : PlanRequest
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
