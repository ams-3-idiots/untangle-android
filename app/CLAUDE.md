# :app — Composition root(전체 조립 전용, 화면/비즈니스 로직 0)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 앱을 하나로 **조립하는 유일한 지점**. 피처들을 모아 Nav3 host를 세우고, Hilt 최상위 그래프와 `Application`을 소유한다.
- 제품 로직은 여기 없다 — 전부 피처로 내린다. app은 "어떻게 배선하느냐"만 안다.
- **화면 전환·백스택 배선의 유일한 지점** — `NavDisplay`에 전환 3종(`transitionSpec`/`popTransitionSpec`/`predictivePopTransitionSpec` = 수평 슬라이드, `ScreenTransitions.kt`가 조립하고 값은 `UntangleTheme.motion`) · `onBack = navigator::goBack`(시스템 back도 Navigator 경유) · `entryDecorators`(SaveableStateHolder + **ViewModelStore** — 없으면 엔트리 `hiltViewModel()`이 Activity 스코프라 목적지를 떠나도 화면 상태가 남는다)를 전부 명시한다. 불변식 정본은 `navigation-conventions` §A 6~8.
- 유일하게 `feature:*`를 의존하는 모듈(계약 §1.4). 피처는 **login · chat · todo · settings · notification · onboarding · timer** 7개(notification만 화면이 없다) — **로그인 게이트를 이 모듈이 소유한다**(2026-08-07) — `MainActivityViewModel`이 `authState × onboardingChatDone`을 조합해 Splash/Login/App을 고르고 `MainActivity`가 그린다(NIA `MainActivityViewModel` 형상). 무엇을 그릴지 고르는 일은 조립이고 그 두 신호는 어느 한 피처의 것이 아니다. 피처는 분기가 부르는 화면(`LoginRoute()`)일 뿐이라 feature↛feature는 그대로다. 앱 콘텐츠 안쪽 `RevisitHost(...) { UntangleApp() }`는 여전히 슬롯 주입.

