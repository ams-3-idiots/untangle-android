package com.untangle.core.network.interceptor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal class DebugHttpLoggingInterceptor(
    private val logger: (String) -> Unit,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        log {
            "--> ${request.method} ${redactUrl(request.url)}\n" +
                "${redactHeaders(request.headers)}\n${requestBody(request)}"
        }
        val startedAt = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (error: IOException) {
            log { "<-- HTTP FAILED (${error.javaClass.simpleName})" }
            throw error
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        log {
            "<-- ${response.code} ${request.method} ${redactUrl(response.request.url)} (${elapsedMs}ms)\n" +
                "${redactHeaders(response.headers)}\n${responseBody(response)}"
        }
        return response
    }

    private fun log(message: () -> String) {
        // 진단 실패가 요청을 실패시키거나 비밀 값을 포함한 예외 메시지를 출력하면 안 된다.
        try {
            val text = message()
            var start = 0
            while (start < text.length) {
                // UTF-16 900자는 최대 2,700바이트이며 서로게이트 쌍은 분리하지 않는다.
                var end = minOf(start + 900, text.length)
                if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
                logger(text.substring(start, end))
                start = end
            }
        } catch (_: Exception) {
        }
    }

    private fun redactUrl(url: HttpUrl): String {
        val safe = url.newBuilder().username("").password("").fragment(null).query(null)
        for (index in 0 until url.querySize) {
            val name = url.queryParameterName(index)
            safe.addQueryParameter(name, if (isSecret(name)) REDACTED else url.queryParameterValue(index))
        }
        return safe.build().toString()
    }

    private fun redactHeaders(headers: Headers): String = headers.joinToString("\n") { (name, value) ->
        "$name: ${if (name.lowercase(Locale.ROOT) in VISIBLE_HEADERS) value else REDACTED}"
    }

    private fun requestBody(request: Request): String {
        val body = request.body ?: return "(no body)"
        if (body.isDuplex() || body.isOneShot() || !isIdentity(request.header("Content-Encoding"))) {
            return OMITTED
        }
        if (body.contentLength() !in 0..MAX_BODY_BYTES) return OMITTED
        if (body is FormBody) {
            return (0 until body.size).joinToString("&") { index ->
                "${body.encodedName(index)}=${if (isSecret(body.name(index))) REDACTED else body.encodedValue(index)}"
            }
        }
        if (!isJson(body.contentType())) return OMITTED
        val buffer = Buffer()
        body.writeTo(buffer)
        if (buffer.size > MAX_BODY_BYTES) return OMITTED
        return redactJson(buffer.readString(body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8))
    }

    private fun responseBody(response: Response): String {
        val body = response.body ?: return "(no body)"
        if (!isJson(body.contentType()) || !isIdentity(response.header("Content-Encoding"))) return OMITTED
        if (body.contentLength() > MAX_BODY_BYTES) return OMITTED
        return response.peekBody(MAX_BODY_BYTES + 1).use { copy ->
            if (copy.contentLength() > MAX_BODY_BYTES) OMITTED else redactJson(copy.string())
        }
    }

    private fun redactJson(text: String): String = try {
        val element = Json.parseToJsonElement(text)
        if (element is JsonObject || element is JsonArray) redact(element).toString() else OMITTED
    } catch (_: IllegalArgumentException) {
        OMITTED
    }

    private fun redact(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (name, value) ->
            if (isSecret(name)) JsonPrimitive(REDACTED) else redact(value)
        })
        is JsonArray -> JsonArray(element.map(::redact))
        else -> element
    }

    private fun isSecret(name: String): Boolean {
        val normalized = name.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
        return SECRET_NAMES.any(normalized::contains) || normalized in setOf("key", "jwt", "otp")
    }

    private fun isJson(type: MediaType?): Boolean = type?.let {
        it.type == "application" && (it.subtype == "json" || it.subtype.endsWith("+json"))
    } == true

    private fun isIdentity(encoding: String?): Boolean = encoding == null || encoding.equals("identity", true)

    private companion object {
        const val REDACTED = "[REDACTED]"
        const val OMITTED = "(body omitted: unsupported, incomplete or too large)"
        const val MAX_BODY_BYTES = 64 * 1024L
        val VISIBLE_HEADERS = setOf("content-type", "content-length", "accept")
        val SECRET_NAMES = setOf(
            "token", "secret", "password", "passwd", "authorization", "cookie", "apikey",
            "credential", "sessionid", "signature", "privatekey", "authorizationcode", "authcode",
        )
    }
}
