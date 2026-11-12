# Untangle (Android)

ADHD 사용자의 "적어두기만 하고 시작 못 함"을 AI 생각정리로 해결하는 Android 앱.
멀티모듈 + vertical slice 아키텍처. 모듈 목록의 정본은 `settings.gradle.kts`.

**스택:** Compose · Navigation 3 · Hilt · Room · Preference DataStore · Retrofit + OkHttp + kotlinx.serialization · 팀 백엔드 REST API(`api.gbstudio.kr`) · build-logic convention plugins · minSdk 28 / compileSdk 37 / Java 17.

**정본 문서**

| 무엇 | 어디 |
| --- | --- |
| 기능별 동작 | Untangle-Project 테크스펙 카탈로그 `techspec/specs/index.md`와 각 기능 폴더. 경로는 아래 클라우드 안내를 따른다 |
| 경험 원칙 | Untangle-Project 위키 `wiki/02-디자인/핵심-경험-원칙.md` |
| 화면과 문구 | Figma |
| 구조·계약·제품 결정 이력 | `docs/decisions/changelog.md` |
| 모듈 경계·허용 의존성 | `.claude/skills/module-dependency-contract/SKILL.md` |
| 모듈 수준 제약 | 각 모듈의 `CLAUDE.md` |

**빌드 검증** (로컬 작업용 — 리뷰 대상 아님)

**클라우드:** 준비와 검증 범위는 `.codex/CLOUD.md`를 읽는다. 문서 저장소는 `UNTANGLE_PROJECT_ROOT`, 인접한 `../untangle-project`·`../Untangle-Project` 순서로 찾는다. 로컬 Mac에서는 `/Users/beom/Desktop/Untangle-Project`를 마지막 대안으로 쓴다. 경로가 없으면 정본 확인을 미확인으로 보고한다. 다른 저장소를 수정하기 전에는 그 저장소의 `AGENTS.md`를 읽는다.

```bash
./gradlew :app:assembleDevDebug             # 개발 축
./gradlew :app:hiltJavaCompileProdRelease   # 스토어 축(release·prod 소스셋 + Hilt 그래프) — 한쪽만으로는 못 잡는다
./gradlew :app:assembleProdRelease          # R8 포함 전체 조립 — PR 직전, 의존성·keep 규칙 변경 시
```

> 루트 `CLAUDE.md`의 Claude Code 전용 도구·모델 설정은 Codex에 적용하지 않는다. Codex는 이 파일과 모듈 `CLAUDE.md`, 위 정본 문서를 따르고, 작업 절차는 동조된 `.agents/skills/untangle-workflow/SKILL.md`를 사용한다.

## 작업 방식

