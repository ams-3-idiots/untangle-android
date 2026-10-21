# :app — Composition root(조립 전용, 화면·제품 로직 0)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`, 네비게이션 불변식의 정본은 `navigation-conventions` §A. 여기는 이 모듈에만 있는 제약만 적는다.

## 역할
- 앱을 하나로 **조립하는 유일한 지점** — Nav3 host, Hilt 최상위 그래프, `Application`을 소유한다. 로직이 늘면 피처로 밀어낸다.
- feature impl을 의존하는 유일한 모듈. 피처는 **splash · login · chat · todo · plan · settings · notification · timer · widget · notice** 10개. 피처가 아닌 최상위 `:sync`(서버 동기화)도 app만 의존한다.
- **화면 전환·백스택 배선의 유일한 지점** — `UntangleApp`이 호출하는 `AppNavDisplay`에서 `NavDisplay`의 전환 3종(기본 spec은 `core:navigation`의 `util/ScreenTransitions.kt`, Splash가 출발·도착 화면이면 즉시 교체) · `onBack = navigator::goBack` · `entries = rememberStackEntries(navigator.state, entryProvider)`(`core:navigation`이 스택마다 꾸민 entry)를 전부 명시한다. Scaffold 여백은 각 entry의 콘텐츠에 적용하고 Splash는 제외한다.
- 명시적으로 백스택을 초기화할 때는 `replaceAll(SplashNavKey)`로 직접 보낸다. 저장 상태의 복원 자체는 초기화를 요청하지 않는다.

## 시작 조립 (`MainActivity` + `MainActivityViewModel`)

- **`MainActivity`는 시작 화면을 고르지 않는다** — 처음부터 `UntangleApp` 하나를 부르고, 첫 `SplashRoute`가 세션 판정을 마친 뒤 로그인 또는 홈으로 백스택을 바꾼다.
- **`MainActivityViewModel`은 인증 상태로 화면을 고르지 않는다** — 하이드레이션 시작과 계측 신원·설치 유입·Activity 수명 상태를 맡고, `authState`는 현재 제품 백스택의 세션 소실 여부를 계산하는 입력으로만 노출한다.
- **제품 백스택의 세션 소실 이동은 app이 소유한다** — settings와 `core:auth`는 세션만 비우고, app 조립은 `Unauthenticated` 여부를 Boolean으로 바꿔 제품 화면인지(`isPreStart`가 아닌지)와 함께 본다. 세션이 사라진 제품 화면만 `LoginNavKey` 하나로 바꾸며 Activity와 프로세스는 유지한다. 외부 진입 효과는 세션을 모르고 제품 화면인지만 본다 — Login은 제품 화면이 아니라 보류 URI가 로그인 뒤까지 남지만, 인증 값이 URI보다 늦은 프레임에 오면 URI가 먼저 열리고 로그인 이동이 덮는다. 이 손실은 허용한 것이고, 막으려고 두 효과를 다시 묶지 않는다.
- **계측 신원 배선은 여기 한 곳** — `tokenManager.userId` 한 스트림으로 `AnalyticsHelper.setUserId`·`app_user_id` user property·`SessionRecorder.setUserId`·`AttributionTracker.setUserId`를 세운다. 세션이 바뀌는 네 경로(로그인·회전·하이드레이션·세션 소실)가 모두 그 스트림으로 수렴하므로 경로별로 배선하지 않고, `core:auth`는 계측 벤더를 모른다.
- **유입 경로 계측도 여기** — `MainActivityViewModel.init`이 `InstallAttribution.captureOnce()`(설치당 1회, 재시도·마커 정책 포함)를 건다. utm→분류 매핑과 property 이름은 **app**(`attribution/EntryPoint`)이 갖는다 — 계측 seam은 분류 체계를 모른다.
- **하이드레이션 시작점은 `MainActivityViewModel.init`의 `tokenManager.start()`**(멱등) — core:auth가 생성자에서 관찰을 걸면 주입 순서에 시점이 달리고 아무도 주입하지 않으면 돌지 않는다.
- **알림 권한 자동 요청과 `notif_permission` 갱신은 `feature:todo`가 소유한다** — app은 `POST_NOTIFICATIONS` 매니페스트 선언만 둔다.
- `app → core:auth`는 하이드레이션 시작·계측 신원 배선·현재 제품 백스택의 세션 소실 이동 판정 전용, `app → core:datastore`는 **루트가 소유하는 상태 전용**(설치 수명 마커 파일 `untangle_entry_point`를 팩토리로 만든다)이다. 둘 다 제품 데이터 접근이 아니다 — 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다.

