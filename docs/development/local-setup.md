# 로컬 개발 셋업

`local.properties`(gitignore 대상)가 빌드에 넣는 값의 **유일한 출처**다. 값 자체는 저장소에 두지 않는다.

## `local.properties` 키

| 키 | 없으면 | 읽는 곳 |
|---|---|---|
| `sdk.dir` | 빌드 자체가 안 된다 | Android Gradle Plugin |
| `BASE_URL` | 기본 백엔드로 폴백(`https://api.gbstudio.kr/api/v1/`) | `core/network` → `BuildConfig.BASE_URL` |
| `TEST_KEY` | **로그인 화면의 "개발 계정으로 로그인" 버튼이 안 보인다** | `feature/login` → debug `BuildConfig.TEST_KEY` |
| `UNTANGLE_UPLOAD_STORE_FILE`<br>`…_STORE_PASSWORD` · `…_KEY_ALIAS` · `…_KEY_PASSWORD` | release가 **서명 없이** 빌드된다(실패하지 않는다) | `:app` release `signingConfig` |

`BASE_URL`·`TEST_KEY` 값은 **따옴표를 포함한 리터럴 그대로** 적는다 — 빌드가 `buildConfigField`에 verbatim으로 넘기므로 다시 감싸면 깨진다.

```properties
sdk.dir=/Users/<you>/Library/Android/sdk
BASE_URL="https://api.gbstudio.kr/api/v1/"
TEST_KEY="<팀에서 받은 값>"
```

## debug 로그인 — 진입점은 하나다

**2026-08-08부터 콜드스타트 자동 로그인(`AUTH_BYPASS`)이 은퇴했다.** 앱을 켜면 **언제나 로그인 화면**이 뜬다.

| | 이전 | 지금 |
|---|---|---|
| 콜드스타트 | `AUTH_BYPASS=true`면 자동 로그인 | 항상 로그인 화면 |
| 개발용 진입 | 자동 우회 + 수동 버튼 둘 다 | **"개발 계정으로 로그인" 버튼 한 번 탭** |
| 스위치 | `AUTH_BYPASS` + `TEST_KEY` | `TEST_KEY`만 |

**해야 할 일**: `local.properties`의 `AUTH_BYPASS` 줄은 이제 아무 효과가 없다 — 지워도 되고 둬도 무해하다. `TEST_KEY`는 그대로 필요하다.

두 진입점이 하던 일은 같았다(`POST auth/test-login`으로 **실 서버 세션**을 받는다 — 가짜 인증 상태가 아니라 AI·신고·401 회전까지 프로덕션과 동일하게 동작한다). 자동 우회를 뺀 이유는 그것이 `:core:auth`(프로덕션 모듈)에 public seam 하나와 buildType 바인딩 2벌을 요구했기 때문이고, 사는 값은 "로그인 화면이 깜빡이지 않는 것" 하나였다. 근거 정본: `core/auth/CLAUDE.md`, 결정 이력은 루트 `CLAUDE.md` 2026-08-08 행.

실 Google 로그인을 테스트하려면 그냥 Google 버튼을 쓰면 된다 — 예전엔 `AUTH_BYPASS`를 꺼야 했다.

## 기기에서 실행

```bash
adb devices                                   # 대상 확인
ANDROID_SERIAL=<serial> ./gradlew :app:installDebug
adb -s <serial> shell am start -n untangle.ai.kr/com.untangle.app.MainActivity
```

`applicationId`(`untangle.ai.kr`)와 런처 클래스 패키지(`com.untangle.app`)가 **다르다**(#143) — `pkg/.Activity` 축약형은 동작하지 않으므로 위처럼 FQCN을 쓴다.

## 주의

- **`pm clear`는 로컬 데이터를 지운다** — 할 일은 offline-only(Room)라 백업이 없다(#205로 Auto Backup도 꺼져 있다). 재현이 꼭 필요할 때만.
- **경로에 한글이 있는 worktree에서는 빌드가 깨진다** — Gradle이 프로젝트 간 의존성만 해석하지 못해 "심볼을 찾을 수 없다"는 컴파일 에러로 위장한다. worktree는 ASCII 경로에 만든다.
- **Google 로그인은 서명 인증서별로 등록이 필요하다** — 현재 Firebase에 등록된 것은 debug 키스토어 지문뿐이라, release/Play App Signing 빌드에서는 로그인이 동작하지 않는다.
