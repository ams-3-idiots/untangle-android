---
name: navigation-conventions
description: "Untangle 런타임 네비게이션(Navigation 3)의 정본 — one-tab 단일 백스택 + Chat 오버레이 모델의 불변식 enforcement layer. 화면/라우트/NavKey 추가, Navigator·NavigationState 수정, 오버레이(chatOverlay) 동작 변경, 백스택 조작(push/pop/bring-to-front/중복 키), 딥링크·App Links 도입, 프로세스 데스 복원(Saver/rememberSaveable) 작업 시 반드시 먼저 Read. 후속 요청(네비게이션 수정·보완·재검토·회귀·버그·'다시'·이전 결과 개선)에도 반드시 다시 사용. 경계: 피처 모듈/Route 파일/entry 헬퍼 '스캐폴딩' 절차는 feature-module-scaffold 소관 — 이 스킬은 런타임 모델·불변식·딥링크 설계의 정본이다."
---

# Navigation Conventions — Untangle 런타임 네비게이션 정본

Navigation 3에는 NavController가 없다 — 백스택·오버레이·딥링크는 전부 **앱 코드가 소유**하며, 그 규칙의 단일 출처가 이 스킬이다. Navigator/NavigationState를 고치거나 화면·라우트를 추가하기 전에 반드시 아래 실코드 3파일을 Read하라:

- `core/navigation/src/main/kotlin/com/untangle/core/navigation/Navigator.kt`
- `core/navigation/src/main/kotlin/com/untangle/core/navigation/NavigationState.kt`
- `core/navigation/src/main/kotlin/com/untangle/core/navigation/TopLevelRoutes.kt`
- 소비 지점: `app/src/main/java/com/untangle/app/MainActivity.kt`의 `UntangleApp()`

스캐폴딩(Route 파일·`EntryProviderScope` entry 헬퍼·MVI 배선 절차)은 `feature-module-scaffold` 스킬 소관이다. 모듈 의존 규칙(피처 간 이동은 core:navigation NavKey로만)은 `module-dependency-contract`가 정본이다. 여기서는 **런타임 모델과 불변식**만 다룬다.

## A. 네비게이션 모델 정본 (실코드 기반)

### one-tab 위상
NIA의 Navigator/NavigationState 패턴을 **one-tab 위상으로 축약**해 이식했다(TEA-241: 다중 top-level 스택 → 단일 백스택 + Chat 오버레이). 현재 상태 모델 전체:

