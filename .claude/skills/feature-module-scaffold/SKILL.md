---
name: feature-module-scaffold
description: "Untangle의 vertical slice 피처 모듈과 app 조립을 스캐폴딩하는 절차. presentation/data(remote{dto·service·datasource}·di·repository 구현)/domain(model·usecase·repository 인터페이스) 패키지 self-contained 구조, internal 가시성(Route·entry 함수만 public), Nav3 NavEntry 등록, core:common MVI ViewModel, Hilt 주입, app의 NavDisplay 조립을 담는다. 피처 모듈/화면/ViewModel을 만들거나 네비게이션을 배선할 때 사용."
---

# Feature Module Scaffold — Vertical Slice 피처 구조 절차

`implementer`가 따르는 절차. 시작 전 `module-dependency-contract` 스킬을 Read한다. `Feature`·`{Name}`은 새 피처 이름의 자리표시자다. 기존 피처의 같은 자리를 견본으로 본다: `ls feature/*/impl/src/main/kotlin/com/untangle/feature/*`.

## 범위
이 절차는 **구조와 배선을 세운다**: api 모듈(NavKey), impl 모듈의 Route 진입점, `presentation/`·`data/{remote/{dto,service,datasource},di,repository}`·`domain/{model,usecase,repository}` 패키지(§4), MVI 골격, Nav3 entry, Hilt 연결. 피처 목록과 제품 동작 정본은 루트 `CLAUDE.md` 머리말에 있다.

## Vertical Slice 불변 규칙
- 피처 내부는 **패키지**로 self-contained: `presentation/`·`data/{remote/{dto,service,datasource},di,repository}`·`domain/{model,usecase,repository}` (§4). `data/`가 데이터 레이어를 묶고 `di/`는 `data/`의 직계 자식(`remote/`·`repository/`의 형제), `domain/`은 `data/`·`presentation/`의 형제. (impl 안에서 모듈로 더 쪼개지 않음). 화면이 있는 피처는 `:feature:{name}:api`와 `:feature:{name}:impl` 두 모듈이고, 화면이 없는 피처(알림·위젯)는 나누지 않는다. 주의: 피처 내부 `presentation/`은 화면계층 패키지이고, 공유 UI 모듈 `core:ui`와는 별개다.
- 가시성은 `.claude/rules/kotlin/coding-style.md`를 따른다(Route·entry 함수만 `public`, 나머지 전부 `internal`).
- **impl은 다른 feature의 impl을 import하지 않는다.** 이동은 entry가 목적지 api의 `Navigator.navigateTo…()`를 부르는 것뿐이다. 화면 Composable·ViewModel은 NavKey와 `Navigator`를 모른다(`navigation-conventions`).
- 영속화·원격 접근: **Repository 인터페이스는 피처 `domain/repository/`, 구현체는 피처 `data/repository/`**. 구현체를 domain 인터페이스에 바인딩하는 `@Binds` `RepositoryModule`은 **`data/di/` 패키지**(`ServiceModule`과 함께, core 모듈들과 일관). 구현체가 하위 datasource(local=`core:database` DAO(주입) / remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 service `data/remote/service`(`@GET ...: Response<Dto>`) 호출 + `checkResponse` 언랩) / prefs=`core:datastore` DataStore)를 **조합**하고 runCatching으로 예외→도메인 에러를 번역한다(단일 지점). domain UseCase(`domain/usecase`)는 domain Repository 인터페이스에만 의존(구현을 모름). 공유 core Repository 계층 없음(계약 §1·§4·§4-B·§4-D).
  - Service 네이밍은 `.claude/rules/kotlin/coding-style.md`를 따른다. Hilt 제공자 이름도 대상과 일치(`providesXxxService`).
- **`domain/`(model·usecase·repository 인터페이스)은 `core:common`을 의존하지 않는다.** core:common 유틸이 필요한 저장 값 계산(오늘 날짜 키·시각 스탬프 등)은 domain이 아니라 `data/repository/` 구현이 맡고 domain은 결과만 받는다; 화면 입력·표시용 변환(피커 시각 → `Instant`, 저장 `Instant` → 화면 시각)은 presentation 소유(정본·검증 grep: 계약 §1.7).

