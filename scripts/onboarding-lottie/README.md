# 온보딩 애니메이션 문구 번역

Login 소유의 인트로 3장에 영어·일본어·독일어·스페인어 벡터 문구를 생성합니다. 한국어 원본은 수정하지 않으며, 생성 전에 원본 바이트의 SHA-256을 확인합니다.

## 입력과 산출물

- `translations.json`은 한국어 문구 32개, 언어별 번역, 번역할 레이어 50개, 그대로 둘 숫자 레이어 30개를 갖습니다. 레이어 주소는 `page`·`asset`·`layer`이며, 원본 이름과 레이어 해시로 대상을 확인합니다.
- 원문은 원본 JSON의 윤곽선을 렌더링하여 확인했습니다. `Title`, `Meta`, `Body`처럼 일반적인 이름이 붙은 레이어도 날짜·할 일·알림 문구까지 확인했습니다.
- iOS 원본은 `feature/Login/Resources/login_intro_{1,2,3}.json`, Android 원본은 `feature/login/impl/src/main/res/raw/login_intro_{1,2,3}.lottie`입니다. 두 플랫폼 원본의 JSON 내용은 같습니다.
- 생성물에는 `_en`, `_ja`, `_de`, `_es` 접미사가 붙습니다. iOS는 압축하지 않은 간결한 JSON 12개, Android는 고정된 ZIP 메타데이터와 압축 설정을 쓰는 dotLottie 12개입니다.
- 글꼴은 iOS 저장소의 `core/DesignSystem/Resources/Fonts/Pretendard-{Regular,Medium,SemiBold,Bold}.otf`와 `PretendardJP-{Regular,Medium,SemiBold,Bold}.otf`를 공통 입력으로 씁니다. 두 플랫폼이 같은 윤곽선을 받도록 Android용을 생성할 때도 iOS 체크아웃이 필요합니다.
- 이 디렉터리의 생성기·번역표·자산 검사·README는 두 저장소에서 같은 내용으로 유지합니다. 각 앱의 빌드에는 Python이나 fonttools가 필요하지 않습니다.

## 생성과 검사

유지보수 환경은 Python 3과 `fonttools==4.51.0`을 사용합니다. 별도 가상 환경에 `python3 -m pip install fonttools==4.51.0`으로 설치할 수 있습니다. iOS 체크아웃의 생성기를 기준으로 실행합니다.

```sh
python3 scripts/onboarding-lottie/generate.py \
  --ios-root /path/to/untangle-ios \
  --android-root /path/to/untangle-android \
  --metrics /tmp/animation-fit.json

python3 scripts/onboarding-lottie/generate.py \
  --ios-root /path/to/untangle-ios \
  --android-root /path/to/untangle-android \
  --check

python3 scripts/onboarding-lottie/test_assets.py \
  --ios-root /path/to/untangle-ios \
  --android-root /path/to/untangle-android -v
```

`--check`는 파일을 쓰지 않고 재생성한 바이트와 현재 자산을 대조합니다. 검사에 필요한 `assert`가 실행되도록 Python의 `-O` 옵션은 사용하지 않습니다. iOS 자산만 생성하거나 검사할 때는 `--android-root`를 생략할 수 있습니다.

## 변환 규칙

각 문구는 글꼴의 닫힌 윤곽선을 Lottie 경로로 변환합니다. 정한 글자 크기, 사용 가능한 폭, 원문의 세로 영역을 함께 만족하도록 가로세로를 같은 비율로 줄입니다. 왼쪽 정렬이나 중앙 정렬을 유지하고, 완료 문구의 취소선은 번역문의 폭에 맞춥니다. 원본의 채움 색과 투명도, 레이어 변환·마스크·키프레임·배경·그림·재생 시간은 그대로 둡니다.

가로 폭은 글자가 있던 영역 주변의 여백과 이웃 요소를 확인해 정했습니다. 예를 들어 타이머의 완료된 하위 작업은 오른쪽 집중 기록 배지에 닿지 않도록 폭을 제한합니다. 생성기는 최종 글자 크기 8.9pt 이상과 원래 설정 크기의 75% 이상을 요구합니다. 조건을 벗어나면 문구를 줄여야 하며, 검사 문턱을 낮춰 통과시키지 않습니다. `--metrics` 결과에 문구별 최종 크기·폭·축소 비율을 기록합니다.

스페인어 집중 기록 배지는 원래 폭 54~55를 유지하면서 `10 min`·`12 min`을 씁니다. 집중 기록이라는 맥락이 타이머 화면과 완료된 하위 작업에서 드러나므로, 읽기 어려운 축소를 피하도록 정한 편집 판단입니다. 영어의 운동 할 일은 위젯과 알림에서 모두 `Work out`을 씁니다.

## 언어 선택

Android는 `values`와 언어별 `values-*`의 `animations.xml`에 둔 typed array에서 자산 ID를 읽습니다. 앱 문구와 같은 Android 리소스 선택을 따르므로 복수 선호 언어의 기본값 처리도 일치합니다. 한국어 배열은 원본을, 기본 배열은 영어를 가리킵니다. 언어 목록을 코드로 다시 해석하지 않습니다.

iOS는 `IntroPage.swift`에서 `Bundle.module.preferredLocalizations`로 언어를 고릅니다. 한국어는 원래 이름을 쓰고, 지역 코드가 붙은 지원 언어는 해당 접미사로 해석하며, 지원하지 않는 값과 빈 값은 영어로 해석합니다. 모듈 번들의 개발 언어는 영어여야 합니다.

## 검증 범위

자산 검사는 원본 바이트, 두 플랫폼의 생성 JSON 동등성, 텍스트 레이어의 누락·중복 분류, 경계·색·투명도, 숫자와 나머지 모든 도형·움직임의 보존을 확인합니다. 현재 원본은 윤곽선 목록이 5개 이상인 모든 레이어가 문자이며, 짧은 위젯 숫자 레이어 세 개는 별도로 포함합니다. 원본을 교체하면 이 분류가 계속 맞는지 전체 레이어와 렌더링을 다시 확인해야 합니다. 해시만 바꿔 검사를 통과시키지 않습니다.

음성·문자열 카탈로그·일반 문자열 검사 스크립트와는 독립적입니다. 자산 회귀 검사는 일부러 재생 시간·위치·배경·색·경계를 깨뜨린 경우에도 실패하는지 확인하며, 임시 디렉터리의 한국어 원본 바이트를 바꾸어 실제 로더가 거부하는지도 검사합니다.

Android 배열의 자산 포함·순서는 자산 검사에서, iOS의 언어 선택은 `IntroAnimationLocaleTests.swift`에서 확인합니다. 실제 앱의 자산 포함 여부, 플랫폼별 Lottie 렌더링, 설정에서 언어를 바꾼 결과는 각 앱 테스트와 화면 확인으로 검증해야 합니다. 웹 Lottie 미리보기는 앱 검증과 구분합니다.
