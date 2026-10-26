package com.untangle.feature.chat.data.mapper

import com.untangle.feature.chat.domain.model.TaskStatus

// todo 이런거 주석 삭제하라고!!!
//
//  명시적 `when`(never `.name`/`.ordinal`) — enum 추가·재배열이 조용한 오매핑 대신 컴파일 에러가 되게.
internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}