## 피처 모듈 구조
```
feature/{name}/api/
├── build.gradle.kts          # plugins { id("untangle.android.feature.api") }; namespace = "com.untangle.feature.{name}.api"
└── src/main/kotlin/com/untangle/feature/{name}/api/{Name}NavKey.kt  # public: @Serializable NavKey (+ 키 인자 타입 · 자기 키로 가는 Navigator.navigateTo…)
feature/{name}/impl/
├── build.gradle.kts          # plugins { id("untangle.android.feature") }; namespace = "com.untangle.feature.{name}"; implementation(projects.feature.{name}.api)
└── src/main/kotlin/com/untangle/feature/{name}/
    ├── {Name}Route.kt        # public 진입점(루트 패키지 유지 = SSOT). ViewModel 연결 + SideEffect를 콜백으로
    ├── {Name}Entry.kt        # public entry 함수. Navigator를 받아 Route 콜백을 목적지 api의 이동 함수에 잇는다
    ├── presentation/         internal: Screen·ViewModel·Contract (+ component/) (MVI, 불변 §4-A·§4-C)
    │   ├── {Name}Screen.kt     internal @Composable (state, onIntent 받음) — 화면 조립. 화면 전용(비공유) 컴포저블은 작으면 이 파일 안, 파일이 커지면 아래 component/로 분리
    │   ├── {Name}ViewModel.kt  internal: BaseViewModel<{Name}Contract.State, .Intent, .Event, .SideEffect> 상속, @HiltViewModel
    │   ├── {Name}Contract.kt   internal interface {Name}Contract — nested State·Intent·Event·SideEffect (계약 §4-A)
    │   ├── contract/           하위 UiState·코드 상수가 생기면 {Name}Contract.kt를 여기로 옮긴다 (계약 §4-A)
    │   │   ├── {Name}Contract.kt
    │   │   ├── state/
    │   │   └── constants/
    │   └── component/          internal: 화면 전용 컴포저블 논리 그룹 sibling 파일(예: {Name}Card.kt·{Name}Sheets.kt) — 전부 internal, domain 타입 참조 OK·Entity/DTO 누설 금지. 별도 모듈 아님(계약 §4-C)
    ├── data/                 internal: 데이터 레이어 — remote(원격 seam) + di(Hilt @Module) + repository(구현)
    │   ├── remote/
    │   │   ├── dto/          internal: @Serializable DTO + DTO→Entity 매퍼
    │   │   ├── service/      internal: 피처 소유 Retrofit service (@GET…: Response<Dto>)
    │   │   └── datasource/   internal: RemoteDataSource — service 호출 + checkResponse 언랩만 담당하는 얇은 seam. data/repository/에 DTO 반환
    │   ├── di/               internal: Hilt @Module — ServiceModule(@Provides 공유 Retrofit→피처 service) + RepositoryModule(@Binds repository 구현→domain 인터페이스). di/는 remote/·repository/의 형제(data/ 직계 자식)
    │   └── repository/       internal: Repository 구현체(offline-first; local DAO + remote RemoteDataSource 조합, Entity/DTO↔domain ACL, checkResponse 언랩 결과 소비, 실패는 잡지 않고 던짐 — ViewModel이 runCatchingCancellable로 잡는다). @Module은 여기 두지 않음
    └── domain/               internal: data/·presentation/의 형제
        ├── model/            internal: 도메인 값 타입 + 피처 에러 타입
        ├── usecase/          internal: 피처 전용 UseCase (domain/repository 인터페이스에만 의존·다른 UseCase 주입 금지; 조합·규칙이 있을 때만, 계약 §4-B)
        └── repository/       internal: Repository 인터페이스 (도메인 계약)
    # local datasource = core:database DAO — 피처 패키지 아님(core 소유). data/repository/ 구현에 주입된다
```
`untangle.android.feature`·`untangle.android.feature.api` convention(`build-logic/convention/src/main/kotlin/`의 `AndroidFeatureConventionPlugin.kt`·`AndroidFeatureApiConventionPlugin.kt`)이 주입하는 플러그인·의존은 build.gradle.kts에 다시 선언하지 않으므로 build.gradle.kts는 얇다(공유 도메인 모델 모듈 없음 — 도메인은 이 피처 `domain/model` 소유). 데이터가 필요하면 `core:database`/`core:datastore`/`core:network`를 명시 추가한다(쓰지 않는 datasource 의존은 선언하지 않는다, 계약 §1.6).

