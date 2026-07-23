package com.untangle.core.common.model

/**
 * 할 일의 생명주기 상태 — todo·chat이 공유하는 도메인 enum. DB `tasks.status` 소문자 문자열
 * (`"active"`/`"done"`/`"archived"`)과의 변환(ACL)은 각 피처 `data/mapper`가 소유한다 —
 * 이 타입은 저장 표현을 모른다.
 *
 * - [ACTIVE]   진행 중(홈 리스트 노출).
 * - [DONE]     완료(체크됨).
 * - [ARCHIVED] 보관함으로 이동(홈 미노출, 복원 가능).
 */
enum class TaskStatus {
    ACTIVE,
    DONE,
    ARCHIVED,
}
