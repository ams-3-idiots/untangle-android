package com.untangle.feature.todo.presentation.revisit

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.CloseRevisitUseCase
import com.untangle.feature.todo.domain.usecase.ResolveRevisitUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 판정([ResolveRevisitUseCase])은 **`init`에서 자동으로 돌지 않는다** — 보여주면 안 되는 상황(온보딩
 * 챗 강제 등)의 판단은 호스트 소관이라, 호스트가 [resolve]를 명시 호출하고 ViewModel은 중복만 막는다.
 * 이름은 반대로 계속 관찰한다 — 인사말은 판정과 무관하고 관찰이 저렴하다.
 */
@HiltViewModel
internal class RevisitViewModel @Inject constructor(
    private val resolveRevisit: ResolveRevisitUseCase,
    private val closeRevisit: CloseRevisitUseCase,
    repository: TodoRepository,
) : BaseViewModel<RevisitContract.State, RevisitContract.Intent, RevisitContract.Event, RevisitContract.SideEffect>(
    RevisitContract.State(),
) {

    /** 판정 1회 가드 — 컴포지션(메인 스레드)에서만 접근해 동기화 불필요, ViewModel 소유라 구성 변경을 넘어 유지. */
    private var resolveRequested = false

    init {
        repository.observeUserName()
            .onEach { name -> dispatch(RevisitContract.Event.UserNameChanged(name)) }
            .launchIn(viewModelScope)
    }

    /**
     * 회고 표시 판정(호스트가 `enabled`일 때 호출) — `null` 결과 = Skip. 두 번째 호출부터 무시:
     * 재판정은 이미 닫은 회고를 되살리거나, 새벽 4시를 넘긴 순간 실행 중인 앱에 회고를 끼워 넣는다.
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
                    closeRevisit()
                    dispatch(RevisitContract.Event.Closed)
                    setSideEffect(
                        RevisitContract.SideEffect.Navigate(
                            ChatRoute(startMode = ChatStartMode.BRAIN_DUMP),
                        ),
                    )
                }
        }
    }

    override fun reduce(
        state: RevisitContract.State,
        event: RevisitContract.Event,
    ): RevisitContract.State = when (event) {
        is RevisitContract.Event.Resolved -> if (event.record == null) {
            state.copy(phase = RevisitContract.State.Phase.Skip)
        } else {
            state.copy(phase = RevisitContract.State.Phase.Show, record = event.record)
        }

        is RevisitContract.Event.UserNameChanged -> state.copy(userName = event.name)

        RevisitContract.Event.Closed -> state.copy(phase = RevisitContract.State.Phase.Skip)
    }
}
