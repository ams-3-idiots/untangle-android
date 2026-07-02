# Untangle iOS — Claude Code 하네스 (드롭인 패키지)

이 폴더는 **미래의 iOS(Xcode) 저장소에 그대로 넣는 Claude Code 하네스**입니다.
새 iOS 저장소 **루트**에 복사하면, 그 폴더에서 `claude`를 켜고 프롬프트를 넣는 순간
우리 아키텍처 컨텍스트(`CLAUDE.md`)가 자동 로드되고, 에이전트 8종·스킬 6종이 자동 발견됩니다.

## 구성
- `CLAUDE.md` — iOS 프로젝트 루트 컨텍스트(자동 로드). 하네스·의존성 정본·스택·확정 축.
- `.claude/agents/` — 에이전트 팀 8종
  - tuist-architect · core-foundation-engineer · core-data-engineer · network-engineer
  - analytics-engineer · performance-engineer · feature-engineer · integration-qa
- `.claude/skills/` — 스킬 6종
  - ios-architecture-orchestrator · module-dependency-contract · tuist-convention-setup
  - core-module-scaffold · feature-module-scaffold · module-integration-qa
- 정본 가이드 `../iOS-Porting-Guide.md` (부트스트랩이 iOS 저장소의 `docs/ios/`로 함께 복사)

## 사용법
1. iOS 저장소를 만든다 (예: `tuist init` 또는 빈 git 저장소).
2. 이 하네스를 iOS 저장소 루트에 복사:
   ```bash
   ./bootstrap.sh /path/to/UntangleiOS
   ```
   수동으로 하려면: `CLAUDE.md`와 `.claude/`를 iOS 저장소 **루트**로,
   `iOS-Porting-Guide.md`를 iOS 저장소의 `docs/ios/`로 복사.
3. iOS 저장소에서 `claude` 실행 → `CLAUDE.md` 자동 로드, `.claude/agents`·`.claude/skills` 자동 발견.
4. 프롬프트 예시:
   - "ios-architecture-orchestrator로 Tuist 토대 + Core 모듈(Common/DesignSystem/Navigation) 스캐폴딩해줘"
   - "feature todo를 TCA로 스캐폴딩(State/Action/Reducer/View + 진입점 public)"
   - "module-dependency-contract 기준으로 지금 의존성 위반 있는지 검증해줘"

## 주의
- Claude Code는 **저장소 루트**의 `CLAUDE.md`·`.claude/`만 자동 로드합니다.
  반드시 iOS 저장소 루트에 두세요 (이 `docs/ios/harness/` 위치가 아니라).
- 이 하네스는 현재 Android 저장소 안에서는 활성화되지 않습니다
  (중첩 `.claude`는 Claude Code가 자동 발견하지 않음). 이식용 **스테이징**일 뿐입니다.
- 코드를 실제로 옮기기 전에 `docs/ios/iOS-Porting-Guide.md`의 매핑 테이블(§1)과
  이식 플레이북(§13)을 먼저 읽으세요.
