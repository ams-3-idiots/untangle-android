# 지표 가설의 Android 수집 구현

[사용자 지표 설계](metric-hypotheses.md)의 P0·P1 중 현재 제품 표면에서 관측할 수 있는 행동을 수집한다. 지표 정의는 그 문서, 실제 이벤트 이름과 파라미터는 각 피처 Analytics 코드, 콘솔 등록 상태는 [ga4-dimensions.md](ga4-dimensions.md)가 정본이다.

## 수집 범위

| 질문 | 수집 경로 | 계약 |
|---|---|---|
| 어디서 챗을 열고 아무 행동 없이 닫는가 | 채팅 탭이 맨 위인 구간의 `ChatRoute` effect(`onShown`·`onHidden`) → `ChatViewModel`의 열림·닫힘 처리 | `chat_opened(source,onboarding=false)` · `chat_closed` |
| 빈 대화의 칩 셋(머릿속 할 일 정리·밀린 할 일 정리·쪼개기) 중 무엇을 고르는가 | ChatViewModel | `chat_chip_tapped(chip)` |
| AI 응답이 맞는가 | 챗 Repository/VM | `chat_turn_received(type,turn_index,onboarding)` |
| 어떤 AI 응답을 평가·신고했는가 | 응답 카드의 맥락 보존 | `chat_ai_thumbs_up` · `chat_report_submitted(session_id,turn_index,report_type)`에 해당 응답의 맥락 전달 |
| 저장 전 카드의 무엇을 고치는가 | 챗 카드 편집 | `chat_card_edited(card_type,field)` |
| 저장 후 계획을 어떻게 조정하는가 | 할 일 탭·계획 탭 수정 시트의 저장 성공 | `task_edited(task_id,fields,is_split,memo_length,elapsed_ms)` · `todo_edit_opened(task_id,is_split)` |
| 메모와 수동 하위 작업을 쓰는가 | 저장 성공으로 확정된 행 | `task_created`에 `parent_id` · `memo_length`; 수동 추가 하위 행도 실제 id로 생성 이벤트 발화 |
| 계획 탭의 입력 시트로 만드는가 | PlanViewModel 저장 성공 | `task_created(source=plan,is_today,has_start_time)` |
| 계획 탭에서 캘린더와 목록 중 어느 보기를 고르는가 | PlanViewModel 보기 저장 성공(보기 버튼을 누른 때만) | `plan_view_changed(to)` |
| 피드백·문의·정책 링크를 쓰는가 | 각 피처 VM | `feedback_sent(source,type,text_length)` · `settings_contact_tapped` · `login_link_tapped(which)` |
| 알림을 허용하고 설정하는가 | Todo 권한 결과 · 토글 저장 | `notification_permission_result(granted,source)` · `notification_toggle_changed(enabled)` |
| 시스템에서 권한을 바꿨는가 | 할 일 탭·알림 설정 복귀, 권한 결과 | 사용자 속성 `notif_permission=granted/denied/n_a` 갱신 |

텍스트 원문·제목·메모·대화·신고 본문·토큰은 이벤트에 싣지 않는다. 길이와 고정 분류 값만 보낸다. 사용자 신원은 기존 `user_id`/`app_user_id` 배선을 유지한다.

## 해석 규칙

