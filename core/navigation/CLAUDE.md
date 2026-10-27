# :core:navigation — Nav3 백스택 상태·Navigator

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.
> 런타임 네비 모델·불변식 정본: `.claude/skills/navigation-conventions`.

## 역할
- 백스택 **상태와 조작**이 여기 산다(`NavigationState`/`Navigator`). app은 상태를 소비만 하고 조작은 `Navigator` 메서드로만 한다.
- **NavKey는 여기 없다.** 각 키는 그 화면을 가진 feature의 `api` 모듈이 정의하고(`feature/<x>/CLAUDE.md`), 이 모듈은 키 타입(`NavKey`)과 요청 인터페이스만 안다. 이동 함수(`Navigator.navigateTo…`)는 그 키를 가진 api가 자기 키로 가는 것만 키 옆에 선언한다. **`Navigator`는 feature impl의 entry 함수까지만 내려간다** — 화면·ViewModel은 의도 콜백만 내고, entry가 목적지 api의 키로 이동하며, app은 entry 함수를 모아 조립한다. 계약 §1.1의 `impl ↛ 다른 impl`의 강제 지점이다.

## 여기 두는 것
| 파일 | 내용 |
| --- | --- |
| `request/NavRequest.kt` | 요청 타입의 인터페이스 `NavRequest`, 요청을 싣는 키의 인터페이스 `RequestKey`, `newRequestId()`. 구현은 목적지 feature의 api가 갖는다(plan api의 `PlanNavKey`·`PlanRequest`, todo api의 `TodoNavKey`·`TodoRequest`). |
| `NavigationState.kt` | 시작 전 스택, 최상위 루트 클래스마다 하나인 탭 스택(`subStacks`), 그리는 최상위 루트를 담은 `topLevelStack`(시작 탭 루트, 그 뒤에 지금 탭 루트, `backToOriginKeys` 탭이면 그 사이에 출발 탭 루트), app이 넘긴 최상위 루트와 `backToOriginKeys`·시작 전 키 집합, `rememberNavigationState(initialKey, topLevelRoots, backToOriginKeys, preStartKeys)`, `NavDisplay`에 넘길 entry를 만드는 `rememberStackEntries(state, entryProvider)`. 한 클래스가 최상위 루트와 시작 전 집합에 함께 있거나 `backToOriginKeys`에 시작 탭·탭 밖 클래스가 있으면 만들 때 실패한다. 저장은 스택마다 `rememberNavBackStack`이 하고, 탭 스택의 저장 키는 루트 클래스 이름으로 가른다(`key()`가 값의 `hashCode`로 저장 키를 만들어 `KClass`는 프로세스마다 달라질 수 있다, 탭 순서가 바뀌어도 다른 탭의 스택을 받지 않는다). |
| `Navigator.kt` | 백스택 조작, 일반 이동 `navigate`, 시작 전 이동 `replaceAll`·`removePreStartRoutes`, 뒤로 가기 `goBack`. |
| `util/ScreenTransitions.kt` | 화면 전환 3종 `pushTransition()`·`popTransition()`·`predictivePopTransition()` — app이 `NavDisplay`의 세 spec 인자에 그대로 꽂는다. 목적지별 오버라이드(`entry(metadata = …)`)는 두지 않는다: 같은 back이 화면마다 다르게 보인다. 세 전환 모두 같은 페이드다 — 위치가 움직이는 전환은 새 화면의 첫 구성이 만든 긴 프레임에서 툭 튀어 보인다. 템포 150ms는 이 파일의 private 값이다(designsystem 토큰이 아니다). |