- 범위·설계·검증 방법이 명확하고 새 모듈·소유권 이관·의존성 방향·저장 마이그레이션 같은 구조 결정이 없는 소규모 작업은 메인이 계획·구현·테스트·문서를 직접 처리한다. 합의된 issue의 구현 요청은 계획 재승인을 기다리지 않고 진행하며, 미결정·범위 변경은 먼저 묻는다. 줄 수만으로 소규모를 판정하지 않는다.
- 위임은 넓은 탐색·구조 결정·독립적인 구현의 병렬화 이점이 있을 때만 한다. 동작을 바꾸는 코드는 독립 최종 리뷰 한 번을 기본으로 하고, 실패 경로·복잡한 주석/문서의 전문 리뷰는 확인할 구체적 위험이 있을 때만 추가한다. 태스크마다 리뷰하지 않는다. 인증·복원·동시성은 코드가 적어도 위험 검증과 독립 리뷰를 유지한다.
- 테스트는 변경을 소유한 모듈과 바뀐 계약·동작을 실제로 소비하는 관련 모듈 suite만 실행한다. 전 모듈 집계 태스크는 변경이 실제로 모든 테스트 모듈의 입력을 바꿀 때만 쓴다. 빌드는 리뷰 반영까지 끝난 최종 입력에 한 번 실행하고, RED/GREEN에 전체 suite를 쓰거나 수정 전 기준선·중간 커밋마다 최종 관문을 반복하지 않는다. 실화면 검증은 캡처에서 달라지는 시각 변경에만 쓰며, 비시각적 동작은 자동 테스트를 우선하고 실제 플랫폼 생명주기가 완료 판정이거나 자동 테스트로 증명할 수 없을 때만 기기 동작 E2E를 한다. 동일 코드·빌드 입력에서 확인한 결과는 문서 수정이나 보고만을 이유로 다시 실행하지 않는다. 문서·하네스만 바꾸면 메인이 구조·참조·동조를 검사한다. 세부 판정은 `gradle-build-check`와 `untangle-workflow`가 정본이다.
- 문서 동조는 이번 diff가 그 문서의 정본 사실을 실제로 바꾼 경우만 한다. issue·테크스펙은 사용자 동작·완료 판정·결정·범위가 바뀔 때, 모듈 문서와 결정 이력은 각각 이름·소유권·의존 계약과 구조·제품 계약이 바뀔 때만 갱신한다. 기존 parity issue에는 상대 플랫폼 구현 입력의 변경만 반영하고 Android 빌드·리뷰 같은 진행 상태는 옮기지 않는다. 테크스펙 수정 사항 표의 행과 기존 parity issue의 갱신은 PR이 머지된 뒤 최종 diff로 한 번 하고, Android issue 본문과 PR 본문은 머지 전에 바로 고친다. PR 본문은 현재 PR의 완료 판정과 검증 근거에 필요한 범위만 고친다.
- PR 생성·커밋 push만 요청받았으면 비동기 Codex 리뷰가 실행 중이어도 완료까지 기다리지 않고 현재 상태를 보고한다. 리뷰 완료·리뷰 반영·병합을 사용자가 요청했거나 issue 완료 판정에 리뷰 완료가 명시된 경우만 기다리고, 이때도 반복 폴링 대신 제공된 wait/monitor 수단을 쓴다. Codex 리뷰는 PR 코멘트로 GitHub 봇을 부르지 않고, 리뷰할 브랜치의 워크트리에서 커밋을 마친 뒤 로컬 Codex CLI 로 `git fetch` 뒤 `codex review --base origin/main` 을 실행해 결과를 파일로 남긴다(스택 브랜치는 `--base <앞 브랜치>`, 2026-10-22 사용자 지시). 명령·결과 판독·실패 판정은 `untangle-workflow` 스킬의 "Codex 리뷰 게이트" 절이 정본이다.
- 하네스 정본은 `.claude/skills`·`.claude/agents`다. `.agents/skills`는 정본을 참조하고 `.codex/agents`는 생성한 Codex 어댑터이므로 사본을 직접 수정하지 않는다. 정본 변경 뒤 `python3 scripts/sync-codex-harness.py`와 `python3 scripts/sync-codex-harness.py --check`로 동조한다. Codex의 경로별 규율은 자동 주입을 가정하지 않고 해당 `.claude/rules/` 문서를 직접 읽는다. 탐색·계획 역할은 조회 기준·경로:행 근거·적용 제약이 전달된 규율을 재사용하고 누락·충돌·대상 파일 변경 때만 직접 보충한다. 독립 리뷰는 직접 확인을 유지하며, 모델·도구는 Codex 런타임 지침을 따른다.
- 브랜치 이름은 `{종류}/tea-{번호}-{짧은-설명}`이다(예: `feat/tea-755-card-view-queue`). 종류는 변경의 성격을 나타내는 짧은 영어 단어로 고른다: `feat`(새 기능) · `fix`(버그 수정) · `refactor` · `chore` · `docs` · `test` · `perf` 등.
- `tea-{번호}`는 부모 issue 첫 줄에 적힌 Linear 플랫폼 이슈 번호다. Linear의 GitHub 연동이 이 번호로 PR을 그 이슈에 붙인다. Linear 티켓을 새로 만들지 않는다 — 작업 추적은 GitHub issue가 하고, Linear 번호는 연결에만 쓴다.
- PR 본문에서 GitHub issue는 `Closes #번호`로 닫는다. Linear 이슈는 중간 PR이면 `Part of TEA-번호`, 그 플랫폼 이슈의 마지막 PR이면 `Fixes TEA-번호`로 잇는다.
- Linear 이슈가 없는 작업(문서 정리 등)은 브랜치를 `{종류}/{짧은-설명}`으로 쓰고(예: `docs/screen-flow-removal`), PR 본문의 Linear 줄은 생략한다.

---

## Code Review Rules

### 리뷰 언어

- 리뷰 코멘트·요약·제안 설명은 전부 한국어로 쓴다. 영어는 식별자(심볼·파일명·모듈명)·에러 메시지·코드 인용에만 쓴다.

### 모듈 의존성 방향

