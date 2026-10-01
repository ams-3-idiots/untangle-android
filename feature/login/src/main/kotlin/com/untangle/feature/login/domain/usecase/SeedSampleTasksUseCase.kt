package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.model.SampleTask
import com.untangle.feature.login.domain.model.SampleTaskText
import com.untangle.feature.login.domain.repository.SampleTaskRepository
import javax.inject.Inject

internal class SeedSampleTasksUseCase @Inject constructor(
    private val sampleTaskRepository: SampleTaskRepository,
) {
    suspend operator fun invoke() {
        // 삽입이 실패해도 사용자가 직접 만든 첫 할 일은 완료로 세야 하므로 먼저 기록한다.
        sampleTaskRepository.armOnboardingCompletion()
        sampleTaskRepository.insertSampleTasks(SAMPLE_TASKS)
    }

    private companion object {
        private const val SPLIT_ID = "sample-split"

        val SAMPLE_TASKS = listOf(
            SampleTask(SPLIT_ID, SampleTaskText.SPLIT_TITLE, estimatedMinutes = 5),
            SampleTask("$SPLIT_ID-1", SampleTaskText.SPLIT_STEP_1, parentId = SPLIT_ID),
            SampleTask("$SPLIT_ID-2", SampleTaskText.SPLIT_STEP_2, parentId = SPLIT_ID),
            SampleTask("$SPLIT_ID-3", SampleTaskText.SPLIT_STEP_3, parentId = SPLIT_ID),
            SampleTask("sample-reminder", SampleTaskText.REMINDER_TITLE, estimatedMinutes = 25),
            SampleTask(
                "sample-widget",
                SampleTaskText.WIDGET_TITLE,
                estimatedMinutes = 1,
                memo = SampleTaskText.WIDGET_MEMO,
            ),
        )
    }
}
