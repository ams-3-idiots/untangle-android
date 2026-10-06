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
| 보조 | 쪼개기 사용률 | 생성한 상위 작업 중 task_split_saved가 있는 고유 작업 비율 |
| 보조 | 쪼갠 작업 완료율 | 그날 계획한 상위 작업 중 하루 종료 전 쪼개기가 저장된 작업의 완료율 |
| 보조 | 예상·실제 기록 확보율 | 완료한 상위 작업 중 최초 시작 예상 > 0이고 집중 기록 합 > 0인 작업 비율 |
| 타이머 | 사용률 | 기간 내 상위 작업 생성 사용자 중 같은 기간 focus_session_started가 있는 사용자 비율 |
| 타이머 | 반복 사용률 | 첫 focus_session_started가 있는 사용자의 다음 달력 주(월~일) 재시작 비율. 관찰 기간이 끝난 코호트만 포함 |
| 타이머 | 실제 집중 시간 | focus_record_saved의 고유 record_id별 focused_seconds 합 |
| 알람 | 설정률 | 기간 내 상위 작업 생성 사용자 중 reminder_set 또는 reminder_updated가 있는 사용자 비율 |
| 알람 | 유효 예약 대비 게시율 | 예정 시각이 도래한 유효 예약 중 reminder_shown이 있는 예약 비율 |
| 알람 | 탭률 | 게시된 고유 reservation_id 중 reminder_opened가 있는 비율 |
| 알람 | 게시 후 실행 비율 | 게시 후 30분 이내 같은 task_id의 타이머 시작 또는 done 전이가 있는 예약 비율 |
| 위젯 | 보유율 | 기간 내 활성 사용자 중 보유 수가 0이 아닌 사용자 비율 |
| 위젯 | 정착률 | widget_placed가 있는 사용자 중 그다음 달력 주(월~일)에도 보유 수가 0이 아닌 사용자 비율. 관찰 기간이 끝난 코호트만 포함 |
| 위젯 | 이탈률 | widget_placed가 있는 사용자 중 보유 수가 다시 0이 된 사용자 비율 |
| 위젯 | 코호트별 당일 완료율 | 보유 수 코호트(0 · 1 이상)별로 위 하루 계획 완료율을 각각 계산하고 사용자 단위 분포를 비교 |
| 위젯 | 완료의 위젯 비중 | 그날 to=done이고 source=widget인 고유 task_id 수 / 그날 to=done인 고유 task_id 수 |
| 위젯 | 추가 진입의 위젯 비중 | widget_add_opened 중 같은 사용자의 task_created가 30분 안에 뒤따른 비율, 그리고 그 생성 수가 그날 전체 생성에서 차지하는 몫 |

시작률, 계획 재사용률, 예상 시간 초과 비율, 미완료 작업 집중 시간 비중, 알람 반복 설정률, 비교 화면 조회, 자기 신뢰 설문은 범위에서 제외한다.

위젯 노출은 수집하지 않는다. 사용률은 상호작용과 앱 진입으로만 본다 — 이번 설계가 데이터가 바뀔 때마다 갱신하므로 갱신 횟수는 사용자가 위젯을 본 횟수가 아니라 그날 할 일을 얼마나 고쳤는지를 재고, 주기 갱신이 거기에 하루 마흔여덟 번을 얹는다. 앱 진입을 사용의 정의로 쓰지 않는 이유는 위젯의 목적이 앱을 열지 않고 확인하게 하는 것이라, 그렇게 정의하면 목적을 이룰수록 지표가 내려가기 때문이다. 코호트별 완료율은 관찰 결과이지 인과 효과가 아니다 — 위젯을 두는 사용자가 원래 더 적극적일 수 있다.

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

기존 task_created, task_status_changed, task_split_saved를 재사용한다. task_status_changed는 타이머의 저장 성공 경로에도 배선한다. 타이머 경로에는 source=timer와 focused_seconds가 추가되며 기존 홈 이벤트 계약은 유지한다.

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
| reminder_opened | 알림 탭으로 앱 진입 | 기존 task_id + reservation_id |
| widget_placed | 보유 수가 0에서 1 이상이 됨 | widget_count |
| widget_removed | 위젯이 떨어져 보유 수가 줄어듦 | widget_count |
| widget_opened | 위젯 탭으로 앱 진입 | target, task_id, remaining_count |
| widget_add_opened | 위젯의 + 탭으로 앱 진입 | remaining_count |
| task_status_changed | 위젯 체크의 저장이 성공한 뒤 | 기존 파라미터 + source=widget |
| task_status_changed | 계획 탭 블록 체크나 수정 시트 저장이 부모·하위 완료를 바꾼 뒤 | 기존 파라미터 + source=plan. size_at_creation은 `estimated_minutes` 원본이고 화면용 블록 길이가 아니다 |
| task_detail_viewed · todo_edit_opened · task_edited | 계획 탭 수정 시트를 열었을 때 · 저장이 값을 바꾼 뒤 | 할 일 탭과 같은 파라미터 + source=plan. 할 일 탭은 source가 없다 |
| task_created | 계획 탭 입력 시트의 저장이 성공한 뒤 | 기존 파라미터 + source=plan, is_today, has_start_time |

