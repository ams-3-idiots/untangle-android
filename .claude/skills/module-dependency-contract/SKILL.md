---
name: module-dependency-contract
description: "Untangle 멀티모듈의 모듈 경계와 의존 엣지 판정 규칙의 정본(single source of truth). 어떤 모듈이 어떤 모듈에 의존해도 되는지, vertical slice + 공통 API는 core 원칙, 피처 간 격리 규칙을 정의한다. 모듈을 추가/수정하거나 build.gradle.kts에 의존성을 선언하거나 의존성 위반을 검증할 때 반드시 이 계약을 따른다. '의존성', '모듈 경계', 'feature가 뭘 의존', 'core 규칙' 관련 작업 시 사용."
---

# 모듈 의존성 계약 (Single Source of Truth)

Untangle의 모든 모듈 의존성은 이 계약을 따른다. 컴파일이 통과해도 이 규칙을 어기면 아키텍처 위반이다. 검증은 이 계약 기준으로 리뷰와 `gradle-build-check` 스킬이 맡는다.

이 계약은 규칙만 담는다. 지금 그어진 엣지의 정본은 각 모듈 `build.gradle.kts`와 convention plugin이고(확인 방법 §5), 모듈별 의존 이유와 금지는 그 모듈 `CLAUDE.md`의 `## 의존성` 절, 결정 이력은 `docs/decisions/changelog.md`에 있다.

## 1. 불변 규칙 (절대 위반 금지)

```
의존 방향:  app  →  feature/*  →  core/*
            app  →  :sync      →  core/*   (피처와 같은 높이, 피처가 아닌 별도 층)
```

1. **feature impl ↛ 다른 feature impl** — 화면이 있는 피처는 `:feature:<x>:api`(NavKey·키 인자 타입)와 `:feature:<x>:impl`(화면·ViewModel·data)로 나뉜다. impl은 자기 api와 다른 feature의 api만 의존할 수 있고, api는 `core:navigation`과 키 인자에 필요한 core만 의존하며 다른 feature 모듈을 의존하지 않는다. 피처 간 이동은 목적지 api의 키로만 한다.
2. **`core ↛ feature`, `core ↛ app`** — core는 상위 계층을 절대 모른다.
3. **`feature ↛ app`** — 피처는 app을 모른다.
4. **`app`만이 feature impl과 `:sync`를 의존한다.**
5. **공통 도메인 버킷 금지(원칙) — 도메인은 피처 소유.** 전 피처가 공유하는 순수 도메인 타입 모듈(`core:model` 류)은 두지 않는다. 도메인/모델의 공통 사용을 지양한다 — `core`/`common`에 공통이 몰리면 결합도가 급격히 커지고 "쉬운 선택"을 유도한다. 각 피처는 자기 도메인 객체를 자기 `domain/` 패키지에 `internal`로 정의·사용한다(피처끼리 동일 모델을 강제 공유하지 않는다). 정말 여러 피처가 공유해야 하는 도메인(예: User)이라면 `core`/`common`이 아니라 `:feature:<name>:common:domain` 같은 **스코프된 서브모듈**로 두고 다른 피처가 **제한적으로** 접근한다(User처럼 singleton 관리가 아니라면 굳이 공통 제공할 필요도 없다). **예외 없음 — 값 enum도 피처 소유다.** 여러 피처가 같은 뜻의 enum(중요도·상태 같은 값)을 쓰더라도 각자 자기 `domain/model/`에 `internal`로 정의한다. "순수하고 안정적이니 leaf에 얹어도 된다"는 논리는 **그 leaf를 공통 도메인 버킷으로 만드는 첫 걸음**이고(전 모듈이 의존하므로 한 번 얹히면 어디서든 쉽게 집어 쓴다), 그러면 이 규칙이 애초에 막으려던 결합이 그대로 생긴다 — `core:ui`가 도메인 타입을 보게 되는 파생 결합까지 따라온다. **중복은 의도된 비용**이다. 두 피처가 맞춰야 하는 것은 enum 타입이 아니라 **저장 표현**(공유 테이블 컬럼의 정수 코드·문자열)이고, 그 왕복은 각 피처 `data/mapper/`의 explicit `when`이 소유한다 — 폴백이 갈리는 지점은 주석·테스트로 고정한다. 피처끼리 서로의 타입을 보지 않으므로 **변환 브리지는 존재할 수 없다**. compose 결합(도메인 enum → 색 토큰)도 core로 올리지 않는다 — `core:ui`는 도메인 타입을 볼 수 없으므로, 매핑은 그 enum을 소유한 피처 `presentation/component/`의 `internal` 확장이 갖고 `core:designsystem`은 도메인을 모르는 **순수 색 슬롯**만 노출한다.
6. **피처는 `core:database`/`core:datastore`/`core:network`(와 한 엔드포인트 전용 core인 `core:report`)를 직접 의존할 수 있다** — 피처 `data/repository/` 패키지의 **Repository 구현**이 하위 datasource를 **조합(compose)**한다: local=`core:database`의 DAO(주입), remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 Retrofit service(`data/remote/service`, `Response<FeatureDto>` 반환)를 호출해 `checkResponse`로 언랩; service·DTO는 `core:network`가 제공하는 구성된 `Retrofit`로 `data/remote/`에서 만든다), prefs=`core:datastore`의 DataStore(내부 패키지 구조는 §4·§4-D). 이 Repository 구현이 offline-first(Room=SSOT)·Entity/DTO↔domain ACL 매핑을 담당하고 실패는 잡지 않고 던진다. 피처 `domain/usecase`(UseCase, 규칙이 있을 때만)나 ViewModel이 `domain/repository` 인터페이스에 의존한다.
   - **`core:network`는 전송 요소만 제공하고 서버와 직접 대화하지 않는다** — 구성된 `Retrofit`·인터셉터·언랩 헬퍼 `checkResponse`·에러 타입·인증 seam이다(목록과 각 제약의 정본은 `core/network/CLAUDE.md`). 공유 network datasource·공통 성공 래퍼(envelope)·공유 DTO·결과 래퍼/CallAdapter는 두지 않는다(예외: 세 피처 이상이 같은 뜻으로 쓰는 한 엔드포인트는 전용 core 모듈 — 지금은 `core:report`, §3). 성공 본문은 피처 자신의 DTO이고, 실패는 비2xx면 `checkResponse`가 던지는 `HttpResponseException`, 오프라인·전송이면 어디서도 매핑하지 않고 전파되는 `IOException`으로 돌아와 피처 ViewModel(규칙이 있으면 UseCase)이 `runCatchingCancellable`로 잡아 문구·계측 값을 고른다. Repository는 실패를 번역하지 않는다. 에러 **본문 파싱은 피처 소유**다.
   - **인증 seam에는 기본 바인딩이 없다** — 실 바인딩은 `core:auth`만 제공한다.
   - **공유(core 레벨) Repository 계층은 없다**(`core:data` 없음, YAGNI) — NIA `OfflineFirst*Repository` 패턴을 core가 아닌 각 피처 `data/repository/`에 둔 형태다. 재도입은 §3의 재도입 신호로 판단한다.
   - **미사용 의존은 선언하지 않는다** — 실제로 datasource를 쓸 때 `build.gradle.kts`에 추가한다.
