# :core:navigation — Nav3 NavKey 정의 (피처 간 중립 지대)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.
> 런타임 네비 모델·불변식 정본: `.claude/skills/navigation-conventions`.

## 역할
- 피처 간 이동의 **중립 계약**인 Nav3 `NavKey` 목적지 키를 정의한다. 피처는 서로를 가리키지 않고 이 키만 방출하고(`onNavigate: (NavKey) -> Unit`), **app이 실제 화면을 조립**한다 — 계약 §1.1 `feature ↛ feature`의 강제 지점.
- 백스택/오버레이 **상태와 조작**도 여기 산다(`NavigationState`/`Navigator`). app은 상태를 소비만 하고 조작은 `Navigator` 메서드로만 한다.

## 여기 두는 것
| 파일 | 내용 |
| --- | --- |
| `key/NavKeys.kt` | 시작 전 목적지(`SplashRoute`·`LoginRoute`), 제품 백스택 목적지(`TodoRoute`=제품 `startKey` · `PlanRoute` · `SettingsRoute` · `PrivacyRoute` · `NotificationSettingsRoute` · `TimerRoute` · `NoticeRoute` · `NoticeDetailRoute`)와 오버레이 키 `ChatRoute`, 하단 바 탭 키의 상위 타입 `sealed interface TabRoute`(`TodoRoute`·`PlanRoute`가 구현, 외부 진입 요청을 `request: TabRequest?`로 싣는다). 키는 전부 `@Serializable` + `NavKey`. |
| `request/TabRequest.kt` | 탭 키에 싣는 요청 타입 `TabRequest`·`PlanRequest`와 `newRequestId()`. 키가 아니라 키의 인자라 `key/`와 패키지를 나눈다. |
| `NavigationState.kt` | 단일 `NavBackStack<NavKey>` + `chatOverlay: ChatRoute?`, fresh 초기 키와 `rememberNavigationState()`. |
| `NavigationStartupViewModel.kt` | Activity 범위의 초기 진입 처리 상태. 백스택·Chat·인증 상태는 소유하지 않는다. |
| `Navigator.kt` | 백스택·오버레이 조작, 외부 진입의 이동 `openFromOutside`, 시작 전 이동 `replaceAll`·`removePreStartRoutes`, `rememberNavigator()`. |
| `util/ScreenTransitions.kt` | 화면 전환 3종 `pushTransition()`·`popTransition()`·`predictivePopTransition()` — app이 `NavDisplay`의 세 spec 인자에 그대로 꽂는다. 목적지별 오버라이드(`entry(metadata = …)`)는 두지 않는다: 같은 back이 화면마다 다르게 보인다. 템포 250ms는 이 파일의 private 값이다(designsystem 토큰이 아니다). |

