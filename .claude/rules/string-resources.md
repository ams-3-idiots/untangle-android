---
paths:
  - "**/*.kt"
  - "**/res/values*/strings.xml"
---

**문자열 리소스 규율:** 사용자에게 보이는 카피는 그 모듈 `res/values/strings.xml`에 두고 코드에 리터럴로 적지 않는다. 키는 `<모듈접두>_<표면>_<역할>`(접근성 라벨은 `_cd_`) — 접두는 `todo_`·`chat_`·`plan_`·`settings_`·`login_`·`splash_`·`notice_`·`notification_`·`timer_`·`widget_`·`ui_`·`ds_`·`app_`. **키를 추가하기 전 그 모듈 파일에 같은 값이 이미 있는지 확인하고, 있으면 재사용한다** — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡는다(Android lint는 이 결함을 잡지 못한다, 실측). 모듈을 넘나드는 동일 값은 **의도된 허용**이라 실패시키지 않고 그 테스트가 목록으로만 보고한다(모듈별 소유 = #227 결정). 값이 같아도 **뜻이 다르면 합치지 않는다**(예: 신고 고지는 chat만 대화 내용을 함께 보내므로 settings와 별개 키여야 한다). 리소스가 될 수 없는 것: 서버로 보내는 페이로드 문자열 · `@Serializable` 상태에 얼려지는 텍스트 · 로그·analytics 키. `@Composable` 밖에서 만드는 문구는 `core:common`의 `UiText`(`Res`/`Raw`)로 실어 보내고 `core:ui`의 `asString()`(컴포지션) 또는 `resolve(context)`(코루틴)로 해석한다. ⚠️ **유닛 테스트에서 `R.string.*`은 전부 `0`**이므로(스텁 `R.jar`) 리소스 id로 문구를 구분하는 단언은 vacuous하다 — 타입·인자로 단언하라(2026-08-06, #227·#229).

<!-- learn-eval 2026-10-06 -->
**병합 뒤 값 중복:** 병렬 PR이 같은 모듈 `strings.xml`에 키를 더하면 PR마다 따로는 통과해도 main을 병합한 뒤에 값 중복이 생긴다. main을 병합하면 `./gradlew :app:testDevDebugUnitTest --tests '*StringResourceHygieneTest'`를 먼저 돌리고, 걸린 쌍은 표면 조각을 뺀 키 하나(`plan_day_today`·`plan_memo`·`plan_cd_close`)로 합쳐 양쪽 사용처를 함께 바꾼다 — 한쪽 PR의 키를 다른 쪽 표면에서 쓰면 이름이 뜻과 어긋난다(#525·#526·#537).
