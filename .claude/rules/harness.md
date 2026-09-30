---
paths:
  - ".claude/agents/**"
  - ".claude/skills/**"
  - ".claude/hooks/**"
  - ".claude/rules/**"
  - ".claude/settings.json"
  - "CLAUDE.md"
  - "AGENTS.md"
---

**하네스 변경 규율:** 하네스(`.claude/agents`·`.claude/skills`·`.claude/rules`·`.claude/hooks`·`.claude/settings.json`·루트 `CLAUDE.md`·루트 `AGENTS.md`) 변경은 테크 스펙·issue·PR·iOS parity issue 없이 main에 바로 커밋·푸시한다 — 소비자가 이 노트북의 세션뿐이라 리뷰할 사람이 없다. 커밋은 생략하지 않는다: 워크트리는 커밋된 파일만 체크아웃하고, 잘못 고친 하네스를 되돌릴 이력이 필요하다. 모듈 `CLAUDE.md`는 코드 구조 문서라 예외가 아니다 — 그 변경을 낳은 issue의 PR에 싣는다(2026-09-15).

**`AGENTS.md` 동조:** Codex가 따르는 리뷰 규칙의 정본은 루트 **`AGENTS.md`의 `## Code Review Rules`** 절이다 — `.claude/rules/`와 `untangle-workflow` 스킬의 규율(의존성 계약·문자열 리소스·주석·구조 근거·PR 범위)을 고칠 때 그 절도 같이 고친다. 한쪽만 고치면 리뷰어가 폐기된 규칙으로 지적한다. Codex는 `.claude/` 하네스를 쓰지 않으므로 `AGENTS.md`는 자족적이어야 한다(2026-09-18).

**고정분:** 루트 `CLAUDE.md`와 `paths` 없는 룰은 매 세션·매 서브에이전트에 실린다. 특정 경로에서만 필요한 규율은 `paths` 룰로, 절차는 스킬로 두고, 루트에는 모든 세션이 알아야 하는 사실만 둔다.
