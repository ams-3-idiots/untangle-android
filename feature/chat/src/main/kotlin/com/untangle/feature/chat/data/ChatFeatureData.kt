package com.untangle.feature.chat.data

/**
 * Feature-local data orchestration placeholder for the chat slice.
 *
 * AI / remote access is NOT special-cased here: it sits behind core:data's
 * Repository API just like everything else. This feature must never depend on
 * core:network (or database/datastore) directly — no Retrofit, no OkHttp here.
 * When the spec lands, a feature-scoped coordinator (still `internal`) calls the
 * core:data Repository for this slice's needs.
 */
internal interface ChatFeatureDataSource

/** Placeholder keeping the data package alive until the spec is final. */
internal object ChatFeatureDataSourcePlaceholder : ChatFeatureDataSource
