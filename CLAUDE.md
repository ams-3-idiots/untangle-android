# Untangle

ADHD 사용자의 "적어두기만 하고 시작 못 함"을 AI 생각정리로 해결하는 Android 앱.
멀티모듈 + vertical slice 아키텍처. 피처 모듈: **login · chat · todo · settings · notification · onboarding**(notification만 화면이 없다). 제품 동작 정본: `docs/product/screen-flow-v1.md`.

## 하네스: Android 멀티모듈 아키텍처

**목표:** core/feature 모듈을 vertical slice(+공통 API는 core)로 스캐폴딩·구현하고, 모듈 간 의존성을 에이전트 팀으로 관리·검증한다.

**트리거:** 아키텍처 구성·모듈 추가/수정·의존성 배선/검증·build-logic·core/feature 구현 요청 시 `untangle-architecture-orchestrator` 스킬을 사용하라(빌드 토대는 `gradle-convention-setup`, 모듈 간 정합 검증은 `module-integration-qa`로 위임). 단일 파일 질문이나 사소한 편집은 직접 응답 가능.

**빌드 검증:** `.kt`/`.kts`를 수정한 턴은 종료 전 `gradle-build-check` 스킬로 빌드를 검증한다(`:app:assembleDevDebug`·`:app:assembleProdRelease` green 불변 — 개발 축과 스토어 축[R8]이 갈려 한쪽만으로는 못 잡는다).

