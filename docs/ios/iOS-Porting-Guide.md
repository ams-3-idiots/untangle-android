# Untangle iOS 이식 가이드 (Android 멀티모듈 → SwiftUI + TCA)

> **이 문서의 목적 (두 가지로 쓴다)**
> 1. **iOS 앱을 새로 만들 때의 아키텍처 청사진** — Android의 멀티모듈 + vertical slice 구조/철학을 iOS에 1:1로 이식하기 위한 매핑·결정·학습 가이드.
> 2. **나중에 Kotlin 코드를 Swift로 옮길 때의 이식 참조서** — 모듈별·계층별로 "이 Kotlin 구성요소는 이 Swift 구성요소가 된다"를 못박아, 포팅을 기계적으로 만든다.
>
> 대상 독자: 이 저장소의 아키텍처를 아는 사람(=Android 쪽 정본은 `module-dependency-contract` 스킬과 루트 `CLAUDE.md`). **iOS 저장소는 이미 존재**(`/Users/beom/Documents/IOS/Untangle`, SwiftUI·TCA·Tuist)하며 그쪽 `CLAUDE.md`가 iOS 정본이다. **본 문서는 두 저장소를 잇는 크로스플랫폼 매핑 정본**(Android↔iOS 대응표·포팅 참조서)으로 유지한다.

> **Parity 규칙·판정 3분기·미러 형상 기준**은 루트 `CLAUDE.md` "iOS 병행 포트" 절과 `cross-repo-parity` 스킬이 정본이다. 결정 이력은 `docs/decisions/changelog.md`에 쓴다.

---

## 0. 확정된 축 (이 문서 전체가 여기서 갈린다)

| 축 | 결정 | 함의 |
|----|------|------|
| **코드 전략** | **Native Swift 재작성** — 아키텍처 "철학·구조"만 이식, 로직은 Swift로 재구현 | KMP 아님. 툴체인 단순, 완전한 네이티브 UX. 도메인 규칙은 두 플랫폼이 각자 구현하되 **같은 계약**을 공유 |
| **최소 iOS** | **iOS 17+** | SwiftData·`@Observable`(Observation)·성숙한 `NavigationStack`·TCA `@ObservableState` 무보일러플레이트 경로 전부 사용 가능 |
| **아키텍처 패턴** | **TCA (The Composable Architecture)** | 현재 자체 MVI(`BaseContract`/`BaseViewModel`)를 TCA `@Reducer`(State/Action/Effect)로 이식. Hilt는 `swift-dependencies`로 대체 |
| **빌드/모듈 도구** | **Tuist (확정 2026-07-01)** | convention plugin 자산 이식을 위해 확정. 서드파티지만 표준 `.xcodeproj`를 생성해 락인 낮음(이젝트 가능). Apple 순정 SPM은 convention 재사용 불가·app 타깃 못 빌드. |

> **왜 TCA가 자체 MVI의 자연스러운 후계인가:** `BaseContract`의 sealed `State/Intent/SideEffect` → TCA의 `@ObservableState struct State` + `enum Action` + `Effect`로 거의 기계적으로 대응된다. `handleIntent(intent)`의 `when` 블록이 그대로 `Reduce { state, action in switch action { … } }`가 된다. Hilt의 interface+`@Binds`+빌드타입 스왑도 `swift-dependencies`의 `DependencyKey`(`liveValue`/`previewValue`/`testValue`)로 대응된다.

---

## 1. 마스터 매핑 테이블 (Android → iOS)

포팅할 때 이 표를 먼저 본다. 이후 각 절에서 상세화한다.

### 1.1 기술 스택

| 영역 | Android (현재) | iOS (이식 대상, 2026) | 성격 |
|------|----------------|------------------------|------|
| 언어 | Kotlin 2.2 | Swift 6 (language mode는 점진 도입) | — |
| UI | Jetpack Compose | **SwiftUI** | 선언형, 거의 1:1 사고방식 |
| 아키텍처 | 자체 MVI (`BaseViewModel`) | **TCA `@Reducer`** | State/Action/Effect |
| DI | Hilt (Dagger) | **swift-dependencies** (`@Dependency`) | 런타임 DI(컴파일 검증 아님) |
| 네비게이션 | Navigation 3 (`NavKey`) | **TCA stack-based** (`StackState`+`NavigationStack`) | 타입드 백스택 |
| 로컬 DB | Room (Entity→DAO→DB) | **GRDB** (또는 SQLiteData) | 오프라인 SSOT |
| 환경설정 | Preference DataStore | **`@Shared(.appStorage/.fileStorage)`** | swift-sharing |
| 네트워크 | Retrofit3+OkHttp+kotlinx.serialization | **URLSession + async/await + Codable** | 전송 요소(구성된 URLSession 전송 `@Dependency`(**throws**) + `checkResponse` 언랩 헬퍼/에러 타입 + `TokenProvider` seam), datasource 아님 — 결과 래퍼 없음 |
| 직렬화 | kotlinx.serialization | **Codable** | — |
| 분석 | Firebase Analytics (Stub/Firebase `@Binds`) | **Firebase Analytics** + `AnalyticsClient` `@Dependency` | 인터페이스/구현 분리 동일 |
| 성능 | JankStats (androidx.metrics) | **MetricKit + Firebase Perf + CADisplayLink + Instruments** | 단일 대체 없음(§10) |
| 빌드/모듈 | Gradle + build-logic convention plugins | **Tuist** (ProjectDescriptionHelpers) | convention plugin의 진짜 대응물 |
| 버전 카탈로그 | `libs.versions.toml` | **단일 `Tuist/Package.swift` + `Package.resolved`** | 버전 단일 출처 |
| 가시성 | Kotlin `internal`/`public` | Swift `internal`/`package`/`public` | `package`=Swift 5.9+ |
| 백엔드 | Firebase (Analytics만 배선) | Firebase (동일 프로젝트 untangle-a5c8e) | 크로스플랫폼 공유 |

### 1.2 모듈 인벤토리 (13모듈 → iOS 모듈)

