---
name: gradle-build-check
description: "Untangle 코드 수정 후의 경량 빌드 검증 절차 — 코드를 고친 뒤, 커밋/PR 전, 작업 완료 보고 전에는 반드시 이 절차로 컴파일을 확인하라. '빌드 확인', '컴파일 체크', '빌드 돌려', '되는지 확인', 코딩 완료 직후 + 후속(다시 빌드/재검증/에러 고친 뒤 재확인) 시 사용. 경계: 의존성 그래프·모듈 계약 정합성 검증은 module-dependency-contract 스킬 기준 리뷰 소관 — 이 스킬은 '컴파일/조립이 되는가'만 빠르게 답한다."
---

# Gradle Build Check — 경량 빌드 검증

코드 수정 → 완료 보고 사이의 최소 관문. **프로젝트 불변: `:app:assembleDevDebug`와 `:app:assembleProdRelease`가 항상 green** — 이걸 깨뜨린 채로 작업을 끝내지 마라. 두 축을 다 도는 이유: devDebug에서는 release·prod 소스셋(`core:analytics`·`core:ui`·`feature:login`의 Hilt 모듈 등)이 컴파일되지 않고, prodRelease만 R8(minify·리소스 축소)·lintVital을 통과시킨다. 다만 R8은 증분이 없어 매번 전 코어를 쓰므로 평소(§2)에는 prodRelease를 컴파일·Hilt 그래프까지만 돌리고, 전체 조립은 §3에서 한다.

## 0. 실행 환경 (그대로 믿어라 — 손대지 말 것)

- **JAVA_HOME 수동 설정 불필요.** 데몬 JVM은 `gradle/gradle-daemon-jvm.properties`(`toolchainVersion=17`)로 핀되어 있고, JDK 17이 없으면 `settings.gradle.kts`의 foojay resolver가 자동 프로비저닝한다(`gradle.properties` 주석 참조). 시스템 기본 JDK가 22여도 상관없다 — 환경변수를 건드리지 마라.
- **SDK 경로**: 본 저장소 루트의 `local.properties`(`sdk.dir`)가 정본. 없으면 `ANDROID_HOME`, `ANDROID_SDK_ROOT` 순서로 유효한 SDK 경로를 찾는다. 환경변수가 없는 Mac에서만 `$HOME/Library/Android/sdk`를 마지막 대안으로 쓴다. Linux에서는 설치된 SDK를 환경 설정에 등록하며 Mac 경로를 만들지 않는다. 클라우드 준비와 설치만 확인한 검증의 범위는 `.codex/CLOUD.md`를 따른다.
- 모듈 경로 문법은 **콜론 계층**이다(`settings.gradle.kts` 확인): `:app`, `:feature:<x>:api`·`:feature:<x>:impl`(화면이 있는 피처는 두 모듈, 화면 없는 `:feature:notification`·`:feature:widget`은 하나), `:core:common|designsystem|ui|navigation|analytics|datastore|database|network|auth|cache`(`cache`만 순수 Kotlin이라 flavor 없는 `:core:cache:compileKotlin`·`:core:cache:test`), `:baselineprofile`. `:feature-todo`나 `:feature:todo`(impl 없이) 같은 표기는 존재하지 않는다.

## 1. 빠른 검증 (수정 모듈만)

수정한 모듈만 컴파일 — KSP(Hilt/Room)도 이 태스크에 딸려 돈다:

```bash
./gradlew :feature:todo:impl:compileDevDebugKotlin     # 예: feature:todo impl만 고쳤을 때
./gradlew :core:navigation:compileDevDebugKotlin
```

(태스크명은 dry-run으로 실존 확인됨. "task not found"가 나오면 `./gradlew :<module>:tasks`로 실제 이름 확인 — AGP 9 built-in Kotlin 환경.)

단, 모듈 단독 컴파일 성공 ≠ 앱 조립 성공(app의 entryProvider/DI 조립은 별개). 소비자 쪽(app 또는 의존하는 상위)이 영향권이면 곧장 §2로.

테스트도 개발 중에는 실패를 확인할 최소 대상부터 돈다. 새 테스트의 RED/GREEN이나 한 실패의 재현에 루트 집계 태스크를 쓰지 않는다.

```bash
./gradlew :app:testDevDebugUnitTest --tests '*PendingDeepLinkNavigationTest*'
./gradlew :feature:todo:impl:testDevDebugUnitTest --tests '*TodoViewModelTest*'
```

## 2. 기본 검증 (대부분의 경우 이걸로 충분)

```bash
./gradlew :app:assembleDevDebug :app:hiltJavaCompileProdRelease
```

