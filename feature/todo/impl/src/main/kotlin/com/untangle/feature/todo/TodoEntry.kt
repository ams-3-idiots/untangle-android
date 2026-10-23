package com.untangle.feature.todo

import androidx.compose.runtime.State
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.newRequestId
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.todo.api.TodoNavKey

/**
 * @param homeUncovered 다른 탭이 홈을 덮고 있지 않다. **값이 아니라 [State]로 받는다** — Nav3의 `NavDisplay`는 엔트리를
 * 백스택 내용으로만 `remember`하므로(1.1.3 `rememberDecoratedNavEntries`), 아래 `entry { }` 람다가
 * **값**을 캡처하면 백스택이 바뀌기 전까지 갱신되지 않는다. 홈이 덮인 첫 컴포지션의
 * `false`가 그대로 굳어 자동 오픈이 영영 막히므로, 스냅샷 상태로 건네 컴포즈 시점에 읽는다
 * (값이 바뀌면 이 엔트리만 재구성된다).
 */
fun EntryProviderScope<NavKey>.todoEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    homeUncovered: State<Boolean>,
    onSelectionModeChange: (Boolean) -> Unit,
) {
    entry<TodoNavKey>(clazzContentKey = { TodoNavKey::class.java.name }) {
        TodoRoute(
            onNavigateToNotice = navigator::navigateToNotice,
            onNavigateToSettings = navigator::navigateToSettings,
            onNavigateToChat = navigator::navigateToChat,
            onNavigateToTimer = navigator::navigateToTimer,
            onShowSnackbar = onShowSnackbar,
            homeUncovered = homeUncovered.value,
            onSelectionModeChange = onSelectionModeChange,
        )
    }
}

private fun Navigator.navigateToNotice() = navigate(NoticeNavKey)

private fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

private fun Navigator.navigateToChat(source: String, itemId: String?, splitIntro: Boolean) =
    navigate(ChatNavKey(ChatRequest(newRequestId(), source, itemId, splitIntro)))

private fun Navigator.navigateToTimer(taskId: String) = navigate(TimerNavKey(taskId))
