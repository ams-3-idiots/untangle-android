---
name: api-dto-code-gen
description: "예시 JSON 응답 → 피처 데이터 레이어 생성 절차의 정본. 방어적 DTO(@Serializable, 전 필드 nullable) · 피처 소유 Retrofit service(Response<Dto> 반환) · checkResponse 언랩(실패 시 HttpResponseException throw) · DTO→도메인 ACL 매핑 · offline-first Repository(runCatching 단일 에러 번역 지점) · Hilt 배선 · 피처별 ErrorType enum(HttpErrorType)까지 한 번에 만든다. '이 JSON으로 DTO 만들어줘', '이 API 배선해줘', '네트워크 연동 붙여줘', '원격 datasource 추가', 'API 연동/엔드포인트 추가' 요청 시 반드시 사용. 후속 작업 — 생성물 수정/보완/재실행, 다른 피처에 API 추가, DTO 필드 변경, 에러 처리 조정 — 에도 반드시 이 스킬을 사용. 단, 피처 모듈 자체의 스캐폴딩(presentation/data(remote·di·repository)/domain 골격·Route·Nav3·MVI 뼈대)은 feature-module-scaffold 소관 — 이 스킬은 'JSON→데이터 레이어' 절차만 담당한다."
---

# API DTO Code Gen — 예시 JSON → 피처 데이터 레이어 절차

