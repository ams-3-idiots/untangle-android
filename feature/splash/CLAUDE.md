# :feature:splash:api · :impl — 시작 전 세션 판정

## 역할
- 인증 상태를 읽어 앱 진입·로그인 이동 요청을 app에 알리는 화면 피처다. 실제 목적지 키와 백스택 조작은 app이 소유한다.
- presentation만 둔다. 저장·원격 요청·도메인 조합이 없으므로 data/domain 계층을 만들지 않는다.

## 여기 두는 것
- api: 키 `SplashNavKey`(`data object : NavKey`)만 내놓는다. 들어오는 이동이 없어 `Navigator` 확장 함수는 없다.
- impl: 공개 진입점 `SplashRoute`(컴포저블)·`splashEntry`, 내부 화면·ViewModel·MVI 계약.
- 화면 계측은 app의 목적지 매핑이 소유한다. Route와 화면 함수는 계측 provider를 요구하지 않는다.

## 의존성
- `untangle.android.feature`가 화면·MVI·NavEntry에 필요한 core와 Compose 의존을 제공한다.
- `core:auth`는 `TokenManager.authState` 읽기 전용이다. 하이드레이션 시작과 세션 생성·폐기를 하지 않는다.
- impl은 자기 api(키)만 의존하고 다른 feature의 api를 쓰지 않는다. `Navigator`와 다음 화면 키를 받거나 참조하지 않는다.

## 소비처
- app이 `splashEntry`의 `onNavigateToApp`·`onNavigateToLogin`에 시작 전 화면 제거·로그인 단일 스택 전환을 배선한다.
