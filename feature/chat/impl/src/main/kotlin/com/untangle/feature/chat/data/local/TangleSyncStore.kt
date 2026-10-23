package com.untangle.feature.chat.data.local

import android.content.Context
import androidx.core.content.edit
import com.untangle.feature.chat.data.remote.dto.TangleProposalResultDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 탱글 동기화의 앱 쪽 기록 — 마지막으로 보낸 `updated_at`(이보다 뒤에 바뀐 상위 항목만 다시 보낸다)과,
 * 서버가 확인하기 전까지 보관하는 제안 처리 결과. 계정이 바뀌면 [clear]로 함께 비운다([ChatHistoryCleaner]).
 */
@Singleton
internal class TangleSyncStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 한 번도 보내지 않았으면 빈 문자열 — 모든 `updated_at`이 이보다 뒤라 전부 보낸다. */
    var watermark: String
        get() = prefs.getString(KEY_WATERMARK, null).orEmpty()
        set(value) = prefs.edit { putString(KEY_WATERMARK, value) }

    fun pendingResults(): List<TangleProposalResultDto> =
        prefs.getString(KEY_PENDING_RESULTS, null)
            ?.let { runCatching { STORE_JSON.decodeFromString(RESULTS_SERIALIZER, it) }.getOrNull() }
            .orEmpty()

    /** 같은 제안은 마지막 결과 하나만 남긴다. */
    fun addPendingResult(result: TangleProposalResultDto) {
        val merged = pendingResults().filterNot { it.proposalId == result.proposalId } + result
        prefs.edit { putString(KEY_PENDING_RESULTS, STORE_JSON.encodeToString(RESULTS_SERIALIZER, merged)) }
    }

    /** 서버가 확인한 결과만 지운다 — 보내는 동안 새로 쌓인 결과는 남는다. */
    fun removePendingResults(proposalIds: Set<String>) {
        if (proposalIds.isEmpty()) return
        val remaining = pendingResults().filterNot { it.proposalId in proposalIds }
        prefs.edit { putString(KEY_PENDING_RESULTS, STORE_JSON.encodeToString(RESULTS_SERIALIZER, remaining)) }
    }

    fun clear() {
        prefs.edit { clear() }
    }

    private companion object {
        const val PREFS_NAME = "tangle_sync"
        const val KEY_WATERMARK = "watermark"
        const val KEY_PENDING_RESULTS = "pending_results"
        val RESULTS_SERIALIZER = ListSerializer(TangleProposalResultDto.serializer())
        val STORE_JSON = Json { ignoreUnknownKeys = true }
    }
}
