---
name: verify-screen
description: "에뮬레이터에서 구현 화면을 캡처해 디자인 레퍼런스와 시각 비교하는 절차 — UI를 구현/수정했다면 반드시 이 절차로 실화면을 확인하고 보고하라. '화면 검증', '디자인과 비교', '스크린샷 찍어 확인', '실제로 어떻게 보여', UI 구현 완료 직후 + 후속(다시 찍어/수정 후 재검증) 시 사용. 경계: 컴파일 확인은 gradle-build-check, 모듈 계약 QA는 module-integration-qa — 이 스킬은 픽셀/레이아웃의 시각 정합만 다룬다. 주의: 현 UI는 claude.ai/design 목업 기반 예시 구현[TEA-246]이므로 비교 대상은 목업 스크린샷/디자인 파일(사용자 제공)이다."
---

# Verify Screen — 에뮬레이터 시각 검증

구현 화면 vs 디자인 레퍼런스를 **둘 다 이미지로 Read해서** 비교한다. "빌드 됐으니 맞겠지"는 검증이 아니다.

## 0. 비교 대상 확보 (선행)

현 Today·Chat UI는 claude.ai/design 목업의 예시 구현[TEA-246] — 저장소 안에 목업 이미지는 없다(`docs/`엔 아키텍처 문서뿐). 디자인 레퍼런스(목업 스크린샷/디자인 파일)가 대화에 없으면 **먼저 사용자에게 요청**하라. 레퍼런스 없이는 절대 기준이 없으므로 "구현 화면 캡처 + 자체 점검"까지만 하고 그렇게 보고한다.

## 1. SDK 경로 확정

```bash
SDK=$(grep '^sdk.dir' local.properties | cut -d= -f2)   # 정본: local.properties
SDK=${SDK:-$HOME/Library/Android/sdk}                    # 없으면 macOS 표준 경로 (이 머신에서 실존 확인됨)
ADB="$SDK/platform-tools/adb"; EMU="$SDK/emulator/emulator"
```

## 2. 에뮬레이터 부팅/재사용

```bash
"$ADB" devices                 # 이미 부팅된 기기가 있으면 그대로 재사용 (재부팅 금지)
"$EMU" -list-avds              # 없을 때만: AVD 목록 확인
"$EMU" -avd <이름> -no-snapshot-save   # run_in_background로 실행
"$ADB" wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
```

## 3. 설치 → 실행

```bash
./gradlew :app:installDevDebug
"$ADB" shell am start -n untangle.ai.kr.dev/com.untangle.app.MainActivity
```

- applicationId = `untangle.ai.kr`(#143) + dev flavor의 `applicationIdSuffix ".dev"` → **개발 빌드는 `untangle.ai.kr.dev`**(스토어 빌드만 접미사가 없다), 런처 액티비티 FQCN = `com.untangle.app.MainActivity`(소스 패키지는 `com.untangle.*` 유지 — namespace만 전환). **둘의 접두가 다르므로 `pkg/.Activity` 축약형은 동작하지 않는다** — 위처럼 FQCN을 전부 적는다.
- **딥링크 없음** — 화면 이동은 UI 조작(`adb shell input tap x y`)뿐이다.
- 첫 설치 시 Today 리스트는 **빈 상태**다(#123에서 데모 seed 제거 — 빈 상태 UI가 렌더된다). 화면에 데이터가 필요하면 앱에서 직접 할 일을 추가하거나 chat으로 담는다. 초기 상태로 되돌리려면 `"$ADB" shell pm clear untangle.ai.kr.dev` 후 재실행.

## 4. 화면 진입 방법 (실제 앱 구조 기준)

- **Today(Todo)** = 시작 화면. `NavigationState`의 start key가 `TodoRoute` — 실행하면 바로 이 화면이다. 백스택 목적지는 이것 하나뿐.
- **Chat** = 화면이 아니라 **ModalBottomSheet 오버레이**(`chatOverlay: ChatRoute?`). 진입 경로 2가지:
  1. Today 우하단 **FAB 탭** → 빈 컨텍스트 Chat (`OpenChatFab` 인텐트)
  2. todo 행 **long-press** → 옵션 시트 → **"할 일 쪼개기"** 탭 → 해당 todo 컨텍스트 Chat (`SheetSplit`)
- long-press는 `input swipe x y x y 800`(같은 좌표로 800ms)로 시뮬레이션. 시트/오버레이 닫기는 `input keyevent 4`(back) 또는 시트 밖 탭.
- 좌표 찾기: **먼저 스크린샷을 찍어 Read로 보고 좌표를 추정**하라. Compose 트리는 testTag/`testTagsAsResourceId`가 없어(이 프로젝트엔 미사용) `uiautomator dump`에 제대로 안 잡힌다.

## 5. 스크린샷 캡처 → 비교

```bash
"$ADB" exec-out screencap -p > <스크래치패드>/screen_today.png
```

캡처는 항상 세션 스크래치패드 디렉토리에 저장(프로젝트 트리 오염 금지). 구현 캡처와 디자인 레퍼런스를 **둘 다 Read**한 뒤 다음 순서로 비교한다:

1. **구조** — 컴포넌트 유무/배치(헤더, priority 섹션, 카드, FAB, 시트 구성)
2. **색/타이포** — warm-paper 배경, Nunito, priority pill 색, 강조색
3. **간격/정렬** — 패딩, 카드 radius(pill/16dp), 리스트 간격
4. **상태** — 체크 완료 스타일, 시트 열림, Chat 말풍선/입력바

## 6. 보고 형식

차이점을 표로 보고한다(없으면 "디자인과 일치" 한 줄):

| 위치 | 디자인 | 구현 | 원인 추정 | 수정안 |
|---|---|---|---|---|
| Today 헤더 | ... | ... | 예: 테마 토큰 미적용 | 예: `UntangleTheme.colors.x`로 교체 |

## 7. Fix 루프 (최대 2회)

수정 → `./gradlew :app:installDevDebug` → 앱 재실행 → 재캡처 → 재비교. **2회 반복 후에도 남는 차이는 스스로 계속 돌지 말고** 표와 스크린샷을 첨부해 사용자 판단으로 넘긴다(목업이 "예시"라 의도적 차이일 수 있음 — 디자인 확정 스펙이 아니다).

## 주의

- 에뮬레이터 밀도/해상도에 따라 목업과 비율이 다를 수 있다 — 절대 픽셀이 아니라 비례·위계로 비교.
- 코드 수정이 있었다면 캡처 전 반드시 gradle-build-check 관문 통과.
