---
paths:
  - "**/src/test/**"
  - "**/src/androidTest/**"
---

**프레임워크(실측, 2026-09-28 grep):** JUnit4(94개 파일) + Truth `assertThat`(84개). MockK가 표준(40개) — 직접 만든 fake는 예외다(`feature/widget`의 `FakeWidgetSurface` 1건뿐, 인터페이스가 mock으로 세우기 어려운 경우만). Flow/StateFlow는 Turbine으로 검증한다(8개, `viewModel.uiState.test { awaitItem() }`). 코루틴 테스트는 `runTest`(50개).

**Robolectric:** Room DAO 테스트(`core:database`, 10개)와 Context 의존 피처 테스트(총 16개)에 쓴다 — 순수 JVM 유닛 테스트로 못 돌리는 경우만 `@Config`/`RobolectricTestRunner`.

**MockWebServer:** service·RemoteDataSource 레벨 통합 테스트에만 쓴다(2개뿐 — `core:network`의 `AuthChainTest`, `feature:sync`의 `TaskSyncRemoteDataSourceTest`). 서비스 계약 검증 목적 밖으로 늘려 잡지 않는다.

**테스트 위치:** 어느 층에 테스트를 두는가(`*ViewModelTest.kt` + data 층, `*ContractTest.kt`·`presentation/component/**Test.kt` 금지)는 `.claude/rules/code.md`가 정본이다.

**버릴 것(ECC 원본에 있으나 우리 스택엔 없음):** kotlin.test·JUnit5, Ktor `MockEngine`, SQLDelight, `commonTest` 구조, "mock보다 fake" 원칙 — 우리는 MockK가 표준이고 fake가 예외다.

출처: affaan-m/ECC@e482e579 rules/kotlin/testing.md 형식 (MIT, 고지는 .claude/hooks/LICENSE-ECC)
