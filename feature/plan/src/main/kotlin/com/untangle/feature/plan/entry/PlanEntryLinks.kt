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

private const val WIDGET_SCHEME = "untangle-widget"
private const val REMINDER_SCHEME = "untangle-reminder"

private const val WIDGET_HOME = "$WIDGET_SCHEME://home"
private const val WIDGET_ADD = "$WIDGET_SCHEME://add"
// 할 일 ID 는 경로에 둔다 — 이미 게시된 알림·그려진 위젯의 링크 형식이다. extra 로 옮기면 서로 다른 할 일의 PendingIntent 가 서로를 덮어쓴다.
private const val WIDGET_TASK = "$WIDGET_SCHEME://task/{taskId}"
private const val REMINDER_TASK = "$REMINDER_SCHEME://task/{taskId}"

// 진입 값은 빠진 링크가 있어 패턴에 적지 않고 URI 원문에서 읽는다 — 패턴에 적은 파라미터는 링크 타입의 필드가 되고, 기본값 없는 필드는 빠진 링크가 맞지 않는다.
private const val REMAINING = "remaining"
private const val RESERVATION_ID = "reservation_id"
private const val IS_SAMPLE = "is_sample"

@Singleton
internal class PlanEntryLinks @Inject constructor() : PlanLinks, EntryLinkHandler {

    val routes: List<Pair<String, UriDeepLinkMatcher<PlanLink>>> = listOf(
        route(WIDGET_HOME, PlanLink.Today.serializer()),
        route(WIDGET_ADD, PlanLink.Add.serializer()),
        route(WIDGET_TASK, PlanLink.Task.serializer()),
        route(REMINDER_TASK, PlanLink.Task.serializer()),
    )

    override val patterns: List<String> = routes.map { it.first }

    override fun today(source: EntrySource, remainingCount: Int?): Uri = widgetLink(WIDGET_HOME, source, remainingCount)

    override fun add(source: EntrySource, remainingCount: Int?): Uri = widgetLink(WIDGET_ADD, source, remainingCount)

    override fun task(
        taskId: String,
        source: EntrySource,
        isSample: Boolean,
        remainingCount: Int?,
        reservationId: String?,
    ): Uri {
        val pattern = when (source) {
            EntrySource.WIDGET -> WIDGET_TASK
            EntrySource.NOTIFICATION -> REMINDER_TASK
        }
        return link(pattern.replace("{taskId}", Uri.encode(taskId)), remainingCount, reservationId, isSample)
    }

    override fun match(uri: Uri): NavKey? {
        val request = DeepLinkRequest(uri)
        val link = routes.mapNotNull { (_, matcher) -> matcher.match(request) }
            .filterNot { (it.key as? PlanLink.Task)?.taskId?.isBlank() == true }
            .maxWithOrNull { a, b -> a.compareTo(b) }
            ?.key ?: return null
        val source = sourceOf(uri)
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
        return link(pattern, remainingCount = remainingCount)
    }

    private fun link(
        path: String,
        remainingCount: Int? = null,
        reservationId: String? = null,
        isSample: Boolean? = null,
    ): Uri = path.toUri().buildUpon().apply {
        remainingCount?.let { appendQueryParameter(REMAINING, it.toString()) }
        reservationId?.let { appendQueryParameter(RESERVATION_ID, it) }
        isSample?.let { appendQueryParameter(IS_SAMPLE, it.toString()) }
    }.build()

    private fun sourceOf(uri: Uri): Source? = when {
        uri.scheme.equals(WIDGET_SCHEME, ignoreCase = true) ->
            Source.Widget(uri.getQueryParameter(REMAINING)?.toIntOrNull())
        uri.scheme.equals(REMINDER_SCHEME, ignoreCase = true) ->
            Source.Reminder(uri.getQueryParameter(RESERVATION_ID))
        else -> null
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
