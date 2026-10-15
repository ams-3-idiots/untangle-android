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
        val SAMPLE_TASKS = listOf(
            SampleTask("sample-split", SampleTaskText.SPLIT_TITLE, estimatedMinutes = 10),
            SampleTask("sample-swipe", SampleTaskText.SWIPE_TITLE, estimatedMinutes = 5),
            SampleTask(
                "sample-widget",
                SampleTaskText.WIDGET_TITLE,
                estimatedMinutes = 15,
                memo = SampleTaskText.WIDGET_MEMO,
            ),
            SampleTask("sample-bulk-delete", SampleTaskText.BULK_DELETE_TITLE, estimatedMinutes = 5),
        )
    }
}
