# :app — Composition root(조립 전용, 화면·제품 로직 0)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`, 네비게이션 불변식의 정본은 `navigation-conventions` §A. 여기는 이 모듈에만 있는 제약만 적는다.

## 역할
- 앱을 하나로 **조립하는 유일한 지점** — Nav3 host, Hilt 최상위 그래프, `Application`, 로그인 게이트를 소유한다. 로직이 늘면 피처로 밀어낸다.
- 유일하게 `feature:*`를 의존하는 모듈. 피처는 **login · chat · todo · settings · notification · onboarding · timer · widget** 8개.
- **화면 전환·백스택 배선의 유일한 지점** — `NavDisplay`의 전환 3종 · `onBack = navigator::goBack` · `entryDecorators`를 전부 명시한다(명시하는 순간 기본값이 사라지므로 `SaveableStateHolder`와 `ViewModelStore`를 함께 넘긴다).

## 루트 게이트 (`MainActivity` + `MainActivityViewModel`)
테스트가 없어 이 절이 유일한 문서다. 각 제약의 상세 근거는 해당 심볼 KDoc에 있다.

- **판정 2신호**: `TokenManager.authState`(core:auth) × `onboardingChatDone`(core:datastore). `combine`이라 둘 다 첫 방출을 마칠 때까지 `Loading`이다 — 콜드스타트에 홈이 강제 온보딩 시트보다 먼저 깜빡이는 일이 구조적으로 없다.
- **`MainActivityUiState`는 값을 싣지 않는다**(`Loading`·`Login`·`App` 전부 `data object`). payload를 실으면 그 값이 뒤집힐 때마다 `AnimatedContent`의 `targetState`가 바뀌어 화면 전환으로 읽히고, 앱 콘텐츠가 새 컴포지션에서 다시 만들어져 `NavDisplay` 백스택과 `Navigator`가 통째로 유실된다.
- **`onboardingChatPending`은 형제 `StateFlow`지만 위 `combine`과 같은 방출에서 세운다** — 별도 flow의 자기 초기값에서 출발시키면 `App` 첫 프레임엔 반드시 false라 강제 시트 전에 홈이 노출된다. **초기값 `false`도 계약**이다(시트 래치는 true에 걸리면 풀리지 않으므로, 이미 온보딩을 마친 사용자가 한 프레임이라도 true를 보면 닫을 수 없는 시트에 갇힌다). **`App`일 때만 true인 것도 계약**이다(저장 플래그만 보면 로그아웃이 조용히 온보딩을 소진시킨다).
- **`notificationPermissionPending`은 그 `combine`에 넣지 않는다** — 게이트 판정 2신호 전용이라 세 번째 신호를 끼우면 첫 방출이 늦어져 스플래시가 길어진다.
- **계측 신원 배선은 여기 한 곳** — `tokenManager.userId` 한 스트림으로 `AnalyticsHelper.setUserId`·`app_user_id` user property·`SessionRecorder.setUserId`·`AttributionTracker.setUserId`를 세운다. 세션이 바뀌는 네 경로(로그인·회전·하이드레이션·세션 소실)가 모두 그 스트림으로 수렴하므로 경로별 중복 배선이 없고, `core:auth`는 계측 벤더를 모른다. **알려진 대가**: `login_completed`가 이 관찰자보다 한 프레임 빠를 수 있어 그 한 건에 `user_id`가 안 붙는다(이후 이벤트는 전부 붙는다).
- **유입 경로 계측도 여기** — `MainActivityViewModel.init`이 `InstallAttribution.captureOnce()`를 fire-and-forget으로 건다. utm→분류 매핑과 property 이름은 **app**(`attribution/EntryPoint`)이 갖는다 — 계측 seam은 분류 체계를 모른다. 게이트 판정을 기다리지 않으므로 SDK 자동 `first_open`엔 property가 안 붙는다 — GA4 UI는 사용자 범위 해석이라 무관하지만 **BigQuery에서는 `first_open` 행에 `entry_*`가 없어** 채널별 퍼널 첫 단계는 `user_pseudo_id`로 뒤 이벤트 값을 조인해야 한다.
- **하이드레이션 시작점은 `MainActivityViewModel.init`의 `tokenManager.start()`**(멱등) — core:auth가 생성자에서 관찰을 걸면 "누가 먼저 주입하느냐"에 시점이 달리고 아무도 주입하지 않으면 아예 돌지 않는다.
- **알림 권한 요청도 여기** — `POST_NOTIFICATIONS`는 사용자가 홈에 도착했을 때 `UntangleApp`이 요청한다. 온보딩 강제 시트가 덮고 있는 동안은 요청하지 않고(시스템 다이얼로그가 시트 위에 겹친다), Android 13 미만은 요청하지 않는다. 횟수는 `core:datastore`의 기기 수명 스토어 `untangle_settings`에 누적한다 — 강제 로그아웃도 앱 초기화도 이 스토어를 지우지 않는다. 요청 횟수는 DataStore에 기록하고 실제 권한 콜백은 `notification_permission_result(source=startup)`로 수집한다. 허용 여부의 정본은 시스템이며, Activity가 포그라운드로 돌아올 때 `notif_permission`을 갱신한다(API 33 미만은 `n_a`).
  - **상한 2회는 `feature:settings`의 리마인더 토글과 공유하는 누적 카운터**다(진입점 구분 없음). ⚠️ 두 모듈의 상수 **이름이 다르다** — app은 `MAX_NOTIFICATION_PERMISSION_REQUESTS`, settings는 `NotificationSettingsViewModel.MAX_PERMISSION_REQUESTS`. 이름으로 grep하면 한쪽만 잡히고, 한쪽만 바꾸면 결정이 깨진다.
