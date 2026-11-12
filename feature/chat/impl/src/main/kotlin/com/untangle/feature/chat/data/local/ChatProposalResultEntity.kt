package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

// 값은 wire 그대로다.
@Entity(tableName = "chat_proposal_results")
internal data class ChatProposalResultEntity(
    @PrimaryKey @ColumnInfo(name = "proposal_id") val proposalId: String,
    // 그 카드를 받은 서버 세션 — 다른 세션의 요청에는 싣지 않는다.
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "decision") val decision: String,
    @ColumnInfo(name = "apply_status") val applyStatus: String?,
    @ColumnInfo(name = "applied_item_id") val appliedItemId: String?,
    @ColumnInfo(name = "apply_error_code") val applyErrorCode: String?,
    @ColumnInfo(name = "applied_event_id") val appliedEventId: Long? = null,
    @ColumnInfo(name = "applied_original_start") val appliedOriginalStart: Long? = null,
)
