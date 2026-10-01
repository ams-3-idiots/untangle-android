---
pr: 282
branch: "feat/guest-login-279"
agent_type: "feature-engineer"
model: "sonnet"
description: "feature:settings 로그아웃 제거·문구"
dispatched_at: "2026-09-04T09:19:06.753Z"
ended_at: "2026-09-04T09:23:27.209Z"
calls: 39
base_commit: "3401814d05e79dc349b7c8db8bff7f27451a9b36"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-Documents-Android-Untangle/4d67fc95-019e-40c9-8895-0f445c0785e7/subagents/agent-ade23dbbff6843920.jsonl"
---

작업 디렉터리는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/login-removal-281`입니다(격리된 git worktree, 브랜치 `feat/login-entry-removal-281`). 반드시 이 디렉터리 안에서만 작업하십시오.

GitHub issue #281 "[#278 S3] 로그인 진입점 제거"의 `feature:settings` 몫입니다. `gh issue view 281`(특히 D4)과 `feature/settings/CLAUDE.md`를 먼저 읽으십시오.

**당신이 소유하는 파일은 `feature/settings/` 아래뿐입니다.** `core/auth/`·`feature/login/`·`feature/onboarding/`은 다른 에이전트가 병렬로 수정 중이므로 절대 건드리지 마십시오(읽는 것은 괜찮습니다).

## 할 일 두 가지

### 1. 로그아웃 진입점 제거 (사용자 결정, 2026-09-04)

앱이 게스트 세션 전용이 되면 **로그아웃은 돌아갈 계정이 없어 순수 파괴적 동작**이 됩니다 — 다음 실행에 완전히 새로운 계정이 발급되고 이름·온보딩 상태를 잃으며, 서버에 쌓인 이전 대화만 조용히 고아가 됩니다. 같은 결과를 더 정직하게 제공하는 진입점(아래 2의 "앱 초기화하기")이 이미 있고 그쪽은 `DELETE /me`로 서버 기록까지 지우므로, 로그아웃을 남길 근거가 없습니다.

- 설정 화면의 로그아웃 행과 확인 다이얼로그 제거
- `AccountRepository.logout()`과 그 구현(`AccountRepositoryImpl`의 `tokenManager.signOut()` 호출), 관련 UseCase·Contract Intent·ViewModel 분기·SideEffect 제거
- ⚠️ **`TokenManager.signOut()` 자체는 병렬 작업하는 `core:auth` 에이전트가 지웁니다.** 당신은 호출부만 지우십시오.
- ⚠️ **계정 삭제 경로의 `TokenManager.forgetSession()` 호출은 그대로 남깁니다** — 그것은 로그아웃이 아니라 삭제 뒤 로컬 정리이고 계속 필요합니다.
- 관련 문자열(`settings_row_logout`·`settings_logout_dialog_*` 등) 제거. 지우기 전에 `grep -rn "R.string.<key>"`로 참조가 없는지 확인하십시오.

### 2. "계정 삭제" → "앱 초기화하기" 문구 교체 (D4)

**문구만 바꿉니다. 서버 계약과 동작은 그대로입니다** — `DELETE /me`도, 삭제 뒤 로컬 정리도 변하지 않습니다. 게스트 세션에도 서버에 AI 세션 기록이 남으므로 삭제 경로 자체는 계속 필요합니다.

바꾸는 이유는 **계정을 만든 적이 없는 사용자에게 "계정 삭제"가 무엇을 지우는지 알려주지 못하기 때문**입니다.

- 행 라벨·확인 다이얼로그 제목/본문·실패 스낵바 등 사용자가 읽는 문구를 "앱 초기화" 맥락으로 바꾸십시오. 다이얼로그 본문은 **무엇이 사라지는지**(할 일·이름·대화 기록) 구체적으로 알려주는 쪽이 좋습니다.
- **문자열 키 이름은 바꾸지 마십시오**(`settings_row_delete_account` 등 그대로) — 키가 가리키는 대상은 클래스가 아니라 그 자리의 문구이고, 리네임은 이 작업의 범위가 아닙니다. 값만 바꿉니다.
- **analytics wire 값·이벤트 이름도 바꾸지 마십시오** — 지표 시계열이 갈립니다. 계측 코드가 있으면 그대로 두십시오.
- ⚠️ 값을 바꾼 뒤 **그 모듈 안에 같은 값의 문자열이 생기지 않았는지** 확인하십시오 — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡습니다.

## 문서

`feature/settings/CLAUDE.md`에서 로그아웃 서술을 걷어내고, 이 모듈이 이제 소유하는 파괴적 진입점이 **앱 초기화 하나**라는 것과 그것이 `DELETE /me` + `forgetSession()`이라는 것을 반영하십시오.

## 규율

- 주석 규율: 현재형 제약·근거만. 변경 서사("옛 로그아웃 대신", "#281에서 제거") 금지.
- 지운 심볼을 참조하는 테스트도 함께 정리하되, **계정 삭제 경로 테스트는 반드시 남깁니다**.

## 완료 보고

`./gradlew :feature:settings:compileDevDebugKotlin :feature:settings:testDevDebugUnitTest`를 실행하고 **실제 출력**을 보고하십시오(다른 모듈이 병렬 수정 중이라 앱 전체 빌드는 통합 시점에 제가 돌립니다 — `signOut` 미존재 오류가 나면 그건 예상된 것이니 보고에 적으십시오). 커밋하지 마십시오. 바꾼 문구는 **전후 값을 표로** 보고하십시오.
