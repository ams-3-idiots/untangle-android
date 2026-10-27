package com.untangle.feature.chat.domain.usecase

import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TooManySubtasksException
import com.untangle.feature.chat.domain.repository.ChatRepository
import javax.inject.Inject

/** 서버가 요청 전체를 422로 거절할 목록은 보내지 않는다. */
internal class SendChatUseCase @Inject constructor(
    private val chatRepository: ChatRepository,
) {

    suspend fun sendMessage(sessionId: String, message: String, tasks: List<Task>): ChatResponse =
        checked(tasks) { chatRepository.sendMessage(sessionId, message, tasks) }

    suspend fun submitAnswers(
        sessionId: String,
        questionSetId: String,
        answers: List<QuestionAnswer>,
        tasks: List<Task>,
    ): ChatResponse = checked(tasks) { chatRepository.submitAnswers(sessionId, questionSetId, answers, tasks) }

    private inline fun checked(tasks: List<Task>, send: () -> ChatResponse): ChatResponse {
        tasks.firstOrNull { it.subtasks.size > SUBTASK_LIMIT }?.let { throw TooManySubtasksException(it.title) }
        return send()
    }

    private companion object {
        // 서버가 받는 할 일 하나의 하위 단계 상한이다. `chat_error_too_many_subtasks`의 숫자와 같다.
        const val SUBTASK_LIMIT = 15
    }
}
