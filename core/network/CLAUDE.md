# :core:network — 공유 전송 ELEMENTS(Retrofit+OkHttp+kotlinx.serialization)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
Untangle 피처들이 **주입받아 쓰는 공유 전송 element만** 선언·관리한다. 이 모듈은 **서버와 직접 통신하지 않는다** — "무엇을 어떤 엔드포인트로 요청/조합할지"는 각 피처가 자기 `data/`에서 소유한다. 여기가 제공하는 것은 설정 완료된 `Retrofit`(공유 OkHttp 스택 + 인터셉터[Header/Auth] + `ApiResult` 에러 CallAdapter + `Json`)뿐이다. **네트워크 DataSource·공통 성공 래퍼·공유 DTO는 없다.**

## 여기 두는 것
- `ApiResult<T>` (public) — 한 번의 HTTP 호출 결과 sealed 계층. `Success(data: T)` / `Error.Http(code, body)` / `Error.Offline` / `Error.Unknown(throwable)`. 피처가 자기 서비스 시그니처(`suspend fun ...: ApiResult<FeatureDto>`)에서 직접 참조 → **public**
- `TokenProvider` (public, `fun interface`) — Auth seam. **non-suspend**(동기 OkHttp `Interceptor`에서 `runBlocking` 없이 읽기). 기본은 내부 no-op(`NoOpTokenProvider`, null 반환)로 바인딩 → app/피처가 나중에 override
- `ApiResultCallAdapterFactory` (internal) — `suspend fun ...: ApiResult<T>`를 어댑트하는 Retrofit CallAdapter. 2xx→`Success(body)`, 비2xx→`Error.Http`, `IOException`→`Offline`, 그 외→`Unknown`. 절대 throw하지 않음(합성 200 `Response`로 래핑해 suspend await가 값으로 재개)
- `interceptor/HeaderInterceptor`, `interceptor/AuthInterceptor` (internal) — 공통 헤더 / `Authorization: Bearer <token>`
- `di/NetworkModule`(internal) — `@Singleton`으로 `Json` + `Call.Factory`(OkHttp) + **설정 완료된 `Retrofit`** 제공. `TokenProviderModule`이 `TokenProvider`→`NoOpTokenProvider` @Binds

## 여기 두지 않는 것
- **네트워크 DataSource / `*NetworkDataSource` 인터페이스** → 없음(폐기). 각 피처가 자기 Retrofit 서비스 인터페이스를 소유
- **공통 성공 래퍼(공유 `data` 엔벨로프)·`.data` 언랩** → 없음. `ApiResult.Success`는 피처 DTO를 직접 담는다. 백엔드가 `data`로 감싸면 그 피처가 자기 DTO에 모델링
- **공유 DTO(`Network*`)** → 없음. DTO는 각 피처 `data/` 소유
- **DTO↔domain 매핑(ACL)** → 소비자 피처 `data/`의 Repository 소유. 도메인 타입은 각 피처 `domain/` 소유(#23, 공유 `core:model` 없음)
- baseUrl/엔드포인트 오케스트레이션 → 피처 `data/`

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `core:common`. 라이브러리: retrofit-core, retrofit-kotlinx-serialization, okhttp-bom/core, logging-interceptor, kotlinx-serialization-json
- 금지: `core:database`/`datastore`/`ui`/`navigation`/`analytics`, 모든 `feature:*`·`app` (core↛상위)
- **피처는 core:network를 직접 의존** — 자기 `data/`에서 주입된 `Retrofit`으로 `retrofit.create(FeatureApi::class.java)` 해 서비스를 만들고 호출. 실제 사용 시 그 피처 build에 `projects.core.network` + 자기 `retrofit`(서비스 선언용)을 추가. 현재 소비자 없음(retrofit은 `implementation` 유지, NIA style)

## 관례
- 공개 API는 `ApiResult` + `TokenProvider` + 주입 가능한 `Retrofit`뿐. 인터셉터·CallAdapter 팩토리·`Json`·`NoOpTokenProvider`는 전부 `internal`
- `Json { ignoreUnknownKeys = true }`, `asConverterFactory("application/json".toMediaType())`
- `Retrofit`은 `dagger.Lazy<Call.Factory>`로 지연 빌드(`.callFactory { lazy.get().newCall(it) }`) → OkHttp가 첫 요청에서만 생성(메인스레드 초기화 회피)
- `HttpLoggingInterceptor` level은 `BuildConfig.DEBUG` 게이트(BODY/NONE) — 그래서 `buildConfig = true`
- 피처 서비스 예시: `@GET("todos") suspend fun getTodos(): ApiResult<List<TodoDto>>`

## 현재 구현 상태 (스캐폴딩 — 백엔드 계약 미확정)
- baseUrl은 `https://example.com/` placeholder → 계약 확정 시 `BuildConfig.BACKEND_URL`(local.properties)로 교체 예정
- `TokenProvider`는 no-op 기본 바인딩. 실제 auth 소스 생기면 override
- 소비자 피처 없음 → 이 모듈은 element만 노출하고 빌드만 보장

## 관련 모듈
- `feature:*` `data/` — **소비자.** 주입된 `Retrofit`으로 자기 서비스(`ApiResult<FeatureDto>`)·DTO·매퍼(DTO→domain)를 소유. core:database DAO(local)·core:datastore(prefs)와 조합
- **`:sync` (예정, 별도 PR)** — 교차/공통 sync API를 소유할 모듈. 배선: `app → :sync → core:network + core:database`. sync API는 `:sync`에 격리, Room=SSOT(피처는 Room을 관찰). 이 모듈은 그 전송 element를 그대로 제공
