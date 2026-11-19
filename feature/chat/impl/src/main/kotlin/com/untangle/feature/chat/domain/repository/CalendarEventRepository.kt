package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.DeviceEvent
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues

/** 연결한 캘린더의 기기 일정을 읽고 쓴다. 실패는 `EventApplyException`이고, 권한 없음은 `SecurityException`이다. */
internal interface CalendarEventRepository {

    /** 연결한 캘린더가 없으면 null이다. */
    suspend fun isLinkedCalendarWritable(): Boolean?

    /** 쓰기 직전에 기기의 지금 값을 다시 읽는다. 사본 표가 아니다. */
    suspend fun lookupEvent(ref: EventRef): DeviceEvent

    /** [changes]에서 null이 아닌 항목만 쓴다. 쓴 회차를 돌려준다. */
    suspend fun updateEvent(event: DeviceEvent, changes: EventValues): EventRef

    suspend fun deleteEvent(event: DeviceEvent)
}
