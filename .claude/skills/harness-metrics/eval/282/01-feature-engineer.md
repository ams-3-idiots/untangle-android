---
pr: 282
branch: "feat/guest-login-279"
agent_type: "feature-engineer"
model: "opus"
description: "feature:login 로그인 진입점 제거"
dispatched_at: "2026-09-04T09:18:06.507Z"
ended_at: "2026-09-04T09:24:33.964Z"
calls: 28
base_commit: "3401814d05e79dc349b7c8db8bff7f27451a9b36"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-Documents-Android-Untangle/4d67fc95-019e-40c9-8895-0f445c0785e7/subagents/agent-a2573631033e82f4b.jsonl"
---

작업 디렉터리는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/login-removal-281`입니다(격리된 git worktree, 브랜치 `feat/login-entry-removal-281`). 반드시 이 디렉터리 안에서만 작업하고 다른 디렉터리로 이동하지 마십시오.

GitHub issue #281 "[#278 S3] 로그인 진입점 제거"의 `feature:login` 몫을 구현합니다. `gh issue view 281`로 본문 전체(특히 D1·D2·D3)를 먼저 읽고, `feature/login/CLAUDE.md`도 읽으십시오.

**당신이 소유하는 파일은 `feature/login/` 아래뿐입니다.** `core/auth/`·`feature/settings/`·`feature/onboarding/`은 다른 에이전트가 병렬로 수정 중이므로 절대 건드리지 마십시오(읽는 것은 괜찮습니다).

## 배경 — 지금 이 브랜치의 상태

바로 앞 단계(S1, PR #282)에서 이 화면에 "시작하기" 게스트 CTA가 이미 들어가 있습니다. `TokenManager.ensureGuestSession()`이 발급을 담당하고, 이 피처는 버튼과 실패 문구 번역만 소유합니다. 이번 단계는 **그 옆에 남아 있는 Google·dev 로그인 경로를 걷어내는 것**입니다.

## 지켜야 할 것 (D1)

- **화면은 남깁니다.** 통째로 없애고 자동 발급하는 방식이 아닙니다. 만 14세 하한 고지(`presentation/component/LegalConsentNotice.kt`)를 놓을 표면이 필요하기 때문이고, 그 고지는 개인정보 보호법 제22조의2에 따른 것입니다. **`LegalConsentNotice`는 반드시 그대로 남습니다.**
- 발급 트리거는 여전히 **시작하기 버튼 하나**입니다. 콜드스타트 자동 발급을 만들지 마십시오.

## 삭제할 것

D3의 표를 Android 실제 형상으로 좁힌 목록입니다. 지우기 전에 각 심볼의 참조를 `grep`으로 확인하고, 남는 참조가 없는지 검증하십시오.

**presentation**
- `presentation/component/GoogleSignInButton.kt`
- `presentation/login/GoogleSignInHelper.kt`
- `LoginContract`의 `Intent.SubmitCredential` · `Intent.SignInFailed` · `Intent.TestSignIn`, `State.testLoginAvailable`
- `LoginViewModel`의 해당 분기와 `LoginWithGoogleUseCase`·`TestLoginUseCase` 주입
- `LoginScreen`의 Google 버튼·dev 버튼과 그 파라미터, `LoginRoute`의 Credential Manager 호출부

**domain**
- `domain/usecase/LoginWithGoogleUseCase.kt` · `domain/usecase/TestLoginUseCase.kt`
- `domain/model/ProviderCredential.kt` · `domain/model/LoginProvider.kt`
- `LoginRepository`에서 `loginWithGoogle`·`isTestLoginAvailable`·`testLogin` 제거 → **`startGuestSession()` 하나만 남습니다**
- `LoginFailureReason`에서 이제 발생할 수 없는 값 제거: `CANCELLED`·`NO_ACCOUNT`·`CREDENTIAL`·`INVALID_TOKEN`·`DEV_UNAVAILABLE`. **남는 것은 `VALIDATION`·`SERVER`·`OFFLINE`·`RATE_LIMITED`·`UNKNOWN`입니다.** 각 값이 정말 도달 불가인지 `LoginRepositoryImpl.toFailure()`의 분기와 대조해 확인하고, 도달 가능한 값을 지우지 마십시오.

**data**
- `data/remote/service/LoginService.kt` · `data/remote/datasource/LoginRemoteDataSource.kt`
- `data/remote/dto/LoginDtos.kt`의 `LoginRequestDto`·`LoginResponseDto`·`toAuthTokens()`. ⚠️ **`ProblemDto`는 지우지 마십시오** — `LoginRepositoryImpl.problemDetailOrNull()`이 게스트 발급 실패 본문 파싱에 그대로 씁니다. 파일에 `ProblemDto`만 남으면 파일명을 실제에 맞게 정리하십시오.
- `data/di/LoginServiceModule.kt`(더는 제공할 service가 없습니다)
- `LoginRepositoryImpl`에서 Google·test 경로와 `commit()`·`METHOD_GOOGLE`·`METHOD_DEV`·`LoginRemoteDataSource` 주입 제거. **남는 것은 `startGuestSession()`과 `toFailure()` 번역입니다.** `login_completed`의 `method`는 `guest` 하나가 됩니다.

**테스트 로그인 seam 일체 (dev flavor)**
- `data/repository/TestLogin.kt` · `src/dev`(또는 `src/debug`)의 `TestLoginImpl`·`TestLoginService`·`TestLoginSession`·`TestLoginModule` · `src/release`(또는 `src/prod`)의 `TestLoginModule`
- 실제 소스셋 이름을 `find feature/login/src -maxdepth 1 -type d`로 먼저 확인하십시오.
- **근거:** 이 seam이 살던 이유는 "QA가 Google 계정 없이 세션을 얻는다"였는데, 이제 모든 빌드에서 시작하기 버튼이 같은 일을 합니다. 존재 근거가 사라졌습니다.

**build.gradle.kts**
- `libs.androidx.credentials` · `libs.androidx.credentials.play.services.auth` · `libs.googleid` 제거
- `TEST_KEY` `buildConfigField`와 그것을 위한 `localProperties` 읽기 블록, `buildFeatures { buildConfig = true }` 제거(다른 BuildConfig 소비처가 없는지 확인 후)
- `gradle/libs.versions.toml`은 **건드리지 마십시오** — 다른 모듈이 쓸 수 있고 카탈로그는 gradle-architect 소관입니다. 별칭이 이제 어디서도 안 쓰인다면 그 사실만 보고하십시오.

**문자열 (`src/main/res/values/strings.xml`)**
- `google_web_client_id` · `login_google_sign_in` · `login_dev_sign_in` · `login_error_invalid_token` · `login_error_dev_unavailable` · `login_error_google_cancelled` · `login_error_unexpected_credential` 제거
- **남기는 것**: `login_hero_title`·`login_hero_subtitle`·`login_guest_start`·`login_error_validation`·`login_error_rate_limited`·`login_error_server`·`login_error_offline`·`login_error_generic`·`login_legal_*` 3종
- 지운 키가 코드 어디에서도 참조되지 않는지 `grep -rn "R.string.<key>"`로 확인하십시오.

## 문서

`feature/login/CLAUDE.md`를 이 상태에 맞게 갱신하십시오. 이 모듈은 이제 **게스트 시작 화면 하나**를 소유합니다. Google Credential Manager·테스트 로그인·`auth/login`·`auth/logout` 서술을 걷어내고, `LegalConsentNotice`가 왜 반드시 남는지(개인정보 보호법 제22조의2 고지 표면)를 명시하십시오. 모듈 이름 `feature:login`은 **리네임하지 않습니다**(구조 변경은 이 issue의 범위 밖).

## 규율

- 저장소 CLAUDE.md의 **주석 규율**: 현재형 제약·근거만. 변경 서사("옛 Google 경로 대신", "#281에서 제거됨")를 코드 주석에 남기지 마십시오 — 그 서사는 변경 이력이 담습니다.
- `LoginRoute`만 public, 나머지 `internal`.
- 지운 심볼을 참조하는 테스트(`src/test`)도 함께 정리하십시오. **게스트 경로 테스트 4건은 반드시 남깁니다.**

## 완료 보고

`./gradlew :feature:login:compileDevDebugKotlin`과 `:feature:login:testDevDebugUnitTest`를 실행하고 **실제 출력**을 보고하십시오(다른 에이전트가 core:auth를 병렬 수정 중이라 앱 전체 빌드는 통합 시점에 제가 돌립니다). 커밋하지 마십시오 — D2가 "삭제 전용 커밋"을 요구하므로 제가 통합 시점에 커밋을 분리합니다. **삭제한 파일 목록**을 빠짐없이 보고하십시오(변경 이력에 되살릴 목록으로 적어야 합니다).
