package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/**
 * 서버가 성공으로 받았을 때만 로컬을 지운다 — **실패 시 로컬 무변경**(계정이 서버에 살아 있는데
 * 기기만 비우면 복구 불가). wipe 순서 Room → 세션 → user prefs 고정: 세션을 먼저 비우면 게이트가
 * 즉시 로그인 화면으로 바뀌어 남은 wipe가 화면 전환과 경합한다.
 */
internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val taskDao: TaskDao,
    private val sessionPreferences: SessionPreferencesDataSource,
    private val userPreferences: UserPreferencesDataSource,
) : AccountRepository {

    override suspend fun deleteAccount(): Boolean =
        // 취소는 실패 계열이 아니다 — `false`(=서버가 거절했다)로 접으면 서버가 이미 삭제를
        // 처리한 경우까지 "거절"로 보고된다.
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
     * 서버 계정이 이미 사라져 되돌릴 수 없는 구간 — **취소 밖에서** 돈다(세션 clear가 게이트를
     * 뒤집어 이 스코프를 걷어내므로, 취소 가능한 자리면 세션 clear가 뒤의 user prefs clear를
     * 잘라낸다). 각 단계 개별 `runCatching`: 한 단계가 던지면 뒤의 세션 clear가 스킵돼 죽은 토큰에
     * 갇히고, 예외가 호출부로 올라가 크래시가 된다.
     */
    private suspend fun wipeLocalData() = withContext(NonCancellable) {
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
