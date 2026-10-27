# 계획 실행·시간 예측 계측

제품 지표 정의는 [metric-hypotheses.md](metric-hypotheses.md), 현재 Android 수집 범위와 배포 확인은 [metric-instrumentation.md](metric-instrumentation.md)를 함께 읽는다.

## 확정 지표

| 구분 | 지표 | 계산 |
|---|---|---|
| North Star | 계획 완료율 개선 | 첫 계획일부터 7일씩 나눈 W2 완료율이 W1보다 높은 사용자 비율과 개선 폭 중앙값. 두 주 모두 계획일 2일 이상인 사용자만 비교 |
| NS 보조지표 | 관찰 잔존율 · 하루 계획 수 중앙값 · W1 완료율 수준 | 생존 편향·계획 축소·천장 효과를 함께 해석 |
| 기초 | 하루 계획 완료율 | 그날 생성해 배정한 상위 작업 중 하루 종료 시 done인 고유 작업 수 / 그날 배정한 상위 작업 수 |
| 활성화 | 계획 후 재진입 | 최상위 작업을 만든 세션 이후 다른 GA4 세션으로 처음 진입. 설치 후 7일 이내 활성 사용자 / 설치 사용자 |
| 메인 | 사용자별 예상 시간 오차 변화 | 완료한 상위 작업별 abs(누적 집중 초 - 최초 시작 예상 분 × 60) / (최초 시작 예상 분 × 60). 동일 사용자의 초기 작업과 이후 작업 오차 중앙값 비교 |
| 보조 | 당일 생성·완료 개수 | 위 완료율의 분모·분자 |
| 보조 | 쪼개기 사용률 | 생성한 상위 작업 중 task_split_saved가 있는 고유 작업 비율(이벤트는 채팅 v2 카드와 함께 제거되어 지금은 측정하지 않는다) |
| 보조 | 쪼갠 작업 완료율 | 그날 계획한 상위 작업 중 하루 종료 전 쪼개기가 저장된 작업의 완료율 |
| 보조 | 예상·실제 기록 확보율 | 완료한 상위 작업 중 최초 시작 예상 > 0이고 집중 기록 합 > 0인 작업 비율 |
| 타이머 | 사용률 | 기간 내 상위 작업 생성 사용자 중 같은 기간 focus_session_started가 있는 사용자 비율 |
| 타이머 | 반복 사용률 | 첫 focus_session_started가 있는 사용자의 다음 달력 주(월~일) 재시작 비율. 관찰 기간이 끝난 코호트만 포함 |
| 타이머 | 실제 집중 시간 | focus_record_saved의 고유 record_id별 focused_seconds 합 |
| 알람 | 설정률 | 기간 내 상위 작업 생성 사용자 중 reminder_set 또는 reminder_updated가 있는 사용자 비율 |
| 알람 | 유효 예약 대비 게시율 | 예정 시각이 도래한 유효 예약 중 reminder_shown이 있는 예약 비율 |
| 알람 | 탭률 | 게시된 고유 reservation_id 중 reminder_opened가 있는 비율 |
| 알람 | 게시 후 실행 비율 | 게시 후 30분 이내 같은 task_id의 타이머 시작 또는 done 전이가 있는 예약 비율 |
| 위젯 | 보유율 | 기간 내 활성 사용자 중 기간이 끝나는 시점에 위젯을 보유한 사용자 비율. 보유 여부는 아래 종류별 보유 복원으로 정한다 |
| 위젯 | 정착률 | widget_placed가 있는 사용자 중 그다음 달력 주(월~일)가 끝나는 시점에도 위젯을 보유한 사용자 비율. 관찰 기간이 끝난 코호트만 포함 |
| 위젯 | 이탈률 | widget_placed가 있는 사용자 중 widget_last_removed로 보유한 종류가 다시 하나도 없게 된 사용자 비율 |
| 위젯 | 코호트별 당일 완료율 | 그날 위젯 보유 코호트(보유 · 미보유)별로 위 하루 계획 완료율을 각각 계산하고 사용자 단위 분포를 비교 |
| 위젯 | 완료의 위젯 비중 | 그날 to=done이고 source=widget인 고유 task_id 수 / 그날 to=done인 고유 task_id 수 |
| 위젯 | 추가 진입의 위젯 비중 | widget_add_opened 중 같은 사용자의 task_created가 30분 안에 뒤따른 비율, 그리고 그 생성 수가 그날 전체 생성에서 차지하는 몫 |

