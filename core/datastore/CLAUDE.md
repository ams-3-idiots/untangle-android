# :core:datastore — Preference DataStore (설정/토글 영속화)

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈 고유의 제약만 적는다.

## 역할
- key-value 영속화 축(설정·토글·마커). 엔티티 데이터는 `core:database`(Room, SSOT)가 따로 맡는다.
- **소유 원칙:** 여기엔 **여러 소비자가 공유하거나 계정/기기/설치 수명에 묶인 prefs**만 둔다. 한 피처 안에서만 쓰이고 수명도 그 피처가 정하는 값은 피처 `data/`가 소유한다. 단일 피처 전용이라도 계정 수명을 공유하면(예: 피드백 요청 마커, feature:todo) 여기 둔다 — 앱 초기화가 계정 키를 지워야 하기 때문(`clearFeedbackPrompt()`가 마커 두 키를 지운다). 세션 토큰은 계정 수명이어도 여기 없다 — `core:auth`가 자기 `untangle_auth` 파일에 internal로 소유한다.

- 알림 권한 횟수는 상한 확인과 증가를 한 DataStore 트랜잭션에서 처리한다. Todo와 설정은 같은 예약 API를 사용한다.

## 여기 두는 것 — 수명 경계 = 파일 경계
| 파일 | qualifier | 수명 | 담는 것 | 초기화 |
| --- | --- | --- | --- | --- |
| `untangle_user` | `@UserDataStore` | 계정 | 피드백 요청 마커·계획 탭 언제든지 줄 접힘(`planAnytimeCollapsed`)·할 일 탭 완료한 할 일 숨김(`todoDoneHidden`)·동기화 기록 | 앱 초기화가 `clearFeedbackPrompt()`로 마커 두 키를, `clearPlanAnytimeCollapsed()`로 접힘 값을, `clearTodoDoneHidden()`으로 숨김 값을 지운다. 동기화 키는 아무도 지우지 않는다. 옛 토큰 세 키는 `core:auth` 마이그레이션이 `clearLegacySession()`으로 지운다 |
| `untangle_settings` | `@SettingsDataStore` | 기기 | 세션 리플레이 수집 여부·알림 권한 요청 횟수·리마인더 토글 | **없음**(어느 경로도 지우지 않는다) |
| `untangle_install` | `@InstallDataStore` | 설치 | 유입 경로 캡처 마커·온보딩 완료 판정 마커 | **없음** |

- 파일을 나눠 두는 값은 계정 키를 지우는 쓰기가 계정보다 오래 사는 설정·설치 파일에 닿지 않는다는 것이다. 새 키는 수명이 같은 파일에 넣고, 수명이 다르면 파일·qualifier를 새로 만든다.
- 새 스토어에는 `replaceCorruptedStore()`를 **반드시** 단다 — 없으면 손상된 파일이 읽기·쓰기 양쪽에서 영구히 던져 앱 데이터 삭제 말고는 회복 경로가 없다. 맨 `ReplaceFileCorruptionHandler { emptyPreferences() }`는 쓰지 않는다: 파싱 도중의 I/O 에러도 손상으로 와서 멀쩡한 파일을 비운다.
- 각 키의 기본값·강등 규칙·그 근거는 해당 DataSource의 KDoc에 있다(값을 바꾸기 전에 읽을 것).
- **폐기 키 — 이름 재사용 금지:** `untangle_user`의 `onboardingChatDone`·`onboardingChatDoneDay`·`lastRevisitDay`와 홈 카드 뷰 키 여섯(`homeNowTaskId`·`homeNextTaskId`·`homeNextOrigin`·`homeQueueDay`·`homeViewMode`·`homeSentBackCounts`)은 코드에서 지웠지만 이미 설치된 기기에 값이 남아 있다(마이그레이션·지우는 코드 없음). 같은 이름을 다른 뜻으로 쓰면 옛 값이 새 값으로 읽힌다.