- 허용 방향은 `app → feature/* → core/*`와 `app → :sync → core/*`다(`:sync`는 서버 동기화를 맡는 피처 밖 층). 화면이 있는 피처는 `:feature:<x>:api`(NavKey·키 인자 타입)와 `:feature:<x>:impl`로 나뉘고, impl은 자기 api와 다른 feature의 api만 의존한다. diff가 feature impl → 다른 feature impl, feature api → 다른 feature 모듈, `app` 밖에서 feature impl을 의존하는 엣지, `core → feature`, `core → app` 엣지를 새로 만들거나, `app` 밖에서 `:sync`를 의존하거나 `:sync`가 피처·app을 의존하면 지적한다.
- 안전한 경로: 피처 간 이동은 목적지 feature의 api 키로 하고, 그 밖의 공유가 필요하면 `core`로 올리거나 `app` 컴포지션 루트에서 배선한다. 진짜 공유 도메인은 `:feature:<name>:common:domain` 스코프 서브모듈로 제한 노출한다.
- 예외(정상): `app`은 하이드레이션 시작·시작 목적지 및 세션 소실 로그인 이동 판정·계측 신원 배선을 위해 `core:auth`를, 설치 수명 계측 마커처럼 루트가 소유하는 상태를 위해 `core:datastore`를 직접 의존한다. 시작 화면의 세션 판정은 app의 시작 조립이 맡는다. 피처는 `core:database`/`core:datastore`/`core:network`를 직접 의존한다.
- `app`이 `core:database`·`core:network`를 직접 의존하면 지적한다 — app은 조립 전용이라 제품 데이터 계층을 만지지 않는다. `app → core:datastore`로 제품 데이터를 읽고 쓰는 것도 같은 위반이다.
- 알림·위젯처럼 앱 밖 표면에서 앱을 여는 피처가 `core:navigation`을 의존하면 지적한다 — 그 피처는 목적지의 키(api)를 모르고 `core:deeplink`로만 링크를 만든다.
- `core:stt`가 화면·문구·계측(이벤트 이름·실패 `reason` wire 값)을 갖거나, 쓰는 피처가 인식 엔진·언어를 고르면 지적한다 — 인식기만 core에 있고 나머지는 쓰는 피처 소유다.
- `core:calendar` 밖에서 캘린더 제공자를 조회·관찰·쓰거나, `:sync`가 캘린더 목록·쓰기를 부르거나, 피처가 회차 읽기·변경 관찰을 부르면 지적한다. 일정 표시는 `core:database`의 사본 표를 읽고, 피처는 결과 타입을 `data/`에서 자기 `domain/` 모델로 옮긴다.
- 새 core→core 엣지와 `:sync`의 새 core 의존(`core:common`·`core:datastore`·`core:database`·`core:network`·`core:auth`·`core:cache`·`core:calendar` 밖)은 구조 결정이다. 그 결정이 `docs/decisions/changelog.md` 행과 소비자 모듈 `CLAUDE.md`의 `## 의존성` 절에 없으면 지적한다.
- 쓰지 않는 의존 선언은 지적한다. 반대로 선언을 지운 것을 금지 규칙의 변경으로 읽지 않는다 — 허용 여부는 규칙이 정하고, 빌드 파일은 지금 쓰는 엣지만 보여 준다.
- 공유 도메인 버킷(`core:model` 류)을 새로 만들지 않는다. 도메인은 피처 `domain/` 소유다.

### 피처 내부 구조와 가시성

- 피처 내부는 `presentation/` + `data/`(`remote/{dto,service,datasource}` · `di/` · `repository/` 구현) + `domain/`(`model` · `usecase` · `repository` 인터페이스)이다. `di/`는 `data/`의 직계 자식이다.
- 피처 밖으로 나가는 `public` 심볼은 진입점(`Route` 컴포저블, app이 부르는 entry 함수·오버레이 컴포저블)뿐이다. 새로 생긴 `public`은 `internal`이어야 하지 않은지 묻는다.
- `domain/`은 `core:common`을 의존하지 않는다. `core:common` 유틸이 필요한 저장 값 계산은 `data/repository/`가, 화면 입력·표시용 시각 변환(피커 벽시계 시각 ↔ `Instant`)은 `presentation`이 맡는다.

### Kotlin 작성 규칙

