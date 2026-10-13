package com.untangle.feature.plan.entry

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.EntrySource
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.navigation.PlanRequest
import com.untangle.core.navigation.PlanRoute
import com.untangle.core.navigation.Source
import com.untangle.core.navigation.newRequestId
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

// 생성자·init 에서 값을 검사하지 않는다 — matcher 는 DeepLinkDecoderException 만 잡아 다른 예외는 앱을 죽인다.
@Serializable
internal sealed interface PlanLink {
    @Serializable
    data object Today : PlanLink

    @Serializable
    data object Add : PlanLink

    @Serializable
    data class Task(val taskId: String) : PlanLink
}

private const val SCHEME = "untangle"
private const val TODAY = "$SCHEME://plan"
// tasks/{taskId} 에도 id "add" 로 맞지만 Navigation 3 이 변수 없는 경로를 앞세워 추가 시트로 해석된다.
private const val ADD = "$SCHEME://plan/tasks/add"
private const val TASK = "$SCHEME://plan/tasks/{taskId}"

// 이미 게시된 알림과 그려진 위젯이 옛 링크를 들고 있어 계속 받는다.
private const val LEGACY_WIDGET_SCHEME = "untangle-widget"
private const val LEGACY_REMINDER_SCHEME = "untangle-reminder"

private const val LEGACY_WIDGET_HOME = "$LEGACY_WIDGET_SCHEME://home"
private const val LEGACY_WIDGET_ADD = "$LEGACY_WIDGET_SCHEME://add"
// 할 일 ID 는 경로에 둔다 — extra 로 옮기면 서로 다른 할 일의 PendingIntent 가 서로를 덮어쓴다.
private const val LEGACY_WIDGET_TASK = "$LEGACY_WIDGET_SCHEME://task/{taskId}"
private const val LEGACY_REMINDER_TASK = "$LEGACY_REMINDER_SCHEME://task/{taskId}"

// source 와 진입 값은 빠진 링크가 있어 패턴에 적지 않고 URI 원문에서 읽는다 — 패턴에 적은 파라미터는 링크 타입의 필드가 되고, 기본값 없는 필드는 빠진 링크가 맞지 않는다.
private const val SOURCE = "source"
private const val REMAINING = "remaining"
private const val RESERVATION_ID = "reservation_id"
private const val IS_SAMPLE = "is_sample"

@Singleton
internal class PlanEntryLinks @Inject constructor() : PlanLinks, EntryLinkHandler {

    val routes: List<Pair<String, UriDeepLinkMatcher<PlanLink>>> = listOf(
        route(TODAY, PlanLink.Today.serializer()),
        route(ADD, PlanLink.Add.serializer()),
        route(TASK, PlanLink.Task.serializer()),
        route(LEGACY_WIDGET_HOME, PlanLink.Today.serializer()),
        route(LEGACY_WIDGET_ADD, PlanLink.Add.serializer()),
        route(LEGACY_WIDGET_TASK, PlanLink.Task.serializer()),
        route(LEGACY_REMINDER_TASK, PlanLink.Task.serializer()),
    )

    override val patterns: List<String> = routes.map { it.first }

    override fun today(source: EntrySource, remainingCount: Int?): Uri = widgetLink(TODAY, source, remainingCount)

    override fun add(source: EntrySource, remainingCount: Int?): Uri = widgetLink(ADD, source, remainingCount)

    override fun task(
        taskId: String,
        source: EntrySource,
        isSample: Boolean,
        remainingCount: Int?,
        reservationId: String?,
    ): Uri = link(TASK.replace("{taskId}", Uri.encode(taskId)), source, isSample, remainingCount, reservationId)

    override fun match(uri: Uri): NavKey? {
        val request = DeepLinkRequest(uri)
        val link = routes.mapNotNull { (_, matcher) -> matcher.match(request) }
            .filterNot { (it.key as? PlanLink.Task)?.taskId?.isBlank() == true }
            .maxWithOrNull { a, b -> a.compareTo(b) }
            ?.key ?: return null
        val source = sourceOf(uri, link)
        return PlanRoute(
            when (link) {
                PlanLink.Today -> PlanRequest.ShowToday(id = newRequestId(), source = source)
                PlanLink.Add -> PlanRequest.AddToday(id = newRequestId(), source = source)
                is PlanLink.Task -> PlanRequest.OpenTask(
                    taskId = link.taskId,
                    id = newRequestId(),
                    isSample = uri.getQueryParameter(IS_SAMPLE) == "true",
                    source = source,
                )
            },
        )
    }

    private fun widgetLink(pattern: String, source: EntrySource, remainingCount: Int?): Uri {
        require(source == EntrySource.WIDGET) { "$source 출처는 $pattern 링크를 발행하지 않는다" }
        return link(pattern, source, remainingCount = remainingCount)
    }

    private fun link(
        path: String,
        source: EntrySource,
        isSample: Boolean? = null,
        remainingCount: Int? = null,
        reservationId: String? = null,
    ): Uri = path.toUri().buildUpon().apply {
        appendQueryParameter(SOURCE, source.value)
        isSample?.let { appendQueryParameter(IS_SAMPLE, it.toString()) }
        remainingCount?.let { appendQueryParameter(REMAINING, it.toString()) }
        reservationId?.let { appendQueryParameter(RESERVATION_ID, it) }
    }.build()

    // 다른 앱도 런처로 임의의 source 를 붙여 보낼 수 있다 — 그 출처가 만드는 링크에만 진입 값을 실어야 출처 집계가 틀어지지 않는다. 모르는 값은 예외 없이 null.
    private fun sourceOf(uri: Uri, link: PlanLink): Source? {
        val entrySource = when {
            uri.scheme.equals(SCHEME, ignoreCase = true) ->
                EntrySource.entries.firstOrNull { it.value == uri.getQueryParameter(SOURCE) }
            uri.scheme.equals(LEGACY_WIDGET_SCHEME, ignoreCase = true) -> EntrySource.WIDGET
            uri.scheme.equals(LEGACY_REMINDER_SCHEME, ignoreCase = true) -> EntrySource.NOTIFICATION
            else -> null
        }
        return when (entrySource) {
            EntrySource.WIDGET -> Source.Widget(uri.getQueryParameter(REMAINING)?.toIntOrNull())
            EntrySource.NOTIFICATION ->
                if (link is PlanLink.Task) Source.Reminder(uri.getQueryParameter(RESERVATION_ID)) else null
            null -> null
        }
    }

    private fun <T : PlanLink> route(pattern: String, serializer: KSerializer<T>) =
        pattern to UriDeepLinkMatcher(DeepLinkUri(pattern), serializer)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PlanEntryLinkModule {
    @Binds
    fun planLinks(impl: PlanEntryLinks): PlanLinks

    @Binds
    @IntoSet
    fun planEntryLinkHandler(impl: PlanEntryLinks): EntryLinkHandler
}