시작률, 계획 재사용률, 예상 시간 초과 비율, 미완료 작업 집중 시간 비중, 알람 반복 설정률, 비교 화면 조회, 자기 신뢰 설문은 범위에서 제외한다.

위젯 노출과 갱신은 수집하지 않는다. 사용률은 상호작용과 앱 진입으로만 본다 — 이번 설계가 데이터가 바뀔 때마다 갱신하므로 갱신 횟수는 사용자가 위젯을 본 횟수가 아니라 그날 할 일을 얼마나 고쳤는지를 재고, 주기 갱신이 거기에 하루 마흔여덟 번을 얹는다. 앱 진입을 사용의 정의로 쓰지 않는 이유는 위젯의 목적이 앱을 열지 않고 확인하게 하는 것이라, 그렇게 정의하면 목적을 이룰수록 지표가 내려가기 때문이다. 코호트별 완료율은 관찰 결과이지 인과 효과가 아니다 — 위젯을 두는 사용자가 원래 더 적극적일 수 있다.

## 분석 기준

- 초기 리포트의 하루는 Asia/Seoul 00:00~24:00이다. 계획일은 `planned_for` 기준이며 그날 생성한 상위 작업이다. 서버 동기화 전에는 생성 이벤트의 발생일로 재구성한다. 2026-10-05 이전 수집분에는 보관함 복원(`source=archive_restore` 전이)으로 그날에 배정된 상위 작업이 있어 그 기간은 분자·분모에 넣는다. 해외 사용자는 실제 배정일(기기 시간대)과 이벤트 시각(Asia/Seoul)의 차이를, 앱이 자정 경계로 바뀌기 전에 새벽 0~4시에 만든 행은 `planned_for`가 전날로 남아 있는 점을 고려해야 하며 서버 동기화 후 `planned_for`와 전이 시각을 정본으로 삼는다.
- 사용자 식별자와 task_id로 생성·상태·쪼개기를 연결한다. 사용자당 비율을 먼저 계산하고 사용자 간 분포를 본다. 계획이 없는 날은 0%로 넣지 않는다. 주차 값은 일별 비율의 평균이 아니라 완료 수 합 / 계획 수 합이다.
- parent_id가 없는 생성 이벤트만 메인 분모에 넣는다. 하위 작업을 별도로 합쳐 부모와 중복 계산하지 않는다.
- 상태 이벤트 횟수를 세지 않는다. 하루 종료 이전 마지막 전이로 완료 여부를 판정한다. 완료 취소는 반영한다.
- 시간 예측 기준은 해당 작업의 **가장 이른 focus_session_started**에 담긴 estimated_minutes다. 이후 세션의 예상 수정으로 과거 기준을 덮지 않는다. 최초 시작 예상이 없거나 0이면 정확도 계산에서 제외하고 기록 확보율에는 미확보로 포함한다.
- 실제 시간은 해당 완료 시각까지 root_task_id로 모은 집중 구간의 합이다. 부모 focused_seconds와 하위 작업 값을 다시 합산하지 않는다. 재완료를 독립 학습 표본으로 중복 계산하지 않는다.
- 최초 시작 시각을 알 수 없는 업데이트 이전 작업은 시간 예측 코호트에서 제외한다. 새 계측 버전 이후 생성한 작업부터 비교한다.
- 기능 사용별 완료율 차이는 관찰 결과이며 인과 효과가 아니다. 타이머 미사용을 실행하지 않은 것으로 해석하지 않는다.

