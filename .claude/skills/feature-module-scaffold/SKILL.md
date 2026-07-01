---
name: feature-module-scaffold
description: "Untangle의 vertical slice 피처 모듈(inbox, chat, todo 등)과 app 조립을 스캐폴딩하는 절차. ui/domain/data 패키지 self-contained 구조, internal 가시성(Route만 public), Nav3 NavEntry 등록, core:common MVI ViewModel, Hilt 주입, app의 NavDisplay 조립을 담는다. 피처 모듈/화면/ViewModel을 만들거나 네비게이션을 배선할 때 사용."
---

# Feature Module Scaffold — Vertical Slice 피처 구조 절차

`feature-engineer`가 따르는 절차. 시작 전 `module-dependency-contract` 스킬 + contracts 3종을 Read한다.

## 확정 범위 (중요)
**확정된 것은 모듈 구조·의존성 규칙·기술 스택뿐.** 각 피처의 *동작*은 미확정이다. 이 절차의 목표는 **구조와 배선을 세우는 것**: Route 진입점, `ui/domain/data` 패키지, MVI 골격, Nav3 entry, Hilt 연결. 화면 본문과 도메인 로직은 컴파일 가능한 **placeholder**(빈 Composable + 빈 MVI)로 둔다. 제품 스펙 확정 시 채운다.

## Vertical Slice 불변 규칙
- 피처 내부는 **패키지**로 self-contained: `presentation/`·`domain/`·`data/`. (모듈로 쪼개지 않음). 주의: 피처 내부 `presentation/`은 화면계층 패키지이고, 공유 UI 모듈 `core:ui`와는 별개다.
- **진입점 Route만 `public`. 나머지(Screen·ViewModel·UseCase·Repository)는 전부 `internal`.**
- **피처는 다른 피처를 import하지 않는다.** 이동은 `core:navigation` NavKey를 backStack에 add.
- 영속화·원격 접근은 `core:data` Repository로만. `core:database`/`core:datastore`/`core:network` 직접 의존 금지. (AI/네트워크도 core:data 뒤에 있음 — 피처는 자기 `data/`에서 core:data만 호출)

## 피처 모듈 구조
```
feature/{name}/
├── build.gradle.kts          # plugins { id("untangle.android.feature") }; namespace = "com.untangle.feature.{name}"
└── src/main/kotlin/com/untangle/feature/{name}/
    ├── {Name}Route.kt        # public 진입점(루트 패키지 유지 = SSOT). entry 헬퍼 + ViewModel 연결
    ├── presentation/
    │   ├── {Name}Screen.kt     internal @Composable (state, onIntent 받음) — placeholder 본문
    │   ├── {Name}ViewModel.kt  internal: BaseViewModel 상속, @HiltViewModel
    │   ├── {Name}State.kt      internal: BaseContract.State 구현
    │   ├── {Name}Intent.kt     internal: BaseContract.Intent 구현 (샘플 인텐트)
    │   └── {Name}SideEffect.kt internal: BaseContract.SideEffect 구현 (예: Navigate(NavKey))
    ├── domain/               internal: 피처 전용 UseCase (지금은 비움)
    └── data/                 internal: 피처 전용 오케스트레이션 (필요 시 core:data 호출)
```
`untangle.android.feature` convention이 core:ui/designsystem/common/model/navigation/analytics + hilt + nav3 + lifecycle-viewmodel-compose를 자동 주입하므로 build.gradle.kts는 얇다. `core:data`만 명시 추가(`implementation(projects.core.data)`).

