---
name: core-module-scaffold
description: "Untangle의 core 모듈(common, designsystem, ui, navigation, analytics, database, datastore, network, data)을 스캐폴딩/구현하는 절차. android library convention plugin 적용, 패키지 구조, Hilt 모듈, Room/Retrofit/DataStore 설정, 공통 API(Repository) 설계 규칙을 담는다. **공유 도메인 모델 모듈(core:model)은 제거됨(#23) — 도메인은 피처 domain/ 소유.** core 모듈을 만들거나 데이터/네트워크/저장소 계층을 구현할 때 사용."
---

# Core Module Scaffold — core 모듈 구현 절차

`core-foundation-engineer`와 `core-data-engineer`가 따르는 절차. 시작 전 `module-dependency-contract` 스킬과 `_workspace/contracts/gradle-contracts.md`를 Read한다.

## 확정 범위 (중요)
**확정된 것은 모듈 구조·의존성 규칙·기술 스택뿐.** 도메인 데이터 모델(Item 필드, enum 값)과 Repository API의 *구체*는 미확정이다. 아래 모듈별 지침에 나오는 타입/메서드는 전부 **컴파일 가능한 최소 placeholder 예시**일 뿐 확정이 아니다. 구조(Room/Retrofit/DataStore 배선, Hilt provides, ACL 패턴)는 세우되, 도메인 형태는 최소 골격으로 두고 제품 스펙 확정 시 채운다.

## 공통 절차 (모든 core 모듈)
1. 디렉토리: `core/{name}/`
2. `core/{name}/build.gradle.kts` — 적합한 convention plugin 한 줄 + §contract가 허용한 의존성만:
   ```kotlin
   plugins { id("untangle.android.library") }   // 또는 .compose / hilt / room 추가
   android { namespace = "com.untangle.core.{name}" }
   dependencies { implementation(projects.core.common) /* 허용된 것만 */ }
   ```
3. 패키지 루트: `core/{name}/src/main/kotlin/com/untangle/core/{name}/`
4. Hilt를 쓰면 `untangle.android.hilt` 적용 + `@Module @InstallIn(SingletonComponent::class)` 제공자 작성.
5. **공개 표면을 최소화**한다 — 외부가 쓸 인터페이스/타입만 public.

### 공개 표면 규칙 (2026-08-08 — #245에서 전부 어긋났던 것들)

> 넷 다 이 스킬에 **규칙이 없어서** 우연히 지켜지거나 어긋났다. 새 요소를 만들기 전에 `justify-or-remove` 스킬로 근거를 세워라.