## 여기 두는 것
- `UntangleApplication` — `@HiltAndroidApp`. `attributionTracker.start()`가 다른 `start()`보다 **먼저**(Airbridge SDK 계약). 그 외엔 **관찰의 시작 *시점*만** 정하는 자리: `TaskReminders.start()`(조건 판정·조회·예약은 `feature:notification`), `TodayTasksWidgetUpdates.start()`(붙어 있는 위젯이 있는지와 갱신 관찰은 `feature:widget`), `OnboardingCompletion.start()`(첫 자기 할 일 판정과 온보딩 완료 전송은 `feature:login`). app은 Room을 읽지 않는다.
- `MainActivity` — `@AndroidEntryPoint`, edge-to-edge, 테마·`Surface`, `LocalAnalyticsHelper`·`LocalSessionRecorder`·`LocalJankReporter` provide 뒤 `ui/UntangleApp`을 부르기만 한다(`NavDisplay`·entry 등록·하단 바를 갖지 않는다). **세션 리플레이 초기화(`SessionRecorder.start()`)도 여기** — Clarity가 Application이 아니라 스타트업 Activity의 `onCreate`를 요구한다.
- **알림·위젯 외부 진입 브리지** — 매니페스트의 `android:launchMode="singleTop"` + `handleEntryIntent`(콜드=`onCreate`의 `savedInstanceState == null`, 웜=`onNewIntent` 단일 접점). `MainActivity`가 Hilt로 주입받은 `Set<EntryLinkHandler>`(`core:deeplink`)로 `intent.data`를 판별해 어느 핸들러에도 맞지 않으면 보관하지 않고, 맞으면 URI 문자열 하나를 `SavedStateHandle`에 보관한다 — 시작 전 화면·Activity 재생성을 지나며, 소비 시 같은 URI일 때만 비워 더 늦게 온 요청을 지우지 않는다. `UntangleApp`은 시작 전 스택이 비었을 때만 보관한 문자열을 `toUri()`로 되돌려 `entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }`로 탭 키를 얻어 `navigator.navigate(key)`에 넘긴다. 일반 이동과 같은 규칙이라 목적지 탭의 스택만 바뀌고 다른 탭의 스택은 남는다. **app은 링크 형식·출처 이름·`PlanRequest`·`Source`·`newRequestId`를 모른다** — 패턴·해석·요청 만들기는 목적지 피처(`feature:plan`의 `PlanEntryLinks`)가 갖고, 요청 id는 `match`를 부를 때마다 새로 만들어지므로 `handleEntryIntent`의 판별 결과는 버린다. 진입 이벤트는 `MainActivity`가 아니라 `feature:plan`이 기록하고, 계획 탭이 찾지 못한 할 일은 할 일 탭으로 넘기지 않고 아무것도 열지 않는다. 계획 탭 위에 있던 할 일 탭의 낡은 시트는 app이 정리하지 않는다 — 할 일 탭이 가려져 떠날 때 스스로 닫는다(`feature:todo`).
- `ui/UntangleApp`·`ui/AppNavDisplay`·`ui/UntangleAppState` 조립 — 백스택·오버레이 상태와 조작은 `core:navigation`의 `Navigator`/`NavigationState`가 소유한다. `rememberUntangleAppState()`가 최상위 루트 `topLevelRoots`와 키 역할 집합을 넘겨(최상위 루트는 `TOP_LEVEL_NAV_ITEMS` 순서 그대로이고 첫 탭이 시작 탭이다) 둘을 만들어 갖고 지금 탭(`currentTopLevel`)과 하단 바 표시 여부(`showBottomBar`)를 내놓는다. 스낵바·세션 소실·보류한 외부 진입은 `UntangleApp`이 갖는다. `UntangleApp`은 `navigator.state`를 읽어 그리고 `navigator`를 피처 impl의 entry 함수와 `ChatRoute`에 넘길 뿐이다. 오버레이를 열지·탭을 바꿀지는 **`Navigator.navigate`가 판단한다**.
- 스플래시 목적지는 `feature:splash`가 그린다. 시작 전 화면 제거와 로그인 이동은 `splashEntry`가 잇고, app은 공통 목적지 매핑에서 `screen_view(splash)`를 보낸다. 스플래시와 로그인도 같은 `NavDisplay` 안에 있어 그동안 하단 바와 Chat 버튼은 나오지 않는다.
- **앱 레벨 시트: Chat 오버레이**(백스택 목적지가 아니다) — app은 `NavDisplay` 위 오버레이 자리에 chat impl의 `ChatRoute(navigator)`를 둘 뿐이다. 시트 컨테이너·`chat_opened` 계측·시트를 내린 뒤의 이동은 chat이 소유한다(`feature/chat/CLAUDE.md`).
- **하단 바(`navigation/TopLevelNavItem` + `ui/`)** — 탭 목적지와 그 UI 정보(아이콘 · 라벨)는 `TOP_LEVEL_NAV_ITEMS`(`Map<NavKey, TopLevelNavItem>`, 순서가 바의 순서)가 갖고, `UntangleApp`이 그 목록을 돌며 Scaffold `bottomBar`에 designsystem `UntangleBottomBar`를 그린다. 지금 탭 스택에 그 탭 루트만 있을 때(`topKey == currentTopLevel`)만 보인다(탭 스택에 쌓인 설정·타이머·소식 목록과 시작 전 화면에서는 숨는다). 최상위 키는 클래스로 비교한다(`is`·`::class`) — 인자가 생겨도 같은 탭. 할 일 탭이 맨 위이고 선택 중이면 숨긴다 — `todoEntry`의 `onSelectionModeChange`가 알리는 "선택 중인가" Boolean 하나만 저장 상태 `UntangleAppState.todoSelecting`에 받고, 그 자리의 동작 막대는 `feature:todo`가 그린다. 탭은 `navigator::navigate`로만 바꾼다. **채팅 항목은 탭이 아니라 `ChatNavKey(source = "fab")` 오버레이를 여는 버튼**이라 선택 상태가 되지 않는다. 피처 화면은 이 하단 바·채팅 버튼을 그리지 않는다.
- **챗 자동 오픈 허용 신호** — 여는 조건 판정과 프로세스당 1회 가드는 `feature:todo`가 쥐고, app은 "지금 띄워도 되는 상황인가"(`homeUncovered`: 챗 오버레이가 닫혀 있고 할 일 탭이 맨 위)만 `State`로 알려준다. 각 조건과 `State`로 넘기는 근거는 `ui/UntangleApp`의 그 자리 주석이 정본이다.
- **스낵바 단일 호스팅** — `UntangleApp()`이 `SnackbarHostState` 하나를 소유하고 투명 `Scaffold` 슬롯에 건다. 피처는 직접 호스팅하지 않고 `onShowSnackbar` 콜백을 hoist 받는다(할 일·계획 탭 모두). 스낵바 모양과 표시 시간(3초, 접근성 권장값으로 늘어남)은 designsystem `UntangleSnackbar`(Figma `Etc/Dialogue`) 하나가 정하므로 호스트는 시간을 따로 두지 않는다. **문서화된 예외**: Chat 오버레이 시트는 앱 호스트 위에 그려지므로 시트가 자기 스낵바를 호스팅한다. 배경 Scaffold는 Chat이 열린 동안 접근성 탐색에서 숨긴다.
- `di/JankStatsModule` — 리스너는 매 프레임을 `core:ui`의 `JankReporter`(집계 버킷)로 위임한다(per-frame 로깅 없음). `MainActivity`가 onResume/onPause 토글 + onStop flush, `UntangleApp()`이 백스택 top·오버레이에 `TrackPageJank` 태깅.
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
- 화면 있는 피처 8개의 api·impl + `notification`·`widget` + `:sync` + `core:analytics`·`core:deeplink`·`core:designsystem`·`core:navigation`·`core:ui` + `core:auth`·`core:datastore`(루트 소유 상태 예외) + Nav3 runtime/ui. `feature:splash`는 시작 전 목적지 등록과 판정 결과 콜백 배선에 쓴다. `core:common`은 계약 §2상 허용이지만 조립에 불필요해 미선언(피처·`core:ui` 통해 transitive).
- `core:analytics`는 `core:ui`가 `api`로 노출하지만 **직접 선언한다** — `MainActivity`·`MainActivityViewModel`이 직접 주입받으므로 좌표를 빌려 쓰지 않는다.
- 외부 좌표 중 **`libs.facebook.core`만 app이 단독 소비**한다.

## 관례
- MainActivity의 기본 키보드 조정은 `adjustPan`으로 명시한다. ChatRoute 내부의 ChatBottomSheet는 열린 동안만 인셋 처리에 맞게 조정을 바꾸고 종료 시 원값을 복원한다.
- impl끼리는 서로 모른다 — 피처 간 이동은 각 impl의 entry 함수가 목적지 api의 키로 `Navigator`를 불러 성립한다. `entryProvider`는 entry 함수 호출만 갖고, 화면·ViewModel은 NavKey와 `Navigator`를 모른다.
- **새 백스택 목적지는 `entryProvider` 등록과 `analyticsScreenName()` 등재가 짝**이다 — 후자가 빠지면 화면 집계가 `unknown`으로 뭉친다. `SplashNavKey`도 `splash`로 매핑하고 피처에서 중복 기록하지 않는다.

## 관련 모듈
- `:baselineprofile` — `com.android.test` 모듈이라 프로젝트 모듈에 의존할 수 없어 testTag 문자열(`chat_fab`=`ui/UntangleApp`, `chat_sheet`=`feature:chat`의 `ChatBottomSheet`, `today_list`·`todo_item`=`feature:todo`)을 하드코딩으로 복제한다(리네임 시 동반 수정).