- **`ChatRoute`는 백스택 목적지가 아니다** — app 라우터가 가로채 ModalBottomSheet 오버레이로 연다. `itemId`는 쪼개기 대상이고 `splitIntro`는 쪼갤 대상 없이 설명용 할 일의 쪼개기 인사로 여는 플래그다(`itemId`와 함께 쓰지 않는다). `source`는 진입 경로 계측 값이며 챗 동작을 결정하지 않는다. 저장된 구버전 키에 경로가 없으면 `unknown`, `splitIntro`가 없으면 `false`로 복원한다.
- **초기 목적지와 제품 루트는 다르다.** 초기 목적지는 `SplashRoute`지만 `NavigationState.startKey`는 `TodoRoute`다. `rememberNavigationState()`는 NavEntry 밖의 Activity 소유자 범위에서 호출하며 초기 진입 처리 여부를 저장 상태에 넣지 않는다.
- **시작 전 화면이 남아 있는 동안 일반 이동·외부 진입을 호출하지 않는다.** 시작 전 화면을 떠나는 콜백은 `replaceAll` 또는 `removePreStartRoutes`를 사용하고, 화면에서 백스택을 직접 수정하지 않는다.
- **외부 진입 요청은 탭 키의 인자다.** 알림·위젯이 계획 탭의 상세나 오늘을 여는 요청은 `PlanRoute(request: PlanRequest?)`로 실린다 — `PlanRequest.ShowToday`(오늘 보기)·`AddToday`(오늘 + 시작 시각 없는 추가 시트)·`OpenTask(taskId, isSample)`. `TodoRoute`는 인자가 없고 `request`가 항상 null이다. 요청은 원시 값과 진입마다 `newRequestId()`로 새로 만든 `id`, 진입 값 `source: Source?`(`core:deeplink`의 `Source` — `Widget(remainingCount)`·`Reminder(reservationId)`)만 갖는다 — `source`가 있으면 `feature:plan`이 처리한 뒤 진입 이벤트를 기록하고, `source`·`isSample`의 기본값은 이 필드가 없던 빌드가 저장한 백스택을 복원하게 한다. 키가 요청을 처리한 뒤에도 백스택에 남으므로 요청을 한 번만 처리하는 일은 받는 ViewModel이 `id`로 한다(`feature:plan`). `Navigator`는 요청의 종류를 모르고 `TabRoute.request`만 읽는다.
- 외부 진입의 이동은 `openFromOutside(key)` 하나다 — 루트까지 pop한 뒤 `key`로 이동하며, Chat 오버레이는 그 안의 `navigate`가 닫는다. 끝나면 백스택은 `[TodoRoute]`이거나 `[TodoRoute, key]`다. 요청이 실린 탭 키는 목적지 피처(`feature:plan`의 `PlanEntryLinks`)가 링크를 해석해 만들고, 이 함수를 부르는 곳은 app뿐이다(`app/CLAUDE.md`).
- **탭은 단일 백스택 위의 목적지다.** `TodoRoute`와 `PlanRoute`는 탭별 백스택이 없고, `navigate(PlanRoute())`는 `TodoRoute` 위에 push, `navigate(TodoRoute)`는 루트까지 pop한다. `navigate`는 `ChatRoute`가 아니면 Chat 오버레이를 먼저 닫고(Chat이 아닌 화면은 언제나 Chat 없이 보인다), 같은 목적지를 `TabRoute`이면 클래스로, 나머지는 값으로 찾는다 — 탭 키에 인자가 있어도 같은 탭이 백스택에 하나만 있게 하려는 것이다. **요청 없는 탭 키(`request == null`, 하단 바 이동)로 이미 쌓인 탭에 가면 쌓인 키를 그대로 두고 맨 위로만 옮긴다** — 새 키로 갈아 끼우면 아직 처리하지 않은 요청이 사라진다. 요청이 있는 탭 키는 쌓인 키를 대체한다. 탭 entry(`todoEntry`·`planEntry`)는 contentKey를 클래스 이름으로 고정한다: 키 값을 따르면 요청이 바뀔 때마다 화면 상태와 ViewModel이 새로 만들어지고, 같은 contentKey가 둘이면 Navigation 3가 앱을 죽인다. 하단 바의 할 일 탭이 계획 탭을 따로 처리하지 않아도 되는 이유이며, 탭 전환 전용 조작은 `Navigator`에 두지 않는다.
- 가시성: `Navigator`·`NavigationState`·`remember*`는 **public**(app 소비), 상태 setter만 `internal`.

## 여기 두지 않는 것
- NavEntry 등록·`NavDisplay` 조립 → `app`(전환 spec은 여기 `util/`에서 받아 꽂을 뿐이다). 화면 Composable·화면 ViewModel → 각 피처 `presentation/`.
- 라우팅 인자에 얽힌 도메인 로직 → 그 피처.

## 의존성
- **내부 의존은 `:core:deeplink` 하나다**(`implementation`) — `PlanRequest.source`의 타입 `Source`가 거기 있다. `PlanRequest`·`PlanRoute`를 참조하는 모듈이 `feature:plan`·`app`·이 모듈뿐이고 앞의 둘은 `core:deeplink`를 이미 선언해, 시그니처에 떠도 `api`로 올리지 않는다. NavKey는 도메인 타입을 싣지 않고 원시/직렬화 가능 값(String id 등)만 나른다 — `:core:common`·`:core:ui`·`:core:designsystem`·data 계층 모두 금지(당연히 `:feature:*`·`:app`도).
- 외부: `androidx.navigation3.runtime`를 **api**로 노출(NavKey 타입이 피처·app 시그니처에 뜬다), `kotlinx.serialization.json`(`ChatOverlaySaver`), `androidx.navigation3.ui`를 **implementation**으로(전환 spec 시그니처의 `Scene` 타입 — `NavDisplay`를 쓰는 app이 이미 직접 선언해 `api`로 올리지 않는다).
- `androidx.lifecycle.viewmodel`·`androidx.lifecycle.viewmodel.compose`는 초기 진입 상태를 Activity 수명에 묶는 내부 구현 의존이다. 공개 API에는 ViewModel 타입을 노출하지 않는다.
- compose-runtime/saveable은 `untangle.android.library.compose` convention이 전이 제공한다(상태 홀더 호스팅용, 별도 카탈로그 별칭 없음).

## 관례
- 키는 인자 없으면 `data object`, 있으면 `data class`. 인자는 원시/직렬화 가능 타입만.

## 관련 모듈
- `:app` — 이 키를 NavEntry/오버레이로 조립하는 유일한 곳. 유일하게 `build.gradle.kts`에 직접 선언한다.
- 모든 `:feature:*` — 키를 방출·소비. 의존은 `untangle.android.feature` convention plugin이 자동으로 건다(피처 `build.gradle.kts`에 선언이 없는 이유).
