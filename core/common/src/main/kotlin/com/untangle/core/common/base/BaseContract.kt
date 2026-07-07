package com.untangle.core.common.base

/**
 * MVI 계약의 뿌리. 피처는 자신의 화면 상태/인텐트/리듀서 이벤트/일회성 효과를 이 sealed 계층으로 구현한다.
 * (DPlay-Android의 base 계약을 이식 + AndroidArchi의 reducer 이벤트를 도입 — 외부 MVI 라이브러리 없이 우리가 직접 소유한다.)
 *
 * - [State]       : 화면을 그리는 immutable 스냅샷 (보통 data class).
 * - [Intent]      : 사용자/시스템이 유발하는 단발 입력 (보통 sealed interface).
 * - [ReducerEvent]: [BaseViewModel.reduce]에 입력되는 내부 상태-전이 이벤트 (보통 sealed interface).
 *   외부에서 직접 방출하지 않고 ViewModel이 인텐트/코루틴 결과를 이 이벤트로 변환해 `dispatch`한다.
 *   케이스는 "이미 일어난 사실"(과거형 — 예: HomeLoaded·SheetOpened)로 명명한다.
 * - [SideEffect]  : 한 번만 소비되는 일회성 효과 — 네비게이션·토스트·햅틱 등 (보통 sealed interface).
 */
sealed interface BaseContract {
    interface State : BaseContract

    interface Intent : BaseContract

    interface ReducerEvent : BaseContract

    interface SideEffect : BaseContract
}
