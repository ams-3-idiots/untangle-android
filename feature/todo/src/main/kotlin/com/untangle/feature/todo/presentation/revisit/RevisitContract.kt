package com.untangle.feature.todo.presentation.revisit

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord

private const val MAX_DISPLAY_ENTRIES = 3

internal interface RevisitContract {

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

        val displayEntries: List<RevisitRecord.Entry>
            get() = record?.entries.orEmpty()
                .sortedBy { it.isDone }
                .take(MAX_DISPLAY_ENTRIES)

        val overflowCount: Int get() = (record?.total ?: 0) - displayEntries.size

        // TODO(카피 검토): headline/caption/suggestion/greeting은 개발 초안 —
        //  docs/design/designer-token-mapping-confirmation.md에 확인 항목 등재(확정 시 교체).
        //  "어제"는 실제로는 마지막 활동일.
        val headline: UiText?
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total ->
                        uiText(R.string.todo_revisit_headline_all_done, r.total)
                    r.completed == 0 ->
                        uiText(R.string.todo_revisit_headline_none_done, r.total)
                    else ->
                        uiText(R.string.todo_revisit_headline_partial, r.total, r.completed)
                }
            }

        val caption: UiText?
            get() = record?.let { r ->
                when {
                    r.total > 0 && r.completed == r.total -> uiText(R.string.todo_revisit_caption_all_done)
                    r.completed == 0 -> uiText(R.string.todo_revisit_caption_none_done)
                    else -> uiText(R.string.todo_revisit_caption_partial)
                }
            }

        val suggestion: UiText
            get() = record?.firstUnfinishedTitle
                ?.let { uiText(R.string.todo_revisit_suggestion, it) }
                ?: uiText(R.string.todo_revisit_suggestion_fallback)

        val greeting: UiText
            get() = userName?.takeIf { it.isNotBlank() }
                ?.let { uiText(R.string.todo_revisit_greeting_named, it) }
                ?: uiText(R.string.todo_revisit_greeting)
    }

    /** 출구는 CTA 하나뿐 — 전체화면 강제라 뒤로가기·스킵이 없다. */
    sealed interface Intent : BaseContract.Intent {

        data object StartToday : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class Resolved(val record: RevisitRecord?) : Event

        data class UserNameChanged(val name: String?) : Event

        data object Closed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect
    }
}
