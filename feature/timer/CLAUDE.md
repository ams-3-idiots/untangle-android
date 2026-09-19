# :feature:timer — 집중 타이머

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈에만 있는 제약을 적는다.

## 역할
할 일 하나를 골라 정한 시간 동안(포모) 또는 제한 없이(스톱워치) 시간을 재고, **앱을 나가거나 화면을 꺼도 계속 흐르게** 한다 — 그래서 화면이 닫혀도 사는 foreground service를 동반한다.

- **`feature:todo`를 모른다.** 필요한 것은 제목·하위 작업·체크 여부뿐이고 전부 `tasks` 컬럼에 있다. `Todo`는 메모·알림 시각까지 들어 필요보다 넓고, 공유하면 todo의 편집 관심사가 타이머로 새어 들어온다.
- **역방향 의존도 없다.** `feature:todo`의 '작업 시작'은 `core:navigation`의 `TimerRoute`로만 타이머를 연다.
- 진입점은 `timerEntry()`(Nav3) 하나이고 나머지 심볼은 전부 `internal`.

## 여기 두는 것

### domain/
- `TimerSession` — 기준점을 **단조 축**(`SystemClock.elapsedRealtime()`)으로 들고 흐른 시간을 매 초 더하지 않고 기준점에서 **역산**한다(틱을 놓쳐도 다음 틱에서 값이 맞는다). **기준점 하나가 두 모드를 담고 방향만 갈린다** — 끝이 정해진 세션(포모·휴식)에는 끝나는 시각, 스톱워치에는 시작한 시각이며, 재개가 그 값을 멈춰 있던 만큼 뒤로 미는 계산이 두 모드에서 똑같이 옳다. **끝이 정해졌는지는 `plannedMillis`가 답한다 — 스톱워치는 `null`**이고, 그 값 하나가 완료 전이의 유무(`phase`)와 표시 숫자의 방향(`displaySeconds`)을 함께 가른다. 타이머가 도는 데 필요한 값만 들고 기록에 들어갈 값은 `FocusSegment`가 갖는다. `domain/`은 `core:common`을 의존하지 않는다(계약 §1.7).
- `FocusSegment` — 흐르고 있는 집중 구간. 세션에 `segment: FocusSegment?`로 얹히고 **`null`이 "남길 구간이 없다"는 뜻**이다 — 휴식 세션이 그렇게 만들어져 "휴식은 기록하지 않는다"가 런타임 분기가 아니라 타입으로 표현된다. **정지 시각은 담지 않는다** — 그것은 타이머 축이고 구간은 `pausedSince`로 자기 창만 잘라서 본다(같은 정지가 두 구간을 깎지 않게 하는 유일한 장치).
- 구간 계산은 두 파일로 갈린다: `FocusSegment`가 창 안의 초를, `TimerSession.segmentRecord`·`segmentConfirmedAt`이 **두 축을 합치는 조립**을 갖는다(모드와 정한 시간이 세션에만 있어 구간이 스스로 기록을 만들 수 없다). 확정 지점은 하위 작업 체크와 세션 종료 둘뿐. 서비스가 아니라 도메인에 두는 것은 이 판정이 유닛 테스트로 잡혀야 해서다(`TimerSessionTest`).
- `TimerPhase`·`phase(nowElapsed)` — 준비·진행·정지·완료·휴식을 세션 값에서 **파생**한다(필드로 들지 않는다). 화면과 알림이 이 한 함수를 함께 보므로 한쪽에만 있는 상태가 생기지 않는다.
- `Task`·`Subtask` — `TaskEntity`에서 타이머가 읽는 만큼만 옮긴 모델(메모·알림 시각은 없다). `Task.estimatedMinutes`는 계측이 시작 시 예상값을 찍으려고만 읽는다 — 타이머 목표 시간과 작업 예상 시간은 별개다.
- `FocusRecord` — 행 id와 생성 시각은 담지 않는다(저장하는 쪽이 만든다).