- `app → core:auth`는 게이트 판정 전용, `app → core:datastore`는 **루트가 소유하는 상태 전용**(게이트 신호 · 설치 수명 마커 `untangle_install` · 알림 권한 요청 횟수). 셋 다 제품 데이터가 아니라 조립 지점의 시스템 관문 판정이다 — 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다.

## 여기 두는 것
- `UntangleApplication` — `@HiltAndroidApp`. `attributionTracker.start()`가 다른 `start()`보다 **먼저**(Airbridge SDK 계약, `AttributionTracker` KDoc 참조 — dev는 Stub이라 no-op). 그 외엔 **관찰의 시작 *시점*만** 정하는 자리: `TaskReminders.start()`(조건 판정·조회·예약은 `feature:notification`), `ChatHistoryWipe.start()`(세션 소실 판정과 DB 비우기는 `feature:chat`), `TodayTasksWidgetUpdates.start()`(붙어 있는 위젯이 있는지와 갱신 관찰은 `feature:widget`). app은 Room을 읽지 않는다.
- `MainActivity` — `@AndroidEntryPoint`, edge-to-edge, 테마·`Surface`·`UntangleApp()` 세팅, `LocalAnalyticsHelper`·`LocalSessionRecorder`·`LocalJankReporter` provide. **세션 리플레이 초기화(`SessionRecorder.start()`)도 여기** — Clarity가 Application이 아니라 스타트업 Activity의 `onCreate`를 요구한다. Clarity는 **prod flavor 전용**이라 dev APK엔 SDK가 없고 seam이 no-op이 된다(호출부는 그대로).
- **알림·위젯 외부 진입 브리지** — 매니페스트의 `android:launchMode="singleTop"` + `handleEntryIntent`(콜드=`onCreate`의 `savedInstanceState == null`, 웜=`onNewIntent` 단일 접점). `SavedStateHandle`에 최신 URI 하나만 보관해 로그인·Activity 재생성을 지나며, 소비 시 같은 URI일 때만 비워 더 늦게 온 요청을 지우지 않는다. App 단계에서 Navigator의 Home/Add/OpenTodo 요청으로 옮긴다. 위젯 요청은 Chat을 닫고 기존 Todo 시트를 요청한 표면으로 교체한다.
- `UntangleApp()` 조립 — 백스택·오버레이 상태와 조작은 app이 아니라 `core:navigation`의 `Navigator`/`NavigationState`가 소유한다. app은 `navigator.state`를 읽어 그리고 `navigator::navigate`를 피처 helper에 넘길 뿐이며, "ChatRoute는 백스택이 아닌 오버레이"라는 **분기 판단도 `Navigator.navigate`가 갖는다**.
- **앱 레벨 시트 2종**(둘 다 백스택 목적지가 아니다 — Chat은 `navigator.state.chatOverlay`가, 온보딩은 `navigator`와 무관한 게이트 신호가 연다):
  - **Chat 오버레이** — `navigator.state.chatOverlay`가 열려 있을 때만 앱 소유 `ModalBottomSheet`로 `ChatSheet`를 띄운다(가시성+인자를 단일 `ChatRoute?` 필드에서 함께 읽는다). `ChatSheet.onOpened`에서 `ChatRoute.source`를 `chat_opened`에 싣고, 시트 생명주기와 대화 집계는 chat이 소유한다.
  - **온보딩 챗 강제 시트** — `onboardingChatPending`이면 navigator를 거치지 않고 무조건 렌더(스크림 탭·스와이프·백 프레스 전부 차단, 내용은 `feature:onboarding`의 `OnboardingSheet`). 완료 플래그가 **시트 진입 시점에** 서므로 pending만 보고 렌더하면 시트가 대화 도중 사라진다 → plain `remember` 래치가 `onDismiss`까지 잡아 둔다. 래치를 `rememberSaveable`로 두지 않는 것이 **정책 그 자체**다 — 프로세스가 죽으면 재트랩 없이 홈으로 가고, 강제는 최초 1회 세션으로 소진돼 다음 실행에 다시 뜨지 않는다(dismiss 불가 시트에서 AI 호출이 계속 실패하면 홈에 갈 방법이 없다).
