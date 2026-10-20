package com.untangle.app.ui

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.feature.plan.api.PlanNavKey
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
    fun `보류한 진입은 시작 전 화면이 빠진 뒤 한 번 열고 소비한다`() {
        val encoded = "untangle://plan?source=widget&remaining=1"
        val destination = PlanNavKey()
        val handler = mockk<EntryLinkHandler> {
            every { match(match<Uri> { it.toString() == encoded }) } returns destination
        }
        var isProductScreen = false
        var pendingDeepLink: String? = encoded
        val opened = mutableListOf<NavKey>()
        val consumed = mutableListOf<String>()
        val evaluate = {
            openPendingDeepLinkIfReady(
                pendingDeepLink = pendingDeepLink,
                isProductScreen = isProductScreen,
                entryLinkHandlers = setOf(handler),
                navigate = opened::add,
                onPendingDeepLinkTaken = { taken ->
                    consumed += taken
                    if (pendingDeepLink == taken) pendingDeepLink = null
                },
            )
        }

        evaluate()
        assertThat(opened).isEmpty()
        assertThat(consumed).isEmpty()

        isProductScreen = true
        evaluate()
        evaluate()

        assertThat(opened).containsExactly(destination)
        assertThat(consumed).containsExactly(encoded)
    }

    @Test
    fun `제품 화면에서 새 URI로 바뀌면 각각 연다`() {
        val first = "untangle://plan"
        val second = "untangle://plan/add"
        val firstDestination = PlanNavKey()
        val secondDestination = PlanNavKey()
        val handler = mockk<EntryLinkHandler> {
            every { match(match<Uri> { it.toString() == first }) } returns firstDestination
            every { match(match<Uri> { it.toString() == second }) } returns secondDestination
        }
        val opened = mutableListOf<NavKey>()
        val consumed = mutableListOf<String>()

        listOf(first, second).forEach { pending ->
            openPendingDeepLinkIfReady(
                pendingDeepLink = pending,
                isProductScreen = true,
                entryLinkHandlers = setOf(handler),
                navigate = opened::add,
                onPendingDeepLinkTaken = consumed::add,
            )
        }

        assertThat(opened).containsExactly(firstDestination, secondDestination).inOrder()
        assertThat(consumed).containsExactly(first, second).inOrder()
    }
}
