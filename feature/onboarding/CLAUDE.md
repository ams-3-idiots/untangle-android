# :feature:onboarding — 로그인 직후 프로필 셋업 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **로그인 직후 프로필 셋업 슬라이스(#129)** — 현재는 온보딩 이름 입력 화면 하나(향후 온보딩 스텝이 늘면 여기에). 이름 저장(user prefs) 자체가 온보딩 완료 신호다: feature:login 게이트가 `core:datastore` `UserPreferencesDataSource.userName` Flow를 관찰하고 있어 저장이 반영되는 순간 앱 콘텐츠로 교체된다(네비게이션 효과 없음 — "전역 상태만 뒤집는" 관례).
- **게이트가 아니라, 게이트의 슬롯으로 렌더되는 화면이다.** 백스택 목적지도 오버레이도 아니어서 **NavKey를 정의·소비하지 않는다** — feature:login `LoginGate(onboarding = ...)` 슬롯에 **app이** `OnboardingNameRoute()`를 주입한다(feature↛feature: login은 이 모듈을 모르고, 조립은 유일하게 피처들을 의존하는 app 소관).
- 뒤로가기 = 로그아웃(이름 저장 전 이탈): `SignOutUseCase`가 공유 세션 스토어를 직접 비우면 login의 SessionManager가 관찰해 게이트가 로그인 화면으로 복귀한다(아래 seam 참조).

## 공개 표면
- **`OnboardingNameRoute`만 public** (루트 패키지 `com.untangle.feature.onboarding` — login이 `LoginGate`를 루트 패키지에 두는 선례). 나머지(Contract·ViewModel·Screen·UseCase)는 전부 `internal`.

## 여기 두는 것
- `OnboardingNameRoute.kt` — **유일한 public** 진입점(stateful 호스트). 게이트가 app Scaffold **위**에서 렌더하므로 실패 스낵바는 자체 Scaffold에 로컬 호스팅한다(login `LoginRoute` 선례).
- `presentation/` — `OnboardingContract`(MVI State/Intent/reducer Event/SideEffect 통합 파일), `OnboardingViewModel`(`BaseViewModel` — 저장 성공은 상태만, 실패만 스낵바), `OnboardingNameScreen`(stateless — TangleFace 110dp 히어로·"이름을 알려주세요!"·[확인] trim 빈 값 비활성). 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/usecase/` — `SetUserNameUseCase`(`UserPreferencesDataSource.setUserName(trim)` 얇은 래퍼), `SignOutUseCase`(뒤로가기 로그아웃). **`data/` 패키지는 없다** — 원격·Room 접근이 0이고 prefs 얇은 래퍼뿐이라 usecase가 core:datastore의 prefs datasource를 직접 주입한다(login SessionManager 선례).

## 로그아웃 seam (§3-A)
- login의 `LogoutUseCase`(best-effort 원격 revoke 경유)는 login `internal`이라 여기서 못 쓴다(feature↛feature). feature:settings 수동 로그아웃 선례(§3-A 로그아웃 seam)대로 **`SessionPreferencesDataSource.clear()` 직접 호출**이 전부다 — 스토어가 비면 login `SessionManager`가 `session` Flow로 감지해 인메모리 스냅샷을 비우고 게이트가 로그인 화면으로 복귀한다. 원격 revoke 없는 최소 로컬 경로.
- user prefs(이름)는 비우지 않는다: 이 화면은 이름이 아직 저장되지 않았을 때만 게이트가 렌더한다(userName == null이 진입 전제) — 비울 것이 없다. 이름까지 동반 초기화하는 전체 로그아웃은 feature:settings 소유.

## Activity 스코프 VM 잔존 주의 (`Event.Cleared` 관례)
- 게이트가 렌더하는 화면이라 `OnboardingViewModel`은 화면이 사라져도 **Activity 스코프로 잔존**한다(#84 선례). 화면을 떠나는 **모든** 지점(저장 성공·뒤로가기 로그아웃)에서 `Event.Cleared`로 초기 State를 복원한다 — 없으면 로그아웃 후 재온보딩 진입 시 stale `isSaving=true`(필드 영구 비활성)·이전에 적다 만 이름이 노출된다(#129 버그 수정). **새 이탈 경로를 추가하면 반드시 `Cleared`를 함께 dispatch.**

## 계측 (`onboarding_name_saved`)
- `OnboardingViewModel`의 저장 성공 분기에서만 발화(파라미터 없음). 저장 성공 = 이름 스텝 통과라 실패 후 재시도해도 **성공한 한 번만** 세어진다. 재온보딩(다른 계정 로그인)은 새로운 통과이므로 다시 발화하는 것이 맞다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `OnboardingViewModel` 주입) + Hilt.
- 명시 선언: `projects.core.datastore`(이름 저장 user prefs + 뒤로가기 세션 clear — 이미 허용된 매트릭스 셀).
- 금지: 다른 `feature:*`(특히 login), `app` 의존(계약 §1.1/§1.4).

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4). NavKey 없음.
- 저장 성공은 **전역 상태(userName Flow)만 뒤집는다** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- `:feature:login` — `LoginGate`의 `onboarding` 슬롯이 이 화면을 렌더(직접 의존 없음 — 주입은 app). 게이트 신호(userName·세션)는 core:datastore 스토어 경유.
- `:core:datastore` — `UserPreferencesDataSource`(이름 저장 = 온보딩 완료 신호)·`SessionPreferencesDataSource`(뒤로가기 로그아웃 clear).
- `:app` — `LoginGate(onboarding = { OnboardingNameRoute() })` 슬롯 주입 조립점(+`justOnboarded`로 챗 오버레이 1회 자동 오픈).
