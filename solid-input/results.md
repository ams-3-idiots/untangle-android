# 현재 채팅 입력창 배치

상단 손잡이는 숨긴 채, 입력창 뒤로 대화가 보이지 않도록 배치했다. 소스 `34c32eefdd556316e2fa838edd1a38f464496f01`.

입력창과 대화 목록을 위아래 별도 영역에 둔다. 목록에는 입력창을 제외한 남은 높이를 배분하므로 스크롤한 대화가 입력창 영역으로 내려오지 않는다. 입력창 실측 높이 상태와 겹치기용 여백 계산은 제거했다. 키보드가 시트 바깥 크기·닫힘 목적지를 바꾸지 않도록 한 기존 수정은 유지한다.

[일반 진입](screens/normal.png) · [스크롤](screens/scrolled.png) · [키보드](screens/keyboard.png) · [여러 줄 입력](screens/multiline.png).

Galaxy S21 / Android15 실기기에서 다음을 확인했다.

- 스크롤 후 입력창 아래 여백 `(0,2230)–(1080,2270)`의 43,200픽셀이 모두 배경색이다. 기존 떠 있는 배치에서는 같은 구간에 대화 색이 보였다. 이 좌표는 해당 기기 화면 기준이며 범용 시각 테스트가 아니다.
- 여러 줄 입력은 위로 늘고 하단 버튼 위치는 유지된다. 검증용 입력은 전송하지 않고 지웠다.
- 첫 Back은 키보드만 내린다. 손잡이가 없어도 상단 끌기로 시트가 닫힌다. 일반/IME 상태의 시트 경계는 `[0,227][1080,2274]`로 같다.
- 기존 IME/X/Back/재진입 실기기 자동 테스트 1개가 통과했다. [기기 기록](logs/device-checks.json) · [테스트 로그](logs/solid-input-ime-test.log).
- `:app:assembleDevDebug`, `:app:assembleDevRelease`, `:app:assembleProdRelease`(R8), `:app:lintDevDebug`, `:feature:chat:impl:testDevDebugUnitTest` 성공. 채팅 테스트 160개, 실패 0개. [빌드 로그](logs/solid-input-build.log).
- 독립 Kotlin 리뷰 지적 0개. 추가된 주석 없음. [설치 APK 해시·소스·테스트 수](build-inputs.json).

현재 계정의 실제 대화로 확인했으며 메시지·할 일을 생성하지 않았다. API28/29·다른 기기·서버 선택지/녹음 바 표시는 이번에 실측하지 않았다. 새 성능 개선 수치를 주장하지 않는다.
