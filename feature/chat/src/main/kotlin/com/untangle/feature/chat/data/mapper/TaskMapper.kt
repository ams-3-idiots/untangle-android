package com.untangle.feature.chat.data.mapper

import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.TaskStatus

/*
 * 명시적 `when`(never `.name`/`.ordinal`) — enum 추가·재배열이 조용한 오매핑 대신 컴파일 에러가 되게.
 * DIVERGENCE: null importance 폴백이 chat=MEDIUM / todo=LOW. TaskMapperTest가 현 동작을 고정한다.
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
