package com.untangle.core.network.retrofit

import com.untangle.core.network.UntangleNetworkDataSource
import com.untangle.core.network.model.NetworkItem
import com.untangle.core.network.model.NetworkResponse
import dagger.Lazy
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Retrofit declaration of the Untangle serverless API.
 *
 * Kept `private` to this file: the only network type that leaves the module is
 * [UntangleNetworkDataSource]. Endpoints are placeholders until the backend
 * contract is finalized.
 */
private interface RetrofitUntangleApi {

    @GET(value = "items")
    suspend fun getItems(
        @Query("ids") ids: List<String>?,
    ): NetworkResponse<List<NetworkItem>>
}

/**
 * Placeholder base URL.
 *
 * TODO: Replace with `BuildConfig.BACKEND_URL` (sourced from `local.properties`)
 *  once the serverless backend contract is finalized.
 */
private const val UNTANGLE_BASE_URL = "https://example.com/"

/**
 * Production [UntangleNetworkDataSource] backed by Retrofit + OkHttp.
 *
 * Retrofit is NOT provided via DI; it is built lazily inside the implementation
 * so the (potentially expensive) OkHttp [Call.Factory] is created off the main
 * thread on first use ([dagger.Lazy] defers `get()`).
 */
@Singleton
internal class RetrofitUntangleNetwork @Inject constructor(
    networkJson: Json,
    okhttpCallFactory: Lazy<Call.Factory>,
) : UntangleNetworkDataSource {

    private val networkApi = Retrofit.Builder()
        .baseUrl(UNTANGLE_BASE_URL)
        // We use callFactory so the Call.Factory is only resolved (and thus the
        // OkHttpClient only built) when the first request is actually made.
        .callFactory { okhttpCallFactory.get().newCall(it) }
        .addConverterFactory(
            networkJson.asConverterFactory("application/json".toMediaType()),
        )
        .build()
        .create(RetrofitUntangleApi::class.java)

    override suspend fun getItems(ids: List<String>?): List<NetworkItem> =
        networkApi.getItems(ids = ids).data
}