7. **피처 `domain/`(model·usecase·repository 인터페이스)은 `core:common`을 의존하지 않는다 — Gradle이 막지 못하는 패키지 경계다.** `core:common` 유틸(논리적 하루·시각 스탬프 같은 계산)이 필요한 계산은 domain이 아니라 `data/repository/` 구현이 맡고, domain은 그 결과(도메인 타입·`Boolean` 등)만 받는다 — 이 값들은 저장 컬럼·prefs에 쓰거나 조회하려고 만드는 **저장 값**이기 때문이다. **화면 입력·표시용 변환**(피커가 고른 벽시계 시각 → `Instant`, 저장 `Instant` → 화면 시각)은 presentation이 소유한다. **검증**: `grep -rn "^import com.untangle.core.common" feature/*/impl/src/main/kotlin/**/domain`(결과가 있으면 위반).
8. **`:sync`는 피처가 아닌 별도 층이다.** 서버 동기화는 최상위 `:sync`가 소유한다. `:sync`는 피처와 app을 의존하지 않고, 피처와 core는 `:sync`를 의존하지 않는다. `:sync`가 Room(SSOT)을 갱신하고 피처는 Room `Flow`만 관찰하며 sync를 모른다 — 피처와 공유하는 것은 Room 테이블과 `core:database`의 seam(구현은 `:sync`가 바인딩)뿐이다. 서버가 기기 데이터를 읽는 요청 직전에 미전송을 올려야 하는 피처만 그 seam을 부른다. 모듈 배치 기준: `feature/` 아래에는 사용자가 보거나 조작하는 표면(화면·알림·위젯)이 있는 모듈만 둔다. 그런 표면이 없는 백그라운드 계층은 feature 밖에 둔다. 화면이 없다는 것만으로는 feature 밖으로 옮길 이유가 되지 않는다(알림·위젯 표면만 있는 모듈도 feature 아래다).

## 2. 엣지 판정 규칙

새 의존 엣지(`build.gradle.kts`의 `projects.*` 선언과 convention plugin이 붙이는 의존)를 그을 때 아래 순서로 판정한다. 허용 목록을 표로 두지 않는다 — 지금 그어진 엣지는 §5의 명령으로 빌드 파일에서 읽고, 이 절은 엣지가 허용되는지만 답한다.

1. **§1을 어기면 금지다.** 예외 없음.
2. 소비자 층별 **일반 규칙**(아래 네 묶음)에 들어맞으면 허용이다.
3. **조건이 붙은 엣지**는 조건을 지킬 때만 허용이다. 조건은 아래 규칙 문장과 소비자 모듈 `CLAUDE.md`의 `## 의존성` 절에 있다.
4. 여기서 답이 나오지 않는 엣지(새 core→core 엣지, `:sync`가 허용 목록 밖 core를 의존, 새 모듈의 엣지)는 구현자가 정하지 않는다 — `architect`가 판정하고, 결정은 changelog 행과 소비자 모듈 `CLAUDE.md`의 `## 의존성` 절에 남긴다.

**허용은 필수가 아니다.** 허용된 엣지라도 쓰는 코드가 생기기 전에는 선언하지 않는다(§1.6). 거꾸로, 쓰지 않게 돼 선언을 지운 엣지는 금지로 바뀌지 않는다 — 빌드 파일에 없다는 것은 "지금 쓰지 않음"이지 "금지"가 아니다. 금지는 이 절의 규칙과 모듈 `CLAUDE.md`의 금지 문장으로만 생긴다. 허용 판정이 나도 그 엣지를 그을지는 §3-B로 한 번 더 묻는다.

