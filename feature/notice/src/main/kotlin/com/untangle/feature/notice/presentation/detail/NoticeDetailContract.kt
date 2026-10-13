package com.untangle.feature.notice.presentation.detail

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.notice.domain.model.Notice

internal interface NoticeDetailContract {

    data class State(
        val notice: Notice? = null,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data class Enter(val noticeId: String) : Intent

        data object Back : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class NoticeChanged(val notice: Notice) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
