package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/**
 * 로컬 wipe는 **서버가 성공했을 때만** — 계정이 서버에 살아 있는데 기기만 비우면 복구 불가라
 * 실패 시(3계열 → `false`) 로컬은 무변경이다. 계약 정본: feature/settings/CLAUDE.md.
 */
internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val taskDao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
    private val tokenManager: TokenManager,
) : AccountRepository {

    override suspend fun deleteAccount(): Boolean =
        // 취소를 `false`(=서버가 거절했다)로 접으면 서버가 이미 삭제한 경우까지 "거절"이 된다.
        runCatchingCancellable {
            remote.deleteAccount()
        }.fold(
            onSuccess = {
                wipeLocalData()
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

    /**
     * **언제** 로그아웃할지는 이 화면이 정하고, **어떻게**(서버 세션 폐기 → 로컬 clear)는
     * `:core:auth`가 안다 — 폐기가 refresh 토큰을 필요로 하는데 그 토큰은 이 피처에 노출되지
     * 않는다. 순서·best-effort·취소 불가는 [TokenManager.signOut] 계약이다.
     *
     * 여기서 한 번 더 감싸는 이유는 그 안의 prefs 쓰기가 손상·IO로 던질 수 있어서다 — 호출부인
     * `viewModelScope`엔 핸들러가 없어 예외가 올라가면 사용자가 로그인된 채로 앱이 죽는다.
     */
    override suspend fun logout() {
        runCatchingCancellable { tokenManager.signOut() }
            .onFailure { Log.w(TAG, "logout: sign-out failed", it) }
    }

    /**
     * 서버 계정이 이미 사라진 되돌릴 수 없는 구간이라 **취소 밖에서** 돈다 — 취소 가능한 자리면
     * prefs clear가 게이트를 뒤집어 자기 뒤를 잘라낸다. 단계별 개별 `runCatching`인 이유는 Room이
     * 던지면 뒤의 prefs clear가 스킵돼 죽은 토큰에 갇히고, `onSuccess` 안이라 예외가 호출부까지
     * 올라가 크래시가 되기 때문.
     */
    private suspend fun wipeLocalData() = withContext(NonCancellable) {
        runCatching { taskDao.deleteAll() }
            .onFailure { Log.w(TAG, "local task wipe failed — account is already deleted", it) }
        // prefs를 직접 비우지 않는다 — 그러면 인메모리 토큰이 남아, DataStore 방출이 도착하기 전까지
        // 게이트는 인증 상태고 대기 중이던 요청에 **삭제된 계정의 Bearer**가 붙는다(그 401이 없는
        // 계정으로 갱신까지 시도한다). 폐기는 하지 않는다 — 서버 세션이 계정과 함께 이미 사라졌다.
        runCatching { tokenManager.forgetSession() }
            .onFailure { Log.w(TAG, "session forget failed — account is already deleted", it) }
    }

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
