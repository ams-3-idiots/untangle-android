# :core:common — MVI base + 공유 유틸 (UI·데이터·도메인 없음)

전 모듈이 의존하는 leaf. 입주 기준은 하나 — **"도메인을 모르는가"**. 여러 모듈이 쓴다는 사실만으로는 부족하다: 도메인 어휘(값 enum 포함)를 여기 얹으면 이 leaf가 곧 공통 도메인 버킷이 되고 `core:ui`까지 도메인을 보게 된다. 여기 사는 것들의 공통점은 "무엇에 관한 값"이 아니라 "어떻게 표현·전달하는가"다.

## 여기 두는 것
| 자리 | 무엇 |
|---|---|
| `base/` | `BaseContract`(State·Intent·ReducerEvent·SideEffect 마커) + `BaseViewModel` |
| `time/Timestamps.kt` | DB `tasks` 시각 컬럼용 UTC ISO-8601 밀리초 포맷(`utcNowIsoMillis`·`Instant.toUtcIsoMillis`) |
| `time/LogicalDay.kt` | 하루 경계 = 자정(기기 시간대의 달력 날짜). **로컬 벽시계 축**(`planned_for`·`due_date`와 같은 축, UTC 스탬프와 다름). 알림을 켤 때 채우는 기본 시각 `defaultReminderTime`(다음 정각, 23시대는 23:59)와 할 일 시작 시각의 저장·전송 키 `LocalTime.toPlannedTimeKey`(`HH:mm`, 초 이하 버림 — 서버가 초를 422로 거절한다)도 여기 둔다. 날짜와 벽시계 시각 → 실제 시각은 `LocalDate.atWallClock(time, zone)` 하나이고(0시~23시 59분 모두 그 날짜 위), `atLogicalToday`가 이것에 위임한다 |
| `time/LocaleFormatting.kt` | 시각·날짜·시간 길이의 표시 서식(`formatClock`·`formatDate`·`formatDuration`·`appLocale`). 로케일은 호출자가 넘기고 서식은 ICU가 정한다 — 화면과 알림 본문이 같은 표기를 쓰도록 한 자리에 둔다 |
| `ui/UiText.kt` | 문구를 **해석하지 않고** 나르는 seam(`Res`/`Raw`·`uiText()`). `Raw`는 리소스가 없는 서버 문장 전용 |
| `result/RunCatchingCancellable.kt` | suspend 블록용 `runCatching` — 취소를 실패로 접지 않는다 |
| `coroutines/ApplicationScope.kt` | 프로세스 수명 `CoroutineScope`의 한정자. **바인딩은 여기 없고 `:app`의 `ApplicationModule`이 소유한다** — Hilt를 쓰지 않는 leaf라 `javax.inject`의 `@Qualifier`만 쓴다. `java.time.Clock`도 같은 `ApplicationModule`이 바인딩한다 |

국소 제약과 근거는 각 파일 KDoc에 있다(여기 옮겨 적지 않는다). 포맷·경계 불변식은 `src/test`의 `TimestampsTest`·`LogicalDayTest`·`LocaleFormattingTest`·`LocalizedDisplayTest`·`UiTextTest`·`BaseViewModelTest`가 고정한다.

### MVI 사용 규약 (피처가 지킬 것)
- 화면당 `XxxContract` **파일 1개**에 nested `State`/`Intent`/`Event`/`SideEffect`를 모아 구현한다.
- 상태 전이 선언은 `reduce` 한 곳, 변이 경로는 `dispatch(event)` 하나다. `uiState`를 직접 갱신하는 헬퍼(`updateState` 류)를 다시 만들지 않는다 — collector·코루틴마다 전이가 흩어진다.
- `sideEffect`는 `Channel.receiveAsFlow()`라 정확히 1회 소비된다.
- base엔 `@Inject`/`@HiltViewModel`이 없다 — 피처 서브클래스가 단다.

## 여기 두지 않는 것
- 도메인 타입 — **예외 없이 피처 `domain/` 소유**(값 enum도 마찬가지, 계약 §1.5).
- 일부 모듈만 쓰는 상수(법적 문서 URL `LegalLinks`·기기 설명 `DEVICE_INFO`) — 소비 모듈이 각자 선언하고, 맞춰야 할 사본은 그 자리 주석이 가리킨다.
- Compose·테마·컴포넌트 → `core:designsystem`/`core:ui`. 데이터 접근·DB·네트워크 → 피처 `data/`·`core:database`·`core:network`. 화면 전용 상태/인텐트 → 그 피처 `presentation/`.
- **`res/`** — 이 모듈은 리소스를 정의하지도 해석하지도 않는다(compose-free). `UiText.Res`가 나르는 id는 전부 소유 모듈(피처·core:ui/designsystem)의 것이고, 해석은 `core:ui`의 `asString()`/`resolve()`다.

## 의존성
- 내부 core 의존 **0**(leaf) — 다른 `:core:*`·`:feature:*`·`:app` 전부 금지.
- 외부: `kotlinx.coroutines.android` · `androidx.lifecycle.viewmodel` · `androidx.annotation`(`@StringRes`) · `javax.inject`(`@ApplicationScope`의 `@Qualifier`).
- 플러그인 `untangle.android.library`, namespace `com.untangle.core.common`.

## 소비처
- 화면이 있는 피처 전부가 `BaseViewModel`/`BaseContract`를 상속하고 `UiText`·`runCatchingCancellable`을 쓴다(화면 없는 `feature:notification`·`feature:widget`은 시각 유틸만 쓴다) — 공개 시그니처는 **안정성 최우선**, 표면은 필요 최소로.
- 시각 유틸은 피처 `data/repository/`·`presentation/`가 쓴다.
- `core:ui` — `UiText` 해석이 있는 곳. compose 의존은 전부 그쪽.