## 소비처
| 키 그룹 | 쓰기 | 읽기 |
| --- | --- | --- |
| 옛 세션 토큰 세 키 | `core:auth`(`LegacyTokenMigration`의 `clearLegacySession()`) | `core:auth`(`legacySession()`) — 마이그레이션 전용이고 마이그레이션과 함께 사라진다. 현재 토큰은 `core:auth`의 `untangle_auth`에 있어 이 모듈이 모른다 |
| `feedbackPrompt*` | `feature:todo`, `feature:settings`(앱 초기화의 `clearFeedbackPrompt()` — 지우기만) | `feature:todo` |
| `lastSyncedAccountId`·`lastSyncSuccessAt` | `:sync`(`markTaskSyncSuccess`) | `:sync`(`lastSyncedAccountId`만 — 실행 시작 때 현재 계정과 비교). **앱 초기화가 지우지 않는다**: 초기화가 절반만 끝나 Room 행이 남은 때 계정 불일치를 알아볼 근거다 |
| `planAnytimeCollapsed` | `feature:plan`, `feature:settings`(앱 초기화의 `clearPlanAnytimeCollapsed()` — 지우기만) | `feature:plan` |
| `todoDoneHidden` | `feature:todo`, `feature:settings`(앱 초기화의 `clearTodoDoneHidden()` — 지우기만) | `feature:todo` |
| `sessionRecordingEnabled` | `feature:settings` | `core:analytics`(`feature:settings`의 `PrefsSessionRecordingPreference` 바인딩 경유) |
| `notificationPermissionRequestCount` | `feature:todo`(Repository 경유), `feature:settings` | 같음 — 진입점을 구분하지 않는 하나의 카운터 |
| `reminderEnabled` | `feature:settings` | `feature:notification`(예약 판정 입력), `feature:settings` |
| `entryPointCapture` | `:app`(`InstallAttribution`) | 같음 |
| `onboardingPendingSince`·`onboardingCompletedSent` | `feature:login` | `feature:login` — 전송 기록이 서면 대기 값은 무시된다 |
| `sampleSeededDay` | `feature:login` | `feature:todo`(피드백 요청 판정이 시드한 날 = 설치한 날을 건너뛴다) |

## 여기 두지 않는 것
- 엔티티/목록 데이터 → `core:database`.
- 설정을 도메인 관점으로 조합·해석 → 소비자 피처 `data/`의 Repository(이 datasource를 local/remote와 함께 조합).
- UI 상태(`rememberSaveable` 등) → 피처 `presentation/`.

## 의존성
- plugins: `untangle.android.library`, `untangle.android.hilt`. 의존: `androidx.datastore.preferences`가 전부(프로젝트 모듈 의존 없음).
- 의존 가능 core는 `core:common` 하나다 — 쓰는 코드가 없어 선언하지 않았을 뿐 금지가 아니다. 그 밖의 core·app 의존은 금지. 피처는 `projects.core.datastore`를 직접 의존한다.

## 관례
- 읽기=`Flow`, 쓰기=`suspend`. 모든 읽기는 `PreferencesFlow.dataOrEmpty()`를 지난다 — `Flow.catch`는 금지(이유는 그 파일 KDoc). 안전 기본값은 각 flow의 `map`이 정한다. 유일한 예외 `legacySession()`은 읽기 `IOException`을 그대로 던진다 — 빈 값으로 접으면 마이그레이션이 옮길 토큰이 없다고 판정해 새 계정이 발급되고, 다음 실행이 옛 토큰을 버려 계정을 잃는다.
- DI 모듈·qualifier는 `internal`, 노출 API만 `public`.
- 저장 키 문자열은 테스트에 **의도적으로 복제**한다 — 키 이름이 바뀌면 기존 설치의 값이 조용히 사라지므로 wire 이름 자체가 계약이다.
- 테스트는 임시 디렉터리의 **실 파일 `DataStore`**로 왕복을 고정하고, 읽기 실패만 `ScriptedDataStore`(수집 시도별 스크립트)로 주입한다.