- **인터페이스는 교체 축이 실재할 때만 만든다.** 구현이 하나뿐이고 buildType·flavor 변형도 없으면 **구체 클래스**로 둔다. `core:analytics`의 `event/{api,impl}`(#230)·`replay/{api,impl}` 분리는 **벤더 교체(Firebase/Clarity↔Stub)** 가 근거지 core 모듈의 일반 관례가 아니다 — 그 축이 없는 모듈이 따라 하면 이름만 늘어난다(`core:auth`가 그렇게 만들었다가 접었다).
- **위임만 하는 어댑터를 두지 않는다.** 어떤 클래스가 다른 모듈의 seam(`TokenProvider` 등)을 채운다면 **그 클래스가 직접 구현**한다. 어댑터가 정당한 유일한 경우는 "그 seam 타입을 **공개 표면에서 떼어내야** 할 때"다 — public 타입의 상위 타입으로 얹으면 그걸 컴파일하는 모든 소비자 클래스패스에 그 모듈이 올라온다.
- **생성자·`init {}`에서 관찰을 걸거나 코루틴을 띄우지 않는다.** 그러면 "누가 이 싱글턴을 먼저 주입하느냐"에 시작 시점이 달리고, 아무도 주입하지 않으면 아예 돌지 않는다. **명시적 `start()`(멱등)** 로 빼고 **컴포지션 루트가 부른다**.
- **그 모듈이 몰라도 되는 것을 알지 않는다.** "여기가 그 변화를 관찰하는 유일한 지점"은 *관찰*의 근거지 *그 일을 대신 해줄* 근거가 아니다 — **값만 노출(`StateFlow`)하고 배선은 컴포지션 루트**로 올린다(`core:auth`가 GA4·Clarity를 직접 부르다 걷어낸 사례).

## 모듈별 구현 지침

### 도메인 모델 (공유 `core:model` 없음 — #23)
- **공유 도메인 타입 모듈(`core:model`)은 제거됐다.** 도메인/모델의 공통화가 결합도를 키우므로 폐기(Principle A). 도메인은 각 피처가 자기 `domain/` 패키지에 `internal`로 소유한다(피처끼리 강제 공유하지 않음, 계약 §1.5). **core 모듈은 도메인 타입 버킷을 만들지 않는다.**
- 정말 여러 피처가 공유해야 하는 도메인(예: User)만 `core`/`common`이 아니라 `:feature:<name>:common:domain` 스코프 서브모듈로(제한적 접근). 도메인 타입은 순수 유지(android 의존 회피); 직렬화가 필요하면 `@Serializable`(kotlinx), 시간 타입이 필요하면 `kotlinx.datetime.Instant`. 배치 규칙은 `feature-module-scaffold` 스킬 참조.

### core:common (`untangle.android.library`)
- 경량 MVI base (DPlay-Android 이식 + AndroidArchi reducer 도입, 패키지 `com.untangle.core.common.base`, [#71]):
  ```kotlin
  sealed interface BaseContract { interface State; interface Intent; interface ReducerEvent; interface SideEffect }
  abstract class BaseViewModel<STATE: BaseContract.State, INTENT: BaseContract.Intent, EVENT: BaseContract.ReducerEvent, SIDE_EFFECT: BaseContract.SideEffect>(initialState: STATE): ViewModel() {
    val uiState: StateFlow<STATE>       // dispatch(event)→reduce로만 갱신
    val sideEffect: Flow<SIDE_EFFECT>   // setSideEffect로 일회성 방출(Channel)
    abstract fun handleIntent(intent: INTENT)                     // 피처가 override (public 진입점) — 인텐트를 dispatch/setSideEffect로 라우팅
    protected abstract fun reduce(state: STATE, event: EVENT): STATE  // 순수 함수 — 상태 전이의 유일한 선언 장소(부수효과 금지)
    protected fun dispatch(event: EVENT)                          // 상태 변이의 유일한 경로: _uiState.update { reduce(it, event) }
    protected fun setSideEffect(effect: SIDE_EFFECT)
  }
  ```
  - **상태 변이는 `dispatch(event)` → `reduce` 한 경로뿐.** collector·코루틴 콜백에서 `uiState`를 직접 update 하지 않는다. 피처는 `XxxContract`에 nested `sealed interface Event : BaseContract.ReducerEvent`(과거형 사실 명명 — HomeLoaded·SheetOpened)를 두고 ViewModel이 `reduce`를 override 한다.
- `Result`/`Outcome` 래퍼, `DispatcherProvider`(io/default/main), 공용 확장. lifecycle 의존만, compose 의존 금지(가벼움 유지).

### core:designsystem (`untangle.android.library.compose`)
- 다른 core에 의존하지 않는다(순수 디자인). `UntangleTheme`, 색/타이포/모양, atom 컴포넌트(Button/Card/TextField/Chip). 미니멀·저인지부하 기조.

### core:ui (`untangle.android.library.compose`)
- designsystem+common 의존(공유 도메인 모델 없음, #23). 여러 피처가 공유하는 stateful 컴포넌트(`UntangleDetailSheet`·`UntangleCheckRow`·`UntangleEmptyState` 등). 한 피처 전용이면 여기 두지 말 것.

### core:navigation (`untangle.android.library`)
- 내부 의존 0(+nav3 runtime, serialization; 공유 도메인 모델 없음, #23). 피처 간 이동 목적지를 `NavKey`로 정의:
  ```kotlin
  @Serializable data class ChatRoute(val itemId: String) : NavKey
  @Serializable data object TodoRoute : NavKey
  ```
- 실제 화면 등록(entryProvider)은 각 피처가, 조립은 app이 한다. 여기엔 키 정의만.

### core:analytics (`untangle.android.library` + hilt)
- 신호 도메인별 `event`/`crash`/`replay` × `{api,impl}` + `di`(#230). **`impl/`엔 public 심볼이 0**이라 폴더가 곧 가시성 경계다. 이 분리의 근거는 **벤더 교체**이며 — 그 축이 없는 모듈은 따라 하지 않는다(위 공개 표면 규칙). 교체 축은 신호 도메인마다 다르다: `event`/`crash`는 **buildType**(`src/debug`=Stub·`src/release`=Firebase, `@Binds`), `replay`는 **flavor**(`src/dev`=`StubSessionRecorder`·`src/prod`=`ClaritySessionRecorder`, `@Binds`) — Clarity SDK 자체를 dev APK에서 빼기 위해 flavor 축을 쓴다(#257).

### core:datastore (`untangle.android.library` + hilt)
- Preference DataStore 배선. `Flow`로 노출, Hilt provides. common 의존(공유 도메인 모델 없음, #23). **진짜 공유(세션/인증) prefs만 최소한** 둔다 — 피처 전용 prefs는 각 피처 `data/`가 소유(계약 §3-A, Principle B). 로그아웃 일괄 clear는 계정 수명을 공유하는 키를 한 파일에 모아 `clear()` 한 번으로 끝낸다(계약 §3-A).

### core:database (`untangle.android.library` + room + hilt)
- Room 배선: `UntangleDatabase` + 최소 placeholder Entity/DAO(Flow 반환). common 의존. 공유 도메인 모델이 없으므로(#23) Entity↔도메인 매핑은 이 모듈이 아니라 소비자 피처 `data/repository/`의 Repository 구현이 자기 `domain/model` 타입으로 수행(계약 §4 — DAO는 그 Repository에 주입되는 local datasource) — 이 모듈은 Entity/DAO만 노출. Hilt로 DB/DAO 제공. 실제 스키마는 제품 스펙 확정 시.

### core:network (`untangle.android.library` + hilt + serialization)
- **전송 요소만** 배선(#25·TEA-250 — 서버와 직접 대화하지 않음): 구성된 `Retrofit` 싱글톤(baseUrl + OkHttp 인터셉터[Header/Auth seam/logging] + kotlinx `Converter`, CallAdapter 없음) + 공개 top-level `checkResponse` 언랩 헬퍼(2xx+body→body, 비2xx→`HttpResponseException` throw; 변환 람다 오버로드 포함) + 공개 `error/` 패키지(`HttpResponseException`·`HttpResponseStatus`·`isCommonErrorHandling`) + 공개 `TokenProvider` seam(기본 no-op @Binds). 오프라인(`IOException`)은 매핑하지 않고 표준 예외로 전파.
- 공유 API 인터페이스·DTO·결과 래퍼(`ApiResult` 류)는 **두지 않는다** — service interface(`Response<Dto>` 반환)·DTO·ACL 매핑·예외→도메인 에러 번역은 소비자 피처 `data/` 소유(`api-dto-code-gen` 스킬 참조). 구체 엔드포인트(동기화·AI 등)는 백엔드 계약 확정 시 피처가 정의.

### ~~core:data~~ — **제거됨(TEA-239)**
공유 Repository 계층은 없다. 피처가 자기 `data/repository/`에서 datasource(core:database DAO · core:network Retrofit으로 만든 피처 소유 service · core:datastore)를 **직접 조합**한다(계약 §1.6). 같은 데이터 접근이 2개 이상 피처에서 중복되기 시작하면 그때 재도입 신호.
- **오프라인 우선(아키텍처 의도)**: 읽기는 Room `Flow` 반환(반응형 단일 진실 공급원), 쓰기는 로컬 즉시 커밋 후 sync 큐잉. 이 원칙은 유지하되 구체 메서드는 미확정.
- Repository 공개 메서드가 피처와의 핵심 계약이다. **메서드 시그니처는 제품 스펙 확정 시 정의** — 지금은 최소 placeholder(예: `observeItems(): Flow<List<Item>>` 정도)만 두고, 피처가 필요로 할 때 합의하여 추가.
- Hilt `@Binds`로 인터페이스↔구현 바인딩.

## 마치고
- 구현한 공개 API를 contracts 파일에 기록:
  - foundation 엔지니어 → `_workspace/contracts/core-foundation-api.md`(도메인 타입, MVI base, NavKey, designsystem 진입점)
  - data 엔지니어 → `_workspace/contracts/core-data-api.md`(Repository 메서드, UntangleApi, 서버리스 DTO 가정)
- 해당 core 모듈 `compileDevDebugKotlin`이 통과하는지 확인(가능 시). 실패하면 카탈로그/convention 문제는 `gradle-architect`에 요청.

## 함정
- 피처가 쓸 것을 `internal`로 막지 말 것(공개해야 할 Repository 인터페이스는 public).
- 반대로 구현 디테일(DAO, DTO, Mapper)은 `internal`로 가둘 것 — 피처는 Repository만 본다.
- **service interface 이름은 `*Service`다** — `*Api` 금지(형제 4피처가 전부 `*Service`인데 `feature:login`만 `LoginApi`로 갈렸었다, #245). 제공자 이름도 대상이 가리키는 것과 일치시킨다(`providesAuthApi`가 login service를 제공하고 있었다).
- (구) 공유 `core:model` 모듈은 제거됨(#23) — core 모듈에 도메인 타입 버킷을 다시 만들지 말 것. 도메인은 피처 `domain/` 소유(순수 유지, android 의존 회피).
