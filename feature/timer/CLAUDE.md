# :feature:timer — 집중 타이머

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 할 일 하나를 골라 정한 시간 동안 시간을 재고, **앱을 나가거나 화면을 꺼도 그 시간이 계속 흐르게** 한다. 그래서 화면이 닫혀도 사는 foreground service를 동반한다.
- **`feature:todo`를 모른다.** 타이머가 필요로 하는 것은 할 일 제목, 하위 작업 목록, 각 하위 작업의 체크 여부 셋뿐이고 전부 `tasks` 컬럼에 있다. `Todo`는 메모와 알림 시각까지 들고 있어 필요보다 넓고, 그 넓은 모델을 공유하면 todo의 편집 관심사가 타이머로 새어 들어온다. `feature:notification`이 이미 같은 방식으로 `tasks`를 읽는다.
- `app → feature:timer → core:database · core:common · core:designsystem · core:ui · core:navigation · core:analytics`. 진입점은 `timerEntry()`(Nav3 목적지)와 `TimerSessionRestore`(앱 시작 시 복원) 둘이다.
- **`feature:todo`에는 타이머를 여는 경로 키만 남는다.** 수정 시트의 '작업 시작'은 `core:navigation`의 `TimerRoute`로만 타이머를 연다 — 역방향 의존을 허용하면 두 모듈이 서로를 참조한다.

