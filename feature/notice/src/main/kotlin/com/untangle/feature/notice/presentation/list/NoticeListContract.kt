package com.untangle.feature.notice.presentation.list

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.notice.domain.model.Notice

internal interface NoticeListContract {

    data class State(
        val notices: List<Notice> = emptyList(),
        val hasFetchedNotices: Boolean = false,
        val isFetching: Boolean = true,
        val hasFetchFailed: Boolean = false,
        val expandedNoticeIds: Set<String> = emptySet(),
        val optimisticReadNoticeIds: Set<String> = emptySet(),
    ) : BaseContract.State {

        val content: Content
            get() = when {
                notices.isNotEmpty() -> Content.Notices(notices)
                hasFetchedNotices -> Content.Empty
                isFetching -> Content.Loading
                hasFetchFailed -> Content.Error
                else -> Content.Loading
            }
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

        data class StoredStateChanged(
            val notices: List<Notice>,
            val hasFetchedNotices: Boolean,
        ) : Event

        data object FetchStarted : Event

        data object FetchSucceeded : Event

        data object FetchFailed : Event

        data class NoticeExpansionToggled(val noticeId: String) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class Navigate(val key: NavKey) : SideEffect
    }
}
