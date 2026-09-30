---
pr: 282
branch: "feat/guest-login-279"
agent_type: "core-data-engineer"
model: "sonnet"
description: "core:auth signOut·logout 제거"
dispatched_at: "2026-09-04T09:18:36.991Z"
ended_at: "2026-09-04T09:26:45.330Z"
calls: 41
base_commit: "3401814d05e79dc349b7c8db8bff7f27451a9b36"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-Documents-Android-Untangle/4d67fc95-019e-40c9-8895-0f445c0785e7/subagents/agent-a914ec6abffd60b81.jsonl"
---

작업 디렉터리는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/login-removal-281`입니다(격리된 git worktree, 브랜치 `feat/login-entry-removal-281`). 반드시 이 디렉터리 안에서만 작업하십시오.

GitHub issue #281 "[#278 S3] 로그인 진입점 제거"의 `core:auth` 몫입니다. `gh issue view 281`의 D3(삭제 대상 표)과 `core/auth/CLAUDE.md`를 먼저 읽으십시오.

**당신이 소유하는 파일은 `core/auth/` 아래뿐입니다.** `feature/login/`·`feature/settings/`·`feature/onboarding/`은 다른 에이전트가 병렬로 수정 중이므로 절대 건드리지 마십시오(읽는 것은 괜찮습니다).

## 배경 — 왜 지우는가

앱이 게스트 세션 전용이 되면 **로그아웃이라는 행위가 뜻을 잃습니다.** 돌아갈 계정이 없어서, 로그아웃은 "다음 실행에 완전히 새로운 계정을 발급받고 이름·온보딩을 잃는다"가 됩니다. 그래서 사용자 결정으로 설정의 로그아웃 진입점이 제거되고(다른 에이전트가 `feature:settings`에서 처리), 온보딩 이탈도 세션을 폐기하지 않게 바뀝니다(또 다른 에이전트가 `feature:onboarding`에서 처리). D3의 삭제 대상 표에도 `AuthService`의 `logout`이 들어 있습니다.

즉 **`signOut()`의 호출자가 0이 됩니다.** 저장소 규율상 호출자 0인 코드는 "죽은 코드"와 "배선 누락"을 먼저 가르는데, 이 경우는 진입점 자체를 의도적으로 없앤 것이라 죽은 코드입니다.

## 삭제할 것

- `TokenManager.signOut()`
- `AuthService.logout()`
- `AuthRemoteDataSource.logout()`
- 위와 함께 죽는 것이 있으면 확인해서 정리하십시오. 지우기 전에 `grep -rn "signOut\|\.logout("`로 저장소 전체 참조를 확인하고, `feature:settings`·`feature:onboarding` 밖에 남는 호출자가 있으면 **지우지 말고 보고**하십시오(그 둘은 병렬 작업이 제거하는 중입니다).

## 반드시 남겨야 하는 것

- **`forgetSession()`** — `feature:settings`의 계정 삭제(`DELETE /me` 뒤 로컬 비우기)가 계속 씁니다. 호출자가 살아 있습니다.
- **`RefreshRequestDto`** — `auth/refresh`가 그대로 씁니다. `logout`과 본문 타입을 공유했다고 해서 지우지 마십시오.
- `ensureGuestSession()`·`persist()`·`refreshBlocking()`·`start()`·`authState`·`userId`·`hasSession()` 전부 그대로입니다.
- `forceLogout()`(갱신 거절 시 로컬 비우기)도 그대로입니다. **자동 재발급을 여기에 넣지 마십시오** — 발급 트리거는 시작하기 버튼 하나이고, 갱신이 거절되면 게이트가 시작 화면으로 돌아가 사용자가 그 버튼을 누릅니다. `refreshBlocking`은 mutex를 쥔 채 돌기 때문에 그 안에서 `ensureGuestSession()`을 부르면 재진입 데드락입니다.

## 문서 — `core/auth/CLAUDE.md`

- 상단 역할 서술에서 "서버 세션 폐기"를 걷어냅니다.
- **엔드포인트 소유 경계 표에서 `POST auth/logout` 행을 제거**합니다. 남는 행은 `auth/guest`·`auth/login`(`feature:login` 소유였으나 그것도 사라지므로 실제 상태를 확인해 반영)·`auth/refresh`입니다. ⚠️ `auth/login` 행의 처리는 `feature:login` 담당 에이전트가 그 모듈을 비우는 중이라 **표에서 그 행을 지우되, 확실하지 않으면 지우지 말고 보고**하십시오.
- **"`signOut()` — clear → 폐기" 절 전체를 삭제**합니다.
- "여기 두는 것"의 `TokenManager` 인벤토리에서 `signOut()` 제거.
- 불변식 중 `auth/logout`을 언급하는 문장(`AUTH_SKIP_HEADER`가 붙는 요청 목록 등)을 실제에 맞게 정정하십시오.
- "관련 모듈"의 `:feature:settings`·`:feature:onboarding` 서술을 실제에 맞게 고치십시오 — settings는 이제 계정 삭제(`forgetSession()`)만, onboarding은 세션을 건드리지 않습니다.

## 테스트

`core/auth/src/test/.../TokenManagerTest.kt`에서 `signOut` 관련 케이스를 제거하십시오. **게스트 발급 테스트 8건과 refresh 테스트는 전부 남깁니다** — 특히 `guest - 하이드레이션 전이라 캐시가 비어도 저장된 세션이 있으면 발급하지 않는다`와 `guest - 저장 사본을 읽지 못하면 발급하지 않고 실패한다`는 이 단계의 안전을 지키는 회귀 테스트라 절대 지우면 안 됩니다.

## 규율

주석 규율을 지키십시오 — 현재형 제약·근거만 남기고 변경 서사("옛 로그아웃 대신", "#281에서 제거됨")를 쓰지 마십시오.

## 완료 보고

`./gradlew :core:auth:compileDevDebugKotlin :core:auth:testDevDebugUnitTest`를 실행하고 **실제 출력**을 보고하십시오. 커밋하지 마십시오. 삭제한 심볼과 파일 목록, 그리고 지우려다 남긴 것이 있으면 그 이유를 보고하십시오.
