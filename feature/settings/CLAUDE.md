# :feature:settings:api · :impl — 설정·알림 설정·개인정보 처리 + 신고/계정 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈 고유의 제약만 적는다.

## 역할
- 화면 4개(한 뎁스, 전부 일반 백스택 push): **설정**(todo Inbox [≡] 메뉴로 진입) · **알림 설정** · **개인정보 처리** · **캘린더 연결**(설정의 알림 설정 아래 행으로 진입, 토글과 캘린더 목록이 한 화면).
- **개인정보 처리방침 링크와 화면 이용 기록 스위치가 한 화면인 것이 계약이다** — 처리방침 §5·§7이 "설정에서 거부할 수 있다"고 약속한 그 스위치라, 약속을 읽고 온 자리에 있어야 한다. **이용약관은 설정 최상위**에 남는다(서비스 계약이지 개인정보 처리가 아니다).
- core:analytics `SessionRecordingPreference`의 **유일한 바인딩 제공처** — 세션 리플레이 seam이 저장소를 모른 채 사용자 선택을 읽게 하는 어댑터를 소유한다.
- 원격 신고/계정 슬라이스 소유: `ReportService`(`POST report`) · `AccountService`(`DELETE me`).

## 여기 두는 것
- api는 키 `SettingsNavKey`·`PrivacyNavKey`·`NotificationSettingsNavKey`·`CalendarLinkNavKey`(`SettingsNavKeys.kt`)를 내놓는다.
- impl `SettingsRoute.kt` / `PrivacyRoute.kt` / `NotificationSettingsRoute.kt` / `CalendarLinkRoute.kt` — **public은 이 Route 4개와 `settingsEntry` 하나뿐**, 나머지는 전부 `internal`. Route는 이동·back을 콜백으로 올리고 `settingsEntry`가 `Navigator`에 잇는다. 스낵바는 app 호스트로 hoist.
- **알림 허용 조회(`core:ui`의 `areNotificationsEnabled()`)와 `Build.VERSION` 분기는 `NotificationSettingsRoute.kt`에만** 둔다 — ViewModel은 `Context`도 `Build.VERSION`도 모르고 허용 여부와 런타임 권한이 있는 OS인지를 Intent로 받는다(유닛 테스트에서 `Build.VERSION.SDK_INT`가 0이라 버전 분기를 ViewModel에 두면 검증할 수 없다).
- `presentation/component/SettingsRows.kt` — 세 화면이 공유하는 행 어휘. **카드(`SettingsGroup`)를 직접 그리는 행은 `SettingsToggleRow` 하나**, 나머지는 행만 그린다. `ExternalLinkRow`는 `LocalUriHandler` 위임 — 피처는 `Intent`를 모르고, 브라우저 부재 기기에선 `runCatching` 무음 실패를 허용한다.
- 상단 헤더는 core:ui `UntangleScreenHeader` — 피처 로컬 헤더 복제 금지.
- `data/` — service 경로는 **앞슬래시 없는 상대 경로**가 규약이다(공유 Retrofit baseUrl이 `/api/v1/`로 끝나 앞슬래시를 붙이면 버전 프리픽스가 사라진다). Repository는 실패를 그대로 던지고, ViewModel이 `runCatchingCancellable`로 잡아 문구를 고른다.
- `domain/` — `ReportType` + Repository 인터페이스 4종(`PrivacyRepository`는 화면 이용 기록 스위치 값, `CalendarLinkRepository`는 연결한 캘린더). **UseCase 층 없음** — 도메인 동작이 전부 Repository 한 호출이라 감싸면 위임만 하는 층이 생긴다. ViewModel이 Repository를 직접 주입받는다.

## 앱 초기화 (`DELETE me`)
불변식은 `AccountRepositoryImplTest`가 잠근다(실패 시 세션 유지·취소·폐기 실패). 코드·테스트가 말하지 않는 것만:
- 사용자가 읽는 라벨은 **"앱 초기화하기"** — 계정을 만든 적 없는 게스트에게 "계정 삭제"는 무엇이 지워지는지 알려주지 못한다. 서버 계약(`DELETE me` + `TokenManager.forgetSession(accountDeleted = true)`)은 그대로다.
- **지우는 일은 이 피처가 하지 않는다** — 서버 삭제가 성공하면 `forgetSession(accountDeleted = true)`를 부르고, 저장소는 각 소유 모듈이 등록한 `CacheCleaner`를 `core:auth`가 실행해 비운다. 로컬 삭제 실패도 실패로 던진다. 재시도는 `retryDeletedAccountCleanup()`으로 서버 삭제가 확인된 미완료 로컬 삭제만 먼저 마친다. 강제 로그아웃의 정리 대기를 서버 계정 삭제 성공으로 취급하지 않는다.
- 설정은 세션만 지우며 Activity·Intent·Navigation을 모른다. 세션이 지워지면 app 조립이 현재 인증 상태와 백스택으로 Login 이동을 판정한다.
- 성공 스낵바·상태 리셋 없음(세션 clear가 이 화면을 걷어낸다). 진행 중엔 삭제 행 **+ 헤더 뒤로가기**를 막는다 — 이탈은 왕복을 자르고, 서버가 이미 처리했으면 기기에만 데이터가 남는다.

