package com.untangle.feature.todo.domain.repository

import java.time.LocalDate

internal interface FeedbackRepository {

    /** 할 일이 생성된 논리적 날짜들(중복 포함, 삭제행 포함). */
    suspend fun createdDays(): List<LocalDate>

    suspend fun isPromptAllowed(today: LocalDate): Boolean

    /** 띄우기 직전 호출. 이미 한 번 띄운 적이 있으면(=두 번째) 이번이 마지막이므로 종결도 함께 박는다. */
    suspend fun markPrompted(today: LocalDate)

    /** 성공 시 종결 마커까지 박는다. */
    suspend fun send(text: String): Boolean

    companion object {
        /** 설정 진입의 `기타` 신고와 같은 엔드포인트를 쓰므로 본문 앞에 경로 표식을 붙인다. */
        const val CONTENT_PREFIX = "intent: "

        /** 서버 `content` 상한 2000자를 접두 포함으로 지킨다 — 입력 필드가 이 값으로 자른다. */
        const val MAX_INPUT_LENGTH = 2000 - CONTENT_PREFIX.length
    }
}
