package com.untangle.feature.todo.presentation.revisit

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord

/** 목록에 보여줄 최대 항목 수 — 나머지는 "외 N개" 한 줄로 접힌다(디자인 정본 `418:22145` 3행). */
private const val MAX_DISPLAY_ENTRIES = 3

/**
 * Revisit(하루 리셋 회고) 화면의 MVI 계약 (#141) — State / Intent / Event / 일회성 SideEffect를 한
 * 파일에 통합. 백스택 목적지가 아니라 앱 콘텐츠 **위에 덮이는 전체화면**이며, 진입점은 유일한 public
 * 심볼 [com.untangle.feature.todo.RevisitHost]다(나머지는 `internal` — vertical slice).
 *
 * 화면에 보이는 문장(인사·요약·부제·제안)은 전부 [State]의 **순수 파생값**이다 — ViewModel도
 * 컴포저블도 문구를 조립하지 않으므로, 카피 규칙을 유닛 테스트로 고정할 수 있다.
 */
internal interface RevisitContract {

    /**
     * @param phase 표시 판정 결과(아래 [State.Phase]).
     * @param userName 저장된 사용자 이름(core:datastore) — 인사말 개인화용, 없으면 `null`.
     * @param record 보여줄 지난 활동일 스냅샷. [Phase.Show]일 때만 non-null.
     */
    data class State(
        val phase: Phase = Phase.Deciding,
        val userName: String? = null,
        val record: RevisitRecord? = null,
    ) : BaseContract.State {

        /**
         * 표시 판정의 3상태.
         *
         * [Deciding]은 "아직 모른다"이지 "안 보여준다"가 아니다 — 이 구분이 있어야 호스트가 판정
         * 중에는 불투명 배경만 덮어두고(홈이 잠깐 비쳤다 사라지는 깜빡임 방지), 결과가 나온 뒤에만
         * 화면을 그리거나([Show]) 홈을 드러낼([Skip]) 수 있다.
         */
        enum class Phase { Deciding, Skip, Show }

        /**
         * 카드에 실제로 그릴 항목 — **미완료 우선** 정렬 후 상한 [MAX_DISPLAY_ENTRIES]개.
         *
         * 회고의 목적이 "오늘 이어서 할 것"을 집어주는 것이라 남은 일이 먼저 보여야 한다.
         * `sortedBy`는 안정 정렬이라 같은 완료 상태끼리는 DAO 순서(중요도→실행 순서)가 보존된다.
         */
        val displayEntries: List<RevisitRecord.Entry>
            get() = record?.entries.orEmpty()
                .sortedBy { it.isDone }
                .take(MAX_DISPLAY_ENTRIES)

        /** 상한에 잘려 나간 항목 수("외 N개"). 0이면 그 줄을 그리지 않는다. */
        val overflowCount: Int get() = (record?.total ?: 0) - displayEntries.size

        // TODO(#141 카피 검토): headline/caption/suggestion/greeting 문구는 초안이다(사용자 검토
        //  예정). 또한 "어제"는 단순화된 표현 — 기록은 **오늘 이전의 마지막 활동일**이라 며칠 쉬었다
        //  돌아오면 실제로는 어제가 아닐 수 있다(RevisitRecord KDoc 참조).
        /** 카드 요약 한 줄 — 전부 완료 / 일부 완료 / 0개 완료 3분기. */
        val headline: String
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total -> "${r.total}개 다 끝냈어요!"
                    r.completed == 0 -> "어제는 ${r.total}개를 적어두셨어요"
                    else -> "${r.total}개 중 ${r.completed}개를 끝냈어요!"
                }
            }.orEmpty()

        /** 진행률 칸 아래 격려 한 줄 — [headline]과 같은 3분기(실패감을 주지 않는 톤, REQ-TD-7). */
        val caption: String
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total -> "완벽한 하루였어요"
                    r.completed == 0 -> "오늘 다시 시작하면 돼요"
                    else -> "꾸준히 잘하고 있어요"
                }
            }.orEmpty()

        /** 탱글이의 제안 본문 — 남은 일이 있으면 그 첫 항목을, 전부 끝냈으면 일반 격려를 건넨다. */
        val suggestion: String
            get() = record?.firstUnfinishedTitle
                ?.let { "어제 남은 '${it}'부터 가볍게 시작해볼까요? 잘게 쪼개면 훨씬 쉬워요." }
                ?: "어제처럼 오늘도 가볍게 시작해볼까요?"

        /**
         * 인사말. 이름이 없거나 공백뿐이면 호칭 없이 한 줄로 — 줄바꿈은 디자인 정본의 2행 조판.
         *
         * 템플릿에 중괄호를 쓰는 이유: 한글은 Kotlin 식별자 문자라 `$it님`은 `it님`이라는 이름으로
         * 읽힌다(feature:chat 인사말과 같은 관례).
         */
        val greeting: String
            get() = userName?.takeIf { it.isNotBlank() }
                ?.let { "다시 만나서 반가워요,\n${it}님" }
                ?: "다시 만나서 반가워요"
    }

    /** 사용자 입력. 출구는 CTA 하나뿐이다(전체화면 강제 — 뒤로가기·스킵 없음). */
    sealed interface Intent : BaseContract.Intent {

        /** [오늘 할 일 정하기] — 어제 기록을 정리하고 브레인덤프 챗으로 넘어간다. */
        data object StartToday : Intent
    }

    /** 리듀서 이벤트 — [RevisitViewModel.reduce]가 다음 [State]로 바꾸는 "이미 일어난 사실". */
    sealed interface Event : BaseContract.ReducerEvent {

        /** 표시 판정이 끝났다. [record]가 `null`이면 보여줄 것이 없다 → [State.Phase.Skip]. */
        data class Resolved(val record: RevisitRecord?) : Event

        /** 저장된 사용자 이름이 흘러왔다(첫 방출 포함). */
        data class UserNameChanged(val name: String?) : Event

        /** 회고를 닫았다(CTA) — 이후로는 홈만 보인다. */
        data object Closed : Event
    }

    /** 일회성 효과 — 호스트가 정확히 한 번 수집한다. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** 이동 요청. 중립 core:navigation [NavKey]만 실어 보낸다(피처는 다른 피처를 모른다). */
        data class Navigate(val key: NavKey) : SideEffect
    }
}
