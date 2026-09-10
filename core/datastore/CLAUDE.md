# :core:datastore — Preference DataStore (설정/토글 영속화)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Preference DataStore로 **사용자 설정·토글·플래그** 같은 key-value 영속화를 담당한다.
- Room(엔티티 데이터)과 별개의 영속화 축. 읽기는 `Flow`로 반응형 노출, 쓰기는 `suspend`(edit)로 예정.
- **소유 원칙:** 여기엔 **진짜 공유(세션/인증 등) 최소 prefs**만 둔다. 피처 전용 prefs는 각 피처 `data/`가 소유. 로그아웃·계정 삭제의 전체 clear는 `UserPreferencesDataSource.clear()`(단일 파일 원자적 `edit`)가 수행하며, 유일한 호출자는 `core:auth`의 `TokenManager.forgetSession()`이다(아래 참조).
- **현재 상태:** 세션/인증 prefs와 사용자 prefs가 **한 파일로 병합됨**(2026-08-07). `user/UserPreferencesDataSource` 하나가 토큰(access/refresh/userId)과 계정 데이터(온보딩 이름 #129 · 온보딩 챗 진입 기록 #131 · 의미 개정 #152 · Revisit 마지막 표시일 #141)를 함께 노출하고, 토큰 쪽 소비자는 `:core:auth`다. **병합 근거는 수명이다** — 이 키들은 로그아웃에서 늘 함께 사라진다: 나눠 두면 한쪽만 지우는 경로가 언제든 생기고, 합치면 로그아웃 clear가 **한 번의 원자적 `edit`**이라 "인증됨 ∧ 이름 없음" 중간 상태가 아예 표현되지 않는다(과거 두 스토어 시절 순서를 잡아 피하던 창).

## 여기 두는 것
- `di/DataStoreModule`(internal object) — Hilt `@Provides @Singleton`으로 파일별 `DataStore<Preferences>` 제공(`PreferenceDataStoreFactory.create`). 수명별 전용 파일 + internal qualifier: `@UserDataStore`→`untangle_user`(계정 수명 — 토큰·이름·온보딩·Revisit), `@SettingsDataStore`→`untangle_settings`(기기 수명) · `@InstallDataStore`→`untangle_install`(설치 수명 — 유입 경로 마커). **수명 경계 = 파일 경계**: 로그아웃·계정 삭제가 앞을 통째로 비우고 설정·설치 파일은 건드리지 않는다. 세 스토어 모두 `ReplaceFileCorruptionHandler`(→`emptyPreferences`)를 단다 — 핸들러가 없으면 손상된 파일은 읽기·쓰기 양쪽에서 **영구히** 던져 앱 데이터 삭제 말고는 회복 경로가 없다.
- `PreferencesFlow.kt`(internal) — `DataStore<Preferences>.dataOrEmpty()`. **이 모듈의 모든 읽기가 지나는 단일 지점**: 읽기 `IOException`을 빈 prefs로 강등하고 **업스트림을 다시 수집한다**(`retryWhen`). `Flow.catch`는 금지 — 대체값을 흘린 뒤 flow를 **완료**시켜, 한 번의 읽기 실패가 이후 모든 방출을 영구히 잠근다(세션 스토어에서는 로그아웃 `clear()`가 관찰자에게 닿지 못해 로그아웃이 무음으로 실패). 강등 값은 여기서 결정하지 않는다 — 각 flow의 `map`이 자기 안전 기본값으로 옮긴다.
- `user/StoredSession`(public data class) — `accessToken`·`refreshToken`·`userId`(nullable — 서버가 로그인 응답에만 주는 계측 식별자, 갱신 응답엔 없어 여기 저장된 값이 유일한 출처). 저장 키 `accessToken`/`refreshToken`/`userId`. **절대 만료 시각(`expiresAtEpochSec`/`expiresAt`)은 2026-08-07 제거** — 쓰기만 하고 읽는 코드가 없었다(갱신이 만료 예측이 아니라 401 반응형이라 볼 자리가 없다). 선제 갱신을 도입하면 그때 되살린다.
- `user/UserPreferencesDataSource`(public, `@Singleton`, `@Inject`) — **세션 토큰** + 온보딩 사용자 이름(#129) + 온보딩 챗 진입 기록(#131 · 의미 개정 #152) + Revisit 마지막 표시일(#141). `userName: Flow<String?>`(미설정/blank→null)·`setUserName` · `onboardingChatDone: Flow<Boolean>`(키 없음/IOException→false = 새 스토어/손상 시 안전하게 재온보딩)·`setOnboardingChatDone()`(true 기록 + 논리 날짜 스탬프, 되돌리는 경로 없음) · `onboardingChatDoneDay: Flow<String?>`(온보딩 챗을 마친 논리 날짜 — 플래그만으로는 "방금 마쳤는지"를 알 수 없어 온보딩 당일을 건너뛰는 판정[피드백 요청, feature:todo]이 읽는다. `clear()`가 지운다) · `lastRevisitDay: Flow<String?>`(Revisit을 마지막으로 보여준 **논리 날짜** `'YYYY-MM-DD'`[04:00 경계], 키 없음/IOException→null=표시 쪽으로 degrade)·`setLastRevisitDay(day)` — 오늘 키와 비교해 **하루 1회 표시** 판정(#141) · **세션 3종**: `session: Flow<StoredSession?>`(양 토큰이 모두 있고 blank 아닐 때만 non-null·읽기 `IOException`→null·**`distinctUntilChanged()` 필수** — 같은 파일의 이름·Revisit 키를 쓸 때마다 토큰이 그대로인 방출이 세션 관찰자를 깨운다)·`updateSession(session)`(원자적 `edit`, nullable `userId`는 값이 없으면 키 제거)·`clearSession()`(**토큰만** — 이름을 아직 세우지 않은 온보딩 이탈 전용). `clear()`(로그아웃·계정 삭제 — 토큰·이름·챗 진입 기록을 **한 번의 `edit`으로** 지운다, 재로그인=재온보딩). **`lastRevisitDay`는 지우지 않는다** — 회고가 되짚는 할 일(Room)은 로그아웃을 살아남는데 마커까지 지우면 재로그인마다 같은 아침 회고가 다시 재생된다(계정 삭제는 할 일까지 지우므로 남은 마커가 무해하다). 이름: 쓰기=feature:login·읽기=feature:chat(인사말). 챗 진입 기록: **쓰기=feature:chat**(강제 온보딩 챗에 **진입하는 순간** 1회)·**읽기=app**(`MainActivityViewModel`이 로그인 게이트 판정에 조합 — 계정·화면 조립을 아는 컴포지션 루트가 게이트를 소유한다, `app/CLAUDE.md` 참조) — §3-A 교차 소비. **`onboardingChatDone`의 뜻은 "완주했다"가 아니라 "온보딩 챗을 한 번 열었다"**(#152): 완료 조건이 AI 호출 성공(첫 쪼개기 저장)에 걸려 있어 호출이 계속 실패하면 dismiss 불가 시트를 빠져나갈 수 없었고, 강제 종료해도 같은 시트가 다시 떠 락이 반복됐다 → 강제를 **최초 1회 세션**으로 소진시켰다(그 세션을 끝까지 끄는 건 app의 시트 래치 몫 — `app/CLAUDE.md`). 같은 이슈에서 중간 stage 키 `onboardingSavedTaskIds`(+`set`/`clear` 쌍)는 **삭제**됐다 — 읽는 코드가 사라져 구 기기의 키 잔재는 무해하고, 마이그레이션도 없다. Revisit 마커: 쓰기·읽기 모두 feature:todo(단일 피처지만 계정 수명주기를 공유해 여기 배치 — `clear()` 예외, 위 참조). AI 데이터 전송 동의는 Android 정책상 불필요 판정으로 미구현(#129, iOS만 별도 구현). `feedbackPromptDay: Flow<String?>`(피드백 요청 시트를 마지막으로 띄운 논리적 날짜 `'YYYY-MM-DD'`, 키 없음/IOException→null=아직 띄운 적 없음)·`setFeedbackPromptDay(day)` · `feedbackPromptClosed: Flow<Boolean>`(**기본 `false`**, 보냈거나 두 번째 노출까지 지나간 종결 마커 — true가 되면 다시 청하지 않는다)·`setFeedbackPromptClosed()`(되돌리는 경로 없음). 두 키 모두 `clear()`가 지운다(계정 수명, `lastRevisitDay`와 달리 예외 없음). 쓰기·읽기 모두 feature:todo.
- `settings/SettingsPreferencesDataSource`(public, `@Singleton`, `@Inject`) — **기기 범위 설정**(#209). 키 셋: `sessionRecordingEnabled: Flow<Boolean>`(화면 이용 기록 = Clarity 세션 리플레이 수집 여부, **기본 `true`** — 처리방침이 약속한 것은 사전 동의가 아니라 거부권이라 수집이 기본이고 사용자가 끈다)·`setSessionRecordingEnabled(enabled)`(읽기=core:analytics 세션 리플레이 seam[`feature:settings`의 `SessionRecordingPreference` 바인딩 경유], 쓰기=설정 화면) · `notificationPermissionRequestCount: Flow<Int>`(**기본 `0`**)·`incrementNotificationPermissionRequestCount()`(#326, 읽기·쓰기 = `:app`의 `MainActivityViewModel`[홈 도착 자동 요청]과 `feature:settings`[알림 설정 토글] — **진입점을 구분하지 않는 하나의 카운터**다) — 기록하는 것은 알림 권한을 허용했는지가 아니라 **몇 번 물었는지**이고 허용 여부의 정본은 시스템이다. `2`에 이르면 더 요청하지 않고 시스템 설정으로 보낸다: Android 13 이상은 두 번 거절하면 OS가 대화상자를 더 띄우지 않아, 앱이 센 횟수와 실제로 뜬 횟수가 어긋나지 않는다. #314의 boolean 마커(`notificationPermissionAsked`)를 대체하며 **마이그레이션은 없다** — 최악이 카운터 `0`에서 다시 시작해 최대 두 번 더 묻는 것이라 기기 마커 하나에 마이그레이션을 붙이는 값이 없다(구 기기의 키 잔재는 읽는 코드가 없어 무해). · `reminderEnabled: Flow<Boolean>`(**기본 `true`** — 시각을 정해 둔 할 일에 알림이 오지 않는데 원인이 켠 적 없는 토글이면 사용자가 짐작할 수 없다)·`setReminderEnabled(enabled)`(#326, 쓰기=`feature:settings` 알림 설정 화면, 읽기=`feature:notification`[예약 판정 입력]·그 화면) — **OS 권한과 별개 상태**이고, 꺼져 있으면 권한이 있어도 예약하지 않되 `tasks.remind_at`은 지우지 않아 다시 켜면 그 시각이 그대로 살아난다. 이 스토어에 `clear()`가 없어(아래 참조) 로그아웃·계정 삭제 뒤에도 요청이 되살아나지 않는다.
  - **`clear()`가 없다 — 로그아웃·계정 삭제 어느 쪽도 지우지 않는다**(이 스토어가 `untangle_user`와 파일이 다른 이유). 계정이 아니라 이 기기 사용자의 선택이고, 지웠을 때의 실패 방향이 최악이다: 재로그인이나 재가입이 **거부를 조용히 되돌려** 수집을 재개한다. #150의 "탈퇴 시 기기 데이터를 전부 지운다"와의 긴장은 의도적으로 이쪽을 택한 것이다 — 그 계약이 지우려는 것은 *사용자의 데이터*고, 이 값은 *앞으로의 수집을 거부한다*는 설정이라 남기는 편이 더 보호적이다.
  - 키 없음/읽기 `IOException` → 기본값(`true`). 손상된 스토어는 신규 설치와 구분되지 않으므로("거부 기록이 없다"), 여기서 `false`로 내려가면 알아채지 못하는 전면 수집 중단이 된다. **"읽지 못했다"와 "읽었더니 없다"를 구분하는 지점은 초기화 직전의 동기 조회**이며 그 판단은 core:analytics가 소유한다(타임아웃 → 수집 안 함).
- `install/InstallPreferencesDataSource`(public, `@Singleton`, `@Inject`) — **설치 범위 마커**(#263). `entryPointCapture: Flow<EntryPointCapture(captured, attempts)>`·`markEntryPointCaptured()`·`recordEntryPointAttempt()`. 유입 경로(Play Install Referrer)를 설치당 1회만 읽었는지의 기록 — referrer는 재설치 전까지 불변이고 90일 뒤 응답은 문서에 없어, 마커의 실체는 **재조회 방지**다. `clear()` 없음: 로그아웃·계정 삭제가 지우면 다음 로그인이 첫 답을 덮어쓸 수 있다. 읽기 실패 강등은 `captured=false`(반대면 그 설치는 영영 계측되지 않는다). 읽기·쓰기 모두 `:app`(`InstallAttribution`).
- (예정) 그 외 설정 읽기/쓰기 메서드. 키 구체는 미확정 → 필요할 때 합의 후 추가.

## 여기 두지 않는 것
- 엔티티/목록 데이터 영속화 → `core:database`(Room, SSOT).
- 설정을 도메인 관점으로 조합·해석 → 소비자 피처 `data/` 패키지의 Repository(이 prefs datasource를 local/remote와 함께 조합).
- UI 상태(rememberSaveable 등)나 화면 전용 로직 → 피처 `presentation/`.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.library`, `untangle.android.hilt`.
- 의존 가능: `core:common` + `androidx.datastore.preferences` (#23로 `core:model` 제거).
- 금지: 다른 core(database/network)·app 의존. **피처는 실제 사용 시 build에 `projects.core.datastore`를 추가해 직접 의존**(피처 `data/` 패키지의 Repository가 이 DataStore(prefs datasource)를 local/remote와 함께 조합). 영속화는 한 피처 전용이라도 저장소 자체는 항상 core(가이드 §3).

## 관례
- **읽기=Flow, 쓰기=suspend.** 읽기 실패는 `dataOrEmpty()`가 안전 기본값으로 강등하되 **관찰을 끊지 않는다**(위 참조).
- 인스턴스·Module은 `internal`, 노출 API만 필요한 만큼 `public`.
- 저장 키·기본값은 한곳(단일 파일)에 모아 오배치 방지.
- 테스트(`src/test`, JVM 유닛)는 임시 디렉터리의 **실 파일 기반 `DataStore`**로 왕복(키 이름 포함)을 고정하고, 읽기 실패만 `ScriptedDataStore`(수집 시도별 스크립트)로 주입한다. 저장 키는 테스트에 의도적으로 복제 — 키 이름이 바뀌면 기존 설치의 값이 조용히 사라지므로 wire 이름 자체가 계약이다.

## 관련 모듈
- **각 피처 `data/` 패키지의 Repository** — 이 prefs datasource의 소비자. Repository가 DataStore Flow를 (local/remote와 함께) 조합. 공유 Repository 계층은 현재 없음(겹치면 `core:data` 재도입).
- `:core:database` — 나란한 영속화 축(엔티티 데이터 담당). 역할이 겹치지 않게 구분.
