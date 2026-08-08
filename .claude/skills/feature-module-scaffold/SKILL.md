---
name: feature-module-scaffold
description: "Untangle의 vertical slice 피처 모듈(chat, todo 등)과 app 조립을 스캐폴딩하는 절차. presentation/data(remote{dto·service·datasource}·di·repository 구현)/domain(model·usecase·repository 인터페이스) 패키지 self-contained 구조[TEA-258], internal 가시성(Route만 public), Nav3 NavEntry 등록, core:common MVI ViewModel, Hilt 주입, app의 NavDisplay 조립을 담는다. 피처 모듈/화면/ViewModel을 만들거나 네비게이션을 배선할 때 사용."
---

# Feature Module Scaffold — Vertical Slice 피처 구조 절차

`feature-engineer`가 따르는 절차. 시작 전 `module-dependency-contract` 스킬 + contracts 3종을 Read한다.

## 확정 범위 (중요)
**확정된 것은 모듈 구조·의존성 규칙·기술 스택뿐.** 각 피처의 *동작*은 미확정이다. 이 절차의 목표는 **구조와 배선을 세우는 것**: Route 진입점, `presentation/`·`data/{remote/{dto,service,datasource},di,repository}`·`domain/{model,usecase,repository}` 패키지(§4), MVI 골격, Nav3 entry, Hilt 연결. 화면 본문과 도메인 로직은 컴파일 가능한 **placeholder**(빈 Composable + 빈 MVI)로 둔다. 제품 스펙 확정 시 채운다.

