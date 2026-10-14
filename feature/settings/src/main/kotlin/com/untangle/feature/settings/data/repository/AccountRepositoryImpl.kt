package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.FocusRecordDao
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
    private val focusRecordDao: FocusRecordDao,
    private val tokenManager: TokenManager,
    private val userPreferences: UserPreferencesDataSource,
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
     * 서버 계정이 이미 사라진 되돌릴 수 없는 구간이라 **취소 밖에서** 돈다 — 취소 가능한 자리면
     * 세션 clear를 관찰한 app이 Login으로 이동해 Settings 엔트리와 ViewModel scope를 제거한다. 단계별 개별
     * `runCatching`인 이유는 Room이 던지면 뒤의 세션 clear가 스킵돼 죽은 토큰에 갇히고,
     * `onSuccess` 안이라 예외가 호출부까지 올라가 크래시가 되기 때문.
     */
    private suspend fun wipeLocalData() = withContext(NonCancellable) {
        runCatching { taskDao.deleteAll() }
            .onFailure { Log.w(TAG, "local task wipe failed — account is already deleted", it) }
        // 초기화 문구가 약속한 범위에 집중 기록도 든다 — 남기면 초기화한 사용자가 새 계정에서
        // 이전 계정의 계측을 만든다. 외래 키가 업로드 확인 표식도 함께 지운다.
        runCatching { focusRecordDao.deleteAll() }
            .onFailure { Log.w(TAG, "local focus record wipe failed — account is already deleted", it) }
        // 세션보다 먼저 — `forgetSession()`은 계정 키를 지우지 않고, 세션이 사라지면 이 경로를 다시 돌
        // 기회가 없다.
        runCatching { userPreferences.clearFeedbackPrompt() }
            .onFailure { Log.w(TAG, "feedback prompt wipe failed — account is already deleted", it) }
        runCatching { userPreferences.clearPlanAnytimeCollapsed() }
            .onFailure { Log.w(TAG, "plan collapse wipe failed — account is already deleted", it) }
        runCatching { userPreferences.clearTodoDoneHidden() }
            .onFailure { Log.w(TAG, "todo done-hidden wipe failed — account is already deleted", it) }
        // 폐기는 하지 않는다 — 서버 세션이 계정과 함께 이미 사라졌다.
        runCatching { tokenManager.forgetSession() }
            .onFailure { Log.w(TAG, "session forget failed — account is already deleted", it) }
    }

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
