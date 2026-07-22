---
name: verify-screen
description: "iOS 시뮬레이터에서 구현 화면을 캡처해 디자인 레퍼런스와 시각 비교하는 절차 — UI를 구현/수정했다면 반드시 이 절차로 실화면을 확인하고 보고하라. '화면 검증', '디자인과 비교', '스크린샷 찍어 확인', '실제로 어떻게 보여', UI 구현 완료 직후 + 후속(다시 찍어/수정 후 재검증) 시 사용. 경계: 컴파일/빌드 확인은 build-check, 모듈 계약 QA는 module-integration-qa — 이 스킬은 픽셀/레이아웃의 시각 정합만 다룬다. 주의: 현 UI는 claude.ai/design 목업 기반 예시 단계이므로 비교 대상은 목업 스크린샷/디자인 파일(사용자 제공)이다. Android verify-screen의 iOS 대응."
---

# Verify Screen — 시뮬레이터 시각 검증 (iOS)

Android `verify-screen`의 iOS 대응. 구현 화면 vs 디자인 레퍼런스를 **둘 다 이미지로 Read해서** 비교한다. emulator/adb 대신 **iOS 시뮬레이터 + `xcrun simctl`**을 쓴다. "빌드 됐으니 맞겠지"는 검증이 아니다.

## 0. 비교 대상 확보 (선행)

"untangle" 디자인 시스템(따뜻한 종이 질감·sage 주색)은 claude.ai/design 목업 기반 **예시 단계**다 — 저장소 안에 목업 이미지는 없다(`docs/`엔 아키텍처 문서뿐). 디자인 레퍼런스(목업 스크린샷/Figma/디자인 파일)가 대화에 없으면 **먼저 사용자에게 요청**하라. 레퍼런스 없이는 절대 기준이 없으므로 "구현 화면 캡처 + 자체 점검"까지만 하고 그렇게 보고한다.

> 현 상태 유의: 피처(Todo/Chat) 화면 본문은 아직 **placeholder 골격**이고, 완성된 디자인 예시는 `core/DesignSystem`의 데모 뷰(`UntangleAppDemoToday`/`UntangleAppDemoChat`·`UntangleGalleryView`)에 산다. 앱 화면이 아직 비어 있으면 Xcode 캔버스의 `#Preview`(갤러리)로 디자인 시스템을 시각 확인하고, 앱 화면 검증은 피처 구현 이후 이 절차대로 진행한다.

## 1. 시뮬레이터 부팅/재사용

> **iPad 시뮬레이터는 쓰지 않는다(사용자 확정).** 검증은 **iPhone 기기로만** 한다 — 이 앱의 디자인 정본은
> iPhone 폭 기준이고, iPad 는 레이아웃·시트 프레젠테이션(`.sheet` 가 폼시트로 뜨는 등)이 달라 비교가 성립하지
> 않는다. 부팅된 기기를 재사용할 때도 **iPad 면 재사용하지 말고** iPhone 기기를 골라 부팅한다.

```bash
xcrun simctl list devices booted | grep iPhone    # 부팅된 iPhone 이 있으면 그대로 재사용 (재부팅 금지)
xcrun simctl list devices available | grep iPhone # 없을 때만: 사용 가능한 iPhone 확인 (iPad 제외)
xcrun simctl boot "<iPhone UDID>"                 # 부팅 — 반드시 iPhone
open -a Simulator --args -CurrentDeviceUDID <UDID> # 시뮬레이터 창을 그 기기로 표시
```

**기기가 둘 이상 부팅돼 있으면 `booted` 별칭을 쓰지 말고 UDID 를 명시한다** — `booted` 는 임의의 한 대를
고르므로 엉뚱한 기기(구 빌드가 깔린 기기·iPad)에 설치·실행돼 검증이 거짓이 된다.

## 2. 빌드 → 설치 → 실행

앱 번들(`.app`)을 시뮬레이터용으로 빌드해 설치·실행한다. 코드/매니페스트를 고쳤으면 **캡처 전 반드시 build-check 관문 통과**(매니페스트 변경 시 `tuist generate` 선행).