### data/
- `local/SessionLocalDataSource`(`@Singleton`) — **세션 상태의 소유자.** 세션의 사본은 프로세스에 하나뿐이고 서비스가 쓰며 화면이 읽는다. 서비스 인스턴스가 재생성되어도 이 값은 남으므로 **서비스는 세션 수명의 앵커이지 상태의 소유자가 아니다.**
- `repository/SessionRepository` — `local`을 감싸 두 스트림(`session`·`nowElapsed`)과 쓰기를 내는 얇은 위임. 화면과 서비스가 보는 것은 이쪽뿐이다.
- `repository/TaskRepository` — `TaskDao`로 읽어 `Task`로 매핑. `observeTask`는 하위 작업 스트림에 부모 재읽기를 얹는다 — `TaskDao`에 부모 단건 관찰 쿼리가 없고, Room 무효화가 테이블 단위라 부모 제목만 바뀌어도 이 스트림이 다시 방출된다. `setStatus`는 상태와 **완료 시각을 함께** 쓴다(완료를 풀면 `null`) — 시각을 만드는 것은 데이터 층 책임이라 화면·ViewModel은 `isDone`만 넘긴다. 누적 집중 시간은 건드리지 않는다(이미 집중한 시간은 완료를 푼다고 사라지지 않는다).
- `repository/FocusRecordRepository` — `TransactionRunner`로 **한 트랜잭션**에 구간 행 삽입 + 귀속 대상(`taskId`) 누적 + `rootTaskId`가 다르면 부모 누적까지 쓴다(한쪽만 쓰이면 화면이 보는 누적과 이력이 갈린다). `TimerMode.BREAK`는 저장할 `mode` 값이 없다(휴식은 구간을 만들지 않는다).
- `data/di/`는 두지 않는다 — 생성자 주입만으로 Hilt가 전부 제공해 `@Module`이 필요 없다.

### presentation/
- **화면이 보는 값은 전부 `State`에서 파생한다**(`phase`·`displaySeconds`·`elapsedFraction`·`orderedSubtasks`). 계산해 둔 값을 필드로 들면 세션과 갈린다. ViewModel은 **세션을 자기 필드로 들지 않고 시계도 읽지 않는다** — `SessionRepository`의 두 스트림을 구독하고 입력은 `TimerCommands`로 낸다.
- **준비 상태에서 고른 모드는 `State.mode`가 들고** 세션이 생기면 그 값이 세션에 실린다 — 타이머는 언제나 포모로 열리고 직전 모드를 기억하지 않는다. 초기화·추가 집중·휴식 끝내기는 한 Intent(`BackToReady`)다 — 셋 다 세션을 버리고 준비로 가며 고른 길이와 모드는 남는다.
- `TimerScreen`이 다섯 상태를 나누어 그린다. **독립해 그려지는 단위만 `component/`에 두고 화면 조립(상태 분기·세로 배치)은 `TimerScreen`에 남는다.** `TimerModePicker`와 초기화 확인 대화상자는 `core:designsystem`에 대응이 없어(분절 선택 컴포넌트 없음 · `UntangleDialog`는 Figma `Dialog/Reset`의 버튼 구획을 낼 수 없다) 이 화면이 직접 든다 — 소비처가 하나뿐이라 core로 올리지 않는다. 휠 본체는 `UntangleWheelPicker`를 쓰되 **링 안에서는 가장자리 페이드를 끈다**(가장자리를 덮으면 링 테두리가 끊겨 보인다).
- **화면이 읽는 시각 변환은 presentation이 한다** — 끝나는 시각은 `core:common`의 `toWallClockTime()`으로 만들고, 정한 시간을 시작 시각에 더하지 않고 **남은 시간에서 역산한다**(정지로 밀린 종료 시각이 그래야 반영된다). **정지 상태에는 끝나는 시각을 붙이지 않는다**(멈춰 있는 동안 그 값이 계속 달라진다). 준비 상태에는 세션 틱이 없어 '지금'을 밀어 줄 분 단위 틱을 화면이 돌린다.
- 하위 작업 정렬 축은 **저장된 완료 시각**(`tasks.completed_at`) — 완료는 미완료 아래, 완료끼리는 나중에 완료한 것이 위, 시각이 없는 행은 맨 아래. `feature:todo`의 홈 목록·수정 시트도 같은 기준이다.

