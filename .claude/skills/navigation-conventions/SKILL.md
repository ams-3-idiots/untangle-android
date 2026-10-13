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
- **외부 진입 요청**: 알림·위젯이 계획 탭의 상세·오늘을 여는 요청은 `NavigationState`의 값이 아니라 탭 키의 직렬화 가능한 인자(`PlanRoute(request: PlanRequest?)`)다. `PlanRequest`는 `ShowToday`·`AddToday`(오늘 + 추가 시트)·`OpenTask(taskId)` 셋이고, 각각 진입마다 `newRequestId()`로 만든 `id`를 갖는다. `TodoRoute`는 인자가 없어 `request`가 항상 null이다. `feature:plan`의 Composable `PlanRoute`가 `LaunchedEffect(request?.id)`로 `PlanViewModel.onExternalRequest`에 보내고, ViewModel이 처리한 마지막 `id`를 `SavedStateHandle`에 기록해 한 번만 처리한다. 요청은 키에 실려 백스택과 함께 저장된다. 계획 탭 위로 가려진 할 일 탭의 낡은 시트는 Navigator가 아니라 할 일 탭이 떠날 때 스스로 닫는다(`feature:todo`).
- NavKey 정의(`TopLevelRoutes.kt`, 전부 kotlinx `@Serializable`):
  ```kotlin
  sealed interface TabRoute : NavKey { val request: TabRequest? }   // 하단 바 탭 키 — Navigator가 클래스로 비교한다
  @Serializable data object TodoRoute : TabRoute
  @Serializable data class PlanRoute(override val request: PlanRequest? = null) : TabRoute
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
    - 단, 요청 없는 탭 키(`key is TabRoute && key.request == null`, 하단 바 이동)가 이미 쌓인 탭으로 가면 `add`할 키로 새 키 대신 **쌓인 키**를 쓴다 — 갈아 끼우면 아직 처리하지 않은 요청이 사라진다.
- `fun openFromOutside(key: NavKey)` — 외부 진입(알림·위젯)의 이동. `navigate(state.startKey)`로 Chat을 닫고 루트까지 되돌린 뒤 `navigate(key)`. 처리가 끝난 백스택은 홈 하나이거나 홈 위에 목적지 하나다. app이 Chat 닫기와 루트 복귀의 순서를 알면 진입 경로를 더할 때 하나를 빠뜨릴 수 있어, 외부 진입의 이동은 이 메서드 하나로만 한다.
- `fun goBack()` — 오버레이 열림 → 오버레이만 닫음; 스택 크기 ≤ 1 → no-op(시스템 back에 양보, throw하지 않음); 그 외 → pop
- `fun dismissChat()` — `state.chatOverlay = null` (가시성+itemId 원자적 클리어)
- 요청을 만드는 쪽은 목적지 피처다 — `feature:plan`의 `PlanEntryLinks`가 링크를 `PlanRoute(request)`로 해석해 돌려주고, app은 그 키로 `openFromOutside`를 부를 뿐이다(§B). `Navigator`는 요청의 종류를 모르고 `request == null` 여부만 읽는다.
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
8. **화면 전환은 `NavDisplay` 한 곳에서 정한다.** `transitionSpec`·`popTransitionSpec`·`predictivePopTransitionSpec` 세 개를 **모두** 넘긴다(`core:navigation`의 `util/ScreenTransitions.kt`가 `pushTransition()`·`popTransition()`·`predictivePopTransition()`을 내놓고 app은 꽂기만 한다). 지정하지 않으면 Nav3 기본값이 push·pop을 700ms 크로스페이드로, 스와이프 back만 spring+0.7 축소로 그려 **같은 뒤로가기가 버튼과 제스처에서 다르게** 보인다. predictive는 스와이프 edge를 받지만 무시하고 pop과 같은 결과를 낸다. `entry<X>(metadata = NavDisplay.transitionSpec { … })` 목적지별 오버라이드는 **쓰지 않는다** — 열면 화면마다 다시 갈라진다.
9. **외부 진입 요청은 탭 키의 직렬화 가능한 인자(`TabRoute.request`)로 싣고, 받는 ViewModel이 요청 `id`로 한 번만 처리한다.** 요청은 원시 값과 진입마다 `newRequestId()`로 새로 만든 `id`만 갖는다. 키는 처리 뒤에도 백스택에 남으므로 받는 ViewModel이 처리한 마지막 `id`를 `SavedStateHandle`에 기록해 같은 `id`를 거른다(재구성·회전·프로세스 종료 뒤 복원). `Navigator`는 요청의 종류를 모르고, 요청 없는 탭 키로 이동하면 쌓인 키와 그 요청을 그대로 둔다. 상세 전용 NavKey는 두지 않는다 — 상세는 화면이 아니라 탭 안의 시트라 탭의 시트 상태와 이중 관리가 된다.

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

## B. 외부 진입 링크 — 알림·위젯 링크(구현됨)와 일반 딥링크(미구현)

### 1. 현재 구조 — 목적지 피처가 해석하고, app은 핸들러 집합만 쓴다
- **계약은 `core:deeplink`**: `Source`(출처와 진입 값 — `Widget(remainingCount)`·`Reminder(reservationId)`, `value`가 링크에 싣는 출처 이름이다. 같은 타입이 `PlanRequest.source`에 실린다) · `PlanLinks`(출처가 계획 탭으로 가는 링크를 만든다) · `EntryLinkHandler`(`patterns`와 `match(uri): NavKey?`). 구현은 목적지 피처가 갖는다 — `feature:plan`의 `PlanEntryLinks`(`entry/`)가 `PlanLinks`와 `EntryLinkHandler`를 한 클래스로 구현하고 Hilt가 `PlanLinks`와 `Set<EntryLinkHandler>`에 묶는다.
- **흐름**: 위젯·알림이 `PlanLinks`로 링크를 만들어 인텐트 data에 싣는다 → `MainActivity.handleEntryIntent`(콜드=`onCreate`·웜=`onNewIntent` 단일 접점)가 어느 핸들러에도 맞지 않는 링크는 버리고 맞으면 URI 문자열 하나만 보관한다 → 로그인 게이트 뒤 `UntangleApp`이 `entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }`로 탭 키를 얻어 `navigator.openFromOutside(key)`에 넘긴다. app은 링크 형식·출처 이름·`PlanRequest`·`Source`를 모른다.
- **패턴은 Navigation 3 1.2.0 `UriDeepLinkMatcher`로 맞춘다.** 패턴 변수는 `@Serializable` 링크 타입이 받는다 — 경로 변수는 `{이름}`, 파라미터는 `이름={이름}`으로 쓰고 변수 이름은 링크 타입의 필드 이름과 같아야 한다. `DeepLinkUri`가 `android.net.Uri`라 해석 테스트는 Robolectric(`@Config(sdk = [34])`)이다.
- **계획 탭에 진입을 더하는 절차**: `feature:plan`의 `PlanEntryLinks`에 패턴·링크 타입·분기를 더한다. `core:navigation`과 app은 고치지 않는다. 출처가 새 링크를 만들어야 하면 `PlanLinks`(`core:deeplink`)에 만드는 함수를 더한다.
- **링크 형식**: `untangle://{route}/{경로}?source={출처}&…`. scheme은 `untangle` 하나, host(route)는 목적지 피처(지금은 `plan`), 출처는 `source` 파라미터다. `source`는 패턴에 적지 않아 목적지를 고르는 데 쓰이지 않는다. 만드는 모든 링크에 `source`를 붙이고(빠지면 계측에서 조용히 빠지므로 테스트로 확인) 맨 앞에 두며, 나머지는 키 이름순이고 값이 없는 파라미터는 쓰지 않는다. 옛 scheme(`untangle-widget`·`untangle-reminder`)은 만들지 않고 받기만 한다(§B.2 불변식 9).
- **경로 규칙**: route 아래는 서버 API처럼 복수형 자원 이름과 ID로 짓는다 — 할 일은 어느 목적지에서나 `tasks/{taskId}`, 여러 단어 자원 이름은 소문자와 하이픈. ID는 경로에, 부가 정보와 진입 값은 파라미터에 둔다(ID가 파라미터에 있으면 목적지가 경로만 보고 자원을 고르지 못한다). 자원에 대한 화면 동작은 그 경로 아래 고정 이름으로 둔다(추가 시트는 `tasks/add`). 고정 이름은 그 패턴에 경로 변수가 없을 때만 ID 변수와 같은 자리에 둔다 — `tasks/{taskId}/subtasks/add`처럼 경로 변수가 있으면 같은 자리에 변수가 있는 패턴(`tasks/{taskId}/subtasks/{subtaskId}`)과 마디 수를 다르게 짓는다. 마디 수가 같으면 아래 대조 기준의 마지막 항목에 따라 고정 이름이 ID로 해석된다.
- **Navigation 3 1.2.0 matcher의 대조 기준**(navigation3-runtime 1.2.0 소스로 확인):
  - scheme·host·고정 경로 마디는 대소문자를 구분하지 않고 비교하며 모두 같아야 맞는다. 경로 마디의 개수와 끝의 `/` 여부도 같아야 맞는다.
  - `{이름}` 마디의 값은 디코딩해 같은 이름의 필드로 넘긴다. 빈 마디도 맞고 값은 빈 문자열이 된다.
  - 패턴에 적은 파라미터가 URI에 있으면 추출하고, 없으면 필드의 기본값을 쓰며, 기본값도 없으면 맞지 않는다. 패턴에 적지 않은 파라미터는 무시한다.
  - 여러 패턴이 맞으면 변수가 없는 경로, 경로 변수가 많은 패턴, 추출한 값이 있는 패턴, 추출한 값이 많은 패턴 순으로 우선한다.

