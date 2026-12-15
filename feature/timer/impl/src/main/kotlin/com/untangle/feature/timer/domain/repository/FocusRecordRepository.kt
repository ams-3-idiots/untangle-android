package com.untangle.feature.timer.domain.repository

import com.untangle.feature.timer.domain.model.FocusRecord

internal interface FocusRecordRepository {

    /** 구간 행과 누적 갱신은 한 트랜잭션이다 — 한쪽만 쓰이면 화면이 보는 누적과 이력이 갈린다. */
    suspend fun save(record: FocusRecord)
}
