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
 * [AccountRepository] implementation (#150). Calls `DELETE me` through the remote seam and, when
 * the server accepts it, erases the on-device footprint of the account.
 *
 * `runCatching` is the **single** transport-error translation point (contract §4-B, TEA-250):
 * the three failure families — `HttpResponseException` (non-2xx), `IOException` (offline), and
 * any other throwable — are all logged distinctly but collapse to `false`, since the settings UX
 * only shows a generic failure snackbar. A failure deliberately leaves local data intact: the
 * account still exists server-side, so a device-only wipe would strand the user.
 *
 * The local wipe composes the datasources directly (contract §1.6 — a feature Repository is what
 * combines local DAO / prefs), in a deliberate order:
 *
 *  1. [TaskDao.deleteAll] — Room tasks and subtasks (hard delete, the documented soft-delete
 *     exception; see the DAO's KDoc),
 *  2. [SessionPreferencesDataSource.clear] — auth tokens,
 *  3. [UserPreferencesDataSource.clear] — name / onboarding progress.
 *
 * 세션을 **먼저** 비우면 그 순간 로그인 게이트가 로그인 화면으로 바뀌어, 남은 wipe가 화면 전환과
 * 경합한다(그 사이 홈이 지워지는 과정이 스쳐 보이거나 관찰자가 부분 상태를 읽는다). Room을 먼저
 * 지우면 사용자에게 보이는 상태 변화는 **마지막 세션 clear 한 번**뿐이다. 로그아웃 경로
 * ([com.untangle.feature.settings.presentation.SettingsViewModel])의 session→user 순서와도
 * 정합한다 — 그쪽은 반대로 세션을 먼저 비워 "인증됨 ∧ 이름 없음" 창을 피하는 것이 목적이고,
 * 여기서는 그 창이 세션 clear 뒤에 열리지 않도록 로컬 데이터를 앞세운다.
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

    /** Erases every on-device trace of the account. Order matters — see the class KDoc. */
    private suspend fun wipeLocalData() {
        taskDao.deleteAll()
        sessionPreferences.clear()
        userPreferences.clear()
    }

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
