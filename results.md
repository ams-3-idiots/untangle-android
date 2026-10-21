# Android 버벅임·반짝임 수정 및 실기기 검증 결과

2026-10-21 · Galaxy S21(SM-G991N), Android 15 · 작업 폴더 [https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd) · 브랜치 `perf/ui-frame-performance` · 기준 커밋 `7953b0b9ad5a814611fbf74668d5a35247edfcde`.

**이번 추가 수정으로 채팅 첫 진입의 가장 긴 메인 스레드 프레임 중앙값이 49.61ms에서 23.48ms로 약 53% 감소했다.** 같은 기기에서 수정 전후를 번갈아 3회씩 측정했고 모두 개선됐다. 버벅임이 완전히 없어졌다는 결과는 아니다. 실기기에는 최종 devRelease와 프로필을 적용해 두었고, 계정·대화·할 일 데이터는 유지했다. 이 기록은 PR 준비 전 최종 소스에서 측정했다.

## 원인과 이번 수정

기존 채팅은 `ModalBottomSheet`가 별도 Dialog Window를 만들었다. 긴 프레임 안에서 창을 추가하는 동기 호출, 첫 창 배치, 화면 측정이 연속으로 실행됐다. ViewModel 생성만의 문제로 보기는 어려웠다. 임시 Trace 진단에서 ViewModel 생성은 4.34ms였고, 다른 프레임 기록에서는 창 등록이 포함된 `Compose:onRemembered`와 첫 `relayoutWindow`에 큰 비용이 나타났다.

중앙값 회차의 실제 분해는 [수정 전 기록](./evidence/chat-paired-before-2/worst-frame-breakdown.csv), [수정 후 기록](./evidence/chat-paired-after-3/worst-frame-breakdown.csv)에 있다. 수정 전 49.61ms 프레임에서 `onRemembered` 14.89ms, 첫 창 재배치 7.22ms가 관찰됐다. 수정 후 23.48ms 프레임에는 첫 별도 창 재배치가 없고, `measure` 11.44ms와 재구성 등은 남는다. 하위 구간은 중첩되므로 숫자를 모두 더하지 않는다.

[ChatOverlay.kt](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/ChatOverlay.kt)에서 같은 Activity 안에 `BottomSheetScaffold`로 채팅을 띄우도록 바꿨다. 기존 모양·높이·애니메이션·드래그 닫기를 유지하면서 배경 터치 차단, 접근성 배경 숨김, 포커스 범위, 뒤로가기와 닫기를 명시했다. 별도 창 생성과 첫 창 배치 비용을 없애는 변경이다.

키보드는 채팅이 열려 있는 동안 인셋으로 위치를 결정한다. 플랫폼 pan이 함께 작동해 화면이 두 번 움직이지 않도록 일시적으로 조정 모드를 바꾼다(API 30 이상 `adjustNothing`, API 28/29 `adjustResize`). MainActivity의 기존 실제 기본 동작인 `adjustPan`을 [Manifest](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/app/src/main/AndroidManifest.xml:83)에 명시해 닫은 뒤 확실히 복원한다. 실기기 기록은 `pan → nothing → pan`이다. 키보드를 숨긴 뒤 입력창 포커스가 Back을 먼저 소비하던 문제도 고쳐, 첫 Back은 키보드만 내리고 두 번째 Back은 채팅을 닫는다.

최종 소스로 Baseline/Startup Profile 26,723개 규칙을 다시 생성했다. 필수 화면을 찾지 못하면 프로필 수집이 실패하도록 보강했고, 첫 진입만 반복 측정하는 벤치마크와 키보드·Back·닫기 버튼 실기기 회귀 테스트를 추가했다. 임시 Trace·Back 진단 로그는 제품 코드에서 제거했다. JankStats 수집·전송 로직은 바꾸지 않았다.

## 같은 조건의 수정 전후 비교

비교 대상은 **이전 Splash·계획·프로필 수정이 반영된 devRelease**와 이번 최종 devRelease다. 매 회차 ART 학습·컴파일 프로필만 초기화하고 각 APK의 내장 프로필을 설치해 `speed-profile`로 준비했다. 프로세스 재시작→홈 3초 대기→첫 채팅 진입을 측정했다. 순서는 전1→후1→전2→후2→전3→후3, 모든 회차 thermal status 0이었다.

| 회차 | 수정 전 최장 프레임 | 수정 후 최장 프레임 |
|---|---:|---:|
| 1 | 61.60ms | 21.11ms |
| 2 | 49.61ms | 24.74ms |
| 3 | 48.75ms | 23.48ms |
| 중앙값 | **49.61ms** | **23.48ms** |

이 값은 첫 진입 구간의 메인 스레드 `Choreographer#doFrame` 처리 시간 최댓값이다. 전체 로딩 시간이나 평균 FPS가 아니다. 범위는 48.75–61.60ms에서 21.11–24.74ms로 줄었다. 호스트 변경과 프로필 갱신을 합친 결과이며, 각각의 효과를 따로 추정한 비율은 아니다. [회차별 CSV](./frame-comparison.csv), [측정 방법과 재실행 안내](./measurement-method.md), [빌드 입력 SHA-256](./build-inputs.json)에 조건과 원본 경로를 남겼다.

