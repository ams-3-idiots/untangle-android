# 재측정 순서

Galaxy S21 / Android 15의 기존 로그인 세션에서 실행한다. 앱 데이터는 삭제하지 않는다. 스크립트는 이 실기기 serial과 작업 경로를 고정하므로 다른 환경에서는 첫 부분의 값을 맞춘다.

1. 비교할 커밋의 devRelease를 조립한다. 수정 전은 dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa, 수정 후는 build-inputs.json의 source_sha다. APK는 저장소에 업로드하지 않았다.
2. `install_profiled.py APK LABEL`을 실행한다. 덮어 설치 → 프로세스 종료 → 컴파일/ART 학습 기록 초기화 → 내장 프로필 설치 결과 1 확인 → speed-profile 컴파일 순서다. 계정·Room·Preference 값은 유지한다. 본 비교는 APK마다 이 준비를 한 번 수행한 뒤 3회 측정했다.
3. `ime_dismiss_capture.py LABEL --video`를 3회 **순서대로** 실행한다. 동시 실행하면 장치·Perfetto 경로를 공유해 무효다. 홈과 chat_fab, chat_sheet, EditText를 실제로 확인하고 IME 표시 상태를 검사한다. X 입력 전 gfx 통계를 초기화하며 `/proc/uptime`으로 시간 창을 기록한다.
4. Perfetto는 sched·gfx/view/wm·ART·FrameTimeline을 포함한다. phase.json의 PID와 start_ns/end_ns에 해당하는 메인 스레드 `Choreographer#doFrame %`를 조회하고 resynced 항목은 제외한다. frames.csv의 ms는 slice.dur / 1e6다. FrameTimeline의 display latency와 다른 지표다.
5. `--drag --video`는 X 대신 500ms 아래로 끌기를 실행한다. 길이가 다르므로 X 측정과 직접 비교하지 않는다.
6. 최종 테스트 APK를 설치하고 `ChatSheetInteractionTest`를 실행한다. 기존 APK에서 bounds 단언 실패와 수정 APK에서 통과를 모두 보관한다. `verify_ime_dismiss_ui.py`로 실제 스크롤·드래그·배경 터치·Back·IME·모드 복원·탭 이동을 별도 확인한다.
7. `pm path`가 가리키는 설치 base.apk를 읽어 조립 APK와 SHA-256을 비교한다. 실제 측정 APK는 build-inputs.json에 명시했다.

프로필을 재생성할 때는 최종 nonMinifiedRelease와 테스트 APK를 사용한다. BaselineProfileGenerator 성공 출력을 확인하고 startup-prof 원본을 보관한다. AndroidX/ART가 같은 descriptor의 H/S/P 표시를 나누어 출력할 때는 normalize_ime_profile.py로 관측 플래그의 합집합만 취한다. 원본과 정규화 후의 descriptor 집합이 같고 미관측 플래그가 없음을 검사한다. 프로필 입력이 바뀌면 R8 포함 조립을 다시 완료한 APK로 측정한다.

최종 애니메이션 배율 animator/transition/window는 모두 1.0이었다. 이 값은 측정 종료 시 확인했다. thermal 상태는 각 회차에 따로 저장했다. 녹화를 켠 조건이므로 수치를 녹화 없는 일상 사용에 그대로 대입하지 않는다.
