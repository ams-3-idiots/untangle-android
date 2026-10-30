package com.untangle.feature.notice.presentation.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.notice.api.NoticeRequest
import com.untangle.feature.notice.domain.repository.NoticeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class NoticeListViewModel @Inject constructor(
    private val noticeRepository: NoticeRepository,
    private val crashReporter: CrashReporter,
    private val analyticsHelper: AnalyticsHelper,
    private val savedStateHandle: SavedStateHandle,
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

    fun onExternalRequest(request: NoticeRequest) {
        if (savedStateHandle.get<String>(KEY_LAST_REQUEST_ID) == request.id) return
        savedStateHandle[KEY_LAST_REQUEST_ID] = request.id
        // 화면이 백스택에 살아 있는 동안 도착한 소식은 로컬 DB 에 없다.
        fetchNotices()
        analyticsHelper.logEvent(
            type = EVENT_PUSH_OPENED,
            params = mapOf(
                PARAM_CAMPAIGN_TYPE to request.source.campaignType,
                PARAM_NOTIFICATION_ID to request.source.notificationId,
            ),
        )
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
        is NoticeListContract.Event.NoticesChanged -> {
            val optimisticReadNoticeIds = state.optimisticReadNoticeIds.filterTo(mutableSetOf()) { id ->
                event.notices.any { notice -> notice.id == id && !notice.isRead }
            }
            state.copy(
                notices = event.notices
                    .map { notice ->
                        if (notice.id in state.optimisticReadNoticeIds) notice.copy(isRead = true) else notice
                    }
                    .sortedByDescending { it.createdAt },
                expandedNoticeIds = state.expandedNoticeIds.intersect(
                    event.notices
                        .mapTo(mutableSetOf()) { it.id },
                ),
                optimisticReadNoticeIds = optimisticReadNoticeIds,
            )
        }

        is NoticeListContract.Event.LoadStateChanged -> state.copy(loadState = event.loadState)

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
            noticeRepository.observeNotices().collect { notices ->
                dispatch(NoticeListContract.Event.NoticesChanged(notices))
            }
        }
    }

    private var fetchJob: Job? = null

    private fun fetchNotices() {
        // 두 응답이 각각 전체 목록을 교체하므로 늦게 끝난 앞 응답이 새 소식을 지우지 않게 하나만 살린다.
        fetchJob?.cancel()
        dispatch(NoticeListContract.Event.LoadStateChanged(NoticeListContract.LoadState.Loading))
        fetchJob = viewModelScope.launch {
            runCatchingCancellable { noticeRepository.fetchNotices() }.fold(
                onSuccess = {
                    dispatch(NoticeListContract.Event.LoadStateChanged(NoticeListContract.LoadState.Success))
                },
                onFailure = {
                    dispatch(NoticeListContract.Event.LoadStateChanged(NoticeListContract.LoadState.Error))
                },
            )
        }
    }

    private fun onNoticeTapped(noticeId: String) {
        val notice = currentState.notices.firstOrNull { it.id == noticeId } ?: return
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

private const val KEY_LAST_REQUEST_ID = "notice.lastRequestId"
private const val EVENT_PUSH_OPENED = "push_opened"
private const val PARAM_CAMPAIGN_TYPE = "campaign_type"
private const val PARAM_NOTIFICATION_ID = "notification_id"
