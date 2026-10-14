package com.untangle.feature.notice.presentation.detail

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.notice.domain.repository.NoticeRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = NoticeDetailViewModel.Factory::class)
internal class NoticeDetailViewModel @AssistedInject constructor(
    private val noticeRepository: NoticeRepository,
    private val crashReporter: CrashReporter,
    @Assisted noticeId: String,
) : BaseViewModel<
    NoticeDetailContract.State,
    NoticeDetailContract.Intent,
    NoticeDetailContract.Event,
    NoticeDetailContract.SideEffect,
    >(NoticeDetailContract.State()) {

    private var hasRequestedBack = false

    init {
        viewModelScope.launch {
            noticeRepository.observeNotice(noticeId)
                .takeWhile { notice ->
                    if (notice == null) {
                        navigateBackOnce()
                    }
                    notice != null
                }
                .filterNotNull()
                .collect { notice ->
                    dispatch(NoticeDetailContract.Event.NoticeChanged(notice))
                }
        }
        viewModelScope.launch {
            runCatchingCancellable { noticeRepository.markRead(noticeId) }
                .onFailure(crashReporter::recordException)
        }
    }

    override fun handleIntent(intent: NoticeDetailContract.Intent) {
        when (intent) {
            NoticeDetailContract.Intent.Back -> navigateBackOnce()
        }
    }

    private fun navigateBackOnce() {
        if (hasRequestedBack) return
        hasRequestedBack = true
        setSideEffect(NoticeDetailContract.SideEffect.NavigateBack)
    }

    override fun reduce(
        state: NoticeDetailContract.State,
        event: NoticeDetailContract.Event,
    ): NoticeDetailContract.State = when (event) {
        is NoticeDetailContract.Event.NoticeChanged -> state.copy(notice = event.notice)
    }

    @AssistedFactory
    interface Factory {
        fun create(noticeId: String): NoticeDetailViewModel
    }
}
