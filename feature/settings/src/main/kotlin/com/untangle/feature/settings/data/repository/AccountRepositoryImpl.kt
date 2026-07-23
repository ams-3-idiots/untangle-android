package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import java.io.IOException
import javax.inject.Inject

/**
 * `DELETE me` + 성공 시에만 로컬 wipe. `runCatching`이 단일 에러 번역 지점(3계열 → `false`) —
 * **실패 시 로컬 무변경**: 계정이 서버에 살아 있는데 기기만 비우면 복구 불가.
 * wipe 순서는 Room → 세션 → user prefs 고정 — 세션을 먼저 비우면 게이트가 즉시 로그인 화면으로
 * 바뀌어 남은 wipe가 화면 전환과 경합한다(로그아웃의 session→user 순서와 목적이 다르다).
 * 계약 정본: feature/settings/CLAUDE.md · 동작 고정: AccountRepositoryImplTest.
 */
internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val taskDao: TaskDao,
    private val sessionPreferences: SessionPreferencesDataSource,
    private val userPreferences: UserPreferencesDataSource,
) : AccountRepository {

    override suspend fun deleteAccount(): Boolean =
        runCatching {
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
     * 각 단계 개별 `runCatching`: 서버 계정은 이미 사라져 되돌릴 수 없다 — 한 단계가 던지면
     * ① 뒤따르는 세션 clear가 스킵돼 죽은 토큰에 갇히고 ② `onSuccess` 안이라 예외가
     * `viewModelScope`까지 올라가 크래시가 된다. 실패는 로그만, 반환은 여전히 true.
     */
    private suspend fun wipeLocalData() {
        runCatching { taskDao.deleteAll() }
            .onFailure { Log.w(TAG, "local task wipe failed — account is already deleted", it) }
        runCatching { sessionPreferences.clear() }
            .onFailure { Log.w(TAG, "session clear failed — account is already deleted", it) }
        runCatching { userPreferences.clear() }
            .onFailure { Log.w(TAG, "user prefs clear failed — account is already deleted", it) }
    }

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