- `chat_opened.source`는 `fab`(하단 바의 채팅 항목) · `empty_state`(할 일 탭 빈 상태의 버튼) · `detail_split` · `detail_split_more` · `todo_select`(할 일 탭 선택 모드의 채팅) · `plan_select`(계획 탭 선택 모드의 채팅) · `widget`(마이크 위젯) · `link`(출처를 확인하지 못한 `untangle://chat/voice` 링크)다. 구버전 저장 키에 경로가 없으면 `unknown`이다. 알림 탭은 계획 탭에서 그 할 일의 수정 시트를 여므로 시트를 연 직후 `reminder_opened`로 수집하고 `chat_opened(source=reminder)`를 만들어 내지 않는다.
- 회고와 보관함은 없다. 앱은 `chat_opened(source=revisit)`·`task_status_changed`의 `source=archive_restore`와 회고의 `to=archived`(`reset_date` 동반)·화면 이름 `archive`를 더 보내지 않는다(2026-10-05 이전 수집분에만 있다). `to=archived` 값은 매핑에 남지만 보내는 경로가 없다. 이관(DB 11→12)이 `archived` 상위 행을 `active`로 되돌리는 것은 계측하지 않는다.
- 챗을 열 때 불러온 과거 대화는 해당 열기의 저장 횟수에 합치지 않는다. 열기마다 발화 수·머문 시간은 세지 않는다 — 발화는 `chat_turn_sent`, 머문 시간은 GA4 화면 체류 시간이 맡는다. 구성 변경을 닫기로 세지 않는다. 프로세스 강제 종료는 정상 dispose/전송을 보장하지 않아 `chat_closed`가 없을 수 있다.
- `session_id`는 해당 응답을 낸 실제 서버 AI 세션이다. `turn_index`는 서버 응답에 ordinal이 없어 클라이언트의 전송 순번을 보존한다(챗 로컬 대화 기준). 실패도 번호를 소비하고 내부 재시도는 같은 번호를 쓰므로 서버 저장 턴 순번과 동일하다고 가정하지 않는다. 서버의 정확한 턴 단위 조인에는 서버 계약 확인이 필요하며, 구버전 저장 메시지의 모르는 값은 생략한다.
- 온보딩 채팅은 없다. `onboarding_chat_entered`·`onboarding_pick`은 새 버전에서 전송되지 않는다(폐기). `onboarding_completed`는 사용자가 **자기 할 일을 처음 만든 순간**이며 `feature:login`의 `OnboardingCompletion`이 보낸다. 다른 이벤트의 `onboarding` 파라미터는 늘 `false`인 상수이고, GA4 First value·Engaged의 `onboarding = false` 필터가 읽으므로 값을 유지한다.
- 새 부모·하위 작업의 `task_created`는 저장 트랜잭션이 실제로 삽입한 행만 기록한다. 기존 부모를 다시 쪼개거나 같은 카드를 다시 저장해도 새 생성으로 세지 않는다. 분석 분모는 사용자·논리 날짜·`task_id`별로 중복 제거한다.
- 계획 탭 입력 시트가 만든 `task_created`만 `is_today`(저장 시점 논리적 오늘 기준)와 `has_start_time`을 싣는다. 할 일 탭·채팅 경로에는 두 키가 없고, 키가 없는 것은 `false`가 아니다.
- 저장 전 `chat_card_edited`는 현재 편집 표면인 쪼개기 카드(`card_type=split`)에서 변경된 필드마다 한 건씩 보낸다. 단순 편집 시트 열기·무변경 저장은 제외한다. 어휘에 날짜·시작 시각이 없어서 그 둘만 바꾼 확정은 이벤트를 보내지 않고 저장만 된다. 시작 시각을 옮겨 알림이 따라 움직이면 `reminder`는 남는다.
- `task_edited.fields`는 실제 저장된 결과와 편집 시작값을 비교한다. 바뀐 값이 없으면 수정 이벤트를 보내지 않는다. 어휘에 날짜·시작 시각이 없어서, 계획 탭 수정 시트에서 그 둘만 바꾼 저장도 이벤트를 보내지 않는다. `is_split`은 수정 전 하위 작업 유무여서 마지막 하위 작업을 삭제한 경우도 분석할 수 있다.
- 계획 탭의 수정 시트(`feature:plan` `PlanViewModel`)도 `task_detail_viewed`·`todo_edit_opened`·`task_edited`·`task_status_changed`(시트의 부모·하위 토글 포함)를 할 일 탭과 같은 이름·키로 보내며 `source=plan`을 싣는다. 할 일 탭은 이 넷의 `source`가 비어 있다. 알림 탭이나 위젯 행으로 열린 수정 시트도 같아서 `reminder_opened`·`widget_opened`와 각각 함께 `task_detail_viewed`·`todo_edit_opened`가 `source=plan`으로 나가며, 진입 이벤트가 같은 순간 둘보다 앞에 나간다. 계획 탭이 찾지 못한 할 일은 어느 이벤트도 남기지 않는다. `reminder_set`·`reminder_updated`·`reminder_cancelled`와 시트에서 더한 하위 할 일의 `task_created`(`source=manual`)는 할 일 탭과 같은 값이라 출처로 가를 수 없다. 입력 시트로 만든 할 일의 `task_created`는 `source=plan`이고, 알림을 걸고 만들었으면 `reminder_set`도 같은 값으로 나간다.
- `feedback_sent`는 전송 성공이며 시도 횟수가 아니다. `text_length`는 입력 공백을 정리한 사용자 본문 길이를 전송 상한 2,000자로 제한한 값이며, 본문 없이 유형만 보낸 경우 서버 폴백 코드를 길이로 세지 않고 0을 보낸다. 권한 결과 이벤트도 실제 시스템 요청 콜백만 뜻하고 앱 실행 때의 속성 갱신은 결과 이벤트를 만들지 않는다. 다만 앱이 요청 횟수를 세지 않아, 두 번 거부한 기기에서는 대화상자 없는 OS 자동 거부가 실행마다 `granted=false`로 남는다. 허용률은 이벤트 수가 아니라 사용자당 마지막 결과로 계산한다.
- `notif_permission`은 API 33+의 런타임 권한이다. API 28~32의 시스템 알림 차단/개별 채널 차단은 이 속성의 `n_a`와 별개로 기존 `reminder_blocked`에서 관측한다.
- 활성화·세션·W1/W2·리텐션은 수집한 원시 이벤트로 분석 도구에서 계산한다. 앱이 `activation`이나 North Star 집계 이벤트를 별도로 발화하지 않는다. GA4 기본 세션 경계와 `ga_session_id`를 사용하며 AI `session_id`와 혼동하지 않는다.

