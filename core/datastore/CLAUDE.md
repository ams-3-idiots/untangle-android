# :core:datastore — Preference DataStore (설정/토글 영속화)

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈 고유의 제약만 적는다.

## 역할
- key-value 영속화 축(설정·토글·마커). 엔티티 데이터는 `core:database`(Room, SSOT)가 따로 맡는다.
- **소유 원칙:** 키는 **쓰는 모듈**이 소유한다. 한 모듈만 쓰는 키는 그 모듈이 자기 파일에 두고(피처·`:sync`는 `data/local/<이름>PreferencesDataSource`, app은 그 기능 패키지), 여기에는 **쓰는 모듈과 읽는 모듈이 다른 키**와 옛 세션 토큰 세 키만 남긴다. 세션 토큰은 `core:auth`가 자기 `untangle_auth` 파일에 internal로 소유한다.
- 피처 파일은 `PreferencesStoreFactory.create(name, KeyHandoff)`로 만든다. 팩토리가 손상 핸들러를 달고(`corruptionReplacement`로 소유자가 복구 값을 정할 수 있다), `KeyHandoff`가 공용 파일에 남은 옛 키를 새 파일로 한 번 옮긴다(이미 있는 키는 덮어쓰지 않고, 옮긴 키는 공용 파일에서 지운다). 공용 파일의 `DataStore`는 피처에 노출하지 않는다 — 넘겨주기도 팩토리 안에서만 연다.
- 한 파일은 `create`를 한 번만 부른다(같은 파일에 `DataStore`가 둘 열리면 던진다). 그래서 피처 DataSource는 `@Singleton`이고, `@Inject` 생성자가 팩토리를 받는다.

## 여기 두는 것 — 수명 경계 = 파일 경계
| 파일 | 소유 | 수명 | 담는 것 | 초기화 |
| --- | --- | --- | --- | --- |
| `untangle_user` | 여기(`@UserDataStore`) | 계정 | 옛 세션 토큰 세 키 | `core:auth` 마이그레이션이 `clearLegacySession()`으로 지운다 |
| `untangle_settings` | 여기(`@SettingsDataStore`) | 기기 | 리마인더 토글·광고성 정보 수신 동의 | **없음** |
| `untangle_install` | 여기(`@InstallDataStore`) | 설치 | 설명용 할 일 시드일 | **없음** |
| `untangle_todo` | `feature:todo` | 계정 | 피드백 요청 마커·완료한 할 일 숨김 | 세션 폐기(`CacheCleaner`) |
| `untangle_plan` | `feature:plan` | 계정 | 마지막에 본 보기·목록 섹션 접힘·펼친 카드 id | 세션 폐기(`CacheCleaner`) |
| `untangle_onboarding` | `feature:login` | 설치 | 온보딩 완료 판정 마커 | **없음** |
| `untangle_privacy` | `feature:settings` | 기기 | 세션 리플레이 수집 여부 | **없음** |
| `untangle_notification_installation` | `feature:notification` | 설치 | 서버 설치 id와 그 id를 만든 계정 id, FCM 토큰이 살아 있는 계정 id(토큰 소유자) | **없음** — 계정이 바뀌면 새 id를 만들어 덮어쓴다 |
| `untangle_sync` | `:sync` | 계정 | 마지막으로 동기화한 계정 | 세션 폐기(`CacheCleaner`) |
| `untangle_sync_status` | 여기(`SyncStatusPreferencesDataSource`, 팩토리로 만든다) | 계정 | 마지막 동기화 성공 시각 | 세션 폐기(`:sync`가 `CacheCleaner`로 등록) |
| `untangle_calendar_link` | 여기(`CalendarLinkPreferencesDataSource`, 팩토리로 만든다) | 계정 | 이 기기가 연결한 캘린더(계정 이름·유형, 캘린더 식별값, 기기 안 번호). `:sync`가 읽고, 쓰는 쪽은 연동 켜기·캘린더 고르기가 더한다 | 세션 폐기(`:sync`가 `CacheCleaner`로 등록) |
| `untangle_entry_point` | `:app` | 설치 | 유입 경로 캡처 마커 | **없음** |