- **키의 역할은 app이 넘긴 최상위 루트와 클래스 집합으로만 판단한다** — `Navigator`와 `NavigationState`는 키 타입을 import하지 않는다. 최상위 루트와 클래스가 같은 키는 그 탭을 고르고, 시작 전 집합의 키는 `replaceAll`이 시작 전 스택에 놓는다. 그 밖의 키는 값으로 같은 목적지를 찾는다.
- **`backToOriginKeys` 탭(`ChatNavKey`)은 출발한 탭으로 돌아간다** — 그 탭으로 갈 때 `topLevelStack`을 비우지 않고 끝에 루트를 덧붙여, 루트에서 뒤로 가면 들어오기 직전의 탭이 다시 맨 위가 된다(`[할 일, 계획, 채팅]`). 그 탭에서 다른 탭으로 가면 일반 탭처럼 `topLevelStack`을 시작 탭·선택 탭으로 다시 쓴다. 키 인자의 뜻은 `feature/chat/CLAUDE.md`.
- **초기 목적지는 시작 전 화면 또는 최상위 제품 루트다.** `initialKey`의 클래스는 `preStartKeys` 또는 `topLevelRoots`에 있어야 하고 제품 루트는 하나 이상이어야 한다. 새 제품 진입은 시작 전 스택을 비우고 모든 탭 스택을 루트로 채운다. 첫 제품 루트가 시작 탭이며, 다른 루트로 시작하면 `topLevelStack`은 시작 탭·선택 탭 순서다. 요청이 실린 초기 키는 선택 탭 스택에 둔다. 저장 상태가 있으면 모든 스택·`topLevelStack`을 그대로 복원하며, 초기 진입을 다시 판정하는 상태는 소유하지 않는다. 처음 만든 상태인지는 시작 전 스택과 `topLevelStack`이 둘 다 비었는지로 가른다(`startAt`, `NavigationStateTest`). 복원은 Nav3 직렬화에 맡기므로 저장된 키 클래스를 찾지 못했을 때 버리고 다시 시작하는 장치가 없다 — 같은 설치 안의 복원만 받는다고 보고 복원 호환용 키·`@SerialName` 고정을 남기지 않는다.
- **시작 전 화면은 탭 스택 밖에 있다.** 시작 전 키로 새로 진입하거나 `replaceAll`하면 시작 전 스택만 채우고 탭 스택과 `topLevelStack`은 비운다. 시작 전 스택이 비어 있지 않으면 그것만 그린다(`isPreStart`가 제품 화면 판정이다). 같은 프레임에 제품 루트를 다시 넣으면 탭 entry가 빠지지 않아 계정이 바뀐 뒤에도 ViewModel이 남는다. 시작 전 화면을 떠나는 이동이 빈 탭 스택을 루트로 채운다.
- **시작 전 화면이 남아 있는 동안 일반 이동·외부 진입을 호출하지 않는다.** 시작 전 화면을 떠나는 콜백은 `replaceAll` 또는 `removePreStartRoutes`를 사용하고, 화면에서 백스택을 직접 수정하지 않는다.
- **외부 진입 요청은 탭 키의 인자다.** 알림·위젯·채팅이 계획 탭의 상세나 날짜를 여는 요청은 plan api의 `PlanNavKey(request: PlanRequest?)`로, 할 일·계획 탭이 채팅에 쪼개기를 맡기는 요청과 마이크 위젯의 듣기 요청은 chat api의 `ChatNavKey(request: ChatRequest?)`로, 위젯이 할 일 탭이나 그 추가 시트를 여는 요청은 todo api의 `TodoNavKey(request: TodoRequest?)`로 실린다(요청 종류는 각 피처 `CLAUDE.md`). 시작 탭인 할 일 탭도 요청이 실린 키로 오면 그 탭 스택을 그 키 하나로 바꾼다. 요청은 원시 값과 진입마다 `newRequestId()`로 새로 만든 `id`만 갖는다. 키가 요청을 처리한 뒤에도 백스택에 남으므로 요청을 한 번만 처리하는 일은 받는 ViewModel이 `id`로 한다(`feature:plan:impl`·`feature:chat:impl`·`feature:todo:impl`). `Navigator`는 요청의 종류를 모르고 `RequestKey.request`가 있는지만 읽는다.
- 외부 진입도 `navigate(key)`를 쓴다. 요청이 실린 탭 키라 목적지 탭의 스택만 그 키 하나로 바뀌고 다른 탭의 스택은 유지한다. 요청이 실린 탭 키는 목적지 피처(`PlanEntryLinks`·`TodoEntryLinks`)가 링크를 해석해 만들고, app이 이동을 호출한다(`app/CLAUDE.md`).
- **탭마다 스택이 있고, `topLevelStack`의 루트 순서대로 탭 스택을 이어 그린다**(시작 탭 스택 뒤에 지금 탭 스택). `topLevelStack`에는 `topLevelRoots`의 루트만 넣고 요청은 그 탭 스택에만 둔다. 탭 스택은 요청이 실린 키로도 찾을 수 있게 클래스로 찾는다. 시작 탭이 아닌 탭 루트에서 back하면 `topLevelStack`의 마지막 루트를 빼 그 앞의 탭(보통 시작 탭, `backToOriginKeys` 탭이면 출발 탭)으로 돌아간다. `rememberStackEntries`는 그리지 않는 스택까지 모든 스택을 스택마다 따로 꾸민다 — 그리는 스택만 꾸미면 다른 탭의 entry가 빠진 것으로 보여 ViewModel과 저장 상태가 사라진다. 각 탭 스택의 바닥은 그 최상위 루트다. 탭 키는 클래스로 탭을 찾아 지금 탭만 바꾸고, **요청 없는 탭 키(`request == null`, 하단 바 이동)는 그 탭의 스택을 건드리지 않는다** — 새 키로 갈아 끼우면 아직 처리하지 않은 요청이 사라진다. 요청이 있는 탭 키는 그 탭의 스택을 그 키 하나로 바꾼다. 탭이 아닌 키는 지금 탭 스택에 쌓고 다른 탭 스택에 있던 같은 키는 뺀다 — 이어 그린 목록에 같은 contentKey가 둘이면 Navigation 3가 앱을 죽인다. 탭 entry(`todoEntry`·`chatEntry`·`planEntry`)는 contentKey를 클래스 이름으로 고정한다: 키 값을 따르면 요청이 바뀔 때마다 화면 상태와 ViewModel이 새로 만들어진다.
- 가시성: `Navigator`·`NavigationState`·`rememberNavigationState`·`rememberStackEntries`는 **public**(app 소비). 밖에는 그려지는 키를 이은 `backStack`·`isPreStart`만 읽기 전용으로 내놓아, core:navigation 밖에서 백스택을 바꾸는 코드는 컴파일되지 않는다. 탭 스택·`topLevelStack`·최상위 루트·키 역할 집합도 `internal`.