## 조건이 없어 구현하지 않는 항목

- `onboarding_variant` · `chat_variant`: Remote Config 배선과 실제 변형 문구/노출 계약이 없다. 가상의 `control` 값을 보내지 않는다. 실험 구현 시 노출된 값과 같은 지점에서 연결한다.
- P2: 서버의 동기화 전이 시각·`planned_for`·생성 경로, 주제 분류·라벨, AI 서버 로그, 신고 분류는 Android에서 임의로 만들 수 없다. 해당 서버 계약이 필요하다.

## 검증과 배포 확인

2026-09-23 검증:

- `:app:assembleDevDebug` · `:app:assembleProdRelease`(R8 포함) 통과.
- `testDevDebugUnitTest`: 78개 테스트 묶음, **695개 통과**, 실패·건너뜀 0개.
- API 34 에뮬레이터의 devDebug에서 FAB 진입→닫기, 가로/세로 회전, 백그라운드 프로세스 종료→시트 복원, 할 일 편집 진입→무변경 닫기를 실행했다. `chat_opened`/`chat_closed`·`todo_edit_opened`와 `notif_permission`을 logcat에서 확인했고, 회전 중 열기/닫기 중복 및 무변경 `task_edited`가 없었다. 프로세스 복원 뒤 새 열기 이벤트도 확인했다.
- 구버전 챗 진입을 임의로 FAB로 바꾸는 변이를 넣었을 때 대상 회귀 테스트가 실패함을 확인하고 복구했다. 최종 전체 테스트는 원래 코드로 통과했다.
- 추가 주석 11줄을 감사했다. 전송 순번·원문 미전송·플랫폼 링크 동작·저장 전후 스냅샷·GA4 문자열 한도에 필요한 제약을 유지했다.

AI 서버 응답·카드 저장·신고/피드백 전송은 유닛 테스트 범위이며 이번 에뮬레이터 검증에서 실제 요청을 보내지 않았다. GA4 콘솔 등록·SDK 수신 확인·대시보드 생성은 수행하지 않았다.

배포 전에 맞춤 정의를 확인하고 실제 등록일을 등재한다. `devDebug`는 logcat 전용이므로 Firebase 수신 검증은 `devRelease`의 dev 프로젝트 DebugView에서 진행한다. 신규 설치의 첫 할 일 생성(`onboarding_completed`), 챗의 AI 응답 → 이전 카드 평가/신고, 챗의 각 진입 경로 → 칩 → 편집 → 저장 → 닫기, 할 일 메모·하위 추가/수정/삭제, 권한 거절/허용·설정 복귀·토글, 두 피드백 경로를 확인한다. 원문이 없고 성공 이벤트가 실패 때 남지 않는지도 확인한다.
