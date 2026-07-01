# :core:model — 순수 Kotlin 도메인 타입 (전 모듈 공유)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 앱 전체가 공유하는 **순수 Kotlin 도메인 타입**을 정의한다.
- 내부 모듈 의존이 **0**인 최하위 토대. 모든 core/feature가 여기만 바라보고 서로의 형태에 합의한다.
- 도메인 구체 형태는 **미확정** → 현재는 스캐폴딩(placeholder + 샘플). 제품 스펙 확정 시 채운다.

## 여기 두는 것
- 공유 도메인 타입: 현재 샘플 `Note`(id/content/updatedAt), `ModelPlaceholder`.
- 향후: `Item`/`Task`, 상태·우선순위 enum 등 2+ 모듈이 쓰는 순수 데이터 클래스.

## 여기 두지 않는 것
- **Room/Android 애노테이션·타입** → 영속화 형태는 `core:database`의 Entity. Entity↔domain 매핑은 피처 `data` 패키지의 Repository.
- **직렬화 애노테이션(@Serializable)** → 전송 형태는 `core:network`의 DTO. DTO↔domain 매핑도 피처 `data` 패키지의 Repository.
  - 주의: build.gradle에 serialization 플러그인/의존이 붙어 있으나 **도메인 타입 자체는 애노테이션-free 유지**가 원칙.
- 데이터 접근(Repository)·UseCase·UI → 각각 피처 `data` / 피처 `domain` / core:ui.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음(내부 모듈 의존 0)**. 계약 §1.5 불변.
- 외부 라이브러리: `kotlinx.serialization.json`(plugin 적용) — 단, 도메인 타입에 직렬화 애노테이션은 지양.
- 금지: 모든 `:core:*`/`:feature:*`/`:app` 의존. Android SDK 의존.

## 관례
- 플러그인: `untangle.kotlin.library` (순수 JVM, Android 아님).
- 타입은 immutable `data class`/`enum`/`sealed` 위주. 로직 없는 값 객체.
- 공개 API. 필드 추가 요청은 데이터/피처 엔지니어가 여기로 올린다(피처 특화 형태는 거절).

## 관련 모듈
- `:core:database` — 이 타입의 영속화 Entity를 소유(매핑은 피처 `data` 패키지의 Repository).
- `:core:network` — 이 타입의 전송 DTO를 소유(매핑은 피처 `data` 패키지의 Repository).
- `:core:common`·`:core:ui`·`:core:navigation` — 모두 이 모듈을 의존한다.
