package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * The domain input for one card the user commits ([담기]) to the todo list [#84].
 *
 * 두 출처가 합쳐진 값이다 (#157): **사용자 편집분**(title + memo/importance/estimate — §0.4 수정,
 * `CardDraft`)과 **서버 메타데이터**([dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt] — AI가
 * 채워 보낸 값이라 편집 대상이 아니고 카드 원본에서 그대로 실린다). `ChatViewModel.onCommit`이 체크된
 * 카드마다 둘을 조합해 만든 뒤 [ChatRepository.commit]에 넘기므로, 프레젠테이션 `SuggestionCard`(전이적
 * UI id·순서·체크 상태)는 여전히 repository로 건너가지 않는다.
 *
 * 마감 축(due/reminder)은 **저장만** 하고 화면에는 아직 노출하지 않는다(#157 D1 — #141의 백로그 결정
 * 유지). Feature-local, `internal`.
 */
internal data class CommittedTask(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
    val dueDate: String?,
    val dueTime: String?,
    val reminderMinutesBefore: Int?,
    /**
     * AI가 지목한 항목별 원문 발췌. 담기 시 사용자 입력 원본(`rawInput`)보다 **우선**한다
     * (#157 D2) — null이면 repository가 rawInput으로 폴백한다.
     */
    val sourceExcerpt: String?,
)