- `!!` 금지 — `?:`·`requireNotNull()`/`checkNotNull()`로 대체한다. 저장·전송 값 enum(`TaskStatus`·`HttpResponseStatus` 등)을 상수·숫자로 접자는 제안이 보이면 지적한다.
- DI는 Hilt 생성자 주입만이다. Koin 등 새 DI 프레임워크가 보이면 지적한다.
- MVI 상태 변이는 `reduce` 한 곳뿐이다(`dispatch(event)` 경로 하나). `BaseViewModel` 화면에서 `uiState`를 직접 갱신하는 헬퍼나 `stateIn`으로 만든 별도 `StateFlow`가 보이면 지적한다 — 화면 상태는 `BaseViewModel`의 `MutableStateFlow`+`reduce` 하나다.
- 시트의 열림을 ViewModel 메모리 State가 쥐고 초안을 시트 안 `rememberSaveable`이 쥐는데 시트가 프로세스마다 다른 State 값으로 `key()`되어 있지 않으면 지적한다 — 프로세스 데스 뒤 다음 열림에 죽기 전 초안이 되살아난다.
- 피처 Retrofit 인터페이스는 `<Feature>Service`(`*Api` 금지), Repository를 받는 파라미터·필드는 타입 이름 그대로 쓴다(`taskRepository` 등, `repo` 축약 금지).
- 유닛 테스트는 JUnit4 + Truth `assertThat` + MockK가 표준이다. 직접 만든 fake·kotlin.test·JUnit5가 새로 보이면 이유를 묻는다.

### 네트워크·인증 계약

- 피처 Retrofit service는 `Response<Dto>`를 반환하고 `checkResponse`로 언랩한다. 공통 성공 래퍼나 결과 CallAdapter를 새로 도입하면 지적한다 — `core:network`는 전송 요소(구성된 `Retrofit` · 인터셉터 · `checkResponse` · 에러 계약 · `TokenProvider`/`TokenRefresher` seam)만 제공한다.
- `IOException`은 매핑 없이 전파한다. Repository·RemoteDataSource는 실패를 잡거나 번역하지 않고 그대로 던진다 — `Result` 반환형·`Boolean`/null 실패 신호·실패 래퍼 타입(`XxxOutcome`·`XxxFailure`)을 만들면 지적한다. 잡는 자리는 ViewModel(규칙이 있으면 UseCase)의 `runCatchingCancellable`이고, 예외 타입과 `HttpResponseException.status`로 `UiText` 문구·계측 값을 고른다. 사용자에게 알리지 않는 실패(파싱 허용·부수 작업의 최선 시도)만 그 자리에서 잡을 수 있다.
- 에러 **본문 파싱은 피처 소유**다. `core:network`로 올리지 않는다.
- 토큰 문자열은 `core:auth` 밖으로 나가지 않는다. 다른 모듈이 raw 토큰을 읽거나, 로그·analytics·크래시 리포트에 실으면 **P0**로 올린다. 다른 피처는 `core:network`의 `TokenProvider` seam으로만 인증 요청을 보낸다.

### 문자열 리소스

- 사용자에게 보이는 카피는 그 모듈 `res/values/strings.xml`에 둔다. 코드에 리터럴로 적으면 지적한다.
- 키는 `<모듈접두>_<표면>_<역할>`, 접근성 라벨은 `_cd_`. 접두: `todo_` · `chat_` · `plan_` · `settings_` · `login_` · `splash_` · `notice_` · `notification_` · `timer_` · `widget_` · `ui_` · `ds_` · `app_`.
- 새 키를 추가하기 전에 **같은 모듈 파일에 같은 값이 이미 있는지** 확인한다 — 모듈 내 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡는다.
- 모듈을 넘나드는 동일 값은 **의도된 허용**이다. 합치라고 요구하지 않는다.
- 값이 같아도 뜻이 다르면 합치지 않는다(예: 신고 고지는 chat만 대화 내용을 함께 보내므로 settings와 별개 키다).
- 리소스로 옮기면 안 되는 것: 서버로 보내는 페이로드 문자열 · `@Serializable` 상태에 얼려지는 텍스트 · 로그·analytics 키.
- `@Composable` 밖에서 만드는 문구는 `core:common`의 `UiText`(`Res`/`Raw`)로 싣고 `asString()`(컴포지션) 또는 `resolve(context)`(코루틴)로 해석한다.

### 테스트가 실제로 무엇을 잠그는가

- 유닛 테스트에서 `R.string.*`은 전부 `0`이다(스텁 `R.jar`). 리소스 id 비교로 문구를 구분하는 단언은 항상 참이라 **vacuous**하다 — 타입·인자로 단언하도록 지적한다.
- 검증 가능한 새 불변식은 주석이 아니라 테스트로 잠근다. 정본 3층: 테스트 > 모듈 `CLAUDE.md` > 그 자리 주석.

