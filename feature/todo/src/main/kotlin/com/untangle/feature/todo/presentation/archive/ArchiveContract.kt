package com.untangle.feature.todo.presentation.archive

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.todo.Todo

internal interface ArchiveContract {

    data class State(
        val archived: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
    ) : BaseContract.State {

        val isEmpty: Boolean get() = archived.isEmpty()
    }

    sealed interface Intent : BaseContract.Intent {

        data class Restore(val todo: Todo) : Intent

        data object Back : Intent
    }

    /** 리듀서 이벤트 — reduce가 다음 [State]로 접는 과거형 사실. */
    sealed interface Event : BaseContract.ReducerEvent {

        data class Loaded(val archived: List<Todo>) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        /** 호스트에 이동 요청 — 중립 core:navigation [NavKey]만 싣는다. */
        data class Navigate(val key: NavKey) : SideEffect

        /** [message]는 해석 전 [UiText] — ViewModel은 리소스를 읽지 못한다. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