**피처 → core**
- 화면이 있는 피처의 impl은 `untangle.android.feature` plugin이 붙이는 core를 받고, api는 `untangle.android.feature.api` plugin이 붙이는 `core:navigation`을 받는다. 두 목록의 정본은 `build-logic/convention/src/main/kotlin/`의 `AndroidFeatureConventionPlugin.kt`·`AndroidFeatureApiConventionPlugin.kt`다.
- 데이터 계층 core(`core:database`·`core:datastore`·`core:network`·`core:report`)는 §1.6의 Repository 조합 경로로만 쓴다. 예외는 `core:datastore`의 공유 키 데이터소스를 ViewModel이 직접 주입하는 것 하나다(§3-A).
- `core:auth`는 인증 상태 관찰과 세션 수명 조작(교환 결과 커밋·세션 폐기)에 쓴다. 이 엣지로도 토큰 문자열은 얻을 수 없다 — 요청에 토큰을 붙이는 일은 `core:network` seam이 한다.
- `core:deeplink`는 외부 진입 링크를 만드는 출처 피처와 그 링크를 해석하는 목적지 피처가 쓴다.
- `core:report`는 신고(`POST report`)를 보내는 피처 impl의 `data/repository/` 구현이 쓴다. 신고 유형 enum과 wire 변환은 쓰는 피처가 갖고 `core:report`에는 wire 문자열만 넘긴다.
- `core:stt`는 음성 입력을 쓰는 화면 피처의 impl이 쓴다. 권한 요청·버튼·문구·계측은 쓰는 피처가 갖고, 엔진·인식 언어는 `core:stt`가 정해 쓰는 피처가 고르지 않는다.
- `core:calendar`는 연결할 캘린더를 고르거나 기기 캘린더 일정을 고치는 화면 피처의 impl이 `data/repository/` 구현에서 쓴다. 캘린더 목록·쓰기·쓰기 직전 다시 읽기만 부르고, 일정 표시는 `core:database`의 사본 표를 읽는다. 결과 타입은 자기 `domain/` 모델로 옮기고, 권한 요청·문구·계측은 쓰는 피처가 갖는다.
- **앱 밖 표면(알림·위젯)에서 앱을 여는 출처 피처는 `core:navigation`을 의존하지 않고 목적지 api도 의존하지 않는다.** 출처는 목적지의 키·요청 타입을 모르고 `core:deeplink`로만 링크를 만든다 — 진입을 더하거나 링크 형식을 바꾸는 일이 목적지 피처 안에서 끝나게 하려는 것이다(불변식 정본 `navigation-conventions` §B).
- **화면이 없는 피처**(Route·NavKey가 없는 모듈)는 api·impl로 나누지 않고 `untangle.android.feature` plugin도 쓰지 않으며 필요한 core만 직접 선언한다 — 그 plugin이 붙이는 Compose·Nav3·UI core가 전부 미사용 의존이 된다(§1.6).
- `feature:notification → core:network`·`core:auth`는 푸시 토큰 등록 전용이다 — `core:auth`에서는 `TokenManager.userId`·`authState`만 읽어 하이드레이션 뒤 사용자 id가 있을 때만 보내고, `core:network`는 피처 소유 service(`PUT notification-installations/{id}`)의 전송 요소로 쓴다. 푸시 SDK(`firebase-messaging`)는 이 모듈만 링크하며 Firebase 타입을 공개 표면에 내지 않는다(Firebase를 `core:analytics`에 가두는 캡슐화의 유일한 예외).

**app → feature·`:sync`·core**
- app은 feature impl과 `:sync`를 의존하는 유일한 모듈이다(§1.4). impl에서는 진입점(entry 함수·오버레이 컴포저블·시작 함수)만 부르고, 키는 api에서 받는다.
- app은 조립에 쓰는 토대·UI·네비게이션·계측·링크 core(`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`·`core:deeplink`)를 의존할 수 있다.
- **app ↛ `core:database`·`core:network`.** app은 조립 전용이라 제품 데이터 계층을 직접 만지지 않는다. 화면 없는 백그라운드 일(알림 예약·위젯 갱신·동기화)을 app에 두지 않는 근거도 이것이다.
- `app → core:auth`는 하이드레이션 시작·시작 목적지 및 세션 소실 로그인 이동 판정·계측 신원 배선 전용이다. 시작 조립은 인증 상태를 입력받아 초기 목적지와 복원된 제품 스택의 접근 여부를 판정하며, ViewModel은 목적지 키를 갖지 않는다.
- `app → core:datastore`는 **루트가 소유하는 상태 전용**이다 — 설치 수명 계측 마커만 해당한다. 제품 데이터의 저장·조회·동기화는 피처 몫이라, 이 엣지를 근거로 Room이나 원격을 집어 쓰면 위반이다.
- app의 `:baselineprofile` 참조는 §2-A의 아티팩트 컨피규레이션뿐이다.

**`:sync` → core**
- `:sync`가 의존할 수 있는 core는 `core:common`·`core:datastore`·`core:database`·`core:network`·`core:auth`·`core:cache`·`core:calendar`다. 그 밖의 core를 더하려면 `architect` 판정으로 이 문장을 먼저 고친다.
- `core:calendar`에서는 일정 사본 맞추기의 회차 읽기·변경 관찰과 연동 상태 점검의 연결한 캘린더 하나 조회만 부른다. 캘린더 목록·쓰기·쓰기 직전 다시 읽기는 부르지 않고, 사본 올리기는 사본 표만 읽는다.
- `:sync`는 core가 아니므로 core 사이 엣지를 줄이는 원칙(core 모듈이 `core:common` 대신 internal 사본을 두는 것)의 대상이 아니고, `core:common`을 의존한다.
- `core:auth`에서는 계정 식별자와 인증 상태만 읽는다. 토큰 문자열은 읽지 않는다.

**core → core**
- 아래로만, 순환 없이 긋는다. core는 상위 층(feature·app·`:sync`)을 모른다(§1.2·§1.8).
- 각 core 모듈의 허용·금지 core 의존은 그 모듈 `CLAUDE.md`의 `## 의존성` 절이 정본이다. 거기 허용으로 적히지 않은 core→core 엣지는 금지이고, 새로 열려면 `architect`가 판정한 뒤 그 절에 적는다.
- 토대 모듈(`core:common`·`core:designsystem`)은 어떤 프로젝트 모듈도 의존하지 않는다 — 모든 층이 의존하는 leaf라 엣지 하나가 그래프 전체의 결합이 된다.
- 엣지를 받는 쪽이 프로젝트 의존 0인 모듈이면 순환이 생길 수 없다. 프로젝트 의존을 가진 모듈을 향하는 새 엣지는 순환부터 확인한다(Gradle 프로젝트 순환은 빌드가 실패한다).
- `core:ui → core:analytics`는 `api`로 선언한다 — Compose 계측 확장의 시그니처가 계측 seam 타입을 `core:ui` 공개 API에 올리기 때문이다(§3).
- `core:auth`는 세션 변화가 수렴하는 지점이어도 계측 core를 의존하지 않는다(§3-B).

### 2-A. `:baselineprofile` — 제품 그래프 밖의 계측 모듈

`:baselineprofile`은 `com.android.test` 계측 모듈로, **제품 의존 그래프(`app → feature/* → core/*`) 밖**에 위치한다.