## 알림 설정
분기 동작은 `NotificationSettingsViewModelTest`가 잠근다. 그 밖의 제약:
- 토글은 둘이다: **할 일 리마인더**(`reminderEnabled`)와 **광고성 정보 수신 동의**(`pushEnabled`, 묻기 전 `null`은 꺼짐으로 보인다). **둘 다 저장된 값 ∧ OS 알림 허용일 때만 켜져 보인다** — 저장 값과 OS 상태는 별개지만 알림이 꺼져 있으면 아무것도 오지 않으므로 켜진 것으로 보여선 안 된다. OS 상태는 `LifecycleResumeEffect`로 화면이 보일 때마다 다시 읽는다(시스템 설정에서 바꾸고 돌아오는 경로).
- **OS 알림이 꺼진 채 어느 토글이든 켜면 저장하지 않고 `core:ui`의 `NotificationPermissionDialog`를 띄운다** — "허용하러 가기"가 OS 앱 알림 설정을 연다. 런타임 권한 대화상자는 띄우지 않는다(요청은 `feature:todo`의 동의 시트만 한다).
- 허용 여부는 `areNotificationsEnabled()`라 Android 12 이하에서도 앱 알림을 끄면 꺼짐으로 읽는다. 분석 사용자 속성 `notif_permission`은 런타임 권한이 없는 OS면 `n_a`다(minSdk 28). 속성은 화면 복귀의 시스템 조회에서 갱신하며, 할 일 탭 복귀·권한 요청 결과의 갱신은 `feature:todo`가 소유한다.
- **예약·취소와 서버 반영은 여기가 아니다** — 이 화면은 `core:datastore`의 두 값을 쓰기만 하고, 알람표 반영과 서버 `reengagementEnabled` 동조는 `feature:notification`이 한다(그 모듈을 의존하지 않는다).

## 기기 캘린더 연동
흐름의 분기는 `CalendarLinkViewModelTest`가 잠근다. 그 밖의 제약:
- **권한 요청·권한 조회·앱 설정 열기·화면 복귀 재확인·온라인 여부는 `CalendarLinkRoute.kt`에만** 둔다. ViewModel은 그 결과를 Intent로 받는다. 읽기·쓰기 권한은 화면에 들어오자마자 함께 묻고, 권한 없이 토글을 켜면 다시 묻지 않고 시스템 설정 안내를 띄운다.
- 연동 여부는 이 화면만 판단한다. 설정 화면은 연결 상태를 모르고 이 화면으로 가는 행 하나만 둔다.
- 연결은 `core:database` `calendar_link` 한 행에 고른 캘린더 값과 `is_writable`을 그대로 쓰는 것이다. 끄기는 확인 창에서 고른 범위로 `EventDao.unlinkCalendar`를 부르는 것이고, 연결 행·맞춘 상태·일정 사본을 한 트랜잭션에서 정리한다. "오늘 이후 일정 제거"는 지금 시각 전에 시작한 회차를 남기고, "모든 일정 제거"는 연결한 캘린더의 회차를 모두 지운다. 사본 맞추기는 `:sync`가 그 표를 관찰해 한다(이 모듈은 `:sync`를 모른다). 서버 사본 삭제는 아직 없지만 오프라인이면 끄지 않고 안내만 한다.
- 캘린더 목록은 `core:calendar` `CalendarProviderReader`로 읽고 화면에는 `domain/model/DeviceCalendar`로 옮겨 보인다.

## 화면 이용 기록 스위치
- 끄는 대상은 **Microsoft Clarity 세션 리플레이 하나**. 제목은 개인정보 처리방침 §2-가의 항목명 그대로 — "사용성 분석" 같은 넓은 이름은 GA4·Crashlytics까지 끄는 것으로 읽힌다.
- **이 모듈은 Clarity를 알지 못한다** — `PrivacyRepositoryImpl`이 화면용 `PrivacyRepository`와 함께 `SessionRecordingPreference`도 구현하고 `PrivacyRepositoryModule`이 둘 다 `@Binds`한다. SDK는 core:analytics에 갇혀 있다.
- ⚠️ **dev 빌드로는 옵트아웃의 효과를 관찰할 수 없다** — Clarity SDK가 `prodImplementation`이라 dev APK엔 `StubSessionRecorder`가 바인딩되고 그 구현은 preference를 주입받지도 않는다. 스위치는 값만 저장한다. 실제 동작 확인은 prodRelease에서만 성립.
- 캡션이 "끄기 전 기록은 남는다"를 밝히는 이유: SDK에 회수 API가 없어 이미 업로드된 세션은 그대로다.
- 새 설치의 수집 기본값은 켜짐이지만, 저장된 선택의 읽기 실패·파일 손상은 수집 거부로 처리한다. 일시적인 읽기 실패는 재시도하고 회복되면 저장된 선택을 따른다.
- 저장 위치는 이 피처가 소유하고 세션 폐기가 **건드리지 않는** `untangle_privacy`(`data/local/PrivacyPreferencesDataSource` — `CacheCleaner`로 등록하지 않는다).

## 관례
- 신고 wire 코드 4종(`INACCURATE`/`INCOMPLETE_RESPONSE`/`CONTENT_REPORT`/`OTHER`)은 feature:chat 신고 경로와 **같은 서버 계약** — enum은 각자 소유하되 wire 값은 정렬을 유지한다. 신고 시트 UI `UntangleReportSheet`(core:ui)는 chat과 공동 소비한다.