| Android 모듈 | iOS 모듈 | 이식 메모 |
|--------------|----------|-----------|
| `:app` | **App** (composition root) | 유일하게 모든 feature를 import. `AppFeature` 리듀서 합성 + `NavigationStack` + DI 라이브값 등록 + `FirebaseApp.configure()` + MetricKit 구독 |
| `:core:common` | **(대부분 소멸)** → 얇은 **Common** | MVI base(`BaseContract`/`BaseViewModel`)는 **TCA가 대체**하므로 사라짐. 남는 순수 유틸만 `Common`에 |
| `:core:designsystem` | **DesignSystem** | `UntangleTheme`(bare MaterialTheme + 토큰 CompositionLocal 직행) → SwiftUI: 토큰=`struct` + `EnvironmentValues`(커스텀 `EnvironmentKey`) 4키(`\.untangleColors`·`\.untangleTypography`·`\.untangleShapes`·`\.untangleDimens`) + `UntangleTheme { }` 래퍼. 정적 네임스페이스가 아닌 CompositionLocal 형상 그대로 미러, 테마 파일도 5분할 동명(Colors/Type/Shapes/Dimens/Theme) |
| `:core:ui` | **UI** | 공유 stateful SwiftUI 컴포넌트 + 성능 확장(`.trackScroll`). `UntangleReportSheet`(공용 신고/피드백 모달, 소비자 chat·settings) → iOS `.sheet`로 형상 1:1(유형 드롭다운 필수·세부 입력·취소/제출·진입점별 title 구분) |
| `:core:navigation` | **Navigation** (route-by-value) | `NavKey`(TodoRoute/ChatRoute) → `AppRoute` 값 타입 enum. feature 간 직접 import 없이 값으로 이동 |
| `:core:analytics` | **Analytics** (인터페이스) + Firebase 구현 타깃 | `AnalyticsHelper` → `AnalyticsClient` `@Dependency`, Stub vs Firebase 스왑. 내부 폴더 배치는 §1.4-A |
| `:core:datastore` | **Preferences** (또는 `@Shared`로 흡수) | 키 정의 + `@Shared` 전략. imperative 접근용 `UserDefaultsClient`만 별도 |
| `:core:database` | **Database** | `TaskEntity`/`TaskDao`/`UntangleDatabase` → GRDB `TaskItemRecord` + `AppDatabase` + `TaskItemDatabase` 클라이언트 |
| `:core:network` | **Network** | 전송 요소 제공자 → 구성된 URLSession `@Dependency`(baseURL+헤더/auth/logging, **throws**) + `checkResponse` throws 언랩 + `HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam + `public TokenProvider` seam. 결과 래퍼·datasource·성공 래퍼·공유 DTO 없음 |
| `:core:auth` | **Auth** | 토큰 수명주기 전담(메모리 캐시·영속·하이드레이션·single-flight 갱신·강제 로그아웃). `feature:auth`가 아닌 이유는 `feature ↛ feature`(로그인 의존; iOS도 코어 타깃). 공개 표면은 `TokenManager`(`authState`·`userId`·`ensureGuestSession()`·`persist`·`forgetSession`)뿐, 토큰 문자열 추출 API 없음. iOS는 `auth/guest`(비멱등) 검사·갱신·발급에 **같은 락**을 공유해야 하고, 세션은 서버 거절(401·403)에서만 비운다. 세부: `core/auth/CLAUDE.md` |
| `:feature:login` | **LoginFeature** | 계정 로그인 없음 — "시작하기" 버튼으로 익명 세션을 여는 게스트 시작 화면. Credential Manager·`auth/login`·테스트 로그인 seam 없음. 화면이 남는 이유는 **만 14세 이상 고지**(개인정보 보호법 제22조의2) 표면이 이것뿐이라서고, iOS가 자동 발급으로 없애려면 대체 고지 표면이 먼저 필요하다. 발급은 콜드스타트 자동이 아니라 버튼 트리거. 세부: `feature/login/CLAUDE.md` |
| `:feature:onboarding` | **OnboardingFeature** | 강제 온보딩 챗을 `feature:chat`에서 분리한 자립 피처 — 공개 표면 `OnboardingSheet(onDismiss)` 하나, `feature:chat` import 없이 필요한 조각을 전부 복제 소유. 대화·세션은 저장 안 함(ViewModel 메모리만). 계측 이벤트명·파라미터·화면명(`chat_onboarding`)·TTI 키는 chat과 공유하며 `onboarding` true/false로 갈린다(iOS·BigQuery 조인 계약, 값 고정 필수). 세부: `feature/onboarding/CLAUDE.md` |
| `:feature:chat` | **ChatFeature** | `ChatSheet`(오버레이 leaf) → `@Presents` 시트로 표시(백스택 아님) |
| `:feature:todo` | **TodoFeature** | `TodoRoute`(홈/시작) → 루트 화면 |
| `:feature:settings` | **SettingsFeature** | 최소 설정 화면(피드백 보내기+앱 버전) + 자체 신고/피드백 전송(`Data/Remote`: `ReportRequest` DTO·`ReportService` POST `/reports`·`RemoteDataSource`·`Repository`). `SettingsRoute`(루트 아님) → 백스택 push = `Path.settings(SettingsFeature)`(§5) |
| `feature:notification` | **Notification** (Feature 계층 타깃) | 로컬 알림 예약·재동기화·시스템 수신자. 화면 없는 피처, `App → Notification → Database·Common·Analytics`, `tasks` 컬럼만으로 판정(`TodoFeature`와 상호 import 없음). 세부: `feature/notification/CLAUDE.md`. **iOS 편차**: `AlarmManager`/`BroadcastReceiver` 대응 API가 없다 — `UNCalendarNotificationTrigger` 사전 등록이 재부팅 후에도 보존돼 재동기화는 앱 실행 + `tasks` 관찰 둘로 준다(`UNNotificationRequest.identifier`=할 일 id로 중복 방지). 발화 시 앱이 깨지 않아 게시 직전 재검사·`reminder_shown` 발화 자리가 없다(등록 시점 발화·지연 집계·분모 대체 중 택일). 이벤트명·키(`reminder_shown`/`opened`·`task_id`·`delay_seconds`)는 공유 계약이라 고정 필수. 채널/아이콘 대응 없음, 탭 경로는 델리게이트 하나 |
| **(대응 모듈 없음 — `:app`이 직접 링크)** | **AnalyticsMeta** (별도 타깃) | Meta SDK(설치 광고 어트리뷰션) — **의도된 편차**: iOS는 `initializeSDK()` 명시 호출용 타깃이 필요하지만 Android SDK는 ContentProvider로 스스로 초기화해 코드가 **0줄**이다(의존 선언 한 줄 + 매니페스트 meta-data 4종 = iOS `Info.plist` 4키). **되돌리지 말 것** — 모듈 누락으로 오인해 새 모듈을 만들면 코드 없는 모듈이 생긴다 |

> `core:data`(공유 Repository 계층)는 없다 — 피처가 자기 `data/`에서 `core:database`/`core:datastore`/`core:network`를 직접 소비한다. iOS도 동일(공유 Repository 없이 `@Dependency`로 직접 주입). 중복이 ≥2 feature에서 커지면 재도입.
>
> **공유 도메인 버킷 없음:** `Model` 모듈 없음. 도메인 타입은 각 피처 `Domain/`에 `internal` 값 타입(`struct`/`enum`, `Sendable`, `Equatable`)으로 소유(비공유). 진짜 공유 도메인(크로스피처 `User` 등)만 `<Feature>Common` 스코프 모듈로 제한 접근.
>
> **교차 sync**는 예정된 `Sync` 모듈(App → Sync → Network + Database, 미구축)이 소유한다. 각 피처는 자기 `Data/`에 own 엔드포인트 서비스·DTO·ACL·에러 번역을 소유한다(§8).

### 1.3 계층/패턴

| Android | iOS (TCA) |
|---------|-----------|
| `interface XxxContract`(단일 파일)에 nested `data class State : BaseContract.State` | `@Reducer struct XxxFeature`(단일 파일)에 nested `@ObservableState struct State: Equatable` |
| nested `sealed interface Intent : BaseContract.Intent` | nested `enum Action` (`@CasePathable` 자동) |
| nested `sealed interface Event : BaseContract.ReducerEvent`(내부 상태 전이 전용, `reduce(state, event)`만 소비) | 별도 계층 없음 — action 처리 안에서 reducer가 `state`를 직접 변이 |
| nested `sealed interface SideEffect : BaseContract.SideEffect` | Effect(`.run`) + one-off는 **delegate action** 또는 `@Presents` |
| `XxxUiState`(+`toUiState()` 매퍼) | 같은 이름의 하위 `struct`(+ 같은 도메인→UI 매핑 함수) |
| Boolean `is` 접두(`isLoading`·`isXxxVisible`) | 동일 이름 |
| 주입 필드 = 타입명 camelCase(`chatRepository: ChatRepository`) | `@Dependency(\.chatRepository) var chatRepository` |
| `handleIntent(intent)` when 블록 | `var body: some ReducerOf<Self> { Reduce { state, action in switch action {…} } }` |
| `updateState { copy(...) }` | `state.field = ...` (직접 `inout` 변이) |
| `setSideEffect(effect)` | `return .run { send in await send(.x) }` / delegate |
| `viewModelScope.launch { }` | `return .run { send in … }` (Effect) |
| `uiState: StateFlow` + `collectAsStateWithLifecycle()` | `let store: StoreOf<Feature>` → `store.count` 직접 읽기(Observation 자동) |
| `sideEffect: Channel(receiveAsFlow)` in `LaunchedEffect` | one-off는 상태화(`@Presents`) 또는 delegate action |
| `@HiltViewModel @Inject constructor(...)` | `@Dependency(\.x) var x` (리듀서 프로퍼티) |
| `hiltViewModel()` in Route | 부모가 `store.scope(...)`로 자식 Store 주입 |

### 1.4-A core 모듈 내부 폴더 — 신호 도메인 × api/impl (`core:analytics`)

`core:analytics`는 seam·구현·DI를 **수집하는 신호의 종류**로 나누고, 각 도메인 안에서 소비 표면과 구현을 가른다(폴더명은 벤더가 아니라 신호 — `crashlytics`가 아니라 `crash`).

**iOS 간극**: iOS는 벤더별 **타깃**으로 갈라져 있다(`AnalyticsKit` seam + `AnalyticsFirebase`·`AnalyticsMeta` 구현, 축=벤더) — `AnalyticsKit/Sources/` 내부는 seam과 구현이 평면으로 섞여 있다. 미러 목표는 **신호 도메인을 1차 축**으로 두는 것이다.

| Android (`core/analytics/src/<set>/…/analytics/`) | iOS (`core/AnalyticsKit/Sources/AnalyticsKit/`) | 내용 |
|---|---|---|
| `event/api` · `event/impl` | `Event/API`(`AnalyticsClient`) · `Event/Impl`(`AnalyticsWire`·`+Live`) | 제품 이벤트 |
| `crash/api` · `crash/impl` | `Crash/API`(`CrashReporter`) · `Crash/Impl` | non-fatal 크래시 |
| `replay/api` · `replay/impl` | `Replay/API`(`SessionRecorder`) · `Replay/Impl`(`ClaritySessionRecorder`) | 세션 리플레이 |
| `tti/` (분할하지 않음) | **iOS 미도입** — 도입 시 `TTI/`를 분할 없이 | `TtiTracker`가 교체 대상이 아니라 **수집 로직 자체**라 api/impl 경계가 그 안을 가로지른다 |
| `di/` | `AnalyticsClient+Live` / App의 `prepareDependencies` | Hilt 배선 → `DependencyKey.liveValue` 등록 |
| (해당 없음) | `AnalyticsFirebase`·`AnalyticsMeta` **별도 타깃** | 벤더 구현. Firebase는 Android도 같은 모듈 안 `impl/`이라 대응 **폴더**가 없고, **Meta는 Android에 코드 자체가 없다**(§1.2 — SDK가 ContentProvider로 스스로 초기화해 담을 코드가 0줄) |

- **"`impl` 공개 심볼 없음"은 같은 타깃 안에서만 1:1** — `AnalyticsKit` 내부 `Impl/`은 `public` 0을 유지하지만, `AnalyticsFirebase`·`AnalyticsMeta`처럼 구현이 별도 타깃이면 App 등록 때문에 `public`이 불가피하다. 보호막은 가시성이 아니라 **타깃 의존 방향**(구현 타깃 import는 App 하나, feature는 `AnalyticsKit`만).
- **build type별 구현 교체:** Android는 `src/debug`·`src/release` 소스셋으로 파일과 `@Binds`를 가른다(한 빌드엔 한쪽만). iOS는 소스셋이 없어 **`#if DEBUG`**가 대응물(release엔 그 타입이 없다는 성질 보존). 파일은 `Event/Impl/`에 두고 교체 지점만 조건부.
- **release 전용 구현이 `src/main`에 있는 것은 Android 국소 제약이다** — `testDevDebugUnitTest`만 생성돼 `src/release` 클래스는 검증 태스크가 없다. iOS는 테스트 타깃이 variant로 갈리지 않아 이 제약이 없다.

### 1.4 피처 내부 폴더 (feature-internal layout)

Android 피처 내부는 데이터 레이어(remote+repository 구현)를 `data/`로 묶고 `domain`을 형제로 두는 구조 + RemoteDataSource seam이다. iOS는 폴더명만 동일 미러(`Presentation` · `Data/{Remote/{DTO,Service,DataSource}, DI, Repository}` · `Domain/{Model,UseCase,Repository}`) — **모듈 경계·의존성 매트릭스·`App→Feature→Core` 방향·`checkResponse` 에러 계약·단일 에러 번역 지점은 불변**(내부 구조 변화일 뿐).

