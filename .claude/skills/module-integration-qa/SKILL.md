---
name: module-integration-qa
description: "Untangle 멀티모듈의 의존성 규칙 위반, 모듈 간 API 계약 불일치, vertical slice 가시성 누설, 빌드 가능성을 점진적으로 검증하는 절차. Gradle 의존성 그래프 교차 검증, Repository/NavKey/Hilt 경계면 양쪽 동시 읽기, 모듈별 빌드 실행을 담는다. 모듈 검증/QA/빌드 확인/정합성 점검 시 사용."
---

# Module Integration QA — 경계면 정합성 검증 절차

`integration-qa`가 따르는 절차. 핵심: 각 모듈이 개별 컴파일돼도 모듈 *사이* 계약이 어긋나면 아키텍처가 깨진다. **"존재 확인"이 아니라 "양쪽 동시 읽기 교차 비교"**. 시작 시 `module-dependency-contract` 스킬을 Read하여 정본 매트릭스를 확보한다.

## 점진적 실행 (tier별, 누적 방지)
전체 완성 후 1회가 아니라 각 tier 직후 검증한다:
1. **토대 완성 후** → `./gradlew help` 또는 `:app:dependencies`로 설정·convention plugin 로드 검증
2. **각 core 모듈 완성 후** → 의존성 규칙 + Repository/MVI 계약 + `:{module}:compileDevDebugKotlin`
3. **각 피처 완성 후** → NavKey/DI 교차 검증 + 피처 빌드
4. **app 조립 후** → `./gradlew :app:assembleDevDebug :app:assembleProdRelease` 전체(devDebug·prodRelease 두 축 — prodRelease는 R8·리소스 축소를 통과시키는 축이라 devDebug만으로는 못 잡는 실패가 있다) + entryProvider 완전성

## 검증 1: 의존성 규칙 (불변 위반은 최우선)
각 모듈 `build.gradle.kts`의 `dependencies`에서 `project(":...")`/`projects.*` 선언을 Grep/Read로 수집해 매트릭스와 대조. 다음은 즉시 위반:
- `feature:*` → 다른 `feature:*`
- `core:*` → `feature:*` 또는 `app`
- 공유 도메인 타입 모듈(`core:model`류) 재등장 또는 `core`/`common`에 도메인 버킷 등장(#23 이후 금지 — 도메인=피처 `domain/` 소유)
- `app` 외 모듈 → `feature:*`

`feature:*` → `core:database`/`core:datastore`/`core:network`(직접)는 **허용**이다 — 피처 자기 `data/repository/`의 Repository 구현이 이 하위 datasource들을 직접 조합한다(공유 Repository 계층 `core:data`는 #23·TEA-239로 제거됨). 위반은 그 반대 방향(`core:database`/`core:datastore`/`core:network` → `feature:*`/`app`)이다.

보강: `grep -rn "import com.untangle.feature" feature/*/src` 로 피처 간 import 누설을 잡는다(build.gradle엔 없어도 소스에 있을 수 있음).

보강: `grep -rn "^import com.untangle.core.common" feature/*/src/main/kotlin/**/domain` 로 피처 domain의 core:common 의존을 잡는다 — Gradle 매트릭스가 아니라 패키지 경계라 build.gradle.kts 대조로는 안 잡힌다(`module-dependency-contract` §1.7).

## 검증 2: API 계약 경계면 (양쪽 동시 읽기)
| 경계면 | 왼쪽(생산자) | 오른쪽(소비자) | 점검 |
|---|---|---|---|
| Repository | 피처 자기 `domain/repository/` 인터페이스 메서드 | 같은 피처 `domain/usecase/`(호출)·`data/repository/`(구현, `@Binds`) | 메서드명/파라미터/반환 타입 일치, Flow vs suspend 구분 |
| NavKey | `core:navigation` `NavKey` 정의 | 피처 backStack.add / app entryProvider | 키 타입·파라미터 일치, app이 모든 키의 entry를 등록했는가 |
| DI 그래프 | core `@Provides`/`@Binds` | 피처 `@Inject`/`hiltViewModel()` | 주입 요구가 전부 제공되는가(미제공 시 KSP 실패) |
| 네트워크 ACL | `core:network` DTO→Mapper→도메인 | Repository가 기대하는 도메인 타입 | DTO가 도메인으로 매핑되어 새지 않는가 |

특히 주의:
- Repository가 `Flow<List<Item>>` 반환인데 ViewModel이 `suspend`로 호출 → 불일치
- app `entryProvider`에 피처 entry 하나라도 누락 → 런타임 네비게이션 크래시
- core가 `@Binds`로 인터페이스 바인딩을 안 했는데 피처가 인터페이스를 주입 → KSP 실패

## 검증 3: Vertical Slice 가시성
- 피처의 `ui/`·`domain/`·`data/` 내 선언이 `internal`인가. `Route`/`*Entry`만 public이어야.
- `grep -rn "^public \|^class \|^fun " feature/*/src/.../ui` 등으로 비-internal 공개 선언을 찾아 Route 외엔 internal인지 확인.
- 누설은 즉시 위반은 아니나(컴파일됨) 캡슐화 약화 → 리포트에 기록하고 수정 요청.

## 검증 4: 빌드
- 가능하면 tier별 `./gradlew :{module}:compileDevDebugKotlin`, 최종 `./gradlew :app:assembleDevDebug :app:assembleProdRelease`.
- Kotlin 컴파일러 + Hilt/Room KSP가 대부분의 계약 불일치를 빌드 시점에 잡는다(웹/TS와 달리 강력). 따라서 **빌드 성공은 강한 신호**다. 단 의존성 *방향* 위반과 가시성 누설은 빌드가 통과하므로 정적 검증(검증 1·3)이 별도로 필요하다.
- 빌드 불가 환경(SDK/네트워크 없음)이면 정적 검증으로 대체하고 "빌드 미검증"을 명시.

## 리포트 형식
`_workspace/qa/qa-report-{tier}.md`:
```markdown
# QA 리포트 — {tier}
## 통과
- {항목}
## 위반 (수정 필요)
- [규칙] {파일}:{라인} — {설명} → {수정 방향} (책임: {엔지니어})
## 미검증
- {항목} — {사유: 예) 빌드 환경 없음}
## 빌드
- {명령}: {성공|실패} — {핵심 에러}
```

## 통신
- 위반 발견 즉시 책임 엔지니어에게 `파일:라인 + 규칙 + 수정 방법`을 SendMessage. 경계면 이슈는 **양쪽 엔지니어 모두**에게.
- 직접 고치기보다 정정 요청으로 소유권 유지. 단 명백한 오타/누락은 직접 수정 후 통보.
- regression 방지: 재검증 시 이전 리포트의 위반이 해소됐는지 먼저 확인.
