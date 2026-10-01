package com.untangle.feature.todo.data.repository

import android.util.Log
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalToday
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.todo.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.todo.data.remote.dto.ReportRequest
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.FeedbackRepository.Companion.CONTENT_PREFIX
import com.untangle.feature.todo.domain.repository.FeedbackRepository.Companion.MAX_INPUT_LENGTH
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

internal class FeedbackRepositoryImpl internal constructor(
    private val dao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
    private val install: InstallPreferencesDataSource,
    private val remote: ReportRemoteDataSource,
    private val clock: Clock,
) : FeedbackRepository {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(
        dao: TaskDao,
        userPreferences: UserPreferencesDataSource,
        install: InstallPreferencesDataSource,
        remote: ReportRemoteDataSource,
    ) : this(dao, userPreferences, install, remote, Clock.systemDefaultZone())

    /**
     * 스탬프는 UTC지만 판정 축은 로컬 04시 경계다 — 시계를 그 순간에 고정해 `logicalToday`의 경계를
     * 그대로 재사용한다. 읽지 못한 행은 건너뛴다(한 행이 전체 판정을 죽이지 않는다).
     */
    override suspend fun hasCreatedTodayAndOnAnotherDay(): Boolean {
        val days = dao.getCreatedAtStamps().mapNotNullTo(mutableSetOf()) { stamp ->
            runCatching { logicalToday(Clock.fixed(Instant.parse(stamp), clock.zone)) }.getOrNull()
        }
        return logicalToday(clock) in days && days.size >= 2
    }

    override suspend fun isAskAllowed(): Boolean {
        val today = logicalToday(clock)
        if (userPreferences.feedbackPromptClosed.first()) return false
        // 시드한 날(설치 당일)은 건너뛴다 — 방금 시작한 사람에게 불편했던 점을 물을 수 없고,
        // 설명용 할 일이 그날의 생성 기록으로 잡혀 판정만으로는 걸러지지 않는다.
        if (install.sampleSeededDay.first() == today.toString()) return false
        val day = userPreferences.feedbackPromptDay.first() ?: return true
        val last = runCatching { LocalDate.parse(day) }.getOrNull() ?: return true
        return !last.plusDays(REASK_DAYS).isAfter(today)
    }

    override suspend fun markAsked() {
        if (userPreferences.feedbackPromptDay.first() != null) {
            userPreferences.setFeedbackPromptClosed()
        }
        userPreferences.setFeedbackPromptDay(logicalToday(clock).toString())
    }

    /** `runCatching` 3계열이 `false`로 수렴한다. 빈 입력은 전송조차 하지 않는다. */
    override suspend fun send(text: String): Boolean {
        val body = text.trim()
        if (body.isEmpty()) return false
        return runCatchingCancellable {
            remote.submitReport(
                ReportRequest(
                    sessionId = null,
                    sessionText = null,
                    reportType = REPORT_TYPE,
                    content = CONTENT_PREFIX + body.take(MAX_INPUT_LENGTH),
                ),
            )
        }.fold(
            onSuccess = {
                userPreferences.setFeedbackPromptClosed()
                true
            },
            onFailure = { e ->
                when (e) {
                    is HttpResponseException ->
                        Log.w(TAG, "feedback rejected by server (${e.rawCode}) ${e.errorRequestUrl}", e)
                    is IOException ->
                        Log.w(TAG, "feedback failed — offline/transport", e)
                    else ->
                        Log.w(TAG, "feedback failed — unexpected", e)
                }
                false
            },
        )
    }

    private companion object {
        const val REASK_DAYS = 14L
        const val REPORT_TYPE = "OTHER"
        const val TAG = "UntangleFeedback"
    }
}
