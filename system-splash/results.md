# 시스템 스플래시 전환과 검증

소스 `b2887ba6`(시작 조립 `275bc5f5`, 내비게이션 초기 진입 `9f6cc967`). 비교 전 소스는 `34c32eef`다. [소스·APK 해시·테스트 수](build-inputs.json).

## 무엇을 바꿨나

앱 안의 Splash 화면을 홈으로 교체하던 단계를 없앴다. AndroidX 시스템 스플래시를 설치하고, 로그인 상태를 확인한 뒤 실제 첫 목적지의 배치가 끝날 때 걷는다. 홈의 네트워크 조회 완료까지 기다리지 않는다.

```mermaid
flowchart LR
    A[시스템 시작 화면 유지] --> B[기존 Activity ViewModel의 인증 상태 확인]
    B --> C[복원 상태 또는 홈·로그인 선택]
    C --> D[보류한 시작 딥링크 적용]
    D --> E[첫 목적지 배치 완료]
    E --> F[시스템 시작 화면 걷기]
```

- `MainActivity`가 `super.onCreate` 전에 `installSplashScreen()`을 호출한다. 유지 조건은 준비 여부만 읽는다.
- `AppStartup`이 기존 `MainActivityViewModel.authState`를 사용한다. 별도 시작 ViewModel·인증 상태 복제·ViewModel 안의 목적지 키는 없다.
- `Loading` 중에는 내비게이션을 만들지 않는다. 새 시작은 인증이면 홈, 미인증이면 로그인이다. 미인증 상태로 복원된 제품 화면은 그리기 전에 로그인으로 비운다.
- 첫 목적지의 `onGloballyPositioned`에서 준비 완료를 알린다. 스플래시가 그리기 직전을 막으므로 `onDraw`를 기다리면 서로 기다리는 상태가 된다.
- 기존 탭·상세·채팅 저장 형식은 유지한다. 세션이 있는 복원은 기존 화면을 사용한다. 읽을 수 없는 저장값은 기존 정책대로 전부 버리고 인증 결과에 따른 첫 목적지로 돌아간다. 삭제한 Splash 키 자체가 들어 있는 과거 저장값도 이 정책의 대상이다.
- 초기 딥링크는 첫 콘텐츠를 만들기 전에 적용하고 소비한다. 실행 중 링크는 콘텐츠 범위를 유지한다. 미인증 링크는 로그인 뒤까지 보류하며, 세션 소실과 동시에 온 링크도 먼저 소비하지 않는다.
- `feature:splash:api`·`:impl`, Splash 화면·Route·ViewModel·키·문구·테스트·화면 계측을 제거했다. `AppNavDisplay`의 Splash 전용 여백·애니메이션 분기도 제거했다. 일반 entry 콘텐츠 wrapper와 데코레이터 순서는 유지했다.
- 시작 아이콘은 기존 `ic_launcher_foreground`를 재사용한다. Compose의 제목·LoadingDots를 별도로 겹치지 않는다. 채팅 입력창·숨긴 손잡이·키보드 닫힘 수정은 유지했다.

## Galaxy S21에서 확인한 시작 전환

Galaxy S21 SM-G991N, Android 15/API 35, 1080×2400, physical density 480 / override 420, font scale 1.15. 애니메이션 세 값은 모두 1.0이다. 같은 계정·데이터를 유지하고 전후 각각 프로세스를 강제 종료한 새 시작 3회를 녹화했다.

| 관찰 | 수정 전 | 수정 후 |
|---|---|---|
| 로고·홈 콘텐츠가 없는 흰 화면 | 3회 중 2회 | 3회 모두 미관찰 |
| 시작 표시 | 투명 아이콘의 흰 시작 화면이 드러날 수 있음 | 시스템 로고 유지 후 홈으로 이어짐 |
| 로고 위치가 홈 여백에 따라 움직임 | 기존 구조의 위험 경로 | 앱 Splash 교체·여백 예외 자체를 제거. 영상에서 튐 미관찰 |

| 수정 전의 빈 흰 화면 | 수정 후 시스템 로고 | 수정 후 홈 |
|---|---|---|
| ![수정 전](before/blank.png) | ![시스템 로고](after/logo.png) | ![홈](after/home.png) |

[수정 전 연속 프레임](before/transition-contact.jpg) · [수정 후 연속 프레임](after/transition-contact.jpg).

원본 영상: 전 [1](before/launch-1.mp4) · [2](before/launch-2.mp4) · [3](before/launch-3.mp4), 후 [1](after/launch-1.mp4) · [2](after/launch-2.mp4) · [3](after/launch-3.mp4).

