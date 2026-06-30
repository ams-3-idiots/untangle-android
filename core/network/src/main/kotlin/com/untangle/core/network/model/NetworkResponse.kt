package com.untangle.core.network.model

import kotlinx.serialization.Serializable

/**
 * Generic envelope wrapping every serverless response payload under `data`.
 *
 * The Retrofit implementation unwraps `.data` before returning to callers, so
 * this type never escapes the module — [UntangleNetworkDataSource] exposes the
 * inner payloads directly.
 */
@Serializable
data class NetworkResponse<T>(
    val data: T,
)