## 이벤트 계약

기존 task_created, task_status_changed를 재사용한다. task_status_changed는 타이머의 저장 성공 경로에도 배선한다. 타이머 경로에는 source=timer와 focused_seconds가 추가되며 기존 홈 이벤트 계약은 유지한다.

| 이벤트 | 발생 지점 | 추가 파라미터 |
|---|---|---|
| focus_session_started | 서비스에서 유효한 집중 세션 생성 | task_id, session_id, mode, estimated_minutes, planned_seconds |
| focus_record_saved | 집중 구간 DB 트랜잭션 성공 후 | record_id, task_id, root_task_id, session_id, started_at, ended_at, focused_seconds, mode |
| focus_session_ended | 세션 닫기 또는 다른 세션으로 교체 | task_id, session_id, mode, end_reason(elapsed/stopped/replaced) |
| reminder_set | 새 알람 시각 저장 성공 | task_id, reservation_id, scheduled_at_ms |
| reminder_updated | 알람 시각 변경 저장 성공 | 위 값 + previous_reservation_id, previous_scheduled_at_ms |
| reminder_cancelled | 알람 시각 제거 저장 성공 | task_id, previous_reservation_id, previous_scheduled_at_ms |
| reminder_scheduled | 시스템 예약 성공 | task_id, reservation_id, scheduled_at_ms |
| reminder_schedule_cancelled | 예정 시각 이전 시스템 예약 취소 | task_id, reservation_id, scheduled_at_ms |
| reminder_shown | 알림 허용 상태에서 게시 API 성공 | 기존 task_id, delay_seconds + reservation_id, scheduled_at_ms |
| reminder_blocked | 앱 알림 또는 채널이 차단되어 게시 생략 | task_id, reservation_id, reason=notifications_disabled |
| reminder_opened | 계획 탭이 알림 탭의 요청을 처리해 그 할 일의 수정 시트를 연 뒤, 또는 이미 열려 있을 때 | task_id, is_sample, reservation_id |
| widget_placed | 그 종류의 첫 위젯이 생성됨(종류마다 따로 판정) | widget_kind |
| widget_removed | 그 종류의 위젯이 삭제됨. 마지막 위젯인지 가르지 않는다 | widget_kind |
| widget_last_removed | 그 종류의 마지막 위젯이 삭제됨(종류마다 따로 판정) | widget_kind |
| widget_opened | 계획 탭이 위젯 탭의 요청을 처리해 화면을 연 뒤 — 머리·여백은 오늘을 고른 뒤, 행은 수정 시트를 연 뒤 또는 이미 열려 있을 때. 할 일 탭 링크는 할 일 탭이 열린 시트를 닫은 뒤. 마이크 위젯은 탱글이 화면이 듣기 요청을 처리할 때(`target=chat`, 듣기를 막아 버린 요청 포함, `remaining_count` 없음) | target, remaining_count, widget_kind + target=task일 때만 task_id, is_sample |
| widget_add_opened | 계획 탭이나 할 일 탭이 위젯 +의 요청을 처리해 추가 시트를 연 뒤 | remaining_count, widget_kind, add_target |
| task_status_changed | 위젯 체크의 저장이 성공한 뒤 | 기존 파라미터 + source=widget, widget_kind |
| task_status_changed | 계획 탭 블록 체크나 수정 시트 저장이 부모·하위 완료를 바꾼 뒤 | 기존 파라미터 + source=plan. size_at_creation은 `estimated_minutes` 원본이고 화면용 블록 길이가 아니다 |
| task_detail_viewed · todo_edit_opened · task_edited | 계획 탭 수정 시트를 열었을 때 · 저장이 값을 바꾼 뒤 | 할 일 탭과 같은 파라미터 + source=plan. 할 일 탭은 source가 없다 |
| task_created | 계획 탭 입력 시트의 저장이 성공한 뒤 | 기존 파라미터 + source=plan, is_today, has_start_time |
| plan_view_changed | 계획 탭 헤더의 보기 버튼으로 보기를 바꿔 저장이 성공한 뒤. 앱을 열어 저장된 보기를 읽을 때와 블록을 끄는 동안 누른 때는 보내지 않는다 | to(list/calendar) |