## 여기 두지 않는 것
- NavEntry 등록·`NavDisplay` 조립 → `app`(전환 spec과 꾸민 entry는 여기서 받아 꽂을 뿐이다). 화면 Composable·ViewModel → 각 피처 `presentation/`.
- 라우팅 인자에 얽힌 도메인 로직 → 그 피처.

## 의존성
- **내부 의존은 없다** — 다른 `:core:*`·`:feature:*`·`:app` 모두 금지다. 키가 싣는 도메인 타입이 필요한 모듈(예: `Source`를 쓰는 plan api)이 그 core를 직접 의존한다.
- 외부: `androidx.navigation3.runtime`를 **api**로 노출(NavKey 타입이 피처·app 시그니처에 뜬다), `androidx.navigation3.ui`를 **implementation**으로(전환 spec 시그니처의 `Scene` 타입 — `NavDisplay`를 쓰는 app이 이미 직접 선언해 `api`로 올리지 않는다), `androidx.lifecycle.viewmodel.navigation3`을 **implementation**으로(`rememberStackEntries`의 ViewModelStore 데코레이터 — 없으면 entry 안의 `hiltViewModel()`이 Activity 범위로 풀린다).
- compose-runtime/saveable은 `untangle.android.library.compose` convention이 전이 제공한다(상태 홀더 호스팅용, 별도 카탈로그 별칭 없음).

## 관례
- feature api의 키 이름은 `<화면>NavKey`다 — impl의 진입점 컴포저블 `<화면>Route`와 겹치지 않게 한다. 인자 없으면 `data object`, 있으면 `data class`. 인자는 원시/직렬화 가능 타입만.
- 화면 이동을 뜻하는 Intent·SideEffect·콜백은 entry의 이동 함수(`navigateTo<목적지>`)와 같은 동사로 `NavigateTo<목적지>`·`onNavigateTo<목적지>`라 짓는다. `Open…`은 화면 안의 시트·메뉴를 여는 이름에만 쓴다.

## 관련 모듈
- `:app` — feature api의 키를 NavEntry로 조립하고 키 역할 집합을 넘기는 유일한 곳. 직접 선언한다.
- `:feature:<x>:api` — 이 모듈을 `api`로 노출한다(`untangle.android.feature.api` convention plugin). 그래서 키·`Navigator`를 쓰는 모듈은 이 모듈을 따로 선언하지 않는다.
- `:feature:<x>:impl` — `untangle.android.feature` convention plugin이 `implementation`으로 건다.