- 파일 하나는 수명 하나다. 계정 수명 피처 파일은 `core:cache`의 `CacheCleaner`를 구현해 `@IntoSet`으로 등록하고, 세션이 사라지면 `core:auth`가 등록된 파일을 모두 비운다. 비우는 쪽은 키를 가진 피처를 모른다. 지우지 않는 파일은 등록하지 않는다.
- 새 스토어는 팩토리로 만든다 — 팩토리를 거치지 않으면 손상 핸들러(`replaceCorruptedStore()`)가 빠져 손상된 파일이 읽기·쓰기 양쪽에서 영구히 던진다. 맨 `ReplaceFileCorruptionHandler { emptyPreferences() }`는 쓰지 않는다: 파싱 도중의 I/O 에러도 손상으로 와서 멀쩡한 파일을 비운다.
- 키를 옮겨도 wire 이름은 그대로 둔다 — 넘겨주기가 같은 키로 옮긴다.
- 각 키의 기본값과 실패 시 값은 해당 DataSource가 정하고, 제품 제약은 소유 모듈의 `CLAUDE.md`를 따른다.
- **폐기 키 — 이름 재사용 금지:** `untangle_user`의 `onboardingChatDone`·`onboardingChatDoneDay`·`lastRevisitDay`와 홈 카드 뷰 키 여섯(`homeNowTaskId`·`homeNextTaskId`·`homeNextOrigin`·`homeQueueDay`·`homeViewMode`·`homeSentBackCounts`), `untangle_settings`의 `notificationPermissionRequestCount`, `untangle_user`·`untangle_plan`의 `planAnytimeCollapsed`는 코드에서 지웠지만 이미 설치된 기기에 값이 남아 있다(마이그레이션·지우는 코드 없음). 같은 이름을 다른 뜻으로 쓰면 옛 값이 새 값으로 읽힌다.

## 소비처
| 키 | 쓰기 | 읽기 |
| --- | --- | --- |
| 옛 세션 토큰 세 키 | `core:auth`(`LegacyTokenMigration`의 `clearLegacySession()`) | `core:auth`(`legacySession()`) — 마이그레이션 전용이고 마이그레이션과 함께 사라진다 |
| `reminderEnabled` | `feature:settings` | `feature:notification`(예약 판정 입력), `feature:settings` |
| `pushEnabled` | `feature:todo`(첫 진입 바텀시트), `feature:settings`(토글) | `feature:notification`(설치 등록의 `notificationsEnabled`), `feature:todo`, `feature:settings` |
| `lastSyncSuccessAt` | `:sync`(실행·flush 뒤 미전송 할 일이 없을 때만) | `feature:notification`(engagement 상태 관측의 `syncSucceededAt`) |
| `sampleSeededDay` | `feature:login`(`recordSampleSeededDay` — 처음 값 유지) | `feature:todo`(피드백 요청 판정이 시드한 날 = 설치한 날을 건너뛴다) |
| 팩토리 | `feature:todo`·`feature:plan`·`feature:login`·`feature:settings`·`feature:notification`·`:sync`·`:app`이 자기 파일을 만든다 | — |

## 여기 두지 않는 것
- 엔티티/목록 데이터 → `core:database`.
- 설정을 도메인 관점으로 조합·해석 → 소비자 피처 `data/`의 Repository(이 datasource를 local/remote와 함께 조합).
- UI 상태(`rememberSaveable` 등) → 피처 `presentation/`.

## 의존성
- plugins: `untangle.android.library`, `untangle.android.hilt`. 의존: `androidx.datastore.preferences`가 전부(프로젝트 모듈 의존 없음). 공개 API가 `DataStore<Preferences>`를 주고받으므로 `api`로 노출한다.
- 의존 가능 core는 `core:common` 하나다 — 쓰는 코드가 없어 선언하지 않았을 뿐 금지가 아니다. 그 밖의 core·app 의존은 금지. 피처는 `projects.core.datastore`를 직접 의존한다.

## 관례
- 읽기=`Flow`, 쓰기=`suspend`. 일반 설정 읽기는 `PreferencesFlow.dataOrEmpty()`를 지난다 — `Flow.catch`는 금지(이유는 그 파일 KDoc). 안전 기본값은 각 flow의 `map`이 정한다. 수집 설정은 읽기 실패 시 `false`를 내보내고 재구독한다. `legacySession()`은 읽기 `IOException`을 그대로 던진다 — 빈 값으로 접으면 마이그레이션이 옮길 토큰이 없다고 판정해 새 계정이 발급되고, 다음 실행이 옛 토큰을 버려 계정을 잃는다.
- DI 모듈·qualifier는 `internal`, 노출 API(공용 DataSource·팩토리·`KeyHandoff`·`dataOrEmpty`)만 `public`.
- 저장 키 문자열은 테스트에 **의도적으로 복제**한다 — 키 이름이 바뀌면 기존 설치의 값이 조용히 사라지므로 wire 이름 자체가 계약이다.
- 테스트는 임시 디렉터리의 **실 파일 `DataStore`**로 왕복을 고정하고, 읽기 실패만 `ScriptedDataStore`(수집 시도별 스크립트)로 주입한다.