### R8 / prodRelease 축

- 리플렉션 · `@Serializable` 계약 · Hilt/Room 생성 코드 경계 · keep 규칙을 건드리는 diff는 `devDebug`에서 green이어도 `prodRelease`에서 깨질 수 있다. 그런 변경엔 R8 영향 가능성을 명시적으로 짚는다.

### 구조를 늘리는 변경

- 간접층·우회·방어/수명 관리·자산 사본에는 **"이걸 없애면 무엇이 깨지나?"**를 묻는다. 수명 소유자의 생성·종료·중복 처리 보장은 재사용하고 실제 입력 교체·재호출·개별 취소에만 별도 관리를 둔다. "관례·나중에·혹시 몰라서"면 제거를 제안한다.
- 호출자가 0인 코드는 자동으로 죽은 코드가 아니다. **"죽은 코드"와 "배선 누락"을 먼저 가른다.**
- 선례를 복제하는 변경은 그 선례가 적은 근거가 지금 모듈에도 성립하는지 `build.gradle.kts`로 확인한다 — 조건부 근거를 일반 관례로 읽어 자산을 복제한 실사례가 있다.

### 주석

- 주석은 **현재형 제약·근거만** 남긴다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 what 중복은 지적한다.
- 이슈 번호는 TODO에만 쓴다. 처리된 TODO는 통삭제한다.
- public이 아닌 심볼(`internal`·`private`, 파일 수준 `private` 포함)의 KDoc은 삭제가 기본이다 — "코드만으로 복원 불가 + 다음 편집자가 실수할 사실"일 때만 1~2줄 남긴다. 3줄 이상이면 지적한다.
- 모듈 `CLAUDE.md`에 적힌 제약을 KDoc·주석에 다시 쓰면 지적한다.
- 선언 위 KDoc이 시그니처·이름·구현이 이미 말하는 사실(null의 뜻, 던지는 예외, 함수·NavKey·단계·상태 값이 하는 일)을 다시 적으면 public이어도 지적한다.

### PR 범위와 문서 동조

- 하나의 PR은 **하나의 issue만** 닫는다. 여러 sub-issue가 한 diff에 섞이면 지적한다. 선행 issue가 있으면 그 브랜치를 base로 쌓는다(stacked PR).
- PR 본문의 `## 완료 판정` 표는 닫는 issue의 `## 완료 판정` 항목을 빠짐없이 담고 항목마다 결과(✅·❌·⏸)와 근거를 적는다. 표가 없거나 항목이 빠졌거나, ✅인데 diff가 그 동작을 담지 않으면 지적한다.
- 모듈 분리 · 소유권 이관 · 리네임을 담은 PR은 영향받는 모듈 `CLAUDE.md`의 소비처 서술("누가 이걸 쓰는가")과 "여기 두는 것" 인벤토리를 함께 갱신한다. 못 갱신했으면 그 사실이 PR 본문에 적혀 있어야 한다.
- 모듈 `CLAUDE.md`는 **현재형 제약만** 담는다. diff가 모듈 `CLAUDE.md`에 이슈 번호 · 날짜 · "옛 X 대신" · "이번에 ~를 했다" 류의 **변경 서사를 추가**하면 지적한다 — 고칠 방법은 그 사실이 적힌 기존 문장을 현재 상태로 덮어쓰는 것이다. 파일별 인벤토리, 테스트가 이미 잠근 동작의 산문 재서술도 같은 지적 대상이다.
- 모듈 `CLAUDE.md`에 새 결정 근거가 들어왔는데 같은 PR에 `docs/decisions/changelog.md` 행이 없으면 지적한다. 결정 이력의 자리는 changelog 하나다.
- 모듈 `CLAUDE.md`가 심볼 · 파라미터 · 파일 이름을 말하는데 같은 diff가 그 이름을 바꾸거나 지웠다면, 문서가 함께 고쳐졌는지 확인한다.
- 구조 변경(모듈 추가/제거/리네임 · 의존성 방향 변경)은 `docs/decisions/changelog.md`에 행이 추가돼야 한다.

### 리뷰하지 않을 것

- 포매팅 · lint · import 정렬 등 기계적 검사.
- 커밋 메시지 문구, 브랜치 이름.
- 빌드 성공 여부 — 로컬 `gradle-build-check`가 담당한다.
- 모듈 간 문자열 값 중복(위 규칙대로 의도된 허용이다).