- **단일 백스택**: `NavigationState.backStack: NavBackStack<NavKey>`, 홈 = `TodoRoute`(`startKey`). `rememberNavBackStack(TodoRoute)`로 생성 — 백스택 자체는 saveable. 하단 바의 계획 탭 `PlanRoute`는 `TodoRoute` 위에 push되는 목적지이고 탭별 스택은 없다(`navigate(TodoRoute)`가 루트까지 pop).
- **오버레이 정확히 1개**: `chatOverlay: ChatRoute?` 단일 nullable 값(`internal set`). 백스택 목적지가 아니라 app이 `ModalBottomSheet`로 렌더한다.
- **홈 밖 상세 열기 요청**: 목적지마다 단일 nullable 값 하나(`internal set`)다. 오버레이와 달리 백스택 목적지도 렌더 대상도 아니다.
  - `pendingTodoId: String?`(#302): 할 일 탭 시트로 여는 요청(계획 탭이 그 할 일을 못 읽었을 때의 폴백). `feature:todo`의 `todoEntry`가 소비해 `EditTodo` 인텐트로 번역한다.
  - `pendingPlanTodoId: String?`(#539, #641): 알림 탭과 위젯 행 탭으로 계획 탭 수정 시트를 여는 요청. `feature:plan`의 `planEntry`가 소비해 `OpenFromReminder` 인텐트로 번역한다.
  - `pendingPlanToday: PlanTodayRequest?`(#641): 위젯 머리(`Open`)와 `+`(`Add`)로 계획 탭의 오늘을 여는 요청. `planEntry`가 소비해 `OpenToday`·`OpenAddToday` 인텐트로 번역한다.
- **홈 밖 추가·Home 요청**: `pendingAddTodo: Boolean`과 `pendingDismissTodoSheets: Boolean`은 추가 시트 요청과 시트 닫기 요청을 홈 ViewModel에 한 번 전달하고 소비 즉시 비운다. #641 뒤로 `requestAddTodo`·`requestHome`은 호출처가 없고, 닫기 신호는 계획 탭 요청들이 함께 세운다. Home 신호가 없으면 start destination에 이미 있던 ViewModel의 Add/Edit 시트를 외부 Home 탭이 닫을 방법이 없다.
- NavKey 정의(`TopLevelRoutes.kt`, 전부 kotlinx `@Serializable`):
  ```kotlin
  sealed interface TabRoute : NavKey   // 하단 바 탭 키 — Navigator가 클래스로 비교한다
  @Serializable data object TodoRoute : TabRoute
  @Serializable data object PlanRoute : TabRoute
  @Serializable data class ChatRoute(val itemId: String? = null) : NavKey
  ```

### Navigator = 유일한 변이 지점
화면·피처·app 셸 어디서도 `backStack`을 직접 조작하지 않는다. 변이는 전부 `Navigator`(비-Composable 파사드)를 경유한다. 실제 시그니처와 정책(Navigator.kt에서 검증):

- `fun navigate(key: NavKey)` —
  - `key is ChatRoute` → `state.chatOverlay = key` 하고 끝 (**오버레이로 가로채기** — 백스택에 절대 push하지 않고, 백스택도 건드리지 않음)
  - 그 밖의 모든 키 → 먼저 `dismissChat()`. Chat이 아닌 화면은 언제나 Chat 없이 보이므로, 이동하는 쪽이 Chat 닫기를 따로 알 필요가 없다.
  - 이어서 백스택에서 같은 목적지의 index를 찾는다(`isSameDestination`: 탭 키(`TabRoute`)는 `this::class == other::class`, 나머지는 값 비교).
    - `-1` → `state.backStack.add(key)` (push)
    - `0` → 루트 위 전부 pop(홈 복귀는 clear-to-root, 홈이 중복 entry로 쌓이지 않음)
    - 그 밖 → `removeAt(index)` 후 `add` (**bring-to-front — 중복 push 방지 내장**)
- `fun openFromOutside(key: NavKey)` — 외부 진입(알림·위젯)의 이동. `navigate(state.startKey)`로 Chat을 닫고 루트까지 되돌린 뒤 `navigate(key)`. 처리가 끝난 백스택은 홈 하나이거나 홈 위에 목적지 하나다. app이 Chat 닫기와 루트 복귀의 순서를 알면 진입 경로를 더할 때 하나를 빠뜨릴 수 있어, 외부 진입의 이동은 이 메서드 하나로만 한다.
- `fun goBack()` — 오버레이 열림 → 오버레이만 닫음; 스택 크기 ≤ 1 → no-op(시스템 back에 양보, throw하지 않음); 그 외 → pop
- `fun dismissChat()` — `state.chatOverlay = null` (가시성+itemId 원자적 클리어)
- 외부 진입 메서드는 이동을 `openFromOutside`에 맡기고 pending 값만 세운다. 홈 위에 다른 화면이 떠 있으면 요청이 보이지 않는 곳에 잠들기 때문에 이동이 먼저 루트로 되돌린다.
- `fun requestOpenTodo(id: String)` / `consumePendingTodo()` — `openFromOutside(state.startKey)` 후 `pendingTodoId = id`(#302).
- `fun requestOpenPlanTodo(id: String)` / `consumePendingPlanTodo()` — `openFromOutside(PlanRoute)` 후 `pendingPlanTodoId = id`와 할 일 탭 시트 닫기 신호를 함께 세운다(#539). 계획 탭 위에서는 홈 ViewModel이 요청을 못 보므로, 닫기 신호가 없으면 홈으로 돌아왔을 때 낡은 시트가 남는다.
- `fun requestPlanToday()` / `fun requestPlanAddToday()` / `consumePendingPlanToday()` — private `requestPlanTodayEntry`를 거쳐 `openFromOutside(PlanRoute)` 후 `pendingPlanToday`(`Open`·`Add`)와 할 일 탭 시트 닫기 신호를 함께 세운다(#641). 닫기 신호의 이유는 `requestOpenPlanTodo`와 같다.
- `fun requestAddTodo()` / `consumePendingAddTodo()` — `openFromOutside(state.startKey)` 후 추가 시트 요청을 한 번 전달한다.
- `fun requestHome()` / `consumePendingDismissTodoSheets()` — `openFromOutside(state.startKey)` 후 기존 Todo Add/Edit 시트를 닫는 요청을 한 번 전달한다.
- 외부 요청은 모두 private `replacePendingExternalEntry`로 pending 다섯(`todoId`·`planTodoId`·`planToday`·`addTodo`·`dismissTodoSheets`)을 한 번에 갈아 끼운다. 앞선 요청이 소비되지 않은 채 다른 목적지 요청이 오면 앞선 값이 남아 엉뚱한 시트가 열리기 때문이다.
- `@Composable fun rememberNavigator(): Navigator` — app 셸의 단일 진입점

피처에는 중립 콜백 `navigator::navigate`(`(NavKey) -> Unit`)만 넘긴다. `goBack`/`dismissChat`은 app 셸 전용.

### 불변식 (위반 = 회귀)

1. **오버레이 상태는 `chatOverlay: ChatRoute?` 단일 값이다. Boolean+id 분리 금지.** 과거 `isChatVisible: Boolean` + `chatItemId: String?` 두 필드였고 "닫혔는데 itemId 잔존"이라는 illegal state가 표현 가능했다 — TEA-244에서 단일 nullable로 접어 그 상태를 표현 불가능하게 만들었다. 되돌리면 회귀. null의 두 층위를 혼동하지 말 것: 바깥 null(`chatOverlay == null`) = 닫힘, 안쪽 null(`chatOverlay.itemId == null`) = **빈 대화로 열림**(FAB 진입).
2. **개폐 판정은 `chatOverlay`의 null 여부로 직접 한다.** Boolean 저장 필드를 따로 두지 않는다(단일 값과 어긋나는 순간 1번이 무너진다).
3. **프로세스 데스 생존 — Saver 함정.** NavKey는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니므로 **`rememberSaveable`의 기본 autoSaver가 Bundle에 저장하지 못한다**. 그래서 `NavigationState.kt`에 `private val ChatOverlaySaver: Saver<MutableState<ChatRoute?>, String>`이 있다 — 열린 라우트를 `Json.encodeToString`으로 저장, `Json.decodeFromString`으로 복원, 닫힘(null)은 저장 안 함. **새 오버레이/보존 상태를 추가할 때 동일한 함정에 걸린다** — `@Serializable` 타입을 rememberSaveable에 넣을 땐 반드시 같은 패턴의 커스텀 Saver를 함께 작성하라(ChatOverlaySaver는 private이므로 재사용 불가, 새로 만든다). 백스택 쪽은 `rememberNavBackStack`이 알아서 처리한다.
4. **Route는 피처의 public 진입점, NavKey 정의는 core:navigation, 피처 간 이동은 NavKey로만.** NavKey는 중립 지대(core:navigation)에 있으므로 다른 피처의 키를 참조해도 피처 간 의존이 아니다. 피처가 다른 피처를 import하면 즉시 위반(`module-dependency-contract` 규칙 1). 새 NavKey는 반드시 `@Serializable`로 선언(3번 및 백스택 저장 전제).
5. **app은 렌더만.** `UntangleApp()`은 `NavDisplay(backStack = navigator.state.backStack, ...)` + `navigator.state.chatOverlay?.let { ModalBottomSheet(...) { ChatSheet(itemId = chat.itemId, onDismiss = navigator::dismissChat) } }` — 상태를 **읽어서 그리기만** 한다. "ChatRoute는 오버레이다" 같은 분기·정책 판단은 전부 Navigator 소관. app에 `if (…) backStack.add(…)` 류 분기가 생기면 위반.
6. **시스템 back도 Navigator를 지난다 — `onBack = navigator::goBack`.** `NavDisplay`의 기본 `onBack`은 백스택을 직접 pop해 규칙 5의 "변이는 전부 Navigator 경유"를 우회한다. 스택이 1이면 `goBack`은 no-op이고 `NavDisplay`도 그때 핸들러를 끄므로 루트 동작은 같다.
7. **엔트리 스코프 ViewModel — `entryDecorators` 2종은 함께 넘긴다.**
   ```kotlin
   entryDecorators = listOf(
       rememberSaveableStateHolderNavEntryDecorator<NavKey>(),  // navigation3-runtime
       rememberViewModelStoreNavEntryDecorator<NavKey>(),       // lifecycle-viewmodel-navigation3
   )
   ```
   후자가 없으면 엔트리 안의 `hiltViewModel()`이 **Activity 스코프**로 해석돼 목적지를 떠나도 그 화면의 상태(열린 시트 플래그 등)가 살아남는다. 전자를 전제하므로 둘을 함께 넘겨야 하고, 명시하는 순간 기본값(전자 하나)이 사라진다. 홈은 start destination이라 pop되지 않아 `TodoViewModel`은 여전히 앱 수명 내내 산다 — **엔트리 스코프는 "떠나면 정리"를 보장할 뿐 "홈 상태가 리셋된다"를 뜻하지 않는다**(홈 화면 상태의 수명은 그 피처가 따로 책임진다).
8. **화면 전환은 `NavDisplay` 한 곳에서 정한다.** `transitionSpec`·`popTransitionSpec`·`predictivePopTransitionSpec` 세 개를 **모두** 넘긴다(app `ui/ScreenTransitions.kt`, 값은 `UntangleTheme.motion`). 지정하지 않으면 Nav3 기본값이 push·pop을 700ms 크로스페이드로, 스와이프 back만 spring+0.7 축소로 그려 **같은 뒤로가기가 버튼과 제스처에서 다르게** 보인다. predictive는 스와이프 edge를 받지만 무시하고 pop과 같은 결과를 낸다. `entry<X>(metadata = NavDisplay.transitionSpec { … })` 목적지별 오버라이드는 **쓰지 않는다** — 열면 화면마다 다시 갈라진다.
9. **홈 밖에서 온 상세 열기 요청은 목적지별 단일 nullable 값(`pendingTodoId`·`pendingPlanTodoId`·`pendingPlanToday`) 하나로만 표현하고 그 목적지의 엔트리가 소비한다.** 상세 전용 NavKey·`TodoRoute`·`PlanRoute` 인자 금지(#302, #539) — 상세는 화면이 아니라 홈 안의 시트라 상세 전용 NavKey를 두면 홈의 `editTargetId`와 이중 관리가 되고, `TodoRoute`에 인자를 붙이면 시작 키 동일성으로 clear-to-root를 판정하는 `navigate`가 깨져 백스택에 id가 잔존한다.

### 새 화면 추가 — shape 2가지

**판단 기준**: 그 화면이 *목적지*(뒤로가기로 떠나는, 화면 전체를 차지하는 스택 항목)인가, *일시적 레이어*(현재 화면 위에 얹히고 dismiss로 사라지는 시트/다이얼로그)인가. 전자 = 백스택 라우트, 후자 = 오버레이. 애매하면 백스택 라우트가 기본(오버레이는 상태 필드·Saver·렌더 지점이 각각 늘어나는 비싼 선택이다).

**shape 1 — 백스택 라우트** (예: 설정, 상세 화면):
1. `TopLevelRoutes.kt`에 `@Serializable` NavKey 추가 (args는 프로퍼티로 — typed).
2. `Navigator.navigate`의 `when`은 기본적으로 손대지 않는다 — 신규 키는 자동으로 bring-to-front/push 분기를 탄다. 특수 정책(예: 홈처럼 clear-to-root)이 필요할 때만 분기 추가.
3. app `entryProvider`에 피처의 entry 헬퍼 등록 (`todoEntry(onNavigate = navigator::navigate)`와 동형).
4. 피처 public Route 컴포저블 + entry 헬퍼는 `feature-module-scaffold` 절차대로.

**shape 2 — 오버레이 라우트** (예: Chat과 동급의 시트):
1. `@Serializable` NavKey 추가는 동일.
2. `NavigationState`에 단일 nullable 필드(`internal set`) + **전용 커스텀 Saver**(불변식 1·3) 추가, `rememberNavigationState`에 배선.
3. `Navigator.navigate`에 가로채기 분기(`if (key is XxxRoute) { state.xxxOverlay = key; return }`) + `goBack` 우선순위(오버레이 먼저 닫기) + `dismissXxx` 추가.
4. app에서 `navigator.state.xxxOverlay?.let { … }`로 렌더. 피처는 NavDisplay entry가 아니라 **시트 content 컴포저블**(ChatSheet 동형: `itemId`/args + `onDismiss`)을 public으로 노출.
5. 오버레이가 2개 이상 동시에 열릴 수 있는 설계는 금지 — 겹침 순서·back 우선순위가 모호해진다. 필요해지면 이 스킬을 먼저 개정하라.

### 중복 키/백스택 주의
Nav3 `NavDisplay`는 contentKey가 중복되면(같은 NavKey 인스턴스가 스택에 2번) 크래시한다. **현재 코드는 이미 방어한다**: `Navigator.navigate`가 같은 목적지를 `indexOfFirst`로 찾아 -1이 아니면 pop 또는 `removeAt` 후 `add`(bring-to-front)하므로 같은 목적지는 스택에 최대 1번만 존재한다. 이 분기를 제거·우회하지 말 것. 탭 키(`TabRoute`)는 클래스로 찾으므로 키에 인자가 생겨도 같은 탭은 하나만 쌓이고, 탭 entry는 `entry<…>(clazzContentKey = { …::class.java.name })`로 contentKey를 클래스 이름에 고정해 인자가 바뀌어도 화면 상태와 ViewModel이 유지된다. 탭이 아닌 `data class` NavKey는 args가 같으면 동일 키임에 주의 — args가 다르면(`TimerRoute("a")` vs `TimerRoute("b")`) 서로 다른 키로 취급돼 공존 가능하다. 이것이 문제가 되는 화면(동일 상세의 다중 인스턴스 등)은 키 설계 단계에서 판단하라.

## B. 딥링크 도입 플레이북 (현재 미구현 — 도입 시 이 설계를 따른다)

현재 상태(검증됨): `app/src/main/AndroidManifest.xml`의 MainActivity에는 MAIN/LAUNCHER intent-filter만 있고 VIEW 필터·`launchMode` 지정이 없다. 딥링크는 미구현이다. 도입 시 AndroidArchi의 수제 딥링크 설계를 Untangle의 typed-NavKey 모델로 번안한 아래 구조를 따르라.

**전제**: Nav3에는 내장 딥링크 파서도 NavController도 없다 → URL 매칭·스택 구성·intent 처리를 전부 앱 코드로 소유한다.

### 1. 순수 매칭 로직 — Android 비의존 Kotlin
- `RoutePattern`(`"todo/{itemId}"`식 `{param}` 템플릿) + `matchRoute(segments, query, patterns)` — **exact literal 우선, 그다음 템플릿 매칭**. 미매칭 → null.
- **android.* import 금지** (Uri 파싱은 호출부에서 segments/query로 분해해 넘긴다) — 순수 Kotlin이어야 JVM 유닛테스트 대상이 된다. 매칭 로직은 반드시 유닛테스트를 동반하라.
- **배치**: `core:navigation` 내 순수 Kotlin 파일 권장(예: `DeepLinkPatterns.kt`). 근거 — NavKey와 같은 중립 지대라 "패턴 → typed NavKey" 변환이 NavKey 정의 옆에 살고, core:navigation은 내부 의존 0이라 테스트가 가볍다. (AndroidArchi는 main/domain에 두지만 Untangle엔 공유 도메인 버킷이 없다 — #23.) intent를 실제로 받아 처리하는 코드는 app 소유(매니페스트가 app에 있으므로).

### 2. 매칭 결과 → typed NavKey 변환
- 변환 지점은 매칭 직후 한 곳으로 고정: 문자열 args 맵 → NavKey 생성자 프로퍼티(예: `args["itemId"] → ChatRoute(itemId = …)`).
- **함정**: 템플릿 파라미터명과 args 키는 **문자 단위로 일치**해야 한다(`{itemId}` vs `args["itemID"]` → 컴파일은 되고 값만 조용히 유실). 변환 함수 유닛테스트에서 실제 URL 문자열로 왕복 검증하라.

### 3. 콜드 스타트 — synthetic backstack
- `intent.data`를 매칭 → **부모 체인을 포함한 전체 스택을 단일 소스 함수에서 구성**(예: 상세 딥링크 → `[TodoRoute, DetailRoute(id)]`). 미매칭·null → `[TodoRoute]` fallback. 스택 구성 로직이 두 군데 이상 생기면 위반.
- 구성한 스택은 `rememberNavBackStack` **초기값으로 주입**한다. 현재 `rememberNavigationState()`는 인자가 없으므로, 도입 시 `rememberNavigationState(initialStack: List<NavKey> = listOf(TodoRoute))`처럼 초기 스택 파라미터를 열고 `rememberNavigator`를 경유해 Activity의 intent에서 내려보낸다.
- **Untangle 특유의 번안**: Chat 딥링크는 synthetic backstack에 넣지 않는다 — 결과는 스택 `[TodoRoute]` + `chatOverlay = ChatRoute(itemId)`다(불변식: ChatRoute는 백스택에 절대 없음). 즉 매칭 결과는 "초기 스택 + 초기 오버레이" 쌍으로 모델링하라.

### 4. 웜 스타트 — singleTop + onNewIntent
- MainActivity에 `android:launchMode="singleTop"` 추가 + `onNewIntent`에서 재매칭.
- **leaf 딥링크**: 기존 스택 보존 + bring-to-front. `Navigator.navigate`가 이미 remove-후-add로 이를 구현하므로(§A 중복 키) **웜 스타트 leaf는 `navigator.navigate(matchedKey)` 호출로 충분**하다 — Nav3 contentKey 중복 크래시도 같은 분기가 막는다.
- **루트(홈) 딥링크**: 스택 리셋 정책 — 역시 `navigate(TodoRoute)`가 clear-to-root로 이미 구현. 별도 코드를 만들지 말고 Navigator 정책을 재사용하라.
- **현황(#302)**: `singleTop` + `onNewIntent`는 이미 매니페스트·`MainActivity`에 들어와 있다(알림 탭 처리 — 콜드=`onCreate`·웜=`onNewIntent` 단일 접점). 다만 알림 인텐트는 URL 매칭 없이 `data` URI 스킴(`untangle-reminder://`)만으로 판별하므로, 위 §B.1~3의 범용 패턴 매칭·synthetic 백스택 구성은 여전히 미구현이다.

### 5. 매니페스트·검증
- App Links intent-filter(`android.intent.action.VIEW` + `autoVerify`)는 **app 매니페스트 소유**(피처에 두지 않는다). 도메인은 제품 미확정이므로 도입 시 확정해 기입.
- 에뮬레이터에서 VIEW 암시 인텐트는 verified 도메인이 없으면 앱으로 라우팅되지 않는다 — **explicit component `-n` 지정이 필요**하다.
- 스모크 테스트 템플릿(applicationId = `untangle.ai.kr.dev`[개발 빌드 = dev flavor `applicationIdSuffix ".dev"`], 런처 FQCN = `com.untangle.app.MainActivity` — 소스 패키지는 유지하고 namespace만 전환했으므로 축약형 불가, `app/build.gradle.kts`에서 검증):
  ```bash
  adb shell am start -W -a android.intent.action.VIEW \
    -d "https://<도메인>/todo/abc123" \
    -n untangle.ai.kr.dev/com.untangle.app.MainActivity
  ```
  콜드/웜 각각 검증: 앱 종료 후 실행(콜드 → synthetic 스택 확인), 홈 화면 띄운 채 재실행(웜 → 스택 보존+bring-to-front 확인), 이후 back 눌러 부모 체인 순서 확인.

## C. AndroidArchi와의 설계 차이 (혼동 방지)

| 축 | Untangle (이 저장소) | AndroidArchi (레퍼런스) |
|---|---|---|
| 라우트 타입 | 목적지별 **typed NavKey**(`@Serializable` data class/object, args=프로퍼티) | 단일 `GenericNavKey` + path 문자열 dispatch |
| 라우팅 결정 | `Navigator`의 타입 분기(`key is ChatRoute`) | 중앙 레지스트리(path → 화면) |
| 상태 홀더 | `Navigator`/`NavigationState` — **Compose 스코프**(`rememberNavigator`) | 채널 기반 **Singleton** `NavigationHelper`(ViewModel/UseCase에서 네비게이트 가능) |
| 네비게이트 발신 | Composable 계층에서 `onNavigate(NavKey)` 콜백으로만 | 어느 계층에서든 helper 호출 |

**Untangle은 typed 방식을 유지한다.** 이유: 컴파일 타임 안전(args 오타가 타입 에러로 잡힘 — B-2의 문자열 키 유실 함정이 원천 차단됨) + 피처 소유 원칙(중앙 레지스트리는 공통 버킷화된다). AndroidArchi 패턴을 "참고"하더라도 GenericNavKey·Singleton helper를 들여오지 말 것. **ViewModel발 네비게이션이 필요해지면** 그때 별도 검토 항목으로 올린다(현재는 SideEffect → Route 수집 → `onNavigate`로 충분).

## 마치고 — 체크리스트
- [ ] 백스택/오버레이 변이가 Navigator 밖에 생기지 않았는가 (불변식 5)
- [ ] 새 NavKey가 `@Serializable`인가; 새 오버레이/보존 상태에 커스텀 Saver를 붙였는가 (불변식 3)
- [ ] 오버레이 상태가 단일 nullable 값인가 — Boolean/id 분리 금지 (불변식 1·2)
- [ ] `navigate`의 bring-to-front/clear-to-root 분기를 우회하지 않았는가 (§A 중복 키)
- [ ] 홈 밖 상세 열기 요청이면: 목적지별 단일 pending 값(`pendingTodoId`·`pendingPlanTodoId`·`pendingPlanToday`) 하나로만 표현하고 `replacePendingExternalEntry`로 세웠는가 — 상세 전용 NavKey·Route 인자 금지 (§A 불변식 9)
- [ ] 딥링크 작업이면: 매칭 로직 순수 Kotlin + 유닛테스트, synthetic 스택 단일 소스, Chat은 오버레이로 (§B)
- [ ] 구조가 바뀌었으면(오버레이 추가·Navigator 정책 변경 등) 이 스킬과 변경 이력(`docs/decisions/changelog.md`)을 갱신했는가, iOS parity issue(`cross-repo-parity`)를 만들었는가