검사 방법: 녹화의 실제 프레임을 270×600으로 디코딩하고 상태·내비게이션 바를 제외한 `(14,30)–(256,560)` 영역에서 모든 RGB가 253 이상인 픽셀이 99.5%를 넘고 표준편차가 3 미만이면 빈 흰 화면으로 분류했다. 수정 전 1회차는 10프레임(녹화 시각 0.692644–0.776289초), 2회차는 3프레임(0.867700–0.888044초), 3회차는 0프레임이다. 수정 후 세 회차는 모두 0프레임이다. 각 영상의 `launch-*-frames.json`과 `analysis.json`에 프레임별 값이 있다. 프레임 개수와 시간 범위는 영상 기준이며 실제 화면 갱신 횟수나 단절 시간 측정값과 같지 않다.

시스템 스플래시의 기본 페이드와 홈 데이터가 채워지는 변화는 남는다. 이번 결과는 이 기기의 녹화 3회에서 빈 화면·로고 튐을 관찰하지 못했다는 뜻이다. 모든 기기나 녹화되지 않은 짧은 프레임까지 제거했다고 단정하지 않는다. 전후 실행 프로필도 달라졌으므로 시작 속도나 CPU 성능 개선율을 주장하지 않는다.

## 복원·딥링크·키보드

최종 devRelease에서 다음을 확인했다. [기기 검사 결과](device-checks.json) · [실행 로그](device-run.log).

1. 앱을 종료한 뒤 `untangle://plan?source=widget&remaining=1`로 시작 → 계획 탭 도착.
2. 계획 탭 위에서 채팅 열기 → 시스템 구성 변경 뒤에도 채팅 유지. 시스템 모드는 원래 값으로 복구.
3. 앱을 배경으로 보내 프로세스 종료 → 프로세스가 실제 사라진 것을 확인. 다시 실행해 다른 PID로 시작한 뒤에도 채팅 복원. 채팅을 닫으면 계획 탭 유지.
4. 실행 중 같은 형식의 새 링크 수신 → 계획 탭 도착. 이후 할 일 탭 이동 정상.
5. 기존 `ChatSheetInteractionTest` 통과: 첫 Back은 키보드만 숨기고, 다음 Back은 시트를 닫는다. IME/X 닫기·재진입·시트 경계 유지도 확인했다. [로그](chat-regression.log).

계정·할 일·대화 데이터를 지우거나 메시지를 보내지 않았다. 실기기는 로그인된 기존 계정으로 확인했다. 미인증 복원·로그인까지 링크 보류·시작 중 Loading·콜드 링크에서 홈 미노출·웜 링크의 콘텐츠 범위 유지·세션 소실과 링크 동시 도착·보류 링크의 새 owner 복원은 자동 테스트로 검증했다. 상세와 비활성 탭·채팅 저장 상태의 복원은 앱·내비게이션 테스트에서 검증했다.

## 자동 검증과 실행 프로필

- 개발·개발 release·배포 release 조립(R8 포함)과 개발 lint 성공. [빌드·테스트 로그](build.log).
- 관련 유닛 테스트 359개, 실패·오류·건너뜀 0개: app 32개(관련 클래스), core navigation 전체 30개, login impl 전체 45개, plan 252개(링크·ViewModel). 무관한 전체 저장소 테스트는 실행하지 않았다.
- 독립 Kotlin 최종 리뷰 지적 0개. 하네스 동조 검사 성공.
- 주석 감사 4줄: app의 제한된 core 의존 설명 2줄, 공개 초기 키 계약 1줄, pre-draw/onDraw 대기 제약 1줄을 유지했다. [감사 결과](comments.txt).
- S21의 nonMinifiedRelease에서 기존 홈·스크롤·채팅 여정으로 실행 프로필을 다시 수집했다. 수집 테스트 1개 성공, 원본 26,658행과 정규화 결과 26,658행. 동일 descriptor에 관측된 H/S/P만 합치는 절차이며 이번에는 중복 행이 없었다. 삭제한 feature Splash 규칙은 없고 시스템 스플래시·새 시작 조립 규칙이 포함된다. 두 생성 파일의 SHA-256은 `4d2fb9de3833921f102176ed141d6722de0c23a24b116ba95e66377fc33da375`다. [수집 로그](profile-capture.log) · [원본](captured-startup-prof.txt) · [정규화·APK 해시](profile-normalization.json).

재현 스크립트: [시작 녹화](capture_system_splash.py) · [프레임 검사](analyze_system_splash.py) · [기기 복원 검사](verify_system_splash_lifecycle.py) · [프로필 수집](capture_system_splash_profile.py). 로컬 경로와 연결 기기 번호는 이 세션 기준이다. API 28/29의 호환 시작 화면은 실기기로 확인하지 않았다.

플랫폼 구현 근거: [Android 시스템 스플래시 이전 안내](https://developer.android.com/develop/ui/views/launch/splash-screen/migrate), [AndroidX core-splashscreen 1.2.0](https://developer.android.com/jetpack/androidx/releases/core).
