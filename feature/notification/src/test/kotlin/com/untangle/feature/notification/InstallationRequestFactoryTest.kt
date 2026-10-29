package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstallationRequestFactoryTest {

    @Test
    fun `설치 등록 본문의 capabilities 에 personal_notice_v1 을 싣는다`() {
        val request = InstallationRequestFactory(RuntimeEnvironment.getApplication()).create("fcm-token")

        assertThat(request.capabilities).containsExactly("personal_notice_v1")
    }
}
