---
name: module-dependency-contract
description: "Untangle 멀티모듈의 의존성 그래프와 모듈 경계 규칙의 정본(single source of truth). 어떤 모듈이 어떤 모듈에 의존해도 되는지, vertical slice + 공통 API는 core 원칙, 피처 간 격리 규칙을 정의한다. 모듈을 추가/수정하거나 build.gradle.kts에 의존성을 선언하거나 의존성 위반을 검증할 때 반드시 이 계약을 따른다. '의존성', '모듈 경계', 'feature가 뭘 의존', 'core 규칙' 관련 작업 시 사용."
---

# 모듈 의존성 계약 (Single Source of Truth)

Untangle의 모든 모듈 의존성은 이 계약을 따른다. 컴파일이 통과해도 이 규칙을 어기면 아키텍처 위반이다. `gradle-architect`가 이 계약의 권위자이며, `integration-qa`가 강제한다.

## 1. 불변 규칙 (절대 위반 금지)

```
의존 방향:  app  →  feature/*  →  core/*
```

1. **`feature ↛ feature`** — 어떤 피처도 다른 피처를 의존하지 않는다. 피처 간 이동은 `core:navigation`의 NavKey로만.
2. **`core ↛ feature`, `core ↛ app`** — core는 상위 계층을 절대 모른다.
3. **`feature ↛ app`** — 피처는 app을 모른다.
4. **`app`만이 `feature/*`를 의존한다.**
5. **`core:model`은 내부 모듈 의존 0** — 순수 도메인 타입.
6. **피처는 `core:database`/`core:datastore`/`core:network`를 직접 의존하지 않는다** — 모든 영속화·원격(AI 포함) 접근은 `core:data`(공통 API) 경유. 이것이 "공통 API는 core"의 강제 지점.

## 2. 모듈별 허용 의존성 매트릭스

`✓` = 의존 허용. 빈칸 = 금지. 가로(소비자)가 세로(생산자)를 의존.

| 소비자 \ 생산자 | model | common | designsystem | ui | navigation | analytics | datastore | database | network | data |
|---|---|---|---|---|---|---|---|---|---|---|
| **core:model** | — | | | | | | | | | |
| **core:common** | ✓ | — | | | | | | | | |
| **core:designsystem** | | | — | | | | | | | |
| **core:ui** | ✓ | ✓ | ✓ | — | | | | | | |
| **core:navigation** | ✓ | | | | — | | | | | |
| **core:analytics** | ✓ | | | | | — | | | | |
| **core:datastore** | ✓ | ✓ | | | | | — | | | |
| **core:database** | ✓ | ✓ | | | | | | — | | |
| **core:network** | ✓ | ✓ | | | | | | | — | |
| **core:data** | ✓ | ✓ | | | | | ✓ | ✓ | ✓ | — |
| **feature:inbox** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | | | ✓ |
| **feature:chat** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | | | ✓ |
| **feature:todo** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | | | ✓ |
| **app** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | | | ✓ |

**어떤 피처도 `core:network`를 직접 의존하지 않는다.** AI 구체화/분해를 포함한 모든 원격/네트워크 접근은 `core:data`(공통 API) 뒤에 숨긴다. 피처(chat 포함)는 자신의 내부 `data/` 패키지에서 `core:data`를 호출해 오케스트레이션할 뿐이다. 세 피처의 허용 의존성은 동일하다.

`app`은 위 core 외에 `feature:inbox`/`feature:chat`/`feature:todo` 3개를 의존한다(유일한 피처 의존자).

## 3. "어디에 두는가" 결정 규칙

새 코드/타입을 어디에 둘지 판단할 때:

> **2개 이상의 피처가 읽거나 쓰면 → `core`. 한 피처만 쓰면 → 그 피처의 `data`/`domain` 패키지.**
> **전송 계층(Retrofit client·Auth·baseUrl)은 항상 `core:network`. "무엇을 요청·조합할지"는 피처.**

| 무엇 | 위치 | 근거 |
|---|---|---|
| `Item`/`Task`/enum | `core:model` | 전 피처 공유 |
| Item 저장·조회·동기화 | `core:data` (Repository) | 공통 API |
| Room Entity/DAO | `core:database` | 공유 영속화(피처는 직접 접근 금지) |
| 서버리스 클라이언트·Auth | `core:network` | 공유 전송 |
| 한 피처 전용 화면 로직 | `feature:chat/data` 등 | 그 피처만 사용 (예시) |
| 한 피처 전용 도메인 로직 | `feature:todo/domain` 등 | 그 피처만 사용 (예시) |
| 한 피처 전용 입력 처리 | `feature:inbox` 등 | 그 피처만 사용 (예시) |
| 여러 피처가 쓰는 컴포넌트 | `core:ui` | 공유 UI |
| 한 피처 전용 컴포넌트 | 그 피처 `ui/` | 피처 소유 |

## 4. Vertical Slice 내부 규칙 (피처 모듈)

- 피처 내부는 `presentation/`·`domain/`·`data/` **패키지**(모듈 아님)로 self-contained. (피처 내부 `presentation/`은 공유 UI 모듈 `core:ui`와 별개)
- **진입점 Route(예: `InboxRoute`)만 `public`.** ViewModel·UseCase·Repository·Screen은 전부 `internal`.
- 이유: 피처의 내부 구현을 외부(app 포함)에 노출하지 않아야 변경이 모듈 안에 갇힌다. app은 Route만 알면 된다.

## 5. 위반 탐지 방법 (QA용)

각 모듈 `build.gradle.kts`의 `dependencies` 블록에서 `implementation(project(":..."))` / `projects.*` 선언을 수집해 §2 매트릭스와 대조한다. 매트릭스에 없는 화살표가 있으면 위반. Gradle로는 `./gradlew :{module}:dependencies --configuration debugCompileClasspath`로도 확인 가능.

## 6. 새 모듈 추가 시 절차

1. 이 매트릭스에 새 행/열을 추가하고 허용 의존성을 정한다(§3 규칙으로 판단).
2. `gradle-architect`가 `settings.gradle.kts`에 include + 필요 카탈로그 별칭 등록.
3. 담당 엔지니어가 모듈 디렉토리 + `build.gradle.kts`(convention plugin + 허용된 의존성만) 작성.
4. `integration-qa`가 §5로 검증.

> 이 파일이 의존성의 정본이다. 충돌하는 다른 문서가 있으면 이 파일이 우선한다.
