# :core:stt — OS 음성 인식기

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.

## 역할
- 플랫폼 `SpeechRecognizer`를 감싼 `SpeechRecognizer` 인터페이스와 구현(`UntangleSpeechRecognizer`)을 둔다. 쓰는 피처는 인터페이스만 주입받는다 — ViewModel 유닛 테스트가 대역으로 바꾸는 seam이다.
- **엔진·인식 언어는 이 모듈이 정한다** — API 레벨과 온디바이스 엔진 유무에 상관없이 기본 엔진(`createSpeechRecognizer`)만 쓰고, 언어는 앱 표시 언어(`configuration.locales[0]` — 플랫폼이 APK 지원 언어 중 고른 것을 0번에 둔다)를 따르고 지원 언어가 아니면 `en-US`다(`SpeechLocaleTest`가 잠근다). 다른 화면이 써도 동작이 같아야 하므로 쓰는 쪽에 고를 자리를 두지 않는다.
- **듣기 길이:** `stop()`까지 듣는다. 기본 엔진은 말이 멈추면 세션을 끝내고 길이·세그먼트 extra를 무시하므로(S21 실측, 문서도 "may have no effect") 세션이 끝날 때마다 다시 열고 조각을 공백으로 이어 붙인다. 무음 오류는 `stop()` 전이면 실패가 아니다. 최대 길이는 쓰는 쪽이 `stop()`으로 정한다. 중간에 실패해도 모은 조각이 있으면 결과로 낸다. 다시 여는 틈에 시작한 말은 앞이 빠질 수 있다.
- 결과는 최종 결과 하나다. 듣는 동안 소리 크기는 `listen(onLevel)`으로 0~1 값을, 조각이 더해질 때마다 지금까지 이어 붙인 글을 `onText`로 낸다(조각 안의 partial 결과는 내지 않는다). 플랫폼 오류는 `VoiceFailure` 네 값으로만 나간다(`voiceFailureOf`, `VoiceFailureTest`가 잠근다) — 쓰는 피처의 안내와 계측이 같은 분류를 쓴다.
- `RECORD_AUDIO`와 `android.speech.RecognitionService` `<queries>`를 이 모듈 매니페스트에 선언해 쓰는 모듈이 함께 들여온다. `<queries>`가 없으면 Android 11부터 서비스가 있어도 `isAvailable`이 false다.

## 여기 두지 않는 것
- 권한 요청·설정 열기·버튼·문구·계측(이벤트 이름과 실패 `reason` wire 값) → 쓰는 피처(`feature:chat:impl`).

## 의존성
- 내부 모듈 의존 **0**. 외부는 coroutines(`listen`이 suspend)와 Hilt(`SpeechModule`의 바인딩)다.
- 이 모듈을 의존하는 곳은 음성 입력을 쓰는 화면 피처 impl(`feature:chat:impl`)이다.
