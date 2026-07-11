# :core:network — 공유 전송 ELEMENTS(Retrofit+OkHttp+kotlinx.serialization)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
Untangle 피처들이 **주입받아 쓰는 공유 전송 element만** 선언·관리한다. 이 모듈은 **서버와 직접 통신하지 않는다** — "무엇을 어떤 엔드포인트로 요청/조합할지"는 각 피처가 자기 `data/remote/`(service·dto·datasource)에서 소유한다(계약 §4·§4-D). 여기가 제공하는 것은 설정 완료된 `Retrofit`(공유 OkHttp 스택 + 인터셉터[Header/Auth] + `Json`) + **응답 언랩 헬퍼 `checkResponse`** + **에러 타입(`error/` 패키지)**이다. **CallAdapter는 없다**(TEA-250, AndroidArchi 방식 도입) — 피처 service는 `Response<T>`를 반환하고, 실패는 `checkResponse`가 던지는 예외로 전파된다. **네트워크 DataSource·공통 성공 래퍼·공유 DTO는 없다.**

## 여기 두는 것
- `checkResponse(response)` / `checkResponse(response) { body -> ... }` (public, top-level, `ResponseUnwrapper.kt`) — Retrofit `Response<T>` 언랩 헬퍼. 2xx+body→body 반환(변환 람다 오버로드는 매핑까지), 2xx+null body→`IllegalStateException`, 비2xx→**`HttpResponseException` throw**. AndroidArchi `BaseRemoteDataSource.checkResponse` 번안(Untangle은 base 클래스 상속 문화가 없어 top-level 함수)
- `error/HttpResponseException` (public) — 비2xx의 단일 실패 타입: `status`(enum)·`rawCode`(정확한 코드)·`errorRequestUrl`, 에러 본문은 `cause?.message`로 운반
- `error/HttpResponseStatus` (public enum) — 주요 HTTP 코드 + `Unknown(-1)`, `create(code)` 팩토리
- `error/HttpErrorType` (public interface) — **피처 소유 에러 enum**의 계약(`type`(관례 `api.<feature>.<reason>`)·`errorMsg`·`isHandledOnDomain`). 공유 에러 enum은 없음 — seam만 공유
- `error/ErrorParser.kt` (public) — `HttpResponseException.matchErrorTypeOrNull<E>()`(에러 본문↔피처 ErrorType enum 매칭, AndroidArchi `handlingErrorOnUseCase` 번안·중립 명명) + `isCommonErrorHandling()`(401/404/5xx 공통 정책 신호)
- `TokenProvider` (public, `fun interface`) — Auth seam(`token(): String?`). **non-suspend**(동기 OkHttp `Interceptor`에서 `runBlocking` 없이 읽기). Auth 인터셉터가 매 요청에서 읽어 non-null이면 `Authorization: Bearer <token>` 부착(null=미인증). **기본 바인딩 없음** — `feature:auth`가 실제 구현을 항상 제공(로그인 필수 피처). 전체 Hilt 그래프는 `@HiltAndroidApp` app(= feature:auth 포함)에서 검증 — 이 모듈은 라이브러리로 단독 컴파일됨
- `TokenRefresher` (public, `fun interface`) — Refresh seam(`refresh(staleAccessToken: String?): String?`). **non-suspend**(OkHttp `Authenticator`가 네트워킹 디스패처에서 **메인스레드 밖** 동기 실행 → 블로킹 허용). 내부 `TokenAuthenticator`가 `401` 시 호출해 새 토큰을 받아 재시도, `null` 반환 = 포기(세션 이미 클리어 → 강제 재로그인). **기본 바인딩 없음** — `feature:auth`가 `TokenProvider`와 함께 제공
- `AUTH_SKIP_HEADER` (public, top-level `const val` = `"X-Untangle-Auth-Skip"`, `AuthHeaders.kt`) — 재귀 방지 sentinel. auth 엔드포인트(로그인/토큰 갱신) 요청이 이 헤더를 달면 `AuthInterceptor`가 **헤더를 제거**하고 미인증으로 내보내며(서버에 sentinel 미도달), `TokenAuthenticator`는 이 헤더가 달린 401엔 refresh를 **건너뛴다**(refresh 실패를 또 refresh하는 무한 재귀 차단). 부착은 `feature:auth` 몫(자기 login/refresh service의 per-request 헤더)
- `mock/MockFixture` (public, main) — **debug 전용 mock 전송 요소의 등록 seam** [TEA-256]. 피처가 Hilt multibinding(`@Provides @IntoSet` → `Set<MockFixture>`)으로 가짜 응답(method·path·statusCode·bodyJson·delayMillis)을 등록하면 debug 소스셋 전용 `MockInterceptor`가 응대한다. 개발용 — **제품 계약 아님.** 규약은 아래 "Mock 전송 요소" 절
- `interceptor/HeaderInterceptor`, `interceptor/AuthInterceptor` (internal) — 공통 헤더 / `Authorization: Bearer <token>`(+ `AUTH_SKIP_HEADER` 처리: sentinel 제거·미인증 통과)
- `interceptor/TokenAuthenticator` (internal, `okhttp3.Authenticator` 구현) — 반응형 401 핸들러. `TokenRefresher` seam에 위임해 새 토큰으로 요청 1회 재시도(메인스레드 밖 블로킹 허용). 재귀/재시도 폭주 방지 2중 가드: ① 요청이 `AUTH_SKIP_HEADER`를 달면 refresh 스킵 ② `priorResponse` 존재(이미 1회 재시도) 시 포기. `refresher.refresh(...)==null`도 포기(세션 클리어 → 강제 재로그인). OkHttp 빌더에 `.authenticator(...)`로 설치(인터셉터 체인과 별개 축)
- `src/debug/.../mock/MockInterceptor`, `mock/MockTransportModule` (internal, **debug 소스셋 전용**) — fixture 매칭 시 조작된 응답을 돌려주는 가짜 서버 + `@MockTransport Set<Interceptor>`에의 `@IntoSet` 기여. release엔 파일 자체가 없다
- `di/NetworkModule`(internal) — `@Singleton`으로 `Json` + `Authenticator`(= `TokenAuthenticator`) + `Call.Factory`(OkHttp, `.authenticator(...)` 설치) + **설정 완료된 `Retrofit`** 제공(CallAdapter 등록 없음). `TokenProvider`/`TokenRefresher` 기본 바인딩 없음(no-op 폐기 — `feature:auth`가 항상 제공). `MockSeamModule`이 `Set<MockFixture>`·`@MockTransport Set<Interceptor>`를 `@Multibinds` 빈 세트 기본값으로 선언(main엔 BuildConfig 분기·mock 클래스 참조 없음)

