# :app — Composition root(조립 전용, 화면·제품 로직 0)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`, 네비게이션 불변식의 정본은 `navigation-conventions` §A. 여기는 이 모듈에만 있는 제약만 적는다.

## 역할
- 앱을 하나로 **조립하는 유일한 지점** — Nav3 host, Hilt 최상위 그래프, `Application`을 소유한다. 로직이 늘면 피처로 밀어낸다.
- feature impl을 의존하는 유일한 모듈. 피처는 **login · chat · todo · plan · settings · notification · timer · widget · notice** 9개. 피처가 아닌 최상위 `:sync`(서버 동기화)도 app만 의존한다.
- **화면 전환·백스택 배선의 유일한 지점** — `AppNavDisplay`가 `NavDisplay`의 전환 3종(`core:navigation`의 `util/ScreenTransitions.kt`)과 `onBack = navigator::goBack`을 명시한다. Scaffold 여백·인셋 소비는 각 entry의 콘텐츠 wrapper에 적용하고, wrapper를 만든 뒤 `rememberStackEntries`의 데코레이터를 적용한다.
- 저장 상태의 복원은 제품 탭·상세·Chat을 보존한다. 시작 콘텐츠를 만들기 전에 인증 상태와 맞지 않는 복원된 시작 전/제품 스택을 정리한다.

## 시작 조립 (`MainActivity` + `UntangleApp` + `MainActivityViewModel`)

- **시스템 스플래시 수명은 `MainActivity` 소유다** — `super.onCreate` 전에 `installSplashScreen()`을 호출하고, 최초 목적지 콘텐츠의 `onGloballyPositioned`까지 유지한다. 시작 테마는 `Theme.SplashScreen`을 상속하며 기존 `ic_launcher_foreground`를 재사용한다.
- **시작 목적지 판정은 `ui/UntangleApp` 소유다** — 기존 `MainActivityViewModel.authState`를 입력받아 `Loading` 동안 네비게이션을 만들지 않는다. fresh 시작은 인증이면 `TodoNavKey`, 미인증이면 `LoginNavKey`다. 시작 전용 ViewModel을 만들거나 ViewModel에 NavKey를 넣지 않는다.
- **제품 백스택의 세션 소실 이동은 `UntangleApp`이 소유한다** — settings와 `core:auth`는 세션만 비운다. 미인증 제품 스택은 콘텐츠를 생성하기 전에 `LoginNavKey` 하나로 바꾸고, 보류 URI는 소비하지 않는다.
- **계측 신원 배선은 여기 한 곳** — `tokenManager.userId` 한 스트림으로 `AnalyticsHelper.setUserId`·`app_user_id` user property·`SessionRecorder.setUserId`·`AttributionTracker.setUserId`를 세운다. 세션이 바뀌는 네 경로(로그인·회전·하이드레이션·세션 소실)가 모두 그 스트림으로 수렴하므로 경로별로 배선하지 않고, `core:auth`는 계측 벤더를 모른다.
- **유입 경로 계측도 여기** — `MainActivityViewModel.init`이 `InstallAttribution.captureOnce()`(설치당 1회)를 건다. utm→분류 매핑과 property 이름은 **app**(`attribution/EntryPoint`)이 갖는다 — 계측 seam은 분류 체계를 모른다.
- **하이드레이션 시작점은 `UntangleApplication.onCreate`의 `tokenManager.start()`**(멱등) — Activity 없이 뜬 프로세스(FCM 토큰 갱신 서비스)에서도 `userId`를 기다리는 관찰이 돌아야 한다. core:auth가 생성자에서 관찰을 걸면 주입 순서에 시점이 달린다.
- **알림 권한 요청(동의 바텀시트)과 `notif_permission` 갱신은 `feature:todo`가 소유한다** — app은 `POST_NOTIFICATIONS` 매니페스트 선언만 둔다.
- `app → core:auth`는 하이드레이션 시작·시작 목적지 및 세션 소실 이동 판정·계측 신원 배선 전용, `app → core:datastore`는 **루트가 소유하는 상태 전용**(설치 수명 마커 파일 `untangle_entry_point`를 팩토리로 만든다)이다. 둘 다 제품 데이터 접근이 아니다 — 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다.

