package com.untangle.feature.todo.presentation.revisit

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord

/** 목록에 보여줄 최대 항목 수 — 나머지는 "외 N개" 한 줄로 접힌다(디자인 정본 `418:22145` 3행). */
private const val MAX_DISPLAY_ENTRIES = 3

/** 화면 문장(인사·요약·부제·제안)은 전부 [State]의 **순수 파생값** — 카피 규칙을 유닛 테스트로 고정한다. */
internal interface RevisitContract {

    /**
     * @param record 보여줄 지난 활동일 스냅샷 — [Phase.Show]일 때만 non-null.
     */
    data class State(
        val phase: Phase = Phase.Deciding,
        val userName: String? = null,
        val record: RevisitRecord? = null,
    ) : BaseContract.State {

        /**
         * [Deciding]은 "아직 모른다"이지 "안 보여준다"가 아니다 — 이 구분이 있어야 호스트가 판정
         * 중에는 불투명 배경만 덮어(홈이 잠깐 비쳤다 사라지는 깜빡임 방지), 결과가 나온 뒤에만
         * 화면을 그리거나([Show]) 홈을 드러낼([Skip]) 수 있다.
         */
        enum class Phase { Deciding, Skip, Show }

        /**
         * 미완료 우선 정렬 후 상한 [MAX_DISPLAY_ENTRIES]개 — 회고의 목적이 "오늘 이어서 할 것" 집기라
         * 남은 일이 먼저다. `sortedBy`는 안정 정렬이라 같은 완료 상태끼리는 DAO 순서가 보존된다.
         */
        val displayEntries: List<RevisitRecord.Entry>
            get() = record?.entries.orEmpty()
                .sortedBy { it.isDone }
                .take(MAX_DISPLAY_ENTRIES)

        /** 상한에 잘려 나간 항목 수("외 N개"). 0이면 그 줄을 그리지 않는다. */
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

        /** 격려 한 줄 — [headline]과 같은 3분기(실패감을 주지 않는 톤). */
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

        /**
         * 줄바꿈은 디자인 정본의 2행 조판. 템플릿에 중괄호를 쓰는 이유: 한글은 Kotlin 식별자 문자라
         * `$it님`은 `it님`이라는 이름으로 읽힌다.
         */
        val greeting: String
            get() = userName?.takeIf { it.isNotBlank() }
                ?.let { "다시 만나서 반가워요,\n${it}님" }
                ?: "다시 만나서 반가워요"
    }

    /** 출구는 CTA 하나뿐(전체화면 강제 — 뒤로가기·스킵 없음). */
    sealed interface Intent : BaseContract.Intent {

        data object StartToday : Intent
    }

    /** 리듀서 이벤트 — reduce가 다음 [State]로 접는 과거형 사실. */
    sealed interface Event : BaseContract.ReducerEvent {

        /** 표시 판정이 끝났다 — [record]가 `null`이면 보여줄 것이 없다 → [State.Phase.Skip]. */
        data class Resolved(val record: RevisitRecord?) : Event

        data class UserNameChanged(val name: String?) : Event

        data object Closed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        /** 이동 요청. 중립 core:navigation [NavKey]만 실어 보낸다(피처는 다른 피처를 모른다). */
        data class Navigate(val key: NavKey) : SideEffect
    }
}
