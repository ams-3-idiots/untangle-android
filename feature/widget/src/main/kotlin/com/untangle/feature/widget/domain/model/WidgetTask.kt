package com.untangle.feature.widget.domain.model

import java.time.LocalTime

/** todo 리팩터가 위젯의 저장 wire 값을 바꾸지 않도록 이 모듈이 값을 직접 소유한다. */
internal const val STATUS_ACTIVE = "active"
internal const val STATUS_DONE = "done"

/** 위젯이 그리는 할 일 하나. 하위 작업은 위젯에 실리지 않으므로 이 타입에 자식이 없다. */
internal data class WidgetTask(
    val id: String,
    val title: String,
    /** 오늘 위의 시작 시각(`planned_time`). 알림 시각·마감 축(`due_date`·`due_time`)은 위젯에 쓰지 않는다. */
    val startTime: LocalTime?,
    val isSample: Boolean = false,
    /** 계획 탭 타임라인 블록의 길이 — 캘린더 하루 위젯이 끝 시각을 잴 때만 쓴다. */
    val blockMinutes: Int = DEFAULT_BLOCK_MINUTES,
)

/** 바깥 null은 전이 없음, 안쪽 null은 전이됐지만 예상 시간이 없음을 구분한다. */
internal data class WidgetCompletion(val sizeAtCreation: Int?, val isSample: Boolean)