- 예상 시간 저장 필드는 estimatedMinutes(분), 기존 생성 이벤트 파라미터는 size_at_creation이다. 새 시작 이벤트의 estimated_minutes는 **작업 예상**, planned_seconds는 **해당 타이머 목표**다.
- 휴식은 집중 이벤트에서 제외한다. 시작 이벤트는 실제 기록 길이와 무관하게 세션이 시작되면 남긴다.
- 세션 종료는 세션을 닫을 때 남긴다. 포모 시간이 끝나도 완료 화면에 남아 있는 동안은 종료 이벤트를 기다린다. elapsed는 시간 만료, stopped는 닫기/초기화/작업 완료, replaced는 다음 세션 시작을 뜻한다.
- reservation_id는 `task_id:예정시각_epoch_millis`다. 같은 시각으로 재예약하면 같은 식별자를 사용한다. 예정 시각 이전 가장 마지막 예약/취소 이력으로 유효성을 판정한다. reminder_updated/cancelled의 previous_reservation_id도 기존 예약 무효화에 사용한다. 수정 후 새 시각은 reminder_scheduled가 있어야 유효 예약으로 센다.
- 앱 재시작·부팅 시 시스템 예약 이벤트는 같은 식별자로 다시 올 수 있다. raw eventCount를 분모로 사용하지 않는다. 설정률은 시스템 예약 이벤트가 아니라 사용자 저장 이벤트로 계산한다.
- 알람 브로드캐스트는 예약 시각을 extra로 보존한다. 현재 작업의 예약 시각과 다르면 게시·계측하지 않는다. 새 필드가 없는 구버전 예약도 무시하며 앱 실행/부팅 재동기화가 새 필드를 채운다.
- reminder_shown은 사람이 보았다는 증거가 아니다. 게시 API의 성공을 뜻하며 탭은 별도 관찰값이다. 구버전 알림에는 reservation_id가 없으므로 예약별 탭률에서 제외한다.
- widget_count는 이벤트 파라미터와 사용자 속성에 같은 이름으로 실린다. 파라미터는 그 순간의 개수이고 속성은 지금의 개수이며, 속성 값은 0 · 1 · 2+ 세 가지로 접는다.
- target은 위젯의 어느 자리를 눌러 들어왔는지를 뜻하며 값은 task와 home 둘이다. 행의 제목을 눌러 그 할 일의 시트로 들어오면 task, 헤더·빈 상태·여백을 눌러 홈으로만 들어오면 home이다. **task_id는 target이 task일 때만 싣는다** — 홈으로만 들어온 진입에 아무 id나 실으면 그 할 일을 열어 본 것으로 읽힌다. 두 진입을 이벤트 둘로 가르지 않는 것은 같은 질문의 분자를 이루기 때문이다.
- remaining_count는 진입 시점에 위젯이 들고 있던 남은 할 일의 **전체 개수**(헤더 숫자)다. 화면에 보이던 행 수를 실으면 위젯 크기에 따라 달라지는 값이 들어가 사용자 사이의 비교가 성립하지 않는다.
- 위젯 경로의 task_status_changed는 하위 작업 수·완료한 하위 작업 수·쪼갬 여부와 부모 id를 **비워서** 보낸다. 위젯은 하위 작업을 읽지 않아 그 값을 모르고, 0을 실으면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
- 위젯 경로의 task_created는 따로 두지 않는다. 실제 생성은 앱의 추가 시트에서 일어나 기존 이벤트가 그대로 남고, 위젯 경유 여부는 widget_add_opened와의 조인으로 센다. 진입과 생성을 한 이벤트로 합치면 +를 누르고도 아무것도 적지 않고 닫은 경우가 사라지는데, 그 이탈이야말로 위젯의 +가 쓸모 있는지를 가르는 값이다.
- 위젯의 행 탭은 reminder_opened를 남기지 않는다. 화면 동작이 같아도 두 진입은 서로 다른 지표의 분자다.
- 계획 탭 생성의 is_today는 고른 날이 **저장 시점**의 논리적 오늘인지이고 시트를 연 때의 오늘이 아니다. has_start_time은 시작 시각을 정해 저장했는지다. 두 키는 이 경로에만 실리며 할 일 탭·채팅 경로의 task_created에는 없다 — **키가 없는 것은 false가 아니다**. 계획 탭 생성만 보려면 source=plan으로 거르고, 생성 수는 같은 이벤트라 다른 경로와 한 컬럼에서 합산된다.
- 위젯 갱신은 계측하지 않는다. 갱신 횟수는 사용자의 행동이 아니라 데이터가 바뀐 횟수다.

