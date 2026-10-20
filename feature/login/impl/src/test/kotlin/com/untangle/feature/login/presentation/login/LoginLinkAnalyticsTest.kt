package com.untangle.feature.login.presentation.login

import androidx.compose.ui.text.TextLinkStyles
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.login.domain.repository.LoginRepository
import com.untangle.feature.login.domain.usecase.SeedSampleTasksUseCase
import com.untangle.feature.login.presentation.LegalLinks
import com.untangle.feature.login.presentation.component.legalConsentText
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class LoginLinkAnalyticsTest {

    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val loginRepository: LoginRepository = mockk {
        every { isDevSessionAvailable } returns false
    }

    @Test
    fun `고지를 만드는 것만으로는 링크 클릭을 기록하지 않는다`() {
        consentText(openUri = { error("클릭 전에는 열리지 않아야 한다") })

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `약관과 개인정보 링크는 각 콜백을 기록하고 원래 주소를 연다`() {
        val opened = mutableListOf<String>()
        val text = consentText(openUri = { opened += it })
        val links = text.getLinkAnnotations(0, text.length)
        assertThat(links).hasSize(2)

        val terms = links.single { text.text.substring(it.start, it.end) == "서비스 이용약관" }.item
        terms.linkInteractionListener!!.onClick(terms)

        verify(exactly = 1) { analytics.logEvent("login_link_tapped", mapOf("which" to "terms")) }
        verify(exactly = 0) { analytics.logEvent("login_link_tapped", mapOf("which" to "privacy")) }
        assertThat(opened).containsExactly(LegalLinks.TERMS_OF_SERVICE_URL)

        val privacy = links.single { text.text.substring(it.start, it.end) == "개인정보 처리방침" }.item
        privacy.linkInteractionListener!!.onClick(privacy)

        verify(exactly = 1) { analytics.logEvent("login_link_tapped", mapOf("which" to "privacy")) }
        assertThat(opened).containsExactly(LegalLinks.TERMS_OF_SERVICE_URL, LegalLinks.PRIVACY_POLICY_URL).inOrder()
        coVerify(exactly = 0) { loginRepository.startGuestSession() }
        coVerify(exactly = 0) { loginRepository.startDevSession() }
    }

    @Test
    fun `주소를 열 앱이 없어도 탭은 기록하고 Compose 기본 동작처럼 실패를 무시한다`() {
        val text = consentText(openUri = { throw IllegalArgumentException("No activity found") })
        val terms = text.getLinkAnnotations(0, text.length).first().item

        terms.linkInteractionListener!!.onClick(terms)

        verify(exactly = 1) { analytics.logEvent("login_link_tapped", mapOf("which" to "terms")) }
    }

    private fun consentText(openUri: (String) -> Unit) = LoginViewModel(
        loginRepository,
        analytics,
        mockk<SeedSampleTasksUseCase>(),
        mockk<CrashReporter>(),
    ).let { vm ->
        legalConsentText(
            sentence = "만 14세 이상이며 서비스 이용약관 및 개인정보 처리방침에 동의합니다.",
            termsLabel = "서비스 이용약관",
            privacyLabel = "개인정보 처리방침",
            styles = TextLinkStyles(),
            onTermsClick = { vm.handleIntent(LoginContract.Intent.TermsTapped) },
            onPrivacyClick = { vm.handleIntent(LoginContract.Intent.PrivacyTapped) },
            openUri = openUri,
        )
    }
}