- **app을 의존하지 않고, app도 이를 의존하지 않는다.** `targetProjectPath = ":app"`은 "app을 계측 대상으로 삼는다"는 AGP 배선이지 컴파일 의존이 아니다. app 쪽의 `"baselineProfile"(project(":baselineprofile"))` 선언도 `androidx.baselineprofile` 플러그인이 만든 **프로파일 아티팩트 소비 전용 컨피규레이션**이며 컴파일 클래스패스에 오르지 않는다(= 그래프 화살표 아님).
- **어떤 프로젝트 모듈도 의존할 수 없다.** `com.android.test` 모듈은 외부 라이브러리만 의존한다. 이 제약 때문에 다른 모듈의 testTag 상수를 import하지 못하고 문자열을 복제한다(드리프트 주의 — `performance-measurement` §B-3).
- **역방향 금지:** `feature/*`·`core/*`가 `:baselineprofile`을 알면(참조·의존 모두) 위반이다. app조차 `implementation`으로는 참조하지 않는다.
- 빌드 배선(카탈로그 별칭·플러그인·settings include·루트 `apply false` 등록)은 디스패치 파일 목록에 있으면 `implementer`가 고친다. 벤치마크/생성기 테스트 클래스와 실행 절차 = `performance-measurement` 스킬(§B) 소관.

## 3. "어디에 두는가" 결정 규칙

새 코드/타입을 어디에 둘지 판단할 때:

> **2개 이상의 피처가 읽거나 쓰면 → `core`. 한 피처만 쓰면 → 그 피처의 `data`/`domain` 패키지.**
> **전송 요소(구성된 Retrofit·인터셉터[Header·Auth]·`checkResponse` 언랩 헬퍼·에러 타입·인증 seam·baseUrl)는 항상 `core:network`. "무엇을 요청하는 service interface·DTO"는 피처 `data/remote/`(service·dto·RemoteDataSource)가(예외: 세 피처 이상이 같은 뜻으로 쓰는 한 엔드포인트는 전용 core 모듈 — 지금은 `core:report`, §3), 실패를 잡아 문구를 고르는 일은 피처 ViewModel이 소유(§4).**
> **도메인 타입은 예외 — 공유돼도 `core`/`common`으로 올리지 않는다(Principle A).** 기본은 각 피처 `domain/`(그 피처 전용, `internal`). 정말 여러 피처가 공유하는 도메인만 `:feature:<name>:common:domain` 스코프 서브모듈로 두고 제한적으로 접근한다. **값 enum도 예외가 아니다** — 같은 뜻을 두 피처가 각자 정의하고, 맞추는 것은 타입이 아니라 저장 표현이다(§1.5).
> **비즈니스 조합(여러 스트림 `combine`/`groupBy`/섹션)은 UseCase — Repository가 아니다.** Repository는 raw 도메인 스트림을 얇게 위임(datasource 위임 + ACL)하고, 조합은 domain UseCase가 소유한다(§4-B).

무엇을 어디에 두는가:
- **피처 도메인 타입** → 그 피처 `domain/model/`(전용, `internal`). 공통 도메인 버킷은 없다(§1.5·§4).
- **여러 피처가 진짜 공유하는 도메인(예: User)** → `:feature:<name>:common:domain` 스코프 서브모듈(제한적 접근). singleton 관리가 아니면 공통 제공도 지양한다.
- **여러 피처가 같은 뜻으로 쓰는 값 enum** → 각 피처 `domain/model/`(각자 정의, `internal`). 맞추는 것은 공유 테이블의 저장 표현이고, 왕복은 각 피처 `data/mapper/`의 explicit `when`이 소유한다(§1.5).
- **도메인 enum → 색/문구 매핑** → 그 enum을 소유한 피처 `presentation/component/`(`internal` 확장). `core:ui`는 도메인 타입을 볼 수 없고 `core:designsystem`은 순수 색 슬롯만 노출한다.
- **여러 피처가 쓰는 순수 유틸(시각 스탬프·논리적 하루 등)** → `core:common`. 피처 domain은 이를 import하지 않는다(§1.7).
- **여러 스트림의 비즈니스 조합(`combine`/`groupBy`/섹션)** → 피처 `domain/usecase/`. Repository는 raw 스트림만 얇게 위임한다(§4-B, NIA `UserDataRepository`).
- **데이터 저장·조회** → 피처 `data/repository/`의 **Repository 구현**. 하위 datasource(local=`core:database` DAO·remote=`data/remote/datasource`의 RemoteDataSource·prefs=`core:datastore` 팩토리로 만든 자기 파일)를 조합하고 offline-first·Entity/DTO↔domain ACL 매핑을 담당한다. 인터페이스는 `domain/repository`, 구현은 `data/repository/`(§4-B). 공유(core) Repository는 없다. 서버 동기화는 `:sync`가 소유한다(§1.8).
- **Room Entity/DAO/DB** → `core:database`(공유 영속화, 피처 Repository 구현이 DAO로 소비). 한 피처만 쓰고 공유 테이블과 조인하지 않는 영속화는 피처 `data/local/`의 자기 Room DB다(§3-A).
- **전송 요소** → `core:network`. 실제 서버 통신(피처 소유 service·DTO·RemoteDataSource)은 피처 `data/remote/`가(아래 줄의 예외), 실패를 잡아 문구를 고르는 일은 피처 ViewModel이 소유한다(§1.6·§4).
- **세 피처 이상이 같은 뜻으로 보내는 한 엔드포인트** → 그 엔드포인트 전용 core 모듈(지금은 신고 `core:report`). service·DTO·RemoteDataSource와 서버 상한 같은 전송 규칙만 두고, 도메인 enum·wire 변환·화면 규칙은 각 피처에 남긴다. 공통 Repository(`core:data`)를 되살리는 것이 아니다 — 피처는 자기 Repository에서 이 RemoteDataSource를 조합한다.
- **쓰는 모듈과 읽는 모듈이 다른 prefs** → `core:datastore`(최소). 한 모듈만 쓰는 키는 그 모듈이 `core:datastore` 팩토리로 자기 파일을 만들어 소유한다. 파일 경계와 담는 키의 정본은 `core/datastore/CLAUDE.md`다. 세션 토큰은 여기 두지 않는다(§3-A).
- **토큰 수명주기(메모리 캐시·갱신·강제 로그아웃)** → `core:auth`. 로그인 **화면·프로토콜**과 토큰 **관리**는 다른 관심사다. 피처는 토큰 문자열을 얻을 수 없고(토큰 파일과 그 저장소 타입이 이 모듈 internal이다), 요청에 붙이는 일은 `core:network` seam이 한다.
- **피처 전용 prefs** → 그 피처 `data/`(로컬 seam으로 조합). 피처 전용 저장은 피처 소유다(도메인과 같은 "피처 소유" 원칙).
- **앱 초기화 시 계정 데이터 지우기** → §3-A.
- **외부 진입 링크(알림·위젯 → 앱 안 목적지)의 만들기·해석 인터페이스** → `core:deeplink`, 구현은 목적지 피처. 출처가 키를 만들려면 `core:navigation`과 목적지 api 의존이 필요한데 금지다(§2). 진입을 더해도 목적지 피처만 고친다.
- **OS 음성 인식기(엔진 선택·인식 언어·마이크 권한과 인식 서비스 `<queries>` 선언)** → `core:stt`. 화면·문구·도메인 타입을 모르고, 권한 요청과 계측은 쓰는 피처다.
- **기기 캘린더 제공자 접근(회차 읽기·변경 관찰·목록·쓰기, 식별자·종일 해석, 캘린더 권한 선언)** → `core:calendar`. 화면·문구·도메인 타입·연동 상태·사본 표를 모르고, 권한 요청과 계측은 쓰는 피처다.
- **한 피처 전용 화면 로직·도메인 로직·입력 처리** → 그 피처의 `presentation`·`domain` 패키지.
- **여러 피처가 쓰는 컴포넌트** → `core:ui`(공유 stateful)·`core:designsystem`(무상태 디자인 요소)(§4-C).
- **Compose 계측 확장(스크린뷰 계측·`LocalAnalyticsHelper` 류)** → `core:ui`. 계측 **seam**은 `core:analytics`에 compose-free로 두고 **Compose 결합분만** `core:ui`가 소유한다. 그래서 `core:ui → core:analytics`가 `api`로 열려 있다(§2). ViewModel 주입 경로는 이 확장을 거치지 않고 seam을 직접 쓴다.
- **한 피처 전용 컴포넌트** → 그 피처 `presentation/component/`(§4-C).