- 예상 시간 저장 필드는 estimatedMinutes(분), 기존 생성 이벤트 파라미터는 size_at_creation이다. 새 시작 이벤트의 estimated_minutes는 **작업 예상**, planned_seconds는 **해당 타이머 목표**다.
- 휴식은 집중 이벤트에서 제외한다. 시작 이벤트는 실제 기록 길이와 무관하게 세션이 시작되면 남긴다.
- 세션 종료는 세션을 닫을 때 남긴다. 포모 시간이 끝나도 완료 화면에 남아 있는 동안은 종료 이벤트를 기다린다. elapsed는 시간 만료, stopped는 닫기/초기화/작업 완료, replaced는 다음 세션 시작을 뜻한다.
- reservation_id는 `task_id:예정시각_epoch_millis`다. 같은 시각으로 재예약하면 같은 식별자를 사용한다. 예정 시각 이전 가장 마지막 예약/취소 이력으로 유효성을 판정한다. reminder_updated/cancelled의 previous_reservation_id도 기존 예약 무효화에 사용한다. 수정 후 새 시각은 reminder_scheduled가 있어야 유효 예약으로 센다.
- 앱 재시작·부팅 시 시스템 예약 이벤트는 같은 식별자로 다시 올 수 있다. raw eventCount를 분모로 사용하지 않는다. 설정률은 시스템 예약 이벤트가 아니라 사용자 저장 이벤트로 계산한다.
- 알람 브로드캐스트는 예약 시각을 extra로 보존한다. 현재 작업의 예약 시각과 다르면 게시·계측하지 않는다. 새 필드가 없는 구버전 예약도 무시하며 앱 실행/부팅 재동기화가 새 필드를 채운다.
- reminder_shown은 사람이 보았다는 증거가 아니다. 게시 API의 성공을 뜻하며 탭은 별도 관찰값이다. 구버전 알림에는 reservation_id가 없으므로 예약별 탭률에서 제외한다.
- widget_kind는 위젯 종류의 wire 값(today · calendar_day · inbox · add · voice)이고 두 플랫폼이 같은 문자열을 쓴다. 종류마다 이벤트 이름을 따로 두지 않는다. 종류가 없는 링크로 들어온 진입은 계획 탭 링크면 today, 탱글이 화면 링크면 voice다. 진입 이벤트는 링크에 실린 값을 검사하지 않고 그대로 싣는다.
- 종류별 보유 여부는 widget_placed(그 종류의 첫 위젯 생성)와 widget_last_removed(그 종류의 마지막 위젯 삭제)를 짝지어 복원한다. 어느 시점에 그 종류의 가장 최근 이벤트가 widget_placed면 보유이고, widget_last_removed이거나 둘 다 없으면 미보유다. 사용자는 종류 가운데 하나라도 보유하면 보유로 센다. widget_removed는 마지막 위젯인지 가르지 않으므로 보유 판정에 쓰지 않고 삭제 횟수만 센다.
- 업데이트 전부터 위젯을 둔 사용자에게는 기준 이벤트가 없다. 그 사용자는 그 종류의 위젯을 새로 생성하기 전까지 미보유로 읽히므로 보유율이 실제보다 낮게 나온다. 정착률·이탈률은 배포 뒤 widget_placed가 나간 코호트만 세므로 영향이 없다. 기준값을 따로 보내는 장치는 없다.
- 위젯 보유 수는 세지 않는다. 사용자 속성 widget_count와 widget_placed·widget_removed의 widget_count 파라미터는 #832에서 지웠고, 앱이 시작할 때마다 속성을 빈 값으로 설정해 업데이트 전의 마지막 값을 비운다.
- target은 위젯의 어느 자리를 눌러 들어왔는지를 뜻하며 값은 task와 home 둘이다. 행의 제목을 눌러 계획 탭의 그 할 일 수정 시트로 들어오면 task, 헤더·빈 상태·여백을 눌러 계획 탭의 오늘로만 들어오면 home이다. **task_id는 target이 task일 때만 싣는다** — 오늘로만 들어온 진입에 아무 id나 실으면 그 할 일을 열어 본 것으로 읽힌다. 두 진입을 이벤트 둘로 가르지 않는 것은 같은 질문의 분자를 이루기 때문이다.
- remaining_count는 진입 시점에 그 위젯이 그리는 목록의 **전체 개수**(헤더 숫자)다. 목록을 그리지 않는 + 위젯·마이크 위젯의 진입에는 없다. 화면에 보이던 행 수를 실으면 위젯 크기에 따라 달라지는 값이 들어가 사용자 사이의 비교가 성립하지 않는다.
- 위젯 경로의 task_status_changed는 하위 작업 수·완료한 하위 작업 수·쪼갬 여부와 부모 id를 **비워서** 보낸다. 위젯은 하위 작업을 읽지 않아 그 값을 모르고, 0을 실으면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
- 위젯 경로의 task_created는 따로 두지 않는다. 실제 생성은 앱의 추가 시트에서 일어나 기존 이벤트가 그대로 남고, 위젯 경유 여부는 widget_add_opened와의 조인으로 센다. 생성의 source는 add_target이 정한다: today(계획 탭 입력 시트)로 연 생성은 source=plan, inbox(할 일 탭 추가 시트)로 연 생성은 source=manual이다. 조인할 때는 add_target으로 먼저 나눈다. #641 배포 전에는 위젯 +가 할 일 탭 추가 시트를 열어 그 생성이 source=manual이었으므로, source별 생성 비중은 #641 배포 시점을 경계로 위젯 + 생성분이 manual에서 plan으로 옮겨 갔고, #833 배포 뒤로는 보관함 위젯의 inbox 생성분이 다시 manual에 더해진다. 진입과 생성을 한 이벤트로 합치면 +를 누르고도 아무것도 적지 않고 닫은 경우가 사라지는데, 그 이탈이야말로 위젯의 +가 쓸모 있는지를 가르는 값이다.
- add_target은 추가 진입이 할 일을 넣을 곳이다. 계획 탭의 오늘 추가는 today, 할 일 탭(보관함) 추가는 inbox다. 넣을 곳마다 이벤트 이름을 따로 두지 않는다. today는 시트를 연 기본값이고 사용자가 날짜 칩에서 바꾼 저장 결과가 아니다.
- 할 일 탭을 여는 위젯 진입(보관함 위젯의 머리·여백·빈 상태·행 제목)은 계획 탭의 머리 진입과 같이 widget_opened의 target=home이고 task_id를 싣지 않는다. 어느 탭으로 들어왔는지는 widget_kind로 가른다.
- 위젯의 행 탭은 알림과 같은 경로로 들어가도 reminder_opened를 남기지 않는다. 두 진입은 서로 다른 지표의 분자다.
- 진입 이벤트 셋은 링크를 받은 탭(계획 탭, 할 일 탭 링크는 할 일 탭)이 요청을 처리해 화면을 연 뒤 요청 하나에 한 번 남기므로, 로그인 게이트에서 멈춘 채 끝난 진입·계획 탭이 찾지 못한 할 일의 진입·조회가 끝나기 전에 계획 탭을 떠나 취소된 진입은 세지 않는다. 기록 시점도 Intent를 받은 순간에서 화면을 연 순간으로 늦어져, #637 배포 시점을 경계로 진입 이벤트 수가 줄어든다. 알람 탭률(reminder_opened가 분자)과 추가 진입의 위젯 비중(widget_add_opened가 모집단)은 이 경계에서 끊어 읽는다.
- 계획 탭 생성의 is_today는 고른 날이 **저장 시점**의 논리적 오늘인지이고 시트를 연 때의 오늘이 아니다. has_start_time은 시작 시각을 정해 저장했는지다. 두 키는 이 경로에만 실리며 할 일 탭·채팅 경로의 task_created에는 없다 — **키가 없는 것은 false가 아니다**. 계획 탭 생성만 보려면 source=plan으로 거르고, 생성 수는 같은 이벤트라 다른 경로와 한 컬럼에서 합산된다.

