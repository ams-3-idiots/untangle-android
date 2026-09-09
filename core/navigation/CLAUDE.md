# :core:navigation — Nav3 NavKey 정의 (피처 간 중립 지대)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 피처 간 이동의 **중립 계약**인 Nav3 `NavKey` 목적지 키를 정의한다.
- 피처는 서로를 직접 가리키지 않고 이 키만 방출한다(`onNavigate: (NavKey) -> Unit`). **app이 실제 화면을 조립**한다.
- 계약 §1.1의 강제 지점: `feature ↛ feature`는 이 키로만 성립.
- **네비 상태·조작 캡슐화([TEA-241])**: app이 들고 있던 백스택/오버레이 로직(`onNavigate` 람다, `showChat`)을 NIA `Navigator`/`NavigationState` 패턴으로 이 모듈에 이관. app은 상태를 **소비**만 하고, 조작은 `Navigator`의 메서드로만 한다.

## 여기 두는 것
- 직렬화 가능한 top-level 목적지 키. `TopLevelRoutes.kt`:
  - **백스택 목적지 5종**(전부 `data object : NavKey`, app이 `entryProvider`로 push 등록): `TodoRoute`(home/start) · `ArchiveRoute` · `SettingsRoute` · `PrivacyRoute` · `NotificationSettingsRoute`.
  - `ChatRoute(itemId: String? = null, startMode: ChatStartMode? = null)` — 백스택 아님. app 라우터가 가로채 ModalBottomSheet로 오버레이(내용은 feature:chat). `itemId`(쪼개기 컨텍스트 대상 id)와 `startMode`는 배타적이며 둘 다 있으면 `itemId`가 우선.
  - `ChatStartMode`(`enum class { BRAIN_DUMP }`) — 챗의 진입 모드 **지점**만 여기 둔다. **함정 — 모드 enum 자체를 여기 두지 않는다**: 그 값은 feature:chat의 `internal` 소유물이라 이 모듈에 두면 "core는 피처를 모른다" 규칙이 깨진다. 이 모듈은 진입 지점(enum 상수)만 갖고 상수↔동작 매핑은 feature:chat이 `when`으로 받는다 — 그래서 상수를 늘리면 매핑 누락이 컴파일 에러가 된다(피처를 몰라도 되는 유일한 전달 방법).
  - 모두 `@Serializable` + `NavKey` 구현.
- **네비 상태 홀더/조작 API(one-tab 위상)** — NIA `Navigator`/`NavigationState`를 단일 백스택 + Chat 오버레이로 축약(NIA의 top-level/sub 스택 구분 **제거**):
  - `NavigationState.kt` — `backStack: NavBackStack<NavKey>`(start=`TodoRoute`) + 오버레이 상태를 **단일** `chatOverlay: ChatRoute?`(compose state, internal set; `null`=닫힘, non-null=열림+itemId 내장)로 보유해 "닫힘인데 itemId 잔존" illegal state를 표현 불가능하게 함. `isChatVisible: Boolean`은 `chatOverlay != null` **파생 getter**(저장 안 함, 하위호환). + `startKey`/`currentKey`. `pendingTodoId: String?`(getter public·setter internal, `rememberSaveable { mutableStateOf<String?>(null) }` — 홈 밖에서 온 상세 열기 요청을 나르는 단일 nullable 값, #302) — `String`은 기본 autoSaver가 Bundle에 담을 수 있어 `chatOverlay`의 `ChatOverlaySaver`(아래) 같은 커스텀 Saver가 불요, 대비되는 지점이다. `@Composable rememberNavigationState()`(백스택=rememberNavBackStack, 오버레이=rememberSaveable + kotlinx `Saver`로 config change/process death 생존, `remember(backStack)`로 인스턴스 안정화).
  - `Navigator.kt` — plain class(`Navigator(state)`). `navigate(NavKey)`(ChatRoute→오버레이, TodoRoute→루트까지 pop, 이미 스택에 있으면 최상단으로, else push), `goBack()`(오버레이 우선 닫기→size≤1이면 no-op→else pop, **throw 금지**), `dismissChat()`. `requestOpenTodo(id: String)`(`navigate(state.startKey)`로 홈까지 clear-to-root 후 `pendingTodoId = id` — 홈 밖 화면이 떠 있으면 요청이 보이지 않는 곳에 잠들지 않도록 먼저 홈으로 되돌린다)·`consumePendingTodo()`(`pendingTodoId = null`) — 소비처는 `app`(알림 탭에서 `requestOpenTodo` 호출)과 `feature:todo`의 `todoEntry`(`State`로 받아 소비 즉시 `consumePendingTodo` 호출), #302. `@Composable rememberNavigator()`.
  - 가시성: `Navigator`/`NavigationState`/`rememberNavigator`/`rememberNavigationState`는 **public**(app 소비), setter만 internal.

## 여기 두지 않는 것
- **실제 화면 등록/NavEntry/NavDisplay 조립** → `app`. 화면 Composable → 각 피처.
- 피처 내부 세부 라우팅 인자의 도메인 로직 → 그 피처.
- 화면 UI·ViewModel → 피처 `presentation/`.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음** — 내부 core 의존 0(#23, `core:model` 제거). NavKey는 도메인 타입이 아니라 원시 식별자(String/Long id 등)만 실어 나른다. 그 외 core 의존 금지.
- 외부: `androidx.navigation3.runtime`를 **api**로 노출(NavKey 타입을 피처·app이 참조), `kotlinx.serialization.json`.
- **compose-runtime(TEA-241):** `untangle.android.library.compose` convention이 compose-ui를 통해
  `androidx.compose.runtime`(mutableStateOf/SnapshotStateList/remember) + `androidx.compose.runtime.saveable`
  (rememberSaveable/Saver)를 전이 제공 → Navigator/NavigationState 상태 홀더 호스팅용. 추가 카탈로그 별칭 없음.
- 금지: `:core:common`/`:core:ui`/`:core:designsystem`/data 계층, 모든 `:feature:*`·`:app`(core는 상위를 모른다).

## 관례
- 플러그인: `untangle.android.library.compose` + `kotlin.serialization` (namespace `com.untangle.core.navigation`).
  (compose는 base `untangle.android.library`를 내부 적용 — core:ui와 동일 패턴, TEA-241부터 compose 도입.)
- 키는 `data object`(인자 없음)/`data class`(인자 有). 인자는 원시/직렬화 가능 타입만.
- 새 목적지 추가 시 피처·app 배선을 feature-engineer와 조율.

## 관련 모듈
- `:app` — 이 키를 실제 NavEntry/오버레이로 조립하는 유일한 곳.
- `:feature:todo`·`:feature:settings`·`:feature:chat` — 이 키를 방출·소비(서로 직접 참조 금지).
