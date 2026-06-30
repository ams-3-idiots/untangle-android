package com.untangle.core.network

import com.untangle.core.network.model.NetworkItem

/**
 * Public network abstraction over the Untangle serverless backend.
 *
 * This is the only network type that leaves this module. Consumers (specifically
 * `core:data`) depend on this interface and perform the ACL mapping from the
 * `Network*` DTOs to domain models — DTO -> domain mapping does NOT live here.
 *
 * Two implementations exist and are swapped via DI:
 *  - [com.untangle.core.network.retrofit.RetrofitUntangleNetwork] (real serverless transport)
 *  - [com.untangle.core.network.demo.DemoUntangleNetworkDataSource] (in-memory fake)
 *
 * Methods are placeholders until the serverless endpoint contract is finalized.
 */
interface UntangleNetworkDataSource {

    /**
     * Fetches items from the backend. [ids] optionally filters to a subset;
     * `null` returns all. Placeholder endpoint — shape will firm up with the
     * backend contract.
     */
    suspend fun getItems(ids: List<String>? = null): List<NetworkItem>
}
