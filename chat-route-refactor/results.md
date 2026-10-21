# ChatRoute 분리와 실기기 재확인

코드: `dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa` ([PR #740](https://github.com/ams-3-idiots/untangle-android/pull/740)). Galaxy S21(SM-G991N), Android 15/API 35, 1080×2400, 현재 density override 420, font scale 1.15. 이전 측정은 density를 기록하지 않았으므로 현재 값으로 소급하지 않는다.

## 변경한 구조

- 공개 [ChatRoute](https://github.com/ams-3-idiots/untangle-android/blob/dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa/feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/ChatRoute.kt)는 `presentation/` 바깥의 피처 루트에 있다. app이 호출하며 Navigator·ViewModel·권한·계측·스낵바와 이동 효과를 배선한다.
- 내부 [ChatBottomSheet](https://github.com/ams-3-idiots/untangle-android/blob/dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa/feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/component/ChatBottomSheet.kt)는 `presentation/component/`에서 시트 애니메이션·스크림·Back·키보드·포커스·인셋과 콘텐츠 슬롯을 맡는다. Navigator·NavKey·ViewModel을 모른다. 손잡이는 같은 폴더의 internal ChatHandle이다.
- 채팅은 기존 Activity의 오버레이다. Route라는 이름이 NavDisplay 백스택 등록을 뜻하지 않는다. 초기화 상태·ViewModel·진입/종료 effect는 기존과 같이 sheetContent의 컴포지션 안에서 실행한다.
- Baseline/Startup Profile을 실기기에서 다시 생성했다. 26,992개 규칙이며 새 Route/컴포넌트 심볼이 들어 있고 삭제한 ChatOverlayKt/ChatSheetKt는 없다. 두 파일은 전체 여정을 startup에도 포함하는 기존 생성 정책대로 같다.

```mermaid
flowchart TD
  A[app] --> B[공개 ChatRoute: 피처 루트]
  B --> C[ViewModel · 권한 · 계측 · 이동 배선]
  B --> D[내부 ChatBottomSheet: presentation/component]
  D --> E[시트 움직임 · 키보드 · 포커스 · 인셋]
```

## Splash를 고치는 위치

[SplashScreen](https://github.com/ams-3-idiots/untangle-android/blob/dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa/feature/splash/impl/src/main/kotlin/com/untangle/feature/splash/presentation/SplashScreen.kt)은 받은 영역의 가운데에 로고를 그리며 자체 WindowInsets 적용이 없다. 원인은 홈의 하단 메뉴가 나타날 때 부모 Scaffold 여백이 바뀌고, 화면 교체 중인 Splash의 영역까지 함께 줄어드는 것이었다.

```mermaid
flowchart TD
  A[홈 하단 메뉴 등장] --> B[부모 Scaffold의 아래 여백 증가]
  B --> C[전환 중인 Splash에 주던 공간도 축소]
  C --> D[가운데 기준이 바뀌어 로고 이동]
  E[수정: 화면마다 여백 적용] --> F[Splash는 전체 공간 유지]
  E --> G[홈은 하단 메뉴 공간 확보]
```

예를 들어 높이 1,000의 중앙은 500이지만 아래에서 100을 떼면 남은 영역의 중앙은 450이 된다. Splash가 스스로 움직이지 않아도 로고가 위로 이동한다. 숫자는 설명용 예시다.

따라서 [AppNavDisplay](https://github.com/ams-3-idiots/untangle-android/blob/dd8d59f07d74781ca9dc6c758d6f3e1e879f0efa/app/src/main/java/com/untangle/app/ui/AppNavDisplay.kt)가 화면별로 여백을 적용하고 Splash는 제외한다. Splash가 출발·도착인 교체는 전환 애니메이션 없이 그린다. 이번 리팩터링은 이 코드를 더 바꾸지 않았다. StackEntriesTest의 Splash 항목은 부모 아래 여백이 0→40dp로 바뀌어도 높이 320dp를 유지하며, 홈 항목은 여백을 반영한다. 실제 Splash 위젯 자체 대신 테스트 콘텐츠로 부모 배치 계약을 검증한다. 이전의 Splash 전후 영상은 [기존 결과](https://github.com/ams-3-idiots/untangle-android/blob/fc9f50c67dc20645500aed0cffeff696be214bdc/previous-results.md)에 있다.

## 첫 채팅 진입 측정

최종 devRelease APK를 회차마다 재설치하고 ART 실행 프로필·컴파일 상태만 초기화한 뒤, 해당 APK의 내장 프로필 설치 성공(result=1)을 확인하고 speed-profile 컴파일했다. 앱 프로세스 재시작 → 홈 3초 대기 → 첫 채팅 진입 구간 1.2초를 Perfetto로 분석했다. 사용자 대화·할 일·계정 데이터는 지우거나 수정하지 않았다. 메시지를 보내거나 마이크 권한을 요청하지 않았다.

| 회차 | 메인 스레드 최장 Choreographer 프레임 | 구간 프레임 수 | 16.67ms 초과 메인 프레임 |
|---|---:|---:|---:|
| 1 | 32.79ms | 70 | 1 |
| 2 | 14.28ms | 70 | 0 |
| 3 | 25.76ms | 67 | 1 |
| 중앙값 | 25.76ms | — | — |

모든 회차 thermal status 0. 이 값은 전체 로딩 시간·평균 FPS·플랫폼의 jank 비율이 아니다. [원본·회차별 CSV](evidence)와 [요약 JSON](chat-route-frame-summaries.json)을 보관했다.

이전 49.61→23.48ms는 별도 Window 제거와 프로필 적용 전후의 기존 비교 결과다. 이번 25.76ms는 구조 정리 후 확인값이며, 이전 23.48ms와 동시에 교차 비교한 실험이 아니다. 이번 이름·구조 정리의 추가 성능 개선 또는 동일 성능을 입증한 것으로 해석하지 않는다. 여전히 긴 프레임이 일부 남는다.

## 동작 검증과 제한

- `:app:assembleDevDebug`, `:app:assembleDevRelease`, `:app:assembleProdRelease`, `:app:lintDevDebug` 성공. R8 포함. [최종 빌드 로그](logs/chat-route-final-build.log).
- 채팅 유닛 테스트 160/160, 앱 55/56. 기존 ShapeTokenHygieneTest 1개는 수정하지 않은 UntangleInputBar/ChatBottomBar의 숫자 기반 모서리로 동일하게 실패했다. StackEntriesTest 2개는 통과. [로그](logs/chat-route-initial-check.log).
- 최종 devRelease의 ChatSheetInteractionTest는 첫 실행에서 다시 연 시트의 X 닫기가 실패했고, 같은 APK의 재실행은 통과했다. IME 우선 Back/두 번째 Back은 두 실행 모두 통과했다. [첫 실패](logs/chat-route-ime-back-test.log), [재실행 통과](logs/chat-route-ime-back-retry.log). 첫 실패 원인은 확정하지 못했고 애니메이션/테스트 타이밍 문제라고 단정하지 않는다. 제품 코드나 대기를 추측으로 바꾸지 않았다.
- 별도로 매회 시트가 열렸음을 확인한 뒤 X로 닫는 기기 입력 3회는 모두 통과했다. [결과](chat-route-close-check.json), [재현 스크립트](scripts/chat_route_close_check.py).
- 전사 스크롤, 드래그 닫기, 배경 터치, IME 상태 드래그 닫기, 빠른 진입/Back 3회, 배경 접근성 차단, 종료 후 탭 이동 및 adjustPan 복원을 확인했다. [검사 JSON](ui/checks.json), [로그](logs/chat-route-ui-check.log). TalkBack 음성 탐색과 API 28/29는 실측하지 않았다.
- 마지막에 설치된 APK를 기기에서 다시 읽어 SHA-256이 측정한 최종 APK와 일치함을 확인했다. [기록](chat-route-installed-sha.json). APK는 공유 자료에 포함하지 않았다.
- 독립 최종 리뷰에서 수명 회귀 지적은 없었다. 옛 진입점 이름이 남은 core/navigation 문서 참조 1개를 고쳤다. 하네스 동조·diff 검사 통과. 추가·이동 주석 16줄은 계측 복제 계약·Activity/음성 수명·IME/Back 제약·스낵바 표시 근거로 감사했다.
