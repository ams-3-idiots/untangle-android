package com.untangle.feature.chat.data.mapper

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus

/*
 * chat 슬라이스의 도메인 ↔ `tasks` 컬럼 ACL 매퍼 — `TaskEntity`가 `data/repository/`를 넘어 새지
 * 않게 하는 경계면. 모든 매핑은 **명시적 `when`**(never `.name`/`.ordinal`/index) — enum 추가·재배열이
 * 조용한 오매핑 대신 컴파일 에러가 되게. 코드 규칙이 todo와 같아도 매퍼는 슬라이스별 소유(강한
 * 디커플링). null 폴백 divergence(chat fromCode→MEDIUM / todo→LOW)는 TaskMapperTest가 현 동작 고정.
 */

internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

internal fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

internal fun Int?.fromCode(): Importance = when (this) {
    1 -> Importance.HIGH
    3 -> Importance.LOW
    else -> Importance.MEDIUM // 2 or null (미지정)
}