추가로 devBenchmarkRelease의 `ChatEntryBenchmarks`를 실기기에서 5회 실행했다. `frameDurationCpuMs`는 P50 5.4 / P95 10.1 / P99 20.8ms, `frameOverrunMs`는 P50 2.9 / P95 8.5 / P99 15.0ms였다. 공식 프레임 지표는 위 전후 표와 빌드·정의가 달라 직접 비교하지 않는다. 양의 overrun과 20ms대 프레임이 남아 있으므로 높은 주사율에서 완전히 매끄럽다고 단정하지 않는다. [원본 JSON](./macrobenchmark/benchmarkData.json)과 [실행 로그](./logs/chat-macro-final.log), 회차별 Perfetto도 보관했다.

## 실기기 동작과 화면

자동 테스트로 진입 시 키보드가 저절로 뜨지 않는 것, 입력창 탭 뒤 첫 Back은 키보드만 숨기는 것, 두 번째 Back은 채팅을 닫는 것, 재진입 뒤 닫기 버튼을 검증해 통과했다. [실행 로그](./logs/chat-interaction-green.log).

별도 실기기 검사에서 대화 스크롤 중 채팅 유지, 핸들 드래그 닫기, 키보드가 열린 상태의 드래그 닫기, 배경 탭 닫기, 빠른 진입·Back 3회, 접근성 트리에서 배경 숨김, 닫은 뒤 배경 접근성·탭 전환 복원, Window 조정 모드 복원을 확인했다. [검사 결과](./after-ui/checks.json).

[채팅 진입 비교 영상](./chat-entry-before-after.mp4)은 왼쪽이 수정 전, 오른쪽이 수정 후다. 녹화는 시각 확인용이며 수치 계산에는 사용하지 않았다. [최종 채팅 화면](./after-ui/chat.png), [키보드 화면](./after-ui/keyboard.png)도 보관했다.

## 이전 수정과 함께 보는 결과

- Splash → 홈: 전환 애니메이션과 Scaffold 여백 때문에 로고 위치가 튀는 경로를 없앴다. 시각 개선은 [이전 비교 영상](splash-before-after.mp4)에서 확인할 수 있다.
- 계획 탭: 시간 눈금 25개를 매번 배치하던 경로를 캐시된 텍스트 그리기로 바꾸고 보이는 시간대만 그린다. 접근성 노드·위치는 유지했다. 당시 동일 프로필 준비 조건 2회 비교에서 첫 진입 최장 프레임은 22.4–25.4ms → 15.9–20.7ms였다.
- 대량 할 일·계획 스크롤: 현재 계정은 할 일 1개·계획 블록 없음이므로 개선을 입증하지 못했다. 이 제한은 그대로다.
- 이전 채팅 `BoxWithConstraints` 변경 실험은 개선을 입증하지 못해 제거했다. 이번 변경은 별도 창 생성 경로를 다룬다.

이전 측정 전체는 [Splash·계획·프로필 수정 보고서](previous-results.md)에 있다. 그 문서의 ‘채팅 개선 미확인’은 이번 추가 수정 **이전** 결과다.

## 검증·제한

- 최종 `assembleDevDebug`·`assembleDevRelease`·`assembleProdRelease` 성공(R8 포함). [빌드 로그](./logs/chat-final-build.log). 벤치마크 앱·테스트 빌드도 성공했다.
- 채팅 유닛 테스트 **160/160 통과**. 앱 전체는 **55/56 통과**. 실패 1개는 기존 `ShapeTokenHygieneTest`로, 변경하지 않은 UntangleInputBar/ChatBottomBar의 숫자 모서리 값이 원인이다. 수정 전에도 재현한 항목이며 이번에도 같은 실패다. 화면 전환 테스트 2개와 문자열 검사 2개는 통과했다. [앱 suite 로그](./logs/chat-final-app-suite.log).
- 프로필 수집 1개, 키보드·Back·닫기 실기기 테스트 1개, 5회 진입 벤치마크 1개 통과. 이전 계획 테스트 365개 통과 결과는 이전 보고서에 있다.
- 독립 리뷰 지적을 반영했고 추가 지적은 없었다. diff 검사·하네스 동조 검사를 통과했다. 추가 주석 14줄은 태그 복제 계약·플랫폼 인셋/Back 제약·저장 상태 순서·픽셀 반올림 등 편집 시 필요한 근거만 남겼다.

단일 S21과 현재 대화·계정에서 확인한 결과다. API 28/29, 다른 기기, 대량 데이터와 TalkBack 음성 탐색은 별도 실측하지 않았다. 최종 소스는 위 커밋 링크에 있다. 원래 작업 폴더의 다른 변경은 보존했다.

PR 준비 검사: `:app:lintDevDebug` 통과. 계측 당시 wm density 값은 별도 기록하지 않았으며, 캡처는 같은 S21의 1080×2400·font scale 1.15에서 촬영했다.

## ChatRoute 분리 후 재확인

공개 ChatRoute를 피처 루트에 두고 내부 ChatBottomSheet로 시트 UI를 분리했다. [새 구조·Splash 수정 위치·실기기 재측정·검증 한계](chat-route-refactor/results.md)를 별도로 기록했다. 이 문서의 이전 측정 수치는 당시 코드에 대한 기록이다.