- **챗 자동 오픈 허용 신호** — 여는 조건 판정과 프로세스당 1회 가드는 `feature:todo`가 쥐고, app은 "지금 띄워도 되는 상황인가"(`homeUncovered`)만 알려준다. app만 아는 사실 셋: ① 온보딩 강제 시트가 떠 있는가 ② 회고(`RevisitHost` 슬롯)가 덮고 있는가 ③ 챗 오버레이가 이미 열려 있는가(회고 CTA가 막 띄운 `BRAIN_DUMP`를 인자 없는 자동 오픈이 갈아치우는 경합 방지). 값이 아니라 `State`로 넘긴다 — `NavDisplay`가 엔트리를 백스택 내용으로만 `remember`해서 `entry { }`가 캡처한 값은 갱신되지 않는다.
- **스낵바 단일 호스팅** — `UntangleApp()`이 `SnackbarHostState` 하나를 소유하고 투명 `Scaffold` 슬롯에 건다. 피처는 직접 호스팅하지 않고 `onShowSnackbar` 콜백을 hoist 받는다. **문서화된 예외**: Chat 오버레이 시트는 별도 window라 앱 호스트가 시트 뒤에 깔려 도달하지 못해 시트가 자기 스낵바를 호스팅한다.
- `di/JankStatsModule` — `@InstallIn(ActivityComponent)`. 리스너는 매 프레임을 `core:ui`의 `JankReporter`(집계 버킷)로 위임하므로 per-frame 로깅이 없다. `MainActivity`가 onResume/onPause 토글 + onStop flush, `UntangleApp()`이 백스택 top·오버레이에 `TrackPageJank` 태깅.
- `ScreenTransitions.kt` — 전환 3종을 한 파일에 모은다(목적지별 오버라이드를 두면 같은 back이 화면마다 다르게 보인다). 템포 값은 `UntangleTheme.motion` 토큰에서 오고 `ContentTransform` 조립만 여기 있다 — `core:designsystem`은 Nav3를 모른다.
- `attribution/` — `EntryPoint`(순수 매핑 + property 이름 상수) · `InstallAttribution`(설치당 1회 절차, 재시도·마커 정책 포함).
- 앱 매니페스트·아이콘·테마 리소스, google-services 플러그인 적용.
- **Meta SDK(`facebook-core`) 링크와 그 매니페스트 구성**(값별 근거는 `src/main`·`src/dev` 매니페스트 주석에 있다):
  - **격리 모듈이 없는 것이 결정**이다 — SDK가 자기 `FacebookInitProvider`로 초기화하고 구성은 매니페스트 meta-data로 읽어 **우리 코드가 참조할 심볼이 0개**고, 담을 코드가 없는 모듈은 빈 매니페스트만 남는다. `import com.facebook.`이 저장소 전역 **0건**인 것이 이 배치의 불변식이다 — 깨지는 순간 캡슐화할 대상이 생기므로 모듈 판단을 다시 해야 한다. 같은 이유로 `UntangleApplication`에 초기화 호출을 두지 않는다.
  - **Privacy Sandbox 권한 4종만 `tools:node="remove"`** — `AD_ID`(GAID)는 Airbridge(`core:analytics`)가 읽어야 해서 제거하지 않는다. Meta·Firebase는 각자의 meta-data(`AdvertiserIDCollectionEnabled`·`google_analytics_adid_collection_enabled`, 둘 다 `false`)로 여전히 GAID를 읽지 않는다 — 수집 주체는 Airbridge 하나이고 Play Console 선언은 "사용"이다. `BIND_GET_INSTALL_REFERRER_SERVICE`는 남긴다(Meta의 설치 귀속 통로는 기기 식별자가 아니라 Play 설치 referrer 문자열이다).
  - **앱 이벤트를 가르는 축은 build type이 아니라 flavor**다 — `devRelease`는 debug 서명일 뿐 실제 릴리스 빌드라, build type으로 막으면 `.dev`로 끝나는 applicationId가 prod Meta 앱에 이벤트를 보낸다. Events Manager엔 GA4의 `traffic_type` 같은 내부 트래픽 필터가 없어 한번 섞이면 걷어낼 수단이 없다. 파이프라인 전체를 태워 보려면 `prodRelease`를 빌드한다.