- devDebug는 APK 조립까지, prodRelease는 전 모듈 컴파일 + KSP + Hilt 그래프 검증까지 한다(R8·dex·lintVital 제외, dry-run 확인). **작업 완료 보고 전 최소 1회 필수.**
- 의존성(`libs.versions.toml`·`build.gradle.kts`)이나 `proguard-rules.pro`를 바꾼 턴은 R8 실패("Missing class")가 날 수 있으므로 §3의 전체 조립으로 확인한다.
- 첫 빌드/콜드 데몬은 수 분 걸릴 수 있다 → `run_in_background`로 실행하고 다른 정리를 진행. 이후 incremental은 빠르다.

## 2-b. 주석 감사 (`.kt`를 고친 턴은 빌드와 함께 필수)

```bash
.claude/skills/gradle-build-check/scripts/added-comments.sh            # 업스트림 대비 (없으면 미커밋 변경만)
.claude/skills/gradle-build-check/scripts/added-comments.sh <base-sha>  # 브랜치 전체를 볼 때
```

- 이번 변경이 새로 넣은 주석을 `파일:실제 줄 번호 [KDOC|comment|inline]`으로 한 줄씩 나열한다 — `.kt`·`.kts`의 `//`·`/* */`·KDoc·코드 뒤 주석, `.xml`의 `<!-- -->`(여러 줄 포함), `.pro`·`.toml`의 `#`, untracked 새 파일까지. **판정은 줄마다 질문 하나** — "이 주석을 지우면 다음 편집자가 무엇을 잘못하나?" 답이 없으면 지운다. 답이 있으면 그 사실만 현재형 1~2줄로 줄인다.
- **삭제가 기본인 것**(코드가 이미 말한다): `internal`/`private` 심볼의 서술형 KDoc · 함수 이름·쿼리·시그니처를 풀어 쓴 문장 · 테스트 이름을 되풀이한 KDoc · 이 함수가 "무엇을 하는지"만 적은 문단 · 변경 서사("옛 X 대신", "#N에서 바뀜", "지우는 것이 아니라 옮기는 것이다" 같은 설계 회고). 모듈 수준 제약은 모듈 `CLAUDE.md`, 검증 가능한 불변식은 테스트가 정본이라 그 자리 주석에 되풀이하지 않는다.
- **남기는 것**: 코드만으로 복원할 수 없고 다음 편집자가 실수할 사실 — 실행 순서 제약("관찰자가 쓰기 전에 읽는다"), 값이 물러서면 안 되는 이유(id 재발급), 플랫폼 제약(Robolectric SDK 상한), 외부 계약(서버 와이어 값). 한 줄이면 `//`, 두 줄을 넘기면 다시 의심한다.
- 완료 보고에 감사 결과를 한 줄 적는다: "추가 주석 N줄, 남긴 근거: …" 또는 "추가된 주석 없음".

## 3. 최종 검증 (PR 직전, 최종 입력에 한 번)

```bash
./gradlew :app:assembleDevDebug :app:assembleProdRelease :app:lintDevDebug
```

- 프로젝트 불변(두 축 assemble green)을 실제로 확인하는 유일한 자리다 — GitHub Actions 워크플로가 없어 로컬 외 관문이 없다. prodRelease를 빠뜨리면 R8·리소스 축소·lintVital 실패를 못 잡는다.
- 이 프로젝트에 **별도 lint 설정은 없다**(build-logic·모듈 build.gradle.kts 어디에도 `lint {}` 블록 없음) — `:app:lintDevDebug`는 AGP 기본 태스크로 동작한다(dry-run 확인됨). 결과는 `app/build/reports/lint-results-devDebug.html`.
- 리뷰에서 반영할 코드·테스트 수정과 문서 동조를 끝낸 **최종 입력**에 이 관문을 한 번 실행한다. 수정 전 기준선을 잡거나 중간 커밋마다 이 관문을 반복하지 않는다. 실패 재현과 RED/GREEN은 §1의 대상 테스트로 확인한다.

### 최종 유닛 테스트 범위

| 변경 영향 | 최종 명령 | 이유 |
|---|---|---|
| 한 모듈의 production/test 변경 | `./gradlew :<owner>:testDevDebugUnitTest` | 변경을 소유한 모듈의 suite가 기본 범위임 |
| 여러 모듈 변경 | 각 변경 모듈의 `testDevDebugUnitTest` | 바뀐 모듈의 suite만 한 명령에 나열함 |
| 공개 계약·DI 배선·공유 저장/네트워크 동작 변경 | 변경 모듈 suite + 영향받는 소비 모듈 suite | 해당 계약·동작을 실제로 사용하는 소비자의 테스트만 관련됨 |
| 어느 모듈이든 `res/values*/strings.xml` 변경 | 소유 모듈 suite + `./gradlew :app:testDevDebugUnitTest --tests '*StringResourceHygieneTest*'` | 모듈 내부 값 중복 검사는 app의 저장소 hygiene 테스트가 소유함 |
| `build-logic`·Gradle 설정·버전 카탈로그·의존성 그래프·Room schema/migration 변경 | 테스트 컴파일·실행 입력이 달라진 모듈 suite | 설정 파일을 건드렸다는 이유만으로 무관한 모듈 테스트를 포함하지 않음 |
| 문서·하네스만 변경 | 실행하지 않음 | 코드·테스트 입력이 바뀌지 않음 |

