package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * One AI-proposed task, the domain-level result of an AI co-planning call [#120]. This is the ACL
 * output the `data/remote/` layer produces from the server's `TaskDraft` DTO — the raw DTO (all
 * fields nullable, `@Serializable`) never crosses into `domain/`/`presentation/`.
 *
 * **서버가 채운 필드는 전부 받는다** (#157). 예전에는 화면이 쓰는 4개(title/memo/importance/estimate)만
 * lift하고 [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 매퍼에서 버렸는데, 저장 컬럼은
 * #95에 이미 있어 **AI가 준 값이 DB에 닿지도 못하고 사라졌다**. 이제 8필드 전부가 도메인을 통과해 담기
 * 경로에서 `tasks` 행에 기록된다.
 *
 * **UI에 노출되는 것은 여전히 estimate/memo/importance뿐이다** — 마감 축(due/reminder)은 백로그로 둔
 * #141 결정을 유지한 채(D1 저장만) 값 유실만 막는 것이 이 확장의 범위다. 그래서 이 네 필드는 카드
 * 편집(`CardDraft`) 대상이 아니라 **서버 메타데이터**로 카드 원본에 실려 담기까지 그대로 전달된다.
 *
 * [importance]는 공유 core:common [Importance]; the DTO's integer code `1|2|3` maps
 * `1→HIGH, 2→MEDIUM, 3→LOW`, and a missing/`null` code falls back to [Importance.LOW] (the AI-default,
 * #108). Feature-local, `internal`.
 *
 * @param dueDate 마감일 `'YYYY-MM-DD'`(로컬 벽시계) — 배정일(`planned_for`)과 **다른 축**.
 * @param dueTime 마감 시각 `'HH:MM'` — [dueDate]가 있을 때만 의미가 있다.
 * @param reminderMinutesBefore 마감 n분 전 알림.
 * @param sourceExcerpt AI가 지목한 **항목별 원문 발췌**. 담기 시 사용자 입력 원본(rawInput)보다 우선한다
 *   (#157 D2 — 항목마다 더 정밀하고, 서버가 안 주면 기존 rawInput 폴백이라 회귀가 없다).
 */
internal data class Task(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
    val dueDate: String?,
    val dueTime: String?,
    val reminderMinutesBefore: Int?,
    val sourceExcerpt: String?,
)
