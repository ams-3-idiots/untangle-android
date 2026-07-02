# :core:network — 서버리스 전송 계층(Retrofit+OkHttp+kotlinx.serialization) + DTO

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
Untangle 자체 서버리스 백엔드의 **전송 계층**만 책임진다(HTTP client·Auth·baseUrl·직렬화). NIA식 3중 구조로 공개 `UntangleNetworkDataSource`(suspend) 하나만 밖으로 내보내고, Retrofit `*Api`와 응답 래퍼는 모듈 안에 가둔다. `UntangleNetworkDataSource`는 이 모듈이 제공하는 **remote datasource**다 — 소비자는 이것을 조합하는 **피처 `data/` 패키지의 Repository**다. **AI(분류/구체화/분해/우선순위)·동기화 호출도 특별대우 없이 여기 전송으로만 존재**하고, "무엇을 요청/조합할지"는 소비자(피처 `data/` 패키지의 Repository) 몫이다.

## 여기 두는 것
- `UntangleNetworkDataSource` (public 인터페이스 = 이 모듈이 제공하는 **remote datasource**, 유일한 외부 노출 타입)
- `retrofit/RetrofitUntangleNetwork.kt` — **private** `RetrofitUntangleApi`(@GET/@POST + @Query) + internal 구현체(응답 `.data` 언랩)
- `demo/DemoUntangleNetworkDataSource` — 인메모리 가짜 데이터소스(기본 미바인딩)
- `model/Network*` DTO(`@Serializable`) + `NetworkResponse<T>(data)` 제네릭 래퍼
- `di/NetworkModule`(Json + Call.Factory 제공), `di/DataSourceModule`(@Binds 교체)

## 여기 두지 않는 것
- **DTO↔domain 매핑(`asExternalModel` 등)** → 소비자 **피처 `data/` 패키지의 Repository**가 소유(ACL 경계는 거기 한 곳)
- 도메인 모델(`Task`/`Item`/enum) → **소비자 피처 `domain/`이 소유**(#23, 공유 `core:model` 없음) / Room Entity → `core:database`
- 공유 Repository·offline-first sync 정책 → 현재 없음(YAGNI; 여러 피처가 겹치면 그때 `core:data` 재도입)
- "이 화면이 뭘 요청할지" 오케스트레이션 → 피처 `data/` 패키지의 **Repository**(이 remote datasource를 local DAO·prefs와 함께 조합)

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `core:common` (매트릭스 §2와 일치, #23로 `core:model` 제거). 라이브러리: retrofit-core, retrofit-kotlinx-serialization, okhttp-bom/core, logging-interceptor, kotlinx-serialization-json
- 금지: `core:database`/`datastore`/`ui`/`navigation`/`analytics`, 모든 `feature:*`·`app` (core↛상위). kotlinx.datetime은 계약상 허용이나 현재 미사용
- **피처는 core:network를 직접 의존 가능** — 자기 `data/` 패키지의 **Repository**가 이 remote datasource를 주입받아 호출(실제 사용 시 그 피처 build에 `projects.core.network` 추가). 현재는 피처가 placeholder라 미선언

## 관례
- 구현체·`RetrofitUntangleApi`·DTO·DI 모듈 전부 `internal`/private, 공개 API는 `UntangleNetworkDataSource`뿐
- DI는 **`Json`과 `Call.Factory`만 @Provides** — Retrofit/OkHttpClient는 그래프 미노출. Retrofit은 구현체에서 `dagger.Lazy<Call.Factory>`로 지연 빌드(메인스레드 초기화 회피)
- `Json { ignoreUnknownKeys = true }`, `asConverterFactory("application/json".toMediaType())`
- `HttpLoggingInterceptor` level은 `BuildConfig.DEBUG` 게이트(BODY/NONE) — 그래서 `buildConfig = true`
- demo↔prod 교체는 build flavor 대신 **BuildConfig 게이트 / debug `@TestInstallIn`**로

## 현재 구현 상태 (스캐폴딩 — 백엔드 계약 미확정)
- `getItems()` = placeholder 엔드포인트, `NetworkItem`은 가정 DTO
- baseUrl은 `https://example.com/` 하드코딩 → 계약 확정 시 `BuildConfig.BACKEND_URL`(local.properties)로 교체 예정
- Auth 인터셉터 TODO. 백엔드 확정 시 이 모듈 전송부 + 피처 `data/` 매퍼만 손대면 됨

## 관련 모듈
- `feature:*` `data/` — **소비자.** 이 패키지의 **Repository**가 `UntangleNetworkDataSource`(remote datasource)를 core:database DAO(local)·core:datastore(prefs)와 함께 조합하고 DTO→domain 매핑을 수행(공유 Repository 계층 없음). 도메인 타입은 각 피처 `domain/` 소유(#23, `core:model` 없음)
- `:core:analytics` — 서버리스 배치 전송이 필요하면 전송 계층 공유 논의(analytics-engineer)
