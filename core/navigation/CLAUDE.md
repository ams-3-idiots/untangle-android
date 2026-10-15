# :core:navigation — Nav3 NavKey 정의 (피처 간 중립 지대)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.
> 런타임 네비 모델·불변식 정본: `.claude/skills/navigation-conventions`.

## 역할
- 피처 간 이동의 **중립 계약**인 Nav3 `NavKey` 목적지 키를 정의한다. 피처는 서로를 가리키지 않고 이 키만 방출하고(`onNavigate: (NavKey) -> Unit`), **app이 실제 화면을 조립**한다 — 계약 §1.1 `feature ↛ feature`의 강제 지점.
- 백스택/오버레이 **상태와 조작**도 여기 산다(`NavigationState`/`Navigator`). app은 상태를 소비만 하고 조작은 `Navigator` 메서드로만 한다.

## 여기 두는 것
| 파일 | 내용 |
| --- | --- |
| `key/NavKeys.kt` | 시작 전 목적지(`SplashRoute`·`LoginRoute`), 제품 백스택 목적지(`TodoRoute` · `PlanRoute` · `SettingsRoute` · `PrivacyRoute` · `NotificationSettingsRoute` · `TimerRoute` · `NoticeRoute`)와 오버레이 키 `ChatRoute`, 하단 바 탭 키의 상위 타입 `sealed interface TopLevelRoute : RequestKey`(`TodoRoute`·`PlanRoute`가 구현, 외부 진입 요청을 `request`로 싣는다). 키는 전부 `@Serializable` + `NavKey`. |
| `request/NavRequest.kt` | 요청 타입 `NavRequest`·`PlanRequest`, 요청을 싣는 키의 인터페이스 `RequestKey`, `newRequestId()`. `NavRequest`와 `RequestKey`는 다른 모듈의 요청 타입·키가 구현하도록 열어 둔다. 키가 아니라 키의 인자라 `key/`와 패키지를 나눈다. |
| `NavigationState.kt` | 시작 전 스택, 최상위 루트 클래스마다 하나인 탭 스택(`subStacks`), 그리는 최상위 루트를 담은 `topLevelStack`(시작 탭 루트, 또는 그 뒤에 지금 탭 루트), 오버레이 하나(`overlay: NavKey?`)와 app이 넘긴 최상위 루트·키 역할 집합(오버레이·시작 전), `rememberNavigationState(initialKey, topLevelRoots, overlayKeys, preStartKeys)`, `NavDisplay`에 넘길 entry를 만드는 `rememberStackEntries(state, entryProvider)`. 한 클래스가 두 역할에 있으면 만들 때 실패한다. |
| `Navigator.kt` | 백스택·오버레이 조작, 일반 이동 `navigate`, 시작 전 이동 `replaceAll`·`removePreStartRoutes`, 오버레이 닫기 `dismissOverlay`. |
| `util/ScreenTransitions.kt` | 화면 전환 3종 `pushTransition()`·`popTransition()`·`predictivePopTransition()` — app이 `NavDisplay`의 세 spec 인자에 그대로 꽂는다. 목적지별 오버라이드(`entry(metadata = …)`)는 두지 않는다: 같은 back이 화면마다 다르게 보인다. 템포 250ms는 이 파일의 private 값이다(designsystem 토큰이 아니다). |

