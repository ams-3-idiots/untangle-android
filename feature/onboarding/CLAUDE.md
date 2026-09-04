# :feature:onboarding — 로그인 직후 프로필 셋업 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **로그인 직후 프로필 셋업 슬라이스(#129)** — 현재는 온보딩 이름 입력 화면 하나(향후 온보딩 스텝이 늘면 여기에). 이름 저장(user prefs) 자체가 온보딩 완료 신호다: feature:login 게이트가 `core:datastore` `UserPreferencesDataSource.userName` Flow를 관찰하고 있어 저장이 반영되는 순간 앱 콘텐츠로 교체된다(네비게이션 효과 없음 — "전역 상태만 뒤집는" 관례).
- **루트 게이트의 한 분기로 렌더되는 화면이다.** 백스택 목적지도 오버레이도 아니어서 **NavKey를 정의·소비하지 않는다** — app의 `MainActivity`가 `Onboarding` 분기에서 `OnboardingNameRoute()`를 직접 부른다(feature↛feature: login은 이 모듈을 모른다).
- **이름은 로그인 provider가 준 값으로 프리필된다**(#208) — feature:login이 세션 교환 **앞에서** `UserPreferencesDataSource.setSuggestedName()`에 기록하고, 이 화면이 진입 시 1회 읽는다. 제안이지 확정값이 아니라 사용자가 그대로 지우고 다시 쓸 수 있다.
- **정상 이탈 경로는 저장 성공 하나다**(#208, iOS #134 후속 역반영): 좌상단 뒤로가기(=로그아웃)는 버튼이 로그아웃이라는 사실이 드러나지 않아 오해를 샀다 → 제거. 계정을 잘못 골랐을 때의 탈출구는 **이름 저장 → 설정 → 로그아웃**이다.
- **저장이 연속 2회 실패하면 로그아웃 탈출구가 열린다**: 유일한 출구가 "저장 성공"이라 영구적으로 실패하는 쓰기(prefs 손상)에서는 진행도 이탈도 불가능한 하드 락이 된다. 임계치·노출은 `State.saveFailures`/`canSignOut` 순수 파생이고 카운터는 `reduce`에서만 움직인다. 첫 실패의 동작은 그대로(스낵바 재시도 안내) — 흔한 일시 실패에 이탈을 권하지 않는다. 라벨이 곧 결과("로그아웃하고 다시 시작하기")고 확인 모달은 두지 않는다: 뜻을 감춘 어포던스가 바로 위 항목의 실패 원인이었고, 저장된 것이 없어 잃을 것도 없다.

## 공개 표면
- **`OnboardingNameRoute`만 public** (루트 패키지 `com.untangle.feature.onboarding`). 나머지(Contract·ViewModel·Screen·UseCase)는 전부 `internal`.

## 여기 두는 것
- `OnboardingNameRoute.kt` — **유일한 public** 진입점(stateful 호스트). 게이트가 app Scaffold **위**에서 렌더하므로 실패 스낵바는 자체 Scaffold에 로컬 호스팅한다(login `LoginRoute` 선례).
- `presentation/` — `OnboardingContract`(MVI State/Intent/reducer Event/SideEffect 통합 파일), `OnboardingViewModel`(`BaseViewModel` — 저장 성공은 상태만, 실패만 스낵바), `OnboardingNameScreen`(stateless — TangleFace 110dp 히어로·"이름을 알려주세요!"·[확인] trim 빈 값 비활성). 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/usecase/` — `SetUserNameUseCase`(`setUserName(trim)` + 제안 소비 `setSuggestedName(null)` — 두 쓰기는 원자적이지 않으므로 **제안 소비만 따로 감싼다**: 그 실패가 "이름 저장 실패"로 보고되면 게이트는 이미 넘어갔는데 호출부는 실패 분기를 타 stale 상태가 남고, 다른 계정으로 재로그인했을 때 이전 사용자 이름이 프리필된다. 남은 제안 자체는 해롭지 않다 — 다음 로그인이 항상 덮어쓴다), `SignOutUseCase`(반복 실패 탈출구 — `:core:auth`의 `TokenManager.signOut()`을 부른다: 로컬을 먼저 비우고 그 뒤 best-effort로 서버 세션(`auth/logout`)까지 폐기한다. §3-A seam과 같은 경로다 — `feature:settings`의 로그아웃과 동일하게 로컬만 비우지 않는다. 이 화면은 `userName == null`일 때만 렌더돼 함께 지워질 계정 데이터(이름 등)가 없다), `GetSuggestedNameUseCase`(로그인이 남긴 제안을 **1회 스냅샷**으로 읽는다 — 관찰이면 화면이 떠 있는 동안 값이 바뀌어 입력 중인 이름을 덮는다). **`data/` 패키지는 없다** — 원격·Room 접근이 0이고 prefs 얇은 래퍼뿐이라 usecase가 core:datastore의 prefs datasource를 직접 주입한다(login 선례).

## 이름 프리필 (#208)
- **제안은 확정값이 아니다** — 확정값(`userName`)에 쓰면 게이트가 이름 스텝을 통째로 건너뛴다. 제안 칸(`suggestedName`)은 따로 있고 이 화면만 읽는다.
- **읽기는 진입 시 1회**(`Intent.Entered` → `GetSuggestedNameUseCase`). `LaunchedEffect(Unit)`을 Route에 두는 이유는 VM이 Activity 스코프로 잔존해 **재온보딩 때 init이 재실행되지 않기** 때문이다(다른 계정으로 다시 들어오면 그 계정 이름을 다시 읽어야 한다).
- **편집이 시작된 뒤 도착한 제안은 버린다**(`State.hasEdited`) — 느린 읽기가 사용자가 쓰고 있던 이름을 덮으면 안 된다. 프리필 자체는 편집이 아니라 `hasEdited`를 세우지 않는다.
- **읽기 실패는 빈 필드로 degrade** — 프리필은 편의라 온보딩을 막지 않는다.

## Activity 스코프 VM 잔존 주의 (`Event.Cleared` 관례)
- 게이트가 렌더하는 화면이라 `OnboardingViewModel`은 화면이 사라져도 **Activity 스코프로 잔존**한다(#84 선례). 화면을 떠나는 **모든** 지점 — **저장 성공**과 **반복 실패 로그아웃** 둘 — 에서 `Event.Cleared`로 초기 State를 복원한다. 없으면 로그아웃 후 재온보딩 진입 시 stale `isSaving=true`(필드 영구 비활성)·이전에 적다 만 이름·소진된 `hasEdited`(새 제안이 버려짐)가 남는다(#129 버그 수정). **새 이탈 경로를 추가하면 반드시 `Cleared`를 함께 dispatch.**

## 계측 (`onboarding_name_saved`)
- `OnboardingViewModel`의 저장 성공 분기에서만 발화(파라미터 없음). 저장 성공 = 이름 스텝 통과라 실패 후 재시도해도 **성공한 한 번만** 세어진다. 재온보딩(다른 계정 로그인)은 새로운 통과이므로 다시 발화하는 것이 맞다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `OnboardingViewModel` 주입) + Hilt.
- 명시 선언: `projects.core.auth`(반복 실패 탈출구 `SignOutUseCase`의 `TokenManager.signOut()` — 설정과 같은 로그아웃 경로) · `projects.core.datastore`(이름 저장 + 이름 제안 읽기 user prefs — 이미 허용된 매트릭스 셀).
- 금지: 다른 `feature:*`(특히 login), `app` 의존(계약 §1.1/§1.4).

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4). NavKey 없음.
- 저장 성공은 **전역 상태(userName Flow)만 뒤집는다** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- `:feature:login` — 직접 의존 없음. 같은 루트 게이트의 형제 분기다(게이트 신호 userName·세션은 core:datastore 경유).
- `:core:datastore` — `UserPreferencesDataSource`(이름 저장 = 온보딩 완료 신호, 이름 제안 읽기).
- `:core:auth` — `TokenManager.signOut()`(반복 실패 탈출구 `SignOutUseCase`가 부른다).
- `:app` — 루트 게이트 소유. `Onboarding` 분기가 이 화면을 렌더한다.
