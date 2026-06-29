package com.untangle.core.common.mvi

/**
 * MVI marker interfaces. 피처는 자신의 화면 상태/인텐트/효과를 이 타입들로 구현한다.
 *
 * - [UiState]  : 화면을 그리는 데 필요한 immutable 스냅샷 (보통 data class).
 * - [UiIntent] : 사용자/시스템이 유발하는 단발 입력 (보통 sealed interface).
 * - [UiEffect] : 한 번만 소비되는 일회성 효과 — 네비게이션, 토스트, 햅틱 등 (보통 sealed interface).
 *
 * 외부 MVI 라이브러리에 의존하지 않는 자체 계약이다.
 */
interface UiState

interface UiIntent

interface UiEffect