> **재도입 신호:** 같은 데이터 접근(저장/조회 + ACL 매핑, 또는 같은 엔드포인트 전송)이 여러 피처 `data/`에 중복되면 `core:data`(공통 Repository) 재도입을 판단한다. 피처 소유의 중복은 의도된 비용일 수 있어 중복 자체가 재도입 이유는 아니다 — 중복을 두기로 한 경로는 중복하는 피처가 하나 더 늘 때마다 다시 판단한다(`justify-or-remove`). 재도입 시 피처는 다시 `core:database`/`core:network` 직접 의존을 걷고 `core:data` 경유로 전환한다. 같은 엔드포인트 **전송**만 겹치면 `core:data`를 되살리지 않고 그 엔드포인트 전용 core 모듈로 전송만 모은다(위 "한 엔드포인트" 줄, `core:report`).

### 3-B. 모듈은 자기 관심사만 안다 — 값을 노출하고 배선은 루트로

§2가 **허용**한다고 그 엣지를 놓아도 된다는 뜻은 아니다. 새 의존을 긋기 전에 한 번 더 묻는다: **이 모듈이 상대를 알아야만 하는가, 아니면 값만 내주면 되는가?**

- **"여기가 그 변화를 관찰하는 유일한 지점"은 *관찰*의 근거지 *그 일을 대신 해줄* 근거가 아니다.** `core:auth`는 세션이 바뀌는 모든 경로가 수렴하는 지점이 맞지만, 그렇다고 계측 벤더를 직접 부르면 **토큰만 아는 모듈이 계측 벤더를 알게 된다**. → 신원 스트림만 노출하고 배선은 컴포지션 루트가 그 한 스트림을 관찰해 처리한다. 수렴 이점은 그대로면서 엣지가 사라진다.
- **debug 편의를 위해 프로덕션 모듈에 public API를 두지 않는다.** seam이 사는 값과 그것이 남기는 공개 표면을 저울질한다 — 같은 목적을 소비 피처 **안에서** 해결할 수 있으면 그쪽이다.
- **초기화·수명 결정은 컴포지션 루트가 한다.** *언제* 시작할지는 루트가(`start()` 호출), *어떻게* 할지는 소유 모듈이. 생성자 부수효과로 관찰을 걸면 시작 시점이 "누가 먼저 주입하느냐"에 달린다.
- **판정 절차는 `justify-or-remove` 스킬**이 정본이다.

### 3-A. DataStore 소유 원칙 + 계정 초기화 좌표 (Principle B)

DataStore도 도메인과 같은 "피처 소유" 원칙을 따른다. 공통화 지양이 기본이되, `core:database`만 예외적으로 공유한다.