- **키의 역할은 app이 넘긴 최상위 루트와 클래스 집합으로만 판단한다** — `Navigator`와 `NavigationState`는 키 타입을 import하지 않는다. 오버레이 집합의 키는 스택 대신 `overlay`에 열리고, 최상위 루트와 클래스가 같은 키는 그 탭을 고르고, 시작 전 집합의 키는 `replaceAll`이 시작 전 스택에 놓는다. 그 밖의 키는 값으로 같은 목적지를 찾는다.
- **`ChatRoute`는 백스택 목적지가 아니다** — app이 오버레이 집합으로 넘기고, 열리면 app이 ModalBottomSheet로 그린다. `itemId`는 쪼개기 대상이고 `splitIntro`는 쪼갤 대상 없이 설명용 할 일의 쪼개기 인사로 여는 플래그다(`itemId`와 함께 쓰지 않는다). `source`는 진입 경로 계측 값이며 챗 동작을 결정하지 않는다. 저장된 구버전 키에 경로가 없으면 `unknown`, `splitIntro`가 없으면 `false`로 복원한다.
- **시작 전 화면은 탭 스택 밖에 있다.** 초기 목적지 `SplashRoute`는 시작 전 스택에 놓이고, 시작 전 스택이 비어 있지 않으면 그것만 그린다(`isPreStart`가 제품 화면 판정이다). 그동안 탭 스택은 비어 있다 — 시작 전 키로 `replaceAll`하면 탭 스택을 비우고(같은 프레임에 루트를 다시 넣으면 탭 entry가 빠지지 않아 계정이 바뀐 뒤에도 ViewModel이 남는다), 시작 전 화면을 떠나는 이동이 빈 탭 스택을 루트로 채운다. 저장 상태가 있으면 모든 스택·지금 탭·Chat을 그대로 복원하며, 초기 진입을 다시 판정하는 상태는 소유하지 않는다.
- **시작 전 화면이 남아 있는 동안 일반 이동·외부 진입을 호출하지 않는다.** 시작 전 화면을 떠나는 콜백은 `replaceAll` 또는 `removePreStartRoutes`를 사용하고, 화면에서 백스택을 직접 수정하지 않는다.
- **외부 진입 요청은 탭 키의 인자다.** 알림·위젯·채팅이 계획 탭의 상세나 날짜를 여는 요청은 `PlanRoute(request: PlanRequest?)`로 실린다 — `PlanRequest.ShowToday`(오늘 보기)·`AddToday`(오늘 + 시작 시각 없는 추가 시트)·`OpenTask(taskId, isSample)`·`ShowDay(date)`(그 날짜 보기, `source`가 언제나 null이라 생성자에 없다). `TodoRoute`는 인자가 없고 `request`가 항상 null이다. 요청은 원시 값과 진입마다 `newRequestId()`로 새로 만든 `id`, 진입 값 `source: Source?`(`core:deeplink`의 `Source` — `Widget(remainingCount)`·`Reminder(reservationId)`)만 갖는다 — `source`가 있으면 `feature:plan`이 처리한 뒤 진입 이벤트를 기록하고, `source`·`isSample`의 기본값은 이 필드가 없던 빌드가 저장한 백스택을 복원하게 한다. 키가 요청을 처리한 뒤에도 백스택에 남으므로 요청을 한 번만 처리하는 일은 받는 ViewModel이 `id`로 한다(`feature:plan`). `Navigator`는 요청의 종류를 모르고 `RequestKey.request`가 있는지만 읽는다.
- 외부 진입도 `navigate(key)`를 쓴다. 요청이 실린 탭 키라 목적지 탭의 스택만 그 키 하나로 바뀌고 다른 탭의 스택은 유지하며, Chat 오버레이 닫기도 일반 이동 규칙을 따른다. 요청이 실린 탭 키는 목적지 피처(`feature:plan`의 `PlanEntryLinks`)가 링크를 해석해 만들고, app이 이동을 호출한다(`app/CLAUDE.md`).
- **탭마다 스택이 있고, `topLevelStack`의 루트 순서대로 탭 스택을 이어 그린다**(시작 탭 스택 뒤에 지금 탭 스택). `topLevelStack`에는 `topLevelRoots`의 루트만 넣고 요청은 그 탭 스택에만 둔다. 탭 스택은 요청이 실린 키로도 찾을 수 있게 클래스로 찾는다. 시작 탭이 아닌 탭 루트에서 back하면 `topLevelStack`의 마지막 루트를 빼 시작 탭으로 돌아간다. `rememberStackEntries`는 그리지 않는 스택까지 모든 스택을 스택마다 따로 꾸민다 — 그리는 스택만 꾸미면 다른 탭의 entry가 빠진 것으로 보여 ViewModel과 저장 상태가 사라진다. 각 탭 스택의 바닥은 그 최상위 루트다. `navigate`는 오버레이 키가 아니면 열린 오버레이를 먼저 닫는다(오버레이가 아닌 화면은 언제나 오버레이 없이 보인다). 탭 키는 클래스로 탭을 찾아 지금 탭만 바꾸고, **요청 없는 탭 키(`request == null`, 하단 바 이동)는 그 탭의 스택을 건드리지 않는다** — 새 키로 갈아 끼우면 아직 처리하지 않은 요청이 사라진다. 요청이 있는 탭 키는 그 탭의 스택을 그 키 하나로 바꾼다. 탭이 아닌 키는 지금 탭 스택에 쌓고 다른 탭 스택에 있던 같은 키는 뺀다 — 이어 그린 목록에 같은 contentKey가 둘이면 Navigation 3가 앱을 죽인다. 탭 entry(`todoEntry`·`planEntry`)는 contentKey를 클래스 이름으로 고정한다: 키 값을 따르면 요청이 바뀔 때마다 화면 상태와 ViewModel이 새로 만들어진다.
- 가시성: `Navigator`·`NavigationState`·`rememberNavigationState`·`rememberStackEntries`는 **public**(app 소비). 밖에는 그려지는 키를 이은 `backStack`·`isPreStart`와 `overlay`(setter `internal`)만 읽기 전용으로 내놓아, core:navigation 밖에서 백스택을 바꾸는 코드는 컴파일되지 않는다. 탭 스택·`topLevelStack`·최상위 루트·키 역할 집합도 `internal`.