### 피처가 원격을 하는 법
- `core:network`는 **전송 요소만** 제공한다(구성된 `Retrofit`·`checkResponse` 언랩 헬퍼·`error/` 타입·auth seam — 목록과 제약은 `core/network/CLAUDE.md`). CallAdapter·결과 래퍼·공유 network datasource·공통 성공 래퍼·공유 DTO는 없고 만들지 않는다.
- 피처는 `implementation(projects.core.network)`를 추가하고 → **주입받은 `Retrofit`(`data/di`의 `ServiceModule`)으로 `data/remote/service`에 own service interface를 정의**한다: `@GET("...") suspend fun getX(): Response<XDto>`. `XDto`도 `data/remote/dto` 소유(`@Serializable`).
- 성공 본문은 **피처 자신의 DTO**(공통 envelope 없음, `.data` 언랩 없음) — `data/remote/datasource`의 **RemoteDataSource**가 `checkResponse(service.getX())`로 언랩해 DTO를 `data/repository/`에 돌려준다. 실패는 예외로 전파: 비2xx=`HttpResponseException`, 오프라인=`IOException`(표준 전파, core:network가 매핑하지 않음), 기타=해당 예외 — `data/repository/` 구현의 `runCatching` 한 곳에서 domain 에러로 번역(상세 절차는 `api-dto-code-gen` §7). Repository가 DTO를 domain 타입으로 매핑(ACL) → Room(SSOT)에 커밋. Retrofit/DTO/전송 예외는 `data/remote/`·`data/repository/` 밖(presentation/domain)으로 누설 금지.
- 교차/공통 sync는 최상위 `:sync` 모듈이 소유하고 Room을 갱신하며, 피처는 Room `Flow`만 관찰한다. `feature/` 아래에는 사용자가 보거나 조작하는 표면(화면·알림·위젯)이 있는 모듈만 두고, 그런 표면이 없는 백그라운드 계층은 feature 밖에 둔다 — 화면이 없다는 것만으로는 feature 밖으로 옮길 이유가 되지 않는다.

## MVI ViewModel 골격
```kotlin
@HiltViewModel
internal class FeatureViewModel @Inject constructor(
    private val featureRepository: FeatureRepository,   // domain Repository 인터페이스
) : BaseViewModel<FeatureContract.State, FeatureContract.Intent, FeatureContract.Event, FeatureContract.SideEffect>(FeatureContract.State()) {
    override fun handleIntent(intent: FeatureContract.Intent) { /* 부수효과 실행 후 dispatch(Event) */ }
    override fun reduce(state: FeatureContract.State, event: FeatureContract.Event): FeatureContract.State = state
}

// FeatureContract.kt — core:common 의 com.untangle.core.common.base.BaseContract 를 nested 타입이 구현 (배치·State 모양·네이밍은 계약 §4-A)
internal interface FeatureContract {
    data class State(val isLoading: Boolean = false) : BaseContract.State
    sealed interface Intent : BaseContract.Intent
    sealed interface Event : BaseContract.ReducerEvent
    sealed interface SideEffect : BaseContract.SideEffect      // 예: data object NavigateToSettings : SideEffect (키가 아니라 의도)
}
```
- 일회성 효과(네비게이션 요청 등)는 `BaseContract.SideEffect`로 방출 → Screen에서 수집.
- 상태는 `uiState: StateFlow`를 `collectAsStateWithLifecycle()`로 구독.

## Nav3 진입점 (Route) 패턴
> **런타임 네비게이션 규칙(백스택/오버레이/딥링크)의 정본은 `navigation-conventions` 스킬**이다. 여기는 스캐폴딩(Route 파일·entry 헬퍼·배선) 절차만 다룬다 — Navigator/NavigationState 수정, 오버레이 동작, 백스택 정책, 딥링크 도입은 그 스킬을 먼저 Read하라.

