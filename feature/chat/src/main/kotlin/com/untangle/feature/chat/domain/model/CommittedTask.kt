package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * The domain input for one committed ([담기]) card — **사용자 편집분**(title/memo/importance/estimate,
 * `CardDraft`) + **서버 메타데이터**(due/reminder/excerpt — 편집 대상이 아니라 카드 원본에서 그대로
 * 실린다)의 합. 프레젠테이션 `SuggestionCard`(UI id·순서·체크 상태)는 repository로 건너가지 않는다.
 */
internal data class CommittedTask(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
    val dueDate: String?,
    val dueTime: String?,
    val reminderMinutesBefore: Int?,
    /** AI가 지목한 항목별 원문 발췌 — 담기 시 `rawInput`보다 우선, null이면 repository가 rawInput 폴백. */
    val sourceExcerpt: String?,
)