관련 모듈은 변경 파일의 소유 모듈에서 시작해 `build.gradle.kts`의 프로젝트 의존성, import, DI 배선을 따라 **바뀐 계약·동작을 실제로 소비하는 곳까지만** 특정한다. 단지 `app`까지 전이 의존한다는 이유로 모든 중간·형제 모듈 테스트를 넣지 않는다. 컴파일·DI 조립은 위 assemble 축이 확인한다.

`./gradlew testDevDebugUnitTest`는 관련 모듈을 특정하지 못했을 때의 폴백이 아니다. 공용 테스트 실행 규칙처럼 변경이 실제로 모든 테스트 모듈의 입력을 바꿔, 위에서 특정한 집합이 전 모듈과 같을 때만 단축 명령으로 쓴다. 저장소 전체 입력을 읽는 hygiene 테스트는 그 입력이 바뀔 때 해당 클래스만 추가한다.

## 4. 결과 처리

- **성공 = 한 줄 보고**(실행한 태스크 이름 그대로, 예: "`:app:assembleDevDebug`·`:app:hiltJavaCompileProdRelease` green"). 로그를 길게 인용하지 마라.
- **실패 = 첫 에러에 집중.** Gradle/Kotlin은 첫 에러 뒤로 연쇄 에러를 쏟아낸다 — 출력에서 **첫 번째** `e: file://.../Foo.kt:12:34` 를 `[경로:라인]`으로 특정해 고치고 재실행. 뒤쪽 에러를 따라가며 헤매지 마라.

## 5. 흔한 함정 → 처방

| 증상 | 원인 | 처방 |
|---|---|---|
| `Unresolved reference: libs.xxx` (build.gradle.kts) | 카탈로그 미등록 | `gradle/libs.versions.toml`에 별칭 추가 |
| `Unresolved reference` (다른 모듈의 타입) | 모듈 의존 미선언 또는 `internal` 가시성 | **먼저 `module-dependency-contract` 스킬로 허용 여부 확인** 후에만 `implementation(projects.xxx)` 선언. 금지 방향이면 설계를 고쳐라(의존을 추가하지 말 것) |
| `[Dagger/MissingBinding]`, KSP 실패 | `@Module`/`@Binds`/`@Provides` 배선 누락, `@AndroidEntryPoint`/`@HiltViewModel` 누락 | 에러 메시지의 요구 타입 기준으로 제공처 배선 |
| `SDK location not found` | `local.properties` 없는 체크아웃 | `ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew ...` |
| 유령 같은 캐시성 실패(방금 지운 심볼 참조 등) | KSP/incremental 캐시 오염 | **이때만** `./gradlew clean` — 평소엔 incremental을 신뢰하고 clean 남발 금지 |

<!-- learn-eval 2026-09-28 -->
**비ASCII 경로 워크트리:** 경로에 한글 같은 비ASCII 문자가 있으면 Gradle의 프로젝트·소스셋 간 심볼 해석이 깨지는데, 증상이 코드 오류로 위장한다. 외부 라이브러리는 정상인데 다른 모듈 심볼(예: `core:ui`가 보는 `core:analytics`·`core:designsystem`)이 전부 unresolved로 쏟아지고, 의존 모듈은 개별 컴파일되며 `dependencies`에도 정상으로 나온다. 같은 모듈의 test 소스셋이 main 심볼을 못 보는 형태도 있다 — 이때 `:app:assemble*` 두 축은 통과하고 `test*UnitTest`만 실패한다. 판별은 같은 커밋을 ASCII 워크트리(`git worktree add -f /Users/beom/orca/workspaces/untangle-<topic>-ascii --detach <branch>` + `local.properties` 복사)에서 빌드하거나 `gh run list`로 CI가 green인지 보는 것이다. 이미 비ASCII 경로에서 작업 중이면 편집은 거기서 하고 빌드·테스트만 ASCII 워크트리에서 돌린 뒤 그 사실을 보고한다.

## 6. 이 스킬이 하지 않는 것

- 의존성 방향 위반·vertical slice 가시성 누설·모듈 간 계약 불일치 탐지 → **리뷰**(`module-dependency-contract` 기준) (빌드는 방향 위반을 잡지 못한다 — 통과해도 위반일 수 있음).
- 에뮬레이터 실행·화면 확인 → **verify-screen**.
- 성능 측정 → **performance-measurement**.