- **`core:database`는 공유 유지.** 현 단계 기반이 Database 중심이라 공유 persistence로 수용한다(피처 `data/repository/`의 Repository 구현이 local datasource=DAO로 소비).
- **피처 `data/local/` 셀.** 그 피처만 읽고 쓰는 **로컬 데이터 자리**다 — 사용자의 정보가 저장되고 조회되는 곳이며, 영속(자기 Room DB)이든 프로세스 수명의 메모리 보관이든 여기 속한다. **이것이 있으면 소비자는 보관 클래스를 직접 주입받지 않고 `data/repository/`를 거쳐 도메인 타입으로 받는다** (`data/local` → `data/repository` → 도메인 타입 → presentation·service). presentation이 repository를 직접 부르는 것은 괜찮고 UseCase는 그 피처에 필요할 때만 둔다 — 지켜야 할 것은 계층 개수가 아니라 `data/`에서 나오는 그 방향이다. `core:database`의 DAO를 Repository가 감싸는 것과 같은 모양이라, 피처 밖 local이든 안 local이든 소비 경로가 같다.
- **피처 전용 Room DB.** 그 피처만 읽고 쓰며 공유 테이블과 조인하지 않는 영속화는 피처 `data/local/`이 **자기 Room DB**로 소유한다(`untangle.android.room` 플러그인을 피처에 적용, 스키마는 그 모듈 `schemas/`에 export) — `core:database`에 두면 한 피처만 쓰는 테이블이 공유 SSOT에 섞인다. **다른 피처가 그 테이블을 필요로 하는 순간 `core:database`로 올린다**(다른 feature의 impl을 의존할 수 없어 피처 DB를 다른 피처가 읽을 길이 없다). 그래서 여러 피처의 저장소를 한 번에 비우는 경로(계정 삭제·강제 로그아웃)는 피처 DB를 직접 지울 수 없다 — 저장소를 소유한 모듈이 `core:cache`의 `CacheCleaner`를 구현해 `@IntoSet`으로 등록하고, `core:auth`의 세션 폐기와 세션 없는 콜드스타트가 등록된 삭제를 모두 실행한다 — 언제 지우는지는 `core:auth` 한 곳이 정하고, 피처 DB가 늘어도 app과 `core:auth`는 고치지 않는다. 시작점이 app이고 판정이 피처인 관찰 형상(피처가 인증 상태를 관찰해 스스로 비움)은 피처마다 app에 시작 한 줄과 관찰 코드를 더해 기각했다(changelog 2026-10-19). 아직 등록으로 옮기지 않은 피처 DB의 관찰 코드는 그 모듈 `CLAUDE.md`(`grep -l 'untangle.android.room' feature/*/build.gradle.kts feature/*/impl/build.gradle.kts`)에 있다. 실행 순서와 구현 계약은 `core/auth/CLAUDE.md`와 `core/cache/CLAUDE.md`가 정본이다.
- **`core:datastore`의 공유 키 데이터소스(예: `SettingsPreferencesDataSource`)는 ViewModel이 직접 주입해도 된다** — 원시 값을 읽고 쓰기만 하면 Repository가 위임만 하는 층이 되기 때문이다(`justify-or-remove`). 매핑·여러 값의 조합·다른 데이터소스와의 조합이 생기면 그때 피처 `data/repository/`로 감싼다.
- **`core:datastore`는 쓰는 모듈과 읽는 모듈이 다른 키만 최소한** 유지한다. 피처 전용 prefs는 계정 수명이라도 각 피처 `data/local/`가 자기 파일로 소유하고, 앱 초기화는 `AccountScopedStore` 멀티바인딩으로 비운다 — `core:datastore`에 몰아넣지 않는다. 수명별 파일 구분은 `core/datastore/CLAUDE.md`가 정본이다. **세션 토큰은 계정 수명이어도 여기 두지 않는다** — `core:datastore`를 의존하는 모듈은 누구나 읽을 수 있어 "피처는 토큰 문자열을 얻을 수 없다"를 컴파일러가 지켜 주지 못한다. 토큰은 `core:auth`가 자기 파일에 두고 저장소 타입을 internal로 막는다.
- **계정 초기화 seam은 `core:auth`를 지난다**: 앱 초기화는 계정 키를 먼저 지우고 세션 폐기를 마지막에 부른다. 세션 폐기가 토큰 파일과 인메모리 토큰을 함께 버리고 등록된 삭제(`CacheCleaner`)를 실행하면 인증 상태 관찰자가 시작 흐름으로 복귀시킨다(초기화하는 피처는 로그인 impl을 의존하지 않는다). 세션이 마지막인 이유 — 세션이 먼저 사라진 직후 죽으면 이 경로를 다시 돌 기회가 없어 계정 키가 다음 계정에 남는다. refresh 거절로 세션이 사라지는 경로에서는 계정 키가 남는다. 순서와 지우는 목록의 정본은 `feature/settings/CLAUDE.md`와 그 테스트다.
- **계정 수명 피처 prefs 파일은 `AccountScopedStore` 멀티바인딩으로 앱 초기화가 비운다.** 앱 초기화(settings)는 다른 피처의 impl을 의존할 수 없어 피처 파일을 이름으로 알 수 없다 — 피처가 `@Binds @IntoSet`으로 등록하고 초기화는 등록된 파일을 모두 비운다. 피처 Room DB는 이 좌표가 아니라 위의 `CacheCleaner` 등록으로 비운다.

## 4. Vertical Slice 내부 규칙 (피처 모듈)

화면이 있는 피처의 내부 구조는 **impl 모듈 안의 패키지**로 self-contained하며(api 모듈은 키·키 인자 타입과 자기 키로 가는 `Navigator` 이동 함수만 `public`으로 둔다), `presentation/`·`data/`·`domain/`을 형제로 두고 데이터 레이어(`data/`)를 역할별로 `remote{dto,service,datasource}`·`di`·`repository`(구현)로 나눈다. `di/`는 `data/`의 **직계 자식**(=`data/remote/`·`data/repository/`의 형제)이다. 진입점(`Route` 컴포저블, app이 부르는 entry 함수·오버레이 컴포저블)은 피처 루트 패키지에 두는 유일한 `public`이고, 나머지는 전부 `internal`이다.

```
feature/<name>/impl/src/main/kotlin/com/untangle/feature/<name>/
  <Name>Route.kt              # public 진입점 — 루트 패키지 유지(SSOT). ViewModel 연결
  <Name>Entry.kt              # public entry 함수 — Navigator를 받아 Route 콜백을 목적지 api의 이동 함수에 잇는다
  presentation/               # (불변) Contract·Screen·ViewModel — MVI. §4-A·§4-C
  data/                       # 데이터 레이어 — remote(원격 seam) + repository(구현) + di(Hilt @Module)
    remote/
      dto/                    # @Serializable DTO + DTO→Entity 매퍼
      service/                # 피처 소유 Retrofit service (@GET…: Response<Dto>)
      datasource/             # RemoteDataSource — service 호출 + checkResponse 언랩만 담당하는
                              # 얇은 seam. Repository에 DTO를 돌려준다
    di/                       # ServiceModule(@Provides: 공유 Retrofit → 피처 service) +
                              # RepositoryModule(@Binds: domain 인터페이스 → repository 구현).
                              # remote/·repository/의 형제
    repository/               # Repository 구현 (offline-first; local+remote 조합, ACL/merge 소유,
                              #                     실패는 잡지 않고 던짐 — ViewModel이 잡는다)
  domain/                     # data/·presentation/의 형제
    model/                    # 도메인 값 타입 + UseCase 정책이 던지는 피처 예외
    usecase/                  # UseCase — domain/repository 인터페이스에만 의존
    repository/               # Repository 인터페이스 (도메인 계약)
  # local datasource = core:database DAO — 피처 패키지가 아니라 core 소유. Repository에 주입된다
```

