package com.untangle.core.common.base

/**
 * MVI 계약의 뿌리. 피처는 화면당 단일 XxxContract로 이 넷을 중첩 구현한다.
 *
 * - [State]       : 화면을 그리는 immutable 스냅샷.
 * - [Intent]      : 사용자/시스템이 유발하는 단발 입력.
 * - [ReducerEvent]: [BaseViewModel.reduce]의 입력. 외부에서 직접 방출하지 않고 ViewModel이
 *   인텐트/코루틴 결과를 변환해 `dispatch`하며, 케이스는 "이미 일어난 사실"(과거형)로 명명한다.
 * - [SideEffect]  : 한 번만 소비되는 일회성 효과 — 네비게이션·토스트·햅틱 등.
 */
sealed interface BaseContract {
    interface State : BaseContract

    interface Intent : BaseContract

    interface ReducerEvent : BaseContract

    interface SideEffect : BaseContract
}
