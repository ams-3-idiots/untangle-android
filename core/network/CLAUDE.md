# :core:network — 공유 전송 ELEMENTS(Retrofit+OkHttp+kotlinx.serialization)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
Untangle 피처들이 **주입받아 쓰는 공유 전송 element만** 선언·관리한다. 이 모듈은 **서버와 직접 통신하지 않는다** — "무엇을 어떤 엔드포인트로 요청/조합할지"는 각 피처가 자기 `data/`에서 소유한다. 여기가 제공하는 것은 설정 완료된 `Retrofit`(공유 OkHttp 스택 + 인터셉터[Header/Auth] + `Json`) + **응답 언랩 헬퍼 `checkResponse`** + **에러 타입(`error/` 패키지)**이다. **CallAdapter는 없다**(TEA-250, AndroidArchi 방식 도입) — 피처 service는 `Response<T>`를 반환하고, 실패는 `checkResponse`가 던지는 예외로 전파된다. **네트워크 DataSource·공통 성공 래퍼·공유 DTO는 없다.**

## 여기 두는 것
- `checkResponse(response)` / `checkResponse(response) { body -> ... }` (public, top-level, `ResponseUnwrapper.kt`) — Retrofit `Response<T>` 언랩 헬퍼. 2xx+body→body 반환(변환 람다 오버로드는 매핑까지), 2xx+null body→`IllegalStateException`, 비2xx→**`HttpResponseException` throw**. AndroidArchi `BaseRemoteDataSource.checkResponse` 번안(Untangle은 base 클래스 상속 문화가 없어 top-level 함수)
- `error/HttpResponseException` (public) — 비2xx의 단일 실패 타입: `status`(enum)·`rawCode`(정확한 코드)·`errorRequestUrl`, 에러 본문은 `cause?.message`로 운반
- `error/HttpResponseStatus` (public enum) — 주요 HTTP 코드 + `Unknown(-1)`, `create(code)` 팩토리
- `error/HttpErrorType` (public interface) — **피처 소유 에러 enum**의 계약(`type`(관례 `api.<feature>.<reason>`)·`errorMsg`·`isHandledOnDomain`). 공유 에러 enum은 없음 — seam만 공유
- `error/ErrorParser.kt` (public) — `HttpResponseException.matchErrorTypeOrNull<E>()`(에러 본문↔피처 ErrorType enum 매칭, AndroidArchi `handlingErrorOnUseCase` 번안·중립 명명) + `isCommonErrorHandling()`(401/404/5xx 공통 정책 신호)
- `TokenProvider` (public, `fun interface`) — Auth seam. **non-suspend**(동기 OkHttp `Interceptor`에서 `runBlocking` 없이 읽기). 기본은 내부 no-op(`NoOpTokenProvider`, null 반환)로 바인딩 → app/피처가 나중에 override
- `interceptor/HeaderInterceptor`, `interceptor/AuthInterceptor` (internal) — 공통 헤더 / `Authorization: Bearer <token>`
- `di/NetworkModule`(internal) — `@Singleton`으로 `Json` + `Call.Factory`(OkHttp) + **설정 완료된 `Retrofit`** 제공(CallAdapter 등록 없음). `TokenProviderModule`이 `TokenProvider`→`NoOpTokenProvider` @Binds

## 여기 두지 않는 것
- **CallAdapter / 결과 래퍼 타입(`ApiResult` 류)** → 없음(TEA-250 폐기). 실패는 예외로 전파: 비2xx=`HttpResponseException`(checkResponse가 throw), **오프라인/전송 실패=`IOException`이 suspend 호출에서 표준 예외로 그대로 전파**(여기서 매핑하지 않음), 그 외(역직렬화 등)=해당 예외. 구분은 피처 Repository가 `runCatching`으로 수행
- **네트워크 DataSource / `*NetworkDataSource` 인터페이스** → 없음(폐기). 각 피처가 자기 Retrofit 서비스 인터페이스를 소유
- **공통 성공 래퍼(공유 `data` 엔벨로프)·`.data` 언랩** → 없음. `checkResponse`는 피처 DTO를 직접 반환한다. 백엔드가 `data`로 감싸면 그 피처가 자기 DTO에 모델링
- **공유 DTO(`Network*`)·공유 에러 enum** → 없음. DTO·`HttpErrorType` 구현 enum은 각 피처 소유
- **DTO↔domain 매핑(ACL)·예외→도메인 에러 번역** → 소비자 피처 `data/`의 Repository 소유. 도메인 타입은 각 피처 `domain/` 소유(#23, 공유 `core:model` 없음)
- baseUrl/엔드포인트 오케스트레이션 → 피처 `data/`

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `core:common`. 라이브러리: retrofit-core, retrofit-kotlinx-serialization, okhttp-bom/core, logging-interceptor, kotlinx-serialization-json
- 금지: `core:database`/`datastore`/`ui`/`navigation`/`analytics`, 모든 `feature:*`·`app` (core↛상위)
- **피처는 core:network를 직접 의존** — 자기 `data/`에서 주입된 `Retrofit`으로 `retrofit.create(FeatureApi::class.java)` 해 서비스를 만들고 호출. 실제 사용 시 그 피처 build에 `projects.core.network` + 자기 `retrofit`(서비스 선언용)을 추가. 현재 소비자 없음(retrofit은 `implementation` 유지, NIA style)

## 관례
- 공개 API는 `checkResponse`(2 오버로드) + `error/`(HttpResponseException·HttpResponseStatus·HttpErrorType·matchErrorTypeOrNull·isCommonErrorHandling) + `TokenProvider` + 주입 가능한 `Retrofit`뿐. 인터셉터·`Json`·`NoOpTokenProvider`는 전부 `internal`
- `Json { ignoreUnknownKeys = true }`, `asConverterFactory("application/json".toMediaType())`
- `Retrofit`은 `dagger.Lazy<Call.Factory>`로 지연 빌드(`.callFactory { lazy.get().newCall(it) }`) → OkHttp가 첫 요청에서만 생성(메인스레드 초기화 회피)
- `HttpLoggingInterceptor` level은 `BuildConfig.DEBUG` 게이트(BODY/NONE) — 그래서 `buildConfig = true`
- 피처 서비스 예시: `@GET("todos") suspend fun getTodos(): Response<List<TodoDto>>` → data 레이어에서 `checkResponse(service.getTodos())`로 언랩(실패 시 throw, `runCatching`으로 `HttpResponseException`/`IOException`/기타 구분)

## 현재 구현 상태 (스캐폴딩 — 백엔드 계약 미확정)
- baseUrl은 `https://example.com/` placeholder → 계약 확정 시 `BuildConfig.BACKEND_URL`(local.properties)로 교체 예정
- `TokenProvider`는 no-op 기본 바인딩. 실제 auth 소스 생기면 override
- 소비자 피처 없음 → 이 모듈은 element만 노출하고 빌드만 보장

## 관련 모듈
- `feature:*` `data/` — **소비자.** 주입된 `Retrofit`으로 자기 서비스(`Response<FeatureDto>` 반환)·DTO·매퍼(DTO→domain)를 소유하고, `checkResponse`로 언랩 + `runCatching`으로 예외(HttpResponseException/IOException/기타)를 피처 도메인 에러로 번역. core:database DAO(local)·core:datastore(prefs)와 조합
- **`:sync` (예정, 별도 PR)** — 교차/공통 sync API를 소유할 모듈. 배선: `app → :sync → core:network + core:database`. sync API는 `:sync`에 격리, Room=SSOT(피처는 Room을 관찰). 이 모듈은 그 전송 element를 그대로 제공
