package com.untangle.feature.chat.data.remote.datasource

import android.os.LocaleList
import com.untangle.core.common.time.supportedAppLocale
import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ChatRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatResponseDto
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.service.ChatSessionService
import java.time.ZoneId
import javax.inject.Inject

internal class ChatRemoteDataSource @Inject constructor(
    private val service: ChatSessionService,
) {
    suspend fun createSession(key: String): CreateSessionResponse =
        checkResponse(service.createSession(key))

    suspend fun chat(sessionId: String, body: ChatRequestDto, key: String, taskFlush: String): ChatResponseDto =
        checkResponse(service.chat(sessionId, key, ZoneId.systemDefault().id, appLanguage(), taskFlush, body))

    /**
     * 리소스가 고르는 것과 같은 지원 언어 — 앱별 언어 설정도 기본 LocaleList에 반영된다.
     * 지역 설정 확장(`-u-fw-mon…`)은 떼어 낸다 — 태그가 길어지면 서버가 버려 AI가 옛 앱처럼 한국어로 채운다.
     */
    private fun appLanguage(): String = LocaleList.getDefault().let { locales ->
        supportedAppLocale(List(locales.size()) { locales[it] }).stripExtensions().toLanguageTag()
    }
}
