package com.untangle.core.common.model

/**
 * 할 일의 생명주기 상태. **피처 공유 도메인 타입**이다(#110).
 *
 * todo·chat이 각자 `domain/`에 중복 정의하던 `TaskStatus`를 폐기하고 core:common의 단일 타입으로
 * 합쳤다. 두 피처가 이 enum을 그대로 import한다.
 *
 * ### 영속화 코드 매핑(#108)
 * DB의 `tasks.status`는 소문자 문자열(`"active"`/`"done"`/`"archived"`)로 저장된다. enum ↔ 문자열
 * 변환은 각 피처 `data/mapper`의 ACL(`TaskStatus.toCode`/`String.toTaskStatus`)이 소유한다 —
 * 이 타입 자체는 저장 표현을 모른다.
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