## 루트 게이트 (`MainActivity` + `MainActivityViewModel`, 2026-08-07)
- **판정 2신호**: `TokenManager.authState`(core:auth) × `onboardingChatDone`(core:datastore). 둘을 `combine`하므로 전부 첫 방출을 마칠 때까지 `Loading`이다 — 콜드스타트에 prefs 로딩이 늦어 강제 온보딩 챗 시트가 뜨기 전에 홈이 노출되는 플리커가 구조적으로 없다.
- **`MainActivityUiState`는 값을 싣지 않는다**(`Loading`·`Login`·`App` 전부 `data object`). `onboardingChatPending`은 **payload가 아니라 형제 `StateFlow`**로 나가되 **위 `combine`과 같은 방출에서 세워진다**(별도 flow의 자기 초기값에서 출발시키면 App 첫 프레임엔 반드시 false라 강제 시트 전에 홈이 노출된다). 이 값은 앱을 쓰는 도중 true→false로 뒤집히는데(feature:chat이 시트 진입 순간 플래그를 쓴다), `App`이 그것을 payload로 나르면 `AnimatedContent`의 `targetState`가 바뀌어 **화면 전환**으로 읽힌다 — 앱 콘텐츠가 새 컴포지션에서 다시 만들어지고 `NavDisplay` 백스택·`Navigator`가 통째로 유실된다. #217이 `GateStage` enum으로 우회하던 문제를 **원인 쪽에서** 없앤 형태라 그 enum은 삭제됐다.
- **`onboardingChatPending`의 초기값 `false`도 계약**이다 — 아래 시트 래치는 true에 걸려 **한 번 잠기면 풀리지 않으므로**, 이미 온보딩을 마친 사용자가 한 프레임이라도 true를 보면 닫을 수 없는 시트에 갇힌다.
- **계측 신원 배선도 여기다**(2026-08-08) — `MainActivityViewModel`이 `tokenManager.userId` 한 스트림을 관찰해 `AnalyticsHelper.setUserId`·`app_user_id` user property·`SessionRecorder.setUserId`를 세운다. 세션이 바뀌는 모든 경로(로그인·회전·하이드레이션·세션 소실[강제 로그아웃·앱 초기화] 네 갈래)가 그 스트림으로 수렴하므로 경로별 중복 배선이 없고, `core:auth`는 계측 벤더를 모른 채 값만 노출한다. **알려진 대가**: `login_completed`(feature:login이 `persist()` 직후 발화)가 이 관찰자보다 한 프레임 빠를 수 있어 그 이벤트 하나에 `user_id`가 안 붙을 수 있다 — 이후 이벤트는 전부 붙고, 계측 신원의 주 용도는 BigQuery 세션 간 조인이라 그 한 건의 부재는 감수한다.
- **유입 경로 계측도 여기다**(#263) — `MainActivityViewModel.init`이 `attribution/InstallAttribution.captureOnce()`를 fire-and-forget으로 건다. Play Install Referrer(`core:analytics` `attribution/`)를 설치당 1회 읽어 `entry_medium`·`entry_source` user property를 세우고 `core:datastore` `untangle_install` 마커로 재조회를 막는다. utm→분류 매핑과 property 이름은 **app**(`attribution/EntryPoint`)이 갖는다 — 계측 seam은 분류 체계를 모른다(§3-B). 게이트 판정을 기다리지 않으므로 SDK 자동 `first_open`엔 property가 붙지 않고 이후 이벤트부터 붙는다 — GA4 UI 리포트는 사용자 범위 해석이라 영향이 없지만, **BigQuery에서는 `first_open` 행에 `entry_*` 키가 없으므로** 채널별 퍼널의 첫 단계는 `user_pseudo_id`로 뒤 이벤트의 값을 조인해야 한다.
- **하이드레이션은 `MainActivityViewModel.init`의 `tokenManager.start()`가 건다**(멱등) — core:auth가 생성자에서 관찰을 걸면 "누가 먼저 주입하느냐"에 시점이 달리고 아무도 주입하지 않으면 아예 돌지 않는다. `Application`은 얇게 둔다.
- **알림 권한 자동 요청도 여기서 한다**(#314 · 개정 #326) — `POST_NOTIFICATIONS`는 사용자가 온보딩을 마치고 홈에 도착했을 때 `UntangleApp`이 요청한다. 온보딩 챗 강제 시트가 덮고 있는 동안은 요청하지 않는다(시스템 다이얼로그가 그 시트 위에 겹치므로). Android 13 미만은 런타임 알림 권한이 없어 요청하지 않는다. 요청 횟수는 `core:datastore`의 기기 수명 스토어 `untangle_settings`(`SettingsPreferencesDataSource.notificationPermissionRequestCount`)에 누적한다 — 강제 로그아웃도 앱 초기화도 이 스토어를 지우지 않아 요청이 되살아나지 않는다. 기록하는 것은 허용 여부가 아니라 요청한 횟수이고, 허용 여부의 정본은 시스템이다.
  - **상한 2회는 `feature:settings`의 리마인더 토글과 공유하는 카운터**다(진입점 구분 없음 — #326 D9). 상수 `MAX_NOTIFICATION_PERMISSION_REQUESTS`가 두 모듈에 각각 있고 한쪽만 바꾸면 결정이 깨진다.
  - **요청 직전에 `checkSelfPermission`으로 시스템 값을 확인한다** — 이미 허용된 상태에서는 `launch`가 대화상자 없이 즉시 답해서, 그 경로에서 횟수를 올리면 사용자가 본 적 없는 요청이 설정 화면 몫까지 소진시킨다. 횟수는 답을 기다리지 않고 요청 직전에 올린다. `SCHEDULE_EXACT_ALARM`은 요청하지 않는다(`:notification`의 결정, `notification/CLAUDE.md` 참조) — 정확 알람 권한 없이도 `:notification`이 비정확 경로로 대체한다.
- `app → core:auth`는 루트 게이트 판정 전용, `app → core:datastore`는 **루트가 소유하는 상태 전용**이다(계약 §2 예외) — 게이트 판정 신호 읽기 + 설치 수명 계측 마커(`untangle_install`) 읽기·쓰기 + 알림 권한 요청 횟수(`untangle_settings`의 `notificationPermissionRequestCount`) 읽기·쓰기까지. 셋 다 제품 데이터가 아니라 조립 지점의 시스템 관문 판정이고, 알림 권한 마커는 매니페스트 선언을 가진 모듈이 `app`이라는 점도 같은 근거다. 제품 데이터의 저장·조회·동기화는 여전히 피처 몫이라 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다.

## 여기 두는 것
- `UntangleApplication` — `@HiltAndroidApp`, DI 그래프 루트. **알림 재동기화 관찰의 시작점**(`TaskReminders.start()`)도 여기 — 조건 판정·조회·예약은 전부 `feature:notification`이 갖고 app 은 시작 *시점*만 정한다(Room 을 읽지 않으므로 아래 데이터 계층 규칙은 그대로다). **대화 기록 wipe 관찰의 시작점**(`ChatHistoryWipe.start()`)도 같은 자리 — 세션 소실 판정과 `ChatDatabase` 비우기는 `feature:chat`이 갖고 app 은 시작 시점만 정한다.
- `MainActivity` — `@AndroidEntryPoint`, `enableEdgeToEdge`, `UntangleTheme` + `Surface` 아래 `UntangleApp()` 세팅. **세션 리플레이 초기화(`SessionRecorder.start()`)도 여기**(#202) — Clarity가 Application이 아니라 **스타트업 Activity의 `onCreate`**를 요구한다. 재생성 시 재진입은 seam이 흡수. Clarity는 **prod flavor 전용**이라 dev APK에는 SDK 자체가 없다(#257) — dev에서는 이 seam이 no-op이라 호출부는 그대로 두고 수집만 사라진다. `LocalAnalyticsHelper`·`LocalSessionRecorder`·`LocalJankReporter`를 컴포지션에 provide.
- **알림 탭 → 할 일 열기 브리지(#302)** — `AndroidManifest.xml`의 `MainActivity`에 `android:launchMode="singleTop"`. `handleReminderIntent`(콜드=`onCreate`의 `savedInstanceState == null`·웜=`onNewIntent` 단일 접점, `reminder_opened` 발화도 이 접점)가 인텐트 `data` URI에서 읽은 할 일 id를 Activity 필드 `reminderTodoId: MutableState<String?>`(Activity→컴포지션 브리지, 프로세스 데스 생존은 `core:navigation`의 `pendingTodoId`가 맡으므로 plain `mutableStateOf`로 충분)에 놓는다. `UntangleApp`이 `LaunchedEffect`에서 `navigator.requestOpenTodo(id)` 호출 후 브리지를 비운다 — `App` 단계에서만 읽으므로 로그인 중 탭한 알림은 홈 도착 뒤 처리된다.
- `UntangleApp()` 조립 — `core:navigation`의 `rememberNavigator()`를 **소비**([TEA-241]). 백스택/오버레이 state와 조작(`onNavigate` 람다·`showChat`)은 더 이상 app이 소유하지 않고 `Navigator`/`NavigationState`가 소유. app은 `navigator.state.backStack`을 `NavDisplay`에, `navigator::navigate`(+ 스낵바 hoist용 `onShowSnackbar`)를 각 피처 helper(`todoEntry`)에 전달할 뿐.
- **앱 라우터(얇음)** — Chat 오버레이 렌더만 담당: `navigator.state.chatOverlay?.let { chat -> ... }`로 열려 있을 때만 앱 소유 `ModalBottomSheet`(`onDismissRequest = navigator::dismissChat`)를 세우고 `ChatSheet(itemId = chat.itemId)` 표시(가시성+인자를 단일 `ChatRoute?` 필드에서 함께 읽음). "ChatRoute는 백스택이 아닌 오버레이"라는 **분기 판단은 `Navigator.navigate`로 이관**됨(app은 상태만 보고 그림).
- **온보딩 챗 강제 시트(#131 · 강제 범위 개정 #152 · feature:onboarding 분리 S1 #369)** — `MainActivityViewModel.onboardingChatPending`이 true면 navigator/chatOverlay를 거치지 않고 app 레벨에서 `UntangleBottomSheet`를 무조건 렌더(스크림 탭·스와이프 다운·백 프레스 전부 차단, 내용은 `feature:onboarding`의 `OnboardingSheet(onDismiss)`). **완료 플래그가 시트 진입 시점에 서므로**(#152 — `feature:onboarding`의 ViewModel이 `init`에서 진입 즉시 기록) `onboardingChatPending`은 곧 false로 흐른다: pending만 보고 렌더하면 시트가 대화 도중 사라진다 → `onboardingSheetHeldOpen`(plain `remember`) 래치가 한 번 열린 시트를 [홈으로 가기]의 `onDismiss`까지 **이번 세션 동안** 잡아 둔다. 래치를 `rememberSaveable`이 아닌 plain `remember`로 두는 것은 이제 **정책 그 자체**다 — 프로세스가 죽으면 재트랩 없이 홈으로 가고, 강제는 최초 1회 세션으로 소진돼 **다음 실행에도 다시 뜨지 않는다**(#152: dismiss 불가 시트에서 AI 호출이 계속 실패하면 홈에 갈 방법이 없던 락 해소 — 근거는 `feature:chat/CLAUDE.md` `[#152]`).
- **챗 자동 오픈 허용 신호(#148)** — 오늘 할 일이 0개면 홈이 스스로 챗을 띄운다. **여는 조건 판정과 프로세스당 1회 가드는 feature:todo**가 쥐고, app은 "지금 자동으로 띄워도 되는 상황인가"만 알려준다: `!showOnboardingChat && !revisitCovering && navigator.state.chatOverlay == null`. 셋 다 app만 아는 사실이다 — ① 온보딩 챗 강제 시트가 떠 있는 동안 ② 회고(`RevisitHost`, feature:todo 슬롯 게이트 #141)가 화면을 덮고 있는 동안(회고 CTA가 직접 챗을 연다 — 겹치면 서로의 진입을 덮어쓴다) ③ 챗 오버레이가 이미 열려 있을 때(회고 CTA가 막 띄운 `ChatRoute(startMode = BRAIN_DUMP)`를 **인자 없는** 자동 오픈이 갈아치우는 경합 방지). 덮임 여부는 `RevisitHost`의 `content` 슬롯이 넘겨주는 `revisitCovering`으로 읽는다. 신호는 값이 아니라 **`rememberUpdatedState`로 `todoEntry(autoOpenChatEnabled: State<Boolean>)`** 에 넘긴다 — `NavDisplay`는 엔트리를 백스택 내용으로만 `remember`해서 `entry { }` 람다가 캡처한 **값**은 백스택이 바뀔 때까지 갱신되지 않고, "회고 판정 중"의 `false`가 그대로 굳으면 자동 오픈이 영영 막힌다.
- **스낵바 호스팅(NIA 형태, issue #71)** — `UntangleApp()`이 **단일 `SnackbarHostState`를 소유**하고 투명 `Scaffold`(`containerColor = Color.Transparent`로 부모 `Surface` background.gray 배경 투과 · `contentWindowInsets = WindowInsets(0)`로 콘텐츠가 자기 인셋 소유 · `snackbarHost`에 `navigationBarsPadding()` 적용해 제스처 내비와 겹침 방지)의 `snackbarHost` 슬롯에 건다. 피처는 스낵바를 직접 호스팅하지 않고 `onShowSnackbar: suspend (String, String?) -> Boolean` 콜백(= `snackbarHostState.showSnackbar(...) == ActionPerformed`)을 hoist 받아 소비(`todoEntry`·`archiveEntry`·`settingsEntry`)(`todoEntry(onNavigate, onShowSnackbar)`로 전달). **문서화된 예외(#134)**: Chat 오버레이 시트는 별도 window라 app 호스트가 도달하지 못해(시트 뒤에 그려짐) 시트 자체가 스낵바를 호스팅한다 — `ChatSheet(itemId, onDismiss)`는 메시지 콜백을 받지 않는다. NavDisplay는 Scaffold content 람다 안에서 `padding`을 적용받는다(edge-to-edge라 실질 0).
- `di/JankStatsModule` — `@InstallIn(ActivityComponent)` JankStats 설치(`dagger.Lazy<JankStats>`, Window·OnFrameListener·`createAndTrack`). 리스너는 매 프레임을 core:ui `jank/`의 `JankReporter`(@Singleton 집계 버킷)로 위임(TEA-251) — per-frame 로깅 없음. `MainActivity`가 onResume/onPause 토글 + onStop `onAppBackground()` flush + `LocalJankReporter` CompositionLocal 제공, `UntangleApp()`이 백스택 top·Chat 오버레이에 `TrackPageJank` 페이지 태깅.
- `attribution/EntryPoint`(internal, 순수 매핑 + property 이름 상수) · `attribution/InstallAttribution`(설치당 1회 절차: 마커 확인 → `InstallReferrer.fetch()` → 매핑 → `setUserProperty` 2회 → 마커. 일시 실패는 `MAX_ATTEMPTS = 3`까지 다음 콜드스타트로, 소진 시 `unknown` 확정. 마커 쓰기 `IOException`은 삼킨다 — 다음 실행이 같은 값을 다시 세팅한다).
- google-services 플러그인 적용(`google-services.json`은 `src/<flavor>/`), 앱 매니페스트·아이콘·테마 리소스.
- **Meta SDK(`facebook-core`) 링크와 그 매니페스트 구성** — 인스타/페북 앱 설치 광고 어트리뷰션(#214). **격리 모듈이 없는 것이 결정이다**: SDK가 자기 `FacebookInitProvider`(ContentProvider)로 스스로 초기화하고 구성은 매니페스트 meta-data로 읽으므로 **우리 코드가 참조할 심볼이 0개**고, 담을 코드가 없는 모듈은 `build.gradle.kts`와 빈 매니페스트만 남는다. `import com.facebook.` 이 저장소 전역 **0건**인 것이 이 배치의 불변식이다 — 그것이 깨지는 순간 캡슐화할 대상이 생기므로 모듈 판단을 다시 해야 한다.
  - **초기화 호출을 `UntangleApplication`에 두지 않는다.** SDK v4.18+ 는 자동 초기화라 `AppEventsLogger.activateApp`·`FacebookSdk.fullyInitialize` 직접 호출이 불필요하고, 자격증명이 비면 `sdkInitialize`가 검증 단계에서 던져 `ActivityLifecycleTracker.startTracking`에 도달하지 못한다 — "값이 없으면 비활성"은 SDK가 이미 보장하고, 그 예외는 provider가 삼켜 `"Failed to auto initialize the Facebook SDK"` 로그만 남기므로 **크래시 경로도 없다**.
  - **`com.facebook.sdk.AutoInitEnabled`는 선언하지 않는다.** 기본 `true`여야 `fullyInitialize()`가 돈다 — `false`로 두면 초기화를 막는 것이 아니라 그 한 단계만 건너뛴다(`sdkInitialize` 순서: 자격증명 검증 → `sdkInitialized.set(true)` → `if (getAutoInitEnabled()) fullyInitialize()` → `if (AutoLogAppEventsEnabled) startTracking(...)`). 그 플래그가 사는 자리는 수집 거부 토글을 도입할 때의 **동의 후 활성화(지연) 패턴**이지 안전 게이트가 아니다.
  - **`ApplicationId` 값의 `fb` 접두는 오타가 아니다.** 값이 숫자로만 이루어지면 매니페스트 파서가 `Number`로 넘겨 SDK가 `"App Ids cannot be directly placed in the manifest"`로 던진다. SDK는 `fb` 접두를 떼고 읽으므로 실제 App ID는 그 뒤 숫자다.
  - **광고 관련 권한 5종 `tools:node="remove"` 는 `AdvertiserIDCollectionEnabled=false`와 짝**이다 — GAID를 수집하지 않는다는 결정(iOS의 IDFA 미수집 대응)과 Play 데이터 보안 신고("광고 ID 미사용")가 매니페스트와 어긋나면 심사가 막힌다. 뒤 2종(`ACCESS_ADSERVICES_CUSTOM_AUDIENCE`·`ACCESS_ADSERVICES_TOPICS`)은 `facebook-core`가 들여오는 Privacy Sandbox 광고 표면이라 같은 결정에 걸린다.
  - **dev flavor 는 앱 이벤트를 보내지 않는다**(`src/dev/AndroidManifest.xml`에서 `AutoLogAppEventsEnabled=false` + `tools:replace="android:value"` — main이 명시적으로 `true`라 claim 없이는 병합기가 충돌로 실패한다). **축이 build type이 아니라 flavor인 것이 요점이다** — `devRelease`는 debug 서명일 뿐 실제 릴리스 빌드라, build type으로 막으면 `.dev`로 끝나는 applicationId가 prod Meta 앱에 이벤트를 보낸다. `google-services.json`을 flavor로 가른 것과 같은 이유다. Events Manager에는 GA4의 `traffic_type` 같은 내부 트래픽 필터가 없어 한번 섞이면 걷어낼 수단이 없다. 캠페인 귀속은 어느 쪽이든 무관하다(내부 설치엔 Play referrer가 없다) — 지키는 것은 이벤트 수다. dev에서도 SDK 초기화와 구성 조회는 그대로 돌고 앱 이벤트만 멈춘다. 파이프라인 전체를 태워 보려면 `prodRelease`를 빌드한다.
  - **`BIND_GET_INSTALL_REFERRER_SERVICE`는 남긴다.** 전이 의존 `com.android.installreferrer`가 들여오는 것이고, Meta가 Android에서 설치를 귀속하는 통로가 기기 식별자가 아니라 **Play 설치 referrer 문자열**이다 — 이 권한을 지우면 광고 ID를 막은 자리에서 어트리뷰션이 통째로 사라진다.

## variant 매트릭스

| variant | 용도 | Firebase | 서명 | applicationId |
|---|---|---|---|---|
| devDebug | 개발 | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devRelease | 스토어 전 release 로그 확인·QA(minify) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devBenchmarkRelease | Macrobenchmark 측정(`androidx.baselineprofile`이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devNonMinifiedRelease | Baseline Profile 생성(`androidx.baselineprofile`이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| prodRelease | 스토어 | untangle-a5c8e | upload 키 | `untangle.ai.kr` |

prod는 스토어 빌드 하나만 산다 — `prodDebug`는 convention plugin이, `prodBenchmarkRelease`·`prodNonMinifiedRelease`는 이 모듈 `build.gradle.kts`의 `androidComponents` `beforeVariants`가 비활성화한다. 그래서 벤치마크·프로필 생성 variant는 dev flavor에만 있다(`:baselineprofile`도 dev를 탄다). 서명은 **dev 넷 = debug 키 / prodRelease = upload 키**이며, dev 산출물끼리 덮어 설치돼야 하므로 `onVariants`가 dev flavor 전체의 signingConfig를 debug 키로 덮는다. `google-services.json`은 `app/src/<flavor>/`에 있고 루트 파일은 없다 — 폴백을 차단해 잘못된 프로젝트로 로그가 새지 않게 한다.

## 여기 두지 않는 것
- 화면 UI·MVI·UseCase·데이터 접근 → 해당 `feature/*`.
- NavKey 정의 → `core:navigation`. 테마/컴포넌트 → `core:designsystem`/`core:ui`.
- 데이터 접근(Room/Retrofit/DataStore) → 각 `feature/*`의 `data/` 패키지 **Repository**(app은 제품 데이터 계층을 직접 만지지 않는다 — 예외는 루트 소유 상태뿐: 게이트 판정 신호·설치 수명 계측 마커·알림 권한 요청 여부 마커, 위 "루트 게이트" 절).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(실제 선언): `feature:login`·`feature:chat`·`feature:todo`·`feature:settings`·`feature:notification`(화면 없는 피처 — 알림 예약 시작점 한 줄)·`feature:timer`(집중 타이머 — `timerEntry()` 백스택 목적지), `core:analytics`·`core:designsystem`·`core:navigation`·`core:ui`, Nav3 `navigation3-runtime`+`navigation3-ui`. (`core:common`은 피처/`core:ui` 통해 transitive, JankStats 타입은 `core:ui`가 api-expose.)
- `core:analytics`는 `core:ui`의 `api(core:analytics)`로도 들어오지만 **직접 선언한다** — `MainActivity`·`MainActivityViewModel`이 `AnalyticsHelper`·`SessionRecorder`를 직접 주입받으므로 빌려 쓰지 않고 좌표를 명시한다(매트릭스에 이미 허용된 셀이라 계약 변경 없음).
- 매트릭스상 추가 허용이지만 조립에 불필요해 **미선언**: `core:common` (#23로 `core:model` 제거).
- 외부 좌표 중 **`libs.facebook.core`(Meta SDK)만 app이 단독 소비**한다 — 프로젝트 간 의존이 아니라 모듈 그래프·매트릭스 불변이고, 이것을 감쌀 core 모듈을 두지 않는 근거는 위 "여기 두는 것"의 Meta SDK 절.
- 금지: 다른 어떤 것도 app을 의존 못함(최상위). app→core 방향만 유효.

## 관례
- Composition root는 얇게 유지 — 로직이 늘면 피처로 밀어낸다.
- 피처는 서로 모른다. 피처 간 이동은 `NavDisplay`가 모은 entryProvider + `onNavigate(NavKey)`로만 성립.
- 백스택 홈 = `TodoRoute`(start), 그 위로 push되는 목적지는 `ArchiveRoute`·`SettingsRoute`·`PrivacyRoute`·`NotificationSettingsRoute`·`TimerRoute(taskId)`, Chat = 오버레이 시트.
- 새 백스택 목적지는 `entryProvider` 등록과 `analyticsScreenName()` 등재가 짝이다 — 후자가 빠지면 화면 집계가 `unknown`으로 뭉친다.

## 관련 모듈
- `:feature:{todo,chat,onboarding}` — 각 진입점(`todoEntry`/`ChatSheet`/`OnboardingSheet`)을 여기서 통합.
- `:core:navigation` — 조립이 소비하는 `NavKey`(`TodoRoute`/`ChatRoute` 외 백스택 목적지 전부) 정본.
- `:core:designsystem`·`:core:ui` — 앱 셸 테마·JankStats 토대.
