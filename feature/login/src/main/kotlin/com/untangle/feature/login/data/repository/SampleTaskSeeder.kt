package com.untangle.feature.login.data.repository

import android.content.Context
import androidx.annotation.StringRes
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import com.untangle.feature.login.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/** `feature:todo`가 새 할 일에 주는 값과 같다(`tasks.importance` LOW). */
private const val IMPORTANCE_LOW = 3

internal class SampleTaskSeeder internal constructor(
    private val taskDao: TaskDao,
    private val transactionRunner: TransactionRunner,
    private val install: InstallPreferencesDataSource,
    private val context: Context,
    private val clock: Clock,
) {

    @Inject
    constructor(
        taskDao: TaskDao,
        transactionRunner: TransactionRunner,
        install: InstallPreferencesDataSource,
        @ApplicationContext context: Context,
    ) : this(taskDao, transactionRunner, install, context, Clock.systemDefaultZone())

    suspend fun seed() {
        val now = Instant.now(clock).toUtcIsoMillis()
        val today = logicalTodayKey(clock)
        // 삽입이 실패해도 사용자가 직접 만든 첫 할 일은 완료로 세야 하므로 먼저 기록한다.
        install.armOnboardingCompletion(now, today)

        suspend fun insert(
            id: String,
            @StringRes title: Int,
            parentId: String? = null,
            estimatedMinutes: Int? = null,
            @StringRes memo: Int? = null,
        ) {
            taskDao.insertIfAbsent(
                TaskEntity(
                    id = id,
                    title = context.getString(title),
                    memo = memo?.let(context::getString),
                    importance = IMPORTANCE_LOW,
                    estimatedMinutes = estimatedMinutes,
                    plannedFor = today,
                    parentId = parentId,
                    sortOrder = taskDao.nextSortOrder(parentId),
                    createdAt = now,
                    updatedAt = now,
                    isSample = true,
                ),
            )
        }

        transactionRunner.run {
            insert(SAMPLE_SPLIT, R.string.login_sample_split_title, estimatedMinutes = 5)
            insert("$SAMPLE_SPLIT-1", R.string.login_sample_split_step_1, parentId = SAMPLE_SPLIT)
            insert("$SAMPLE_SPLIT-2", R.string.login_sample_split_step_2, parentId = SAMPLE_SPLIT)
            insert("$SAMPLE_SPLIT-3", R.string.login_sample_split_step_3, parentId = SAMPLE_SPLIT)
            insert("sample-reminder", R.string.login_sample_reminder_title, estimatedMinutes = 25)
            insert(
                "sample-widget",
                R.string.login_sample_widget_title,
                estimatedMinutes = 1,
                memo = R.string.login_sample_widget_memo,
            )
        }
    }

    private companion object {
        const val SAMPLE_SPLIT = "sample-split"
    }
}
