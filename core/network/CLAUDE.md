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

- 결과 래퍼·CallAdapter · 네트워크 DataSource · 공통 성공 래퍼(`data` 엔벨로프) · 공유 DTO · 에러 본문 스키마 — 전부 피처 소유. 여러 피처가 같은 엔드포인트를 쓰는 신고 전송은 `:core:report`다.
- 예외 → 사용자 문구·계측 값의 선택은 피처 ViewModel(규칙이 있으면 UseCase)이 한다. `IOException`은 여기서 매핑하지 않고 그대로 전파한다.

## 의존성

- 내부 모듈 의존 **0**(retrofit · okhttp · kotlinx-serialization만).
- 소비자: `:core:auth`(seam 실 바인더) · `:core:report`(신고 전송) · `:sync` · `feature:` login · chat · settings · notice · notification(푸시 토큰 등록). 피처는 주입된 `Retrofit`으로 자기 service를 만들므로 그 피처 build에 `retrofit`도 함께 넣는다(애너테이션 선언용).

## 함정

- HTTP 로그는 OkHttp의 `HttpLoggingInterceptor`를 사용하며 `BuildConfig.DEBUG`이면 `BODY`, 그 외에는 `NONE`이다. 개발용 헤더·쿼리·요청·응답은 토큰을 포함해 마스킹하지 않는다. 본문 출력·생략·분할은 라이브러리 기본 동작을 따른다.

- **seam에 기본 바인딩을 두지 않는다.** `TokenProvider`/`TokenRefresher` 바인딩은 `:core:auth`만 제공한다 — 여기에 no-op 기본값을 되살리면 Hilt 중복 바인딩이 된다. 이 모듈은 라이브러리로 단독 컴파일되므로 바인딩 누락은 app 빌드에서만 드러난다.
- **두 seam은 non-suspend여야 한다.** `TokenProvider`는 동기 `Interceptor`가 읽고, `TokenRefresher`는 `Authenticator`(메인스레드 밖 실행이라 블로킹 허용)가 읽는다.
- **sentinel이 달린 요청은 refresh를 타면 안 된다.** `:core:auth`의 refresh는 mutex를 쥔 채 블로킹하므로 재귀 = 데드락. 그래서 `AuthSkipStripInterceptor`는 `.addNetworkInterceptor`로만 설치한다 — application 인터셉터 자리에서 지우면 `TokenAuthenticator`가 보는 요청에서 sentinel이 사라져 가드가 무장 해제된다.
- **재시도 요청의 `Authorization`은 `TokenAuthenticator`가 직접 세팅한다.** `AuthInterceptor`는 application 인터셉터라 Authenticator가 만든 follow-up에는 다시 돌지 않는다(맡기면 재시도가 옛 토큰으로 나간다).
- **`Json`에 naming strategy가 없다 — DTO 프로퍼티명이 곧 wire 키다.** `@SerialName` 없는 프로퍼티 리네임은 전 피처 공통으로 wire 계약을 깬다.
- **`BuildConfig.BASE_URL`은 prod flavor에서 운영 주소(`api.gbstudio.kr`)로 고정된다.** prod는 스토어 빌드(prodRelease)뿐이라 `local.properties`를 읽지 않는다. dev flavor는 root `local.properties`의 `BASE_URL`(따옴표 포함 리터럴, `/api/v1/`로 끝남)을 읽고, 없으면 운영 주소로 폴백한다 — 그때 dev APK QA가 운영 데이터를 바꾼다. 끝의 `/` 때문에 피처 service 경로는 **앞슬래시 없는 상대경로**(`@POST("reports")`).
- OkHttp timeout(connect 15 / read 60 / write 30 / call 60s)은 느린 AI 엔드포인트 기준 — 낮추면 chat이 먼저 끊긴다.
