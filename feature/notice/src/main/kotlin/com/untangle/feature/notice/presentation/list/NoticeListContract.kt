package com.untangle.feature.notice.presentation.list

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.notice.domain.model.Notice

internal interface NoticeListContract {

    data class State(
        val notices: List<Notice> = emptyList(),
        val loadState: LoadState = LoadState.Loading,
        val expandedNoticeIds: Set<String> = emptySet(),
        val optimisticReadNoticeIds: Set<String> = emptySet(),
    ) : BaseContract.State {

        val content: Content
            get() = if (notices.isNotEmpty()) {
                Content.Notices(notices)
            } else {
                when (loadState) {
                    LoadState.Loading -> Content.Loading
                    LoadState.Success -> Content.Empty
                    LoadState.Error -> Content.Error
                }
            }
    }

    sealed interface LoadState {

        data object Loading : LoadState

        data object Success : LoadState

        data object Error : LoadState
    }

    sealed interface Content {

        data object Loading : Content

        data object Error : Content

        data object Empty : Content

        data class Notices(val items: List<Notice>) : Content
    }

    sealed interface Intent : BaseContract.Intent {

        data object Retry : Intent

        data class NoticeTapped(val noticeId: String) : Intent

        data object Back : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class NoticesChanged(val notices: List<Notice>) : Event

        data class LoadStateChanged(val loadState: LoadState) : Event

        data class NoticeExpansionToggled(val noticeId: String) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class Navigate(val key: NavKey) : SideEffect
    }
}