## variant 매트릭스

| variant | 용도 | Firebase | 서명 | applicationId |
|---|---|---|---|---|
| devDebug | 개발 | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devRelease | 스토어 전 release 로그 확인·QA(minify) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devBenchmarkRelease | Macrobenchmark(`androidx.baselineprofile`이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devNonMinifiedRelease | Baseline Profile 생성(위 플러그인이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| prodRelease | 스토어 | untangle-a5c8e | upload 키 | `untangle.ai.kr` |

- prod는 스토어 빌드 하나만 산다 — `prodDebug`는 convention plugin이, `prodBenchmarkRelease`·`prodNonMinifiedRelease`는 이 모듈의 `beforeVariants`가 비활성화한다. 그래서 벤치마크·프로필 생성은 dev flavor에만 있다.
- `release` build type의 signingConfig가 flavor 지정보다 우선하므로 `onVariants`가 dev flavor 전체를 debug 키로 덮는다 — dev 산출물끼리 덮어 설치돼야 하기 때문이다.
- `google-services.json`은 `app/src/<flavor>/`에만 있고 **루트 파일은 없다** — 폴백을 차단해 잘못된 프로젝트로 로그가 새지 않게 한다.
- R8 keep 규칙은 라이브러리 consumer rule이 자동 병합되므로 `proguard-rules.pro`엔 **아무도 제공하지 않는 것만** 둔다(병합 결과는 `build/outputs/mapping/release/configuration.txt`). Firebase는 google-services 문자열을 `Resources.getIdentifier`로 읽어 리소스 축소가 잡지 못한다 — `res/raw/keep.xml`이 고정한다.

## 여기 두지 않는 것
- 화면 UI·MVI·UseCase → 해당 `feature/*`. NavKey 정의 → `core:navigation`. 테마·컴포넌트 → `core:designsystem`/`core:ui`.
- 데이터 접근(Room/Retrofit/DataStore) → 각 `feature/*`의 `data/` Repository. 예외는 위 "루트 게이트"의 루트 소유 상태 셋뿐이다.

## 의존성
- 피처 8개 + `core:analytics`·`core:designsystem`·`core:navigation`·`core:ui` + `core:auth`·`core:datastore`(게이트 예외) + Nav3 runtime/ui. `core:common`은 매트릭스상 허용이지만 조립에 불필요해 미선언(피처·`core:ui` 통해 transitive).
- `core:analytics`는 `core:ui`가 `api`로 노출하지만 **직접 선언한다** — `MainActivity`·`MainActivityViewModel`이 직접 주입받으므로 좌표를 빌려 쓰지 않는다.
- 외부 좌표 중 **`libs.facebook.core`만 app이 단독 소비**한다.
- 최상위 모듈이라 아무도 app을 의존하지 않는다.

## 관례
- 피처는 서로 모른다 — 피처 간 이동은 `entryProvider` + `onNavigate(NavKey)`로만 성립.
- 백스택 홈 = `TodoRoute`(start). 그 위 목적지는 `ArchiveRoute`·`SettingsRoute`·`PrivacyRoute`·`NotificationSettingsRoute`·`TimerRoute(taskId)`, Chat은 오버레이 시트.
- **새 백스택 목적지는 `entryProvider` 등록과 `analyticsScreenName()` 등재가 짝**이다 — 후자가 빠지면 화면 집계가 `unknown`으로 뭉친다.

## 관련 모듈
- `:feature:{todo,chat,onboarding}` — 진입점(`todoEntry`/`ChatSheet`/`OnboardingSheet`)을 여기서 통합.
- `:core:navigation` — 조립이 소비하는 `NavKey`와 `Navigator` 정본.
- `:baselineprofile` — `com.android.test` 모듈이라 프로젝트 모듈에 의존할 수 없어 `MainActivity`의 testTag 문자열을 하드코딩으로 복제한다(리네임 시 동반 수정).
