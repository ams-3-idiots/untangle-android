# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onShowSnackbar)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트는 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 의존성
- 허용 매트릭스상 `core:database`는 ✓지만 지금은 선언하지 않는다 — 소비처(저장소)가 생길 때 건다. 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
