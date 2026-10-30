package com.untangle.app.ui

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.notice.api.NoticeRequest
import com.untangle.feature.todo.api.TodoNavKey
import org.junit.Test

class NavigationAnalyticsTest {

    @Test
    fun loginNavKey_hasLoginScreenName() {
        assertThat(LoginNavKey.analyticsScreenName()).isEqualTo("login")
    }

    @Test
    fun todoNavKey_keepsHomeScreenName() {
        assertThat(TodoNavKey().analyticsScreenName()).isEqualTo("home")
    }

    @Test
    fun `chat tab uses the chat screen name with or without a request`() {
        assertThat(ChatNavKey().analyticsScreenName()).isEqualTo("chat")
        assertThat(ChatNavKey(ChatRequest.SplitTask(taskId = "task", id = "r", source = "detail_split")).analyticsScreenName()).isEqualTo("chat")
    }

    @Test
    fun `notice route uses a stable screen name`() {
        assertThat(NoticeNavKey().analyticsScreenName()).isEqualTo("notice")
        assertThat(NoticeNavKey(NoticeRequest("r1", Source.Push("personal_notice", "n1"))).analyticsScreenName()).isEqualTo("notice")
    }

    @Test
    fun unregisteredKey_keepsUnknownScreenName() {
        assertThat(UnregisteredRoute.analyticsScreenName()).isEqualTo("unknown")
    }
}

private data object UnregisteredRoute : NavKey
