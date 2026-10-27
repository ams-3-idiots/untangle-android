package com.untangle.feature.todo

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.Source
import com.untangle.core.deeplink.TodoLinks
import com.untangle.core.deeplink.WidgetKind
import com.untangle.core.navigation.request.newRequestId
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.api.TodoRequest
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface TodoLink {
    @Serializable
    data object Home : TodoLink

    @Serializable
    data object Add : TodoLink
}

@Singleton
internal class TodoEntryLinks @Inject constructor() : TodoLinks, EntryLinkHandler {

    private val routes: List<Pair<String, UriDeepLinkMatcher<TodoLink>>> = listOf(
        route(HOME, TodoLink.Home.serializer()),
        route(ADD, TodoLink.Add.serializer()),
    )

    override val patterns: List<String> = routes.map { it.first }

    override fun home(source: Source.Widget): Uri = link(HOME, source)

    override fun add(source: Source.Widget): Uri = link(ADD, source)

    override fun match(uri: Uri): NavKey? {
        val request = DeepLinkRequest(uri)
        val link = routes.mapNotNull { (_, matcher) -> matcher.match(request) }
            .maxWithOrNull { a, b -> a.compareTo(b) }
            ?.key ?: return null
        val source = widgetSourceOf(uri)
        return TodoNavKey(
            when (link) {
                TodoLink.Home -> TodoRequest.ShowHome(id = newRequestId(), source = source)
                TodoLink.Add -> TodoRequest.Add(id = newRequestId(), source = source)
            },
        )
    }

    private fun link(path: String, source: Source.Widget): Uri =
        path.toUri().buildUpon().apply {
            appendQueryParameter(SOURCE, source.value)
            source.remainingCount?.let { appendQueryParameter(REMAINING, it.toString()) }
            appendQueryParameter(WIDGET_KIND, source.kind.wire)
        }.build()

    // MainActivity 가 외부 앱에도 열려 있어 source 에 임의 값이 온다. 종류가 빠졌거나 목록 밖이면 출처를 모르는 링크로 읽어 목적지만 연다.
    private fun widgetSourceOf(uri: Uri): Source.Widget? {
        val kind = uri.getQueryParameter(WIDGET_KIND)?.let(WidgetKind::fromWire) ?: return null
        return Source.Widget(uri.getQueryParameter(REMAINING)?.toIntOrNull(), kind)
            .takeIf { it.value == uri.getQueryParameter(SOURCE) }
    }

    private fun <T : TodoLink> route(pattern: String, serializer: KSerializer<T>) =
        pattern to UriDeepLinkMatcher(DeepLinkUri(pattern), serializer)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TodoEntryLinkModule {
    @Binds
    fun todoLinks(impl: TodoEntryLinks): TodoLinks

    @Binds
    @IntoSet
    fun todoEntryLinkHandler(impl: TodoEntryLinks): EntryLinkHandler
}

private const val SCHEME = "untangle"
private const val HOME = "$SCHEME://todo"
private const val ADD = "$SCHEME://todo/tasks/add"

// source 와 진입 값은 패턴에 적지 않고 URI 원문에서 읽는다 — 패턴에 적은 파라미터는 링크 타입의 필드가 되고, 기본값 없는 필드는 빠진 링크가 맞지 않는다.
private const val SOURCE = "source"
private const val REMAINING = "remaining"
private const val WIDGET_KIND = "widget_kind"