## 여기 두는 것
- `timerEntry()`(**public** — Nav3 진입점) · `TimerSessionRestore`(**public** — `app`이 부르는 복원 진입점). 나머지 심볼은 전부 `internal`.
- `domain/model/TimerSession` — 종료 시각을 **단조 축**(`SystemClock.elapsedRealtime()`)으로 드는 세션. 남은 시간은 `remainingMillis(nowElapsed)`로 **역산**하고 매 초 빼지 않는다(틱을 놓쳐도 다음 틱에서 값이 맞는다). 정지 구간을 따로 누적하지 않는다 — `endsAtElapsed`와 `pausedAtElapsed` 두 값이면 남은 시간과 재개 후 종료 시각이 모두 나온다. `domain/`은 `core:common`을 의존하지 않는다(계약 §1.7).
- `domain/model/TimerPhase`·`phase(nowElapsed)` — 준비·진행·정지·완료·휴식 다섯 상태를 세션 값에서 **파생**한다. 상태를 필드로 들지 않는 것은 `mode`·`pausedAtElapsed`·남은 시간에서 전부 나오기 때문이고, 화면과 알림이 이 한 함수를 함께 보므로 한쪽에만 있는 상태가 생기지 않는다(#404 R3).
- `domain/model/TimerTask`·`TimerSubtask` — `TaskEntity`에서 **제목과 하위 작업의 체크 여부까지만** 옮긴 모델. 메모와 알림 시각은 옮기지 않는다.
- `data/TimerSessionHolder`(`@Singleton`) — **세션 상태의 소유자.** 세션의 사본은 프로세스에 하나뿐이고 서비스가 쓰며 화면이 읽는다. 서비스 인스턴스가 재생성되어도 이 값은 남으므로 **서비스는 세션 수명의 앵커이지 상태의 소유자가 아니다**(#403 U8 — `bindService`/`Binder` 대신 프로세스 범위 싱글턴을 고른 결정).
- `data/repository/TimerSessionStore` — 세션의 Room 왕복. **단조 축 ↔ 벽시계 축 환산이 사는 유일한 자리**(아래 "세션의 영속과 복원").
- `data/repository/TimerTaskRepository` — `TaskDao`로 할 일과 하위 작업을 읽어 `TimerTask`로 매핑. `TaskDao`에 부모 단건 관찰 쿼리가 없어 `observeTask`가 하위 작업 스트림에 부모 재읽기를 얹는다(Room 무효화가 테이블 단위라 제목만 바뀌어도 다시 방출된다).
- `presentation/TimerContract`·`TimerViewModel` — **화면이 보는 값은 전부 `State`에서 파생한다**(`phase`·`remainingMillis`·`orderedSubtasks`). 계산해 둔 값을 필드로 들면 세션과 갈린다. ViewModel은 **세션을 자기 필드로 들지 않고 시계도 읽지 않는다**(#404 D4) — 홀더의 두 스트림을 구독하고 입력은 `TimerCommands`로 낸다. 할 일 id는 화면이 `Intent.Enter`로 한 번 넘긴다. 초기화·추가 집중·휴식 끝내기는 한 Intent(`BackToReady`)다 — 셋 다 세션을 버리고 준비로 가며 고른 길이는 남는다.
- 하위 작업의 정렬은 **이 세션 동안 기억한 체크 순서**다 — 완료는 미완료 아래, 완료끼리는 나중에 체크한 것이 위. 세션 전부터 완료였던 항목은 순서가 없어 맨 아래다(저장된 완료 시각으로 바꾸는 일은 #402).
- `service/TimerService`(`@AndroidEntryPoint`) — 세션이 시작될 때 foreground로 올라가고 버려질 때 내려간다. 명령은 `Intent` 액션으로 받고 1초마다 알림의 남은 시간을 갱신하며 그 틱이 홀더의 `nowElapsed`를 민다. **포모는 남은 시간이 0에 닿아도 내려가지 않는다** — 완료 화면의 네 갈래를 기다려야 해서 세션을 홀더에 둔 채 알림만 완료 문구로 바꾼다. 휴식만 스스로 정리한다.
- `service/TimerCommands` — 화면·알림이 서비스로 들어가는 주입 가능한 통로. **세션을 바꾸는 통로가 서비스 하나여야 두 표면이 갈리지 않는다.** `Context`를 여기 가둬 ViewModel이 들지 않게 한다(들면 유닛 테스트에서 그 경로를 부를 수 없다).
- `service/TimerServiceCommands` — 액션 상수와 인텐트 헬퍼. 알림도 이 헬퍼로 같은 인텐트를 만든다.
- `notification/TimerNotifier` — 채널(`timer_session`, `IMPORTANCE_LOW`)·알림 구성·액션 `PendingIntent`·`formatRemaining`(`MM:SS` 변환 — 알림과 화면이 같은 형식을 써야 해 한 자리에 둔다). 채널은 이 클래스가 만들어질 때 함께 만든다(멱등이라 밖에 초기화 지점을 두면 그 호출 순서가 계약이 된다). 화면과 같은 `TimerPhase`를 보고 그리며 **시간이 흐르지 않는 상태(완료·휴식)에는 액션 버튼을 붙이지 않는다** — 누를 것이 없고 다음 갈래는 화면이 묻는다. 알림 small icon은 `core:designsystem`의 `ic_untangle_time`을 쓴다.
- `res/values/strings.xml` — `timer_` 접두(접근성 라벨은 `timer_cd_`).
- 매니페스트: `FOREGROUND_SERVICE`·`FOREGROUND_SERVICE_SPECIAL_USE` + `TimerService` 선언(`specialUse` + 사유 프로퍼티).

## 세션의 영속과 복원 (#403 R5)
- 세션은 `timer_session` 테이블의 **단일 행**으로 남는다(`id`는 항상 1). 세션이 끝나거나 버려질 때 행을 지운다 — 두 행이 생기면 어느 쪽이 진행 중인지 판정할 수 없다.
- **디스크에는 벽시계 축으로만 쓴다**(UTC ISO-8601 밀리초, `tasks`의 시각 컬럼과 같은 형식). 단조 축 값은 재부팅을 넘기지 못하므로 저장해도 의미가 없다.
- **프로세스 안의 계산은 단조 축으로만 한다.** 두 축이 만나는 자리는 `TimerSessionStore`의 저장과 복원 두 지점뿐이다. 두 축은 같은 속도로 흐르고 원점만 다르므로, 같은 순간을 각 축에서 읽은 값을 원점 쌍으로 삼아 한 축의 차이를 다른 축에 옮긴다.
- 복원할 때 **정지 중이던 세션은 정지 시점을 기준으로** 남은 시간을 되살린다 — 앱이 꺼져 있던 구간이 세션을 갉아먹지 않는다. 진행 중이던 세션은 지금의 벽시계가 기준이다.
- **복원은 앱을 다시 여는 시점에만 한다**(`MainActivity.onCreate` → `TimerSessionRestore.restore()`). `BOOT_COMPLETED` 수신자는 두지 않는다: 백그라운드에서 foreground service를 올리는 예외 경로를 따로 다뤄야 하고, 꺼져 있던 사이에 이미 끝난 세션이 되살아나는 어색함도 생긴다.
- **세션 id는 복원을 넘어 유지한다** — `TimerSessionStore.restore`는 저장된 id를 그대로 돌려주고 새로 발급하지 않는다. 집중 구간 기록(#402)은 한 세션이 여러 행으로 쪼개지므로, 프로세스 죽음을 사이에 두고 id가 갈리면 같은 세션의 구간들이 두 세션으로 보인다. 정한 시간(`plannedMillis`)도 같은 이유로 세션이 처음부터 들고 있다 — 나중에 소급해 채울 수 없다. 도메인은 밀리초, 디스크는 초이며 환산은 이 store 한 곳에서만 한다.
- 종료 시각이 이미 지난 행은 복원하지 않고 지운다. 되살릴 할 일이 사라졌으면 제목을 댈 수 없어 세션도 버린다.

## 여기 두지 않는 것
- **`POST_NOTIFICATIONS` 선언과 요청 UI** → `app`이 갖는다. 이 권한이 거부된 상태에서도 **세션은 정상으로 시작하고 돈다** — 알림만 뜨지 않는다. 권한이 없다고 타이머를 막으면 사용자가 할 일을 시작할 수 없다.
- **할 일 알림 채널** → `feature:notification`의 `task_reminder`. 이 모듈은 자기 채널(`timer_session`)을 만든다 — 할 일 알림과 타이머 알림은 사용자가 끄고 켜는 축이 다르다.
- **할 일의 저장·수정** → `feature:todo`. 이 모듈이 `tasks`에 쓰는 것은 **상태 하나**뿐이다(하위 작업 체크·할 일 완료). 제목·메모·알림 시각의 편집은 열지 않는다.
- **집중한 시간의 기록** → 아직 없다. `focus_records`와 누적 컬럼은 #402가 맡는다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.feature`(→ `untangle.android.library.compose` + `untangle.android.hilt`). 화면이 있으므로 `feature:notification`과 달리 feature 플러그인을 쓴다.
- 명시 선언은 `core:database` 하나 — 나머지 다섯(`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`)은 convention plugin이 붙인다.
- 금지: 모든 `feature:*`·`app`.

## 관례
- **`service/`와 `notification/`은 `presentation/`·`data/`·`domain/`의 형제다** — foreground service도 알림도 화면·데이터 계층·도메인 어디에도 맞지 않는 플랫폼 표면이라, 셋 중 하나에 넣으면 그 계층의 뜻이 흐려진다. 알림을 `service/` 안에 두지 않는 것은 그것이 서비스의 부품이 아니라 **서비스와 나란한 또 하나의 출력 표면**이기 때문이다(화면도 `formatRemaining`을 같이 쓴다). `data/di/`는 두지 않는다 — 생성자 주입만으로 Hilt가 전부 제공해 `@Module`이 필요 없다.
- **공개 표면은 최소** — `timerEntry`(Nav3 진입점)와 `TimerSessionRestore`(app이 부르는 복원 진입점) 둘만 `public`이고 후자는 생성자가 `internal`이라 주입으로만 얻는다. 스펙의 "진입점 Route만 public"에서 하나 늘어난 것은 세션을 Room에 남기기로 하면서(U9) 복원을 부르는 자리가 `app`이 됐기 때문이다.
- **세션을 바꾸는 통로는 서비스 하나** — 화면과 알림이 같은 액션 인텐트로 들어온다. 어느 한쪽이 홀더를 직접 고치면 두 표면이 갈린다.
- **초기화·추가 집중·휴식 끝내기·완료하지 않고 끝내기는 같은 액션**(`ACTION_FINISH`)이다 — 서비스 입장에서 넷 다 "세션을 버리고 내려간다"로 같고, 갈라지는 것은 화면이 그다음 무엇을 그리느냐뿐이다.
- **승격은 `onStartCommand` 진입 지점에서 한 번**(`promote()`) — 진입이 `TimerCommands`·알림 액션(`getForegroundService`) 전부 `startForegroundService`라, **어느 분기로 끝나든** 한 번은 `startForeground`를 불러야 한다. 한 번도 승격하지 않은 채 `stopSelf()`하면 시스템이 `ForegroundServiceDidNotStartInTimeException`으로 앱을 죽인다 — 제한 시간을 기다리는 것이 아니라 **내려가는 그 자리에서** 죽이므로 "금방 끝나니 괜찮다"가 통하지 않는다(에뮬레이터 API 34 실측: 세션이 없는 상태로 알림 액션이 들어오면 시작 0.5초 만에 죽는다). 승격을 각 종료 경로에 두지 않고 진입에 둔 것은 새 종료 경로가 생겨도 규칙이 저절로 지켜지게 하기 위해서다. 제한 시간은 기기·버전·`DeviceConfig`마다 달라 코드나 문서에 숫자로 박지 않는다(플랫폼 문서도 "ANR 간격에 준하는 시간"이라고만 한다).
- **승격에 쓰는 알림은 그 시점에 아는 값으로 만든다** — 진입 지점은 이 호출이 어느 분기로 끝날지 모른다. 제목과 남은 시간은 뒤따르는 `applySession`의 갱신이 채우고, 곧바로 내려가는 경로에서는 `dismiss`가 거둔다.
- **세션을 끝낼 때는 `store.clear()`가 끝난 뒤 `stopSelf()`** — 순서가 바뀌면 `onDestroy`의 `scope.cancel()`이 지우기를 취소한다.
- **알림 액션 `PendingIntent`는 `getForegroundService`** — 서비스가 이미 내려간 뒤의 탭이 백그라운드 시작 제한에 걸리지 않게 한다. 그 경로에서 세션이 없으면 알림만 내리고 **저장된 행은 건드리지 않는다**(복원 전일 수 있다).
- **서비스 유형은 `specialUse`** — `shortService`는 3분 제한이 있어 최대 180분인 포모를 담지 못하고, 나머지 유형은 이 용도와 뜻이 맞지 않는다. Play Console의 유형 심사는 프로덕션 트랙 제출 시점의 별도 항목이다. 사유를 싣는 property 이름은 `PackageManager.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`의 값(`android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`)과 **정확히 같아야** 한다 — 값은 자유 형식이지만 키가 다르면 플랫폼이 그 문자열을 읽지 못한다.
- **여는 Activity는 FQCN 문자열**(`com.untangle.app.MainActivity`) — 이 모듈은 `app`을 의존할 수 없다. Activity 리네임 시 동반 수정 대상이다.
- 남은 시간 표시는 `MM:SS`이며 60분을 넘어도 시간 단위로 올리지 않는다. 마지막 1초가 `00:00`으로 보이지 않도록 올림한다.

## 관련 모듈
- `:core:database` — `TimerSessionDao`/`TimerSessionEntity`(세션 영속)와 `TaskDao`/`TaskEntity`(할 일 읽기)의 정의처.
- `:core:navigation` — `TimerRoute(taskId)`의 정의처. `feature:todo`가 이 키로 타이머를 연다.
- `:app` — `entryProvider`에 `timerEntry()`를 얹고, `MainActivity.onCreate`가 `TimerSessionRestore.restore()`를 부른다.
- `:feature:todo` — `tasks`를 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).
- `:feature:notification` — 같은 `tasks`를 읽는 다른 화면 없는 소비자. 채널과 알림은 서로 별개다.
