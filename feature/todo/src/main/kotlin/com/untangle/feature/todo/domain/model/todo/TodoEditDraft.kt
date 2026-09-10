package com.untangle.feature.todo.domain.model.todo

import java.time.LocalTime

/**
 * 수정 시트가 그리는 편집 중 값 — 커밋은 ✓뿐이라 Room은 이 초안을 모른다.
 *
 * 프로세스 데스에서 폐기한다([androidx.lifecycle.SavedStateHandle]에 싣지 않는다): 시트도 함께
 * 사라지므로 재개 의미론은 "저장된 값에서 다시 연다"다.
 *
 * @param memo `null` 없이 빈 문자열로 정규화한다 — 입력 필드의 값이라 null과 ""을 가를 뜻이 없다.
 * @param remindAt `null`이 알림 꺼짐이다. 날짜를 붙여 인스턴트로 바꾸는 일은 저장 경로 소관이다.
 */
internal data class TodoEditDraft(
    val id: String,
    val title: String,
    val memo: String,
    val estimatedMinutes: Int?,
    val remindAt: LocalTime?,
    val isDone: Boolean,
    val subtasks: List<SubtaskDraft>,
)

/**
 * @param localKey 목록 안에서만 쓰는 안정 키 — 저장 전 행에는 id가 없어 [remoteId]로는 못 센다.
 * @param remoteId `null`이면 아직 저장되지 않은 신규 행.
 */
internal data class SubtaskDraft(
    val localKey: String,
    val remoteId: String?,
    val title: String,
    val isDone: Boolean,
)

internal fun Todo.toEditDraft(): TodoEditDraft = TodoEditDraft(
    id = id,
    title = title,
    memo = memo.orEmpty(),
    estimatedMinutes = estimatedMinutes,
    remindAt = remindAt?.toReminderTime(),
    isDone = status == TaskStatus.DONE,
    subtasks = subtasks.map {
        SubtaskDraft(localKey = it.id, remoteId = it.id, title = it.title, isDone = it.isDone)
    },
)
