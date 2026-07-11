package com.untangle.feature.chat.data.mapper

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus

/*
 * chat 슬라이스의 도메인 ↔ `tasks` 컬럼 ACL 매퍼 (#108에서 [ChatRepositoryImpl]에서 추출).
 *
 * Entity↔domain 매핑을 `data/` 안에 가둬 `TaskEntity`가 `data/repository/`를 넘어 새지 않게 하는
 * 경계면. 모든 매핑은 **명시적 `when`**(never `.name`/`.ordinal`/index)이라 [Importance]/[TaskStatus]
 * 를 추가·재배열하면 조용한 오매핑 대신 컴파일 에러가 난다. #110로 [Importance]/[TaskStatus]는
 * core:common 공유 타입이 됐지만, 컬럼 코드 매핑(과 chat의 null→MEDIUM 폴백)은 여전히 피처 소유다
 * (feature:todo와 코드 규칙은 같아도 각 슬라이스가 자기 매퍼를 소유 — 강한 디커플링, #92 선례).
 */

/** Domain→column: the canonical lowercase status string (#95) — explicit `when`, never `.name`. */
internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/** Domain→column: the integer importance code 1|2|3 (#95) — explicit `when`, never `.ordinal`. */
internal fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

/** Column→domain: importance code 1|2|3 (null = 미지정 → MEDIUM) — explicit `when`, never index. */
internal fun Int?.fromCode(): Importance = when (this) {
    1 -> Importance.HIGH
    3 -> Importance.LOW
    else -> Importance.MEDIUM // 2 or null (미지정)
}