각 피처는 자신의 `NavEntry`를 제공하고, app이 모은다:
```kotlin
// FeatureRoute.kt (public) — NavKey·Navigator를 모른다. 이동은 의도 콜백으로 올린다.
@Composable
fun FeatureRoute(onNavigateToSettings: () -> Unit) {
    val viewModel: FeatureViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // SideEffect.NavigateToSettings를 수집해 onNavigateToSettings()를 부른다
    FeatureScreen(state = state, onIntent = viewModel::handleIntent)
}

// FeatureEntry.kt (public). 키 이름은 {Name}NavKey라 Route 컴포저블과 겹치지 않는다.
import com.untangle.feature.feature.api.FeatureNavKey
import com.untangle.feature.settings.api.navigateToSettings

// 수신 타입은 EntryProviderScope<NavKey>(EntryProviderBuilder 아님).
// entry<T>는 EntryProviderScope의 inline reified 멤버라 별도 import 불필요.
fun EntryProviderScope<NavKey>.featureEntry(navigator: Navigator) {
    entry<FeatureNavKey> { FeatureRoute(onNavigateToSettings = navigator::navigateToSettings) }
}

// SettingsNavKeys.kt (settings api) — 키 옆에 자기 키로 가는 함수만 둔다.
fun Navigator.navigateToSettings() = navigate(SettingsNavKey)
```
- ViewModel 주입·상태 수집·SideEffect 처리는 Route 컴포저블이 맡고, entry 함수는 NavKey의 인자와 `Navigator` 이동을 Route에 넘기기만 한다. 실례는 `grep -rl 'api\.[A-Za-z]*NavKey$' feature --include='*Entry.kt'`로 찾는다.
- 이동 함수는 목적지 api가 자기 키 옆에 선언하고, entry는 그것을 import해 쓴다. api는 다른 feature의 키로 가는 함수를 두지 않고, 호출자가 없는 함수는 선언하지 않는다. 대상 feature의 impl을 import하지 않는다.
- NavKey 클래스는 그 화면을 가진 feature의 api가 소유하므로, 다른 feature의 api 키를 참조하는 것은 허용된 의존이다(`module-dependency-contract` §1.1).

## app 조립 (모든 피처 후)
app이 피처를 조립하는 유일한 지점이다(정본: `app/CLAUDE.md`). 새 피처를 배선하는 절차:
- `app/build.gradle.kts`에 `implementation(projects.feature.<name>.api)`와 `implementation(projects.feature.<name>.impl)`을 추가한다(화면 없는 피처는 `projects.feature.<name>` 하나).
- `NavDisplay`의 `entryProvider { }` 안에서 피처의 entry 함수를 `navigator`와 함께 호출한다. `entryProvider`에는 entry 함수 호출만 둔다. 위치: `grep -rn 'entryProvider' app/src/main --include='*.kt'`.
- 새 백스택 목적지는 `analyticsScreenName()` 등재가 짝이다 — 빠지면 화면 집계가 `unknown`으로 뭉친다.
- 백스택·오버레이는 app이 아니라 `core:navigation`의 `Navigator`/`NavigationState`가 소유한다. 오버레이 목적지는 백스택 entry가 아니다(`navigation-conventions`).
- app의 허용 의존성은 `module-dependency-contract` §2의 규칙을 따른다.

## 마치고
- 영향받은 모듈 `CLAUDE.md`의 소비처·"여기 두는 것"을 현재 상태로 **덮어쓴다**(`.claude/rules/module-docs.md` — 작업 내역을 덧붙이지 않고, 결정 근거는 changelog에 적는다).
- `gradle-build-check`로 빌드를 확인한다. DI 그래프 누락(core 바인딩 부재)이면 디스패치 범위 밖이므로 고치지 말고 메인에 보고한다.

## 함정
- 우회 캐스팅으로 계약 불일치를 덮지 말 것. core가 제공하는 DAO·NavKey·공유 컴포넌트의 시그니처가 다르면 고치지 말고 메인에 보고한다.
- internal을 빠뜨려 구현이 새지 않도록 — Route·entry 함수 외 전부 internal 확인.
- impl에서 다른 feature의 impl 패키지(`com.untangle.feature.other.` 아래 `.api.`가 아닌 것)를 import하면 즉시 위반이다. 다른 feature의 api(`com.untangle.feature.other.api.`) import는 허용된 의존이다.