## 여기 두는 것
- `UntangleApplication` — `@HiltAndroidApp`. `attributionTracker.start()`가 다른 `start()`보다 **먼저**(Airbridge SDK 계약). 그 외엔 **관찰의 시작 *시점*만** 정하는 자리: `TokenManager.start()`(하이드레이션, 다른 관찰보다 먼저)·`TaskReminders.start()`·`sendPushTokenToServer()`(= `PushRegistration.start()`, 조건 판정·조회·예약·토큰 전송은 `feature:notification`)·`EngagementReporter.start()`(engagement batch 전송, `feature:notification`), `WidgetUpdates.start()`(붙어 있는 위젯이 있는지와 갱신 관찰은 `feature:widget`), `TaskSync.start()`(실행 시점 판정과 계정 귀속은 `:sync`), `OnboardingCompletion.start()`(첫 자기 할 일 판정과 온보딩 완료 전송은 `feature:login`). app은 Room을 읽지 않는다.
- `MainActivity` — `@AndroidEntryPoint`, 시스템 스플래시·edge-to-edge·테마·`Surface`와 `LocalAnalyticsHelper`·`LocalSessionRecorder`·`LocalJankReporter`를 배선하고 `ui/UntangleApp`을 부른다. **세션 리플레이 초기화(`SessionRecorder.start()`)도 여기** — Clarity가 Application이 아니라 스타트업 Activity의 `onCreate`를 요구한다.
- **알림·위젯 외부 진입 브리지** — 매니페스트의 `android:launchMode="singleTop"` + `handleEntryIntent`(콜드=`onCreate`의 `savedInstanceState == null`, 웜=`onNewIntent` 단일 접점). `MainActivity`가 Hilt로 주입받은 `Set<EntryLinkHandler>`(`core:deeplink`)로 `intent.data`를 판별해 어느 핸들러에도 맞지 않으면 보관하지 않고, 맞으면 URI 문자열 하나를 `SavedStateHandle`에 보관한다 — 시작 전 화면·Activity 재생성을 지나며, 소비 시 같은 URI일 때만 비워 더 늦게 온 요청을 지우지 않는다.
  - `UntangleApp`은 인증된 제품 스택에서만 URI를 해석해 `Navigator.navigate`로 넘기고 소비한다. 시작 시 이미 보관된 링크는 콘텐츠를 생성하기 전에 적용·소비하며, 웜 진입은 기존 entry 스코프를 유지한다. 일반 이동과 같은 규칙이라 목적지 탭의 스택만 바뀌고 다른 탭의 스택은 남는다.
  - **app은 링크 형식·출처 이름·`PlanRequest`·`Source`·`newRequestId`를 모른다** — 패턴·해석·요청 만들기는 목적지 피처(`PlanEntryLinks`·`TodoEntryLinks`·`ChatEntryLinks`·`NoticeEntryLinks`)가 갖는다. 요청 id는 `match`를 부를 때마다 새로 만들어지므로 `handleEntryIntent`는 판별 결과를 버린다.
  - 진입 이벤트는 요청을 처리한 목적지 피처가 기록한다. 계획 탭이 찾지 못한 할 일은 할 일 탭으로 넘기지 않고 아무것도 열지 않으며, 계획 탭 위에 있던 할 일 탭의 낡은 시트는 app이 정리하지 않는다(`feature:todo`가 가려져 떠날 때 스스로 닫는다).
