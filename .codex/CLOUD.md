# Codex Cloud에서 Android 작업하기

클라우드 환경에는 이 저장소와 `beom84/untangle-project`, `ams-3-idiots/untangle-ios`를 연결한다. 저장소별 규칙과 커밋은 분리한다. 정본 문서 경로는 `AGENTS.md`, iOS 대조 절차는 `cross-repo-parity` 스킬을 따른다.

## 도구 준비

Git, Bash, ripgrep, Python 3.11 이상과 Java를 준비한다. Gradle 데몬의 JDK 17은 `gradle/gradle-daemon-jvm.properties`, Gradle 배포 버전과 체크섬은 `gradle/wrapper/gradle-wrapper.properties`가 정본이다. 시스템 Java가 더 새 버전이어도 데몬의 버전 핀을 바꾸지 않는다.

2026-10-24 기준 SDK 준비 대상은 compileSdk 37의 `platforms;android-37.0`과 AGP 기본 Build Tools `36.0.0`이다. 이후에는 build-logic과 Android 플러그인 버전을 확인해 준비한다. SDK는 공식 도구로 설치하고 실제 설치 경로를 `ANDROID_HOME`에 등록한다. 설치 단계에서 내보낸 변수가 새 작업에도 유지된다고 가정하지 않는다.

환경에서 패키지 관리자 도메인을 허용한다. 필요한 다운로드·Maven 호스트는 `services.gradle.org`, `downloads.gradle.org`, `plugins.gradle.org`, `plugins-artifacts.gradle.org`, `repo.maven.apache.org`, `repo1.maven.org`, `dl.google.com`, `maven.google.com`, `sdk-download.airbridge.io`다. 실제 추가 저장소는 `settings.gradle.kts`를 확인한다.

```bash
bash .codex/cloud/setup.sh --check-only
bash .codex/cloud/setup.sh
```

첫 명령은 도구·SDK·하네스만 검사한다. 두 번째 명령은 Gradle wrapper 버전도 확인하므로 최초 실행에는 네트워크가 필요할 수 있다. 스크립트는 도구를 설치하거나 설정·비밀 파일을 만들지 않는다.

## 빌드와 비밀값

Dev 빌드에는 배포 서명키나 prod Airbridge 토큰이 필요 없다. Firebase 설정 파일은 저장소에 포함돼 있다. Prod 검증의 `AIRBRIDGE_APP_TOKEN`은 `core/analytics/build.gradle.kts`가 Git 제외 파일 `local.properties`에서 읽는다. 환경변수만 등록해도 빌드가 읽는다고 가정하지 않는다. Prod 작업에 필요한 경우 사용자가 제공한 값을 그 파일에 주입하되 기존 다른 설정을 보존하고 값을 출력하거나 커밋하지 않는다. HTTPS 요청용 Network secret은 이 파일 입력을 대신하지 못한다.

배포 서명키·업로드 자격 증명과 로컬 MCP 토큰은 기본 환경에 복사하지 않는다. 토큰이 없으면 prod 검증을 미실행으로 보고하고 임의의 값으로 통과시키지 않는다.

## 검증 범위

환경 설치·wrapper 확인은 앱 검증이 아니다. 코드 변경 뒤에는 `gradle-build-check`에 따라 변경 모듈과 소비 모듈의 관련 테스트 및 최종 앱 관문을 수행한다. 문서·하네스만 바꿨다면 구조·참조·동조와 관련 도구 검사만 수행한다. Linux에서 에뮬레이터·기기 확인을 하지 못한 화면 변경은 시각 검증 대기로 보고한다.
