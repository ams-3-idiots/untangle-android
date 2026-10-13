# :feature:splash — 시작 전 세션 판정

## 역할
- 인증 상태를 읽어 세션 있음·없음 결과만 app에 알리는 화면 피처다. 다음 목적지와 백스택 조작은 app이 소유한다.
- presentation만 둔다. 저장·원격 요청·도메인 조합이 없으므로 data/domain 계층을 만들지 않는다.

## 여기 두는 것
- 공개 진입점 `SplashRoute`·`splashEntry`, 내부 화면·ViewModel·MVI 계약.
- `screen_view(splash)`는 Route가 소유한다. 화면 함수와 프리뷰는 계측 provider 없이 그릴 수 있다.

## 의존성
- `untangle.android.feature`가 화면·MVI·NavEntry에 필요한 core와 Compose 의존을 제공한다.
- `core:auth`는 `TokenManager.authState` 읽기 전용이다. 하이드레이션 시작과 세션 생성·폐기를 하지 않는다.
- `core:navigation`에서는 자기 목적지 키만 쓴다. `Navigator`와 다음 화면 키를 받거나 참조하지 않는다.

## 소비처
- app이 `splashEntry`의 두 콜백에 시작 전 화면 제거·로그인 단일 스택 전환을 배선한다.