### service/ · notification/
- **`service/`와 `notification/`은 `presentation/`·`data/`·`domain/`의 형제다** — 어느 계층에도 맞지 않는 플랫폼 표면이라 셋 중 하나에 넣으면 그 계층의 뜻이 흐려진다. 알림을 `service/` 안에 두지 않는 것은 그것이 서비스의 부품이 아니라 **서비스와 나란한 또 하나의 출력 표면**이기 때문이다(화면도 `formatClock`을 같이 쓴다).
- `TimerService`(`@AndroidEntryPoint`) — 세션이 시작될 때 foreground로 올라가고 버려질 때 내려간다. 명령은 `Intent` 액션으로 받고 1초 틱이 알림 숫자를 갱신하며 `SessionRepository.nowElapsed`를 민다. **포모는 남은 시간이 0에 닿아도 내려가지 않는다** — 완료 화면의 갈래를 기다려야 해 세션을 남겨 둔 채 알림 문구만 바꾼다. 휴식만 스스로 정리하고, **끝이 정해지지 않은 세션에는 0에 닿는 지점이 아예 없다.**
- `TimerCommands`(화면·알림이 서비스로 들어가는 주입 가능한 통로) · `TimerServiceCommands`(액션 상수·인텐트 헬퍼 — 알림도 이 헬퍼로 같은 인텐트를 만든다). `Context`를 여기 가둬 ViewModel이 들지 않게 한다 — 들면 유닛 테스트에서 그 경로를 부를 수 없다.
- `TimerNotifier` — 채널(`timer_session`, `IMPORTANCE_LOW`)은 이 클래스가 만들어질 때 함께 만든다(멱등이라 밖에 초기화 지점을 두면 그 호출 순서가 계약이 된다). 화면과 같은 `TimerPhase`를 보고 그리며 **시간이 흐르지 않는 상태(완료·휴식)에는 액션 버튼을 붙이지 않는다**(누를 것이 없고 다음 갈래는 화면이 묻는다). `formatClock`은 초를 `MM:SS`로 적기만 한다 — 방향은 `displaySeconds`가 이미 정했다.
- 매니페스트: `FOREGROUND_SERVICE`·`FOREGROUND_SERVICE_SPECIAL_USE` + `TimerService` 선언(`specialUse` + 사유 프로퍼티).

### 그 밖
- `res/values/strings.xml` — `timer_` 접두(접근성 라벨 `timer_cd_`). 집중 시간 표기(`timer_focus_minutes`·`timer_focus_hours`)는 `feature:todo`의 같은 표기와 **값이 겹치지만 각자 소유한다** — 집중 시간을 어떻게 적는지가 피처의 표시 정책이라 환산까지 모듈이 갖는다.
- `presentation/component/FocusLabel` — 누적 집중 초를 배지 문구로. 완료한 하위 작업 행에만 붙고 누적이 1분에 못 미치면 아무것도 그리지 않는다(타이머 없이 체크만 한 하위 작업).

