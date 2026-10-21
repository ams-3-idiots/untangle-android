# :core:network — 공유 전송 요소(Retrofit + OkHttp + kotlinx.serialization)

경계·의존성 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 그 규칙이 적지 않는 **이 모듈 안의 제약**만 적는다.

## 여기 두는 것

| 심볼 | 가시성 | 제약 |
| --- | --- | --- |
| `checkResponse` (`ResponseUnwrapper.kt`) | public | 3 오버로드(`Response<T>`→T · 변환 람다 · `Response<Unit>`). 동작은 `ResponseUnwrapperTest`가 고정 |
| `error/`(`HttpResponseException` · `HttpResponseStatus` · `httpCodeOrNull` · `isCommonErrorHandling`) | public | 에러 **본문은 파싱하지 않는다** — 원문을 `cause?.message`로 나르기만 |
| `TokenProvider` (`di/`) · `TokenRefresher` (`authenticator/`) | public `fun interface` | seam 정의만, 기본 바인딩 없음(§함정) |
| `AUTH_SKIP_HEADER` (`interceptor/AuthInterceptor.kt`) | public const | 재귀 방지 sentinel. 부착은 그 요청을 소유한 모듈 몫(`:core:auth`의 `auth/guest`·`auth/refresh`) |
| `di/NetworkModule` — `Retrofit`·`Call.Factory`·`Json`·`Authenticator` | internal | baseUrl=`BuildConfig.BASE_URL`, CallAdapter 없음 |
| `interceptor/` — Header · Auth · AuthSkipStrip, `authenticator/` — TokenAuthenticator | internal | 체인 배치·401 재시도 불변식은 `AuthChainTest`가 고정 |

## 여기 두지 않는 것

- 결과 래퍼·CallAdapter · 네트워크 DataSource · 공통 성공 래퍼(`data` 엔벨로프) · 공유 DTO · 에러 본문 스키마 — 전부 피처 소유.
- 예외→도메인 에러 번역은 피처 `data/repository/`의 `runCatching` 단일 지점. `IOException`은 여기서 매핑하지 않고 그대로 전파한다.

## 의존성

- 내부 모듈 의존 **0**(retrofit · okhttp · kotlinx-serialization만).
- 소비자: `:core:auth`(seam 실 바인더) · `:sync` · `feature:` login · chat · todo · settings · notice. 피처는 주입된 `Retrofit`으로 자기 service를 만들므로 그 피처 build에 `retrofit`도 함께 넣는다(애너테이션 선언용).

## 함정

- HTTP 진단 로그는 `BuildConfig.DEBUG`에서만 `UntangleHttp` 태그로 출력한다. JSON 요청·응답과 폼 요청의 일반 필드는 보존하되 토큰·비밀번호·비밀 키 필드는 중첩 구조에서도 가리고, 헤더 값은 Content-Type·Content-Length·Accept만 허용한다. 마스킹은 로그 사본에만 적용한다. 새 인증 필드가 추가되면 로그 마스킹 정책도 함께 확인한다.
- 구조를 해석할 수 없는 본문·64 KiB 초과 본문·스트리밍·재전송 불가능한 요청은 원문 대신 생략 표시만 남긴다. 본문이나 예외를 원문으로 출력하는 폴백은 두지 않는다.

- **seam에 기본 바인딩을 두지 않는다.** `TokenProvider`/`TokenRefresher` 바인딩은 `:core:auth`만 제공한다 — 여기에 no-op 기본값을 되살리면 Hilt 중복 바인딩이 된다. 이 모듈은 라이브러리로 단독 컴파일되므로 바인딩 누락은 app 빌드에서만 드러난다.
- **두 seam은 non-suspend여야 한다.** `TokenProvider`는 동기 `Interceptor`가 읽고, `TokenRefresher`는 `Authenticator`(메인스레드 밖 실행이라 블로킹 허용)가 읽는다.
- **sentinel이 달린 요청은 refresh를 타면 안 된다.** `:core:auth`의 refresh는 mutex를 쥔 채 블로킹하므로 재귀 = 데드락. 그래서 `AuthSkipStripInterceptor`는 `.addNetworkInterceptor`로만 설치한다 — application 인터셉터 자리에서 지우면 `TokenAuthenticator`가 보는 요청에서 sentinel이 사라져 가드가 무장 해제된다.
- **재시도 요청의 `Authorization`은 `TokenAuthenticator`가 직접 세팅한다.** `AuthInterceptor`는 application 인터셉터라 Authenticator가 만든 follow-up에는 다시 돌지 않는다(맡기면 재시도가 옛 토큰으로 나간다).
- **`Json`에 naming strategy가 없다 — DTO 프로퍼티명이 곧 wire 키다.** `@SerialName` 없는 프로퍼티 리네임은 전 피처 공통으로 wire 계약을 깬다.
- **`BuildConfig.BASE_URL`은 `defaultConfig` 단일 필드라 모든 variant가 같은 주소를 쓴다.** flavor가 주소를 가르지 않아 dev 빌드도 운영 백엔드(`api.gbstudio.kr`)와 통신한다 — dev APK QA가 운영 데이터를 바꾼다. 값은 root `local.properties`의 `BASE_URL`(따옴표 포함 리터럴, `/api/v1/`로 끝남)에서 읽고 없으면 폴백. 끝의 `/` 때문에 피처 service 경로는 **앞슬래시 없는 상대경로**(`@POST("reports")`).
- OkHttp timeout(connect 15 / read 60 / write 30 / call 60s)은 느린 AI 엔드포인트 기준 — 낮추면 chat이 먼저 끊긴다.
