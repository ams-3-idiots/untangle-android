package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.UserDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정 수명을 공유하는 키를 **한 파일**(`untangle_user`)에 모은다 — 세션 토큰과 온보딩 상태는
 * 로그아웃에서 늘 함께 사라지므로, 나눠 두면 한쪽만 지우는 경로가 언제든 생길 수 있다. 기기 설정
 * (`untangle_settings`)은 계정보다 오래 살아서 여전히 다른 파일이다.
 *
 * Revisit 마커는 feature:todo 전용이지만 같은 계정 수명을 공유해 여기 둔다.
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * 읽기 [IOException]은 `null`(=로그아웃)로 강등되고, 관찰은 계속돼 [clear]가 인증 게이트에 닿는다.
     *
     * [distinctUntilChanged]는 필수다 — 이 스토어엔 이름·온보딩·Revisit 키가 함께 살아서, 그것들을
     * 쓸 때마다 토큰이 그대로인 방출이 한 번 더 온다. 없으면 세션 관찰자가 무관한 쓰기마다 깨어난다.
     */
    val session: Flow<StoredSession?> = dataStore.dataOrEmpty()
        .map { prefs ->
            val accessToken = prefs[ACCESS_TOKEN].orEmpty()
            val refreshToken = prefs[REFRESH_TOKEN].orEmpty()
            if (accessToken.isBlank() || refreshToken.isBlank()) {
                null
            } else {
                StoredSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    userId = prefs[USER_ID],
                )
            }
        }
        .distinctUntilChanged()

    suspend fun updateSession(session: StoredSession) {
        dataStore.edit { prefs ->
            prefs[ACCESS_TOKEN] = session.accessToken
            prefs[REFRESH_TOKEN] = session.refreshToken
            // Preferences는 null을 담지 못한다 — 부재는 키 제거로 표현한다.
            val userId = session.userId
            if (userId != null) prefs[USER_ID] = userId else prefs.remove(USER_ID)
        }
    }

    /**
     * 토큰만 비운다 — 이름을 아직 세우지 않은 온보딩 이탈처럼 계정 데이터를 지울 이유가 없을 때만
     * 쓴다. 로그아웃·계정 삭제는 [clear]다.
     *
     * [USER_ID]도 **반드시** 함께 지운다 — 남으면 다음 사용자의 이벤트가 이전 사용자에게 붙는다.
     */
    suspend fun clearSession() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
        }
    }

    val userName: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[USER_NAME]?.takeIf { it.isNotBlank() } }
        .distinctUntilChanged()

    suspend fun setUserName(name: String) {
        dataStore.edit { prefs ->
            prefs[USER_NAME] = name
        }
    }

    /**
     * 온보딩 챗을 **한 번 열었는가** — 이름과 달리 "완주"가 아니라 "진입"이 기준이다. 완료를 기준으로
     * 삼으면 완료 조건(AI 호출 성공)이 계속 실패할 때 dismiss 불가 시트에 갇힌다. 강제는 **최초 1회
     * 세션**으로 소진되고, 그 세션을 끝까지 끄는 것은 app의 시트 래치 몫이다.
     *
     * 키 없음/읽기 [IOException] → `false`(새 스토어·손상 시 안전하게 재온보딩).
     */
    val onboardingChatDone: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[ONBOARDING_CHAT_DONE] ?: false }
        .distinctUntilChanged()

    /**
     * 온보딩 챗을 마친 논리적 날짜(`'YYYY-MM-DD'`); null = 아직 마치지 않음. 플래그만으로는
     * "방금 마쳤는지"를 알 수 없어, 온보딩 당일을 건너뛰어야 하는 판정(피드백 요청)이 이 값을 읽는다.
     */
    val onboardingChatDoneDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[ONBOARDING_CHAT_DONE_DAY] }
        .distinctUntilChanged()

    /** 되돌리는 경로는 없고 로그아웃 [clear]만 지운다. */
    suspend fun setOnboardingChatDone() {
        val day = logicalTodayKey()
        dataStore.edit { prefs ->
            prefs[ONBOARDING_CHAT_DONE] = true
            prefs[ONBOARDING_CHAT_DONE_DAY] = day
        }
    }

    /**
     * Revisit 화면을 마지막으로 보여준 논리적 날짜(`'YYYY-MM-DD'`, 04:00 경계). 키 없음/읽기
     * [IOException] → `null`, 즉 조용히 건너뛰는 쪽이 아니라 **표시하는 쪽**으로 degrade 한다.
     */
    val lastRevisitDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_REVISIT_DAY] }
        .distinctUntilChanged()

    suspend fun setLastRevisitDay(day: String) {
        dataStore.edit { prefs ->
            prefs[LAST_REVISIT_DAY] = day
        }
    }

    /** 요청 시트를 마지막으로 띄운 논리적 날짜('YYYY-MM-DD'); null = 아직 띄운 적 없음. */
    val feedbackPromptDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_DAY] }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptDay(day: String) {
        dataStore.edit { prefs ->
            prefs[FEEDBACK_PROMPT_DAY] = day
        }
    }

    /** 종결 마커 — 보냈거나, 두 번째 노출까지 지나갔으면 true. 이후 다시 청하지 않는다. */
    val feedbackPromptClosed: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_CLOSED] ?: false }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptClosed() {
        dataStore.edit { prefs ->
            prefs[FEEDBACK_PROMPT_CLOSED] = true
        }
    }

    /**
     * 계정 수명을 공유하는 키를 한 번의 `edit`으로 비운다 — 토큰과 온보딩 상태가 갈린 중간 상태
     * ("인증됨 ∧ 이름 없음")가 관찰자에게 방출되지 않는다. 재로그인은 재온보딩이다.
     *
     * **[LAST_REVISIT_DAY]는 지우지 않는다.** 그것이 뜻하는 것은 "이 기기에서 오늘 회고를 이미
     * 보여줬다"이고, 회고가 되짚는 할 일(Room)은 로그아웃을 살아남는다 — 마커만 지우면 로그아웃
     * 후 재로그인마다 같은 아침 회고가 다시 재생된다(실측). 계정 삭제는 할 일까지 지우므로 남은
     * 마커가 무해하다(되짚을 기록이 없어 판정이 어차피 Skip이다).
     */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
            prefs.remove(USER_NAME)
            prefs.remove(ONBOARDING_CHAT_DONE)
            prefs.remove(ONBOARDING_CHAT_DONE_DAY)
            prefs.remove(FEEDBACK_PROMPT_DAY)
            prefs.remove(FEEDBACK_PROMPT_CLOSED)
        }
    }

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val USER_ID = stringPreferencesKey("userId")
        val USER_NAME = stringPreferencesKey("userName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val ONBOARDING_CHAT_DONE_DAY = stringPreferencesKey("onboardingChatDoneDay")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
    }
}
