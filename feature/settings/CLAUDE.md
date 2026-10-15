# :feature:settings:api · :impl — 설정·알림 설정·개인정보 처리 + 신고/계정 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈 고유의 제약만 적는다.

## 역할
- 화면 3개(한 뎁스, 전부 일반 백스택 push): **설정**(todo 홈 [≡] 메뉴로 진입) · **알림 설정** · **개인정보 처리**.
- **개인정보 처리방침 링크와 화면 이용 기록 스위치가 한 화면인 것이 계약이다** — 처리방침 §5·§7이 "설정에서 거부할 수 있다"고 약속한 그 스위치라, 약속을 읽고 온 자리에 있어야 한다. **이용약관은 설정 최상위**에 남는다(서비스 계약이지 개인정보 처리가 아니다).
- core:analytics `SessionRecordingPreference`의 **유일한 바인딩 제공처** — 세션 리플레이 seam이 저장소를 모른 채 사용자 선택을 읽게 하는 어댑터를 소유한다.
- 원격 신고/계정 슬라이스 소유: `ReportService`(`POST report`) · `AccountService`(`DELETE me`).

## 여기 두는 것
- api는 키 `SettingsNavKey`·`PrivacyNavKey`·`NotificationSettingsNavKey`(`SettingsNavKeys.kt`, 전부 `data object : NavKey`)와 각 키로 가는 `Navigator` 확장 함수(`navigateToSettings`·`navigateToPrivacy`·`navigateToNotificationSettings`)를 내놓는다.
- impl `SettingsRoute.kt` / `PrivacyRoute.kt` / `NotificationSettingsRoute.kt` — **public은 이 Route 3개와 `settingsEntry` 하나뿐**, 나머지는 전부 `internal`. Route는 이동·back을 콜백으로 올리고 `settingsEntry`가 `Navigator`에 잇는다. 스낵바는 app 호스트로 hoist.
- **시스템 설정 인텐트·`checkSelfPermission`은 `NotificationSettingsRoute.kt`에만** 둔다 — ViewModel은 `Context`도 `Build.VERSION`도 모르고 허용 여부와 런타임 권한이 있는 OS인지를 Intent로 받는다(유닛 테스트에서 `Build.VERSION.SDK_INT`가 0이라 버전 분기를 ViewModel에 두면 검증할 수 없다).
- `presentation/component/SettingsRows.kt` — 세 화면이 공유하는 행 어휘. **카드(`SettingsGroup`)를 직접 그리는 행은 `SettingsToggleRow` 하나**, 나머지는 행만 그린다. `ExternalLinkRow`는 `LocalUriHandler` 위임 — 피처는 `Intent`를 모르고, 브라우저 부재 기기에선 `runCatching` 무음 실패를 허용한다.
- 상단 헤더는 세 화면 다 core:ui `UntangleScreenHeader` — 피처 로컬 헤더 복제 금지.
- `data/` — service 경로는 **앞슬래시 없는 상대 경로**가 규약이다(공유 Retrofit baseUrl이 `/api/v1/`로 끝나 앞슬래시를 붙이면 버전 프리픽스가 사라진다). Repository는 원격 결과를 경계 밖으로 Boolean만 내보낸다(전송 타입 노출 없음).
- `domain/` — `ReportType` + Repository 인터페이스 2종. **UseCase 층 없음** — 도메인 동작이 전부 Repository 한 호출이라 감싸면 위임만 하는 층이 생긴다. ViewModel이 Repository를 직접 주입받는다.

## 앱 초기화 (`DELETE me`)
불변식은 `AccountRepositoryImplTest`가 잠근다(순서·실패 3분기·취소). 코드·테스트가 말하지 않는 것만:
- 사용자가 읽는 라벨은 **"앱 초기화하기"** — 계정을 만든 적 없는 게스트에게 "계정 삭제"는 무엇이 지워지는지 알려주지 못한다. 서버 계약(`DELETE me` + `TokenManager.forgetSession()`)은 그대로다.
- wipe 순서가 ① `TaskDao`·`FocusRecordDao`의 `deleteAll()` → ② 사용자 스토어 키 지우기(`clearFeedbackPrompt()`·`clearPlanAnytimeCollapsed()`·`clearTodoDoneHidden()`) → ③ `forgetSession()`인 이유: 세션을 먼저 비우면 app이 현재 제품 백스택의 `Unauthenticated`를 보고 Login으로 이동해 Settings 엔트리와 ViewModel scope를 제거하므로 남은 wipe가 취소와 경합한다. 계정 키(②)가 세션보다 앞인 이유는 `forgetSession()`이 계정 키를 지우는지에 기대지 않기 위해서다 — 세션이 사라지면 이 경로를 다시 돌 기회가 없다(②는 토큰 키를 건드리지 않아 인증 상태를 바꾸지 않는다). 같은 이유로 wipe 전체가 `NonCancellable`이고, 각 단계는 개별 `runCatching`이다 — 이 지점에선 서버 계정이 이미 사라져 되돌릴 수 없으므로 한 단계 실패가 세션 clear를 건너뛰거나(죽은 토큰에 갇힘) 크래시가 되어선 안 된다.
- 설정은 세션만 지우며 Activity·Intent·Navigation을 모른다. 세션이 마지막에 지워지면 app 조립이 현재 인증 상태와 백스택으로 Login 이동을 판정한다.
- `TaskDao.deleteAll()`은 **soft-delete 원칙의 유일한 문서화 예외**.
- 대화 기록은 이 wipe가 지우지 않는다 — `feature:chat`이 세션 소실을 스스로 관찰해 비운다(`feature/chat/CLAUDE.md`).
- 성공 스낵바·상태 리셋 없음(세션 clear가 이 화면을 걷어낸다). 진행 중엔 삭제 행 **+ 헤더 뒤로가기**를 막는다 — 이탈은 왕복을 자르고, 서버가 이미 처리했으면 기기에만 데이터가 남는다.

