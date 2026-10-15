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
import com.untangle.feature.login.domain.model.SampleTask
import com.untangle.feature.login.domain.model.SampleTaskText
import com.untangle.feature.login.domain.repository.SampleTaskRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/** `feature:todo`가 새 할 일에 주는 값과 같다(`tasks.importance` LOW). */
private const val IMPORTANCE_LOW = 3

internal class SampleTaskRepositoryImpl internal constructor(
    private val taskDao: TaskDao,
    private val transactionRunner: TransactionRunner,
    private val install: InstallPreferencesDataSource,
    private val context: Context,
    private val clock: Clock,
) : SampleTaskRepository {

    @Inject
    constructor(
        taskDao: TaskDao,
        transactionRunner: TransactionRunner,
        install: InstallPreferencesDataSource,
        @ApplicationContext context: Context,
    ) : this(taskDao, transactionRunner, install, context, Clock.systemDefaultZone())

    override suspend fun armOnboardingCompletion() {
        install.armOnboardingCompletion(Instant.now(clock).toUtcIsoMillis(), logicalTodayKey(clock))
    }

    override suspend fun insertSampleTasks(tasks: List<SampleTask>) {
        val now = Instant.now(clock).toUtcIsoMillis()
        transactionRunner.run {
            tasks.forEach { task ->
                taskDao.insertIfAbsent(
                    TaskEntity(
                        id = task.id,
                        title = context.getString(task.title.res),
                        memo = task.memo?.let { context.getString(it.res) },
                        importance = IMPORTANCE_LOW,
                        estimatedMinutes = task.estimatedMinutes,
                        // 할 일 탭은 planned_for 가 없는 상위 행을 읽는다.
                        plannedFor = null,
                        sortOrder = taskDao.nextSortOrder(null),
                        createdAt = now,
                        updatedAt = now,
                        isSample = true,
                    ),
                )
            }
        }
    }
}

@get:StringRes
private val SampleTaskText.res: Int
    get() = when (this) {
        SampleTaskText.SPLIT_TITLE -> R.string.login_sample_split_title
        SampleTaskText.SWIPE_TITLE -> R.string.login_sample_swipe_title
        SampleTaskText.WIDGET_TITLE -> R.string.login_sample_widget_title
        SampleTaskText.WIDGET_MEMO -> R.string.login_sample_widget_memo
        SampleTaskText.BULK_DELETE_TITLE -> R.string.login_sample_bulk_delete_title
    }