```bash
xcodebuild -workspace Untangle.xcworkspace -scheme App \
  -destination 'platform=iOS Simulator,name=<기기명>' \
  -derivedDataPath build build | tail -3
APP=$(/usr/bin/find build/Build/Products -maxdepth 3 -name 'App.app' | head -1)
xcrun simctl install booted "$APP"
xcrun simctl launch booted untangle.ai.kr
```

- bundleId = `untangle.ai.kr`(홈화면 표시명은 `Untangle`이지만 식별자는 그대로). 앱 종료는 `xcrun simctl terminate booted untangle.ai.kr`.
- **딥링크 없음** — 화면 이동은 시뮬레이터 창에서의 **수동 조작(탭/스와이프)**뿐이다. adb의 `input tap` 같은 CLI 좌표 주입이 iOS `simctl`엔 없다 — 오버레이/시트 진입은 창에서 직접 탭한 뒤 캡처한다(자동화가 꼭 필요하면 XCUITest, 이 스킬 범위 밖).
- 앱 데이터(GRDB 등)를 초기 상태로 되돌리려면 `xcrun simctl uninstall booted untangle.ai.kr` 후 재설치, 또는 `xcrun simctl erase booted`(기기 전체 초기화).

## 3. 화면 진입 방법 (실제 앱 구조 기준)

- **Today(Todo)** = 시작 화면. `AppFeature`의 루트가 `TodoFeature`(start = Todo) — 실행하면 바로 이 화면이다.
- **Chat** = 화면이 아니라 **`.sheet` 오버레이**(`@Presents var chat`). 진입은 Today의 FAB 탭 / todo 행 컨텍스트 액션(제품 스펙 확정 시) → App이 `.sheet(item:)`로 표시. 시뮬레이터 창에서 해당 컨트롤을 직접 탭해 시트를 띄운다. 닫기는 시트를 아래로 스와이프하거나 배경 탭.

## 4. 스크린샷 캡처 → 비교

```bash
xcrun simctl io booted screenshot <스크래치패드>/screen_today.png
```

캡처는 항상 세션 스크래치패드 디렉토리에 저장(프로젝트 트리 오염 금지). 구현 캡처와 디자인 레퍼런스를 **둘 다 Read**한 뒤 다음 순서로 비교한다:

1. **구조** — 컴포넌트 유무/배치(헤더, priority 섹션, 카드, FAB, 시트 구성)
2. **색/타이포** — warm-paper 배경, 지정 폰트, priority pill 색, sage 강조색(`UntangleColor`)
3. **간격/정렬** — 패딩, 카드 모서리(pill/16dp 대응), 리스트 간격(`UntangleMetrics`)
4. **상태** — 체크 완료 스타일, 시트 열림, Chat 말풍선/입력바

## 5. 보고 형식

차이점을 표로 보고한다(없으면 "디자인과 일치" 한 줄):

| 위치 | 디자인 | 구현 | 원인 추정 | 수정안 |
|---|---|---|---|---|
| Today 헤더 | ... | ... | 예: 토큰 미적용 | 예: `UntangleColor.x`/`UntangleFont.y`로 교체 |

## 6. Fix 루프 (최대 2회)

수정 → build-check(green) → `xcodebuild … build` 재빌드 → `xcrun simctl install booted "$APP"` → `xcrun simctl launch booted untangle.ai.kr` → 재캡처 → 재비교. **2회 반복 후에도 남는 차이는 스스로 계속 돌지 말고** 표와 스크린샷을 첨부해 사용자 판단으로 넘긴다(목업이 "예시"라 의도적 차이일 수 있음 — 디자인 확정 스펙이 아니다).

## 주의

- 시뮬레이터 기기(화면 크기/스케일)에 따라 목업과 비율이 다를 수 있다 — 절대 픽셀이 아니라 비례·위계로 비교.
- 코드 수정이 있었다면 캡처 전 반드시 **build-check** 관문 통과. 컴파일 확인은 build-check, 모듈 계약 QA는 **module-integration-qa** 소관 — 이 스킬은 픽셀/레이아웃의 시각 정합만 다룬다.