## 수집 한계와 GA 설정

- 기존 제품 규칙대로 **1분 미만 집중 구간은 저장되지 않는다**. 프로세스 강제 종료 시 아직 확정하지 않은 구간과 종료 이벤트도 보장되지 않는다. 집중 시간은 기록된 시간이지 작업 전체 소요시간의 보증이 아니다.
- 앱이 살아 있지 않을 때 취소된 예약 또는 SDK 전송 손실은 완전히 복구하지 않는다. DB와 Analytics 사이에 영속 전송 큐가 없으므로 exactly-once 전송을 보장하지 않는다.
- 최초 시작을 관측할 수 있도록 새 계측 버전 이후 생성한 작업을 분석한다. 과거 누락 이벤트를 소급 생성하지 않는다.
- 작업별 조인·최종 상태·사용자별 오차 중앙값은 BigQuery 같은 이벤트 단위 분석에서 계산한다. GA 기본 이벤트 횟수만 나눈 값으로 대체하지 않는다.
- GA 콘솔 맞춤 정의는 이 코드 변경으로 자동 등록되지 않는다. 추가 후보: mode/end_reason(측정기준), estimated_minutes/planned_seconds/focused_seconds/delay_seconds(측정항목). 기존 등록 여부를 확인하고 필요한 항목만 등록한다.
- `task_id`를 싣는 이벤트는 모두 `is_sample`(true/false)을 함께 싣는다. 설명용 할 일에서 일어난 행동이 위 지표에 섞이지 않도록 계산할 때 `is_sample = false`로 거른다(특히 예상·실제 시간 오차와 완료율). 설명용 할 일 상호작용률은 반대로 `is_sample = true`로 센다. 기존 `onboarding` 파라미터는 이 구분에 쓰지 않는다.
- task_id, root_task_id, session_id, record_id, reservation_id, 시각 값은 원시 분석용이다. 고유값이 많은 식별자를 GA 맞춤 측정기준으로 일괄 등록하지 않는다.
- 배포 후 DebugView에서 생성 → 타이머 시작 → 정지/재개 → 하위 완료 → 작업 완료와 알람 설정 → 변경 → 게시 → 탭을 확인한다. 이 문서는 콘솔 등록·실기기 수집 검증 완료를 뜻하지 않는다.
- 위젯 보유 수 사용자 속성은 등록 시점 이후 수집분에만 붙는다. 등록이 배포보다 늦어지면 그 사이에 위젯을 붙인 사용자의 초기 보유 값이 비고 정착률의 첫 주 코호트가 그만큼 작아진다. 리포트를 공유할 때 유효 시작일을 함께 밝힌다.
- 위젯이 떨어지는 것을 시스템이 알려주지 못한 경우 보유 수는 다음 갱신이나 앱 실행에서 맞춰진다. 그 사이의 값은 실제보다 클 수 있다.
- 배포 후 DebugView에서 위젯을 붙이고 체크하고 +로 들어가 할 일을 하나 만드는 동안 보유 수 속성과 위젯 이벤트 넷이 계약대로 도착하는지 확인한다.

## 카드 뷰 계측

홈 카드 뷰(지금·다음)가 쓰이는지와 완료에 닿는지를 잰다. 완료는 기존 `task_status_changed`에 출처 값을 더해 재고, 교환·고르기·뷰 전환은 각각 하나의 질문에만 답하는 새 이벤트로 잰다 — 카드 완료에 새 이벤트를 두면 당일 완료율과 North Star의 분자인 `to=done`에서 빠지거나 두 이벤트를 더해야 하고, 카드 뷰의 모든 동작을 한 이벤트의 `type`으로 가르면 동작마다 파라미터 집합이 달라 조회마다 조건과 빈 컬럼이 따라붙는다.

| 질문 | 지표 | 계산 |
|---|---|---|
| 카드 뷰에서 완료하는 사용자가 더 많이 끝내는가 | 카드 완료 코호트별 당일 완료율 | 그날 `source=card` 완료가 1건 이상인 사용자와 0건인 사용자로 나누어 기존 당일 생성 대비 당일 완료율을 각각 계산하고 사용자 단위 분포를 비교 |
| 사용자가 큐의 순서를 얼마나 거스르는가 | 교환률 | 그날 `now_card_swapped` 수 / 그날 `source=card`인 `to=done` 수, 사용자 단위 분포 |
| 다음 작업 고르기가 쓰이는가 | 고르기 사용률 | 그날 `next_picked`가 1건 이상인 사용자 / 그날 `source=card` 완료가 1건 이상인 사용자 |
| 카드 뷰에 머무는가 | 목록 회귀율 | `home_view_changed`로 `to=list`를 남긴 사용자 중 같은 날 `to=card`가 없는 사용자 비율 |

