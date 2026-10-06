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
        val today = logicalTodayKey(clock)
        transactionRunner.run {
            tasks.forEach { task ->
                taskDao.insertIfAbsent(
                    TaskEntity(
                        id = task.id,
                        title = context.getString(task.title.res),
                        memo = task.memo?.let { context.getString(it.res) },
                        importance = IMPORTANCE_LOW,
                        estimatedMinutes = task.estimatedMinutes,
                        // 할 일 탭은 planned_for 가 없는 상위 행을 읽고, 하위 행은 날짜를 보지 않고 부모 id로 묶는다.
                        plannedFor = if (task.parentId == null) null else today,
                        parentId = task.parentId,
                        sortOrder = taskDao.nextSortOrder(task.parentId),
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
        SampleTaskText.SPLIT_STEP_1 -> R.string.login_sample_split_step_1
        SampleTaskText.SPLIT_STEP_2 -> R.string.login_sample_split_step_2
        SampleTaskText.SPLIT_STEP_3 -> R.string.login_sample_split_step_3
        SampleTaskText.REMINDER_TITLE -> R.string.login_sample_reminder_title
        SampleTaskText.WIDGET_TITLE -> R.string.login_sample_widget_title
        SampleTaskText.WIDGET_MEMO -> R.string.login_sample_widget_memo
    }
