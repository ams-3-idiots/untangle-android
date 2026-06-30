package com.untangle.core.network.demo

import com.untangle.core.network.UntangleNetworkDataSource
import com.untangle.core.network.model.NetworkItem
import javax.inject.Inject

/**
 * In-memory fake [UntangleNetworkDataSource] for local/demo runs with no real
 * backend. Returns static placeholder data.
 *
 * Not bound by default. To use it instead of [com.untangle.core.network.retrofit.RetrofitUntangleNetwork],
 * swap the binding in [com.untangle.core.network.di.DataSourceModule] (no build
 * flavors in this stack — gate via BuildConfig or a debug-only `@TestInstallIn`
 * replacement module).
 */
internal class DemoUntangleNetworkDataSource @Inject constructor() : UntangleNetworkDataSource {

    override suspend fun getItems(ids: List<String>?): List<NetworkItem> =
        DemoItems.filter { ids == null || it.id in ids }
}

private val DemoItems = listOf(
    NetworkItem(id = "demo-1", content = "Placeholder item 1"),
    NetworkItem(id = "demo-2", content = "Placeholder item 2"),
)
