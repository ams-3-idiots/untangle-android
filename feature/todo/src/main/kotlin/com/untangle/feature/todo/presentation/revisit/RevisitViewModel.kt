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
 * Revisit(하루 리셋 회고) MVI ViewModel (#141). 프로젝트 자체 [BaseViewModel](core:common) 상속.
 *
 * 판정([ResolveRevisitUseCase])은 **`init`에서 자동으로 돌지 않는다** — 온보딩 챗이 떠 있는 등
 * 회고를 보여주면 안 되는 상황이 있고, 그 판단은 호스트가 쥐고 있기 때문이다. 그래서 호스트가
 * [resolve]를 명시적으로 호출하고, ViewModel은 중복 호출만 막는다(구성 변경으로 컴포지션이 다시
 * 실행돼도 판정은 프로세스당 1회).
 *
 * 이름은 반대로 계속 관찰한다 — 인사말은 판정과 무관하고, 관찰이 저렴하다.
 */
@HiltViewModel
internal class RevisitViewModel @Inject constructor(
    private val resolveRevisit: ResolveRevisitUseCase,
    private val closeRevisit: CloseRevisitUseCase,
    repository: TodoRepository,
) : BaseViewModel<RevisitContract.State, RevisitContract.Intent, RevisitContract.Event, RevisitContract.SideEffect>(
    RevisitContract.State(),
) {

    /**
     * 판정 1회 가드. 컴포지션(메인 스레드)에서만 읽고 쓰므로 동기화가 필요 없고, ViewModel에 있으니
     * 구성 변경을 넘어 유지된다.
     */
    private var resolveRequested = false

    init {
        repository.observeUserName()
            .onEach { name -> dispatch(RevisitContract.Event.UserNameChanged(name)) }
            .launchIn(viewModelScope)
    }

    /**
     * 회고를 보여줄지 판정한다(호스트가 `enabled`일 때 호출). 결과가 `null`이면
     * [RevisitContract.State.Phase.Skip] — 화면 없이 홈으로 통과한다.
     *
     * 두 번째 호출부터는 무시된다 — 재판정은 이미 닫은 회고를 되살리거나, 자정(새벽 4시)을 넘긴
     * 순간 실행 중인 앱에 회고를 끼워 넣는 부작용을 낳는다.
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
                // 순서가 계약이다: 지난 할 일 보관 + 표시 이력 기록(CloseRevisitUseCase)이 **끝난 뒤**
                // 화면을 닫고 챗으로 넘어간다. 반대로 하면 정리 도중 앱이 죽었을 때 회고가 다시 뜨거나
                // 어제 할 일이 오늘 홈에 남는다.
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
