package com.untangle.feature.widget.domain.model

import java.time.Instant

/** 위젯이 그리는 할 일 하나. 하위 작업은 위젯에 실리지 않으므로 이 타입에 자식이 없다. */
internal data class WidgetTask(
    val id: String,
    val title: String,
    /** 사용자가 정한 알림 시각. 마감 축(`due_date`·`due_time`)은 위젯에 쓰지 않는다. */
    val remindAt: Instant?,
)