## 수집 한계와 GA 설정

- 기존 제품 규칙대로 **1분 미만 집중 구간은 저장되지 않는다**. 프로세스 강제 종료 시 아직 확정하지 않은 구간과 종료 이벤트도 보장되지 않는다. 집중 시간은 기록된 시간이지 작업 전체 소요시간의 보증이 아니다.
- 앱이 살아 있지 않을 때 취소된 예약 또는 SDK 전송 손실은 완전히 복구하지 않는다. DB와 Analytics 사이에 영속 전송 큐가 없으므로 exactly-once 전송을 보장하지 않는다.
- 최초 시작을 관측할 수 있도록 새 계측 버전 이후 생성한 작업을 분석한다. 과거 누락 이벤트를 소급 생성하지 않는다.
- 작업별 조인·최종 상태·사용자별 오차 중앙값은 BigQuery 같은 이벤트 단위 분석에서 계산한다. GA 기본 이벤트 횟수만 나눈 값으로 대체하지 않는다.
- GA 콘솔 맞춤 정의는 이 코드 변경으로 자동 등록되지 않는다. 추가 후보: mode/end_reason(측정기준), estimated_minutes/planned_seconds/focused_seconds/delay_seconds(측정항목). 기존 등록 여부를 확인하고 필요한 항목만 등록한다.
- `task_id`를 싣는 이벤트는 모두 `is_sample`(true/false)을 함께 싣는다. 설명용 할 일에서 일어난 행동이 위 지표에 섞이지 않도록 계산할 때 `is_sample = false`로 거른다(특히 예상·실제 시간 오차와 완료율). 설명용 할 일 상호작용률은 반대로 `is_sample = true`로 센다. 기존 `onboarding` 파라미터는 이 구분에 쓰지 않는다.
- task_id, root_task_id, session_id, record_id, reservation_id, 시각 값은 원시 분석용이다. 고유값이 많은 식별자를 GA 맞춤 측정기준으로 일괄 등록하지 않는다.
- 배포 후 DebugView에서 생성 → 타이머 시작 → 정지/재개 → 하위 완료 → 작업 완료와 알람 설정 → 변경 → 게시 → 탭을 확인한다. 이 문서는 콘솔 등록·실기기 수집 검증 완료를 뜻하지 않는다.
- widget_last_removed는 #832 배포 뒤 수집분에만 있다. 보유 복원은 배포 뒤 첫 widget_placed부터 성립하므로 리포트를 공유할 때 유효 시작일을 함께 밝힌다.
- 시스템이 마지막 위젯 삭제를 알리지 못하면(앱 제거·데이터 삭제 등) widget_last_removed가 나가지 않아 그 사용자는 계속 보유로 읽힌다. 앱 제거는 자동 수집 이벤트 app_remove로 보정한다.
- 배포 후 DebugView에서 위젯을 생성하고, 체크하고, +로 들어가 할 일을 하나 만든 뒤 그 종류의 위젯을 모두 삭제한다. 이 동안 widget_placed → widget_opened·task_status_changed·widget_add_opened → widget_removed → widget_last_removed가 계약대로 widget_kind와 함께 도착하는지 확인한다.
