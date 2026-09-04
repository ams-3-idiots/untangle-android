# :feature:onboarding — 로그인 직후 프로필 셋업 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **로그인 직후 프로필 셋업 슬라이스(#129)** — 현재는 온보딩 이름 입력 화면 하나(향후 온보딩 스텝이 늘면 여기에). 이름 저장(user prefs) 자체가 온보딩 완료 신호다: feature:login 게이트가 `core:datastore` `UserPreferencesDataSource.userName` Flow를 관찰하고 있어 저장이 반영되는 순간 앱 콘텐츠로 교체된다(네비게이션 효과 없음 — "전역 상태만 뒤집는" 관례).
- **루트 게이트의 한 분기로 렌더되는 화면이다.** 백스택 목적지도 오버레이도 아니어서 **NavKey를 정의·소비하지 않는다** — app의 `MainActivity`가 `Onboarding` 분기에서 `OnboardingNameRoute()`를 직접 부른다(feature↛feature: login은 이 모듈을 모른다).
- **이름 프리필 기구는 남아 있으나 지금은 채워지지 않는다** — 제안을 쓰던 유일한 지점이 로그인 provider의 표시 이름이었는데(#208) 게스트 전용으로 바뀌며 그 writer가 사라졌다. 남은 두 호출부는 제안을 **지우기만** 하므로 `GetSuggestedNameUseCase`는 사실상 늘 `null`을 돌려주고, 값이 있는 경우는 이전 버전에서 로그인한 뒤 이름을 세우지 않은 기기의 잔재뿐이다. 기구 자체의 존치는 후속 판정 대상이다.
- **정상 이탈 경로는 저장 성공 하나다**(#208, iOS #134 후속 역반영): 뜻을 감춘 어포던스가 오해를 사서 좌상단 뒤로가기를 없앴다. 세션은 계정이 아니라 익명 발급이라 "잘못 고른 계정"이라는 상황 자체가 없고, 처음부터 다시 시작하려면 **이름 저장 → 설정 → 앱 초기화하기**다.
- **저장이 연속 2회 실패하면 종료 탈출구가 열린다**: 유일한 출구가 "저장 성공"이라 영구적으로 실패하는 쓰기(prefs 손상)에서는 진행도 이탈도 불가능한 하드 락이 된다. 임계치·노출은 `State.saveFailures`/`canExit` 순수 파생이고 카운터는 `reduce`에서만 움직인다. 첫 실패의 동작은 그대로(스낵바 재시도 안내) — 흔한 일시 실패에 이탈을 권하지 않는다. **세션은 건드리지 않고 앱만 종료한다** — 게스트 세션 발급이 멱등하지 않아 세션을 비우면 재실행마다 새 계정이 생긴다. 라벨이 곧 결과("앱 종료하고 다시 시작하기")고 확인 모달은 두지 않는다 — 저장된 것이 없어 잃을 것도 없다.

## 공개 표면
- **`OnboardingNameRoute`만 public** (루트 패키지 `com.untangle.feature.onboarding`). 나머지(Contract·ViewModel·Screen·UseCase)는 전부 `internal`.

## 여기 두는 것
- `OnboardingNameRoute.kt` — **유일한 public** 진입점(stateful 호스트). 게이트가 app Scaffold **위**에서 렌더하므로 실패 스낵바는 자체 Scaffold에 로컬 호스팅한다(login `LoginRoute` 선례).
- `presentation/` — `OnboardingContract`(MVI State/Intent/reducer Event/SideEffect 통합 파일), `OnboardingViewModel`(`BaseViewModel` — 저장 성공은 상태만, 실패만 스낵바), `OnboardingNameScreen`(stateless — TangleFace 110dp 히어로·"이름을 알려주세요!"·[확인] trim 빈 값 비활성). 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/usecase/` — `SetUserNameUseCase`(`setUserName(trim)` + 제안 소비 `setSuggestedName(null)` — 두 쓰기는 원자적이지 않으므로 **제안 소비만 따로 감싼다**: 그 실패가 "이름 저장 실패"로 보고되면 게이트는 이미 넘어갔는데 호출부는 실패 분기를 타 stale 상태가 남고, 다른 계정으로 재로그인했을 때 이전 사용자 이름이 프리필된다. 남은 제안 자체는 해롭지 않다 — 다음 로그인이 항상 덮어쓴다), `GetSuggestedNameUseCase`(로그인이 남긴 제안을 **1회 스냅샷**으로 읽는다 — 관찰이면 화면이 떠 있는 동안 값이 바뀌어 입력 중인 이름을 덮는다). 반복 실패 탈출구(`Intent.Exit`)는 세션·prefs에 아무것도 쓰지 않는 순수 종료라 usecase 없이 `SideEffect.ExitApp`으로 Route에 위임한다. **`data/` 패키지는 없다** — 원격·Room 접근이 0이고 prefs 얇은 래퍼뿐이라 usecase가 core:datastore의 prefs datasource를 직접 주입한다(login 선례).

## 이름 프리필 (#208)
- **제안은 확정값이 아니다** — 확정값(`userName`)에 쓰면 게이트가 이름 스텝을 통째로 건너뛴다. 제안 칸(`suggestedName`)은 따로 있고 이 화면만 읽는다.
- **읽기는 진입 시 1회**(`Intent.Entered` → `GetSuggestedNameUseCase`). `LaunchedEffect(Unit)`을 Route에 두는 이유는 VM이 Activity 스코프로 잔존해 **재온보딩 때 init이 재실행되지 않기** 때문이다(다른 계정으로 다시 들어오면 그 계정 이름을 다시 읽어야 한다).
- **편집이 시작된 뒤 도착한 제안은 버린다**(`State.hasEdited`) — 느린 읽기가 사용자가 쓰고 있던 이름을 덮으면 안 된다. 프리필 자체는 편집이 아니라 `hasEdited`를 세우지 않는다.
- **읽기 실패는 빈 필드로 degrade** — 프리필은 편의라 온보딩을 막지 않는다.

## Activity 스코프 VM 잔존 주의 (`Event.Cleared` 관례)
- 게이트가 렌더하는 화면이라 `OnboardingViewModel`은 화면이 사라져도 **Activity 스코프로 잔존**한다(#84 선례). 화면을 떠나는 **모든** 지점 — **저장 성공**과 **반복 실패 종료** 둘 — 에서 `Event.Cleared`로 초기 State를 복원한다. 없으면 로그아웃 후 재온보딩 진입 시 stale `isSaving=true`(필드 영구 비활성)·이전에 적다 만 이름·소진된 `hasEdited`(새 제안이 버려짐)가 남는다(#129 버그 수정). **새 이탈 경로를 추가하면 반드시 `Cleared`를 함께 dispatch.**

## 계측 (`onboarding_name_saved`)
- `OnboardingViewModel`의 저장 성공 분기에서만 발화(파라미터 없음). 저장 성공 = 이름 스텝 통과라 실패 후 재시도해도 **성공한 한 번만** 세어진다. 재온보딩(다른 계정 로그인)은 새로운 통과이므로 다시 발화하는 것이 맞다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `OnboardingViewModel` 주입) + Hilt.
- 명시 선언: `projects.core.datastore`(이름 저장 + 이름 제안 읽기 user prefs — 이미 허용된 매트릭스 셀) · `libs.androidx.activity.compose`(`SideEffect.ExitApp`이 쓰는 `LocalActivity` — feature convention 기본 의존에 없다).
- 금지: 다른 `feature:*`(특히 login), `app` 의존(계약 §1.1/§1.4).

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4). NavKey 없음.
- 저장 성공은 **전역 상태(userName Flow)만 뒤집는다** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패는 `SideEffect.ShowMessage` 스낵바, 반복 실패 탈출구는 `SideEffect.ExitApp`으로 Route가 `LocalActivity`를 종료한다.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- `:feature:login` — 직접 의존 없음. 같은 루트 게이트의 형제 분기다(게이트 신호 userName·세션은 core:datastore 경유).
- `:core:datastore` — `UserPreferencesDataSource`(이름 저장 = 온보딩 완료 신호, 이름 제안 읽기).
- `:app` — 루트 게이트 소유. `Onboarding` 분기가 이 화면을 렌더한다. 반복 실패 탈출구는 이 화면이 직접 `LocalActivity`로 Activity를 종료해 app 코드를 참조하지 않는다.
