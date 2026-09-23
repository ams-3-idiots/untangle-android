package com.untangle.core.datastore.user

/**
 * 홈 카드 뷰에서 사용자가 바꾼 지금·다음과 뷰 모드. 저장된 그대로의 값이며 유효성 판정은 읽는
 * 쪽(피처)이 한다 — 여기서 걸러내면 이 모듈이 행동 큐를 알아야 한다.
 *
 * [queueDay]가 논리적 오늘과 다르면 나머지 다섯은 전부 뜻이 없다.
 */
data class StoredHomeCardState(
    val nowTaskId: String?,
    val nextTaskId: String?,
    val nextOrigin: String?,
    val queueDay: String?,
    val viewMode: String?,
    /** 행동 id → 그날 뒤로 보낸 횟수. 직렬화 형식은 읽고 쓰는 피처가 정한다 — 여기서는 문자열이다. */
    val sentBackCounts: String?,
)