## Vertical Slice 불변 규칙
- 피처 내부는 **패키지**로 self-contained: `presentation/`·`data/{remote/{dto,service,datasource},di,repository}`·`domain/{model,usecase,repository}` (§4, [TEA-258]). `data/`가 데이터 레이어를 묶고 `di/`는 `data/`의 직계 자식(`remote/`·`repository/`의 형제), `domain/`은 `data/`·`presentation/`의 형제. (모듈로 쪼개지 않음). 주의: 피처 내부 `presentation/`은 화면계층 패키지이고, 공유 UI 모듈 `core:ui`와는 별개다.
- **진입점 Route만 `public`. 나머지(Screen·ViewModel·UseCase·Repository·RemoteDataSource·service·DTO)는 전부 `internal`.**
- **피처는 다른 피처를 import하지 않는다.** 이동은 `core:navigation` NavKey를 backStack에 add.
- 영속화·원격 접근: **Repository 인터페이스는 피처 `domain/repository/`, 구현체는 피처 `data/repository/`**. 구현체를 domain 인터페이스에 바인딩하는 `@Binds` `RepositoryModule`은 **`data/di/` 패키지**(`ServiceModule`과 함께, core 모듈들과 일관; `di/`는 `remote/`·`repository/`의 형제). 구현체가 하위 datasource(local=`core:database` DAO(주입) / remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 service `data/remote/service`(`@GET ...: Response<Dto>`) 호출 + `checkResponse` 언랩) / prefs=`core:datastore` DataStore)를 **조합**하고 runCatching으로 예외→도메인 에러를 번역한다(단일 지점). domain UseCase(`domain/usecase`)는 domain Repository 인터페이스에만 의존(구현을 모름). 공유 core Repository 계층 없음(계약 §1·§4·§4-B·§4-D). [TEA-258]
  - **타입명은 `<FeatureUpper>Service` — `*Api` 금지**(#245). Hilt 제공자 이름도 대상과 일치(`providesXxxService`).

## 피처 모듈 구조
```
feature/{name}/
├── build.gradle.kts          # plugins { id("untangle.android.feature") }; namespace = "com.untangle.feature.{name}"
└── src/main/kotlin/com/untangle/feature/{name}/
    ├── {Name}Route.kt        # public 진입점(루트 패키지 유지 = SSOT). entry 헬퍼 + ViewModel 연결
    ├── presentation/         internal: Screen·ViewModel·Contract (+ component/) (MVI, 불변 §4-A·§4-C)
    │   ├── {Name}Screen.kt     internal @Composable (state, onIntent 받음) — 화면 조립. 화면 전용(비공유) 컴포저블은 작으면 이 파일 안, 파일이 커지면 아래 component/로 분리 [TEA-246 · #75]
    │   ├── {Name}ViewModel.kt  internal: BaseViewModel<{Name}Contract.State, .Intent, .SideEffect> 상속, @HiltViewModel
    │   ├── {Name}Contract.kt   internal interface {Name}Contract — nested State(data class : BaseContract.State)·Intent(sealed : BaseContract.Intent)·SideEffect(sealed : BaseContract.SideEffect). 개별 State/Intent/SideEffect 파일 없음 [TEA-246]
    │   └── component/          internal: 화면 전용 컴포저블 논리 그룹 sibling 파일(예: {Name}Card.kt·{Name}Sheets.kt) — 전부 internal, domain 타입 참조 OK·Entity/DTO 누설 금지. 별도 모듈 아님(계약 §4-C, #75)
    ├── data/                 internal: 데이터 레이어 — remote(원격 seam) + di(Hilt @Module) + repository(구현)
    │   ├── remote/
    │   │   ├── dto/          internal: @Serializable DTO + DTO→Entity 매퍼
    │   │   ├── service/      internal: 피처 소유 Retrofit service (@GET…: Response<Dto>)
    │   │   └── datasource/   internal: RemoteDataSource — service 호출 + checkResponse 언랩만 담당하는 얇은 seam. data/repository/에 DTO 반환
    │   ├── di/               internal: Hilt @Module — ServiceModule(@Provides 공유 Retrofit→피처 service) + RepositoryModule(@Binds repository 구현→domain 인터페이스). di/는 remote/·repository/의 형제(data/ 직계 자식) [TEA-258·TEA-246 계승]
    │   └── repository/       internal: Repository 구현체(offline-first; local DAO + remote RemoteDataSource 조합, Entity/DTO↔domain ACL, checkResponse 언랩 결과 소비 + runCatching 예외→도메인 에러 번역 단일 지점). @Module은 여기 두지 않음
    └── domain/               internal: data/·presentation/의 형제
        ├── model/            internal: 도메인 값 타입 + 피처 에러 타입 (Todo·Priority·SyncError·{Name}ErrorType 등)
        ├── usecase/          internal: 피처 전용 UseCase (domain/repository 인터페이스에만 의존; 지금은 비움)
        └── repository/       internal: Repository 인터페이스 (도메인 계약)
    # local datasource = core:database DAO — 피처 패키지 아님(core 소유). data/repository/ 구현에 주입된다
```
`untangle.android.feature` convention이 core:ui/designsystem/common/navigation/analytics + hilt + nav3 + lifecycle-viewmodel-compose를 자동 주입하므로 build.gradle.kts는 얇다(공유 도메인 모델 모듈 없음 — 도메인은 이 피처 `domain/model` 소유, #23). 데이터가 필요하면 `core:database`/`core:datastore`/`core:network`를 명시 추가한다(placeholder 단계엔 미선언). **feature:chat 예외:** 백엔드가 아직 없어 `domain/`·`data/repository/` 관례만 적용하고 `data/remote/`는 연기한다(계약 §4).

### 피처가 원격을 하는 법 (#25·TEA-250)
- `core:network`는 **전송 요소만** 제공한다: 구성된 `Retrofit`(baseUrl + OkHttp 인터셉터[Header/Auth] + kotlinx `Converter`) + 공개 `checkResponse` 언랩 헬퍼(비2xx→`HttpResponseException` throw) + 공개 `error/` 타입(`HttpResponseException`·`HttpResponseStatus`·`isCommonErrorHandling`) + `TokenProvider` seam. **CallAdapter·결과 래퍼(`ApiResult`)·공유 `UntangleNetworkDataSource`·공통 성공 래퍼(`NetworkResponse`)·공유 DTO(`NetworkItem`)는 없다.**
- 피처는 `implementation(projects.core.network)`를 추가하고 → **주입받은 `Retrofit`(`data/di`의 `ServiceModule`)으로 `data/remote/service`에 own service interface를 정의**한다: `@GET("...") suspend fun getX(): Response<XDto>`. `XDto`도 `data/remote/dto` 소유(`@Serializable`).
- 성공 본문은 **피처 자신의 DTO**(공통 envelope 없음, `.data` 언랩 없음) — `data/remote/datasource`의 **RemoteDataSource**가 `checkResponse(service.getX())`로 언랩해 DTO를 `data/repository/`에 돌려준다. 실패는 예외로 전파: 비2xx=`HttpResponseException`, 오프라인=`IOException`(표준 전파, core:network가 매핑하지 않음), 기타=해당 예외 — `data/repository/` 구현의 `runCatching` 한 곳에서 domain 에러로 번역(상세 절차는 `api-dto-code-gen` §7). Repository가 DTO를 domain 타입으로 매핑(ACL) → Room(SSOT)에 커밋. Retrofit/DTO/전송 예외는 `data/remote/`·`data/repository/` 밖(presentation/domain)으로 누설 금지.
- 교차/공통 sync는 향후 `:sync` 모듈(app → :sync → core:network + core:database)이 소유하고 Room을 갱신하며, 피처는 Room `Flow`만 관찰한다(후속 PR·미구축).

## MVI ViewModel 골격 (placeholder)
```kotlin
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    // private val todoRepository: TodoRepository,   // domain Repository 인터페이스 — 스펙 확정 시 주입
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.SideEffect>(TodoContract.State()) {
    override fun handleIntent(intent: TodoContract.Intent) { /* TODO: 제품 스펙 확정 시 */ }
}

// TodoContract.kt — State/Intent/SideEffect를 단일 interface로 통합 (파일 1개, 개별 파일 없음)
// core:common 의 com.untangle.core.common.base.BaseContract.{State,Intent,SideEffect} 를 nested 타입이 구현
internal interface TodoContract {
    data class State(val loading: Boolean = false) : BaseContract.State
    sealed interface Intent : BaseContract.Intent
    sealed interface SideEffect : BaseContract.SideEffect      // 예: data class Navigate(val key: NavKey) : SideEffect
}
```
- 일회성 효과(네비게이션 요청 등)는 `BaseContract.SideEffect`로 방출 → Screen에서 수집.
- 상태는 `uiState: StateFlow`를 `collectAsStateWithLifecycle()`로 구독.

## Nav3 진입점 (Route) 패턴
> **런타임 네비게이션 규칙(백스택/오버레이/딥링크)의 정본은 `navigation-conventions` 스킬**이다. 여기는 스캐폴딩(Route 파일·entry 헬퍼·배선) 절차만 다룬다 — Navigator/NavigationState 수정, 오버레이 동작, 백스택 정책, 딥링크 도입은 그 스킬을 먼저 Read하라.

각 피처는 자신의 `NavEntry`를 제공하고, app이 모은다:
```kotlin
// TodoRoute.kt (public). Nav3 1.1.3: 수신 타입은 EntryProviderScope<NavKey>
// (EntryProviderBuilder 아님). entry<T>는 EntryProviderScope의 inline reified 멤버라 별도 import 불필요.
fun EntryProviderScope<NavKey>.todoEntry(onNavigate: (NavKey) -> Unit) {
    entry<TodoRoute> {
        val vm: TodoViewModel = hiltViewModel()
        val state by vm.uiState.collectAsStateWithLifecycle()
        TodoScreen(state = state, onIntent = vm::handleIntent)
        // 다른 피처로 이동: onNavigate(ChatRoute(...)) — NavKey만 사용
    }
}
```
- 피처는 `core:navigation`의 NavKey(`ChatRoute`, `TodoRoute`)만 안다. 대상 피처를 import하지 않는다.
- NavKey 클래스는 `core:navigation` 소유(중립 지대)이므로 다른 피처의 키를 참조해도 피처 간 의존이 아니다.

## 피처별 (지금은 구조만)
| 모듈 | 진입점 | 비고 |
|---|---|---|
| feature:todo | `TodoRoute` | 동작 미확정 — placeholder 화면. start destination(백스택 홈) |
| feature:chat | `ChatRoute` | 동작 미확정. 원격/AI는 (실 배선 시) 피처 `data/remote/`가 `core:network` 제공 `Retrofit`로 만든 자기 service로 접근(#25, core:data 경유 아님) — **현재는 백엔드 없어 `data/remote/` 연기, `domain/`·`data/repository/` 관례만**(§4). app이 오버레이 시트로 렌더 |

> **[TEA-245] feature:inbox 제거됨.** 현재 피처는 chat·todo 2개다.

> 화면 본문·도메인 로직·Repository 호출은 제품 스펙이 확정되면 채운다. 지금은 빈 골격이 컴파일되고 네비게이션으로 서로 오갈 수 있으면 충분하다.

## app 조립 (모든 피처 후)
- `untangle.android.application.compose` + hilt. `@HiltAndroidApp Application`, `MainActivity`(`@AndroidEntryPoint`).
- Nav3 `NavDisplay`로 백스택(state) 소유 + 모든 피처 entry 통합:
  ```kotlin
  val backStack = rememberNavBackStack(TodoRoute)   // start destination
  NavDisplay(backStack = backStack, entryProvider = entryProvider {
      todoEntry(onNavigate = { backStack.add(it) })
  })
  // ChatRoute는 백스택 entry가 아니라 app 소유 ModalBottomSheet(ChatSheet)로 렌더.
  ```
- app은 `feature:chat/todo` + `core:navigation/designsystem/ui/common/analytics`만 의존(§contract; 공유 도메인 모델 모듈 없음 #23).

## 마치고
- NavKey 정의/소비 현황과 entryProvider 조립을 `_workspace/contracts/feature-nav.md`에 기록.
- 피처/app 빌드 확인(가능 시). DI 그래프 누락(core 바인딩 부재)이면 해당 core 엔지니어에게 요청.

## 함정
- 우회 캐스팅으로 계약 불일치를 덮지 말 것. Repository 시그니처가 다르면 `core-data-engineer`에게 정정 요청.
- internal을 빠뜨려 구현이 새지 않도록 — Route 외 전부 internal 확인.
- 피처에서 `import com.untangle.feature.other...`가 보이면 즉시 위반.
- 미확정 동작을 임의로 채워 넣지 말 것 — placeholder로 두고 제품 결정을 기다린다.