### 2. 불변식 (위반 = 회귀)
1. **링크의 패턴과 해석은 목적지 피처가 갖고, 다른 모듈은 `core:deeplink`의 인터페이스로만 다룬다.** 목적지 피처 밖에서는 링크 문자열을 잇거나 쪼개지 않는다 — 출처는 링크 인터페이스에 출처와 진입 값을 넘겨 링크를 만들고, app은 받은 링크를 핸들러 집합에 넘겨 탭 키를 얻는다. 문자열을 따로 이어 붙이면 해석하는 패턴과 형식이 어긋나도 드러나지 않는다.
2. **출처 피처는 목적지의 탭 키·요청 타입·링크 타입을 모른다.** 탭 키를 만들려면 `core:navigation`에 의존해야 하는데 모듈 의존 계약이 금지한다.
3. **핸들러끼리 패턴의 scheme과 host가 겹치지 않는다.** Hilt 집합은 순서가 없어 두 핸들러가 같은 링크에 맞으면 어느 탭으로 갈지 정해지지 않는다. app의 `EntryLinkHandlersTest`가 잠근다.
4. **어느 핸들러에도 맞지 않거나 할 일 ID가 빈 링크는 보관하지 않는다.** 이동할 목적지가 없다.
5. **PendingIntent의 동일성을 가르는 값(할 일 ID)은 URI 경로에 둔다.** extra로 옮기면 다른 할 일의 PendingIntent가 서로를 덮어쓴다.
6. **한 피처 안에서 여러 패턴이 맞으면 Navigation 3 결과 순서에서 가장 앞선 것을 고르고, 순위가 같으면 목록 앞의 것을 고른다.** 발행 링크 하나에 변수가 있는 경로가 둘 이상 맞으면 테스트가 실패해야 한다 — Navigation 3는 변수가 있는 경로끼리 고정 마디의 개수가 아니라 경로 변수와 추출한 값의 개수로 순서를 정하므로 그런 링크는 의도와 다른 타입으로 해석될 수 있다.
7. **받지 않는 값(빈 할 일 ID)은 맞춘 결과에서 걸러 맞지 않은 것으로 본다. 링크 타입의 생성자에서 검사하지 않는다.** Navigation 3 matcher는 `DeepLinkDecoderException`만 잡으므로 생성자가 던진 예외는 앱을 죽인다.
8. **패턴에 적은 파라미터는 링크 타입에서 기본값을 가진다**(nullable만으로는 선택 인자가 아니다). 기본값이 없으면 그 파라미터가 빠진 링크는 맞지 않는다. 빠질 수 있는 진입 값은 패턴에 적지 않고 URI 원문에서 읽는다.
9. **패턴은 지금과 이전 버전의 발행 코드가 만든 링크를 모두 받아야 한다.** 받지 못하면 이미 게시된 알림과 그려진 위젯의 링크가 열리지 않는다. 발행 코드가 만들지 않는 링크는 받지 않아도 된다.
10. **`source`와 진입 값 파라미터 이름은 서로, 그리고 패턴에 파라미터로 적은 변수 이름과 겹치지 않게 짓는다.** 겹치면 한 링크에 같은 키가 두 번 들어가, URI 원문에서는 앞의 값만 읽히고 matcher는 두 값을 한 변수로 함께 꺼낸다.
11. **출처는 새 링크면 `source` 값, 옛 링크면 scheme으로 판정하고, 그 출처가 만드는 링크에만 그 출처의 진입 값을 싣는다.** `source`가 없거나 모르는 값이거나 그 출처가 만들지 않는 링크는 진입 값 없이 목적지로 간다 — MainActivity는 런처라 다른 앱도 임의의 `source`를 붙여 보낼 수 있고, 그 링크를 기록하면 그 출처의 집계가 틀어진다. 생성 실수로 링크가 열리지 않는 것이 계측 하나가 빠지는 것보다 나쁘므로 진입 값이 없어도 목적지로는 보낸다.

