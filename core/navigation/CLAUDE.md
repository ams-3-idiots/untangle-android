# :core:navigation — Nav3 NavKey 정의 (피처 간 중립 지대)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.
> 런타임 네비 모델·불변식 정본: `.claude/skills/navigation-conventions`.

## 역할
- 피처 간 이동의 **중립 계약**인 Nav3 `NavKey` 목적지 키를 정의한다. 피처는 서로를 가리키지 않고 이 키만 방출하고(`onNavigate: (NavKey) -> Unit`), **app이 실제 화면을 조립**한다 — 계약 §1.1 `feature ↛ feature`의 강제 지점.
- 백스택/오버레이 **상태와 조작**도 여기 산다(`NavigationState`/`Navigator`). app은 상태를 소비만 하고 조작은 `Navigator` 메서드로만 한다.

## 여기 두는 것
| 파일 | 내용 |
| --- | --- |
| `TopLevelRoutes.kt` | 백스택 목적지(`TodoRoute`=start · `PlanRoute` · `SettingsRoute` · `PrivacyRoute` · `NotificationSettingsRoute` · `TimerRoute`)와 오버레이 키 `ChatRoute`, 하단 바 탭 키의 상위 타입 `sealed interface TabRoute`(`TodoRoute`·`PlanRoute`가 구현). 키는 전부 `@Serializable` + `NavKey`. |
| `NavigationState.kt` | 단일 `NavBackStack<NavKey>` + `chatOverlay: ChatRoute?` + 홈·계획 탭이 한 번 소비하는 외부 진입 신호들, 계획 탭 오늘 요청 enum `PlanTodayRequest { Open, Add }`, `rememberNavigationState()`. |
| `Navigator.kt` | 백스택·오버레이 조작, 외부 진입의 이동 `openFromOutside`, 외부 Home/Add/OpenTodo/OpenPlanTodo/PlanToday/PlanAddToday 요청, 각 pending 신호 소비, `rememberNavigator()`. |

- **`ChatRoute`는 백스택 목적지가 아니다** — app 라우터가 가로채 ModalBottomSheet 오버레이로 연다. `itemId`는 쪼개기 대상이고 `splitIntro`는 쪼갤 대상 없이 설명용 할 일의 쪼개기 인사로 여는 플래그다(`itemId`와 함께 쓰지 않는다). `source`는 진입 경로 계측 값이며 챗 동작을 결정하지 않는다. 저장된 구버전 키에 경로가 없으면 `unknown`, `splitIntro`가 없으면 `false`로 복원한다.
- `pendingTodoId`·`pendingPlanTodoId`·`pendingPlanToday`·`pendingAddTodo`·`pendingDismissTodoSheets`는 앱 밖에서 온 할 일 상세/계획 탭 상세/계획 탭 오늘(`PlanTodayRequest.Open`)·오늘 추가(`Add`)/추가/Home 요청을 나른다. 생산자는 app이고 소비자는 `pendingPlanTodoId`·`pendingPlanToday`가 `feature:plan`의 `planEntry`, 나머지 셋이 `feature:todo`의 `todoEntry`이며 처리 즉시 각 신호를 비운다. 외부 요청은 이동을 `openFromOutside(key)`에 맡기고(루트까지 pop한 뒤 `key`로 이동하며, Chat 오버레이는 그 안의 `navigate`가 닫는다) `replacePendingExternalEntry`로 다섯 신호를 한 번에 갈아 끼운다(앞선 요청의 신호가 남지 않는다). Home·Add·OpenTodo 요청은 홈으로 복귀해 계획 탭 위에서도 백스택이 `[TodoRoute]`가 되고, `requestOpenPlanTodo`·`requestPlanToday`·`requestPlanAddToday`는 `PlanRoute`를 push해 `[TodoRoute, PlanRoute]`로 만든다. 이 셋은 `pendingDismissTodoSheets`도 함께 세운다 — 계획 탭이 맨 위인 동안은 할 일 탭의 ViewModel이 요청을 보지 못하므로, 홈으로 돌아왔을 때 낡은 시트가 남지 않게 닫는다.
- 요청의 출처는 알림과 위젯이다. 알림과 위젯 행은 `requestOpenPlanTodo`, 위젯의 머리·빈 상태·여백은 `requestPlanToday`, 위젯의 +는 `requestPlanAddToday`다. `requestOpenTodo`의 호출자는 계획 탭이 읽지 못한 할 일을 돌려받는 `onOpenTodoFromReminder` 하나다. `requestHome`·`requestAddTodo`는 호출자가 없지만 남긴다 — `pendingAddTodo`를 챗 자동 열기 조건 `homeUncovered`가 읽어서, 지우면 Navigator 구조 정리로 번진다.
- **탭은 단일 백스택 위의 목적지다.** `TodoRoute`와 `PlanRoute`는 탭별 백스택이 없고, `navigate(PlanRoute)`는 `TodoRoute` 위에 push, `navigate(TodoRoute)`는 루트까지 pop한다. `navigate`는 `ChatRoute`가 아니면 Chat 오버레이를 먼저 닫고(Chat이 아닌 화면은 언제나 Chat 없이 보인다), 같은 목적지를 `TabRoute`이면 클래스로, 나머지는 값으로 찾는다 — 탭 키에 인자가 생겨도 같은 탭이 백스택에 하나만 있게 하려는 것이다. 탭 entry(`todoEntry`·`planEntry`)는 contentKey를 클래스 이름으로 고정한다: 키 값을 따르면 요청이 바뀔 때마다 화면 상태와 ViewModel이 새로 만들어지고, 같은 contentKey가 둘이면 Navigation 3가 앱을 죽인다. 하단 바의 할 일 탭이 계획 탭을 따로 처리하지 않아도 되는 이유이며, 탭 전환 전용 조작은 `Navigator`에 두지 않는다 — `requestOpenPlanTodo`·`requestPlanToday`·`requestPlanAddToday`는 탭 전환이 아니라 알림·위젯이 계획 탭의 상세나 오늘을 여는 요청이다.
- 가시성: `Navigator`·`NavigationState`·`remember*`는 **public**(app 소비), 상태 setter만 `internal`.

## 여기 두지 않는 것
- NavEntry 등록·`NavDisplay` 조립 → `app`. 화면 Composable·ViewModel → 각 피처 `presentation/`.
- 라우팅 인자에 얽힌 도메인 로직 → 그 피처.

## 의존성
- **내부 core 의존 0.** NavKey는 도메인 타입을 싣지 않고 원시/직렬화 가능 값(String id 등)만 나른다 — `:core:common`·`:core:ui`·`:core:designsystem`·data 계층 모두 금지(당연히 `:feature:*`·`:app`도).
- 외부: `androidx.navigation3.runtime`를 **api**로 노출(NavKey 타입이 피처·app 시그니처에 뜬다), `kotlinx.serialization.json`(`ChatOverlaySaver`).
- compose-runtime/saveable은 `untangle.android.library.compose` convention이 전이 제공한다(상태 홀더 호스팅용, 별도 카탈로그 별칭 없음).

## 관례
- 키는 인자 없으면 `data object`, 있으면 `data class`. 인자는 원시/직렬화 가능 타입만.

## 관련 모듈
- `:app` — 이 키를 NavEntry/오버레이로 조립하는 유일한 곳. 유일하게 `build.gradle.kts`에 직접 선언한다.
- 모든 `:feature:*` — 키를 방출·소비. 의존은 `untangle.android.feature` convention plugin이 자동으로 건다(피처 `build.gradle.kts`에 선언이 없는 이유).