## MVI ViewModel 골격 (placeholder)
```kotlin
@HiltViewModel
internal class InboxViewModel @Inject constructor(
    // private val itemRepository: ItemRepository,   // core:data 공통 API — 스펙 확정 시 주입
) : BaseViewModel<InboxState, InboxIntent, InboxSideEffect>(InboxState()) {
    override fun handleIntent(intent: InboxIntent) { /* TODO: 제품 스펙 확정 시 */ }
}
// core:common 의 com.untangle.core.common.base.BaseContract.{State,Intent,SideEffect} 구현
internal data class InboxState(val loading: Boolean = false) : BaseContract.State
internal sealed interface InboxIntent : BaseContract.Intent
internal sealed interface InboxSideEffect : BaseContract.SideEffect
```
- 일회성 효과(네비게이션 요청 등)는 `BaseContract.SideEffect`로 방출 → Screen에서 수집.
- 상태는 `uiState: StateFlow`를 `collectAsStateWithLifecycle()`로 구독.

## Nav3 진입점 (Route) 패턴
각 피처는 자신의 `NavEntry`를 제공하고, app이 모은다:
```kotlin
// InboxRoute.kt (public). Nav3 1.1.3: 수신 타입은 EntryProviderScope<NavKey>
// (EntryProviderBuilder 아님). entry<T>는 EntryProviderScope의 inline reified 멤버라 별도 import 불필요.
fun EntryProviderScope<NavKey>.inboxEntry(onNavigate: (NavKey) -> Unit) {
    entry<InboxRoute> {
        val vm: InboxViewModel = hiltViewModel()
        val state by vm.uiState.collectAsStateWithLifecycle()
        InboxScreen(state = state, onIntent = vm::handleIntent)
        // 다른 피처로 이동: onNavigate(ChatRoute(...)) — NavKey만 사용
    }
}
```
- 피처는 `core:navigation`의 NavKey(`InboxRoute`, `ChatRoute`, `TodoRoute`)만 안다. 대상 피처를 import하지 않는다.
- NavKey 클래스는 `core:navigation` 소유(중립 지대)이므로 다른 피처의 키를 참조해도 피처 간 의존이 아니다.

## 피처별 (지금은 구조만)
| 모듈 | 진입점 | 비고 |
|---|---|---|
| feature:inbox | `InboxRoute` | 동작 미확정 — placeholder 화면 |
| feature:chat | `ChatRoute` | 동작 미확정. 원격/AI는 core:data 경유(network 직접 의존 금지) |
| feature:todo | `TodoRoute` | 동작 미확정 — placeholder 화면 |

> 화면 본문·도메인 로직·Repository 호출은 제품 스펙이 확정되면 채운다. 지금은 빈 골격이 컴파일되고 네비게이션으로 서로 오갈 수 있으면 충분하다.

## app 조립 (모든 피처 후)
- `untangle.android.application.compose` + hilt. `@HiltAndroidApp Application`, `MainActivity`(`@AndroidEntryPoint`).
- Nav3 `NavDisplay`로 백스택(state) 소유 + 모든 피처 entry 통합:
  ```kotlin
  val backStack = rememberNavBackStack(InboxRoute)
  NavDisplay(backStack = backStack, entryProvider = entryProvider {
      inboxEntry(onNavigate = { backStack.add(it) })
      chatEntry(onNavigate = { backStack.add(it) })
      todoEntry(onNavigate = { backStack.add(it) })
  })
  ```
- app은 `feature:inbox/chat/todo` + `core:navigation/designsystem/ui/common/model/analytics/data`만 의존(§contract).

## 마치고
- NavKey 정의/소비 현황과 entryProvider 조립을 `_workspace/contracts/feature-nav.md`에 기록.
- 피처/app 빌드 확인(가능 시). DI 그래프 누락(core 바인딩 부재)이면 해당 core 엔지니어에게 요청.

## 함정
- 우회 캐스팅으로 계약 불일치를 덮지 말 것. Repository 시그니처가 다르면 `core-data-engineer`에게 정정 요청.
- internal을 빠뜨려 구현이 새지 않도록 — Route 외 전부 internal 확인.
- 피처에서 `import com.untangle.feature.other...`가 보이면 즉시 위반.
- 미확정 동작을 임의로 채워 넣지 말 것 — placeholder로 두고 제품 결정을 기다린다.