**작업 브리핑:** substantive 작업은 `superpowers:brainstorming`(spec) → `superpowers:writing-plans`(플랜)로 확정하고, 종료 시 `superpowers:verification-before-completion`으로 대조한다. Superpowers 기본값 위에 이 저장소가 덮어쓰는 **적용 델타 4건**:
- **테크 스펙 단계** — `brainstorming`(설계 합의) 다음, issue 생성 **앞**에 테크 스펙을 쓴다: 10절 양식(요약/배경/목표/계획/보안·리스크/초안 이후 수정/마일스톤/질문/QA 히스토리/체크리스트, `.github/ISSUE_TEMPLATE/tech-spec.md`)을 **부모 issue 본문**에 채우고 사용자 검토를 받는다. 스펙 없이 issue를 먼저 만들지 않는다. issue 작성은 **표 우선** — 부모는 테크 스펙, 파일 목록·검증 세부는 sub-issue로 내린다(2026-09-03, #254).
- **기록처** — spec·플랜은 `docs/superpowers/{specs,plans}/*.md`가 아니라 **GitHub issue 본문**에 쓴다(저장소 안에 브리프 파일 금지). 두 스킬 모두 "User preferences for location override this default"를 명시하므로 규약 위반이 아니다. 작업 추적은 Android GitHub issue로 일원화 — Linear 티켓은 만들지 않는다(2026-07-07, #65).
- **산출물 4범주** — `writing-plans`의 **Global Constraints** 블록에 코드·문서·프로세스·검증 증거 4범주를 전부 적는다(해당 없으면 "해당 없음" 명시). `verification-before-completion`의 대조는 **플랜에 있는 것만** 훑으므로, 플랜에 안 들어간 문서·프로세스 산출물은 모든 항목이 ✅인 채로 유실된다 — `.github/ISSUE_TEMPLATE/task.md`가 그 망라를 강제한다.
- **비발동 조건** — `brainstorming`의 HARD-GATE("아무리 단순해도 설계 승인 전 착수 금지")는 **정보성 질문·단일 파일 사소 수정**(오타·주석·한 줄 값 조정)에 한해 면제한다.

⚠️ `superpowers:using-git-worktrees`는 6.x부터 프로젝트 `.worktrees/`에 워크트리를 만든다 — 이 저장소는 **비ASCII 경로에서 Gradle 프로젝트 간 의존성 해석이 깨지므로**(실측) 저장소 경로가 ASCII인지 먼저 확인한다.
⚠️ `superpowers:subagent-driven-development`는 v6.0.0에서 태스크당 리뷰가 2단계(spec→품질) → **단일 reviewer 2 verdict**로 통합됐다. 함께 도입된 규율 하나를 이 저장소도 따른다 — **모든 subagent dispatch는 모델을 명시한다**(미지정 시 세션 최상위 티어를 상속해 한 실행의 reviewer 26개가 전부 top tier로 돌았다는 실측이 근거). 이 저장소는 위임·병렬 실행이 기본이라(아래 "실행 방식") 그 비용이 가장 크게 나타나는 쪽이다.

**커밋 규율:** substantive 작업의 커밋은 **작업 단위별로 쪼갠다**(배선·모듈별·문서 등 독립 단위마다 커밋) — 한 번에 몰아 커밋하지 않는다. 리뷰·되돌리기·이력 추적이 쉬워진다(2026-07-13, #122).

**PR 규율:** 하나의 PR은 **하나의 issue만** 닫는다 — 여러 sub-issue를 한 브랜치에 몰지 않는다. 리뷰 단위가 그 issue의 완료 판정과 1:1이라야 무엇을 검증하는 PR인지 흔들리지 않고, 되돌릴 때도 issue 단위로 끊긴다. 선행 issue가 있으면 그 브랜치를 base로 삼아 쌓는다(stacked PR — 앞이 머지되면 base가 자동으로 main이 된다). 문서·변경 이력 갱신은 그 변경을 낳은 issue의 PR에 함께 싣는다(2026-09-09, #312·#313). **사용자에게 보이는 화면을 바꾼 PR은 캡처를 반드시 싣는다** — 표면이 새로 생겼으면 **생긴 것만**, 이미 있던 것을 고쳤으면 **전후를 나란히** 놓고 무엇이 달라졌는지 한 줄로 적는다. 글로만 적으면 리뷰어가 무엇이 달라졌는지 앱을 켜 봐야 알고, 머지 뒤에는 그 시점의 화면을 되살릴 방법이 없다. 비공개 저장소라 캡처는 **보관 브랜치에 올려 같은 저장소 raw URL로 임베드**한다(`git hash-object -w` → `mktree` → `commit-tree` → `refs/heads/assets/<이름>` push, 워크트리 무관). GitHub는 자기 도메인 URL을 camo로 치환하지 않아 로그인 사용자에게 그대로 보인다 — 외부 호스트는 camo가 대신 가져가며 비공개 콘텐츠에 닿지 못한다(2026-09-16 #405, 2026-09-17 사용자 지시).

**하네스 변경 규율:** 하네스(`.claude/agents`·`.claude/skills`·루트 `CLAUDE.md`·루트 `AGENTS.md`) 변경은 테크 스펙·issue·PR·iOS parity issue 없이 main에 바로 커밋·푸시한다 — 소비자가 이 노트북의 세션뿐이라 리뷰할 사람이 없다. 커밋은 생략하지 않는다: 워크트리는 커밋된 파일만 체크아웃하고, 잘못 고친 하네스를 되돌릴 이력이 필요하다. 모듈 `CLAUDE.md`는 코드 구조 문서라 예외가 아니다 — 그 변경을 낳은 issue의 PR에 싣는다(2026-09-15).

**테스트 범위 규율:** 피처의 유닛 테스트는 `*ViewModelTest.kt`와 data 층(repository · datasource · mapper)에 둔다. **`*ContractTest.kt`와 `presentation/component/**Test.kt`는 만들지 않는다** — State 파생 값과 컴포저블에 딸린 순수 함수를 각자 따로 세우면 테스트 파일이 화면 구조를 따라 늘어나고, 같은 판정을 ViewModel 테스트와 두 벌로 들게 된다. 그 판정이 정말 잠겨야 하면 그것을 쓰는 ViewModel 테스트에 케이스를 더한다(2026-09-17 사용자 지시).

**주석 규율:** 코드 주석은 **현재형 제약·근거만** 남긴다 — 변경 서사("옛 X 대신", "#N에서 바뀜")·코드가 이미 말하는 what 중복 금지, 이슈 번호는 TODO에만(처리된 TODO는 통삭제). internal 심볼의 서술형 KDoc은 **삭제가 기본**(유지는 "코드만으로 복원 불가 + 다음 편집자가 실수할 사실"일 때만 1~2줄). 정본 3층: 검증 가능한 불변식=**테스트** > 모듈 수준 제약=**모듈 CLAUDE.md** > 라인 국소 제약=**그 자리 주석**(2026-07-24, #173).

**문자열 리소스 규율:** 사용자에게 보이는 카피는 그 모듈 `res/values/strings.xml`에 두고 코드에 리터럴로 적지 않는다. 키는 `<모듈접두>_<표면>_<역할>`(접근성 라벨은 `_cd_`) — 접두는 `todo_`·`chat_`·`settings_`·`login_`·`notification_`·`onboarding_`·`ui_`·`ds_`. **키를 추가하기 전 그 모듈 파일에 같은 값이 이미 있는지 확인하고, 있으면 재사용한다** — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡는다(Android lint는 이 결함을 잡지 못한다, 실측). 모듈을 넘나드는 동일 값은 **의도된 허용**이라 실패시키지 않고 그 테스트가 목록으로만 보고한다(모듈별 소유 = #227 결정). 값이 같아도 **뜻이 다르면 합치지 않는다**(예: 신고 고지는 chat만 대화 내용을 함께 보내므로 settings와 별개 키여야 한다). 리소스가 될 수 없는 것: 서버로 보내는 페이로드 문자열 · `@Serializable` 상태에 얼려지는 텍스트 · 로그·analytics 키. `@Composable` 밖에서 만드는 문구는 `core:common`의 `UiText`(`Res`/`Raw`)로 실어 보내고 `core:ui`의 `asString()`(컴포지션) 또는 `resolve(context)`(코루틴)로 해석한다. ⚠️ **유닛 테스트에서 `R.string.*`은 전부 `0`**이므로(스텁 `R.jar`) 리소스 id로 문구를 구분하는 단언은 vacuous하다 — 타입·인자로 단언하라(2026-08-06, #227·#229).

**구조 근거 규율:** 인터페이스·위임 어댑터·seam·우회·방어 검증·모듈 의존 엣지·**정본이 있는데 만드는 자산·리소스 사본**을 **추가하기 전에**, 그리고 "이거 왜 필요해?" 류 질문을 받았을 때 `justify-or-remove` 스킬을 쓴다. 판정 질문은 하나 — **"이걸 없애면 무엇이 깨지나?"** 답이 "관례라서"·"나중에 필요할 수도"·"혹시 몰라서"면 제거하거나 원인을 없앤다. **호출자 0인 코드는 삭제가 기본값이 아니다** — "죽은 코드"와 "배선 누락"을 먼저 가른다(2026-08-08, #245). **선례를 따를 때는 그 선례가 적은 근거가 지금 모듈에도 성립하는지 `build.gradle.kts`로 확인한다** — 조건부 근거를 일반 관례로 읽어 자산을 복제한 실사례가 있다(2026-09-16, #405).

**모듈 문서 동조 규율:** 모듈 분리·소유권 이관·리네임 등 구조 변경을 커밋하는 턴에는 영향받는 모듈 `CLAUDE.md`의 소비처 서술("누가 이걸 쓰는가")과 "여기 두는 것" 인벤토리를 함께 갱신한다. 테스트로 강제하지 않는다 — 심볼 리네임마다 문서 갱신을 빌드 게이트로 걸면 비용이 더 크다. 그 자리에서 못 갱신했으면 후속 TODO로 남기지 말고 PR 본문에 미갱신 사실을 적는다(2026-09-04, #268).

**의존성 정본:** 모듈 경계·허용 의존성은 `module-dependency-contract` 스킬이 단일 출처다. build.gradle.kts에 의존성을 선언하기 전 반드시 이 계약을 따른다. 핵심 불변(절대 위반 금지):
- 방향: `app → feature/* → core/*`
- `feature ↛ feature`, `core ↛ feature/app`
- 피처는 `core:database`/`core:datastore`/`core:network`를 **직접 의존**(자기 `data/repository/` 패키지의 **Repository 구현**이 하위 datasource(local=database DAO(주입) / remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 Retrofit service 호출+`checkResponse` 언랩; service는 core:network가 제공하는 구성된 `Retrofit`로 생성) / prefs=datastore DataStore; 세션/인증 공용 prefs는 `core:datastore` `UserPreferencesDataSource`로 실체화[#113 · 2026-08-07 계정 prefs와 병합])를 조합; offline-first·ACL 매핑·sync 담당); `core:network`는 전송 요소(구성된 `Retrofit` + 인터셉터[Header/Auth] + `checkResponse` 언랩 헬퍼·`error/` 에러 계약[`HttpResponseException`·`HttpResponseStatus`·`isCommonErrorHandling`; 에러 **본문 파싱은 피처 소유** — `HttpErrorType` seam·`matchErrorTypeOrNull`은 2026-08-07 제거] + `TokenProvider`·`TokenRefresher` auth seam[401 single-flight refresh·rotation 재시도는 internal `TokenAuthenticator` — no-op `TokenProvider` 기본 바인딩 삭제·실 `TokenProvider`/`TokenRefresher` 바인딩은 **`core:auth`** 소유(2026-08-07 이전엔 `feature:login`, #113)])만 제공 — network datasource(`UntangleNetworkDataSource`)·공통 성공 래퍼(`NetworkResponse`)·결과 래퍼 CallAdapter(`ApiResult`)는 없음(#25·TEA-250); 피처 service는 `Response<Dto>` 반환, `IOException`은 매핑 없이 전파, 피처 Repository의 runCatching 3분기(HTTP/오프라인/기타)가 도메인 에러 번역 단일 지점; 공유(core) Repository 계층은 현재 없음(중복 커지면 추후 `core:data` 재도입). 교차 sync는 예정된 `:sync` 모듈이 소유(app → :sync → core:network + core:database, 후속 PR·미구축). 로컬 알림(알람 예약·재동기화·게시·계측·부팅/업데이트/권한변경 수신자)은 **화면 없는 피처** `feature:notification`이 소유(app → feature:notification → core:database + core:common + core:analytics, `:sync`와 같은 자리) — `TaskDao`로 `tasks` 행을 직접 읽어 `TaskEntity` 컬럼으로만 판정하고 `feature:todo`를 모른다(역방향도 없음, 2026-09-09 · #313)
- `core:auth`는 토큰 수명주기(메모리 캐시·갱신·강제 로그아웃) 전담 — 인증 상태를 다루는 피처(login·settings)만 직접 의존하며 토큰 문자열은 이 모듈 밖으로 나가지 않는다(다른 피처는 core:network의 `TokenProvider` seam으로만 인증된 요청을 보낸다). `app`은 컴포지션 루트 로그인 게이트 판정을 위해 `core:auth`·`core:datastore`를 예외적으로 직접 의존한다(core:auth는 판정 전용, core:datastore는 루트가 소유하는 상태 전용 — 게이트 판정 신호 + 설치 수명 계측 마커 `untangle_install`; 제품 데이터의 저장·조회·동기화는 여전히 피처 몫, 2026-08-07 · #113 · #263).
- 공통 도메인 버킷 없음 — 도메인은 피처 `domain/` 소유(`internal`), 공유 `core:model` 폐기(#23); 진짜 공유 도메인(예: User)만 `:feature:<name>:common:domain` 스코프 서브모듈로 제한적 접근
- 피처 내부는 `presentation/` + `data/`{`remote`{`dto`·`service`·`datasource`}·`di`(ServiceModule·RepositoryModule)·`repository`(구현)} + `domain/`{`model`·`usecase`·`repository`(인터페이스)} 패키지 — `data/`가 데이터 레이어(remote + repository 구현)를 묶고 `di/`는 `data/`의 **직계 자식**(`remote/`·`repository/`의 형제), `domain/`은 `data/`·`presentation/`의 형제(local datasource=core:database DAO는 core 소유·Repository에 주입; `data/remote/datasource`의 **RemoteDataSource**가 service 호출+`checkResponse` 언랩 seam), 진입점 Route만 `public` 나머지 `internal`. chat도 `data/remote/`를 실배선했다(AI·신고); todo는 `data/remote/`를 피드백 전송(POST report) 한 경로에만 쓴다(할 일 데이터는 Room 정본·sync 없음). `domain/`은 `core:common`을 의존하지 않는다 — core:common 유틸이 필요한 저장 값 계산은 `data/repository/`, **화면 입력·표시용 변환**(피커가 고른 벽시계 시각 → `Instant`, 저장 `Instant` → 화면 시각)은 presentation이 맡는다(module-dependency-contract §1.7)

**팀:** gradle-architect · core-foundation-engineer · core-data-engineer · network-engineer · analytics-engineer · jankstats-engineer · feature-engineer · integration-qa (정의: `.claude/agents/`)

**PR 리뷰 게이트:** 머지 전 최종 검수는 **Codex 코드 리뷰**가 맡는다(GitHub PR에 자동 실행 · 재검토는 매 푸시마다 · 수동 트리거는 PR 코멘트 `@codex review`). Codex가 따르는 리뷰 규칙의 정본은 루트 **`AGENTS.md`의 `## Code Review Rules`** 절이다 — 이 파일의 규율(의존성 계약·문자열 리소스·주석·구조 근거·PR 범위)을 고칠 때 그 절도 같이 고친다. 한쪽만 고치면 리뷰어가 폐기된 규칙으로 지적한다. Codex는 `.claude/` 하네스를 쓰지 않으므로 `AGENTS.md`는 자족적이어야 한다(2026-09-18).

**스택:** Compose · Navigation 3 · Hilt · Room · Preference DataStore · Retrofit+OkHttp+kotlinx.serialization · 팀 백엔드 REST API(`api.gbstudio.kr`) · build-logic convention plugins · minSdk 28 / compileSdk 36 / Java 17.

## iOS 병행 포트 (parity)

이 앱은 **동일 제품의 iOS 네이티브 포트**를 별도 저장소 `/Users/beom/Documents/IOS/Untangle`(SwiftUI · TCA `@Reducer` · swift-dependencies · Tuist · GRDB · `@Shared`, iOS 17+ / Swift 6)로 병행 개발한다. Android의 멀티모듈 + vertical slice 아키텍처를 **철학·구조만 1:1 이식**한다 — KMP 아님, 로직은 Swift로 재구현. 두 저장소는 같은 제품·같은 계약을 공유하되 코드는 각자 소유한다.

- **정본 매핑:** iOS 저장소 `/Users/beom/Documents/IOS/Untangle`의 `docs/ios/iOS-Porting-Guide.md` — Android↔iOS 스택/모듈/계층 매핑 · 의존성 계약(iOS 판) · 버전 핀. 이 매핑의 정본은 iOS 저장소에 있다(Swift 쪽 대응은 iOS 코드로만 검증되고 읽는 쪽도 iOS 작업자다).
- **정본 방향:** **Android가 아키텍처 정본**, iOS는 이를 미러링한다. (기술 스택·모듈 구조·의존성 규칙에 더해 제품 동작도 `docs/product/screen-flow-v1.md`가 정본이고, AI·원격 연동도 실 백엔드로 연결돼 있다 — 플랫폼별 구현 자체는 각자 진행하되 아래 판정 3분기로 전파한다.) 이 절은 정본/미러 방향·규칙·형상 기준 등 **값**만 담는다 — 판정 시점·issue 작성 절차는 `cross-repo-parity` 스킬이 정본이다(값과 절차가 갈리면 한쪽만 갱신되는 것을 막기 위한 분리).
- **미러 형상 기준(2026-07-08, #69):** 미러는 값·계약뿐 아니라 **타입·파일 구조·전달 메커니즘까지 최대한 1:1**로 이식한다. 플랫폼 제약이 1:1을 불가능하게 만드는 지점만 편차로 허용하고 **반드시 근거를 기록**한다(예: CompositionLocal 직행→`EnvironmentValues`[커스텀 `EnvironmentKey`]는 형상 대응 / 가변 폰트→정적 4 weight·Compose lineHeight→`.lineSpacing` 환산·`object` 접근자→`@Environment`는 제약 편차). **"상대 저장소 기존 관례 우선" 판단은 폐기 — 정본 형상이 iOS 기존 관례에 우선한다**(목업 단계에 선행 iOS 코드가 있으면 관례 우선 조항이 매번 정본 형상에서 멀어지는 방향으로 작동 — TEA-293 실측: 정적 네임스페이스 수렴·`UntangleTheme`/`Shapes`/`Dimens` 구조 누락). 역반영(iOS→Android)에도 대칭 적용.
- **Parity 규칙 — 구조 변경 시 필수 parity 절차:** 변경 이력(`docs/decisions/changelog.md`)에 행이 추가되는 수준의 구조 변경(모듈 추가/제거/리네임 · 의존성 방향·매트릭스 변경 · `module-dependency-contract` §변경)은 아래를 **반드시** 따른다:
  1. **포팅 가이드는 고치지 않는다:** Android PR은 iOS 포팅 가이드를 직접 수정하지 않는다 — 바뀌어야 할 절과 내용을 아래 미러 issue의 ③ 번안 포인트에 적는다. 가이드 갱신은 그 issue를 실행하는 iOS 작업의 산출물이다.
  2. **미러 issue 생성(Android issue 생성 시):** iOS 저장소 미러링은 이 PR에서 동반 실행하지 않고, **Android issue(스펙)를 만드는 시점에 iOS 저장소(`/Users/beom/Documents/IOS/Untangle`)에 "미러 issue"를 생성**하는 것으로 이행한다. 실행은 그 issue가 트리거하는 **별도 작업**(iOS 하네스 `ios-architecture-orchestrator` 위임)이다. 미러 issue는 4가지를 명시한다: ① Android PR/커밋 링크(정본 diff=스펙) ② 산출물 계약의 iOS 번안 ③ 번안 포인트(스택 매핑 · iOS 포팅 가이드에서 바뀌어야 할 절과 내용) ④ 선행 조건(iOS WIP·머지 대기 등). 근거: 판정을 PR까지 미루면 누락되고(지시 대기로 흐른다), 실행을 같은 세션에 붙이면 드리프트가 생긴다(동반 실행이 세션 ~70% 차지 — TEA-344 실측) — 그래서 **판정은 issue 시점, 실행은 별도 작업**으로 가른다. 미러 issue의 스펙 링크는 Android PR이 생긴 뒤 그 diff로 채운다. iOS WIP 충돌 선례(TEA-250·TEA-258 연기)는 선행 조건으로 흡수한다.
  순수 Android 구현 디테일(예: 디자인 예시·seed 데이터 등 iOS 무관)은 제외 가능하되, 스킵 시 판단 근거를 변경 이력에 남기고 **이 경우 미러 issue도 생성하지 않는다**.
- **iOS 반영 issue 자동 생성 — 판정 3분기(2026-07-10, #102 · 시점 개정 2026-09-03):** **Android issue(스펙) 생성 시점**에 iOS parity를 판정하고 해당 issue를 **자동 생성**한다(사용자 별도 지시 불요 — **Android 특화가 아니면 반드시 생성**한다). ① **미러 issue** — 구조 변경(위 Parity 규칙 그대로). ② **구현 issue(신설)** — 구조 변경은 아니지만 iOS에도 동일 반영이 필요한 **제품·데이터 변경**(화면/UX 동작 · DB 스키마/저장 계약 · 도메인 규칙 · 플랫폼 공유 계약 값[포맷·enum 값 등]): 미러 issue와 동일 4요소(① Android PR 링크=스펙 ② 산출물 계약 iOS 번안 ③ 번안 포인트 ④ 선행 조건) + **플랫폼 완료 현황**(Android ✅/iOS ⬜)을 담아 iOS 저장소에 생성하며, 실행은 그 issue가 트리거하는 별도 작업(기존 프로토콜과 동일). 과거 "iOS는 별도 구현 이슈로 진행" 서술의 수동 생성을 의무 자동화한 것(TEA-295/296 산개 방지). ③ **issue 없음** — iOS에 대응 표면이 없는 순수 Android 플랫폼 구현 디테일(Gradle·JankStats·Baseline Profile·에뮬 검증·debug mock 등): 근거를 변경 이력에 남긴다. **애매하면 생성 쪽이 기본**(누락 비용 > 중복 비용). 첫 적용: tasks 스키마 구현 issue [untangle-ios#45](https://github.com/ams-3-idiots/untangle-ios/issues/45)(#95).

**변경 이력:** `docs/decisions/changelog.md` — 구조·계약·제품 결정 이력 전량. 루트는 매 세션 로드되므로 이력은 여기 두지 않으며, 새 행도 그 파일에 쓴다. 현재 규칙은 이력이 아니라 정본 3층(테스트 · 모듈 `CLAUDE.md` · 그 자리 주석)에서 찾는다.

**실행 방식:** 사용자 선호 — 모든 substantive 작업은 subagent(Agent 도구)로 위임하여 빠르고 효율적으로 진행. 메인 컨텍스트는 조율·종합에 집중. 비용은 **출력이 아니라 컨텍스트 재전송**이 지배하므로(실측 2026-09-19, message id 기준: 캐시읽기 75% · 캐시쓰기 15% · 출력 10%) 아래를 지킨다.
- **대기를 폴링으로 하지 않는다** — 다른 세션·빌드·CI의 완료를 기다릴 때 `git status`류를 반복 호출하면 호출 한 번마다 전체 컨텍스트를 다시 읽는다(실측: 한 세션의 API 호출 794회 중 693회가 `git status -s | wc -l`이었다). `Monitor` 도구나 백그라운드 Bash의 `until` 루프를 쓰면 하네스가 완료 시 자동으로 재호출하므로 대기가 컨텍스트 밖에서 일어난다.
- **세션은 issue 하나 단위로 끊고, 1시간 넘게 쉰 큰 세션은 이어가지 않는다** — 캐시읽기는 턴별 컨텍스트의 합이라 세션이 길어지면 비용이 턴 수의 제곱에 가깝게 자란다(실측: 말기 컨텍스트 55만 토큰, 자동 압축 0회 — 1M 창은 압축을 막아 주므로 경계를 사람이 그어야 한다). 캐시는 1시간이면 만료되고, 그 뒤 첫 턴은 컨텍스트 전체를 쓰기 단가로 다시 낸다(실측: 메인 세션 캐시쓰기의 45%가 이 재기록). 쉬었다 돌아오면 새 세션에서 issue·브랜치를 읽고 시작한다.
- **dispatch 모델은 작업 성격으로 고른다** — 구현은 sonnet이 기본이고, 의존성 계약·모듈 경계가 걸린 구현만 opus로 올린다(실측: opus 실행이 서브에이전트 턴의 31%로 비용의 52%를 썼다). 프로젝트 에이전트는 프론트매터의 `model:`이 기본값이고 dispatch의 `model`이 그것을 덮는다. **파일·패턴이 정해진 조회는 서브에이전트를 쓰지 않는다** — 메인에서 `grep`·`sed -n`으로 직접 읽는다. 탐색처럼 중간 산출물이 크고 결론만 필요한 작업이 위임의 제자리다.
- **서브에이전트는 가볍게 띄우고 좁게 읽힌다** — 서브에이전트 캐시읽기의 43%가 시작 컨텍스트 × 턴 수다. 프로젝트 에이전트는 `tools:`로 도구를 제한해 두었고(실험: 시작 39K → 24K, Skill 도구의 스킬 목록만 13K) 새 에이전트도 그렇게 만든다. 내장 `general-purpose`보다 프로젝트 에이전트나 `Explore`를 먼저 고른다. dispatch 프롬프트에는 **파일 경로·심볼·검증 명령**을 적어 탐색 턴을 없애고, 파일은 통째로 읽지 않고 `grep -n`으로 찾은 범위만 읽게 한다(실측: 서브에이전트 tool_result의 56%가 호출당 평균 13KB짜리 Read).
