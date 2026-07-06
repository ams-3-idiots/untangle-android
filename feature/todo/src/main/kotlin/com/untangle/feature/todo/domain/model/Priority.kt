package com.untangle.feature.todo.domain.model

/**
 * Task priority buckets shown as the four sections on the "오늘"(Today) screen.
 *
 * Ordering is significant: `P1` is the most urgent ("지금 가장 중요") and `P4` the
 * lightest ("언젠가 · 가벼움"). The declaration order matches the visual top→bottom
 * section order, so `Priority.entries` can be iterated directly for grouping.
 *
 * Pure Kotlin — no Room/serialization annotations. The persistence shape lives in
 * core:database (stored as its ordinal or name) and the UI colour/label mapping
 * lives in core:designsystem (`PriorityLevel`); this feature's data layer maps
 * between them.
 */
internal enum class Priority { P1, P2, P3, P4 }
