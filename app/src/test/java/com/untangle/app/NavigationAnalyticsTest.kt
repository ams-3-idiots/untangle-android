package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.NoticeDetailRoute
import org.junit.Test

class NavigationAnalyticsTest {

    @Test
    fun `notice detail route uses a stable screen name`() {
        assertThat(NoticeDetailRoute(noticeId = "notice-1").analyticsScreenName())
            .isEqualTo("notice_detail")
    }
}
