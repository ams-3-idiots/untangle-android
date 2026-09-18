# 계획 실행·시간 예측 계측

## 확정 지표

| 구분 | 지표 | 계산 |
|---|---|---|
| 메인 | 당일 생성 대비 당일 완료율 | 당일 생성한 상위 작업 중 하루 종료 시 done인 고유 작업 수 / 당일 생성한 상위 작업 수 |
| 메인 | 사용자별 예상 시간 오차 변화 | 완료한 상위 작업별 abs(누적 집중 초 - 최초 시작 예상 분 × 60) / (최초 시작 예상 분 × 60). 동일 사용자의 초기 작업과 이후 작업 오차 중앙값 비교 |
| 보조 | 당일 생성·완료 개수 | 위 완료율의 분모·분자 |
| 보조 | 쪼개기 사용률 | 생성한 상위 작업 중 task_split_saved가 있는 고유 작업 비율 |
| 보조 | 쪼갠 작업 완료율 | 당일 생성한 상위 작업 중 하루 종료 전 쪼개기가 저장된 작업의 완료율 |
| 보조 | 예상·실제 기록 확보율 | 완료한 상위 작업 중 최초 시작 예상 > 0이고 집중 기록 합 > 0인 작업 비율 |
| 타이머 | 사용률 | 기간 내 상위 작업 생성 사용자 중 같은 기간 focus_session_started가 있는 사용자 비율 |
| 타이머 | 반복 사용률 | 첫 focus_session_started가 있는 사용자의 다음 달력 주(월~일) 재시작 비율. 관찰 기간이 끝난 코호트만 포함 |
| 타이머 | 실제 집중 시간 | focus_record_saved의 고유 record_id별 focused_seconds 합 |
| 알람 | 설정률 | 기간 내 상위 작업 생성 사용자 중 reminder_set 또는 reminder_updated가 있는 사용자 비율 |
| 알람 | 유효 예약 대비 게시율 | 예정 시각이 도래한 유효 예약 중 reminder_shown이 있는 예약 비율 |
| 알람 | 탭률 | 게시된 고유 reservation_id 중 reminder_opened가 있는 비율 |
| 알람 | 게시 후 실행 비율 | 게시 후 30분 이내 같은 task_id의 타이머 시작 또는 done 전이가 있는 예약 비율 |

시작률, 계획 재사용률, 예상 시간 초과 비율, 미완료 작업 집중 시간 비중, 알람 반복 설정률, 비교 화면 조회, 자기 신뢰 설문은 범위에서 제외한다.

## 분석 기준

- 초기 리포트의 하루는 Asia/Seoul 04:00~다음 날 04:00이다. 생성일은 이벤트 발생 시각 기준이며 planned_for나 마감일을 쓰지 않는다. 해외 사용자 분석은 해당 시간대 기준을 별도로 명시한다.
- 사용자 식별자와 task_id로 생성·상태·쪼개기를 연결한다. 사용자당 비율을 먼저 계산하고 사용자 간 분포를 본다. 생성이 없는 날은 0%로 넣지 않는다.
- parent_id가 없는 생성 이벤트만 메인 분모에 넣는다. 하위 작업을 별도로 합쳐 부모와 중복 계산하지 않는다.
- 상태 이벤트 횟수를 세지 않는다. 하루 종료 이전 마지막 전이로 완료 여부를 판정한다. 완료 취소는 반영하고, 다음 날의 자동 보관은 이전 날 완료 여부에 반영하지 않는다.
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

- 예상 시간 저장 필드는 estimatedMinutes(분), 기존 생성 이벤트 파라미터는 size_at_creation이다. 새 시작 이벤트의 estimated_minutes는 **작업 예상**, planned_seconds는 **해당 타이머 목표**다.
- 휴식은 집중 이벤트에서 제외한다. 시작 이벤트는 실제 기록 길이와 무관하게 세션이 시작되면 남긴다.
- 세션 종료는 세션을 닫을 때 남긴다. 포모 시간이 끝나도 완료 화면에 남아 있는 동안은 종료 이벤트를 기다린다. elapsed는 시간 만료, stopped는 닫기/초기화/작업 완료, replaced는 다음 세션 시작을 뜻한다.
- reservation_id는 `task_id:예정시각_epoch_millis`다. 같은 시각으로 재예약하면 같은 식별자를 사용한다. 예정 시각 이전 가장 마지막 예약/취소 이력으로 유효성을 판정한다. reminder_updated/cancelled의 previous_reservation_id도 기존 예약 무효화에 사용한다. 수정 후 새 시각은 reminder_scheduled가 있어야 유효 예약으로 센다.
- 앱 재시작·부팅 시 시스템 예약 이벤트는 같은 식별자로 다시 올 수 있다. raw eventCount를 분모로 사용하지 않는다. 설정률은 시스템 예약 이벤트가 아니라 사용자 저장 이벤트로 계산한다.
- 알람 브로드캐스트는 예약 시각을 extra로 보존한다. 현재 작업의 예약 시각과 다르면 게시·계측하지 않는다. 새 필드가 없는 구버전 예약도 무시하며 앱 실행/부팅 재동기화가 새 필드를 채운다.
- reminder_shown은 사람이 보았다는 증거가 아니다. 게시 API의 성공을 뜻하며 탭은 별도 관찰값이다. 구버전 알림에는 reservation_id가 없으므로 예약별 탭률에서 제외한다.

## 수집 한계와 GA 설정

- 기존 제품 규칙대로 **1분 미만 집중 구간은 저장되지 않는다**. 프로세스 강제 종료 시 아직 확정하지 않은 구간과 종료 이벤트도 보장되지 않는다. 집중 시간은 기록된 시간이지 작업 전체 소요시간의 보증이 아니다.
- 앱이 살아 있지 않을 때 취소된 예약 또는 SDK 전송 손실은 완전히 복구하지 않는다. DB와 Analytics 사이에 영속 전송 큐가 없으므로 exactly-once 전송을 보장하지 않는다.
- 최초 시작을 관측할 수 있도록 새 계측 버전 이후 생성한 작업을 분석한다. 과거 누락 이벤트를 소급 생성하지 않는다.
- 작업별 조인·최종 상태·사용자별 오차 중앙값은 BigQuery 같은 이벤트 단위 분석에서 계산한다. GA 기본 이벤트 횟수만 나눈 값으로 대체하지 않는다.
- GA 콘솔 맞춤 정의는 이 코드 변경으로 자동 등록되지 않는다. 추가 후보: mode/end_reason(측정기준), estimated_minutes/planned_seconds/focused_seconds/delay_seconds(측정항목). 기존 등록 여부를 확인하고 필요한 항목만 등록한다.
- task_id, root_task_id, session_id, record_id, reservation_id, 시각 값은 원시 분석용이다. 고유값이 많은 식별자를 GA 맞춤 측정기준으로 일괄 등록하지 않는다.
- 배포 후 DebugView에서 생성 → 타이머 시작 → 정지/재개 → 하위 완료 → 작업 완료와 알람 설정 → 변경 → 게시 → 탭을 확인한다. 이 문서는 콘솔 등록·실기기 수집 검증 완료를 뜻하지 않는다.
