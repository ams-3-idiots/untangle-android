# :feature:settings — 설정·알림 설정·개인정보 처리 화면 + 신고/계정 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **화면 3개(한 뎁스)**:
  - **설정** — 그룹 카드 4개: [알림 설정] · [피드백 보내기·문의하기] · [이용약관·개인정보 처리(하위 화면 진입)] · [앱 초기화하기] + 앱 버전 캡션. 진입은 todo 홈 [≡] 메뉴 "설정".
  - **알림 설정** — 할 일 리마인더 토글 하나. 앱 토글과 OS 권한이 별개 상태라(#326 D11) 이 화면이 둘을 함께 다룬다.
  - **개인정보 처리** — 개인정보 처리방침 링크 + **화면 이용 기록 스위치**. 둘이 한 화면인 것이 계약이다: 처리방침 §5·§7이 "설정에서 거부할 수 있다"고 약속한 그 스위치라, 약속을 읽고 온 자리에서 바로 닿아야 한다.
  - **이용약관은 설정 최상위**에 남는다 — 개인정보 처리가 아니라 서비스 계약이다.
- 세 화면 다 **일반 백스택 push**(`core:navigation`의 `SettingsRoute`·`PrivacyRoute`·`NotificationSettingsRoute` NavKey — 오버레이 아님). 설정에서의 이동은 `SideEffect.Navigate(<NavKey>)`를 app 호스트로 hoist(피처는 백스택을 소유하지 않는다).
- **core:analytics `SessionRecordingPreference`의 유일한 바인딩 제공처**(#209) — 세션 리플레이 seam이 저장소를 모른 채 사용자 선택을 읽게 하는 어댑터를 소유한다.
- **원격 신고/계정 슬라이스를 소유한다**: `data/remote/`에 피처 소유 Retrofit service 2종 — `ReportService`(`POST report`)·`AccountService`(`DELETE me`). 경로는 **앞슬래시 없는 상대 경로**가 규약이다 — 공유 Retrofit baseUrl이 이미 `/api/v1/`로 끝나므로, 앞슬래시를 붙이면 버전 프리픽스가 사라진다.

## 공개 표면
- **`SettingsRoute`/`settingsEntry` + `PrivacyRoute`/`privacyEntry` + `NotificationSettingsRoute`/`notificationSettingsEntry` 여섯만 public**(루트 패키지). 나머지(Contract·ViewModel·Screen·행 컴포저블·data·domain)는 전부 `internal`.

## 여기 두는 것
- `SettingsRoute.kt` / `PrivacyRoute.kt` / `NotificationSettingsRoute.kt` — public 진입점(stateful 호스트) + Nav3 entry helper. 이동·back·스낵바는 app 호스트로 hoist(`onBack`·`onNavigate`·`onShowSnackbar`). **권한 launcher·시스템 설정 인텐트·`checkSelfPermission`은 `NotificationSettingsRoute.kt`에만 있다** — ViewModel은 `Build.VERSION`도 `Context`도 모르고 "허용됐는가"를 Intent로 받는다(유닛 테스트에서 `Build.VERSION.SDK_INT`가 0이라 버전 분기를 ViewModel에 두면 검증할 수 없다).
- `presentation/` — `SettingsContract`(State/Intent/Event/SideEffect 통합 파일)·`SettingsViewModel`(`BaseViewModel`)·`SettingsScreen`. 신고 모달은 core:ui `UntangleReportSheet` 소비.
- `presentation/privacy/` — `PrivacyContract`·`PrivacyViewModel`·`PrivacyScreen`. 이 화면이 쥔 상태는 기록 스위치 하나이고, 그 값의 출처는 저장소뿐이다.
- `presentation/notification/` — `NotificationSettingsContract`·`NotificationSettingsViewModel`·`NotificationSettingsScreen`.
- `presentation/component/SettingsRows.kt` — 세 화면이 공유하는 행 어휘(계약 §4-C 화면 전용 컴포저블의 `internal` sibling): `SettingsGroup`(흰 카드 컨테이너, `rows` 목록 사이에 인셋 구분선 자동 삽입 — 설정 목록 화면이 이걸로 그룹 4개를 쌓는다) · `SettingsNavRow`(아이콘+제목+chevron — 하위 화면 진입·모달 열기·외부 링크가 같은 모양이라 한 컴포저블, 카드는 그리지 않고 행만 그린다) · `ExternalLinkRow`(그 위에 `LocalUriHandler` 위임 — 피처는 `Intent`를 모른다 · `runCatching`으로 브라우저 부재 기기의 크래시 금지, 무음 실패 허용) · `SettingsToggleRow`(아이콘+제목+본문+`UntangleToggle`, 선택적 회색 `note` 블록 — 화면 이용 기록과 할 일 리마인더가 같은 카드다, 카드를 직접 그리는 유일한 행) · `DangerActionRow`(앱 초기화하기 — danger 틴트에 chevron 없음, `enabled=false`면 뮤트).
- 두 화면의 상단 헤더는 core:ui `UntangleScreenHeader`(보관함과 공유) — 피처 로컬 헤더 복제 금지.
- `data/remote/` — `dto/ReportRequest`(`@Serializable`) · service 2종(`Response<Unit>` 반환) · RemoteDataSource 2종(`checkResponse` 언랩만, 예외는 그대로 전파). `data/di/` — Service 모듈 2종(공유 `Retrofit`으로 생성) + Repository `@Binds` 모듈 2종. `data/repository/` — 구현 2종: `runCatching` 3분기(HTTP/오프라인/기타)가 **단일 에러 번역 지점**, 원격 결과는 경계 밖으로 Boolean만 내보낸다(전송 타입 노출 없음).
- `domain/` — `model/ReportType`(**선언 순서가 시트 라벨 리스트와 인덱스 정렬 — load-bearing**), Repository 인터페이스 2종. **UseCase 층 없음** — 이 모듈의 도메인 동작은 전부 Repository 한 호출이라, 감싸면 위임만 하는 층이 생긴다. ViewModel이 Repository를 직접 주입받는다(#108이 feature:todo에서 세운 규칙).

## 앱 초기화 계약 (`DELETE me`)
- 사용자가 읽는 행·다이얼로그 라벨은 **"앱 초기화하기"**다 — 계정을 만든 적 없는 게스트 사용자에게 "계정 삭제"는 무엇이 지워지는지 알려주지 못한다. 서버 계약·동작은 그대로다: 이 모듈이 소유하는 파괴적 진입점은 이제 이 하나뿐이고, 여전히 `DELETE me` + `TokenManager.forgetSession()`이다.
- **서버가 성공(2xx/204)으로 받았을 때만** 로컬 wipe를 실행한다. 순서 고정: ① `TaskDao.deleteAll()`(Room 할 일 — soft-delete 원칙의 유일한 문서화 예외) → ② `TokenManager.forgetSession()`(내부적으로 `UserPreferencesDataSource.clear()` — 토큰·온보딩을 한 번의 원자적 `edit`으로 지우고 인메모리 캐시도 비움, 폐기 없음). prefs를 먼저 비우면 게이트가 즉시 전환돼 남은 wipe가 화면 전환과 경합한다.
- wipe 각 단계는 **개별 `runCatching`** — 이 지점에선 서버 계정이 이미 사라져 되돌릴 수 없으므로, 한 단계 실패가 세션 clear를 건너뛰게 하거나(죽은 토큰에 갇힘) 위로 전파돼 크래시가 되어선 안 된다. 실패는 로그만 남기고 반환은 성공.
- wipe 전체는 **`withContext(NonCancellable)`** 안에서 돈다 — ②의 clear가 로그인 게이트를 뒤집어 이 화면의 엔트리와 그 스코프를 걷어내므로, 취소 가능한 자리면 진행 중인 쓰기가 잘린다.
- 대화 기록은 이 wipe가 지우지 않는다 — `feature:chat`이 세션 소실을 스스로 관찰해 비운다(`feature/chat/CLAUDE.md` "대화 기록 보관" 참조).
- 원격 호출은 `runCatchingCancellable` — **취소는 실패 계열이 아니다**. `false`(=서버가 거절했다, 로컬 무변경)로 접으면 서버가 이미 삭제를 처리한 경우까지 "거절"로 보고된다.
- **원격 실패 시엔 로컬 무변경**(실패 스낵바만) — 계정이 서버에 살아 있는데 기기만 비우면 복구 불가.
- 성공 시 상태 리셋·성공 스낵바 없음 — 세션 clear가 이 화면 자체를 걷어낸다. 진행 중엔 `isDeletingAccount`로 삭제 행 **+ 헤더 뒤로가기** 비활성 + ViewModel 이중 가드(중복 `DELETE` 차단 / `Intent.Back` 무시) — 이탈은 `DELETE me` 왕복을 자르고, 서버가 이미 처리했으면 기기에만 데이터가 남는다.

## 알림 설정 (#326)
- **토글이 켜져 보이는 조건은 `reminderEnabled ∧ 알림 권한`**이다. 저장된 토글과 OS 권한은 별개 상태(D11)지만 권한이 없으면 알림이 오지 않으므로, 켜진 것으로 보여선 안 된다. 권한은 `LifecycleResumeEffect`로 화면이 보일 때마다 다시 읽는다 — 시스템 설정에서 바꾸고 돌아오는 경로가 있다.
- **켤 때 권한이 없으면**: 누적 요청 횟수 < 2면 횟수를 올리고 요청, 2를 소진했으면 **묻지 않고 바로** 시스템 알림 설정(`Settings.ACTION_APP_NOTIFICATION_SETTINGS`)을 연다 — OS가 더는 대화상자를 띄우지 않는 지점이라 남은 길이 그것뿐이고, 그 사실을 한 번 더 확인받을 이유가 없다(사용자 결정). **거절하면 저장하지 않는다** — 켜 둔 채 알림이 오지 않는 상태를 만들지 않는다.
- **횟수 증가는 요청 직전**이다(대화상자의 답을 기다리지 않는다) — 답이 오지 않는 경로에서 횟수가 새지 않는다.
- **누적 2회는 `app`의 홈 도착 자동 요청과 공유하는 카운터**다(진입점 구분 없음). 상한 `2`는 두 모듈에 각각 상수로 있고(`NotificationSettingsViewModel.MAX_PERMISSION_REQUESTS` / `app`의 `MAX_NOTIFICATION_PERMISSION_REQUESTS`) 한쪽만 바꾸면 결정이 깨진다. 소진 판정은 상태가 아니라 저장소에서 매번 읽는다.
- Android 12 이하는 `POST_NOTIFICATIONS`가 없어 늘 허용으로 읽고 바로 켜진다(minSdk 28).
- **예약·취소는 여기가 아니다** — 이 화면은 `core:datastore`의 `reminderEnabled`를 쓰기만 하고, 그 값을 알람표에 반영하는 것은 `feature:notification`이다(그 모듈을 의존하지 않는다).

## 화면 이용 기록 스위치 (#209)
- 끄는 대상은 **Microsoft Clarity 세션 리플레이 하나**다. 제목은 개인정보 처리방침 §2-가의 항목명 그대로 — "사용성 분석" 같은 넓은 이름은 GA4·Crashlytics·Performance까지 끄는 것으로 읽힌다.
- **이 모듈은 Clarity를 알지 못한다**: `data/repository/PrefsSessionRecordingPreference`가 `core:datastore`의 `SettingsPreferencesDataSource`를 core:analytics의 `SessionRecordingPreference`로 감싸고 `data/di/SessionRecordingModule`이 `@Binds`한다(core:network `TokenProvider`를 feature:login이 채우는 형상). SDK는 core:analytics 한 모듈에 갇혀 있다(#202).
- **dev 빌드에서는 스위치가 값만 저장한다** — Clarity SDK는 prod flavor 전용이라(`prodImplementation`) dev APK에는 `StubSessionRecorder`가 바인딩되고, 그 구현은 `SessionRecordingPreference`를 주입받지도 않는다. 끌 수집 자체가 없으므로 dev 빌드로는 옵트아웃의 효과를 관찰할 수 없다 — 실제 동작 확인은 prodRelease에서만 성립한다.
- **스위치는 저장된 값만 비춘다** — 탭은 prefs 쓰기만 하고 상태는 구독으로 돌아온다. 낙관적으로 뒤집으면 쓰기 실패 시 "꺼져 보이는데 실제로는 수집 중"이 된다. recorder도 같은 값을 관찰하므로 쓰기 지점이 하나다(여기서 recorder를 직접 부르면 적용과 저장이 두 경로가 된다).
- **행 위치는 개인정보 처리 화면의 처리방침 링크 바로 아래** — §5·§7이 "설정에서 거부할 수 있다"고 약속한 그 스위치라, 방금 그 문장을 읽고 온 자리에 둔다. 설정 최상위가 아니라 한 뎁스 안이며, 처리방침 링크가 그 화면에 함께 있어야 이 위치가 성립한다.
- 캡션이 "끄기 전 기록은 남는다"를 밝히는 이유: SDK에 회수 API가 없어 이미 수집·업로드된 세션은 그대로다. 스위치가 과거까지 지운다고 읽히면 지키지 못할 약속이 된다.
- 저장 위치는 앱 초기화가 **건드리지 않는** `untangle_settings`다(근거 정본: core/datastore/CLAUDE.md).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` + Hilt.
- 명시 선언: **`projects.core.auth`**(앱 초기화 wipe의 `TokenManager.forgetSession()`) · `projects.core.network`(전송 요소·checkResponse) · `projects.core.datastore`(계정 prefs clear + 설정 prefs) · `projects.core.database`(앱 초기화 로컬 wipe의 `TaskDao`) — 전부 이미 허용된 매트릭스 셀. `core:analytics`는 feature convention이 주입한다(#209 바인딩이 이 좌표를 쓴다 — 새 엣지 없음).
- 금지: 다른 `feature:*`(특히 login·chat), `app` 의존.

## 관례
- 신고 wire 코드 4종(`INACCURATE`/`INCOMPLETE_RESPONSE`/`CONTENT_REPORT`/`OTHER`)은 feature:chat 신고 경로와 **같은 서버 계약** — enum 자체는 각자 소유(강한 디커플링)하되 wire 값은 정렬 유지.
- 색/문구 하드코딩 금지 — 화면은 `UntangleTheme` 토큰·한국어 카피. 피드백 제출은 fire-and-forget(시트 즉시 닫고 결과는 스낵바).

## 관련 모듈
- `:core:navigation` — `SettingsRoute`·`PrivacyRoute`·`NotificationSettingsRoute` NavKey(백스택 목적지) 정의처.
- `:core:ui` — `UntangleReportSheet`(도메인-free 공용 신고/피드백 모달, chat과 공동 소비) · `UntangleScreenHeader`(뒤로가기+제목, 보관함과 공동 소비).
- `:core:datastore` — 앱 초기화가 비우는 계정 prefs(토큰 포함, `TokenManager.forgetSession()` 경유) + 기기 수명 설정 prefs(`sessionRecordingEnabled`·`reminderEnabled`·`notificationPermissionRequestCount`). `:core:database` — 앱 초기화가 지우는 `TaskDao`.
- `:core:auth` — `forgetSession()`(세션·prefs clear) 소유자. `:feature:login` — 직접 의존 없음.
- `:feature:notification` — `reminderEnabled`의 **읽는 쪽**. 이 모듈과 서로 의존하지 않고 `core:datastore` 값 하나로만 만난다.
