package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import java.io.IOException
import javax.inject.Inject

/**
 * 로컬 wipe는 **서버가 성공했을 때만** — 계정이 서버에 살아 있는데 기기만 비우면 복구 불가라
 * 실패 시(3계열 → `false`) 로컬은 무변경이다. 계약 정본: feature/settings/CLAUDE.md.
 */
internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val tokenManager: TokenManager,
) : AccountRepository {

    override suspend fun deleteAccount(): Boolean =
        // 취소를 `false`(=서버가 거절했다)로 접으면 서버가 이미 삭제한 경우까지 "거절"이 된다.
        runCatchingCancellable {
            remote.deleteAccount()
        }.fold(
            onSuccess = {
                // 폐기는 하지 않는다 — 서버 세션이 계정과 함께 이미 사라졌다. 저장소는 세션 폐기가 등록된
                // 삭제로 지운다. 던지면 `onSuccess` 안이라 호출부까지 올라가 크래시가 된다.
                runCatching { tokenManager.forgetSession() }
                    .onFailure { Log.w(TAG, "session forget failed — account is already deleted", it) }
                true
            },
            onFailure = { e ->
                when (e) {
                    is HttpResponseException ->
                        Log.w(TAG, "account deletion rejected by server (${e.rawCode}) ${e.errorRequestUrl}", e)
                    is IOException ->
                        Log.w(TAG, "account deletion failed — offline/transport", e)
                    else ->
                        Log.w(TAG, "account deletion failed — unexpected", e)
                }
                false
            },
        )

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
