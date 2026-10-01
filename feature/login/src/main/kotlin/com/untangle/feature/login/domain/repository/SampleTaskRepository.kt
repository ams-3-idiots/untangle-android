package com.untangle.feature.login.domain.repository

import com.untangle.feature.login.domain.model.SampleTask

internal interface SampleTaskRepository {
    suspend fun armOnboardingCompletion()

    suspend fun insertSampleTasks(tasks: List<SampleTask>)
}