- **presentation/·data/·domain/ = 패키지**(모듈 아님)로 self-contained. `data/`는 `data/remote/`·`di/`·`data/repository/`를 묶는다. (피처 내부 `presentation/`은 공유 UI 모듈 `core:ui`와 별개.)
- **local datasource는 피처 패키지가 아니다** — `core:database`의 DAO가 local datasource이며 `data/repository/` 구현에 직접 주입된다(피처는 `data/remote/`만 소유; local은 core 소유 seam).
- **Hilt `@Module`은 `data/di/`**. `ServiceModule`(공유 `Retrofit` → 피처 service `@Provides`) + `RepositoryModule`(domain Repository 인터페이스 ← `data/repository/` 구현 `@Binds`). `data/repository/`·`data/remote/{dto,service,datasource}`는 구현·매퍼·seam만, `@Module`은 `data/di/`에.
- **진입점(`Route` 컴포저블, app이 부르는 entry 함수·오버레이 컴포저블)만 `public`.** ViewModel·UseCase·Repository(인터페이스·구현)·RemoteDataSource·service·DTO·매퍼·`XxxContract`·Screen은 전부 `internal`.
- 이유: 피처의 내부 구현을 외부(app 포함)에 노출하지 않아야 변경이 모듈 안에 갇힌다. app은 entry 함수만 알면 된다.


### 4-A. presentation — Contract·UiState 배치, State 모양, 네이밍
- 화면당 `internal interface XxxContract` **하나**를 두고, 그 안에 nested 타입을 중첩한다:
  - `data class State(...) : BaseContract.State`
  - `sealed interface Intent : BaseContract.Intent`
  - `sealed interface Event : BaseContract.ReducerEvent` — `reduce(state, event)`의 입력
  - `sealed interface SideEffect : BaseContract.SideEffect`
- ViewModel은 `BaseViewModel<XxxContract.State, XxxContract.Intent, XxxContract.Event, XxxContract.SideEffect>`를 상속한다.
- **개별 `XxxState.kt`/`XxxIntent.kt`/`XxxSideEffect.kt` 파일을 만들지 않는다.**

**배치**
- 처음에는 `presentation/XxxContract.kt` 한 파일에 둔다. 하위 UI 모델(`XxxUiState`)이나 코드 상수가 생기면 `presentation/contract/`로 옮긴다. 화면이 여럿인 피처는 `presentation/<screen>/contract/`에 둔다.
- **`contract/state/`**: State가 싣는 `XxxUiState`와 그 매퍼(`toUiState()`). 파일은 타입마다 하나다.
- **`contract/constants/`**: 리소스가 될 수 없는 코드 상수(직렬화 상태에 저장되는 문구, 서버로 보내는 문구). 분석 이벤트 키는 여기 두지 않고 `XxxAnalytics.kt`가 소유한다.
- **UI 모델·매퍼·상수를 Screen·ViewModel 파일이나 presentation 루트의 별도 파일(`XxxMessage.kt` 류)에 두지 않는다** — 한 파일에 모델·매퍼·상수·문구가 함께 쌓인다.
- 실례는 `find feature/*/impl/src/main -type d -name contract`로 찾는다.

**State 모양**
- 필드는 Screen이나 ViewModel이 **읽을 때만** 둔다. 다른 값에서 계산되는 값은 필드가 아니라 `get()` 프로퍼티로 둔다 — 저장한 파생 값은 원본과 어긋난다.
- **한 대상은 nullable 필드 하나**로 든다. id 필드와 객체 필드로 나누지 않는다 — 두 필드는 서로 어긋나는 상태를 만든다.
- 같은 출처(한 조회·한 구독)가 함께 채우는 값은 하위 `XxxUiState` 하나로 묶는다.
- 같은 조회 결과를 두 필드에 두지 않는다.

**네이밍**
- UI 모델은 `XxxUiState`, 도메인에서 UI로 바꾸는 매퍼는 `toUiState()`.
- State의 Boolean은 **`is`로 시작**한다. 진행 중이면 `isLoading`, 노출 여부면 `isXxxVisible`이다(`get()` 프로퍼티 포함).
- 같은 개념은 도메인과 State에서 같은 이름을 쓴다.
- ViewModel 주입 필드는 타입명을 camelCase로 쓴다(`chatRepository: ChatRepository`). 파일명은 그 파일의 주 선언을 따른다.

### 4-B. Repository — 인터페이스=`domain/repository`, 구현=`data/repository/`
- Repository **인터페이스**는 피처 `domain/repository/`에 둔다. domain UseCase(`domain/usecase/`)는 이 인터페이스에만 의존한다(구현을 모른다).
- Repository **구현체**는 피처 `data/repository/` 패키지에 둔다. 구현체가 하위 datasource — local=`core:database` DAO(주입) + remote=`data/remote/datasource`의 **RemoteDataSource** — 를 **조합**하고 offline-first(Room=SSOT)·Entity/DTO↔domain ACL 매핑을 담당한다. 예외(`HttpResponseException`/`IOException`/기타)는 잡지 않고 던지며, 잡는 자리는 ViewModel(규칙이 있으면 UseCase)이다.
- 이를 domain 인터페이스에 바인딩하는 `@Binds` `RepositoryModule`은 `data/di/`에 둔다(§4).
- 의존 방향: `domain/usecase → domain/repository 인터페이스 ← data/repository/ 구현체(@Binds)`.
- **비즈니스 조합은 UseCase가 소유한다 — Repository는 얇게 유지한다(NIA `UserDataRepository` 참조).** Repository 구현은 하위 datasource별 **raw 도메인 스트림을 그대로 위임**(DAO Flow → domain 매핑)하고 **ACL 매핑 + core:common 유틸이 필요한 저장 값 계산**까지 책임진다(ACL 매퍼는 `data/mapper/`로 추출; 저장 값 계산은 §1.7). 여러 스트림을 `combine`하거나 `groupBy`·섹션으로 묶는 **비즈니스 조합은 Repository가 아니라 domain UseCase**로 옮긴다. 여기서 "조합"(datasource merge, offline-first local+remote)과 "비즈니스 리스트 조합"(여러 도메인 스트림 combine/section)은 구분한다 — 전자는 Repository, 후자는 UseCase.
- **thin pass-through UseCase는 두지 않는다.** Repository 메서드를 그대로 위임만 하는 UseCase는 삭제하고 ViewModel이 `Repository`를 직접 주입한다(NIA 스타일). UseCase는 **조합·규칙 등 실제 로직이 있을 때만** 둔다.
- **UseCase는 다른 UseCase를 주입받지 않는다.** 두 곳 이상이 쓰는 규칙은 Repository 메서드로 내리고, 한 UseCase만 쓰는 규칙은 그 UseCase 안에 둔다. 위 조합 조항과 나뉘는 기준: 여러 스트림을 묶는 조합은 UseCase, 여러 호출처가 공유하는 단일 읽기·쓰기 규칙은 Repository다. UseCase끼리 호출하면 규칙이 어느 층에 있는지 가려져 같은 정규화가 두 층에 중복된다.

