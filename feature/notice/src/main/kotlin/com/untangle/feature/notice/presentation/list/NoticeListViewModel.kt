package com.untangle.feature.notice.presentation.list

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.navigation.key.NoticeDetailRoute
import com.untangle.feature.notice.domain.repository.NoticeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class NoticeListViewModel @Inject constructor(
    private val noticeRepository: NoticeRepository,
    private val crashReporter: CrashReporter,
) : BaseViewModel<
    NoticeListContract.State,
    NoticeListContract.Intent,
    NoticeListContract.Event,
    NoticeListContract.SideEffect,
    >(NoticeListContract.State()) {

    init {
        observeStoredState()
        fetchNotices()
    }

    override fun handleIntent(intent: NoticeListContract.Intent) {
        when (intent) {
            NoticeListContract.Intent.Retry -> fetchNotices()
            is NoticeListContract.Intent.NoticeTapped -> onNoticeTapped(intent.noticeId)
            NoticeListContract.Intent.Back -> setSideEffect(NoticeListContract.SideEffect.NavigateBack)
        }
    }

    override fun reduce(
        state: NoticeListContract.State,
        event: NoticeListContract.Event,
    ): NoticeListContract.State = when (event) {
        is NoticeListContract.Event.StoredStateChanged -> {
            val optimisticReadNoticeIds = state.optimisticReadNoticeIds.filterTo(mutableSetOf()) { id ->
                event.notices.any { notice -> notice.id == id && !notice.isRead }
            }
            state.copy(
                notices = event.notices
                    .map { notice ->
                        if (notice.id in state.optimisticReadNoticeIds) notice.copy(isRead = true) else notice
                    }
                    .sortedByDescending { it.createdAt },
                hasFetchedNotices = event.hasFetchedNotices,
                expandedNoticeIds = state.expandedNoticeIds.intersect(
                    event.notices
                        .filter { it.isExpandableInList() }
                        .mapTo(mutableSetOf()) { it.id },
                ),
                optimisticReadNoticeIds = optimisticReadNoticeIds,
            )
        }

        NoticeListContract.Event.FetchStarted -> state.copy(
            isFetching = true,
            hasFetchFailed = false,
        )

        NoticeListContract.Event.FetchSucceeded -> state.copy(
            isFetching = false,
            hasFetchFailed = false,
        )

        NoticeListContract.Event.FetchFailed -> state.copy(
            isFetching = false,
            hasFetchFailed = true,
        )

        is NoticeListContract.Event.NoticeExpansionToggled -> {
            val isExpanding = event.noticeId !in state.expandedNoticeIds
            val shouldMarkRead = isExpanding && state.notices
                .firstOrNull { it.id == event.noticeId }
                ?.isRead == false
            state.copy(
                notices = if (isExpanding) {
                    state.notices.map { notice ->
                        if (notice.id == event.noticeId) notice.copy(isRead = true) else notice
                    }
                } else {
                    state.notices
                },
                expandedNoticeIds = if (isExpanding) {
                    state.expandedNoticeIds + event.noticeId
                } else {
                    state.expandedNoticeIds - event.noticeId
                },
                optimisticReadNoticeIds = if (shouldMarkRead) {
                    state.optimisticReadNoticeIds + event.noticeId
                } else {
                    state.optimisticReadNoticeIds
                },
            )
        }
    }

    private fun observeStoredState() {
        viewModelScope.launch {
            combine(
                noticeRepository.observeNotices(),
                noticeRepository.observeHasFetchedNotices(),
            ) { notices, hasFetchedNotices ->
                NoticeListContract.Event.StoredStateChanged(notices, hasFetchedNotices)
            }.collect(::dispatch)
        }
    }

    private fun fetchNotices() {
        dispatch(NoticeListContract.Event.FetchStarted)
        viewModelScope.launch {
            noticeRepository.fetchNotices().fold(
                onSuccess = { dispatch(NoticeListContract.Event.FetchSucceeded) },
                onFailure = { dispatch(NoticeListContract.Event.FetchFailed) },
            )
        }
    }

    private fun onNoticeTapped(noticeId: String) {
        val notice = currentState.notices.firstOrNull { it.id == noticeId } ?: return
        if (!notice.isExpandableInList()) {
            setSideEffect(
                NoticeListContract.SideEffect.Navigate(NoticeDetailRoute(noticeId)),
            )
            return
        }

        val isExpanding = noticeId !in currentState.expandedNoticeIds
        dispatch(NoticeListContract.Event.NoticeExpansionToggled(noticeId))
        if (isExpanding && !notice.isRead) {
            viewModelScope.launch {
                runCatchingCancellable { noticeRepository.markRead(noticeId) }
                    .onFailure(crashReporter::recordException)
            }
        }
    }
}
