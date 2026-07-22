package com.untangle.feature.todo.domain.model.revisit

import java.time.LocalDate

/**
 * Revisit 화면이 "지난 활동일"을 돌아보게 해주는 스냅샷 (#141).
 *
 * 순수 도메인 값 객체 — Room/직렬화 애노테이션 없음. `data/` 레이어가 그 날짜에 배정된
 * (`planned_for`) `TaskEntity` 행들을 `data/mapper/TaskMapper.kt`의 ACL로 [Entry]에 매핑해
 * 조립한다(Entity는 `data/` 밖으로 새지 않는다).
 *
 * "지난 활동일"은 오늘이 아니라 **오늘 이전의 마지막 활동일**이다: 3일을 쉬었다면 3일 전 기록을
 * 보여준다(직전 달력일이 아님). 그 날짜 선정은 DAO(`lastRecordDay`)가 소유한다.
 *
 * @param day 이 기록이 속한 논리적 날짜(새벽 4시 경계 기준 — core:common `logicalToday`).
 * @param entries 그 날 배정됐던 할 일 전체. **상한을 적용하지 않는다** — 화면에 몇 개까지
 *   보여줄지(현행 3개)는 표시 정책이라 presentation 소관이다. 순서는 DAO가 준 순서(중요도→실행
 *   순서)를 그대로 보존한다.
 */
internal data class RevisitRecord(
    val day: LocalDate,
    val entries: List<Entry>,
) {
    /**
     * 지난 날의 할 일 한 줄. Revisit은 회고 화면이라 제목·완료 여부만 있으면 되고, 카드가 쓰는
     * 중요도/예상 시간/하위작업 같은 필드는 일부러 들지 않는다(홈의 [com.untangle.feature.todo.domain.model.todo.Todo]와 별개 모델인 이유).
     *
     * @param id 원본 행의 UUID — 후속(예: 그 항목만 오늘로 되살리기)에서 행을 지목하기 위한 식별자.
     * @param title 사용자에게 보이는 할 일 텍스트.
     * @param isDone 그 날 완료했는지(status = 'done').
     */
    internal data class Entry(val id: String, val title: String, val isDone: Boolean)

    /** 그 날 배정됐던 할 일 수. */
    val total: Int get() = entries.size

    /** 그 중 완료한 수 — "N개 중 M개 완료" 요약용. */
    val completed: Int get() = entries.count { it.isDone }

    /** 첫 미완료 항목의 제목(제안 문구 템플릿용). 전부 완료면 null. */
    val firstUnfinishedTitle: String? get() = entries.firstOrNull { !it.isDone }?.title
}
