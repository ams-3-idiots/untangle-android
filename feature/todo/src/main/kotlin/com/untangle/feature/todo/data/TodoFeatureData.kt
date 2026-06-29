package com.untangle.feature.todo.data

/**
 * Feature-local data orchestration placeholder for the todo slice.
 *
 * Shared persistence and remote access go through core:data's Repository API
 * ONLY. This feature must never depend on core:database / core:datastore /
 * core:network directly — no Room, no Retrofit, no DataStore here. When the spec
 * lands, a feature-scoped coordinator (still `internal`) wraps the core:data
 * Repository for this slice's needs.
 */
internal interface TodoFeatureDataSource

/** Placeholder keeping the data package alive until the spec is final. */
internal object TodoFeatureDataSourcePlaceholder : TodoFeatureDataSource