- `ui/UntangleApp`·`ui/AppNavDisplay`·`ui/UntangleAppState` 조립 — 백스택 상태와 조작은 `core:navigation`의 `Navigator`/`NavigationState`가 소유한다. `rememberUntangleAppState(initialKey)`가 `TOP_LEVEL_NAV_ITEMS` 순서의 최상위 루트와 키 역할 집합을 넘겨 둘을 만든다. 복원된 제품 탭·상세를 보존하며, 미인증 제품 스택의 차단은 `UntangleApp`이 맡는다. 스낵바는 `UntangleApp`이 갖는다. `UntangleApp`은 `navigator.state`를 읽어 그리고 `navigator`를 피처 impl의 entry 함수에 넘길 뿐이다. 탭을 바꿀지·쌓을지는 **`Navigator.navigate`가 판단한다**.
- 시스템 스플래시는 백스택 목적지가 아니며 `screen_view`를 보내지 않는다. 시작 전 목적지는 로그인뿐이고, 로그인에서는 하단 바를 숨긴다.
- **채팅 탭** — 하단 바 오른쪽 끝 탭이고 `backToOriginKeys`라 뒤로 가면 출발한 탭으로 돌아간다(`core/navigation/CLAUDE.md`).
- **하단 바(`navigation/TopLevelNavItem` + `ui/`)** — 탭 목적지와 그 UI 정보(아이콘 · 라벨, 아이콘이 없으면 탱글 얼굴)는 `TOP_LEVEL_NAV_ITEMS`(`Map<NavKey, TopLevelNavItem>`, 순서가 바의 순서)가 갖고, `UntangleApp`이 그 목록을 돌며 Scaffold `bottomBar`에 designsystem `UntangleBottomBar`를 그린다. 지금 탭 스택에 그 탭 루트만 있을 때(`topKey == currentTopLevel`)만 보인다(탭 스택에 쌓인 설정·타이머·소식 목록과 시작 전 화면에서는 숨는다). 최상위 키는 클래스로 비교한다(`is`·`::class`) — 인자가 생겨도 같은 탭. 맨 위 탭이 선택 중이면 숨긴다 — `todoEntry`·`planEntry`의 `onSelectionModeChange`가 알리는 "선택 중인가" Boolean을 `UntangleAppState.setSelecting(탭 키 클래스, 값)`으로 탭마다 따로 저장해, 떠나는 탭이 되돌린 false가 다른 탭의 값을 덮지 않는다. 그 자리의 동작 막대는 각 피처가 그린다. 탭은 `navigator::navigate`로만 바꾼다. 피처 화면은 이 하단 바를 그리지 않는다.
- **스낵바 단일 호스팅** — `UntangleApp()`이 `SnackbarHostState` 하나를 소유하고 투명 `Scaffold` 슬롯에 건다. 피처는 직접 호스팅하지 않고 `onShowSnackbar` 콜백을 hoist 받는다(할 일·채팅·계획 탭 모두). 스낵바 모양과 표시 시간(3초, 접근성 권장값으로 늘어남)은 designsystem `UntangleSnackbar`(Figma `Etc/Dialogue`) 하나가 정하므로 호스트는 시간을 따로 두지 않는다.
- `di/ApplicationModule` — 프로세스 수명 `CoroutineScope`(`@ApplicationScope`, 싱글톤)와 `Clock`(`systemDefaultZone`, 스코프 없음 — 주입받을 때의 시간대를 쥔다)의 바인딩이다. 한정자는 `core:common`이 갖고 바인딩만 컴포지션 루트가 소유한다. 기기 시간대 변경을 매번 따라가는 `DeviceClock`과 구분한다.
- `di/JankStatsModule` — 리스너는 매 프레임을 `core:ui`의 `JankReporter`(집계 버킷)로 위임한다(per-frame 로깅 없음). `MainActivity`가 onResume/onPause 토글 + onStop flush, `UntangleApp()`이 백스택 top에 `TrackPageJank` 태깅.
- 앱 매니페스트·아이콘·테마 리소스, google-services 플러그인 적용.
- **Meta SDK(`facebook-core`) 링크와 그 매니페스트 구성**(값별 근거는 `src/main`·`src/dev` 매니페스트 주석에 있다):
  - **격리 모듈이 없는 것이 결정**이다 — SDK가 자기 `FacebookInitProvider`로 초기화하고 구성은 매니페스트 meta-data로 읽어 **우리 코드가 참조할 심볼이 0개**다. `import com.facebook.`이 저장소 전역 **0건**인 것이 이 배치의 불변식이다 — 깨지는 순간 캡슐화할 대상이 생기므로 모듈 판단을 다시 해야 한다. 같은 이유로 `UntangleApplication`에 초기화 호출을 두지 않는다.
  - **Privacy Sandbox 권한 4종만 `tools:node="remove"`** — `AD_ID`(GAID)는 Airbridge(`core:analytics`)가 읽어야 해서 남기고, Meta·Firebase의 GAID 수집은 각자의 meta-data(`false`)가 막는다. `BIND_GET_INSTALL_REFERRER_SERVICE`는 남긴다(Meta의 설치 귀속 통로).
  - **Meta 앱 이벤트를 가르는 축은 build type이 아니라 flavor**다(`src/dev` 매니페스트가 끈다) — `devRelease`도 실제 릴리스 빌드다. 파이프라인 전체를 태워 보려면 `prodRelease`를 빌드한다.

## variant 매트릭스