## 여기 두지 않는 것
- NavEntry 등록·`NavDisplay` 조립 → `app`(전환 spec과 꾸민 entry는 여기서 받아 꽂을 뿐이다). 화면 Composable·ViewModel → 각 피처 `presentation/`.
- 라우팅 인자에 얽힌 도메인 로직 → 그 피처.

## 의존성
- **내부 의존은 `:core:deeplink` 하나다**(`implementation`) — `PlanRequest.source`의 타입 `Source`가 거기 있다. `Source`를 다루는 모듈(`feature:plan`·`app`)은 `core:deeplink`를 이미 선언했고, `ShowDay`만 만드는 `feature:chat`은 `Source`가 생성자에 없어 선언 없이 컴파일되므로 `api`로 올리지 않는다. NavKey는 도메인 타입을 싣지 않고 원시/직렬화 가능 값(String id 등)만 나른다 — `:core:common`·`:core:ui`·`:core:designsystem`·data 계층 모두 금지(당연히 `:feature:*`·`:app`도).
- 외부: `androidx.navigation3.runtime`를 **api**로 노출(NavKey 타입이 피처·app 시그니처에 뜬다), `kotlinx.serialization.json`(`OverlaySaver` — 오버레이 키를 백스택과 같은 `NavKeySerializer` 형식으로 저장), `androidx.navigation3.ui`를 **implementation**으로(전환 spec 시그니처의 `Scene` 타입 — `NavDisplay`를 쓰는 app이 이미 직접 선언해 `api`로 올리지 않는다), `androidx.lifecycle.viewmodel.navigation3`을 **implementation**으로(`rememberStackEntries`의 ViewModelStore 데코레이터 — 없으면 entry 안의 `hiltViewModel()`이 Activity 범위로 풀린다).
- compose-runtime/saveable은 `untangle.android.library.compose` convention이 전이 제공한다(상태 홀더 호스팅용, 별도 카탈로그 별칭 없음).

## 관례
- 키는 인자 없으면 `data object`, 있으면 `data class`. 인자는 원시/직렬화 가능 타입만.

## 관련 모듈
- `:app` — 이 키를 NavEntry/오버레이로 조립하고 키 역할 집합을 넘기는 유일한 곳. 유일하게 `build.gradle.kts`에 직접 선언한다.
- 모든 `:feature:*` — 키를 방출·소비. 의존은 `untangle.android.feature` convention plugin이 자동으로 건다(피처 `build.gradle.kts`에 선언이 없는 이유).
