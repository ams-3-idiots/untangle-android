# 키보드를 연 채 채팅을 닫을 때의 움직임 수정

## 원인

닫기 버튼은 키보드 숨김과 시트 숨김을 함께 시작한다. 부모 Scaffold의 `safeDrawing`에는 IME 높이가 포함되므로, 키보드가 내려갈 때 부모의 가용 높이도 늘어난다. Material 3 BottomSheetScaffold의 Hidden 앵커는 `constraints.maxHeight`다. 따라서 시트가 내려가는 동안 도착점이 계속 바뀐다. ChatScreen의 Expanded 위치 보정만으로 Hidden 위치 변경을 막을 수 없다.

```mermaid
flowchart LR
 A[닫기 누름] --> B[키보드 내려감]
 B --> C[부모 높이가 커짐]
 C --> D[시트가 사라질 목적지도 이동]
 D --> E[진행 중인 이동을 다시 조정]
```

## 수정

Android 11/API 30 이상에서 Scaffold는 시스템 바와 컷아웃만 처리한다. 바깥 크기는 키보드에 반응하지 않는다. ChatScreen은 고정된 가용 높이의 90%를 사용하며, 내부 imePadding으로 대화 영역을 줄여 입력창을 키보드 위에 둔다. IME 높이를 Compose 상태에 다시 쓰는 매 프레임 보정은 이 경로에서 제거했다. 키보드와 시트는 동시에 내려가되 시트의 목적지는 고정된다. 대기 시간을 추가하지 않았다.

```mermaid
flowchart LR
 A[키보드 내려감] --> B[시트 내부 여백만 바뀜]
 C[시트 바깥 크기 고정] --> D[고정된 목적지로 닫힘]
```

Android 9·10/API 28·29는 기존 adjustResize·부모 safeDrawing·기준 높이 보정 조합을 유지한다. 해당 버전의 새 실기기 성능 검증은 하지 않았다.

## 재현과 회귀 검사

기존 ChatSheetInteractionTest를 보강했다. Back 한 번은 키보드만 닫고, 두 번째 Back은 시트를 닫는지 검사한다. 재진입 후 키보드를 열어 바깥 bounds 유지(API 30+)를 검사하고 X로 시트와 키보드를 닫는다. 다시 열었을 때 키보드가 자동으로 나타나지 않는지도 검사한다. 수정 전에는 bounds 단언이 실패했고, 수정 후 nonMinifiedRelease에서는 통과했다.

- 수정 전: [0,227][1080,2274] → IME 표시 시 [0,227][1080,1524]. 바깥 높이가 750px 감소.
- 수정 후: 키보드를 표시해도 바깥 bounds 유지. 실제 입력 영역은 키보드 위로 줄어든다.

## 측정 조건

Galaxy S21 SM-G991N, Android 15/API 35. 화면 1080×2400, font scale 1.15, density override 420. 기존 계정·대화·할 일 데이터를 보존했다. devRelease(R8 포함) APK의 내장 프로필을 설치하고 ART 학습/컴파일 상태만 초기화한 후 speed-profile로 컴파일했다. 각 회차는 프로세스 종료 → 앱 실행 → 홈 3초 대기 → 채팅 열기 → 입력창을 눌러 IME 표시 확인 → X 닫기 순서다. X 입력부터 1.5초 뒤까지 Perfetto를 수집했다. 전후 모두 화면 녹화를 함께 실행해 조건을 맞췄으므로 녹화 없는 일상 사용과 수치가 다를 수 있다.

메인 스레드 Choreographer#doFrame의 최장 실행 시간은 CPU 작업 지표이며 애니메이션 경로의 자연스러움·평균 FPS·화면 표시 지연과 같은 지표가 아니다. 16.67ms 초과 개수는 참고값이다. 이 기기는 120Hz 구간을 사용하므로 16.67ms 이내여도 매 프레임 원활함을 뜻하지 않는다. 원인 판정은 바깥 bounds 변화, Material 3 앵커 계산과 회귀 테스트의 전후 결과를 함께 근거로 삼는다.

전후 각 3회는 APK별 묶음 실행이며 무작위 교차 실험이 아니다. 수정 전 최종 선택 회차는 profiled-1/4/5다. profiled-2는 계측 준비 중 다음 실행과 겹쳐 시트 열림 단언에서 중단되어 제외했다. profiled-3도 중복 실행 영향을 피하기 위해 최종 비교에서 제외했다. 사전 탐색 2회는 최종 비교에 포함하지 않았다. 실패/제외 로그를 함께 보관한다.

## 실행 프로필 처리

최종 소스의 nonMinifiedRelease에서 BaselineProfileGenerator가 성공했다. AndroidX benchmark 1.5.0-alpha07의 프로필 추출은 ART current/reference 출력을 문자열 집합으로 합치므로 같은 함수가 SP·HSP 두 행으로 나타날 수 있다. ART 초기화 후 재수집에서도 이 현상을 확인했다. 원본 53,688행을 보존하고, 동일 descriptor의 관측된 H/S/P 플래그를 합집합으로 합쳐 26,965행으로 정규화했다. 함수·클래스 descriptor는 추가하거나 삭제하지 않았고 관측되지 않은 플래그를 만들지 않았다. 두 생성 파일은 동일하다. 정규화 스크립트와 입력·출력 개수 및 해시를 증거에 포함한다.