| Android (`feature/<name>/`) | iOS (`Sources/<Feature>/`) | 내용 |
|---|---|---|
| `<Name>Route.kt` (root package) | `<Name>View` + `@Reducer <Name>Feature` (root) | 유일 public 진입점 |
| `presentation/` (Contract/Screen/ViewModel) | `Presentation/` (State/Action/Reducer/View) | **UNCHANGED** — MVI→TCA |
| `presentation/XxxContract.kt`(단일 파일) → 하위 UiState·코드 상수가 생기면 `presentation/contract/`(`contract/state/`=UiState+`toUiState()` · `contract/constants/`=리소스가 될 수 없는 코드 상수) | `<Name>Feature.swift`(단일 파일) → 하위 State 타입·상수가 생기면 `Presentation/`의 하위 폴더로 승격(이름은 동일 — state 타입=같은 이름의 하위 `struct`, 상수=리소스 카탈로그가 될 수 없는 값) | 같은 조건부 배치 규칙(§4-A) — 얕은 화면은 파일 하나로 시작, 커지면 폴더로 나눈다 |
| `presentation/component/` (화면 전용 컴포저블 `internal` sibling 파일) | `Presentation/Component/` (화면 전용 SwiftUI subview, `internal`/파일-스코프) | 화면 조립 View만 남기고 하위 뷰는 sibling 파일로. transcript 모델/State/Reducer는 컴포넌트 아님 |
| `domain/model/` | `Domain/Model/` | 도메인 값 타입 + 피처 에러 타입(`struct`/`enum`, `Sendable`, `Equatable`; `Codable` 금지) |
| `domain/usecase/` | `Domain/UseCase/` | thin UseCase(`struct`). TCA는 Reducer가 Repository `@Dependency`를 직접 호출하는 것도 관용 — 값 없으면 생략. UseCase는 다른 UseCase를 `@Dependency`로 받지 않는다 — 두 곳 이상이 쓰는 규칙은 Repository, 한 곳만 쓰면 그 UseCase(계약 §4-B) |
| `domain/repository/` (인터페이스) | `Domain/Repository/` | Repository **계약**: protocol 또는 `@DependencyClient` struct-of-closures |
| `data/repository/` (구현) | `Data/Repository/` | Repository **구현**(impl factory) — offline-first, local+remote 조합, record↔domain ACL/merge 소유, 예외→도메인 에러 번역 단일 지점. `DependencyKey.liveValue` 바인딩은 `Data/DI/` 소관 |
| `data/remote/dto/` | `Data/Remote/DTO/` | Codable DTO(decode-tolerant·전 필드 Optional) + DTO→도메인 매퍼 |
| `data/remote/service/` | `Data/Remote/Service/` | 피처 소유 엔드포인트 서비스(주입된 `HTTPClient` transport, throwing) |
| `data/remote/datasource/` | `Data/Remote/DataSource/` | **RemoteDataSource** — 얇은 seam: `send` + `checkResponse` 언랩 → DTO 반환 |
| `data/di/` (Hilt ServiceModule/RepositoryModule; `remote/`·`repository/`의 형제) | `Data/DI/` (`DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩) | iOS도 형제 `Data/DI/`를 둔다 — 등록+바인딩이 여기, Repository 구현은 `Data/Repository/`. RemoteDataSource는 `@Dependency(\.httpClient)` 순수 struct |
| local datasource = `core:database` DAO | `Database`(GRDB `TaskItemDatabase` 클라이언트, `@Dependency` 주입) | core 소유 — 피처 폴더 아님 |
| `data/local/` — 피처 전용 Room DB(예: `ChatDatabase`). 세션 소실 시 공유 wipe가 닿지 못해(`feature ↛ feature`) 피처 소유 seam이 스스로 비운다 | `Data/Local/` — 피처 타깃 안의 GRDB 테이블. **iOS 편차**: Android는 Gradle 경계 때문에 DB를 분리하지만 iOS는 한 스키마여도 타깃 가시성으로 접근을 막을 수 있다 | 다른 피처와 조인 안 함. 세션 소실 자가 wipe도 미러 필요 |

---

## 2. 모듈 시스템 & 빌드 토대 (Gradle convention plugins → Tuist)

**권장: Tuist.** Gradle 모듈 + convention plugins에 크게 투자한 이 팀에게 유일하게 진짜 대응물을 주는 도구다. 랭킹: **Tuist ≫ SPM 로컬 패키지 > XcodeGen > 순수 .xcodeproj.**

- **왜 Tuist인가:** `Tuist/ProjectDescriptionHelpers/`에 둔 팩토리 함수가 **컴파일되어 모든 `Project.swift`에 import**된다 — 이게 정확히 convention plugin이 모든 모듈에 적용되는 방식이다. Tuist는 의존성 그래프를 생성 시점에 검증(사이클/불법 엣지 거부)하고 `tuist graph`로 시각화한다.
- **SPM 단독의 한계:** SPM은 **app 타깃을 빌드하지 못하고**(별도 `.xcodeproj` 필요), 각 `Package.swift`가 고립되어 **convention 로직 공유 수단이 없다**(모듈마다 설정 복붙). 13모듈에서 Android와 같은 스케일 통증.

### 2.1 convention plugin 대응물 — `Module` 팩토리

```swift
// Tuist/ProjectDescriptionHelpers/Module.swift  ← AndroidFeature/AndroidLibrary convention plugin 대응
import ProjectDescription

public enum Module {
    /// == untangle.android.feature ==  (feature가 공통으로 받는 core 의존 자동 주입)
    public static func feature(name: String, coreDeps: [TargetDependency] = []) -> Project {
        base(name: name, product: .staticFramework,
             dependencies: coreDeps + [
                .external(name: "ComposableArchitecture"),
                .target(name: "DesignSystem"),
                .target(name: "UI"),
                .target(name: "Navigation"),
                .target(name: "Analytics"),
             ])
    }
    /// == untangle.android.library ==
    public static func core(name: String, dependencies: [TargetDependency] = []) -> Project {
        base(name: name, product: .staticFramework, dependencies: dependencies)
    }
    private static func base(name: String, product: Product, dependencies: [TargetDependency]) -> Project {
        Project(
            name: name,
            settings: .settings(base: ["SWIFT_VERSION": "6.0"]),   // 공통 빌드설정 한 곳
            targets: [
                .target(name: name, destinations: .iOS, product: product,
                        bundleId: "com.untangle.\(name.lowercased())",
                        deploymentTargets: .iOS("17.0"),            // minSdk 28 대응(단일 출처)
                        sources: ["Sources/**"], dependencies: dependencies),
                .target(name: "\(name)Tests", destinations: .iOS, product: .unitTests,
                        bundleId: "com.untangle.\(name.lowercased())Tests",
                        deploymentTargets: .iOS("17.0"),
                        sources: ["Tests/**"], dependencies: [.target(name: name)]),
            ])
    }
}
```

```swift
// feature/Todo/Project.swift  ← Gradle feature 모듈처럼 한 줄로 유지
import ProjectDescription
import ProjectDescriptionHelpers
// 도메인은 피처 소유(Sources/Todo/Domain/) — 공유 Model 모듈 없음(#23).
// DB/Network 등 데이터 계층 core 의존만 coreDeps 로 추가.
let project = Module.feature(name: "Todo", coreDeps: [.target(name: "Database"), .target(name: "Network")])
```

### 2.2 버전 카탈로그 대응물 — 단일 `Package.swift`

외부 버전은 **오직 한 파일**에서 핀한다(`libs.versions.toml` 대응). 생성되는 `Package.resolved`가 잠금파일.

```swift
// Tuist/Package.swift  ← 외부 의존 버전의 유일한 출처
// swift-tools-version: 6.0
import PackageDescription
#if TUIST
import ProjectDescription
let packageSettings = PackageSettings(productTypes: ["ComposableArchitecture": .framework])
#endif
let package = Package(name: "Untangle", dependencies: [
    .package(url: "https://github.com/pointfreeco/swift-composable-architecture", from: "1.26.0"),
    .package(url: "https://github.com/pointfreeco/swift-dependencies", from: "1.14.1"),
    .package(url: "https://github.com/groue/GRDB.swift", from: "7.11.1"),
    // 선택: .package(url: "https://github.com/pointfreeco/sqlite-data", from: "1.0.0"),
    .package(url: "https://github.com/firebase/firebase-ios-sdk", from: "12.15.0"),
])
```

내부 모듈 식별자(=어떤 모듈이 존재하는가)는 타입드 상수로:

```swift
// Tuist/ProjectDescriptionHelpers/Modules.swift  ← 계약의 소스이기도 함(§11)
public enum Core: String { case common, designSystem, ui, navigation, analytics, database, datastore, network }
public enum Feature: String { case chat, todo }
```

### 2.3 툴체인 핀

`mise.toml`(또는 `.tuist-version`)로 Tuist·Swift 툴체인을 핀 — Android의 JDK toolchain 규율과 동일. `Package.resolved` 커밋 → 재현 가능한 CI.

### 2.4 빌드 구성 매핑 (flavor × build type ↔ Tuist configuration)

Android는 축이 둘(`env` flavor × build type)이고 iOS는 configuration 하나뿐이라, **곱집합을 이름 하나로 눌러 담는다**.

| Android variant | iOS configuration | 용도 |
|---|---|---|
| devDebug | `Debug` | 개발 |
| devRelease | `DevRelease` | 스토어 전 release 검증·QA(최적화 켠 채) |
| prodRelease | `Release` | 스토어 |
| prodDebug (비활성) | — | 쓰지 않는다 |

| 관심사 | Android | iOS |
|---|---|---|
| 식별자 분리 | `applicationIdSuffix = ".dev"` → `untangle.ai.kr.dev` | 앱 타깃 bundle id `untangle.ai.kr` → `untangle.ai.kr.dev`(configuration별 설정 — 모듈 bundle id는 `Module` 팩토리가 `untangle.ai.kr.<모듈>`로 만든다) |
| Firebase 설정 파일 | `app/src/<flavor>/google-services.json` (루트 파일 없음 = 폴백 차단) | configuration별 `GoogleService-Info.plist`, 빌드 페이즈에서 복사 |
| 환경 전용 코드 | flavor 소스셋 `src/dev`·`src/prod` (컴파일에서 제외 = 아티팩트에 없음) | `#if DEV` 컴파일 조건 + `Module` 팩토리의 소스 경로 분리 |
| 앱 라벨 | dev = `Untangle Dev` | `INFOPLIST_KEY_CFBundleDisplayName` per configuration |
| 서명 | dev 4종(`devDebug`·`devRelease` + `androidx.baselineprofile`이 만드는 `devBenchmarkRelease`·`devNonMinifiedRelease`) = debug 키 / `prodRelease` = upload 키 | dev = Development / prod = Distribution 프로파일 |

**형상 1:1이 깨지는 지점과 근거**: Android의 flavor 소스셋은 **컴파일 단위에서 파일을 빼는** 반면 `#if`는 같은 파일 안에서 코드를 지운다. 결과(스토어 아티팩트에 그 심볼이 없다)는 같지만, iOS는 파일 자체를 타깃 소스에서 제외해야 동등해진다 — `Module` 팩토리에서 configuration별 소스 경로를 나누는 쪽이 정본 형상에 가깝다.

---

## 3. 아키텍처: 자체 MVI → TCA

### 3.1 최소 완전 피처 (현재 TCA 1.26 문법)

```swift
import ComposableArchitecture
import SwiftUI

@Reducer
struct TodoFeature {
  @ObservableState
  struct State: Equatable {                 // ← nested TodoContract.State : BaseContract.State
    var isLoading = false
  }
  enum Action {                             // ← nested TodoContract.Intent + 효과결과 + delegate 를 모두 포함
    case refreshTapped
    case openChatTapped
    case delegate(Delegate)                 // ← SideEffect.Navigate 대응(부모가 듣는다)
    enum Delegate: Equatable { case navigate(AppRoute) }
  }
  @Dependency(\.analytics) var analytics    // ← @Inject constructor 대응

  var body: some ReducerOf<Self> {          // ← handleIntent(intent) 대응
    Reduce { state, action in
      switch action {
      case .refreshTapped:
        state.isLoading = false
        return .none
      case .openChatTapped:
        return .run { _ in analytics.logEvent(.chatOpened) }   // fire-and-forget 효과
          .concatenate(with: .send(.delegate(.navigate(.chat(itemId: nil)))))   // ← setSideEffect(Navigate(ChatRoute))
      case .delegate:
        return .none                        // 부모가 처리, 자식은 무시
      }
    }
  }
}
```

```swift
struct TodoView: View {                     // ← TodoScreen (stateless)
  let store: StoreOf<TodoFeature>           // ViewStore/WithViewStore 불필요(iOS 17 Observation)
  var body: some View {
    VStack {
      if store.isLoading { ProgressView() }
      Button("Chat")  { store.send(.openChatTapped) }    // ← onIntent(OpenChatClicked)
    }
  }
}
```

### 3.2 "SideEffect(one-off)" 개념은 어디로 가나

MVI가 별도 `SideEffect` 스트림을 둔 이유 = Compose가 재구성 시 재방출되면 안 되는 1회성 이벤트(네비게이션/토스트)를 다루기 위함. TCA는 같은 문제를 **다르게** 푼다:

- **네비게이션/결과 반환** → **delegate action 패턴**: 자식이 `enum Action { case delegate(Delegate) }`를 노출, 부모가 `.child(.delegate(.navigate(...)))`를 듣는다. (§3.1의 `Delegate.navigate`)
- **순수 fire-and-forget**(분석·햅틱) → `return .run { _ in await client.log(...) }` (액션 콜백 없음)
- **알럿/시트 등 표시성 이벤트** → **상태화**: `@Presents var alert` — 그래서 테스트 가능해진다.

즉 3분할 정신모델은 이렇게 생존한다: **State(그대로) · Intent→Action(상위집합, 효과결과도 포함) · SideEffect→(작업은 Effect)+(1회성 이벤트는 delegate action/`@Presents`).**

### 3.3 폼 바인딩(MVI의 OnXxxChanged)

텍스트필드마다 Intent 하나씩 만들지 말고 `BindableAction`+`BindingReducer()`+`@Bindable var store` → `$store.query` 바인딩.

---

## 4. DI: Hilt → swift-dependencies

`swift-dependencies`는 TCA에 번들·재노출됨(`import ComposableArchitecture`로 `@Dependency` 사용). **런타임 DI**(Dagger 같은 컴파일 그래프 아님) — "missing binding" 컴파일 에러가 없다는 점을 반드시 인지.

| Hilt | swift-dependencies |
|------|--------------------|
| `interface AnalyticsHelper` | `struct AnalyticsClient` (클로저 묶음) — 관용적. protocol도 가능 |
| `@Module @Binds fun bind(impl): Helper` | `extension AnalyticsClient: DependencyKey { static let liveValue = … }` |
| `@Inject constructor(helper)` | 리듀서에 `@Dependency(\.analytics) var analytics` |
| `@Singleton` | `liveValue`는 프로세스당 1회 생성·캐시. 서브트리 스코프는 `withDependencies{}` |
| `@TestInstallIn` / 테스트 더블 | `testValue`(미구현이면 테스트 실패로 강제) + `withDependencies{ $0.x = … }` |
| Preview | `previewValue` |
| **debug=Stub / release=Firebase `@Binds` 스왑** | 빌드변이 축이 **없음** → `#if DEBUG` in `liveValue` **또는** app 진입점 `prepareDependencies{}` (§4.1) |

> **유일하게 1:1이 아닌 지점:** `previewValue`/`testValue`는 "Xcode 프리뷰/테스트" 컨텍스트용이지 debug 디바이스 빌드용이 아니다. Android의 빌드타입 스왑은 아래 둘 중 하나로 매핑.

### 4.1 클라이언트-as-dependency (interface+@Binds의 관용적 대체)

```swift
import Dependencies
import DependenciesMacros

@DependencyClient
struct AnalyticsClient: Sendable {
  var logEvent: @Sendable (_ event: AnalyticsEvent) -> Void
  var setUserId: @Sendable (_ id: String?) -> Void
}

extension AnalyticsClient: DependencyKey {
  static var liveValue: AnalyticsClient {
    #if DEBUG
    return .stub                    // debug 디바이스 = logcat 스텁(Android debug @Binds 대응)
    #else
    return .firebase                // release = Firebase(Android release @Binds 대응)
    #endif
  }
  static let previewValue = AnalyticsClient(logEvent: { print("📊 \($0.name)") }, setUserId: { _ in })
  // testValue 는 @DependencyClient 가 "미구현(호출 시 실패)"으로 자동 생성 → 테스트 안전망
}
extension DependencyValues {
  var analytics: AnalyticsClient {
    get { self[AnalyticsClient.self] }; set { self[AnalyticsClient.self] = newValue }
  }
}
```

```swift
// 대안: app 진입점에서 런타임 오버라이드(더 유연·테스트 친화)
@main struct UntangleApp: App {
  init() { prepareDependencies { $0.analytics = .liveValue } }  // 여기서 그래프 한 번 선택
  var body: some Scene { WindowGroup { AppView(store: Self.store) } }
}
```

**핵심 결정:** protocol보다 **struct-of-closures 클라이언트**를 기본으로(부분 의존 `@Dependency(\.analytics.logEvent)`·엔드포인트별 테스트 오버라이드 가능). `@DependencyClient` 채택으로 미구현 `testValue` 자동 생성.

---

## 5. 네비게이션: Nav3 → TCA stack-based

Nav3의 타입드 `NavKey` 백스택 → **TCA stack-based**(`StackState` + `NavigationStack`)가 직접 대응. 현재 앱은 단일 탭 토폴로지(다중 스택 없음)로 단순하다. **현재 위상: Todo(루트) + Chat(오버레이 시트) + Settings(백스택 push).** `SettingsRoute`가 첫 push 목적지다(todo 홈 오버플로 "설정"→백스택 push, 오버레이 아님) — iOS는 `Path.settings` 케이스 + `state.path.append(.settings(...))`로 미러한다.

- `NavKey`(TodoRoute) → 루트 화면(push 아님). 향후 push 목적지가 생기면 `@Reducer enum Path`의 케이스로 추가
- app의 `NavDisplay`/`EntryProvider` switch → `NavigationStack`의 `destination:`(현재 `Path` 비어 있음)
- `NavBackStack<NavKey>` → `StackState<Path.State>` (진짜 `Collection` — 지금은 비어 있으나 검사·변이·딥링크 준비됨)
- **`ChatRoute` 오버레이(백스택에 안 올라감, `ModalBottomSheet`)** → **tree-based `@Presents` 시트**로 표시(스택 아님). **payload는 `itemId: String?` 하나**다(홈 카드 [쪼개기]가 넘기는 대상 id, 없으면 일반 진입) — 진입 모드 파라미터는 없다. **iOS는 대화 전환 자체가 아직 미구현이므로 `case chat(itemId: String?)` 하나로 구현한다** — 진입 모드 케이스를 새로 만들지 않는다.
- **`SettingsRoute`(백스택 push 목적지)** → `@Reducer enum Path`의 `case settings(SettingsFeature)` + `state.path.append(.settings(...))`(Nav3 백스택 push ↔ TCA `StackState` path append). Chat 오버레이(`@Presents` 시트)와 대비되는 **첫 stack(tree 아님) 목적지** — app entryProvider `settingsEntry` ↔ `NavigationStack`의 `destination:`(`Path.settings`)
- **`LoginGate`(로그인 필수 게이트)** → **루트 게이트**: auth 상태(Loading→Splash / Unauthenticated→Login / Authenticated→앱)로 스위치하며 **`NavigationStack`(=Navigator) 전체를 감싼다**(`Path`/`@Presents` 아님) — Android `LoginGate { UntangleApp() }`와 형상 1:1. iOS: `AppView` 최상위에서 `switch store.auth.status { case .loading: SplashView(); case .unauthenticated: LoginView(store: …); case .authenticated: <NavigationStack 조립> }`(app이 `LoginFeature`를 최상위 자식 리듀서로 합성). 세션 하이드레이션(콜드스타트 Keychain→메모리, §7)이 끝날 때까지 `.loading`이 배리어이고, nav 불변식은 게이트 아래에서 유지된다. **로그아웃은 게이트가 세션 store를 관찰하는 것으로 처리된다**(세부: §7). 게이트는 **3분기**(Loading/Login/App)뿐 — 온보딩 화면 자체가 없다(온보딩은 챗 안에서 진행).
- **`pendingTodoId`(홈 밖 상세 열기 요청)** → 루트 상태의 optional 값(예: `AppFeature.State.pendingTodoID: String?`) — 알림 응답 델리게이트가 세팅하고, 홈 reducer가 목록을 받은 뒤 그 id가 있을 때만 소비해 상세 시트를 연다. `ChatRoute`처럼 오버레이 상태로 렌더되는 값이 아니라 **소비되면 곧장 nil로 접히는 단일 값**이라는 점이 이식 포인트다.

```swift
// core:navigation 의 route 값 — 현재 위상은 루트 Todo + 오버레이 Chat 뿐
public enum AppRoute: Equatable {
  case todo                       // 시작/루트
  case chat(itemId: String?)      // 오버레이(시트)
}

@Reducer
struct AppFeature {                        // ← :app 의 NavDisplay 조립 대응
  @Reducer enum Path {                     // 백스택에 push 가능한 목적지들(=NavKey)
    case settings(SettingsFeature)         // 첫 push 목적지(=SettingsRoute)
    // 향후 pushed 피처는 여기 케이스 추가
  }
  @ObservableState struct State: Equatable {
    var todo = TodoFeature.State()          // 루트(시작=TodoRoute)
    var path = StackState<Path.State>()     // SettingsRoute push 시 .settings append
    @Presents var chat: ChatFeature.State?  // ← ChatRoute 오버레이(시트)
  }
  enum Action {
    case todo(TodoFeature.Action)
    case path(StackActionOf<Path>)
    case chat(PresentationAction<ChatFeature.Action>)
  }
  var body: some ReducerOf<Self> {
    Scope(state: \.todo, action: \.todo) { TodoFeature() }
    Reduce { state, action in
      switch action {
      // 자식 delegate 라우팅(feature↛feature 유지)
      case let .todo(.delegate(.navigate(route))):
        switch route {
        case let .chat(itemId): state.chat = ChatFeature.State(itemId: itemId)   // 오버레이
        case .todo: state.path.removeAll()   // 시작키로 → 루트로 pop
        }
        return .none
      default: return .none
      }
    }
    .forEach(\.path, action: \.path)         // Path 비어도 기계는 준비됨(향후 pushed 피처)
    .ifLet(\.$chat, action: \.chat) { ChatFeature() }
  }
}
```

```swift
struct AppView: View {                     // NavDisplay + ModalBottomSheet 조립 대응
  @Bindable var store: StoreOf<AppFeature>
  var body: some View {
    NavigationStack(path: $store.scope(state: \.path, action: \.path)) {
      TodoView(store: store.scope(state: \.todo, action: \.todo))
    } destination: { store in
      switch store.case {                    // ← app entryProvider(settingsEntry) 대응
      case let .settings(store): SettingsView(store: store)   // SettingsRoute push
      }
    }
    .sheet(item: $store.scope(state: \.chat, action: \.chat)) { store in
      ChatView(store: store)               // ← ChatSheet 오버레이 leaf
    }
  }
}
```

**결정:** 주 흐름은 stack-based(Nav3 대응, `SettingsRoute`가 첫 push 목적지 = `Path.settings`), 모달/알럿은 tree-based `@Presents`(Chat 오버레이). 혼용을 피처마다 즉흥적으로 하지 말고 이 규칙을 못박는다.

---

## 6. 데이터: Room → GRDB (SwiftData 아님)

**권장: GRDB**(직접 `@Dependency` DB 클라이언트 뒤) 또는 Point-Free의 **SQLiteData**(`@FetchAll`). Point-Free는 공개적으로 SwiftData보다 GRDB 기반을 권장한다.

> **TCA와 SwiftData의 긴장:** TCA는 뷰 레벨 `@Query`보다 `@Dependency` 주입 클라이언트를 선호한다 — `@Query`는 뷰 안에서 돌아 리듀서/스토어를 우회하고 `TestStore`에서 오버라이드/검증 불가. SwiftData의 `@Model`은 non-`Sendable` 참조타입, `ModelContext`도 non-`Sendable`이라 Swift 6 strict concurrency·TCA 결정론과 충돌. → **GRDB를 택한다.**

Android 매핑: Room `@Entity` → GRDB record `struct`; `@Dao` → 클라이언트 클로저/쿼리; `RoomDatabase`+migration → `DatabaseQueue`+`DatabaseMigrator`; Room `Flow<List<T>>`(반응형 SSOT) → `ValueObservation.values`(AsyncStream); Repository → TCA `@Dependency` 클라이언트.

```swift
struct TaskItemRecord: Codable, FetchableRecord, MutablePersistableRecord, Identifiable, Sendable {
  var id: Int64?; var content: String; var updatedAt: Date     // ← TaskEntity
}

@DependencyClient
struct TaskItemDatabase: Sendable {                                 // ← TaskDao + Repository
  var observeAll: @Sendable () -> AsyncStream<[TaskItemRecord]> = { .finished }   // Flow<List<TaskEntity>> 대응
  var upsert:     @Sendable (_ task: TaskItemRecord) async throws -> Void
  var delete:     @Sendable (_ id: Int64) async throws -> Void
}

extension TaskItemDatabase: DependencyKey {
  static func make(_ writer: any DatabaseWriter) -> TaskItemDatabase {
    TaskItemDatabase(
      observeAll: {
        AsyncStream(ValueObservation
          .tracking { try TaskItemRecord.order(Column("updatedAt").desc).fetchAll($0) }
          .values(in: writer))     // 스트림당 구독자 1개 — 매 호출 새로 vend
      },
      upsert: { task in var n = task; try await writer.write { try n.save($0) } },
      delete: { id in _ = try await writer.write { try TaskItemRecord.deleteOne($0, key: id) } })
  }
  static var liveValue: TaskItemDatabase { make(try! AppDatabase.makeShared()) }
  static var testValue: TaskItemDatabase {                          // 인메모리·마이그레이션·디스크 무접촉
    let q = try! DatabaseQueue(); try! AppDatabase.migrator.migrate(q); return make(q)
  }
}
```

> **`tasks`는 모바일 공동 확정 DDL이다 — 컬럼이 늘면 GRDB 스키마도 같이 는다.** `remind_at`(알림 시각, UTC ISO-8601 밀리초 TEXT · nullable · null=알림 없음)을 iOS도 대응 마이그레이션으로 **같은 이름·형식·nullable 의미**로 갖는다. `due_date`·`due_time`·`reminder_minutes_before`는 알림 시각이 **아니다** — "할 일을 몇 시에 할지"의 자리이며 AI가 채우므로 알림에 쓰면 사용자가 정하지 않은 시각에 알림이 간다. 쓰기는 `remind_at`+`updated_at`만 바꾸는 부분 update다(`edited_at`은 AI-locked 판별 마커라 건드리지 않는다).

마이그레이션은 GRDB `DatabaseMigrator`(Room 마이그레이션 대응). Writer는 `DatabaseQueue`(직렬·인메모리 가능, "모르겠으면 이것") vs `DatabasePool`(WAL 동시읽기, 인메모리 불가).

**결정:** (A) 자체 GRDB 클라이언트(완전한 `TestStore` 소진 테스트, 코드 多) vs (B) SQLiteData `@FetchAll`(코드 少, Point-Free 축복, 단 fetch된 프로퍼티의 소진 검증 포기). CloudKit 동기화 필요하면 SQLiteData `SyncEngine`(iOS 17+).

---

## 7. 환경설정: DataStore → `@Shared`

```swift
@ObservableState struct State: Equatable {
  @Shared(.appStorage("soundsOn")) var soundsOn = true            // ← Preference DataStore(원시/enum)
  @Shared(.appStorage("theme"))    var theme: AppTheme = .system  // RawRepresentable enum
  @Shared(.fileStorage(.settingsURL)) var advanced: AdvancedSettings = .init()  // 구조체(=Proto DataStore)
}
// 변이(Sharing 2.0): state.$soundsOn.withLock { $0.toggle() }
```

- `.appStorage`(UserDefaults) ≈ Preference DataStore, `.fileStorage`(Codable→파일) ≈ Typed/Proto DataStore, `.inMemory` ≈ 비영속 `MutableStateFlow`.
- 테스트: `defaultAppStorage`의 `testValue`는 실행마다 임시 `UserDefaults`(누수 없음). imperative 접근만 필요하면 `UserDefaultsClient` `@Dependency` 별도.
- **민감정보/토큰은 `@Shared` 대상 아님**(Keychain 아님) → 커스텀 `SharedKey` 필요.
- **토큰 영속:** Android `core:datastore`의 `UserPreferencesDataSource` → iOS 토큰 영속화(세부: `core/datastore/CLAUDE.md`). **iOS 편차:** Keychain(토큰)과 `@Shared`(그 외)는 저장소가 갈려 원자적 clear가 안 된다 — 로그아웃은 토큰을 먼저 비우고, 게이트는 두 값을 함께 읽는다. 세션 Flow는 `distinctUntilChanged()`로 세션 값만 걸러 관찰한다(다른 키 쓰기가 관찰자를 깨우므로). refresh 토큰(유효 **180일**)은 민감정보라 `@Shared`/GRDB가 아닌 **Keychain**(`SharedKey`/`KeychainClient`)에 저장(Android는 평문 DataStore). 세션 store는 1회 하이드레이션이 아니라 **연속 관찰**이 필요하다(§5 배리어, Android `SessionManager`와 형상 1:1). 비민감 메타는 `@Shared(.appStorage)`도 가능. **로그아웃:** 공유 토큰 store를 비우면 관찰 중인 **루트 게이트**(§5)가 스스로 로그인으로 복귀한다 — 전용 컨트롤러 없이 store 관찰 하나로 대칭(Android도 동일 패턴: settings가 clear하면 관찰자가 반응).

---

## 8. 네트워크: Retrofit → 전송 요소 제공자 (URLSession `@Dependency`)

**권장: 순수 URLSession + async/await + Codable**(Alamofire 아님). **`Network` 모듈은 서버와 직접 대화하지 않고 datasource도 없다** — 피처에 주입되는 **공유 전송 요소만** 선언·관리한다(구성된 `Retrofit`의 iOS 대응물). 인터셉터·인증·멀티파트가 많으면 Alamofire를 **같은 전송 경계 뒤에서** 나중에 스왑.

> **에러 계약:** 원격 호출은 **throwing 함수**다(결과 래퍼 없음) — Android 피처 service의 `Response<Dto>`+`checkResponse` 언랩과 대응해, iOS 전송 `send`는 raw `(Data, URLResponse)`를 `throws`로 반환하고 피처가 `checkResponse`로 언랩한다. 오프라인/전송 실패(`URLError` = Android `IOException`)는 공유 계층에서 매핑하지 않고 표준 예외로 전파 — 3계열(HTTP/오프라인/기타)→도메인 에러 번역은 **피처 `Data/`의 단일 지점**(Android `runCatching` 3분기 미러)이 소유한다.

`Network`가 제공하는 것은 **오직 3가지**:

1. **구성된 전송 요소** — 구성된 `Retrofit` 싱글톤의 iOS 대응물: URLSession 위에 baseURL + 공통 헤더 주입 + auth 토큰 부착 + 로깅을 얹은, 주입 가능한 공유 전송. `@Dependency`로 노출(`\.httpClient`), **throwing**. 결과는 raw `(Data, URLResponse)`이고 **비2xx를 실패로 매핑하지 않는다**(상태 판정은 피처가 `checkResponse`로) — 전송/연결 실패(`URLError`)만 그대로 throw.
2. **`checkResponse` throws 언랩 헬퍼 + 에러 타입** — Android `checkResponse`/`HttpResponseException` 미러: 2xx는 body를 반환, 비2xx는 `HttpResponseError`(coarse `HttpResponseStatus` + 정확한 `rawCode` + 요청 `url` + 서버 에러 본문 `errorBody`) throw. 변환 오버로드 포함. 피처별 에러 enum이 구현하는 `HttpErrorType` seam(`type` 키 관례 `api.<feature>.<reason>`) + `matchErrorTypeOrNil`/`isCommonErrorHandling`(401/404/5xx)도 여기서 제공.
3. **`public TokenProvider` seam** — auth seam, 기본 no-op(`nil`=미인증). 실제 auth 소스 생기면 app/피처가 override — non-nil이면 `Authorization: Bearer <token>` 부착.

> **인증 시임:** `Network`는 공개 **`TokenRefresher`**(새 access/refresh 발급)와 내부 **`TokenAuthenticator`**(401→single-flight refresh→재시도·rotation)를 갖는다(실 바인딩: **`:core:auth`**). **iOS 번안:** (a) **요청 어댑터**가 Bearer 부착(=`TokenProvider`) + (b) **401 리트라이어**가 single-flight refresh 후 재시도(=`TokenRefresher`/`TokenAuthenticator`) — 둘 다 `@Dependency` seam으로 전송 경계 뒤에 숨긴다(`HTTPClient.send` 래퍼 또는 `URLProtocol`). **`AUTH_SKIP_HEADER`** 재귀 방지 헤더 1:1 미러(refresh 호출 자체는 Bearer·retry 미적용). single-flight는 Swift `actor`로 `Mutex` 대응. **Google 로그인 편차:** Credential Manager → iOS `GIDSignIn` 또는 `ASWebAuthenticationSession`(같은 'ID 토큰 획득' 역할). 토큰 영속 §7, 게이트 UI §5 참조.

내부 전용(모듈 뒤 은닉): 헤더 주입·auth 부착·로깅 — URLSession `send` 래퍼 / `URLProtocol` / `URLSessionDelegate`로 구현(OkHttp 인터셉터 대응).

```swift
// Network 공개 API — 전송 요소만
public struct HttpResponseError: Error, Sendable {        // ← Android HttpResponseException 미러
  public let status: HttpResponseStatus                   // coarse 분류(미매핑→.unknown)
  public let rawCode: Int                                  // 원본 숫자 코드
  public let url: String?                                  // 실패 요청 URL(로그/디버그)
  public let errorBody: String?                            // 서버 에러 본문 — HttpErrorType 매칭 대상
}

public enum HttpResponseStatus: Int, Sendable {            // ← Android HttpResponseStatus enum 미러
  case ok = 200, created = 201, accepted = 202, noContent = 204
  case badRequest = 400, unauthorized = 401, forbidden = 403, notFound = 404
  case conflict = 409, unprocessableEntity = 422, tooManyRequests = 429
  case internalServerError = 500, badGateway = 502, serviceUnavailable = 503, gatewayTimeout = 504
  case unknown = -1
  public init(code: Int) { self = Self(rawValue: code) ?? .unknown }
}

public protocol HttpErrorType: Sendable {                  // ← 피처 소유 에러 enum seam
  var type: String { get }                                 // 서버 에러 키 — 관례 "api.<feature>.<reason>"
  var errorMsg: String { get }                             // 개발자용 설명(유저 카피는 Presentation 소관)
  var isHandledOnDomain: Bool { get }                      // 피처가 명시 처리하는 항목만 매칭 참여
}
public extension HttpResponseError {                       // ← matchErrorTypeOrNull/isCommonErrorHandling 미러
  func matchErrorTypeOrNil<E: HttpErrorType & CaseIterable>() -> E? {
    E.allCases.first { $0.isHandledOnDomain && $0.type == errorBody }
  }
  var isCommonErrorHandling: Bool { rawCode == 401 || rawCode == 404 || rawCode >= 500 }
}

// 언랩 헬퍼 — Android checkResponse 미러: 2xx→body 반환 / 비2xx→HttpResponseError throw.
public func checkResponse(_ data: Data, _ response: URLResponse) throws -> Data { /* … */ }
public func checkResponse<T>(_ data: Data, _ response: URLResponse,
                             transform: (Data) throws -> T) throws -> T {        // 변환 오버로드
  try transform(checkResponse(data, response))
}

public protocol TokenProvider: Sendable {                // ← Auth 토큰 seam
  func currentToken() async -> String?                   // nil = 미인증
}
public struct NoOpTokenProvider: TokenProvider {         // 기본값(no-op)
  public init() {}
  public func currentToken() async -> String? { nil }
}

// 구성된 공유 전송(Retrofit 대응) — throws, 결과 래퍼 없음
@DependencyClient public struct HTTPClient: Sendable {
  // path는 baseURL 상대, 헤더/auth(Bearer)/로깅은 전송이 적용, raw 응답, URLError는 그대로 throw
  public var send: @Sendable (_ path: String, _ method: String, _ body: Data?) async throws -> (Data, URLResponse)
}
extension HTTPClient: DependencyKey {
  public static var liveValue: HTTPClient {
    let transport = ConfiguredTransport(base: URL(string: "https://api.untangle.app")!,
                                        tokenProvider: NoOpTokenProvider())   // seam(기본 no-op)
    return HTTPClient(send: { try await transport.send(path: $0, method: $1, body: $2) })
  }
}
extension DependencyValues {
  public var httpClient: HTTPClient {
    get { self[HTTPClient.self] }; set { self[HTTPClient.self] = newValue }
  }
}
```

각 **피처**는 자기 `Data/` 폴더에 **own 엔드포인트 서비스 + Codable DTO + DTO→Domain ACL + 예외→도메인 에러 번역**을 소유한다(주입된 전송 사용, **throwing** — 결과 래퍼 없음):

```swift
// feature/Todo/Sources/Todo/Data/TodoRemoteSource.swift
struct TodoDto: Decodable, Sendable { let id: Int64; let title: String; let priority: Int }  // 피처 DTO

struct TodoRemoteSource: Sendable {                       // ← 피처 소유 Retrofit service 대응
  @Dependency(\.httpClient) var http                      // 구성된 전송 주입(baseURL·헤더·auth 내장)
  func fetchTodos() async throws -> [TodoDto] {           // throws — Response<Dto> + checkResponse 언랩 대응
    let (data, response) = try await http.send("/todos", "GET", nil)  // URLError 는 그대로 전파
    return try checkResponse(data, response) { try JSONDecoder().decode([TodoDto].self, from: $0) }
  }
}
// DTO→Domain ACL: TodoDto → Todo(internal, Sources/Todo/Domain/) — 필드 매핑, 생략

// TodoErrorType: String, HttpErrorType, CaseIterable — 피처 소유 에러 enum(관례 "api.todo.duplicate")
// 3계열→도메인 에러 번역 지점(피처 Data/, Android runCatching 3분기 미러):
do { let todos = try await remote.fetchTodos().map(Todo.init(dto:)) /* … */ }
catch let e as HttpResponseError {                         // ① 서버 거절: status·rawCode·errorBody
  if let known: TodoErrorType = e.matchErrorTypeOrNil() { /* 도메인 에러로 번역 */ }
  else if e.isCommonErrorHandling { /* 401/404/5xx 공통 정책 */ }
}
catch is URLError { /* ② 오프라인/전송 — 공유 계층 무매핑, 여기서 번역 */ }
catch { /* ③ 기타(디코딩 버그 등) */ }
```

> 백엔드가 응답을 `data`로 감싸면 그 **피처가 자기 DTO**에 그 형태를 모델링한다 — `Network`에 공통 `NetworkResponse<T>` 성공 래퍼(`.data` 언랩)는 두지 않는다.

**교차 sync:** 여러 피처에 걸친 동기화는 **예정된 `Sync` 모듈**(App → Sync → Network + Database, 미구축)이 소유한다 — Android `:sync` 미러. 피처 단위 원격은 위처럼 각 피처 `Data/`가 직접.

---

## 9. 분석: Firebase Analytics → `AnalyticsClient` `@Dependency`

Android NIA `AnalyticsHelper` + Stub/Firebase `@Binds`의 직접 대응. **2026 사실:** `FirebaseAnalyticsSwift`는 Firebase 11에서 제거됨 → `.analyticsScreen(...)` 포함 모든 Swift API가 **`FirebaseAnalytics`** 모듈에 있음(추가할 SPM product는 그것 하나).

**Android 확정 seam = 메서드 3개** — `logEvent(type, params)` · `setUserId(id)` · `setUserProperty(name, value)`. iOS `AnalyticsClient`도 셋을 모두 갖는다.

```swift
// 인터페이스 모듈(Firebase import 없음) — Analytics 코어
// GA4가 받는 파라미터 값은 String / Int64 / Double 셋뿐(§9-A) → 타입으로 봉인
enum AnalyticsValue: Equatable, Sendable { case string(String), int(Int64), double(Double) }

struct AnalyticsEvent: Equatable, Sendable { var name: String; var parameters: [String: AnalyticsValue] }
@DependencyClient struct AnalyticsClient: Sendable {              // ← 단일 logEvent 인터페이스
  var logEvent: @Sendable (_ e: AnalyticsEvent) -> Void
  var setUserId: @Sendable (_ id: String?) -> Void
  var setUserProperty: @Sendable (_ name: String, _ value: String?) -> Void
}
extension AnalyticsClient: TestDependencyKey {
  static let testValue = Self()                                   // 미구현 → 예기치 못한 호출 시 실패
  static let previewValue = Self(                                 // Stub
    logEvent: { print("[Analytics] \($0.name)") }, setUserId: { _ in }, setUserProperty: { _, _ in })
}
```

```swift
// 구현 모듈(유일하게 Firebase import — Gradle implementation 캡슐화 대응)
import FirebaseAnalytics
extension AnalyticsClient: DependencyKey {                        // ← release @Binds → Firebase
  static let liveValue = Self(
    logEvent:  { Analytics.logEvent($0.name, parameters: $0.parameters.mapValues(\.firebaseValue)) },
    setUserId: { Analytics.setUserID($0) },
    setUserProperty: { Analytics.setUserProperty($1, forName: $0) })  // Firebase는 (value, forName:) 순
}
```

```swift
// UI 모듈 — logXxx 확장 + .trackScreen (Android core:ui AnalyticsExtensions.kt 미러, §11.1 UI → Analytics)
extension AnalyticsEvent {
  static func screenView(_ name: String, class c: String = "View") -> Self {
    .init(name: "screen_view", parameters: ["screen_name": .string(name), "screen_class": .string(c)]) }
}
```

> **편차 — 파라미터 값 타입:** `Map<String, Any?>` → `enum AnalyticsValue`. Android는 `Any?`로 받아 **런타임에** 3종(String/Long/Double)을 걸러내지만, Swift 6 strict concurrency에서 `[String: Any]`는 `Sendable`도 `Equatable`도 아니라 `AnalyticsEvent`가 성립하지 않는다. 허용 값 집합은 동일하고(= wire 계약 1:1) **집행 시점만 런타임→컴파일타임**으로 앞당겨진다. 플랫폼 제약에 의한 편차이며 계약을 좁히거나 넓히지 않는다.

### 9-A. GA4 wire 규칙 — 플랫폼 무관, iOS도 같은 집행 지점이 필요하다

아래 셋은 Untangle의 관례가 아니라 **Firebase SDK/GA4 자체 제약**이다. Android는 `FirebaseAnalyticsHelper`(구현 모듈)에서 집행하므로, iOS도 같은 자리 = `liveValue`(구현 모듈)에서 집행한다.

| 규칙 | 내용 | iOS 집행 |
|---|---|---|
| **값 타입 3종** | 파라미터 값은 `String`·`Long`(Int64)·`Double`만. 그 외는 SDK가 조용히 드롭 | `AnalyticsValue` enum이 타입으로 봉인(위) + `firebaseValue` 변환에서 `NSNumber`/`String`으로 |
| **예약 접두사 금지** | 이벤트명·파라미터명 모두 `firebase_`/`google_`/`ga_`로 시작 불가 — **예외 없음** | `liveValue`에서 검사 후 드롭(+debug assert). 규칙 위반은 SDK가 **거부**한다 |
| **문자열 100자 상한** | 파라미터 문자열 값이 100자를 넘으면 잘린다 | 잘림을 SDK에 맡기지 말고 직접 절단 + **마커를 붙여** 절단 사실이 데이터에 남게 |

> **실측 근거:** 예약 접두사는 문서상 제약이 아니라 SDK가 실제로 거부하는 항목이다. 특히 `firebase_screen`은 **BigQuery export에서 SDK가 만들어 주는 컬럼 이름**이지 클라이언트가 보내는 파라미터명이 아니다 — 클라이언트가 `screen_view`에 실어 보내는 것은 `screen_name`·`screen_class`다. 이 혼동으로 `firebase_screen`을 직접 보내면 이벤트가 통째로 유실된다.

### 9-B. 화면 조회(`screen_view`) — 화면 이름은 코드 심볼이 아니라 고정 문자열

Android는 `TrackScreenViewEvent`(core:ui)로 GA4 표준 `screen_view` 이벤트를 보내고, **화면 이름을 snake_case 고정 문자열로 못박는다**: `home`·`archive`·`settings`·`notification_settings`·`privacy`·`chat`·`chat_onboarding`·`splash`·`login`. NavKey `simpleName`을 쓰지 않는 이유는 **코드 심볼이라 리네임 한 번이 택소노미를 조용히 바꾸기 때문**(과거 데이터와 조인이 끊긴다).

iOS도 동일 문제를 겪는다 — Firebase는 UIKit만 자동 스위즐하므로 **SwiftUI 화면은 자동 `screen_view`가 화면을 구분하지 못한다**(§9의 수동 로깅 근거와 같은 뿌리). 따라서 `.trackScreen(_:)`에 넘기는 이름도 **View 타입명(`String(describing: Self.self)`)이 아니라 위와 같은 고정 문자열**을 쓰고, 양 플랫폼이 위 값 목록을 그대로 공유한다(공유 계약 값 — 한쪽만 바꾸면 대시보드가 갈린다).

**화면추적(`TrackScreenViewEvent` 대응):** 커스텀 modifier로 뷰 레이어에서 Firebase 격리. **이 modifier는 `UI` 모듈이 소유한다**(Android가 `AnalyticsExtensions.kt`를 core:ui에 두는 것의 형상 미러 → §11.1 `UI → Analytics` 셀):

```swift
private struct TrackScreenModifier: ViewModifier {
  let name: String; @Dependency(\.analytics) var analytics
  func body(content: Content) -> some View { content.onAppear { analytics.logEvent(.screenView(name)) } }
}
extension View { func trackScreen(_ n: String) -> some View { modifier(TrackScreenModifier(name: n)) } }
// TodoView().trackScreen("home")   ← 고정 문자열(§9-B). View 타입명 금지
```

**캡슐화:** 인터페이스 모듈은 `Dependencies`만 import, `liveValue`(retroactive conformance)는 `FirebaseAnalytics`를 링크하는 별도 타깃에만 → Gradle `implementation`의 타깃 대응. **debug=Stub 의도 정확 재현:** debug 빌드에서 `prepareDependencies`로 `previewValue`(no-op) 오버라이드.

## 10. 성능: JankStats → (단일 대체 없음)

**iOS엔 JankStats처럼 실시간·프레임별·프로덕션 콜백이 하나로 없다.** 4개로 나뉜다:

| 도구 | 역할 | JankStats 대비 |
|------|------|----------------|
| **MetricKit** (`MXMetricManager`) | 프로덕션 집계. `MXAnimationMetric.scrollHitchTimeRatio`(ms/s) = "구간당 jank" 개념 대응 | 정확하지만 **~하루 1회 집계**(실시간 아님). 앱 실행/응답성/종료/진단도 |
| **Firebase Performance** | 자동 slow(>16ms)/frozen(>700ms) 프레임, 화면별 | 가장 턴키. 단 **60Hz 가정** → ProMotion 왜곡. 이미 Firebase 사용 중 |
| **CADisplayLink** | 유일한 실시간 프로덕션 프레임 신호 | 실시간이지만 집계/업로드는 직접(JankStats가 공짜로 주던 것) |
| **Instruments** | 개발용: Animation Hitches / Time Profiler / SwiftUI instrument | 개발 시점만 |

`OSSignposter`(iOS 15+)로 커스텀 구간(todo 로드, chat 전송) 마킹 = JankStats 커스텀 상태 주석 대응. Sentry는 실제 리프레시레이트 감지(120Hz 정확)라는 대안.

**결정:** 대부분 앱은 **MetricKit(무료·정확·일일) + Firebase Perf(자동 slow/frozen)**로 충분. 실시간 프레임이 꼭 필요하면 CADisplayLink 모니터를 **debug 또는 샘플%**로 게이트(`.main`만, 백그라운드 중지). 두 지표축(hitch ms/s vs slow/frozen frame %)을 리포팅에서 화해시킬 것.

> **연구 교정 2건:** (1) MetricKit엔 `hangTimeRatio` 없음 → `histogrammedApplicationHangTime`(히스토그램). (2) `FirebaseAnalyticsSwift` 없음(Firebase 11 제거) → `FirebaseAnalytics`.

---

## 11. 의존성 계약 (iOS 판)

Android 계약을 그대로 이식한다. **방향: `App → Feature/* → Core/*`**, `Feature ↛ Feature`, `Core ↛ Feature/App`.

### 11.1 매트릭스 (소비 행 → 생산 열, ✓=허용)

| 소비 \ 생산 | Common | DesignSystem | UI | Navigation | Analytics | Preferences | Database | Network |
|---|---|---|---|---|---|---|---|---|
| Common | — | | | | | | | |
| DesignSystem | | — | | | | | | |
| UI | ✓ | ✓ | — | | ✓ | | | |
| Navigation | | | | — | | | | |
| Analytics | | | | | — | | | |
| Preferences | ✓ | | | | | — | | |
| Database | ✓ | | | | | | — | |
| Network | ✓ | | | | | | | — |
| Chat | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Todo | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| App | ✓ | ✓ | ✓ | ✓ | ✓ | | | |

- 도메인은 각 피처(Chat/Todo) `Domain/` 소유 — 공유 `Model` 모듈 없음(#23). App은 조립 전용이라 데이터 계층(Database/Preferences/Network)은 feature 통해 전이만(+ Chat·Todo 2피처 직접 의존).
- **`Domain/`(Model·UseCase·Repository 프로토콜)은 `Common`을 의존하지 않는다(Android §1.7 미러 — 타깃 경계가 아니라 폴더 경계라 강제되지 않는다).** `Common`의 순수 유틸(예: 논리적 하루)이 필요한 계산은 `Data/Repository/` 구현이 맡고 `Domain/`은 결과(도메인 타입·`Bool` 등)만 받는다 — **화면 입력·표시용 변환**(피커가 고른 벽시계 시각 → `Date`, 저장 `Date` → 화면 시각)은 `Presentation/`이 소유한다.
- `Network`/`Database`는 `Common`에만 의존(전송 요소·영속 요소; 공유 도메인 없음). 피처(Chat/Todo)가 `Database`/`Network`를 직접 주입받아 자기 `Data/`에서 조합.
- **feature↛feature 유지 장치:** feature 간 이동은 `Navigation`의 `AppRoute` **값**으로만(§5의 delegate→AppFeature 라우팅). 어떤 feature도 다른 feature를 import하지 않는다.
- **`UI → Analytics`(Android #191 미러):** Compose 계측 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)이 `core:ui`에 살아 `AnalyticsHelper` 타입을 core:ui public API에 올리므로 Android가 이 셀을 열었다. iOS 대응물은 `.trackScreen(_:)` modifier + `AnalyticsEvent.screenView` 확장(§9·§9-B)이 `UI` 모듈에 살고 `AnalyticsClient`/`AnalyticsEvent`는 `Analytics` 모듈에 남는 형상 — 그래서 `UI`가 `Analytics`를 의존한다. **방향·순환 안전:** Core→Core 하강이라 `Core ↛ Feature/App` 불변이고, `Analytics`는 프로젝트 의존이 **0**인 그래프의 sink라(행 전체가 빈칸) 어떤 모듈이 의존해도 사이클이 불가능 — Tuist 그래프 검증(§11.2 1번)도 이를 자동 확인한다.
- **예정 `Sync` 모듈:** 교차 피처 동기화는 `Sync`(App → Sync → Network + Database, 미구축)가 소유 — Android `:sync` 미러.
- **`Notification` 모듈(Android #313 미러):** 로컬 알림 예약·재동기화는 `Notification`(App → Notification → Database + Common + Analytics — 마지막은 Android #315에서 실선언)이 소유 — Android `feature:notification` 미러이고, 화면이 없어 Route·NavKey를 갖지 않는 피처다. **feature를 import하지 않는다**(`tasks` 레코드만 읽는다) · **역방향도 없다**(`TodoFeature`는 이 타깃을 의존하지 않고 알림의 존재도 모른다). 예약 트리거 구성은 플랫폼 제약으로 갈리지만(§1.2) **경계·의존 방향은 1:1**이다. 게시·탭 계측 이벤트 택소노미(`reminder_shown`·`reminder_opened`)도 이 타깃이 소유하고 **App에 공개하는 것은 탭 발화 하나**다(알림 응답을 받는 자리가 App 계층이기 때문). 게시 직전 재검사·제목 계약·이벤트 키의 1:1과 그 플랫폼 편차는 §1.2.

> **편차(#69 기록): Gradle `api`/`implementation` 구분은 Swift에 대응물이 없다.** Android는 `core:ui`가 `api(projects.core.analytics)`로 선언해 `AnalyticsHelper`를 **전이 노출**하고, 그 덕에 core:ui 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)을 쓰는 소비자는 좌표를 따로 선언하지 않아도 된다. (`:app`은 `AnalyticsHelper`·`SessionRecorder`를 컴포지션 루트에서 직접 주입받아 좌표를 **명시 선언**하므로 이 편차의 실질 간극은 좁다 — 양쪽 다 App이 Analytics를 선언한다.) Swift/SPM엔 이 "전이 재수출"이 없다 — 공식 수단은 언더스코어 API `@_exported import`뿐이라 채택하지 않는다. **iOS 번안:** `App`이 `Analytics`를 **명시 선언**한다. 이는 매트릭스가 이미 허용하는 셀(`App → Analytics` = ✓)이라 **계약은 1:1로 유지**되고, 달라지는 것은 *선언 방식*(Android=전이 노출 / iOS=명시 선언) 하나뿐이다. 즉 **의존 그래프의 편차가 아니라 빌드 시스템 표현력의 편차**다. `@_exported import`로 Android 형상(전이 노출)까지 흉내내는 쪽이 형상 1:1엔 더 가깝지만, 언더스코어 API는 Swift 진화 보증 밖이고 §19 "탈출을 싸게 유지하는 가드레일"에 반해 채택하지 않았다.
>
> **부기(형상 판단):** 계측 확장을 `Analytics`가 아니라 `UI`에 두는 Android의 이유는 "계측 seam을 compose-free로 유지"인데, iOS에서 SwiftUI는 OS SDK라 그 기술적 압력이 약하다(`Analytics` 모듈이 SwiftUI를 import해도 비용이 거의 없다). 그럼에도 **정본 형상을 따라 `UI`에 둔다**(#69 — 정본 형상이 상대 플랫폼 관례에 우선). 이는 플랫폼 제약에 의한 편차가 아니라 **의도적 형상 미러**이므로 편차로 기록하지 않는다.

### 11.2 계약 강제(3중 방어)

1. **타입드 팩토리(예방):** `Module.feature`는 `coreDeps`만 받고 `feature` 파라미터가 없음 → 불법 엣지가 **표현 불가**. Tuist가 생성 시 그래프 검증(사이클/불법 거부).
2. **CI 게이트(탐지):** `tuist inspect dependencies --only implicit`(선언 안 된 import 발견 시 non-zero exit). 단 `#if` 뒤 import는 못 봄.
3. **SwiftLint 커스텀 룰(벨트+멜빵):** 경로별 금지 import 정규식(`severity: error`). Tuist 없어도 동작.

```yaml
# .swiftlint.yml
custom_rules:
  feature_no_cross_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["feature/.*/Sources/.*"]
    message: "Feature ↛ Feature (App→Feature→Core 만)"; severity: error
  core_no_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["core/.*/Sources/.*"]
    message: "Core ↛ Feature"; severity: error
```

### 11.3 가시성 (vertical slice)

- **모듈 = 1타깃 + 내부 폴더**(`Sources/Todo/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Remote/{DTO,Service,DataSource}, DI, Repository}}`, TEA-258·§1.4) 권장 — Kotlin 패키지 레이아웃과 동일. 폴더는 경계 아님(내부에서 `internal` 상호 참조 자유). **진입점(`TodoView`+`@Reducer TodoFeature`)만 `public`**, 나머지(Domain·Data(Remote·Repository) 전부, 도메인 타입 포함) `internal`. 로컬 datasource는 `Database`(core) 클라이언트를 `@Dependency`로 주입하고, `data/di`(Android에선 `remote/`·`repository/`의 형제)는 iOS에서도 `Data/DI/` 폴더(형제)에 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩으로 대응(Repository 구현(impl factory)은 `Data/Repository/`). Chat은 `Domain/`+`Data/Repository/`만·`Data/Remote/` 유보(백엔드 미정).
- 더 엄격히 가려면 **TMA 다중 타깃**(`TodoInterface`/`Todo`/`TodoTesting`) + `package` 접근수준(Swift 5.9+, "같은 패키지 내 공유, 밖에선 은닉"). 컴파일 격리까지 얻지만 의식(ceremony) 증가.
- TCA 특성상 `State`/`Action`은 App이 합성하려면 `public`이어야 함 — 단 `State` **필드**는 최대한 `internal`/`package`로.

---

## 12. 제안 디렉토리 구조

```
UntangleiOS/
├─ Tuist/
│  ├─ Package.swift                      # 외부 버전 단일 출처(§2.2)
│  └─ ProjectDescriptionHelpers/
│     ├─ Module.swift                    # convention plugin 대응(§2.1)
│     └─ Modules.swift                   # Core/Feature enum(계약 소스)
├─ mise.toml                             # Tuist/Swift 툴체인 핀
├─ .swiftlint.yml                        # 계약 강제(§11.2)
├─ Workspace.swift
├─ App/                                  # composition root(AppFeature/AppView/UntangleApp)
│  └─ Sources/App/ ...
├─ core/
│  ├─ Common/      Sources/Common/
│  ├─ DesignSystem/Sources/DesignSystem/
│  ├─ UI/          Sources/UI/
│  ├─ Navigation/  Sources/Navigation/   # AppRoute 값 타입
│  ├─ Analytics/   Sources/Analytics/    # 인터페이스 + Firebase 구현 타깃
│  ├─ Preferences/ Sources/Preferences/
│  ├─ Database/    Sources/Database/     # GRDB TaskItemRecord/AppDatabase/TaskItemDatabase
│  └─ Network/     Sources/Network/      # 전송 요소: HTTPClient/checkResponse/HttpResponseError/TokenProvider
└─ feature/                                  # 피처 내부 폴더(TEA-258·§1.4): Presentation + Domain/{Model,UseCase,Repository} + Data/{Remote/{DTO,Service,DataSource}, DI, Repository(구현)}
   ├─ Chat/  Sources/Chat/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Repository}}/  Tests/     # Data/Remote/ 유보(백엔드 미정)
   └─ Todo/  Sources/Todo/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Remote/{DTO,Service,DataSource}, DI, Repository}}/  Tests/
        # local datasource=Database(core) 클라이언트 @Dependency 주입 · data/di=Data/DI/(DependencyValues 등록 + DependencyKey.liveValue 바인딩) · Repository 구현(impl factory)은 Data/Repository/
```

각 모듈 `Project.swift`는 `Module.feature(...)`/`Module.core(...)` 한 줄. `.xcodeproj`는 **커밋하지 않음**(`tuist generate`로 생성).

---

## 16. 버전 핀 (2026-07 검증)

| 패키지 | 버전 | 비고 |
|--------|------|------|
| swift-composable-architecture | **1.26.0** | 2.0은 beta preview만; 1.26 stable 위에 구축 |
| swift-dependencies | **1.14.1** | TCA에 번들·재노출 |
| swift-sharing | **2.9.0** | `@Shared`(TCA 1.17.1에서 분리) |
| swift-navigation | 2.10.2 | — |
| GRDB.swift | **7.11.1** | Swift 6.1+/Xcode 16.3+, iOS 13+ |
| SQLiteData | 1.0 | GRDB+sharing+StructuredQueries 포함, CloudKit iOS 17+ |
| firebase-ios-sdk | **12.15.0** | Xcode 26.2+, iOS 15+ 배포타깃, SPM(`-ObjC`), CocoaPods 2026-10 sunset |
| Alamofire | 5.12.0 | 선택 |
