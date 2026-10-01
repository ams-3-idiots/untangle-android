package com.untangle.feature.widget.domain.model

import java.time.Instant

/** todo 리팩터가 위젯의 저장 wire 값을 바꾸지 않도록 이 모듈이 값을 직접 소유한다. */
internal const val STATUS_ACTIVE = "active"
internal const val STATUS_DONE = "done"

/** 위젯이 그리는 할 일 하나. 하위 작업은 위젯에 실리지 않으므로 이 타입에 자식이 없다. */
internal data class WidgetTask(
    val id: String,
    val title: String,
    /** 사용자가 정한 알림 시각. 마감 축(`due_date`·`due_time`)은 위젯에 쓰지 않는다. */
    val remindAt: Instant?,
    /**
     * 이 행이 배정된 논리 날짜. 위젯은 논리적 오늘에 배정된 행만 읽으므로 화면을 만든 날짜와 같다.
     * 행 URI에 실어, 앱이 열릴 때 날짜가 바뀌었으면 상세 시트 대신 홈으로 정규화한다.
     */
    val plannedFor: String,
    val isSample: Boolean = false,
)

/** 바깥 null은 전이 없음, 안쪽 null은 전이됐지만 예상 시간이 없음을 구분한다. */
internal data class WidgetCompletion(val sizeAtCreation: Int?, val isSample: Boolean)
