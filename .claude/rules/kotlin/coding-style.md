---
paths:
  - "**/*.kt"
  - "**/*.kts"
---

**포맷:** `kotlin.code.style=official`(`gradle.properties`) — ktlint·detekt는 미도입이라 자동 포맷터가 없다, 기존 코드 스타일에 맞춘다.

**null 안전:** `!!` 금지 — `?:`·`requireNotNull()`/`checkNotNull()`로 대체한다. 널이 실패가 아니면 nullable 반환을 그대로 둔다.

**불변성:** `val` 기본, `var`는 재할당이 꼭 필요할 때만. 상태는 `data class` + `state.copy()`로 갱신한다(MVI `reduce`, `patterns.md` 참조).

**sealed + exhaustive when:** 닫힌 값 집합(Intent·Event·SideEffect 등)은 `sealed interface`로 모델링하고, `when`은 `else` 없이 전 분기를 채운다(골든: `TodoViewModel.reduce`).

**네이밍:**
- 피처 Retrofit 인터페이스는 `<Feature>Service` — `*Api` 금지(예: `AccountService`, `TaskSyncService`; 어긴 곳은 되돌린다). 메서드는 `{동사}{리소스}`(HTTP 메서드와 일치: `getTodos`·`postTodo`).
- Repository를 받는 생성자 파라미터·필드는 타입 이름 그대로 쓴다(`taskRepository`·`todoRepository`) — `repo`·복수형 축약 금지. 한 클래스가 여럿을 받을 때 호출부에서 무엇을 통해 오는 데이터인지 바로 읽힌다.

**저장·전송 값:** enum으로 선언된 값 집합(`TaskStatus`·`HttpResponseStatus` 등)을 상수·숫자로 접지 않는다. "값 선언 위치를 옮겨라"와 "타입을 지워라"는 다른 요청이다.

**가시성:** 피처 impl은 진입점(`Route` 컴포저블, app이 부르는 entry 함수·오버레이 컴포저블)만 `public`, 나머지(Screen·ViewModel·UseCase·Repository·RemoteDataSource·service·DTO)는 전부 `internal`.

출처: affaan-m/ECC@e482e579 rules/kotlin/coding-style.md 형식 (MIT, 고지는 .claude/hooks/LICENSE-ECC)
