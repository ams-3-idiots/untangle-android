package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.NoticeDetailRoute
import com.untangle.core.navigation.key.NoticeRoute
import org.junit.Test

class NavigationAnalyticsTest {

    @Test
    fun `notice route uses a stable screen name`() {
        assertThat(NoticeRoute.analyticsScreenName()).isEqualTo("notice")
    }

    @Test
    fun `notice detail route uses a stable screen name`() {
        assertThat(NoticeDetailRoute(noticeId = "notice-1").analyticsScreenName())
            .isEqualTo("notice_detail")
    }
}