코호트별 완료율은 관찰 결과이지 인과 효과가 아니다. 카드 뷰를 쓰는 사용자가 원래 더 적극적일 수 있으므로 카드 뷰가 완료를 늘렸다고 읽지 않는다.

| 이벤트 | 발생 지점 | 파라미터 |
|---|---|---|
| task_status_changed | 카드 뷰 완료 버튼 | 기존 파라미터 + source=card. 목록 뷰의 체크는 source를 싣지 않는다 |
| now_card_swapped | 뒷 카드 탭(교환 쓰기 직후) | task_id(뒤로 보내진 행동 — 탭 직전의 지금), parent_id(그 행동이 하위 작업일 때의 부모), sent_back_count(그 탭 뒤 그 행동의 그날 누적 횟수 — 세 번째 탭이면 3) |
| next_picked | 시트의 '다음으로'(고르기 쓰기 직후) | task_id, kind(set/single), parent_id(kind=set일 때만) |
| home_view_changed | 헤더 토글 | to(card/list) |
| task_list_viewed | 기존과 같이 로딩이 끝난 첫 상태 | 기존 파라미터 + view(card/list — 첫 상태가 그려진 뷰 모드) |
| now_card_renegotiated | 재협상 시트의 답(같은 행동을 그날 세 번 뒤로 보낸 그 탭에서 시트가 뜬다) | task_id(뒤로 보내진 행동), parent_id(그 부모), choice(split/keep/dismissed) |

- 이벤트 이름·파라미터 키·wire 값은 `feature/todo`의 `TodoAnalytics.kt` 한 곳에 있고 호출은 `TodoViewModel`이 Intent를 처리하며 쓰기를 부른 자리에서만 한다.
- `task_status_changed`의 `source`는 카드 뷰 완료 버튼에서만 `card`다. 카드에서 끝낸 마지막 하위로 함께 완료된 부모의 이벤트도 `card`다. 타이머(`timer`)·위젯(`widget`)·계획 탭(`plan`)은 각자 같은 키에 자기 값을 싣는다. 한 완료가 두 값으로 나가면 코호트가 겹친다.
- `now_card_swapped`의 `task_id`는 뒤로 보내진 행동이다. 올라온 행동을 실으면 회피의 대상이 바뀐다.
- `next_picked`의 `parent_id`는 `kind=set`일 때만 있다. 단독 행동에 자기 id를 부모로 실으면 세트로 읽힌다.
- 재협상 시트가 열렸다는 사실은 따로 찍지 않는다. 답 이벤트가 열림을 함께 뜻하고, `choice=dismissed`는 바깥 탭·스와이프로 닫은 것이다. 시트 뒤의 맞바꿈은 이미 끝나 있어 어느 답도 `tasks`나 지금·다음을 쓰지 않는다.
- 재협상률은 `sent_back_count>=3`인 `now_card_swapped` 대비 `choice=split`인 `now_card_renegotiated`로 센다. 횟수는 그날 누적이고 답이 나오거나 시트가 큐 이탈로 스스로 닫히면 0으로 돌아가므로 같은 행동에 시트가 하루 여러 번 뜰 수 있다. 열림 조건은 3 이상이라(답 없이 프로세스가 죽으면 4·5에서 열린다) 분모도 `>=`로 센다.
- `home_view_changed`는 저장된 값으로 시작할 때 찍지 않고, 이미 선택된 칸을 다시 눌러 값이 그대로일 때도 찍지 않는다. 시작을 찍으면 매 진입이 전환으로 세어진다.
- 제목 원문은 어느 이벤트에도 싣지 않는다.
- 카드 뷰가 화면에 보인 시간은 재지 않는다. 사용은 완료·교환·고르기·전환 네 행동으로만 본다. "카드 뷰를 쓰는 사용자 비율"은 `task_list_viewed.view` 로 낸다(`home_view_changed` 가 시작을 찍지 않으므로 그쪽으로는 나오지 않는다). 오늘 0개인 진입은 두 뷰 어느 쪽도 그려지지 않아 `view` 가 비므로 분모에서 빠진다.
- `source`·`kind`·`to`·`view`의 맞춤 정의는 등록 시점 이후 수집분에만 붙는다([ga4-dimensions.md](ga4-dimensions.md)). 리포트를 공유할 때 유효 시작일을 함께 밝힌다.
