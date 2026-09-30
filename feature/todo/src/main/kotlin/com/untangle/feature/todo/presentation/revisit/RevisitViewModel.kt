package com.untangle.feature.todo.presentation.revisit

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.usecase.CloseRevisitUseCase
import com.untangle.feature.todo.domain.usecase.ResolveRevisitUseCase
import com.untangle.feature.todo.logTaskStatusChanged
import com.untangle.feature.todo.presentation.ChatAutoOpenGate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 판정은 **`init`에서 자동으로 돌지 않는다** — 보여주면 안 되는 상황(온보딩 챗 강제 등)의 판단이
 * 호스트 소관이라, 호스트가 [resolve]를 명시 호출하고 ViewModel은 중복만 막는다.
 */
@HiltViewModel
internal class RevisitViewModel @Inject constructor(
    private val resolveRevisit: ResolveRevisitUseCase,
    private val closeRevisit: CloseRevisitUseCase,
    private val chatAutoOpenGate: ChatAutoOpenGate,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<RevisitContract.State, RevisitContract.Intent, RevisitContract.Event, RevisitContract.SideEffect>(
    RevisitContract.State(),
) {

    /** 컴포지션(메인 스레드)에서만 접근해 동기화 불필요. ViewModel 소유라 구성 변경을 넘어 유지된다. */
    private var resolveRequested = false

    /**
     * 두 번째 호출부터 무시한다 — 재판정은 이미 닫은 회고를 되살리거나, 새벽 4시를 넘긴 순간
     * 실행 중인 앱에 회고를 끼워 넣는다.
     */
    internal fun resolve() {
        if (resolveRequested) return
        resolveRequested = true
        viewModelScope.launch {
            dispatch(RevisitContract.Event.Resolved(resolveRevisit()))
        }
    }

    override fun handleIntent(intent: RevisitContract.Intent) {
        when (intent) {
            RevisitContract.Intent.StartToday ->
                // 정리(closeRevisit)가 **끝난 뒤** 닫고 챗으로 — 반대면 정리 도중 앱이 죽었을 때
                // 회고가 다시 뜨거나 어제 할 일이 오늘 홈에 남는다.
                viewModelScope.launch {
                    val resetDate = logicalTodayKey()
                    val archived = closeRevisit()
                    // 계측 실패가 닫기·챗 이동을 막지 않는다.
                    runCatchingCancellable {
                        archived.forEach { todo ->
                            analytics.logTaskStatusChanged(
                                taskId = todo.id,
                                // 리셋 대상은 최상위 행뿐이다 — 하위는 부모를 따라간다.
                                parentId = null,
                                isSample = todo.isSample,
                                from = todo.status,
                                to = TaskStatus.ARCHIVED,
                                sizeAtCreation = todo.estimatedMinutes,
                                subtaskCount = todo.subtasks.size,
                                completedSubtasks = todo.subtasks.count { it.isDone },
                                resetDate = resetDate,
                            )
                        }
                    }
                    // 여기서 여는 챗이 그날의 자동 오픈을 대신한다 — 소비하지 않으면 챗을 닫는 순간 홈이 한 번 더 연다.
                    chatAutoOpenGate.tryConsume()
                    dispatch(RevisitContract.Event.Closed)
                    setSideEffect(
                        RevisitContract.SideEffect.Navigate(ChatRoute(source = "revisit")),
                    )
                }
        }
    }

    override fun reduce(
        state: RevisitContract.State,
        event: RevisitContract.Event,
    ): RevisitContract.State = when (event) {
        is RevisitContract.Event.Resolved -> if (event.entries.isEmpty()) {
            state.copy(phase = RevisitContract.State.Phase.Skip)
        } else {
            state.copy(phase = RevisitContract.State.Phase.Show, entries = event.entries)
        }

        RevisitContract.Event.Closed -> state.copy(phase = RevisitContract.State.Phase.Skip)
    }
}
