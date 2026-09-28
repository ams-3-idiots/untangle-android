---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "세션 보관을 data/local로 재배치"
dispatched_at: "2026-09-16T10:56:23.716Z"
ended_at: "2026-09-16T11:00:15.674Z"
calls: 22
base_commit: "7366a3084684e402b196f48a794e721c55d6c033"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/8ae0a288-1816-4cb6-bd02-6be8bf7d5106/subagents/agent-ad7bd9b65b7e8b663.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer`이며 브랜치는 `beom84/issue-404`입니다. 이 워크트리에서만 작업하고 원본 저장소로 이동하지 마세요. 트리는 clean하며 최신 커밋은 `7366a308`입니다.

## 배경 — 사용자가 정한 계층 규칙

`data/local/`은 **사용자의 정보가 저장되고 조회되는 자리**입니다. 그리고 **그것이 존재하면 presentation은 repository를 거쳐 그 데이터를 가져가야 합니다.**

지금 `feature:timer`는 그 규칙을 어기고 있습니다. `TimerSessionHolder`가 `data/` 바로 아래에 있고, `TimerViewModel`과 `TimerService`가 **그것을 직접 주입받습니다.**

## 수행할 작업

세션 보관을 `data/local/`로 옮기고, 그 위에 repository를 얹어 소비자가 repository만 보게 합니다. **`TaskRepository`가 `core:database`의 `TaskDao`를 감싸는 것과 대칭**이 되게 하세요.

```
data/
├── local/
│   └── (세션을 실제로 보관하는 곳 — 지금의 TimerSessionHolder가 여기로)
├── repository/
│   ├── SessionRepository.kt   (신설 — local을 감싸 소비자에게 노출)
│   └── TaskRepository.kt      (그대로)
└── (TimerSessionHolder.kt 는 data/ 루트에서 사라진다)
```

### 1. 보관 클래스를 `data/local/`로

`data/TimerSessionHolder.kt`를 `data/local/`로 옮깁니다. **`git mv`를 쓰세요.** 클래스 이름은 그 자리에 맞게 정하되, 이 저장소가 최근 `TimerTaskRepository`→`TaskRepository`, `TimerTask`→`Task`로 **모듈 접두를 떼는 방향**으로 정리했다는 점을 따르세요. `core:network` 계약의 `RemoteDataSource`와 대칭인 이름이 자연스럽습니다.

`@Singleton`은 유지합니다 — 프로세스에 사본이 하나여야 한다는 것이 이 클래스가 사는 이유입니다(#403 U8).

### 2. `data/repository/SessionRepository.kt` 신설

local을 주입받아 소비자에게 노출합니다. 지금 홀더가 공개하는 표면(`session`·`nowElapsed` 두 `StateFlow`와 `set`·`update`·`tick`)을 그대로 이어 주면 됩니다. `TaskRepository`와 같은 형태로 `@Inject constructor`만 두고 인터페이스는 만들지 마세요(이 모듈에 교체 축이 없습니다).

### 3. 소비자를 repository로 돌린다

- `presentation/TimerViewModel.kt` — 홀더 대신 `SessionRepository` 주입
- `service/TimerService.kt` — 홀더 대신 `SessionRepository` 주입

서비스는 presentation이 아니지만 **보관에 직접 닿지 않는다는 규칙은 같습니다.** 세션을 쓰는 쪽도 repository를 지납니다.

### 4. 테스트

`data/TimerSessionHolderTest.kt`가 있습니다. 검증 대상이 `data/local/`의 클래스가 되므로 **테스트 파일도 그 구조를 따라 옮기고** 이름을 맞추세요(`git mv`). `TimerViewModelTest`가 홀더를 대역으로 쓰고 있다면 `SessionRepository` 대역으로 바꾸세요.

### 5. 모듈 문서

`feature/timer/CLAUDE.md`를 고칩니다.
- 인벤토리의 `data/TimerSessionHolder` 항목을 새 위치·이름으로
- `data/repository/SessionRepository` 항목 추가
- **관례에 계층 규칙 한 줄 추가**: `data/local/`은 사용자 정보가 저장되고 조회되는 자리이고, 그것이 있으면 presentation과 service는 **repository를 거쳐** 그 데이터에 닿는다. 보관에 직접 주입받지 않는다.

## 반드시 지킬 것

- **동작은 하나도 바뀌지 않습니다.** 배치와 경유 지점만 바뀝니다. 세션이 메모리에만 산다는 사실도 그대로입니다(디스크 저장은 이 브랜치에서 방금 제거했습니다 — 되살리지 마세요).
- **`core:database`를 건드리지 마세요.** 이 브랜치의 `core/database`는 브랜치 시작점과 바이트 단위로 같은 상태이고 그대로 두어야 합니다.
- **가시성**: 새 심볼은 전부 `internal`입니다.
- **주석 규율**: 현재형 제약·근거만. 변경 서사("옛 홀더 대신", "#404에서 옮김") 금지. 옮기면서 기존 KDoc이 거짓이 되면 고치세요. 작업 후 `.claude/skills/gradle-build-check/scripts/added-comments.sh`로 추가 주석을 훑고 보고하세요.
- **과설계 금지**: repository는 얇은 위임입니다. UseCase를 새로 만들지 마세요 — 이 모듈은 ViewModel이 repository를 직접 부르는 형태입니다(`TaskRepository` 선례).

## 검증

`./gradlew :app:assembleDevDebug :app:assembleProdRelease :feature:timer:testDevDebugUnitTest`

## 보고할 것

- 옮기고 만든 파일 목록과 **고른 클래스 이름들, 그리고 그 근거**
- `TimerViewModel`·`TimerService`가 이제 무엇을 주입받는지
- 빌드·테스트 결과
- 주석 감사 결과

커밋하지 마세요. 통합은 제가 합니다. 보고는 한국어로, 코드 식별자는 원문 그대로.
