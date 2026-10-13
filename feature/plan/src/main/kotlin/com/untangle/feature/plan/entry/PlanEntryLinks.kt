package com.untangle.feature.plan.entry

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.request.PlanRequest
import com.untangle.core.navigation.request.newRequestId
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

    override fun today(source: Source.Widget): Uri = link(TODAY, source)

    override fun add(source: Source.Widget): Uri = link(ADD, source)

    override fun task(taskId: String, isSample: Boolean, source: Source): Uri =
        link(taskPath(taskId), source, isSample)

    override fun alarmUri(taskId: String): Uri = taskPath(taskId).toUri()

    override fun legacyAlarmUri(taskId: String): Uri = LEGACY_REMINDER_TASK.replace("{taskId}", taskId).toUri()

    override fun taskIdOf(uri: Uri): String? = (linkOf(uri) as? PlanLink.Task)?.taskId

    override fun match(uri: Uri): NavKey? {
        val link = linkOf(uri) ?: return null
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

    private fun taskPath(taskId: String): String = TASK.replace("{taskId}", Uri.encode(taskId))

    private fun linkOf(uri: Uri): PlanLink? {
        val request = DeepLinkRequest(uri)
        return routes.mapNotNull { (_, matcher) -> matcher.match(request) }
            .filterNot { (it.key as? PlanLink.Task)?.taskId?.isBlank() == true }
            .maxWithOrNull { a, b -> a.compareTo(b) }
            ?.key
    }

    private fun link(path: String, source: Source, isSample: Boolean? = null): Uri =
        path.toUri().buildUpon().apply {
            appendQueryParameter(SOURCE, source.value)
            isSample?.let { appendQueryParameter(IS_SAMPLE, it.toString()) }
            when (source) {
                is Source.Widget -> source.remainingCount?.let { appendQueryParameter(REMAINING, it.toString()) }
                is Source.Reminder -> source.reservationId?.let { appendQueryParameter(RESERVATION_ID, it) }
            }
        }.build()

    // MainActivity 가 외부 앱에도 열려 있어 source 에 임의 값이 온다 — 그 출처가 만드는 링크에만 진입 값을 싣지 않으면 출처 집계가 틀어진다.
    private fun sourceOf(uri: Uri, link: PlanLink): Source? {
        val widget = Source.Widget(uri.getQueryParameter(REMAINING)?.toIntOrNull())
        val reminder = Source.Reminder(uri.getQueryParameter(RESERVATION_ID))
        val source = when {
            uri.scheme.equals(SCHEME, ignoreCase = true) ->
                listOf(widget, reminder).firstOrNull { it.value == uri.getQueryParameter(SOURCE) }
            uri.scheme.equals(LEGACY_WIDGET_SCHEME, ignoreCase = true) -> widget
            uri.scheme.equals(LEGACY_REMINDER_SCHEME, ignoreCase = true) -> reminder
            else -> null
        }
        return source?.takeIf { it is Source.Widget || link is PlanLink.Task }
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

private const val SCHEME = "untangle"
private const val TODAY = "$SCHEME://plan"
private const val ADD = "$SCHEME://plan/tasks/add"
// 할 일 ID 는 경로에 둔다 — extra 로 옮기면 서로 다른 할 일의 PendingIntent 가 서로를 덮어쓴다.
private const val TASK = "$SCHEME://plan/tasks/{taskId}"

// 이미 게시된 알림과 그려진 위젯이 옛 링크를 들고 있어 계속 받는다.
private const val LEGACY_WIDGET_SCHEME = "untangle-widget"
private const val LEGACY_REMINDER_SCHEME = "untangle-reminder"

private const val LEGACY_WIDGET_HOME = "$LEGACY_WIDGET_SCHEME://home"
private const val LEGACY_WIDGET_ADD = "$LEGACY_WIDGET_SCHEME://add"
private const val LEGACY_WIDGET_TASK = "$LEGACY_WIDGET_SCHEME://task/{taskId}"

// 이 패턴은 matcher 와 legacyAlarmUri 가 함께 쓰며, 옛 알람의 취소·수신을 걷어낼 때까지 남는다.
private const val LEGACY_REMINDER_TASK = "$LEGACY_REMINDER_SCHEME://task/{taskId}"

// source 와 진입 값은 빠진 링크가 있어 패턴에 적지 않고 URI 원문에서 읽는다 — 패턴에 적은 파라미터는 링크 타입의 필드가 되고, 기본값 없는 필드는 빠진 링크가 맞지 않는다.
private const val SOURCE = "source"
private const val REMAINING = "remaining"
private const val RESERVATION_ID = "reservation_id"
private const val IS_SAMPLE = "is_sample"
