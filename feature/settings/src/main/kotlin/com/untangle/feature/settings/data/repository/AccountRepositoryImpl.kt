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
        // 취소는 실패 계열이 아니다 — `false`(=서버가 거절했다, 로컬 무변경)로 접으면 서버가 이미
        // 삭제를 처리한 경우까지 "거절"로 보고된다. 취소는 그대로 전파한다.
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
     * 순서 고정: 세션 먼저 — 역순이면 "인증됨 ∧ 이름 없음" 창이 생겨 게이트가 온보딩 화면을
     * 스쳐 지나간다(§3-A 로그아웃 seam). 계정 삭제 wipe는 목적이 달라 Room-먼저 순서를 쓴다.
     *
     * 취소 밖에서 도는 이유는 wipe와 같다 — 세션 clear가 게이트를 뒤집어 이 호출의 스코프를
     * 걷어내므로, 취소 가능한 자리면 첫 clear가 두 번째를 잘라내 이름·온보딩 플래그가 로그아웃을
     * 살아남는다. prefs 쓰기는 손상·IO로 던지는데 한 쪽 실패가 다른 쪽까지 막아선 안 되고,
     * 예외가 호출부까지 올라가면 사용자는 로그인된 채로 앱이 죽는다. 실패는 로그만.
     */
    override suspend fun logout() {
        withContext(NonCancellable) {
            runCatchingCancellable { sessionPreferences.clear() }
                .onFailure { Log.w(TAG, "logout: session clear failed", it) }
            runCatchingCancellable { userPreferences.clear() }
                .onFailure { Log.w(TAG, "logout: user prefs clear failed", it) }
        }
    }

    /**
     * 서버 계정은 이미 사라져 되돌릴 수 없는 구간이라 **취소 밖에서** 돈다: 세션 clear가 로그인
     * 게이트를 뒤집어 이 화면의 엔트리와 그 스코프를 걷어내므로, 취소 가능한 자리면 세션 clear가
     * 자기 뒤의 user prefs clear를 잘라낸다(이름·온보딩 플래그 잔존).
     *
     * 각 단계 개별 `runCatching`: 한 단계가 던지면 뒤따르는 세션 clear가 스킵돼 죽은 토큰에
     * 갇히고, `onSuccess` 안이라 예외가 호출부까지 올라가 크래시가 된다. 실패는 로그만,
     * 반환은 여전히 true.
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