## 여기 두지 않는 것
- **`POST_NOTIFICATIONS` 선언과 요청 UI** → `app`. 이 권한이 거부된 상태에서도 **세션은 정상으로 시작하고 돈다**(알림만 뜨지 않는다) — 권한으로 타이머를 막으면 사용자가 할 일을 시작할 수 없다.
- **할 일 알림 채널** → `feature:notification`의 `task_reminder`. 사용자가 끄고 켜는 축이 달라 이 모듈은 자기 채널(`timer_session`)을 만든다.
- **할 일의 저장·수정** → `feature:todo`. 이 모듈이 `tasks`에 쓰는 것은 **상태(+완료 시각)와 누적 집중 초**뿐이고 제목·메모·알림 시각의 편집은 열지 않는다.
- **집중 기록의 조회·통계** → 아직 없다. `focus_records`에 **쓰기만** 한다(`FocusRecordDao.getByTask`는 소비처 없음).

## 의존성
- plugins: `untangle.android.feature`. 화면이 있으므로 `feature:notification`과 달리 feature 플러그인을 쓴다.
- 명시 선언은 `core:database` 하나 — `core:common`·`designsystem`·`ui`·`navigation`·`analytics`는 convention plugin이 붙인다.
- 금지: 모든 `feature:*`·`app`.

