---
name: verify-screen
description: "에뮬레이터에서 구현 화면을 캡처해 디자인 레퍼런스와 시각 비교하는 절차 — UI를 구현/수정했다면 반드시 이 절차로 실화면을 확인하고 보고하라. '화면 검증', '디자인과 비교', '스크린샷 찍어 확인', '실제로 어떻게 보여', UI 구현 완료 직후 + 후속(다시 찍어/수정 후 재검증) 시 사용. 경계: 컴파일 확인은 gradle-build-check, 모듈 계약 QA는 module-dependency-contract 기준 리뷰 — 이 스킬은 픽셀/레이아웃의 시각 정합만 다룬다. 주의: 현 UI는 claude.ai/design 목업 기반 예시 구현[TEA-246]이므로 비교 대상은 목업 스크린샷/디자인 파일(사용자 제공)이다."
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

<!-- learn-eval 2026-10-01 -->
bare `adb`는 에이전트 셸의 PATH에 없다. 실기기 연결을 백그라운드로 기다릴 때도 `until "$ADB" devices | grep -qw 'device$'; do sleep 5; done`처럼 `$ADB`를 쓴다 — bare `adb`면 `command not found`가 grep에 걸리지 않아 루프가 오류 없이 영원히 돈다(#498).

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
- **외부 진입은 위젯·알림이 만드는 `untangle://plan` 링크뿐이다**(옛 `untangle-widget://`·`untangle-reminder://`도 받지만 만들지 않는다): 그 밖의 화면 이동은 UI 조작(`adb shell input tap x y`)으로 한다. 스킴 진입은 아래 "위젯 진입·구성 변경을 재현할 때"를 본다.
- 첫 설치 시 Today 리스트는 **빈 상태**다(#123에서 데모 seed 제거 — 빈 상태 UI가 렌더된다). 화면에 데이터가 필요하면 앱에서 직접 할 일을 추가하거나 chat으로 담는다. 초기 상태로 되돌리려면 `"$ADB" shell pm clear untangle.ai.kr.dev` 후 재실행.

## 4. 화면 진입 방법 (실제 앱 구조 기준)

- **Today(Todo)** = 시작 화면. `NavigationState`의 start key가 `TodoRoute` — 실행하면 바로 이 화면이다. 하단 바(할 일 · 계획 · 채팅)가 이 화면과 계획 탭(`PlanRoute`)에서 보인다.
- **Chat** = 화면이 아니라 **ModalBottomSheet 오버레이**(`chatOverlay: ChatRoute?`). 진입 경로 2가지:
  1. 하단 바의 **채팅 항목 탭** → 빈 컨텍스트 Chat (`ChatRoute(source = "fab")`)
  2. todo 행 **long-press** → 옵션 시트 → **"할 일 쪼개기"** 탭 → 해당 todo 컨텍스트 Chat (`SheetSplit`)
- long-press는 `input swipe x y x y 800`(같은 좌표로 800ms)로 시뮬레이션. 시트/오버레이 닫기는 `input keyevent 4`(back) 또는 시트 밖 탭.
- 좌표 찾기: **먼저 스크린샷을 찍어 Read로 보고 좌표를 추정**하라. Compose 트리는 testTag/`testTagsAsResourceId`가 없어(이 프로젝트엔 미사용) `uiautomator dump`에 resource-id가 없다. 텍스트·버튼·스크롤 컨테이너의 `bounds`는 잡히므로 배치 디버깅에는 쓴다("고쳤는데 화면이 그대로일 때").

## 5. 스크린샷 캡처 → 비교

```bash
"$ADB" exec-out screencap -p > <스크래치패드>/screen_today.png
```

캡처는 항상 세션 스크래치패드 디렉토리에 저장(프로젝트 트리 오염 금지). 구현 캡처와 디자인 레퍼런스를 **둘 다 Read**한 뒤 다음 순서로 비교한다:

1. **구조** — 컴포넌트 유무/배치(헤더, priority 섹션, 카드, 하단 바, 시트 구성)
2. **색/타이포** — warm-paper 배경, Nunito, priority pill 색, 강조색
3. **간격/정렬** — 패딩, 카드 radius(pill/16dp), 리스트 간격
4. **상태** — 체크 완료 스타일, 시트 열림, Chat 말풍선/입력바

2·3은 전체 화면 한 장으로 판정하지 않는다 — 글자 크기·1~2dp 간격·아이콘 정렬 차이가 묻힌다. 전체 캡처에서 영역 좌표를 잡고, 구현 캡처와 레퍼런스를 같은 영역으로 잘라 둘 다 Read한다. `sips`는 macOS 기본 도구이고 `--cropOffset`은 **y가 먼저**다.

```bash
sips -c <높이> <너비> --cropOffset <y> <x> <스크래치패드>/screen_today.png --out <스크래치패드>/screen_today_header.png
```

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

<!-- learn-eval 2026-09-28 -->
## 날짜를 옮겨 재현할 때

날짜 조건이 있는 기능(피드백 요청 시트 등)은 `adb root` → `adb shell settings put global auto_time 0` → `adb shell date MMDDhhmmYYYY` 순서로 옮긴다. `auto_time`을 끄지 않으면 시계가 곧 실시간으로 돌아가 "그날 첫 생성" 같은 판정이 조용히 어긋난다("시트 미노출" 오보고 원인). 날짜를 옮기면 액세스·refresh 토큰이 만료돼 첫 서버 호출이 401 → `core:auth` 강제 로그아웃 → 온보딩부터 다시 시작된다. 그래서 옮긴 에뮬에서는 로컬 판정만 확인하고, 서버 왕복이 필요한 장면(전송 성공·감사 시트)은 실기기에서 본다. 끝나면 `auto_time 1`과 실시간으로 복구한다. 앱 상태는 `adb exec-out run-as untangle.ai.kr.dev cat databases/untangle-database{,-wal}`와 `files/datastore/untangle_user.preferences_pb`(strings로 읽힌다)로 확인한다.

<!-- learn-eval 2026-09-28 -->
## 글자 크기를 비교할 때

플랫폼 간 텍스트 크기·스크린샷을 대조하기 전에 `adb shell settings get system font_scale`과 `adb shell wm density`를 먼저 본다. 테스트 폰(Galaxy S21)은 `font_scale=1.15`이고, Android 타이포 토큰은 sp라 이 배율을 받지만 iOS는 Dynamic Type을 쓰지 않는 고정 pt라 영향이 없다(토큰 값과 Pretendard 버전은 두 플랫폼이 같다). 에뮬은 override density(490, 물리 440) 때문에 글자가 커 보인 적이 있다. 남는 코드 차이는 줄 높이 적용 방식이다 — Android는 한 줄도 lineHeight 박스, iOS는 `.lineSpacing`이라 한 줄은 자연 행높이다. 배율을 존중할지 iOS에 Dynamic Type을 도입할지는 사용자 결정이다.

<!-- learn-eval 2026-10-06 -->
## 위젯 진입·구성 변경을 재현할 때

- 위젯 탭 진입은 위젯을 홈 화면에 두지 않고 `"$ADB" shell 'am start -a android.intent.action.VIEW -d "untangle://plan?source=widget&remaining=1" -n untangle.ai.kr.dev/com.untangle.app.MainActivity'`로 재현한다(원격 명령 전체를 작은따옴표로 감싸야 기기 셸이 `&`에서 끊지 않는다). 경로와 파라미터의 정본은 `feature/plan/src/main/kotlin/com/untangle/feature/plan/entry/PlanEntryLinks.kt`다. 앱이 떠 있으면 웜 경로(`onNewIntent`)를 탄다. 위젯의 세 진입은 계획 탭으로 간다(#641): 홈 진입은 백스택을 루트로 비운 뒤 계획 탭을 다시 열고 그 탭의 열린 시트를 저장 없이 닫는다.
- Activity 재생성은 회전 대신 `"$ADB" shell cmd uimode night yes`를 실행해 확인하고 `night no`로 되돌린다. 매니페스트에 `configChanges`가 없어 Activity가 다시 만들어지며, 자동 회전 설정의 영향을 받지 않는다.
- 이 둘로 `isChangingConfigurations` 분기를 가른다: uimode 토글은 구성 변경이고(초안이 남아야 한다), 위젯 홈 진입은 계획 탭 시트를 닫는다(초안이 정리돼야 한다).
- 저장 결과는 화면이 아니라 DB로 판정한다. WAL을 빼고 받으면 막 쓴 행이 보이지 않는다.
  ```bash
  for f in untangle-database untangle-database-wal untangle-database-shm; do "$ADB" exec-out run-as untangle.ai.kr.dev cat databases/$f > <스크래치패드>/$f; done
  sqlite3 <스크래치패드>/untangle-database 'select title, planned_for from tasks order by created_at desc limit 3'
  ```

<!-- learn-eval 2026-10-06 -->
## 이미 있던 화면의 전후를 비교할 때

공용 컴포넌트를 옮기거나 고쳐서 "화면은 그대로"를 보여야 하면, base 커밋의 APK로 '전'을 찍고 픽셀로 비교한다.

```bash
git worktree add --detach /Users/beom/wt/base-<이슈> <base 커밋>   # ASCII 경로
cp local.properties /Users/beom/wt/base-<이슈>/                    # BASE_URL·TEST_KEY가 워크트리마다 없다
(cd /Users/beom/wt/base-<이슈> && ./gradlew :app:assembleDevDebug)
"$ADB" install -r /Users/beom/wt/base-<이슈>/app/build/outputs/apk/dev/debug/app-dev-debug.apk
# 같은 조작으로 before-*.png를 찍고, 작업 브랜치 APK를 다시 install -r 한 뒤 after-*.png를 찍는다
python3 - <<'PY'
from PIL import Image, ImageChops
for n in ["home", "sheet"]:
    a, b = (Image.open(f"{p}-{n}.png").convert("RGB") for p in ("before", "after"))
    a, b = (i.crop((0, 100, i.width, i.height)) for i in (a, b))  # 상태 바(시계·배터리) 제외
    print(n, ImageChops.difference(a, b).getbbox())                # None이면 같다
PY
```

- `install -r`은 데이터를 지키므로 전후 캡처가 같은 데이터로 찍힌다. 두 커밋의 Room 버전이 다르면 낮은 쪽을 설치할 때 마이그레이션 오류로 죽는다. 그때는 `pm clear` 뒤에 같은 데이터를 다시 만든다.
- bbox가 남으면 그 영역을 잘라 Read한다. 입력 칸 커서 깜박임은 커서 크기의 bbox로 나타난다.
- 다 쓴 base 워크트리는 `git worktree remove`로 지운다.

<!-- learn-eval 2026-10-06 -->
## 실기기를 여러 세션이 함께 쓸 때

같은 기기에 다른 세션이 자기 브랜치 APK를 설치하면 확인 도중 앱이 조용히 바뀐다(#537: 날짜 칩이 눌리지 않아 원인을 찾아보니 #525의 APK였고, 두 번째 덮어쓰기는 데이터도 비웠다). 확인을 시작할 때와 캡처 묶음마다 설치 시각을 보고, 내가 설치한 시각과 다르면 다른 세션의 APK다.

```bash
"$ADB" -s <시리얼> shell dumpsys package untangle.ai.kr.dev | grep lastUpdateTime
"$ADB" -s <시리얼> shell pm path untangle.ai.kr.dev        # 확정이 필요하면 이 경로의 md5를
"$ADB" -s <시리얼> shell md5sum <위 경로>                    # 로컬 APK의 md5 -q 결과와 대조한다
```

- 다시 설치하기 전에 사용자에게 알리고, 그 세션의 설치를 멈춰 달라고 요청한다.
- `input tap`을 묶어 보낼 때, 레이아웃을 바꿀 수 있는 조작(칩 글자가 길어지는 확정, 시트 열림·닫힘, 키보드 오르내림) 뒤의 좌표는 이전 캡처로 잡지 않는다. 그 조작에서 묶음을 끊고 새 캡처로 좌표를 다시 잡는다(#537: 칩이 두 줄로 넘어간 뒤 묶어 보낸 탭이 메모 칩과 시트 밖을 눌러 입력 시트가 닫혔다).

<!-- learn-eval 2026-10-06 -->
## 알림을 확인하고 캡처할 때

- 알림을 기다릴 때는 백그라운드 Bash에서 until 루프를 돌린다. 알림 문구는 캡처하지 않아도 `dumpsys`로 읽을 수 있다.
  ```bash
  until "$ADB" -s <시리얼> shell 'dumpsys notification --noredact 2>/dev/null' | grep -A30 "pkg=untangle.ai.kr.dev" | grep -q "<기대 문구>"; do sleep 10; done
  "$ADB" -s <시리얼> shell 'dumpsys notification --noredact 2>/dev/null' | grep -A30 "pkg=untangle.ai.kr.dev" | grep -E "android.title|android.text"
  ```
- 알림이 오지 않으면 먼저 예약을 확인한다. 그 시각의 `TaskAlarmReceiver` 알람이 없다면 할 일이 아직 만들어지지 않았거나 알림이 거절된 것이다. 정확 알람 권한이 없어 `window=+1h`가 붙으므로, 몇 분 늦게 오는 것은 결함이 아니다(`feature/notification/CLAUDE.md`).
  ```bash
  "$ADB" -s <시리얼> shell dumpsys alarm | grep -A3 'untangle.ai.kr.dev/com.untangle.feature.notification.TaskAlarmReceiver' | grep origWhen
  ```
- 캡처는 `cmd statusbar expand-notifications`로 알림창을 연 뒤 찍고, 다 찍으면 `cmd statusbar collapse`로 닫는다. 알림창에는 다른 앱의 알림과 계정 이메일도 보이므로, PR에는 `sips`로 우리 알림 카드만 잘라 올린다.
- '전' APK는 base 워크트리를 새로 빌드하지 않아도 된다. 바뀐 경로를 건드리지 않고 막 머지된 다른 issue 워크트리의 APK(`/Users/beom/wt/*/app/build/outputs/apk/dev/debug/`)가 있으면 그것을 `install -r -d`로 설치한다. 설치하기 전에 Room 버전이 같은지 확인한다.

<!-- learn-eval 2026-10-07 -->
## 고쳤는데 화면이 그대로일 때

배치를 고쳤는데 실기기 화면이 전과 같으면, 코드를 더 고치기 전에 원인을 둘로 가른다. 하나는 설치된 APK에 수정이 없는 경우이고, 다른 하나는 수정은 들어갔지만 다른 노드가 크기를 틀리게 잡는 경우다.

```bash
# 1) 수정이 설치본까지 갔는가: 컴파일된 클래스 → APK 시각 → 기기 설치 시각
javap -c -p <모듈>/build/intermediates/runtime_library_classes_dir/devDebug/bundleLibRuntimeToDirDevDebug/<패키지 경로>/<파일>Kt.class | grep -c '<새로 부른 API>'
ls -l app/build/outputs/apk/dev/debug/app-dev-debug.apk
"$ADB" shell dumpsys package untangle.ai.kr.dev | grep lastUpdateTime
# 2) 어느 노드의 크기가 틀렸는가: Compose 노드도 bounds가 잡힌다
"$ADB" shell uiautomator dump /sdcard/ui.xml >/dev/null
"$ADB" shell cat /sdcard/ui.xml | tr '>' '\n' | grep -oE '(text="[^"]*"|scrollable="true")[^/]*bounds="[^"]*"'
```

실측(2026-10-07): 인트로 Pager의 좌우 여백을 Column padding에서 `contentPadding`으로 옮겼는데도 여전히 잘렸다. dump를 보니 스크롤 노드가 `[63,…][1017,…]`이었다. `HorizontalPager`는 Column 안처럼 최소 폭이 0이면 장 폭으로 줄어들어 가운데 정렬된다(`PagerMeasure`의 `constrainWidth(currentMainAxisOffset)`). 그래서 `contentPadding`을 줄 때는 `Modifier.fillMaxWidth()`를 함께 준다.
