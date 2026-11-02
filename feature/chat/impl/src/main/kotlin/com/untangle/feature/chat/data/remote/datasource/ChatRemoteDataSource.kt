package com.untangle.feature.chat.data.remote.datasource

import android.content.Context
import com.untangle.core.common.time.appLocale
import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ChatRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatResponseDto
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.service.ChatSessionService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject

internal class ChatRemoteDataSource @Inject constructor(
    private val service: ChatSessionService,
    @ApplicationContext private val context: Context,
) {
    suspend fun createSession(key: String): CreateSessionResponse =
        checkResponse(service.createSession(key))

    suspend fun chat(sessionId: String, body: ChatRequestDto, key: String, taskFlush: String): ChatResponseDto =
        checkResponse(service.chat(sessionId, key, ZoneId.systemDefault().id, appLanguage(), taskFlush, body))

    /**
     * 화면 문구와 같은 앱 언어 — 앱별 언어 설정(시스템 설정 → 앱 → 언어)이 있으면 기기 언어가 아니라 그 값이다.
     * 지역 설정 확장(`-u-fw-mon…`)은 떼어 낸다 — 태그가 길어지면 서버가 버려 AI가 옛 앱처럼 한국어로 채운다.
     */
    private fun appLanguage(): String = context.appLocale().stripExtensions().toLanguageTag()
}
