package com.untangle.app

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingDeepLinkNavigationTest {

    @Test
    fun `처음 시작의 스플래시에서는 보류한 진입을 열지 않는다`() {
        assertThat(canOpenPendingDeepLink(backStack = listOf(SplashRoute))).isFalse()
    }

    @Test
    fun `로그인 화면에서는 보류한 진입을 열지 않는다`() {
        assertThat(canOpenPendingDeepLink(backStack = listOf(LoginRoute))).isFalse()
    }

    @Test
    fun `복원된 제품 백스택 위에 스플래시가 있으면 보류한 진입을 열지 않는다`() {
        val restoredBackStack = listOf<NavKey>(TodoRoute, SettingsRoute, SplashRoute)

        assertThat(canOpenPendingDeepLink(backStack = restoredBackStack)).isFalse()
    }

    @Test
    fun `복원된 제품 백스택에서 스플래시가 빠지면 보류한 진입을 연다`() {
        val restoredBackStack = listOf<NavKey>(TodoRoute, SettingsRoute)

        assertThat(canOpenPendingDeepLink(backStack = restoredBackStack)).isTrue()
    }

    @Test
    fun `할 일 탭이나 다른 탭이 보이면 보류한 진입을 연다`() {
        assertThat(canOpenPendingDeepLink(backStack = listOf(TodoRoute))).isTrue()
        assertThat(canOpenPendingDeepLink(backStack = listOf(TodoRoute, PlanRoute()))).isTrue()
    }

    @Test
    fun `보류한 진입은 스플래시와 로그인이 빠진 뒤 한 번 열고 소비한다`() {
        val encoded = "untangle://plan?source=widget&remaining=1"
        val destination = PlanRoute()
        val handler = mockk<EntryLinkHandler> {
            every { match(match<Uri> { it.toString() == encoded }) } returns destination
        }
        val backStack = mutableListOf<NavKey>(SplashRoute)
        var pendingDeepLink: String? = encoded
        val opened = mutableListOf<NavKey>()
        val consumed = mutableListOf<String>()
        val evaluate = {
            openPendingDeepLinkIfReady(
                pendingDeepLink = pendingDeepLink,
                backStack = backStack,
                entryLinkHandlers = setOf(handler),
                openFromOutside = opened::add,
                onPendingDeepLinkTaken = { taken ->
                    consumed += taken
                    if (pendingDeepLink == taken) pendingDeepLink = null
                },
            )
        }

        evaluate()
        assertThat(opened).isEmpty()
        assertThat(consumed).isEmpty()

        backStack.clear()
        backStack += LoginRoute
        evaluate()
        assertThat(opened).isEmpty()
        assertThat(consumed).isEmpty()

        backStack.clear()
        backStack += TodoRoute
        evaluate()
        evaluate()

        assertThat(opened).containsExactly(destination)
        assertThat(consumed).containsExactly(encoded)
    }

    @Test
    fun `준비된 백스택에서 새 URI로 바뀌면 각각 연다`() {
        val first = "untangle://plan"
        val second = "untangle://plan/add"
        val firstDestination = PlanRoute()
        val secondDestination = PlanRoute()
        val handler = mockk<EntryLinkHandler> {
            every { match(match<Uri> { it.toString() == first }) } returns firstDestination
            every { match(match<Uri> { it.toString() == second }) } returns secondDestination
        }
        val opened = mutableListOf<NavKey>()
        val consumed = mutableListOf<String>()

        listOf(first, second).forEach { pending ->
            openPendingDeepLinkIfReady(
                pendingDeepLink = pending,
                backStack = listOf(TodoRoute),
                entryLinkHandlers = setOf(handler),
                openFromOutside = opened::add,
                onPendingDeepLinkTaken = consumed::add,
            )
        }

        assertThat(opened).containsExactly(firstDestination, secondDestination).inOrder()
        assertThat(consumed).containsExactly(first, second).inOrder()
    }
}