중복 행을 포함한 중간 빌드도 컴파일은 통과했으나 최종 측정에는 사용하지 않는다. 최종 검증은 정규화된 프로필을 포함한 동일 소스 입력으로 다시 수행한다. 프로필도 갱신했으므로 CPU 시간 비교는 인셋 수정과 프로필 갱신의 합산 결과이며 인셋 수정만의 CPU 개선율로 해석하지 않는다.

## 최종 실기기 결과

| 회차 | 수정 전 최장 메인 프레임 | 수정 후 최장 메인 프레임 | 16.67ms 초과 프레임 전 → 후 |
|---|---:|---:|---:|
| 1 | 9.57ms | 13.05ms | 0 → 0 |
| 2 | 17.80ms | 11.64ms | 1 → 0 |
| 3 | 17.80ms | 8.80ms | 1 → 0 |
| 중앙값 | **17.80ms** | **11.64ms** | |

모든 회차 thermal status 0이다. 회차별 최댓값의 중앙값은 약 35% 낮아졌으나, 1회차는 수정 후 값이 더 크고 표본은 각 3회뿐이다. 120Hz의 8.33ms 예산을 넘는 프레임도 남으므로 모든 버벅임이 사라졌다고 판정하지 않는다. 바깥 bounds 유지와 회귀 테스트 전후 결과로 이번 원인 경로가 제거됐음을 확인했고, CPU 지표는 보조 근거로 사용한다.

수정 후 3회 모두 normal/IME bounds는 `[0,227][1080,2274]`로 동일했다. 키보드 위 채팅 영역(x=0..1079,y=227..1523)의 수정 전후 PNG는 픽셀 99.9786%가 완전히 일치했다. 입력창·헤더·대화의 표시 위치를 유지하면서 바깥 측정 크기를 안정화한 것이다.

별도 드래그 1회는 IME 표시를 확인한 후 500ms 아래로 끌어 닫았다. 시트·IME가 모두 사라졌고 바깥 bounds는 동일했다. 최장 메인 프레임 16.05ms였으며 X 닫기와 길이가 다른 동작이라 위 표와 직접 비교하지 않는다.

최종 devRelease의 ChatSheetInteractionTest는 통과했다. 별도 기기 입력으로 대화 스크롤 유지·드래그 닫기·배경 터치 닫기·IME 표시 후 드래그 닫기와 IME 숨김·빠른 열기/Back 3회·배경 접근성 차단·창 조정 모드 pan → nothing → pan 복원·홈/탭 이동을 확인했다. 애니메이션 배율은 animator/transition/window 모두 1.0으로 확인했다.

## 검증 및 소스

- 최종 `:app:assembleDevDebug :app:assembleDevRelease :app:assembleProdRelease :app:lintDevDebug :feature:chat:impl:testDevDebugUnitTest` 성공. R8 포함.
- 채팅 유닛 테스트 160개 통과. 변경하지 않은 app ShapeTokenHygieneTest의 기존 실패는 이번에 재실행하거나 수정하지 않았다.
- 독립 Kotlin 리뷰의 API 28/29 높이 보정 지적을 반영했고 잔여 지적이 없다. API 28/29의 실제 기기 검증은 하지 않았다.
- 추가 주석 1줄 감사: API 28/29에서 부모가 IME 인셋을 소비한다는 보정 근거만 남겼다.
- 최종 APK SHA-256과 실기기 설치 APK SHA-256 일치. [빌드 입력·프로필 해시](build-inputs.json).

- [ChatBottomSheet.kt](https://github.com/ams-3-idiots/untangle-android/blob/b0b79d976f064abbff38c05d45a9d9c0344a8166/feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/component/ChatBottomSheet.kt)
- [ChatScreen.kt](https://github.com/ams-3-idiots/untangle-android/blob/b0b79d976f064abbff38c05d45a9d9c0344a8166/feature/chat/impl/src/main/kotlin/com/untangle/feature/chat/presentation/ChatScreen.kt)
- [ChatSheetInteractionTest.kt](https://github.com/ams-3-idiots/untangle-android/blob/b0b79d976f064abbff38c05d45a9d9c0344a8166/baselineprofile/src/main/kotlin/com/untangle/baselineprofile/ChatSheetInteractionTest.kt)

[회차별 CSV](frame-comparison.csv) · [원본 수집 자료](evidence) · [로그](logs) · [재실행 스크립트](scripts). 시각 비교 영상은 아래 자료에 포함하며 CPU 수치는 Perfetto에서 계산했다. 이전 채팅 첫 진입·Splash 측정과 지표를 합산하지 않는다.

[닫기 전후 영상(왼쪽 전·오른쪽 후, 4배 느리게)](dismiss-before-after-4x.mp4). 각 녹화의 첫 시트 이동 프레임을 기준으로 맞췄다. 입력 시점 정렬이 아니므로 반응 시간 비교에 쓰지 않는다. [드래그 닫기 원본](evidence/ime-dismiss-after-drag/dismiss.mp4).

[재측정 순서](measurement-method.md). 최종 애니메이션 배율 값은 측정 종료 시 확인한 값이다.
