---
paths:
  - "**/*.kt"
  - "**/*.kts"
  - "**/src/*/res/**"
---

**빌드 검증:** `.kt`/`.kts`를 수정한 턴은 종료 전 `gradle-build-check` 스킬로 빌드를 검증한다(`:app:assembleDevDebug`·`:app:assembleProdRelease` green 불변 — 개발 축과 스토어 축이 갈려 한쪽만으로는 못 잡는다. 평소엔 스토어 축을 `:app:hiltJavaCompileProdRelease`로 돌리고 R8 전체 조립은 PR 직전에 한다).

**테스트 범위 규율:** 피처의 유닛 테스트는 `*ViewModelTest.kt`와 data 층(repository · datasource · mapper)에 둔다. **`*ContractTest.kt`와 `presentation/component/**Test.kt`는 만들지 않는다** — State 파생 값과 컴포저블에 딸린 순수 함수를 각자 따로 세우면 테스트 파일이 화면 구조를 따라 늘어나고, 같은 판정을 ViewModel 테스트와 두 벌로 들게 된다. 그 판정이 정말 잠겨야 하면 그것을 쓰는 ViewModel 테스트에 케이스를 더한다(2026-09-17 사용자 지시). 예외: ViewModel이 모르는 화면 상태(시트의 초안, 끌기의 놓을 자리)를 컴포넌트가 스스로 들고 확정할 때만 결과를 돌려주면, 그 계산을 `presentation/util/`에 두고 같은 경로의 테스트로 잠근다(`BlockDropTest`, 2026-10-06 사용자 승인). 그 컴포넌트가 `core:ui`로 올라가면 계산도 `component/`로 함께 옮기고 테스트도 따라간다(`DateSheetDraftTest`, #582).

**주석 규율:** 코드 주석은 **현재형 제약·근거만** 남긴다 — 변경 서사("옛 X 대신", "#N에서 바뀜")·코드가 이미 말하는 what 중복 금지, 이슈 번호는 TODO에만(처리된 TODO는 통삭제). public이 아닌 심볼(`internal`·`private`, 파일 수준 `private` 포함)의 KDoc은 **삭제가 기본**(유지는 "코드만으로 복원 불가 + 다음 편집자가 실수할 사실"일 때만 1~2줄). 모듈 `CLAUDE.md`에 적힌 제약은 KDoc에 다시 쓰지 않는다 — 이 규율이 `internal`만 가리키는 동안 `private` 함수에 다섯 줄 KDoc이 붙은 채 PR에 올라갔다(#893). 선언 위 KDoc이 시그니처·이름·구현이 이미 말하는 사실(null의 뜻, 던지는 예외, 함수·NavKey·단계·상태 값이 하는 일)을 다시 적으면 public이어도 쓰지 않는다(2026-11-12 사용자 지시, PR #901 리뷰). 정본 3층: 검증 가능한 불변식=**테스트** > 모듈 수준 제약=**모듈 CLAUDE.md** > 라인 국소 제약=**그 자리 주석**(2026-07-24, #173).

**구조 근거 규율:** 간접층·우회·방어/수명 관리·의존 엣지·자산 사본을 추가하기 전과 필요성을 질문받을 때 `justify-or-remove`를 쓴다. **"이걸 없애면 무엇이 깨지나?"** 기존 소유자가 보장하는 수명·중복 처리는 재사용하고, 실제 입력 교체·재호출·개별 취소에만 별도 관리를 둔다. "관례·나중에·혹시 몰라서"면 제거하거나 원인을 없앤다. 호출자 0은 죽은 코드인지 배선 누락인지 먼저 가른다. 선례의 조건부 근거는 현재 모듈 `build.gradle.kts`와 대조한다.
