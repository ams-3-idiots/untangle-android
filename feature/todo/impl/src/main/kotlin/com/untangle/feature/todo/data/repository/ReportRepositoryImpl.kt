package com.untangle.feature.todo.data.repository

import com.untangle.core.common.time.logicalToday
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import com.untangle.feature.todo.data.local.TodoPreferencesDataSource
import com.untangle.feature.todo.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.todo.data.remote.dto.ReportRequest
import com.untangle.feature.todo.domain.repository.ReportRepository
import com.untangle.feature.todo.domain.repository.ReportRepository.Companion.CONTENT_PREFIX
import com.untangle.feature.todo.domain.repository.ReportRepository.Companion.MAX_INPUT_LENGTH
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

internal class ReportRepositoryImpl internal constructor(
    private val dao: TaskDao,
    private val preferences: TodoPreferencesDataSource,
    private val install: InstallPreferencesDataSource,
    private val remote: ReportRemoteDataSource,
    private val clock: Clock,
) : ReportRepository {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(
        dao: TaskDao,
        preferences: TodoPreferencesDataSource,
        install: InstallPreferencesDataSource,
        remote: ReportRemoteDataSource,
    ) : this(dao, preferences, install, remote, Clock.systemDefaultZone())

    /** 읽지 못한 행은 건너뛴다 — 한 행이 전체 판정을 죽이지 않는다. */
    override suspend fun hasCreatedTodayAndOnAnotherDay(): Boolean {
        val days = dao.getCreatedAtStamps().mapNotNullTo(mutableSetOf()) { stamp ->
            runCatching { logicalToday(Clock.fixed(Instant.parse(stamp), clock.zone)) }.getOrNull()
        }
        return logicalToday(clock) in days && days.size >= 2
    }

    override suspend fun isAskAllowed(): Boolean {
        val today = logicalToday(clock)
        if (preferences.feedbackPromptClosed.first()) return false
        // 시드한 날(설치 당일)은 건너뛴다 — 방금 시작한 사람에게 불편했던 점을 물을 수 없고,
        // 설명용 할 일이 그날의 생성 기록으로 잡혀 판정만으로는 걸러지지 않는다.
        if (install.sampleSeededDay.first() == today.toString()) return false
        val day = preferences.feedbackPromptDay.first() ?: return true
        val last = runCatching { LocalDate.parse(day) }.getOrNull() ?: return true
        return !last.plusDays(REASK_DAYS).isAfter(today)
    }

    override suspend fun markAsked() {
        if (preferences.feedbackPromptDay.first() != null) {
            preferences.setFeedbackPromptClosed()
        }
        preferences.setFeedbackPromptDay(logicalToday(clock).toString())
    }

    /** 빈 입력은 보내지 않고 거절한다. */
    override suspend fun send(text: String) {
        val body = text.trim()
        require(body.isNotEmpty()) { "blank feedback" }
        remote.submitReport(
            ReportRequest(
                sessionId = null,
                sessionText = null,
                reportType = REPORT_TYPE,
                content = CONTENT_PREFIX + body.take(MAX_INPUT_LENGTH),
            ),
        )
        preferences.setFeedbackPromptClosed()
    }

    private companion object {
        const val REASK_DAYS = 14L
        const val REPORT_TYPE = "OTHER"
    }
}