> **상위 정본: `module-dependency-contract` 스킬** (특히 §1.6 피처의 datasource 직접 조합, §3 "어디에 두는가", §4 내부 패키지 레이아웃[presentation·data/{remote/{dto,service,datasource},di,repository}·domain/{model,usecase,repository}], §4-B Repository 인터페이스=`domain/repository`·구현=`data/repository/`, §4-D RemoteDataSource seam). 이 스킬과 충돌하면 계약이 우선한다. 시작 전 반드시 Read하라.
> **골든 예제: `feature/todo/`** — Repository/UseCase/Contract/domain·`data/{repository,di}` 구조 스타일은 이 슬라이스를 따른다. **단 todo는 offline-only(#92)라 `data/remote/` 계층이 없다** — 아래 remote(service·dto·datasource·`checkResponse`·에러 번역) 코드는 **템플릿**이며, 실제 이를 소비하는 피처는 백엔드 확정 시 chat(AI)이 첫 사례가 된다. 골격 스캐폴딩은 `feature-module-scaffold` 참조.

## 0. 시작 게이트 — 추론 금지, 질문 후 대기

아래가 하나라도 불명확하면 **임의로 지어내지 말고 질문하고 답을 기다린다**:
- **대상 피처** — todo인가 chat인가, 새 피처인가? (새 피처면 먼저 `feature-module-scaffold`로 골격을 세운 뒤 이 스킬로 복귀)
- **엔드포인트 경로 + HTTP 메서드** (GET/POST/PUT/DELETE/PATCH)
- **예시 JSON 응답** (없으면 요청) + 요청 본문(@Body) 필요 여부
- **단건/리스트/페이징** 형태
- **Room 캐싱 대상인지** — offline-first sync 대상이면 core:database Entity/DAO 연동까지, 아니면 원격 조회만

인증 헤더 필요 여부는 **묻지 않는다** — auth는 core:network 인터셉터 소관(§8 함정 참조).

⚠️ **현재 원격 서버·제품 동작은 미확정이다**(자체 서버리스 예정, baseUrl은 `https://example.com/` placeholder — `core/network/.../di/NetworkModule.kt`의 TODO 참조). **실 서버 스펙 확정 전에는 service·DTO·Repository까지 만들되, 실제 호출 배선(어느 화면이 언제 sync를 트리거하는가)은 사용 피처의 제품 결정에 따른다.** 임의로 화면 동작을 확정하지 말 것.

## 1. 전제 — core:network가 주는 것 / 피처가 소유하는 것

`core:network`는 **전송 요소만** 제공한다 (실코드 검증, `core/network/src/main/kotlin/com/untangle/core/network/`):

- **주입 가능한 구성된 `Retrofit` 싱글톤** — baseUrl + OkHttp(HeaderInterceptor: `Accept: application/json` / AuthInterceptor: `TokenProvider`가 토큰을 주면 `Authorization: Bearer <token>` / logging: debug=BODY, release=NONE) + `Json { ignoreUnknownKeys = true }` kotlinx converter. **CallAdapter는 없다**(TEA-250) — service는 Retrofit 표준 `Response<T>`를 반환한다.
- **`checkResponse`** (public, top-level, `ResponseUnwrapper.kt`) — `Response<T>` 언랩 헬퍼. AndroidArchi `BaseRemoteDataSource.checkResponse` 번안:
  ```kotlin
  fun <T> checkResponse(response: Response<T>): T                       // 2xx+body → body, 아니면 throw
  inline fun <T, R> checkResponse(response: Response<T>, transform: (T) -> R): R  // 언랩+매핑 한 번에
  ```
  - 2xx + body → body(`T`) 반환
  - 2xx + null body → `IllegalStateException` throw
  - 비2xx → **`HttpResponseException`** throw (`error/` 패키지): `status: HttpResponseStatus`(주요 코드 enum + `Unknown`)·`rawCode: Int`(정확한 코드)·`errorRequestUrl`, 에러 본문은 `cause?.message`로 운반
  - **오프라인/전송 실패(`IOException`)는 여기서 매핑되지 않는다** — CallAdapter가 없으므로 suspend 호출 자체에서 표준 예외로 그대로 전파된다. 구분은 Repository의 `runCatching` 한 곳에서(§7).
- **`error/` 에러 타입** (public) — `HttpResponseException`, `HttpResponseStatus`, `HttpErrorType`(피처 소유 에러 enum의 계약: `type`·`errorMsg`·`isHandledOnDomain`), `matchErrorTypeOrNull<E>()`(에러 본문↔피처 enum 매칭), `isCommonErrorHandling()`(401/404/5xx 공통 정책 신호).
- **`TokenProvider`** (public `fun interface`, non-suspend) — auth seam. 기본 no-op 바인딩. 피처가 건드릴 일 없음.

**공통 성공 래퍼·공유 DTO·network datasource·결과 래퍼(`ApiResult` 류)·CallAdapter는 없다(#25·TEA-250).** 백엔드가 `data` envelope로 감싸면 **그 피처 DTO에 명시적으로 모델링**한다 — 공통 언랩을 발명하지 말 것.

**피처가 소유하는 것** (전부 그 피처 안, `internal`, 패키지 배치는 계약 §4·§4-D): DTO(`data/remote/dto`) · Retrofit service interface(`data/remote/service`) · **RemoteDataSource**(`data/remote/datasource` — service 호출 + `checkResponse` 언랩) · DTO→도메인/DTO→Entity 매퍼(`data/remote/dto`) · 예외→도메인 에러 번역(`data/repository/` Repository 구현) · 피처별 ErrorType enum(`HttpErrorType` 구현, `domain/model`) · Repository 구현(`data/repository/`) · Repository 인터페이스(`domain/repository`)+도메인 모델(`domain/model`)+UseCase(`domain/usecase`) · Hilt `@Module`(`data/di`). 도메인 모델은 공통 버킷으로 올리지 않는다(계약 §1.5).

## 2. 빌드 배선 — 피처 build.gradle.kts

`untangle.android.feature` convention은 serialization 플러그인도 retrofit도 적용/주입하지 **않는다**(`build-logic/convention/src/main/kotlin/AndroidFeatureConventionPlugin.kt` 확인 — core:common/designsystem/ui/navigation/analytics + hilt + nav3 + lifecycle만). 최초 API 배선 시 아래를 추가한다:

```kotlin
plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)    // @Serializable DTO 도입 시 필수 (최초 1회)
}

android {
    namespace = "com.untangle.feature.<featureLower>"
}

dependencies {
    implementation(projects.core.network)            // 구성된 Retrofit + checkResponse + error/ 타입
    implementation(libs.retrofit.core)               // @GET 등 어노테이션 + Response<T> 타입.
                                                     // core:network가 retrofit을 implementation으로 갖고 있어 전이되지 않음 — 직접 선언 필수
    implementation(libs.kotlinx.serialization.json)  // @Serializable / @SerialName
    implementation(projects.core.database)           // offline-first 캐싱(Room=SSOT) 대상일 때만
}
```

카탈로그 별칭은 `gradle/libs.versions.toml`에 이미 있다: `kotlin-serialization`(플러그인), `retrofit-core`, `kotlinx-serialization-json`. 새 별칭 등록 불필요. **미사용 의존은 선언 금지**(계약) — core:database는 실제로 캐싱할 때만.

## 3. DTO — 방어적 규칙 (`data/remote/dto`)

**응답 DTO는 전 필드 nullable + 기본값 `null`.** 서버 스펙이 미확정/유동적이므로 필드 누락·명시적 null 어느 쪽에도 크래시하지 않아야 한다. (`ignoreUnknownKeys = true`는 core:network의 `Json`이 이미 처리 — **모르는 키**는 무시된다. nullable+기본값은 **빠진 키/null 값** 방어로, 역할이 다르다. 피처에서 별도 `Json` 인스턴스를 만들지 말 것.)

```kotlin
// data/remote/dto/<FeatureUpper>Dto.kt
package com.untangle.feature.<featureLower>.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 서버 응답 형태 그대로. 전 필드 nullable — 방어는 toDomain()에서 일괄 수행한다. */
@Serializable
internal data class <FeatureUpper>Dto(
    @SerialName("id") val id: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("done") val done: Boolean? = null,
    @SerialName("priority") val priority: String? = null,        // enum 문자열 → 도메인 enum + fallback
    @SerialName("created_at") val createdAt: String? = null,     // ISO-8601 → 도메인 Instant
)
```

- `@SerialName`은 **항상 명시**한다(스네이크케이스 ↔ 카멜케이스 매핑 + 리네임 안전).
- **요청(@Body) DTO는 예외** — 우리가 생성하므로 필수 필드는 non-null로 선언한다(`internal data class Create<FeatureUpper>RequestDto(@SerialName("title") val title: String)`).

### JSON → 타입 매핑 표

| JSON 예시 | DTO 필드 | 도메인 필드 | null 방어 (toDomain) |
|---|---|---|---|
| `"id": 42` (식별자/카운트) | `Long? = null` | `Long` | 필수 식별자면 `?: return null`(그 **항목만** 폐기), 카운트면 `?: 0L` |
| `"title": "..."` | `String? = null` | `String` | `.orEmpty()` |
| `"done": true` | `Boolean? = null` | `Boolean` | `?: false` |
| `"price": "12500.50"` (금액) | `String? = null` (**Double 금지**) | `java.math.BigDecimal` | `?.toBigDecimalOrNull() ?: BigDecimal.ZERO` |
| `"created_at": "2026-07-02T09:00:00Z"` | `String? = null` | `java.time.Instant` (minSdk 28 → OK) | `?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH` |
| `"priority": "P1"` (enum 문자열) | `String? = null` | 피처 enum | `entries.firstOrNull { it.name.equals(raw, true) } ?: <기본값>` |
| 중첩 객체 | `AuthorDto? = null` | 도메인 VO | `?.toDomain() ?: <기본 VO>` 또는 항목 폐기 |
| 배열 | `List<<FeatureUpper>Dto>? = null` | `List<...>` | `.orEmpty().mapNotNull { it.toDomain() }` |

## 4. Retrofit service — 피처 소유 (`data/remote/service`)

메서드명은 **`{동사}{리소스}`**(동사=HTTP 메서드와 일치: get/post/put/delete/patch). 반환은 **반드시 `Response<XxxDto>`**(`retrofit2.Response`) — 생 DTO 반환 금지(비2xx에서 Retrofit이 `HttpException`을 던져 규격이 갈라진다), `Call<T>` 금지. 언랩은 service가 아니라 `data/remote/datasource`의 **RemoteDataSource**가 `checkResponse`로 하고(§4.5), 예외→도메인 에러 번역은 `data/repository/`가 한다(§6).

```kotlin
// data/remote/service/<FeatureUpper>Service.kt
package com.untangle.feature.<featureLower>.data.remote.service

import com.untangle.feature.<featureLower>.data.remote.dto.<FeatureUpper>Dto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** 이 피처 소유 remote service. core:network가 제공한 공유 Retrofit으로 생성된다(§8). RemoteDataSource(§4.5)가 호출·언랩한다. */
internal interface <FeatureUpper>Service {

    @GET("<featureLower>s")
    suspend fun get<FeatureUpper>s(): Response<List<<FeatureUpper>Dto>>

    @GET("<featureLower>s/{id}")
    suspend fun get<FeatureUpper>(@Path("id") id: Long): Response<<FeatureUpper>Dto>

    @POST("<featureLower>s")
    suspend fun post<FeatureUpper>(@Body body: Create<FeatureUpper>RequestDto): Response<<FeatureUpper>Dto>
}
```

**`@Headers` 직접 지정 금지** — `Accept`는 HeaderInterceptor, `Authorization`은 AuthInterceptor+TokenProvider(core:network) 소관. service에 auth 헤더가 보이면 위반.

## 4.5 RemoteDataSource — service 호출 + `checkResponse` 언랩 seam (`data/remote/datasource`)

service를 직접 Repository에서 부르지 않고, `data/remote/datasource`의 **RemoteDataSource**가 얇은 seam으로 감싼다: service 호출 + `checkResponse` 언랩까지만 하고 **DTO를 Repository에 돌려준다**. 에러 번역(when-분기)은 **여기 두지 않는다** — 예외(`HttpResponseException`/`IOException`)는 그대로 전파하고, `data/repository/` 구현의 `runCatching` 한 곳이 유일한 번역 지점이다(§6·§7, TEA-250 계약 불변).

```kotlin
// data/remote/datasource/<FeatureUpper>RemoteDataSource.kt
package com.untangle.feature.<featureLower>.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.<featureLower>.data.remote.dto.<FeatureUpper>Dto
import com.untangle.feature.<featureLower>.data.remote.service.<FeatureUpper>Service
import javax.inject.Inject

/** service 호출 + checkResponse 언랩만. DTO를 반환하고 예외는 그대로 전파(번역은 data/repository/). */
internal class <FeatureUpper>RemoteDataSource @Inject constructor(
    private val service: <FeatureUpper>Service,   // data/di ServiceModule이 공유 Retrofit으로 생성해 주입
) {
    // checkResponse: 2xx+body → body 반환, 비2xx → HttpResponseException throw. IOException은 표준 전파.
    suspend fun get<FeatureUpper>s(): List<<FeatureUpper>Dto> = checkResponse(service.get<FeatureUpper>s())
}
```

- RemoteDataSource는 `@Inject constructor` 순수 클래스 — 별도 `@Provides` 불필요(생성자 주입). service만 `data/di`의 `ServiceModule`이 제공한다(§8).
- `checkResponse`의 변환 람다 오버로드로 언랩+DTO→Entity 매핑을 여기서 함께 해도 된다(`checkResponse(service.getX()) { it.mapNotNull(Dto::toEntity) }`) — 단 매핑을 Repository에서 하는 것도 무방하다(ACL은 `data/remote/`·`data/repository/` 안이면 됨).

## 5. 도메인 모델 + ACL 매핑

도메인 모델은 피처 `domain/model`에 `internal`, **non-null + 의미 있는 기본값**(golden: `feature/todo/domain/model/todo/Todo.kt`). DTO/어노테이션 누출 금지 — 순수 Kotlin 값.

매핑 함수는 **`data/remote/dto`에만** 둔다(`toDomain()` 확장, `private` 또는 파일 internal). 도메인이 DTO를 아는 순간 ACL이 깨진다. Room 캐싱 대상이면 DTO→Entity 매퍼(`toEntity()`)도 같은 곳에.

```kotlin
// data/remote/dto/<FeatureUpper>DtoMappers.kt (또는 data/repository/ 구현 파일 하단)
private fun <FeatureUpper>Dto.toDomain(): <FeatureUpper>? {
    val id = id ?: return null                       // 필수 식별자 없으면 그 항목만 버린다 — 전체 실패 금지
    return <FeatureUpper>(
        id = id,
        title = title.orEmpty(),
        done = done ?: false,
        priority = Priority.entries.firstOrNull { it.name.equals(priority, ignoreCase = true) } ?: Priority.P4,
        createdAt = createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
            ?: java.time.Instant.EPOCH,
    )
}
```

## 6. Repository — 인터페이스=`domain/repository` / 구현=`data/repository/` (계약 §4-B)

에러 분류도 피처 소유다(공통 에러 버킷 금지). 도메인 에러 타입은 `domain/model`, Repository 인터페이스는 `domain/repository`에 둔다:

```kotlin
// domain/model/<FeatureUpper>SyncError.kt
package com.untangle.feature.<featureLower>.domain.model

/** 피처 도메인 관점의 원격 실패 분류. 전송 예외(HttpResponseException/IOException)를 data/repository/가 이걸로 번역한다(§7). */
internal enum class SyncError { UNAUTHORIZED, TEMPORARY, OFFLINE, UNKNOWN }
```

```kotlin
// domain/repository/<FeatureUpper>Repository.kt
package com.untangle.feature.<featureLower>.domain.repository

import com.untangle.feature.<featureLower>.domain.model.<FeatureUpper>
import com.untangle.feature.<featureLower>.domain.model.SyncError
import kotlinx.coroutines.flow.Flow

internal interface <FeatureUpper>Repository {
    /** Room=SSOT. 화면은 항상 이 Flow만 본다 — 원격 성공/실패와 무관하게 캐시가 화면을 지탱한다. */
    fun observe<FeatureUpper>s(): Flow<List<<FeatureUpper>>>

    /** 원격 → Room 동기화. null = 성공, non-null = 부가 신호(스낵바 등) — 화면 데이터는 여전히 Flow가 공급. */
    suspend fun refresh(): SyncError?
}
```

```kotlin
// data/repository/OfflineFirst<FeatureUpper>Repository.kt
package com.untangle.feature.<featureLower>.data.repository

import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.<featureLower>.domain.model.<FeatureUpper>
import com.untangle.feature.<featureLower>.domain.model.SyncError
import com.untangle.feature.<featureLower>.domain.repository.<FeatureUpper>Repository
import com.untangle.feature.<featureLower>.data.remote.datasource.<FeatureUpper>RemoteDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

internal class OfflineFirst<FeatureUpper>Repository @Inject constructor(
    private val dao: <FeatureUpper>Dao,                     // local SSOT (core:database — 필요 메서드 없으면 core-data-engineer에 요청)
    private val remote: <FeatureUpper>RemoteDataSource,     // remote seam (§4.5) — service 호출 + checkResponse 언랩까지
) : <FeatureUpper>Repository {

    override fun observe<FeatureUpper>s(): Flow<List<<FeatureUpper>>> =
        dao.observeAll().map { entities -> entities.map(<FeatureUpper>Entity::toDomain) }

    override suspend fun refresh(): SyncError? =
        runCatching {
            // RemoteDataSource가 service 호출 + checkResponse 언랩을 수행하고 DTO를 돌려준다(§4.5).
            // 예외(HttpResponseException/IOException)는 그대로 전파 — 번역은 아래 fold에서만.
            remote.get<FeatureUpper>s()
        }.fold(
            onSuccess = { dtos ->
                // Room 커밋 → observe Flow가 재방출 → 화면 갱신. 원격 응답을 화면에 직접 흘리지 않는다.
                dtos.mapNotNull { it.toEntity() }.forEach { dao.upsert(it) }
                null
            },
            onFailure = { e -> e.toSyncError() },   // 예외→도메인 번역의 단일 지점 (§7)
        )
}

/** 전송 예외 → 피처 도메인 에러 번역. 이 함수 밖에서 전송 예외를 분기하지 않는다. */
private fun Throwable.toSyncError(): SyncError = when (this) {
    is HttpResponseException -> when {
        rawCode == 401 -> SyncError.UNAUTHORIZED
        rawCode >= 500 -> SyncError.TEMPORARY
        else -> SyncError.UNKNOWN
    }
    is IOException -> SyncError.OFFLINE             // CallAdapter가 없으므로 오프라인은 표준 IOException으로 온다
    else -> SyncError.UNKNOWN                       // 역직렬화 실패, null body 등
}
```

UseCase는 골든 예제 스타일(thin pass-through, `operator fun invoke`):

```kotlin
// domain/usecase/Refresh<FeatureUpper>sUseCase.kt
package com.untangle.feature.<featureLower>.domain.usecase

import com.untangle.feature.<featureLower>.domain.model.SyncError
import com.untangle.feature.<featureLower>.domain.repository.<FeatureUpper>Repository
import javax.inject.Inject

internal class Refresh<FeatureUpper>sUseCase @Inject constructor(
    private val repository: <FeatureUpper>Repository,
) {
    suspend operator fun invoke(): SyncError? = repository.refresh()
}
```

Room 캐싱 비대상(단순 조회 API)이면 `refresh(): SyncError?` 대신 `suspend fun fetchX(): Result<도메인, SyncError>` 형태의 피처 소유 결과 타입을 써도 된다 — 단 전송 예외/DTO를 domain 위로 올리지 않는 원칙은 동일(전송 예외는 Repository 밖으로 새 나가지 않는다).

## 7. 에러 처리 규약 (전용)

**계층별 단일 책임 — 이 구조를 벗어나지 마라:**

1. **service (`data/remote/service`)**: `Response<Dto>`를 반환할 뿐 아무것도 처리하지 않는다. 언랩·분기·try/catch 전부 금지 — service는 선언만.
2. **RemoteDataSource 언랩 (`data/remote/datasource`)**: 모든 service 호출은 `checkResponse(...)`를 통과한다(생 `response.body()!!` 금지). RemoteDataSource는 DTO를 돌려줄 뿐 **예외를 잡지 않고 그대로 전파**한다(when-분기 없음). 이때 던져지는 예외 3계열: **`HttpResponseException`**(비2xx — `rawCode`/`status`/에러 본문=`cause?.message`), **`IOException`**(오프라인/전송 — CallAdapter가 없어 표준 예외로 그대로 전파), **기타**(역직렬화 실패·null body 등).
3. **Repository (`data/repository/`)**: `runCatching`으로 예외 3계열을 도메인 에러(`SyncError`)로 번역하는 **유일한 지점**(위 `toSyncError()`). when-분기는 여기 한 곳에만 존재한다. UseCase/ViewModel/화면에 `HttpResponseException`/`IOException`이 보이면 위반. 분류 도우미: `isCommonErrorHandling()`(401/404/5xx이면 공통 정책으로 빠지는 AndroidArchi 관례)를 써도 되고, 위처럼 rawCode를 직접 분기해도 된다 — 피처가 선택하되 한 곳에서만.
4. **피처별 ErrorType enum (선택)**: 서버가 에러 본문에 **에러 키**를 내려주고 피처가 특정 키에 도메인 반응을 해야 하면, 피처가 `HttpErrorType` 구현 enum을 선언하고(`type` 키 관례: **`api.<feature>.<reason>`**) `matchErrorTypeOrNull<E>()`로 매칭한다. 매칭도 Repository 번역 지점 안에서:
   ```kotlin
   // domain/model — 피처 소유(도메인 에러 타입)
   internal enum class <FeatureUpper>ErrorType(
       override val type: String,
       override val errorMsg: String,
       override val isHandledOnDomain: Boolean,
   ) : HttpErrorType {
       DUPLICATE("api.<featureLower>.duplicate", "이미 존재하는 항목", true),
   }

   // toSyncError() 안에서:
   is HttpResponseException -> when {
       matchErrorTypeOrNull<<FeatureUpper>ErrorType>() == <FeatureUpper>ErrorType.DUPLICATE -> SyncError.DUPLICATE
       rawCode == 401 -> SyncError.UNAUTHORIZED
       ...
   }
   ```
   공유 에러 enum은 없다 — `HttpErrorType` seam만 core:network 소유, enum은 피처 소유.
5. **offline-first**: 원격 실패는 **부가 신호**다. 화면 데이터는 Room(SSOT) Flow가 계속 지탱하므로 실패해도 빈 화면/크래시가 아니라 "캐시 + 안내"가 된다.
6. **ViewModel (presentation)**: 도메인 에러를 MVI **`SideEffect`**(스낵바/토스트 — 일회성)로 노출한다. `UiState`에는 `isSyncing` 같은 최소 플래그만. `BaseViewModel`(core:common `base/BaseViewModel.kt`)의 `setSideEffect(...)`를 사용한다 — 별도 메시지 채널을 만들지 않는다.

```kotlin
// presentation/<FeatureUpper>Contract.kt — Event(리듀서 사실)·SideEffect에 추가
sealed interface Event : BaseContract.ReducerEvent {
    data object SyncStarted : Event      // 과거형 사실
    data object SyncFinished : Event
}
sealed interface SideEffect : BaseContract.SideEffect {
    data class ShowMessage(val message: String) : SideEffect
}

// presentation/<FeatureUpper>ViewModel.kt — handleIntent 분기에 추가 (상태 변이는 dispatch 한 경로뿐)
<FeatureUpper>Contract.Intent.Refresh -> viewModelScope.launch {
    dispatch(<FeatureUpper>Contract.Event.SyncStarted)
    val error = refresh<FeatureUpper>s()          // UseCase 주입 (§6)
    dispatch(<FeatureUpper>Contract.Event.SyncFinished)
    error?.let { setSideEffect(<FeatureUpper>Contract.SideEffect.ShowMessage(it.toUserMessage())) }
}

// presentation/<FeatureUpper>ViewModel.kt — reduce override (상태 전이의 유일한 선언 장소, 순수 함수)
override fun reduce(state: <FeatureUpper>Contract.State, event: <FeatureUpper>Contract.Event) =
    when (event) {
        <FeatureUpper>Contract.Event.SyncStarted -> state.copy(isSyncing = true)
        <FeatureUpper>Contract.Event.SyncFinished -> state.copy(isSyncing = false)
    }
```

### 에러 분류 정책 시트 — **권장 기본값** (제품 동작 미확정, 확정 시 갱신)

| 분류 | 원인 | 권장 기본 처리 |
|---|---|---|
| `HttpResponseException(rawCode=401)` → `UNAUTHORIZED` | 인증 만료/부재 | 현재 `TokenProvider`는 no-op(비인증) — 세션/재인증 흐름 미확정. 일반 오류 안내 + `// TODO: 세션 처리(TokenProvider override 시)` 주석 |
| `HttpResponseException(rawCode=5xx)` → `TEMPORARY` | 일시 서버 오류 | "잠시 후 다시 시도" 안내(SideEffect), 캐시 유지. 재시도 버튼은 제품 결정 대기 |
| `HttpResponseException(rawCode=4xx 기타)` → `UNKNOWN` | 요청 오류 | 재시도 무의미 — 일반 오류 안내, `cause?.message`(에러 본문)·`errorRequestUrl` 로그 |
| `IOException` → `OFFLINE` | 연결 없음/타임아웃 | 오프라인 안내 + Room 캐시 그대로 표시(offline-first가 본체) |
| 기타 예외 → `UNKNOWN` | 역직렬화 실패·null body 등 | 일반 오류 안내, throwable 로그(방어적 DTO가 대부분 예방) |

> 401/404/5xx는 `isCommonErrorHandling()`가 true — 피처별 특수 처리 대상이 아니라 공통 정책 후보다. 피처 고유 반응이 필요한 에러만 `HttpErrorType` enum으로 승격한다.

## 8. Hilt 배선 (`data/di`)

`@Module`은 `data/repository/`·`data/remote/{service,dto,datasource}`가 아니라 **`data/di` 패키지**(계약 §4·§4-D). `ServiceModule`(공유 `Retrofit`→피처 service `@Provides`) + `RepositoryModule`(`@Binds`) 둘로 나눈다. RemoteDataSource는 `@Inject constructor` 순수 클래스라 별도 provider 불필요(§4.5).

```kotlin
// data/di/<FeatureUpper>ServiceModule.kt
package com.untangle.feature.<featureLower>.data.di

import com.untangle.feature.<featureLower>.data.remote.service.<FeatureUpper>Service
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object <FeatureUpper>ServiceModule {

    /** core:network의 NetworkModule이 제공하는 구성된 공유 [Retrofit]으로 이 피처의 service를 만든다. */
    @Provides
    @Singleton
    fun provides<FeatureUpper>Service(retrofit: Retrofit): <FeatureUpper>Service =
        retrofit.create(<FeatureUpper>Service::class.java)
}
```

Repository 바인딩은 `<FeatureUpper>RepositoryModule`(golden: `feature/todo/data/di/TodoRepositoryModule.kt`)의 `@Binds`로 `data/repository/` 구현을 `domain/repository` 인터페이스에 바인딩:

```kotlin
// data/di/<FeatureUpper>RepositoryModule.kt
package com.untangle.feature.<featureLower>.data.di

import com.untangle.feature.<featureLower>.domain.repository.<FeatureUpper>Repository
import com.untangle.feature.<featureLower>.data.repository.OfflineFirst<FeatureUpper>Repository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class <FeatureUpper>RepositoryModule {
    @Binds
    abstract fun bind<FeatureUpper>Repository(impl: OfflineFirst<FeatureUpper>Repository): <FeatureUpper>Repository
}
```

## 9. 작업 후 검증

```bash
./gradlew :feature:<featureLower>:compileDebugKotlin   # 피처 단독 컴파일
./gradlew :app:assembleDebug                            # Hilt 그래프 포함 전체 조립
```

체크리스트:
- [ ] 최초 `@Serializable` 도입 피처에 `alias(libs.plugins.kotlin.serialization)` + `libs.kotlinx.serialization.json` 추가됐는가 (§2 — convention이 안 준다)
- [ ] `libs.retrofit.core`를 피처가 직접 선언했는가 (core:network에서 전이 안 됨 — `Response<T>` 타입도 여기서 온다)
- [ ] Route 외 전부 `internal`인가 (DTO·service·RemoteDataSource·Repository·매퍼·ErrorType enum·@Module 포함)
- [ ] `data/remote/`·`data/repository/` 밖(presentation/domain)에서 `Dto`/`retrofit2`/`checkResponse`/`HttpResponseException` import가 없는가 — `grep -rn "Dto\|retrofit2\|checkResponse\|HttpResponseException" feature/<featureLower>/src --include="*.kt"`로 `data/remote/`·`data/repository/` 외 히트 0 확인
- [ ] 모든 service 호출이 `checkResponse`를 통과하는가 (생 `body()` 접근 0)
- [ ] 예외→도메인 에러 번역(when-분기)이 Repository 한 곳뿐인가
- [ ] service에 `@Headers`(특히 Authorization)가 없는가
- [ ] 의존성 선언이 계약 §2 매트릭스 안인가 (의심되면 `module-integration-qa`로 검증)

## 10. 실 서버 없이 검증 — MockFixture 등록 (debug 전용) [TEA-256]

baseUrl이 placeholder인 동안에도 §4~§7 파이프라인(service `Response<Dto>` → `checkResponse` → `runCatching` 번역)을 debug 빌드에서 실제로 돌려볼 수 있다. `core:network`의 debug 전용 mock 전송 요소에 가짜 응답을 등록한다 (**개발용 — 제품 계약 아님**, release엔 mock 미개입):

```kotlin
// feature/<featureLower>/src/debug/kotlin/.../data/di/<FeatureUpper>MockFixtureModule.kt — 피처 debug 소스셋 권장
import com.untangle.core.network.mock.MockFixture

@Module
@InstallIn(SingletonComponent::class)
internal object <FeatureUpper>MockFixtureModule {
    @Provides
    @IntoSet
    fun provides<FeatureUpper>sFixture(): MockFixture = MockFixture(
        path = "/<featureLower>s",       // 쿼리 제외 encoded path, 선행 `/` 필수 (@GET("todos") → "/todos")
        bodyJson = """[{"id":1,"title":"mock"}]""",   // §0에서 받은 예시 JSON 그대로
        delayMillis = 400,               // 지연 시뮬레이션 — isSyncing 로딩 상태 확인용
    )
    // 에러 경로 리허설: statusCode = 500 fixture를 추가해 §7 번역(HttpResponseException → SyncError) 확인
}
```

- 매칭: method(기본 `"GET"`, 대소문자 무시) + encoded path. **미매칭 요청은 실서버로 나가** placeholder baseUrl에서 실패한다 — 데모가 두드리는 엔드포인트엔 전부 fixture 등록
- 관찰: logcat 태그 `UntangleMock`(HIT/MISS 한 줄) + okhttp BODY 로그(mock 교환도 실제처럼 찍힌다)
- 백엔드 확정 시 fixture 모듈만 삭제 — service/DTO/Repository는 불변. 상세 규약: `core/network/CLAUDE.md` "Mock 전송 요소" 절

## 함정 (반복 위반 지점)

- **결과 래퍼/CallAdapter를 발명하지 마라** — `ApiResult` 류 sealed 래퍼와 CallAdapter 등록은 TEA-250으로 폐기됐다. 실패는 예외(`HttpResponseException`/`IOException`)로 전파되고 Repository의 `runCatching` 한 곳에서 번역하는 것이 정본.
- **`checkResponse` 없이 `response.body()`를 직접 꺼내지 마라** — null body·비2xx 처리가 갈라진다. 언랩은 반드시 헬퍼로.
- **service 반환을 생 DTO로 선언하지 마라** — 비2xx에서 Retrofit `HttpException`이 나와 에러 규격이 둘로 갈라진다. `Response<Dto>`만.
- **`runCatching`/try-catch를 Repository 밖(UseCase·ViewModel·화면)에 두지 마라** — 전송 예외가 domain 위로 새 나가면 위반. 번역 지점은 한 곳.
- **`IOException`을 core:network에서 매핑해달라고 요청하지 마라** — 오프라인은 표준 예외 전파가 계약이다(KDoc 명시). Repository가 구분한다.
- **공통 성공 래퍼/`.data` 언랩을 발명하지 마라** — envelope는 그 피처 DTO에 명시적으로 모델링(#25).
- **공유 에러 enum을 만들지 마라** — `HttpErrorType`은 seam(interface)만 공유, enum은 피처 소유(`api.<feature>.<reason>` 키).
- **DTO→도메인 매핑을 domain/presentation에 두지 마라** — ACL은 `data/remote/`·`data/repository/` 전용. 도메인 모델에 `@Serializable`이 붙는 순간 위반.
- **금액을 Double로 받지 마라** — String? → BigDecimal (§3 표).
- **피처에서 `Json`/OkHttp/baseUrl을 새로 만들지 마라** — 전송 요소는 core:network 소유. 필요한 설정 변경(타임아웃 등)은 network-engineer 소관.
- **미사용 의존 선언 금지** — service만 만들고 Room 캐싱이 없으면 core:database를 추가하지 않는다.
- 후속 요청("필드 추가해줘", "다른 피처에도 붙여줘")도 이 절차의 해당 §만 다시 밟는다 — 임의 스타일로 덧대지 말 것.