### 3. 미구현 — 일반 딥링크(App Links)와 synthetic 백스택
위 §B.1의 알림·위젯 링크는 홈 위에 탭 키 하나를 올리는 `openFromOutside`로 끝난다. 아래는 부모 체인이 있는 목적지나 https 딥링크를 도입할 때 따를 설계이며 **아직 구현되지 않았다.** 링크 → 탭 키 해석은 도입 시에도 §B.1의 `EntryLinkHandler`로 한다.

**콜드 스타트 — synthetic backstack**
- `intent.data`를 매칭 → **부모 체인을 포함한 전체 스택을 단일 소스 함수에서 구성**(예: 상세 딥링크 → `[TodoRoute, DetailRoute(id)]`). 미매칭·null → `[TodoRoute]` fallback. 스택 구성 로직이 두 군데 이상 생기면 위반.
- 구성한 스택은 `rememberNavBackStack` **초기값으로 주입**한다. 현재 `rememberNavigationState()`는 인자가 없으므로, 도입 시 `rememberNavigationState(initialStack: List<NavKey> = listOf(TodoRoute))`처럼 초기 스택 파라미터를 열고 `rememberNavigator`를 경유해 Activity의 intent에서 내려보낸다.
- **Untangle 특유의 번안**: Chat 딥링크는 synthetic backstack에 넣지 않는다 — 결과는 스택 `[TodoRoute]` + `chatOverlay = ChatRoute(itemId)`다(불변식: ChatRoute는 백스택에 절대 없음). 즉 매칭 결과는 "초기 스택 + 초기 오버레이" 쌍으로 모델링하라.

