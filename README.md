# Android 성능 수정의 실기기 증거

- [수정 및 측정 결과](results.md)
- [계측 방법과 재실행 안내](measurement-method.md)
- [이전 Splash·계획 결과](previous-results.md)
- [채팅 전후 영상](chat-entry-before-after.mp4)
- [Splash 전후 영상](splash-before-after.mp4)

이 브랜치는 PR용 캡처·측정 자료 보관 전용이며 main에 병합하지 않는다. APK는 올리지 않았다. build-inputs.json에는 비교한 빌드의 SHA-256을 보관했다.

## ChatRoute 분리 후 재확인

공개 ChatRoute를 피처 루트에 두고 내부 ChatBottomSheet로 시트 UI를 분리했다. [새 구조·Splash 수정 위치·실기기 재측정·검증 한계](chat-route-refactor/results.md)를 별도로 기록했다. 이 문서의 이전 측정 수치는 당시 코드에 대한 기록이다.

- [키보드를 연 채 채팅 닫기 수정·측정](ime-dismiss-fix/results.md)

- [채팅 손잡이 숨김·입력창 떠 있는 배치](floating-input/results.md)

- [현재 채팅 입력창 배치: 뒤로 대화가 보이지 않음](solid-input/results.md)

- [시스템 스플래시 전환·복원·딥링크·실기기 검증](system-splash/results.md)