## 알림 설정
분기 동작은 `NotificationSettingsViewModelTest`가 잠근다. 그 밖의 제약:
- **토글이 켜져 보이는 조건은 `reminderEnabled ∧ 알림 권한`** — 저장된 토글과 OS 권한은 별개 상태지만 권한이 없으면 알림이 오지 않으므로 켜진 것으로 보여선 안 된다. 권한은 `LifecycleResumeEffect`로 화면이 보일 때마다 다시 읽는다(시스템 설정에서 바꾸고 돌아오는 경로).
- **권한 없이 켜면 권한 대화상자를 띄우지 않고 항상 시스템 알림 설정을 연다.** 런타임 권한 요청은 `feature:todo`의 자동 요청만 한다.
- Android 12 이하는 `POST_NOTIFICATIONS`가 없어 화면은 늘 허용으로 읽고, 분석 사용자 속성 `notif_permission`은 `n_a`다(minSdk 28). 속성은 화면 복귀의 시스템 조회에서 갱신하며, 할 일 탭 복귀·자동 요청 결과의 갱신은 `feature:todo`가 소유한다.
- **예약·취소는 여기가 아니다** — 이 화면은 `core:datastore`의 `reminderEnabled`를 쓰기만 하고, 알람표 반영은 `feature:notification`이 한다(그 모듈을 의존하지 않는다).

## 화면 이용 기록 스위치
- 끄는 대상은 **Microsoft Clarity 세션 리플레이 하나**. 제목은 개인정보 처리방침 §2-가의 항목명 그대로 — "사용성 분석" 같은 넓은 이름은 GA4·Crashlytics까지 끄는 것으로 읽힌다.
- **이 모듈은 Clarity를 알지 못한다** — `PrefsSessionRecordingPreference`가 `core:datastore`를 `SessionRecordingPreference`로 감싸고 `SessionRecordingModule`이 `@Binds`한다. SDK는 core:analytics에 갇혀 있다.
- ⚠️ **dev 빌드로는 옵트아웃의 효과를 관찰할 수 없다** — Clarity SDK가 `prodImplementation`이라 dev APK엔 `StubSessionRecorder`가 바인딩되고 그 구현은 preference를 주입받지도 않는다. 스위치는 값만 저장한다. 실제 동작 확인은 prodRelease에서만 성립.
- 캡션이 "끄기 전 기록은 남는다"를 밝히는 이유: SDK에 회수 API가 없어 이미 업로드된 세션은 그대로다.
- 저장 위치는 앱 초기화가 **건드리지 않는** `untangle_settings`(근거 정본: `core/datastore/CLAUDE.md`).

## 의존성
- convention 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` + Hilt.
- 명시 선언: `projects.feature.settings.api`(자기 키) · `core:auth`(`forgetSession()`) · `core:network`(전송 요소·`checkResponse`) · `core:datastore`(기기 수명 설정 prefs · 초기화가 지우는 사용자 스토어 키) · `core:database`(초기화 wipe의 `TaskDao`·`FocusRecordDao`).
- 금지: 자기 api 외의 `feature:*`(특히 login·chat)·`app`.

## 관례
- 신고 wire 코드 4종(`INACCURATE`/`INCOMPLETE_RESPONSE`/`CONTENT_REPORT`/`OTHER`)은 feature:chat 신고 경로와 **같은 서버 계약** — enum은 각자 소유하되 wire 값은 정렬을 유지한다.

## 관련 모듈
| 모듈 | 이 모듈이 쓰는 것 |
|---|---|
| `:feature:settings:api` | `SettingsNavKey`·`PrivacyNavKey`·`NotificationSettingsNavKey` NavKey와 이동 확장 함수의 정의처 |
| `:core:ui` | `UntangleReportSheet`(chat과 공동 소비) · `UntangleScreenHeader`(소비처는 settings뿐) |
| `:core:datastore` | 기기 수명 설정 prefs(`sessionRecordingEnabled`·`reminderEnabled`) · 초기화가 지우는 사용자 스토어 키(피드백 요청 마커 `clearFeedbackPrompt()`·계획 탭 접힘 `clearPlanAnytimeCollapsed()`·할 일 탭 완료 숨김 `clearTodoDoneHidden()`) |
| `:core:database` | 초기화가 지우는 `TaskDao`·`FocusRecordDao` |
| `:core:auth` | `forgetSession()` 소유자 — 토큰·세션은 이 경로로만 비운다(사용자 스토어 키는 위 `clear…()` 호출들이 따로 지운다) |
| `:feature:notification` | `reminderEnabled`의 **읽는 쪽** — 서로 의존하지 않고 `core:datastore` 값 하나로만 만난다 |
