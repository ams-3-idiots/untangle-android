package com.untangle.feature.notice.presentation.detail

import com.untangle.core.analytics.crash.api.CrashReporter
import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.notice.domain.repository.NoticeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class NoticeDetailViewModel @Inject constructor(
    private val noticeRepository: NoticeRepository,
    private val crashReporter: CrashReporter,
) : BaseViewModel<
    NoticeDetailContract.State,
    NoticeDetailContract.Intent,
    NoticeDetailContract.Event,
    NoticeDetailContract.SideEffect,
    >(NoticeDetailContract.State()) {

    private var noticeId: String? = null
    private var observeJob: Job? = null
    private var hasMarkedRead = false
    private var hasRequestedBack = false

    override fun handleIntent(intent: NoticeDetailContract.Intent) {
        when (intent) {
            is NoticeDetailContract.Intent.Enter -> onEnter(intent.noticeId)
            NoticeDetailContract.Intent.Back -> navigateBack()
        }
    }

    override fun reduce(
        state: NoticeDetailContract.State,
        event: NoticeDetailContract.Event,
    ): NoticeDetailContract.State = when (event) {
        is NoticeDetailContract.Event.NoticeChanged -> state.copy(notice = event.notice)
    }

    private fun onEnter(noticeId: String) {
        if (this.noticeId == noticeId) return
        this.noticeId = noticeId
        hasMarkedRead = false
        hasRequestedBack = false
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            noticeRepository.observeNotice(noticeId).collectLatest { notice ->
                if (notice == null) {
                    navigateBack()
                    return@collectLatest
                }
                dispatch(NoticeDetailContract.Event.NoticeChanged(notice))
                if (!hasMarkedRead) {
                    hasMarkedRead = true
                    runCatchingCancellable { noticeRepository.markRead(noticeId) }
                        .onFailure(crashReporter::recordException)
                }
            }
        }
    }

    private fun navigateBack() {
        if (hasRequestedBack) return
        hasRequestedBack = true
        setSideEffect(NoticeDetailContract.SideEffect.NavigateBack)
    }
}