### 4-D. data/remote/ + data/di/ — RemoteDataSource seam + service/dto/di
- **`data/remote/service/`**: 피처 소유 Retrofit service interface(`@GET …: Response<Dto>`). `core:network`가 제공한 공유 `Retrofit`로 생성(`data/di/`의 `ServiceModule`).
- **`data/remote/dto/`**: `@Serializable` DTO + DTO→Entity(및 DTO→domain) 매퍼. ACL은 `data/remote/`·`data/repository/`에 갇힌다 — presentation/domain으로 누설 금지.
- **`data/remote/datasource/`**: **RemoteDataSource** — service 호출 + `checkResponse` 언랩만 담당하는 얇은 seam으로, `data/repository/`에 DTO를 돌려준다. **실패 분기는 여기 두지 않는다** — 예외(`HttpResponseException`/`IOException`)는 그대로 전파하고 ViewModel이 잡는다.
- **`data/di/`**: `ServiceModule`(공유 `Retrofit`→피처 service `@Provides`) + `RepositoryModule`(`@Binds`). `di/`는 `data/remote/`·`data/repository/`의 형제(`data/`의 직계 자식).
- **local datasource는 `data/remote/`가 아니다** — `core:database` DAO가 local datasource이며 `data/repository/` 구현에 직접 주입된다(core 소유).

### 4-C. 화면 전용 컴포저블은 `presentation/component/` 서브패키지에 `internal` sibling 파일
- 한 화면에서만 쓰는(비공유) 컴포저블은 그 화면의 `presentation/component/` 서브패키지에 **논리 그룹별 sibling 파일**(카드·섹션·시트·피커처럼 묶음마다 한 파일)로 두고 전부 **`internal`**로 선언한다(`public`은 진입점인 Route·entry 함수뿐이다). `XxxScreen.kt`에는 화면 조립(진입 composable)만 남긴다.
- 파일이 작을 땐 `XxxScreen.kt` 내부에 두어도 되지만, **파일이 커지면 분리**한다. 별도 모듈이 아니라 같은 피처 내부 패키지다(모듈 경계 불변).
- **경계 불변:** 이 컴포저블들은 presentation 계층이라 **피처 domain 타입 참조는 정상**(presentation→domain 단방향)이되, **Entity/DTO 누설은 금지**한다(ACL은 `data/`에 갇힌다, §4-D). 새 `public` 심볼 0 — Route·entry 함수만 `public`.
- **여러 화면/피처가 공유하는 컴포넌트만** `core:designsystem`(무상태 디자인 요소)·`core:ui`(공유 stateful 컴포넌트)로 승격한다.
- 근거: 단일 Screen 파일이 1000줄+로 비대해지면 탐색·리뷰가 어렵다 — 논리 그룹 sibling 파일이 가시성(전부 `internal`)과 vertical slice 경계를 유지하면서 가독성을 회복한다.

## 5. 위반 탐지 방법 (QA용)

지금 그어진 엣지를 모아 §1·§2 규칙과 대조한다. 규칙에 걸리는 화살표가 있으면 위반이다. 명령은 저장소 루트에서 zsh 그대로 돈다.

```
# 모듈별 프로젝트 의존 선언
grep -n 'projects\.' app/build.gradle.kts sync/build.gradle.kts core/*/build.gradle.kts feature/*/build.gradle.kts feature/*/*/build.gradle.kts
# convention plugin이 주입하는 프로젝트 의존 (untangle.android.feature·feature.api 등)
grep -rn 'project(":' build-logic/convention/src/main/kotlin
# 모듈별 적용 plugin — 위 주입이 어느 모듈에 붙는지
grep -n 'id("untangle\.' app/build.gradle.kts sync/build.gradle.kts core/*/build.gradle.kts feature/*/build.gradle.kts feature/*/*/build.gradle.kts
# 해석된 컴파일 클래스패스 (Android 모듈은 전부 env flavor를 가진다)
./gradlew :feature:todo:impl:dependencies --configuration devDebugCompileClasspath
```

"X를 누가 의존하는가"는 첫 명령의 `projects.core.x` 결과와, 두 번째 명령에 X가 있으면 세 번째 명령의 `untangle.android.feature`·`untangle.android.feature.api` 적용 모듈을 합친 것이다. 빌드는 방향 위반을 잡지 못한다(통과해도 위반일 수 있다) — 대조는 리뷰가 한다.

## 6. 새 모듈 추가 시 절차

1. `architect`가 모듈 위치(§1.8 배치 기준·§3)와 그 모듈이 긋는 엣지·받는 엣지를 §2로 판정한다. 규칙이 답하지 않는 엣지는 이 판정에서 정한다.
2. 결정은 changelog 행과 새 모듈 `CLAUDE.md`의 `## 의존성` 절(허용·금지 의존과 그 이유)에 남긴다. 기존 규칙으로 판정되지 않는 새 범주(새 층·새 조건부 엣지)가 생겼을 때만 이 계약 §2를 고친다.
3. `implementer`가 `settings.gradle.kts`에 include + 필요 카탈로그 별칭 등록.
4. 담당 엔지니어가 모듈 디렉토리 + `build.gradle.kts`(convention plugin + 허용된 의존성만) 작성.
5. 리뷰와 `gradle-build-check`로 §5를 검증한다.

> 이 파일이 의존 규칙의 정본이다(지금 그어진 엣지의 정본은 빌드 파일이다). 충돌하는 다른 문서가 있으면 이 파일이 우선한다.