| variant | 용도 | Firebase | 서명 | applicationId |
|---|---|---|---|---|
| devDebug | 개발 | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devRelease | 스토어 전 release 로그 확인·QA(minify) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devBenchmarkRelease | Macrobenchmark(`androidx.baselineprofile`이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| devNonMinifiedRelease | Baseline Profile 생성(위 플러그인이 만든다) | untangle-dev-8372d | debug 키 | `untangle.ai.kr.dev` |
| prodRelease | 스토어 | untangle-a5c8e | upload 키 | `untangle.ai.kr` |

- prod는 스토어 빌드 하나만 산다 — `prodDebug`는 convention plugin이, `prodBenchmarkRelease`·`prodNonMinifiedRelease`는 이 모듈의 `beforeVariants`가 비활성화한다. 그래서 벤치마크·프로필 생성은 dev flavor에만 있다.
- 앱 실행 프로필은 `src/main/generated/baselineProfiles`에 두어 dev·prod release가 함께 소비한다. 생성 여정과 태그 계약은 `:baselineprofile`이 소유한다.
- `release` build type의 signingConfig가 flavor 지정보다 우선하므로 `onVariants`가 dev flavor 전체를 debug 키로 덮는다 — dev 산출물끼리 덮어 설치돼야 하기 때문이다.
- `google-services.json`은 `app/src/<flavor>/`에만 있고 **루트 파일은 없다** — 폴백을 차단해 잘못된 프로젝트로 로그가 새지 않게 한다.
- R8 keep 규칙은 라이브러리 consumer rule이 자동 병합되므로 `proguard-rules.pro`엔 **아무도 제공하지 않는 것만** 둔다(병합 결과는 `build/outputs/mapping/release/configuration.txt`). Firebase는 google-services 문자열을 `Resources.getIdentifier`로 읽어 리소스 축소가 잡지 못한다 — `res/raw/keep.xml`이 고정한다.

## 여기 두지 않는 것
- 화면 UI·MVI·UseCase → 해당 `feature/*`. NavKey 정의 → 그 화면을 가진 feature의 api. 테마·컴포넌트 → `core:designsystem`/`core:ui`.
- 데이터 접근(Room/Retrofit/DataStore) → 각 `feature/*`의 `data/` Repository. 예외는 설치 수명 마커뿐이다.

## 의존성
- 화면 있는 피처 7개의 api·impl + `notification`·`widget` + `:sync` + `core:analytics`·`core:deeplink`·`core:designsystem`·`core:navigation`·`core:ui` + `core:auth`·`core:datastore`(루트 소유 상태 예외) + Nav3 runtime/ui·AndroidX core-splashscreen. `core:common`은 `ApplicationModule`이 `@ApplicationScope`를 import하려고 직접 선언한다.
- `core:analytics`는 `core:ui`가 `api`로 노출하지만 **직접 선언한다** — `MainActivity`·`MainActivityViewModel`이 직접 주입받으므로 좌표를 빌려 쓰지 않는다.
- 외부 좌표 중 **`libs.facebook.core`만 app이 단독 소비**한다.

## 관례
- MainActivity의 키보드 조정은 `adjustResize`다. edge-to-edge라 창은 줄지 않고 IME 인셋만 전달되며(API 28·29는 이 값이어야 인셋이 온다), 메인 창에서 그 인셋을 소비하는 것은 채팅 화면의 `imePadding`뿐이다. 하단 바는 키보드가 덮게 둔다 — 키보드 상태로 바를 넣고 빼면 그 순간 입력바가 바 높이만큼 튄다. 다른 입력칸은 모두 `ModalBottomSheet`의 자체 창 안에 있다. 메인 창에 입력칸을 더하면 그 화면이 IME 인셋을 직접 소비해야 한다.
- impl끼리는 서로 모른다 — 피처 간 이동은 각 impl의 entry 함수가 목적지 api의 키로 `Navigator`를 불러 성립한다. `entryProvider`는 entry 함수 호출만 갖고, 화면·ViewModel은 NavKey와 `Navigator`를 모른다.
- **새 백스택 목적지는 `entryProvider` 등록과 `analyticsScreenName()` 등재가 짝**이다 — 후자가 빠지면 화면 집계가 `unknown`으로 뭉친다.

## 관련 모듈
- `:baselineprofile` — `com.android.test` 모듈이라 프로젝트 모듈에 의존할 수 없어 testTag 문자열(`chat_fab`·`plan_tab`=`ui/UntangleApp`, `chat_screen`=`feature:chat`의 `ChatScreen`, `plan_body`=`feature:plan`의 `PlanScreen`, `today_list`·`todo_item`=`feature:todo`)을 하드코딩으로 복제한다(리네임 시 동반 수정).