## 관례
- **공개 표면은 `timerEntry`(Nav3 진입점) 하나.**
- **세션은 프로세스 수명 동안 `data/local/SessionLocalDataSource`에만 산다 — 디스크에 남기지 않는다.** foreground service는 잘 죽지 않고, 실제로 죽는 가장 흔한 경우는 사용자가 앱을 밀어 없앤 것이라 되살리면 껐는데 다시 켜지는 동작이 된다. 그래서 프로세스 안의 계산은 전부 단조 축이면 되고 벽시계 축과의 환산도 필요 없다.
- **`data/local/`은 사용자의 정보가 저장되고 조회되는 자리다** — 그것이 있으면 `presentation/`도 `service/`도 `data/repository/`를 거쳐 닿고 보관 클래스를 직접 주입받지 않는다(`SessionRepository`↔`SessionLocalDataSource`는 `TaskRepository`↔`TaskDao`와 같은 모양).
- **세션의 수명을 바꾸는 통로는 서비스 하나** — 시작·정지·재개·종료는 알림에도 있는 조작이라 화면과 알림이 같은 액션 인텐트로 들어온다. 어느 한쪽이 `SessionRepository`로 직접 내리거나 멈추면 두 표면이 갈린다. **수명이 아닌 변경은 이 규칙 밖이다** — 구간 확정은 화면에만 있는 조작이라 ViewModel이 `SessionRepository`로 직접 쓴다.
- **구간을 확정하는 자리는 그 조작이 일어나는 층이다** — 하위 작업 체크와 사용자의 세션 종료는 ViewModel이 `FocusRecordRepository`로 저장하고(체크를 쓰는 `TaskRepository` 호출과 같은 자리라야 한 행동의 두 저장이 갈리지 않는다), **화면 없이 일어나는** 포모 시간 종료만 서비스가 맡는다. 그 지점이 확정 지점을 옮기므로 뒤이어 완료 화면에서 무엇을 눌러도 남은 구간은 1분 미만이다 — 중복 저장을 막는 별도 표시를 두지 않는다.
- **세션을 내리는 세 길(끝내기·할 일 완료·초기화)은 모두 마지막 구간을 남긴다** — 저장하지 않는 예외가 없다. 남길 것이 없는 경우는 따로 판정하지 않아도 걸러진다(휴식은 `segment`가 `null`, 포모 시간 종료 뒤의 구간은 1분 미만). **초기화는 흐른 시간이 얼마든 확인을 묻고**(경과로 판정하지 않는다 — 저장 판정의 축은 마지막 구간이라 경과와 어긋난다) 그 문구가 "1분 미만은 기록되지 않습니다"로 남지 않는 경우를 함께 알린다.
- **ViewModel이 쓰는 단조 시각은 틱이 실어 보낸 값이다** — `SystemClock`을 부를 자리가 아니고(유닛 테스트에서 돌지 않는다), 확정 지점도 같은 값으로 옮기므로 틱 간격만큼의 오차는 다음 구간이 이어받아 합이 보존된다.
- **`SessionRepository.withSessionLock`이 `SessionLocalDataSource`의 mutex를 공유한다** — 서비스 명령·자동 구간 확정·화면 구간 확정이 같은 잠금으로 저장과 세션 이동을 직렬화해 한 구간의 중복 저장을 막는다.
- **승격은 `onStartCommand` 진입 지점에서 한 번**(`enterForeground()`) — 진입이 `TimerCommands`든 알림 액션이든 전부 `startForegroundService`라 **어느 분기로 끝나든** 한 번은 `startForeground`를 불러야 한다. 한 번도 승격하지 않은 채 `stopSelf()`하면 시스템이 `ForegroundServiceDidNotStartInTimeException`으로, 제한 시간을 기다리는 것이 아니라 **내려가는 그 자리에서** 앱을 죽인다(에뮬레이터 API 34 실측: 세션이 없는 상태로 알림 액션이 들어오면 시작 0.5초 만에 죽는다 — "금방 끝나니 괜찮다"가 통하지 않는다). 각 종료 경로가 아니라 진입에 둔 것은 새 종료 경로가 생겨도 규칙이 저절로 지켜지게 하기 위해서다. 제한 시간은 기기·버전·`DeviceConfig`마다 달라 코드나 문서에 숫자로 박지 않는다.
- **알림 액션 `PendingIntent`는 `getForegroundService`** — 서비스가 이미 내려간 뒤의 탭이 백그라운드 시작 제한에 걸리지 않게 한다. 그 경로에서 세션이 없으면 알림만 내린다.
- **서비스 유형은 `specialUse`** — `shortService`는 3분 제한이 있어 최대 180분인 포모를 담지 못하고 나머지 유형은 이 용도와 뜻이 맞지 않는다. 사유를 싣는 property 이름은 `PackageManager.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`의 값과 **정확히 같아야** 한다(값은 자유 형식이지만 키가 다르면 플랫폼이 그 문자열을 읽지 못한다). Play Console의 유형 심사는 프로덕션 트랙 제출 시점의 별도 항목이다.
- **여는 Activity는 FQCN 문자열**(`com.untangle.app.MainActivity`) — 이 모듈은 `app`을 의존할 수 없다. Activity 리네임 시 동반 수정 대상이다.
- 표시 숫자는 두 모드 모두 `MM:SS`이며 60분을 넘어도 시간 단위로 올리지 않는다. **반올림 방향은 `displaySeconds`가 정한다** — 남은 시간은 올리고(마지막 1초가 `00:00`으로 보이면 아직 남은 시간을 끝난 것으로 읽는다) 흐른 시간은 내린다(시작하자마자 `00:01`이 되지 않는다).
- **계측은 서비스와 Repository가 찍는다 — 저장소 전역 규율("계측 호출은 ViewModel만")의 명시적 예외다.** 서비스가 세션 시작/종료를, 저장 Repository가 성공한 구간·상태 변경을 기록한다(화면 수명과 별개인 서비스 기록, DB 성공 여부가 기준이라 ViewModel에만 배선하지 않는다). 이벤트는 `TimerAnalytics.kt`가 소유하고 계산 계약·한계는 `docs/analytics/planning-metrics.md`.

## 관련 모듈
- `:core:database` — `TaskDao`/`TaskEntity`(할 일 읽기·상태/누적 쓰기)·`FocusRecordDao`/`FocusRecordEntity`·`TransactionRunner`(두 쓰기를 묶는 seam)의 정의처.
- `:core:navigation` — `TimerRoute(taskId)`의 정의처. `feature:todo`가 이 키로 타이머를 연다.
- `:app` — `entryProvider`에 `timerEntry()`를 얹는다.
- `:feature:todo` — 같은 `tasks`를 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).
- `:feature:notification` — 같은 `tasks`를 읽는 다른 화면 없는 소비자. 채널과 알림은 서로 별개다.
