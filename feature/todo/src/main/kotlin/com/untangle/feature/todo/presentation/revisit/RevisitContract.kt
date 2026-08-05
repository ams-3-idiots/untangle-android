package com.untangle.feature.todo.presentation.revisit

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord

private const val MAX_DISPLAY_ENTRIES = 3

internal interface RevisitContract {

    /** @param record [Phase.Show]일 때만 non-null. */
    data class State(
        val phase: Phase = Phase.Deciding,
        val userName: String? = null,
        val record: RevisitRecord? = null,
    ) : BaseContract.State {

        /**
         * [Deciding]은 "아직 모른다"이지 "안 보여준다"가 아니다 — 이 구분이 있어야 호스트가 판정
         * 중에 불투명 배경만 덮어 홈이 잠깐 비치는 깜빡임을 막을 수 있다.
         */
        enum class Phase { Deciding, Skip, Show }

        /** `sortedBy`는 안정 정렬이라 같은 완료 상태끼리는 DAO 순서가 보존된다. */
        val displayEntries: List<RevisitRecord.Entry>
            get() = record?.entries.orEmpty()
                .sortedBy { it.isDone }
                .take(MAX_DISPLAY_ENTRIES)

        val overflowCount: Int get() = (record?.total ?: 0) - displayEntries.size

        // TODO(카피 검토): headline/caption/suggestion/greeting은 개발 초안 —
        //  docs/design/designer-token-mapping-confirmation.md에 확인 항목 등재(확정 시 교체).
        //  "어제"는 실제로는 마지막 활동일.
        val headline: String
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total -> "${r.total}개 다 끝냈어요!"
                    r.completed == 0 -> "어제는 ${r.total}개를 적어두셨어요"
                    else -> "${r.total}개 중 ${r.completed}개를 끝냈어요!"
                }
            }.orEmpty()

        val caption: String
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total -> "완벽한 하루였어요"
                    r.completed == 0 -> "오늘 다시 시작하면 돼요"
                    else -> "꾸준히 잘하고 있어요"
                }
            }.orEmpty()

        val suggestion: String
            get() = record?.firstUnfinishedTitle
                ?.let { "어제 남은 '${it}'부터 가볍게 시작해볼까요? 잘게 쪼개면 훨씬 쉬워요." }
                ?: "어제처럼 오늘도 가볍게 시작해볼까요?"

        /** 템플릿에 중괄호가 필요하다 — 한글은 Kotlin 식별자 문자라 `$it님`은 `it님`으로 읽힌다. */
        val greeting: String
            get() = userName?.takeIf { it.isNotBlank() }
                ?.let { "다시 만나서 반가워요,\n${it}님" }
                ?: "다시 만나서 반가워요"
    }

    /** 출구는 CTA 하나뿐 — 전체화면 강제라 뒤로가기·스킵이 없다. */
    sealed interface Intent : BaseContract.Intent {

        data object StartToday : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        /** [record]가 `null`이면 보여줄 것이 없다 → [State.Phase.Skip]. */
        data class Resolved(val record: RevisitRecord?) : Event

        data class UserNameChanged(val name: String?) : Event

        data object Closed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect
    }
}
