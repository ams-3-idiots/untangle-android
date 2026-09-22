package com.untangle.feature.widget.domain.model

import java.time.Instant

/**
 * 위젯 한 번의 읽기. [rows] 는 그릴 수 있는 줄 수에 잘리지만 [remainingCount] 는 오늘 남은 행의
 * **전체** 개수다 — 헤더 숫자는 위젯 크기와 무관하게 이 값이다.
 */
internal data class WidgetTasks(
    val rows: List<WidgetTask>,
    val remainingCount: Int,
)

/** 위젯이 그리는 할 일 하나. 하위 작업은 위젯에 실리지 않으므로 이 타입에 자식이 없다. */
internal data class WidgetTask(
    val id: String,
    val title: String,
    /** 사용자가 정한 알림 시각. 마감 축(`due_date`·`due_time`)은 위젯에 쓰지 않는다. */
    val remindAt: Instant?,
)

