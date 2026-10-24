---
paths:
  - ".claude/agents/**"
  - ".claude/skills/**"
  - ".claude/hooks/**"
  - ".claude/rules/**"
  - ".claude/settings.json"
  - "CLAUDE.md"
  - "AGENTS.md"
  - ".agents/skills/**"
  - ".codex/agents/**"
  - "scripts/*codex*harness*"
  - ".codex/cloud/**"
  - ".codex/CLOUD.md"
---

**하네스 변경 규율:** 하네스(`.claude/agents`·`.claude/skills`·`.claude/rules`·`.claude/hooks`·`.claude/settings.json`·`.codex/cloud`·`.codex/CLOUD.md`·루트 `CLAUDE.md`·루트 `AGENTS.md`) 변경은 테크 스펙·issue·PR·iOS parity issue 없이 main에 바로 커밋·푸시한다. 로컬·클라우드 에이전트의 실행 설정에 적용하며 제품 코드에는 적용하지 않는다. 커밋은 생략하지 않는다: 워크트리는 커밋된 파일만 체크아웃하고, 잘못 고친 하네스를 되돌릴 이력이 필요하다. 모듈 `CLAUDE.md`는 코드 구조 문서라 예외가 아니다 — 그 변경을 낳은 issue의 PR에 싣는다(2026-09-15).

**스킬에는 사실을 두지 않는다:** 스킬은 절차·불변식·판정 기준과 그 근거만 담는다. 지금 코드의 모양(모듈별 의존 목록, 함수의 분기 순서, 필드·클래스 이름과 그 소비처, 컴포넌트·토큰 인벤토리, 모듈 신설·개정 이력)은 쓰지 않는다 — 정본은 코드·테스트·모듈 `CLAUDE.md`이고 결정 이력은 `docs/decisions/changelog.md`다. 스킬은 정본의 위치(파일 경로·검색 명령)만 가리킨다. 판정 질문은 하나 — **"이 규칙을 지키는 기능 PR이 이 줄을 고쳐야 하는가?"** 그렇다면 그 줄은 사실이다. 기능 작업 중 스킬을 고쳐야 할 일이 생기면 사실이 스킬에 들어와 있다는 신호이므로, 그 줄을 정본 자리로 옮기고 스킬에는 규칙만 남긴다. 기능 PR의 diff에 스킬이 섞이면 리뷰가 어려워진다(2026-10-13).

**`AGENTS.md` 동조:** Codex가 따르는 리뷰 규칙의 정본은 루트 **`AGENTS.md`의 `## Code Review Rules`** 절이다 — `.claude/rules/`와 `untangle-workflow` 스킬의 규율(의존성 계약·문자열 리소스·주석·구조 근거·PR 범위)을 고칠 때 그 절도 같이 고친다. 한쪽만 고치면 리뷰어가 폐기된 규칙으로 지적한다. Codex는 Claude의 경로별 규율 자동 주입을 가정하지 않으므로 `AGENTS.md`는 자족적이어야 한다.

**스킬·에이전트 사본 동조:** 절차 정본은 `.claude/skills`·`.claude/agents`다. Codex의 `.agents/skills`는 정본 디렉터리를 상대 링크로 참조하며, `.codex/agents`는 `python3 scripts/sync-codex-harness.py`로 생성한다. 사본을 직접 편집하지 않는다. 정본 변경 뒤 생성과 `--check`를 수행하고, 새 링크·생성 파일도 같은 하네스 커밋에 넣는다. 변환은 경로별 규율을 직접 읽는 Codex 실행 전제를 더하고, 명시된 `effort`를 `model_reasoning_effort`로 옮긴다. Claude 전용 모델 이름은 옮기지 않는다. 이전 사본은 생성기가 표시하는 임시 백업에 보존한다.

`code-explorer`·`planner`의 Codex 어댑터는 조회 기준·근거·적용 제약이 입력에 있는 규율을 재사용하고 누락·충돌·대상 파일 변경 때만 직접 보충한다. 나머지 역할의 직접 읽기 전제는 유지해 독립 리뷰를 탐색 요약으로 대체하지 않는다. 두 역할의 근거 전달·완료·출력 계약은 `untangle-workflow`와 정본 역할 정의를 따른다.

**고정분:** 루트 `CLAUDE.md`와 `paths` 없는 룰은 매 세션·매 서브에이전트에 실린다. 특정 경로에서만 필요한 규율은 `paths` 룰로, 절차는 스킬로 두고, 루트에는 모든 세션이 알아야 하는 사실만 둔다.
