package com.untangle.feature.widget.presentation.shortcut

import com.untangle.core.deeplink.ChatLinks
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.widget.domain.model.WidgetKind
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class ShortcutWidgetTest {

    private val planLinks = mockk<PlanLinks>(relaxed = true)
    private val chatLinks = mockk<ChatLinks>(relaxed = true)

    @Test
    fun addWidget_opensTodayAdd_withItsKind_andNoRemainingCount() {
        AddShortcutWidget().link(planLinks, chatLinks)

        verify(exactly = 1) { planLinks.add(Source.Widget(remainingCount = null, kind = WidgetKind.Add.wire)) }
        verify(exactly = 0) { chatLinks.voice(any()) }
    }

    @Test
    fun voiceWidget_opensChatListening_withItsKind_andNoRemainingCount() {
        VoiceShortcutWidget().link(planLinks, chatLinks)

        verify(exactly = 1) { chatLinks.voice(Source.Widget(remainingCount = null, kind = WidgetKind.Voice.wire)) }
        verify(exactly = 0) { planLinks.add(any()) }
    }
}
