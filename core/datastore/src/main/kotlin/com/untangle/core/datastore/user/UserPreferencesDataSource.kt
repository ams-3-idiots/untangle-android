package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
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
 * 세션이 사라질 때(강제 로그아웃·앱 초기화) 늘 함께 사라지므로, 나눠 두면 한쪽만 지우는 경로가 언제든 생길 수 있다. 기기 설정
 * (`untangle_settings`)은 계정보다 오래 살아서 여전히 다른 파일이다.
 *
 * Revisit 마커는 feature:todo 전용이지만 같은 계정 수명을 공유해 여기 둔다.
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * 읽기 [IOException]은 `null`(=세션 소실)로 강등되고, 관찰은 계속돼 [clear]가 인증 게이트에 닿는다.
     *
     * [distinctUntilChanged]는 필수다 — 이 스토어엔 온보딩·Revisit 키가 함께 살아서, 그것들을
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
     * 토큰만 비운다 — 계정 데이터를 지울 이유가 없는 온보딩 이탈에서만 쓴다. 강제 로그아웃·앱 초기화는
     * [clear]다.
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

    /**
     * 온보딩 챗을 **한 번 열었는가** — "완주"가 아니라 "진입"이 기준이다. 완료를 기준으로 삼으면
     * 완료 조건(AI 호출 성공)이 계속 실패할 때 dismiss 불가 시트에 갇힌다. 강제는 **최초 1회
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

    /** 되돌리는 경로는 없고 강제 로그아웃·앱 초기화 [clear]만 지운다. */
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
     * 홈 카드 뷰의 덮어쓰기 값. 여섯이 한 묶음인 이유는 다섯의 유효 여부를 [StoredHomeCardState.queueDay]
     * 하나가 결정해, 따로 읽으면 날짜 없이 id만 본 판정이 생기기 때문이다.
     *
     * 계정 초기화([clear])에서 지우지 않는다 — 가리키는 `tasks` 행이 함께 사라지므로 남은 id 는
     * 읽는 쪽의 유효성 판정에서 걸러지고, 날짜 키도 하루 뒤면 무효가 된다.
     */
    val homeCardState: Flow<StoredHomeCardState> = dataStore.dataOrEmpty()
        .map { prefs ->
            StoredHomeCardState(
                nowTaskId = prefs[HOME_NOW_TASK_ID],
                nextTaskId = prefs[HOME_NEXT_TASK_ID],
                nextOrigin = prefs[HOME_NEXT_ORIGIN],
                queueDay = prefs[HOME_QUEUE_DAY],
                viewMode = prefs[HOME_VIEW_MODE],
                sentBackCounts = prefs[HOME_SENT_BACK_COUNTS],
            )
        }
        .distinctUntilChanged()

    /**
     * 지금·다음을 한 번의 `edit`으로 쓴다 — 둘이 갈린 중간 상태가 방출되면 카드가 한 프레임 동안
     * 같은 행동을 두 자리에 그린다. 뷰 모드는 건드리지 않는다.
     *
     * @param sentBackCounts 뒷 카드 탭이 지금·다음과 **같은 edit** 으로 올리는 횟수 맵. null 이면 그
     *   키를 그대로 둔다 — 완료·고르기는 횟수를 모른다.
     */
    suspend fun setHomeNowNext(
        nowTaskId: String?,
        nextTaskId: String?,
        nextOrigin: String?,
        day: String,
        sentBackCounts: String? = null,
    ) {
        dataStore.edit { prefs ->
            prefs.putOrRemove(HOME_NOW_TASK_ID, nowTaskId)
            prefs.putOrRemove(HOME_NEXT_TASK_ID, nextTaskId)
            prefs.putOrRemove(HOME_NEXT_ORIGIN, nextOrigin)
            prefs[HOME_QUEUE_DAY] = day
            if (sentBackCounts != null) prefs[HOME_SENT_BACK_COUNTS] = sentBackCounts
        }
    }

    /**
     * 횟수 맵만 쓴다. 날짜 키를 찍지 않는 것은 이 쓰기가 뒷 카드 탭 뒤에만 오기 때문이다 — 그 탭이
     * 이미 오늘 키를 찍었다.
     */
    suspend fun setHomeSentBackCounts(sentBackCounts: String) {
        dataStore.edit { prefs ->
            prefs[HOME_SENT_BACK_COUNTS] = sentBackCounts
        }
    }

    /** 뷰 모드만 쓴다. 날짜 키를 함께 찍는 것은 하루가 바뀌면 카드로 돌아가기 위해서다. */
    suspend fun setHomeViewMode(mode: String, day: String) {
        dataStore.edit { prefs ->
            prefs[HOME_VIEW_MODE] = mode
            prefs[HOME_QUEUE_DAY] = day
        }
    }

    /**
     * 서버 동기화에 마지막으로 성공한 계정; null = 이 기기에서 아직 성공한 적 없음. 실행을 시작할
     * 때 현재 계정과 비교해 다르면 동기화 상태를 비운다.
     */
    val lastSyncedAccountId: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNCED_ACCOUNT_ID] }
        .distinctUntilChanged()

    /** 마지막으로 동기화에 성공한 시각(UTC ISO-8601 밀리초). 기록만 하고 실행 여부를 가르지 않는다. */
    val lastSyncSuccessAt: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNC_SUCCESS_AT] }
        .distinctUntilChanged()

    /** 두 값을 한 번의 `edit`으로 쓴다 — 계정만 바뀌고 시각이 옛 값인 중간 상태를 만들지 않는다. */
    suspend fun markTaskSyncSuccess(accountId: String, at: String) {
        dataStore.edit { prefs ->
            prefs[LAST_SYNCED_ACCOUNT_ID] = accountId
            prefs[LAST_SYNC_SUCCESS_AT] = at
        }
    }

    /**
     * 계정 수명을 공유하는 키를 한 번의 `edit`으로 비운다 — 토큰과 [ONBOARDING_CHAT_DONE]이 갈린
     * 중간 상태("인증됨 ∧ 온보딩 챗 완료 안 됨")가 관찰자에게 방출되지 않는다. 재로그인은 재온보딩이다.
     *
     * **[LAST_REVISIT_DAY]는 지우지 않는다.** 그것이 뜻하는 것은 "이 기기에서 오늘 회고를 이미
     * 보여줬다"이고, 회고가 되짚는 할 일(Room)은 강제 로그아웃을 살아남는다 — 마커만 지우면 강제 로그아웃
     * 후 재로그인마다 같은 아침 회고가 다시 재생된다(실측). 계정 삭제는 할 일까지 지우므로 남은
     * 마커가 무해하다(되짚을 기록이 없어 판정이 어차피 Skip이다).
     *
     * **[LAST_SYNCED_ACCOUNT_ID]도 지우지 않는다.** 이 값이 답하는 질문은 "기기에 남은 동기화
     * 상태가 누구 것인가"이고, 그것을 물어야 하는 경우가 바로 초기화가 절반만 끝나 Room 행이
     * 남은 때다. 여기서 함께 지우면 그 상황에서 계정 불일치를 알아볼 근거가 사라진다.
     */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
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
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val ONBOARDING_CHAT_DONE_DAY = stringPreferencesKey("onboardingChatDoneDay")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
        val HOME_NOW_TASK_ID = stringPreferencesKey("homeNowTaskId")
        val HOME_NEXT_TASK_ID = stringPreferencesKey("homeNextTaskId")
        val HOME_NEXT_ORIGIN = stringPreferencesKey("homeNextOrigin")
        val HOME_QUEUE_DAY = stringPreferencesKey("homeQueueDay")
        val HOME_VIEW_MODE = stringPreferencesKey("homeViewMode")
        val HOME_SENT_BACK_COUNTS = stringPreferencesKey("homeSentBackCounts")
        val LAST_SYNCED_ACCOUNT_ID = stringPreferencesKey("lastSyncedAccountId")
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }
}

/** null 을 빈 문자열로 저장하면 "값 없음"과 "빈 값"이 같아진다 — 키 자체를 지운다. */
private fun MutablePreferences.putOrRemove(key: Preferences.Key<String>, value: String?) {
    if (value == null) remove(key) else set(key, value)
}