## 여기 두지 않는 것
- **CallAdapter / 결과 래퍼 타입(`ApiResult` 류)** → 없음(TEA-250 폐기). 실패는 예외로 전파: 비2xx=`HttpResponseException`(checkResponse가 throw), **오프라인/전송 실패=`IOException`이 suspend 호출에서 표준 예외로 그대로 전파**(여기서 매핑하지 않음), 그 외(역직렬화 등)=해당 예외. 구분은 피처 Repository가 `runCatching`으로 수행
- **네트워크 DataSource / `*NetworkDataSource` 인터페이스** → 없음(폐기). 각 피처가 자기 Retrofit 서비스 인터페이스를 소유
- **공통 성공 래퍼(공유 `data` 엔벨로프)·`.data` 언랩** → 없음. `checkResponse`는 피처 DTO를 직접 반환한다. 백엔드가 `data`로 감싸면 그 피처가 자기 DTO에 모델링
- **공유 DTO(`Network*`)·공유 에러 enum** → 없음. DTO·`HttpErrorType` 구현 enum은 각 피처 소유
- **DTO↔domain 매핑(ACL)** → 소비자 피처 `data/remote/`(dto 매퍼)·**예외→도메인 에러 번역** → 피처 `data/repository/`의 Repository 구현(`runCatching` 단일 지점). 도메인 타입은 각 피처 `domain/model` 소유(#23, 공유 `core:model` 없음)
- baseUrl/엔드포인트 오케스트레이션 → 피처 `data/remote/`

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `core:common`. 라이브러리: retrofit-core, retrofit-kotlinx-serialization, okhttp-bom/core, logging-interceptor, kotlinx-serialization-json
- 금지: `core:database`/`datastore`/`ui`/`navigation`/`analytics`, 모든 `feature:*`·`app` (core↛상위)
- **피처는 core:network를 직접 의존** — 자기 `data/di`의 `ServiceModule`이 주입된 `Retrofit`으로 `retrofit.create(FeatureApi::class.java)` 해 서비스를 만들고, `data/remote/datasource`의 RemoteDataSource가 호출·`checkResponse` 언랩. 실제 사용 시 그 피처 build에 `projects.core.network` + 자기 `retrofit`(서비스 선언용)을 추가. (retrofit은 `implementation` 유지, NIA style)

## Mock 전송 요소 — debug 전용 가짜 서버 [TEA-256]
실 서버가 없는 동안 TEA-250 파이프라인(피처 service `Response<Dto>` → `checkResponse` → `runCatching` 번역)을 실제로 돌려보기 위한 **개발용 교보재**다. **제품 계약이 아니다** — 백엔드 확정 시 fixture만 지우면 되고 피처 service/DTO/Repository는 불변.

- **등록(피처 몫):** 피처 `data/di` 모듈에서 `@Provides @IntoSet fun f(): MockFixture = MockFixture(path = "/todos", bodyJson = """...""")` (여러 개면 `@ElementsIntoSet`도 가능). import: `com.untangle.core.network.mock.MockFixture`. **피처 `data/di`의 `src/debug` 소스셋 권장**(release에 fixture 데이터도 안 남음; main에 둬도 동작상 안전 — release엔 소비자 `MockInterceptor`가 없어 inert data)
- **매칭:** method(대소문자 무시, 기본 `"GET"`) + URL encoded path(**쿼리 제외**, 선행 `/` 포함 — `@GET("todos")` → `"/todos"`). 동일 (method, path) 중복 등록 금지(multibinding 순서 비보장). `statusCode = 4xx/5xx` fixture로 에러 경로(`HttpResponseException` → 피처 도메인 에러 번역) 리허설 가능, `delayMillis`로 지연/로딩 상태 시뮬레이션
- **미매칭 = 실서버 시도:** `chain.proceed`로 실 네트워크로 나간다 — baseUrl이 placeholder(`https://example.com/`)라 실패하므로, mock-only 단계에선 데모가 두드리는 모든 엔드포인트에 fixture가 필요하다
- **체인 위치:** Header → Auth → logging → **Mock(최내곽)**. Header/Auth 뒤라 mock도 실서버와 동일한 최종 장식된 요청을 받고, logging **안쪽**이라 `HttpLoggingInterceptor`가 mock 교환도 실제처럼 찍는다(mock이 logging 바깥이면 매칭 시 short-circuit 되어 로그가 아예 안 남는다). 근거 KDoc: `NetworkModule.providesOkHttpCallFactory`·`MockInterceptor`
- **release 안전성:** `MockInterceptor`+`MockTransportModule`은 `src/debug` 전용(release 미러 불필요 — jank의 @Binds 쌍과 달리 `@Multibinds` 빈 세트 기본값이 곧 release 동작). main `NetworkModule`은 `@MockTransport Set<Interceptor>`를 주입받아 체인에 추가할 뿐 — release 아티팩트엔 mock 클래스 부재, 전송 무개입
- **관찰:** logcat 태그 `UntangleMock`(요청당 HIT/MISS 한 줄) + okhttp BODY 로그(mock 응답 본문 포함 전체 교환) — 로그가 파이프라인 이해의 교보재다

## 관례
- 공개 API는 `checkResponse`(2 오버로드) + `error/`(HttpResponseException·HttpResponseStatus·HttpErrorType·matchErrorTypeOrNull·isCommonErrorHandling) + `TokenProvider` + `TokenRefresher` + `AUTH_SKIP_HEADER` + 주입 가능한 `Retrofit` + `mock/MockFixture`(debug 전용 seam, TEA-256)뿐. 인터셉터(`AuthInterceptor`·`HeaderInterceptor`·`TokenAuthenticator`)·`Json`·`MockInterceptor`는 전부 `internal`
- `Json { ignoreUnknownKeys = true }`, `asConverterFactory("application/json".toMediaType())`
- `Retrofit`은 `dagger.Lazy<Call.Factory>`로 지연 빌드(`.callFactory { lazy.get().newCall(it) }`) → OkHttp가 첫 요청에서만 생성(메인스레드 초기화 회피)
- `HttpLoggingInterceptor` level은 `BuildConfig.DEBUG` 게이트(BODY/NONE) — 그래서 `buildConfig = true`
- 피처 서비스 예시: `@GET("todos") suspend fun getTodos(): Response<List<TodoDto>>` → `data/remote/datasource`의 RemoteDataSource가 `checkResponse(service.getTodos())`로 언랩(실패 시 throw, 그대로 전파) → `data/repository/`의 `runCatching`이 `HttpResponseException`/`IOException`/기타를 구분·번역(단일 지점)

## 현재 구현 상태 (스캐폴딩 — 백엔드 계약 미확정)
- baseUrl은 `https://example.com/` placeholder → 계약 확정 시 `BuildConfig.BACKEND_URL`(local.properties)로 교체 예정(실 백엔드 URL은 외부 사용자 선행 조건)
- `TokenProvider`/`TokenRefresher`는 이 모듈이 기본 바인딩을 두지 않음 — 로그인이 필수 피처가 되어 `feature:auth`가 실 바인딩을 항상 제공(no-op 기본 폐기, Hilt 중복 바인딩 방지). 401 반응형 refresh·rotation·강제 재로그인은 `TokenAuthenticator`(내부)가 담당
- mock 전송 요소(TEA-256)로 실 서버 없이도 debug 빌드에서 파이프라인 데모 가능 — fixture 등록은 소비자 피처 몫
- 이 모듈은 전송 element만 노출하고 라이브러리로 단독 컴파일됨(전체 그래프 검증은 app)

## 관련 모듈
- `feature:*` `data/remote/`·`data/repository/` — **소비자.** `data/remote/`가 주입된 `Retrofit`으로 자기 서비스(`Response<FeatureDto>` 반환)·DTO·매퍼(DTO→domain)·RemoteDataSource(`checkResponse` 언랩)를 소유하고, `data/repository/`가 `runCatching`으로 예외(HttpResponseException/IOException/기타)를 피처 도메인 에러로 번역(단일 지점) + core:database DAO(local)·core:datastore(prefs)와 조합
- **`:sync` (예정, 별도 PR)** — 교차/공통 sync API를 소유할 모듈. 배선: `app → :sync → core:network + core:database`. sync API는 `:sync`에 격리, Room=SSOT(피처는 Room을 관찰). 이 모듈은 그 전송 element를 그대로 제공
