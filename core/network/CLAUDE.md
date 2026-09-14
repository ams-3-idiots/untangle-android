# :core:network — 공유 전송 ELEMENTS(Retrofit+OkHttp+kotlinx.serialization)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
Untangle 피처들이 **주입받아 쓰는 공유 전송 element만** 선언·관리한다. 이 모듈은 **서버와 직접 통신하지 않는다** — "무엇을 어떤 엔드포인트로 요청/조합할지"는 각 피처가 자기 `data/remote/`(service·dto·datasource)에서 소유한다(계약 §4·§4-D). 여기가 제공하는 것은 설정 완료된 `Retrofit`(공유 OkHttp 스택 + 인터셉터[Header/Auth] + `Json`) + **응답 언랩 헬퍼 `checkResponse`** + **에러 타입(`error/` 패키지)**이다. **CallAdapter는 없다**(TEA-250, AndroidArchi 방식 도입) — 피처 service는 `Response<T>`를 반환하고, 실패는 `checkResponse`가 던지는 예외로 전파된다. **네트워크 DataSource·공통 성공 래퍼·공유 DTO는 없다.**

## 여기 두는 것
- `checkResponse(response)` / `checkResponse(response) { body -> ... }` (public, top-level, `ResponseUnwrapper.kt`) — Retrofit `Response<T>` 언랩 헬퍼. 2xx+body→body 반환(변환 람다 오버로드는 매핑까지), 2xx+null body→`IllegalStateException`, 비2xx→**`HttpResponseException` throw**. AndroidArchi `BaseRemoteDataSource.checkResponse` 번안(Untangle은 base 클래스 상속 문화가 없어 top-level 함수)
- `error/HttpResponseException` (public) — 비2xx의 단일 실패 타입: `status`(enum)·`rawCode`(정확한 코드)·`errorRequestUrl`, 에러 본문은 `cause?.message`로 운반
- `error/HttpResponseStatus` (public enum) — 주요 HTTP 코드 + `Unknown(-1)`, `create(code)` 팩토리 + `httpCodeOrNull()` 확장(`null`·`Unknown` → null, 로그에 코드를 실을 때 -1이 새지 않게)
- `error/CommonErrorHandling.kt` (public) — `isCommonErrorHandling()`(401/404/5xx 공통 정책 신호). **에러 본문 해석은 여기 없다** — 서버 에러 키를 도메인 반응으로 번역해야 하면 그 피처가 본문을 자기 포맷(예: RFC7807 `type`)으로 파싱한다(2026-08-07: `HttpErrorType` seam + `matchErrorTypeOrNull` 제거 — 유일 구현체였던 `LoginErrorType`이 본문 **전문**과 키를 완전 일치 비교하는 매처라 JSON 본문에선 발화하지 못했다)
- `TokenProvider` (public, `fun interface`) — Auth seam(`token(): String?`). **non-suspend**(동기 OkHttp `Interceptor`에서 `runBlocking` 없이 읽기). Auth 인터셉터가 매 요청에서 읽어 non-null이면 `Authorization: Bearer <token>` 부착(null=미인증). **기본 바인딩 없음** — `:core:auth`가 실제 구현을 항상 제공(2026-08-07 이전엔 `feature:login`). buildType별 `TokenProviderModule`(debug=`DebugTokenProvider` `TEST_KEY` 부트스트랩 / release=`NoOpTokenProvider`)은 실 인증 도입으로 **폐기**(#120 → #113, 이중 바인딩 방지). 전체 Hilt 그래프는 `@HiltAndroidApp` app(= core:auth 포함)에서 검증 — 이 모듈은 라이브러리로 단독 컴파일됨
- `TokenRefresher` (public, `fun interface`) — Refresh seam(`refresh(staleAccessToken: String?): String?`). **non-suspend**(OkHttp `Authenticator`가 네트워킹 디스패처에서 **메인스레드 밖** 동기 실행 → 블로킹 허용). 내부 `TokenAuthenticator`가 `401` 시 호출해 새 토큰을 받아 재시도, `null` 반환 = 포기(세션 이미 클리어 → 강제 재로그인). **기본 바인딩 없음** — `:core:auth`가 `TokenProvider`와 함께 제공
- `AUTH_SKIP_HEADER` (public, top-level `const val` = `"X-Untangle-Auth-Skip"`, `AuthHeaders.kt`) — 재귀 방지 sentinel. auth 엔드포인트(익명 발급/토큰 갱신) 요청이 이 헤더를 달면 `AuthInterceptor`가 미인증으로 내보내고(sentinel은 **남긴다**), `TokenAuthenticator`는 이 헤더가 달린 401엔 refresh를 **건너뛴다**(refresh 실패를 또 refresh하는 무한 재귀 차단 — `:core:auth`의 refresh는 mutex를 쥐고 블로킹하므로 재귀=데드락). 서버 미도달은 `AuthSkipStripInterceptor`가 담당. 부착은 그 요청을 소유한 모듈 몫(`:core:auth`의 `auth/guest`·`auth/refresh` service)
- `interceptor/HeaderInterceptor`, `interceptor/AuthInterceptor` (internal) — 공통 헤더 / `Authorization: Bearer <token>`(+ `AUTH_SKIP_HEADER` 요청은 미인증 통과)
- `interceptor/AuthSkipStripInterceptor` (internal) — `AUTH_SKIP_HEADER`를 wire 직전에 제거. **network interceptor로만 설치한다**(`.addNetworkInterceptor`) — application interceptor 자리에서 지우면 그 아래 `RetryAndFollowUpInterceptor`가 `TokenAuthenticator`에 넘기는 `response.request`에도 sentinel이 없어 재귀 가드가 발화하지 못한다. 이 배치 불변식은 `AuthChainTest`가 고정
- `interceptor/TokenAuthenticator` (internal, `okhttp3.Authenticator` 구현) — 반응형 401 핸들러. `TokenRefresher` seam에 위임해 새 토큰으로 요청 1회 재시도(메인스레드 밖 블로킹 허용). 재귀/재시도 폭주 방지 2중 가드: ① 요청이 `AUTH_SKIP_HEADER`를 달면 refresh 스킵 ② `priorResponse` 존재(이미 1회 재시도) 시 포기. `refresher.refresh(...)==null`도 포기(세션 클리어 → 강제 재로그인). OkHttp 빌더에 `.authenticator(...)`로 설치(인터셉터 체인과 별개 축). **재시도 요청의 Authorization 헤더는 Authenticator가 직접 세팅한다** — `AuthInterceptor`는 application interceptor라 Authenticator가 만든 follow-up 요청에는 다시 실행되지 않는다(맡기면 재시도가 옛 토큰으로 나간다)
- `di/NetworkModule`(internal) — `@Singleton`으로 `Json` + `Authenticator`(= `TokenAuthenticator`) + `Call.Factory`(= `buildUntangleOkHttpClient`, internal top-level 단일 구성 지점이라 테스트가 같은 인터셉터 순서를 탄다) + **설정 완료된 `Retrofit`**(baseUrl=`BuildConfig.BASE_URL`, CallAdapter 없음) 제공. `TokenProvider`/`TokenRefresher` 기본 바인딩 없음(no-op·debug 부트스트랩 폐기 — `:core:auth`가 항상 제공)

## 여기 두지 않는 것
- **CallAdapter / 결과 래퍼 타입(`ApiResult` 류)** → 없음(TEA-250 폐기). 실패는 예외로 전파: 비2xx=`HttpResponseException`(checkResponse가 throw), **오프라인/전송 실패=`IOException`이 suspend 호출에서 표준 예외로 그대로 전파**(여기서 매핑하지 않음), 그 외(역직렬화 등)=해당 예외. 구분은 피처 Repository가 `runCatching`으로 수행
- **네트워크 DataSource / `*NetworkDataSource` 인터페이스** → 없음(폐기). 각 피처가 자기 Retrofit 서비스 인터페이스를 소유
- **공통 성공 래퍼(공유 `data` 엔벨로프)·`.data` 언랩** → 없음. `checkResponse`는 피처 DTO를 직접 반환한다. 백엔드가 `data`로 감싸면 그 피처가 자기 DTO에 모델링
- **공유 DTO(`Network*`)·에러 본문 파싱** → 없음. DTO도 에러 본문 스키마도 각 피처 소유(`cause?.message`는 원문 그대로 전달만)
- **DTO↔domain 매핑(ACL)** → 소비자 피처 `data/remote/`(dto 매퍼)·**예외→도메인 에러 번역** → 피처 `data/repository/`의 Repository 구현(`runCatching` 단일 지점). 도메인 타입은 각 피처 `domain/model` 소유(#23, 공유 `core:model` 없음)
- baseUrl/엔드포인트 오케스트레이션 → 피처 `data/remote/`

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `core:common`. 라이브러리: retrofit-core, retrofit-kotlinx-serialization, okhttp-bom/core, logging-interceptor, kotlinx-serialization-json
- 금지: `core:database`/`datastore`/`ui`/`navigation`/`analytics`, 모든 `feature:*`·`app` (core↛상위)
- **피처는 core:network를 직접 의존** — 자기 `data/di`의 `ServiceModule`이 주입된 `Retrofit`으로 `retrofit.create(FeatureApi::class.java)` 해 서비스를 만들고, `data/remote/datasource`의 RemoteDataSource가 호출·`checkResponse` 언랩. 실제 사용 시 그 피처 build에 `projects.core.network` + 자기 `retrofit`(서비스 선언용)을 추가. (retrofit은 `implementation` 유지, NIA style)

## 관례
- 공개 API는 `checkResponse`(3 오버로드: `Response<T>`→T·변환 람다·**`Response<Unit>`→Unit[204 No Content, #120]**) + `error/`(HttpResponseException·HttpResponseStatus·httpCodeOrNull·isCommonErrorHandling) + `TokenProvider` + `TokenRefresher` + `AUTH_SKIP_HEADER` + 주입 가능한 `Retrofit`뿐. 인터셉터(`AuthInterceptor`·`HeaderInterceptor`·`TokenAuthenticator`)·`Json`은 전부 `internal`
- `Json { ignoreUnknownKeys = true }`, `asConverterFactory("application/json".toMediaType())`. **naming strategy 없음 — DTO 프로퍼티명이 곧 wire 키다**(`@SerialName` 없는 프로퍼티 리네임 = wire 계약 변경. 전 피처 DTO 공통 함정).
- `Retrofit`은 `dagger.Lazy<Call.Factory>`로 지연 빌드(`.callFactory { lazy.get().newCall(it) }`) → OkHttp가 첫 요청에서만 생성(메인스레드 초기화 회피)
- `HttpLoggingInterceptor` level은 `BuildConfig.DEBUG` 게이트(BODY/NONE) — 그래서 `buildConfig = true`
- 피처 서비스 예시: `@GET("todos") suspend fun getTodos(): Response<List<TodoDto>>` → `data/remote/datasource`의 RemoteDataSource가 `checkResponse(service.getTodos())`로 언랩(실패 시 throw, 그대로 전파) → `data/repository/`의 `runCatching`이 `HttpResponseException`/`IOException`/기타를 구분·번역(단일 지점)

## 현재 구현 상태 (실 백엔드 배선 #120 + 실 인증 #113)
- baseUrl = **`BuildConfig.BASE_URL`** — `defaultConfig`의 단일 `buildConfigField`라 **모든 variant가 같은 주소**를 쓴다. flavor 분리(#255)가 가른 것은 Firebase 프로젝트뿐이고 REST 백엔드는 가르지 않았다 — **dev 빌드도 운영 백엔드(`api.gbstudio.kr`)와 통신하므로** dev APK로 하는 QA는 운영 데이터를 그대로 바꾼다. `build.gradle.kts`가 root `local.properties`의 `BASE_URL`(예: `https://api.gbstudio.kr/api/v1/`, `/api/v1/`까지 포함)을 읽어 노출. local.properties 값은 이미 따옴표 포함 리터럴 → `buildConfigField` verbatim(재-따옴표 금지). 부재 시 폴백 기본값. **피처 service는 앞슬래시 없는 상대경로**(`@POST("reports")` → `<base>/api/v1/reports`)
- `TokenProvider`/`TokenRefresher`는 이 모듈이 기본 바인딩을 두지 않음 — `:core:auth`가 실 바인딩을 항상 제공(no-op 기본·debug `TEST_KEY` 부트스트랩 모두 폐기, Hilt 중복 바인딩 방지). 401 반응형 refresh·rotation·강제 재로그인은 `TokenAuthenticator`(내부)가 담당
- **`BuildConfig.TEST_KEY` 제거(#113)** — 소비자였던 `DebugTokenProvider`가 실 Google 로그인으로 대체되며 debug 인증도 실 로그인 경로를 탄다
- OkHttp timeout 상향(AI 엔드포인트 대응): connect15/read60/write30/call60s
- `HttpResponseStatus`에 422·429·503(+400/401/403/404/500 등) 이미 포함 — #120 서버 코드 커버(추가 없음). `isCommonErrorHandling`(401/404/5xx)은 429·422를 피처 도메인 처리로 남김
- 계약: `_workspace/contracts/core-network-api.md`
- 이 모듈은 전송 element만 노출하고 라이브러리로 단독 컴파일됨(전체 그래프 검증은 app)

## 관련 모듈
- `:core:auth` — `TokenProvider`/`TokenRefresher` seam의 **실 바인더**. 이 모듈은 seam만 정의하고 기본 바인딩을 두지 않는다.
- `feature:*` `data/remote/`·`data/repository/` — **소비자.** `data/remote/`가 주입된 `Retrofit`으로 자기 서비스(`Response<FeatureDto>` 반환)·DTO·매퍼(DTO→domain)·RemoteDataSource(`checkResponse` 언랩)를 소유하고, `data/repository/`가 `runCatching`으로 예외(HttpResponseException/IOException/기타)를 피처 도메인 에러로 번역(단일 지점) + core:database DAO(local)·core:datastore(prefs)와 조합
- **`:sync` (예정, 별도 PR)** — 교차/공통 sync API를 소유할 모듈. 배선: `app → :sync → core:network + core:database`. sync API는 `:sync`에 격리, Room=SSOT(피처는 Room을 관찰). 이 모듈은 그 전송 element를 그대로 제공
