---
pr: 282
branch: "feat/guest-login-279"
agent_type: "feature-engineer"
model: "sonnet"
description: "feature:onboarding 이탈 동작 변경"
dispatched_at: "2026-09-04T09:19:30.706Z"
ended_at: "2026-09-04T09:31:45.753Z"
calls: 62
base_commit: "3401814d05e79dc349b7c8db8bff7f27451a9b36"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-Documents-Android-Untangle/4d67fc95-019e-40c9-8895-0f445c0785e7/subagents/agent-ae649279f47b5ad5a.jsonl"
---

작업 디렉터리는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/login-removal-281`입니다(격리된 git worktree, 브랜치 `feat/login-entry-removal-281`). 반드시 이 디렉터리 안에서만 작업하십시오.

GitHub issue #281 "[#278 S3] 로그인 진입점 제거"에 딸린 `feature:onboarding` 변경입니다. `feature/onboarding/CLAUDE.md`를 먼저 읽으십시오.

**당신이 소유하는 파일은 `feature/onboarding/` 아래뿐입니다.** `core/auth/`·`feature/login/`·`feature/settings/`는 다른 에이전트가 병렬로 수정 중이므로 절대 건드리지 마십시오(읽는 것은 괜찮습니다).

## 고쳐야 할 것

지금 온보딩 이름 입력에서 **뒤로가기를 누르면 `SignOutUseCase`가 돌아 세션이 폐기**됩니다(`presentation/OnboardingViewModel.kt`의 뒤로가기 분기 → `domain/usecase/SignOutUseCase.kt` → `TokenManager.signOut()`).

그 동작은 계정 로그인 시절에는 말이 됐습니다 — 세션을 버리면 로그인 화면으로 돌아가 다른 계정으로 다시 들어올 수 있었기 때문입니다. **게스트 세션에서는 성립하지 않습니다.** 서버 발급이 멱등하지 않아서, 뒤로가기를 누를 때마다 그 사용자는 새 계정을 하나씩 만들게 됩니다. 이것은 앞 단계(S1)의 R1이 막으려던 계정 증식 그 자체이고, 서버에는 이름조차 없는 빈 계정이 쌓이며 429 rate limit에도 더 빨리 닿습니다.

## 어떻게 고치는가 (사용자 결정, 2026-09-04)

**세션은 유지하고 앱을 종료합니다.**

- `SignOutUseCase` 호출을 제거하고, 뒤로가기가 **Activity를 종료**하도록 바꾸십시오(세션·이름 제안·저장된 어떤 것도 건드리지 않습니다).
- 다음 실행에 **같은 계정으로 온보딩을 이어서** 하게 됩니다 — 게이트가 `authState=Authenticated ∧ userName==null`을 보고 다시 온보딩을 그립니다. 그것이 의도된 동작입니다.
- `domain/usecase/SignOutUseCase.kt`는 호출자가 사라지므로 **삭제**하십시오. ⚠️ `TokenManager.signOut()` 자체는 병렬 작업하는 `core:auth` 에이전트가 지웁니다 — 당신은 이 모듈의 UseCase와 호출부만 지우십시오.
- 종료 방법은 이 저장소의 기존 관례를 따르십시오. `feature ↛ app` 이므로 Activity를 직접 참조할 수 없습니다 — **다른 피처가 화면을 벗어날 때 쓰는 방식(SideEffect + Route에서 처리, 혹은 `LocalActivity`/`BackHandler` 조합)을 먼저 grep으로 찾아 같은 형태로 맞추십시오.** 새 패턴을 만들지 말고 있는 것을 재사용하십시오.

## 문서

`feature/onboarding/CLAUDE.md`에서 "이탈 시 로그아웃" 서술을 걷어내고, **왜 이제 세션을 건드리지 않는지**(발급이 멱등하지 않아 이탈마다 계정이 증식한다)를 한 줄로 남기십시오. 이것은 코드만으로는 복원할 수 없고 다음 편집자가 "이탈했으면 세션도 비워야 하지 않나"라고 되돌리기 쉬운 사실입니다.

## 규율

- 주석 규율: 현재형 제약·근거만. 변경 서사("옛 signOut 대신", "#281에서 바뀜") 금지.
- 테스트를 함께 갱신하십시오. `OnboardingViewModelTest`에 `signOut` 검증이 2건 있습니다(`coVerify(exactly = 1) { tokenManager.signOut() }` 등). **그 자리를 비우지 말고 "뒤로가기가 세션을 건드리지 않는다"를 단언하는 테스트로 바꾸십시오** — 이 회귀는 조용히 계정을 증식시키므로 테스트가 반드시 막아야 합니다.

## 완료 보고

`./gradlew :feature:onboarding:compileDevDebugKotlin :feature:onboarding:testDevDebugUnitTest`를 실행하고 **실제 출력**을 보고하십시오. 커밋하지 마십시오. 뒤로가기 종료를 어떤 기존 관례로 구현했는지(어느 파일을 참고했는지) 함께 보고하십시오.
