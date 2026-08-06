package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.model.TaskStatus

/**
 * 이 슬라이스가 내보내는 이벤트 택소노미의 단일 출처 (#191). 이름·파라미터 키·wire 값이 한 곳에만
 * 있어야 하는 이유는 이것이 **BigQuery 컬럼 계약**이기 때문이다 — 호출부마다 리터럴을 적으면 한쪽만
 * 바뀌었을 때 컴파일도 테스트도 통과하고 데이터에서만 두 갈래로 갈린다.
 *
 * todo는 offline-only(#92)라 할 일에 관한 사실은 서버에 없다. 특히 상태 이력이 없어(`updated_at`
 * 하나뿐, 전이가 덮어쓴다) "며칠 미루다 끝냈다"는 여기서 내보낸 전이 이벤트로만 남는다.
 */

private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"
private const val EVENT_TASK_LIST_VIEWED = "task_list_viewed"
private const val EVENT_TASK_DETAIL_VIEWED = "task_detail_viewed"

private const val PARAM_TASK_ID = "task_id"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_FROM = "from"
private const val PARAM_TO = "to"
private const val PARAM_IS_SPLIT = "is_split"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_COMPLETED_SUBTASKS = "completed_subtasks"
private const val PARAM_RESET_DATE = "reset_date"
private const val PARAM_VISIBLE_COUNT = "visible_count"
private const val PARAM_ACTIVE_COUNT = "active_count"
private const val PARAM_SUBTASK_VISIBLE_COUNT = "subtask_visible_count"

/** 이 모듈이 만드는 최상위 할 일 — 추가 시트에서 사용자가 직접 적은 것. */
private const val SOURCE_MANUAL = "manual"

/** 이 모듈이 만드는 자식 행 — 상세 시트의 "하위 작업 추가하기". */
private const val SOURCE_SUBTASK = "subtask"

/**
 * todo가 만드는 할 일은 온보딩 구간에 속하지 않는다 — 강제 온보딩은 챗이 소유하고, 홈·상세 시트는
 * 그 구간이 끝난 뒤에만 닿는다. 상수라도 싣는 이유는 활성화 분자가 `onboarding = false`로 걸러지기
 * 때문: 컬럼이 비면 그 필터가 이 이벤트들을 통째로 떨어뜨린다.
 */
private const val TODO_ONBOARDING = false

/**
 * 생성 1건. [parentId]로 [SOURCE_MANUAL]/[SOURCE_SUBTASK]를 가른다 — 이 모듈의 두 생성 경로
 * (추가 시트 / 하위 작업 추가)가 같은 write seam으로 모이고, 둘을 나누는 사실이 `parentId`뿐이다.
 *
 * 제목은 [titleLength]로만 나간다(원문 금지 — 프라이버시 + GA4 100자 제한).
 */
internal fun AnalyticsHelper.logTaskCreated(
    taskId: String,
    parentId: String?,
    sizeAtCreation: Int?,
    titleLength: Int,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_ONBOARDING to TODO_ONBOARDING,
        PARAM_SOURCE to if (parentId == null) SOURCE_MANUAL else SOURCE_SUBTASK,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_PARENT_ID to parentId,
    ),
)

/**
 * 상태 전이 1건. 파라미터는 **언제나 이벤트 주체 그 행**을 설명한다 — 하위 행이면 자기 자식 수
 * (0)이지 부모의 수가 아니다. 같은 컬럼이 행 종류마다 다른 뜻을 가지면 나중에 반드시 잘못 읽히고,
 * 부모의 맥락은 [parentId] 조인으로 언제든 붙일 수 있다.
 *
 * @param sizeAtCreation `tasks.estimated_minutes` 원본 — 하위 완료에 따라 줄어드는 "남은 시간"
 *   (#189, 렌더 시 파생)이 아니다. 진행에 따라 변하는 값을 크기로 쓰면 "작은 할 일이 완료된다"는
 *   역인과가 데이터에 박힌다.
 * @param subtaskCount `null` = **모른다**(0 아님). 하위를 붙이지 않는 스트림에서 온 행(보관함)에
 *   0을 적으면 "쪼개지 않은 할 일"이라는 거짓이 남는다. `is_split`도 이 값에서만 파생돼 둘이
 *   어긋날 수 없다.
 * @param resetDate 하루 리셋(새벽 4시 경계 넘긴 지난 할 일 일괄 보관)으로 인한 전이일 때의 논리
 *   날짜. 사용자가 직접 보관한 것과 미뤄져서 보관된 것을 가르는 유일한 표식이다.
 */
internal fun AnalyticsHelper.logTaskStatusChanged(
    taskId: String,
    parentId: String?,
    from: TaskStatus,
    to: TaskStatus,
    sizeAtCreation: Int?,
    subtaskCount: Int?,
    completedSubtasks: Int?,
    resetDate: String? = null,
) = logEvent(
    type = EVENT_TASK_STATUS_CHANGED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_PARENT_ID to parentId,
        PARAM_FROM to from.toAnalyticsValue(),
        PARAM_TO to to.toAnalyticsValue(),
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to subtaskCount?.let { it > 0 },
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_COMPLETED_SUBTASKS to completedSubtasks,
        PARAM_RESET_DATE to resetDate,
    ),
)

/**
 * 홈 목록 노출 1회. 셋 다 **로딩이 끝난 첫 상태**의 값이다 — 진입 즉시 찍으면 0이 기록되고
 * "목록을 봤는데 아무것도 안 했다"(가설 H)가 조용히 오염된다.
 */
internal fun AnalyticsHelper.logTaskListViewed(
    visibleCount: Int,
    activeCount: Int,
    subtaskVisibleCount: Int,
) = logEvent(
    type = EVENT_TASK_LIST_VIEWED,
    params = mapOf(
        PARAM_VISIBLE_COUNT to visibleCount,
        PARAM_ACTIVE_COUNT to activeCount,
        PARAM_SUBTASK_VISIBLE_COUNT to subtaskVisibleCount,
    ),
)

/** 상세 시트 진입. [isSplit] `null` = 대상을 홈 스냅샷에서 찾지 못함(모름). */
internal fun AnalyticsHelper.logTaskDetailViewed(taskId: String, isSplit: Boolean?) = logEvent(
    type = EVENT_TASK_DETAIL_VIEWED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SPLIT to isSplit,
    ),
)

/**
 * wire 값 — `data/mapper`의 `toCode()`(DB 컬럼 코드)와 값이 같지만 **일부러 따로 쓴다**: 저장 코드를
 * 바꾸는 리팩터가 택소노미를 조용히 재정의하면 안 된다. 두 `when`은 서로 독립이다.
 */
private fun TaskStatus.toAnalyticsValue(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}
