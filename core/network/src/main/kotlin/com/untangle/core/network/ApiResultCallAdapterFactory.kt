package com.untangle.core.network

import okhttp3.Request
import okio.Timeout
import retrofit2.Call
import retrofit2.CallAdapter
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import java.io.IOException
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type

/**
 * Retrofit [CallAdapter.Factory] that adapts feature service functions declared as
 * `suspend fun foo(...): ApiResult<T>` so they never throw:
 *
 *  - HTTP 2xx           → [ApiResult.Success] (body decoded as the service's own DTO `T`)
 *  - non-2xx            → [ApiResult.Error.Http] (code + raw error body)
 *  - [IOException]      → [ApiResult.Error.Offline]
 *  - any other throwable → [ApiResult.Error.Unknown]
 *
 * Retrofit models a suspend function returning `ApiResult<T>` as `Call<ApiResult<T>>`,
 * so this factory matches that shape, reports the inner `T` as the [responseType]
 * (what the converter decodes), and hands back a delegating [Call] that maps every
 * response/failure into an [ApiResult] wrapped in a synthetic 200 `Response`. That
 * lets Retrofit's suspend machinery ([retrofit2.KotlinExtensions.await]) resume with
 * the [ApiResult] value instead of throwing.
 *
 * Registered internally on the module's shared `Retrofit`; kept out of the public
 * surface (only [ApiResult] leaks to callers).
 */
internal class ApiResultCallAdapterFactory : CallAdapter.Factory() {

    override fun get(
        returnType: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): CallAdapter<*, *>? {
        // Suspend `fun x(): ApiResult<T>` is seen by Retrofit as `Call<ApiResult<T>>`.
        if (getRawType(returnType) != Call::class.java) return null
        check(returnType is ParameterizedType) {
            "Return type must be parameterized as Call<ApiResult<T>>"
        }

        val responseType = getParameterUpperBound(0, returnType)
        if (getRawType(responseType) != ApiResult::class.java) return null
        check(responseType is ParameterizedType) {
            "ApiResult must be parameterized as ApiResult<T>"
        }

        val successBodyType = getParameterUpperBound(0, responseType)
        return ApiResultCallAdapter<Any>(successBodyType)
    }
}

/**
 * Adapter that tells Retrofit to decode the HTTP body as [successBodyType] (`T`)
 * and wraps the resulting [Call] of `T` into a [Call] of `ApiResult<T>`.
 */
private class ApiResultCallAdapter<T>(
    private val successBodyType: Type,
) : CallAdapter<T, Call<ApiResult<T>>> {

    override fun responseType(): Type = successBodyType

    override fun adapt(call: Call<T>): Call<ApiResult<T>> = ApiResultCall(call)
}

/**
 * Delegating [Call] that maps the underlying `Call<T>` outcome into an
 * [ApiResult] and always reports it as a successful (200) [Response] so that it
 * never surfaces as an exception.
 */
private class ApiResultCall<T>(
    private val delegate: Call<T>,
) : Call<ApiResult<T>> {

    override fun enqueue(callback: Callback<ApiResult<T>>) {
        delegate.enqueue(
            object : Callback<T> {
                override fun onResponse(call: Call<T>, response: Response<T>) {
                    callback.onResponse(
                        this@ApiResultCall,
                        Response.success(response.toApiResult()),
                    )
                }

                override fun onFailure(call: Call<T>, t: Throwable) {
                    callback.onResponse(
                        this@ApiResultCall,
                        Response.success(t.toApiError<T>()),
                    )
                }
            },
        )
    }

    override fun execute(): Response<ApiResult<T>> =
        try {
            Response.success(delegate.execute().toApiResult())
        } catch (t: Throwable) {
            Response.success(t.toApiError<T>())
        }

    override fun clone(): Call<ApiResult<T>> = ApiResultCall(delegate.clone())

    override fun isExecuted(): Boolean = delegate.isExecuted

    override fun isCanceled(): Boolean = delegate.isCanceled

    override fun cancel() = delegate.cancel()

    override fun request(): Request = delegate.request()

    override fun timeout(): Timeout = delegate.timeout()
}

private fun <T> Response<T>.toApiResult(): ApiResult<T> {
    if (!isSuccessful) {
        return ApiResult.Error.Http(code(), errorBody()?.string())
    }
    val body = body()
    return if (body != null) {
        ApiResult.Success(body)
    } else {
        ApiResult.Error.Unknown(
            IllegalStateException("HTTP ${code()} succeeded with an empty response body"),
        )
    }
}

private fun <T> Throwable.toApiError(): ApiResult<T> = when (this) {
    is IOException -> ApiResult.Error.Offline
    else -> ApiResult.Error.Unknown(this)
}
