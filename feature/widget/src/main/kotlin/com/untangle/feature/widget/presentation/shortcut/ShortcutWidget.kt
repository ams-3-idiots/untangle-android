package com.untangle.feature.widget.presentation.shortcut

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import com.untangle.core.deeplink.ChatLinks
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.core.designsystem.R as DesignSystemR
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.presentation.designsystem.WidgetColors
import com.untangle.feature.widget.presentation.util.openApp

internal sealed class ShortcutWidget(
    val kind: WidgetKind,
    @param:DrawableRes private val icon: Int,
    @param:StringRes private val label: Int,
) : GlanceAppWidget() {

    abstract fun link(planLinks: PlanLinks, chatLinks: ChatLinks): Uri

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        val link = link(entryPoint.planLinks(), entryPoint.chatLinks())
        provideContent { Content(link) }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val entryPoint = context.widgetEntryPoint()
        val link = link(entryPoint.planLinks(), entryPoint.chatLinks())
        provideContent { Content(link) }
    }

    @Composable
    private fun Content(link: Uri) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(
                    ImageProvider(R.drawable.widget_shortcut_background),
                    colorFilter = ColorFilter.tint(WidgetColors.surface),
                )
                .clickable(openApp(link)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = LocalContext.current.getString(label),
                colorFilter = ColorFilter.tint(WidgetColors.accent),
                modifier = GlanceModifier.size(32.dp),
            )
        }
    }
}

internal class AddShortcutWidget :
    ShortcutWidget(WidgetKind.Add, DesignSystemR.drawable.ic_untangle_plus, R.string.widget_cd_add) {
    override fun link(planLinks: PlanLinks, chatLinks: ChatLinks) = planLinks.add(Source.Widget(null, kind.wire))
}

internal class VoiceShortcutWidget :
    ShortcutWidget(WidgetKind.Voice, DesignSystemR.drawable.ic_untangle_mic, R.string.widget_cd_voice) {
    override fun link(planLinks: PlanLinks, chatLinks: ChatLinks) = chatLinks.voice(Source.Widget(null, kind.wire))
}

internal sealed class ShortcutWidgetReceiver(override val glanceAppWidget: ShortcutWidget) : GlanceAppWidgetReceiver() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().widgetUpdates().onFirstAttached(glanceAppWidget.kind)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.widgetEntryPoint().widgetUpdates().onDetached(glanceAppWidget.kind)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().widgetUpdates().onLastDetached(glanceAppWidget.kind)
    }
}

internal class AddShortcutWidgetReceiver : ShortcutWidgetReceiver(AddShortcutWidget())

internal class VoiceShortcutWidgetReceiver : ShortcutWidgetReceiver(VoiceShortcutWidget())