**웜 스타트 — singleTop + onNewIntent**
- `android:launchMode="singleTop"`과 `onNewIntent`는 이미 `MainActivity`에 있다(외부 진입의 콜드·웜 단일 접점). 부모 체인을 포함한 재구성은 미구현이다.
- **leaf 딥링크**: 기존 스택 보존 + bring-to-front. `Navigator.navigate`가 이미 remove-후-add로 이를 구현하므로(§A 중복 키) **웜 스타트 leaf는 `navigator.navigate(matchedKey)` 호출로 충분**하다 — Nav3 contentKey 중복 크래시도 같은 분기가 막는다. 외부 진입은 `openFromOutside`가 같은 분기를 쓴다.
- **루트(홈) 딥링크**: 스택 리셋 정책 — 역시 `navigate(TodoRoute)`가 clear-to-root로 이미 구현. 별도 코드를 만들지 말고 Navigator 정책을 재사용하라.

**매니페스트·검증**
- 현재 `app/src/main/AndroidManifest.xml`의 MainActivity에는 MAIN/LAUNCHER intent-filter만 있다. 알림·위젯 인텐트는 컴포넌트를 직접 지정(`setClassName`)해 VIEW 필터가 필요 없다. App Links intent-filter(`android.intent.action.VIEW` + `autoVerify`)는 **app 매니페스트 소유**(피처에 두지 않는다)이고 도메인은 제품 미확정이므로 도입 시 확정해 기입.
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
- [ ] 외부 진입 요청이면: 탭 키의 `request`(원시 값 + 진입마다 새로 만든 `id`)로 싣고 받는 ViewModel이 `SavedStateHandle`의 마지막 처리 `id`로 한 번만 처리하는가 — 상세 전용 NavKey 금지, `Navigator`는 요청의 종류를 모른다 (§A 불변식 9)
- [ ] 외부 진입 링크 작업이면: 패턴·해석은 목적지 피처의 `EntryLinkHandler`(Nav3 `UriDeepLinkMatcher`)와 Robolectric 테스트에 두고, 다른 모듈은 `core:deeplink`로만 다루며, `core:navigation`·app은 고치지 않았는가 (§B.1·§B.2)
- [ ] 일반 딥링크(미구현 설계) 도입이면: synthetic 스택 단일 소스, Chat은 오버레이로 (§B.3)
- [ ] 구조가 바뀌었으면(오버레이 추가·Navigator 정책 변경 등) 이 스킬과 변경 이력(`docs/decisions/changelog.md`)을 갱신했는가, iOS parity issue(`cross-repo-parity`)를 만들었는가
