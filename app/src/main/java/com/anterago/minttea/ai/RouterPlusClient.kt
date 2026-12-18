package com.anterago.minttea.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** خطأ من بوابة RouterPlus، مع نوع الخطأ كما ترجعه البوابة. */
class RouterPlusException(
    val errorType: String,
    message: String,
    val requestId: String? = null,
    val httpStatus: Int = 0,
    cause: Throwable? = null,
) : IOException(message, cause)

/** رد ناجح من RouterPlus مع التكلفة ومعرّف الطلب للسجلات. */
data class RouterPlusReply(
    val text: String,
    val costUsd: Double?,
    val requestId: String?,
    val provider: String?,
)

/**
 * عميل RouterPlus المتوافق مع OpenAI.
 * - عنوان البوابة: https://api.routerplus.com/v1
 * - المفتاح: من متغير البيئة ROUTERPLUS_API_KEY فقط، ولا يُكتب في الكود.
 * - قبل أول اختبار أضف رصيدًا لا يقل عن 25$: https://app.routerplus.com/console/billing
 * - 429 insufficient_quota يعني نقص الرصيد: توقف واطلب إضافة الرصيد، ولا تُعد المحاولة.
 */
class RouterPlusClient(
    private val apiKey: String = System.getenv(ENV_KEY).orEmpty(),
    private val baseUrl: String = BASE_URL,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    suspend fun chat(
        prompt: String,
        model: String = DEFAULT_MODEL,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        system: String? = null,
    ): RouterPlusReply = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            throw RouterPlusException(
                errorType = "missing_api_key",
                message = "مفتاح RouterPlus غير موجود. صدّر $ENV_KEY في البيئة قبل التشغيل. " +
                    "أضف رصيدًا لا يقل عن 25$ قبل أول اختبار: $ADD_CREDIT_URL",
            )
        }
        require(maxTokens > 0) { "max_tokens must be positive" }
        val messages = JSONArray().apply {
            if (!system.isNullOrBlank()) {
                put(JSONObject().put("role", "system").put("content", system))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("messages", messages)
        execute(body)
    }

    private fun execute(body: JSONObject): RouterPlusReply {
        var attempt = 0
        while (true) {
            val connection = openConnection(body)
            try {
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val requestId = connection.getHeaderField("x-request-id")
                val provider = connection.getHeaderField("x-tm-provider")

                if (status in 200..299) return parseReply(payload, requestId, provider)

                val type = errorType(payload, connection.getHeaderField("x-tm-error-code"))
                val message = errorMessage(payload) ?: "HTTP $status"
                val retryAfter = connection.getHeaderField("retry-after")?.trim()?.toLongOrNull()

                when {
                    type == "insufficient_quota" -> throw RouterPlusException(
                        errorType = type,
                        message = "رصيد RouterPlus غير كافٍ. أضف رصيدًا (25$ على الأقل) هنا: " +
                            "$ADD_CREDIT_URL ثم أعد التشغيل يدويًا. $message",
                        requestId = requestId,
                        httpStatus = status,
                    )
                    type == "email_not_verified" -> throw RouterPlusException(
                        errorType = type,
                        message = "البريد الإلكتروني لحساب RouterPlus غير موثّق. افتح رابط التوثيق في بريدك. $message",
                        requestId = requestId,
                        httpStatus = status,
                    )
                    type == "auth" || status == 401 -> throw RouterPlusException(
                        errorType = type.ifEmpty { "auth" },
                        message = "مفتاح RouterPlus غير صالح أو معطّل. $message",
                        requestId = requestId,
                        httpStatus = status,
                    )
                    shouldRetry(type, status) && attempt == 0 -> {
                        attempt++
                        val waitMs = if (type == "rate_limit") {
                            (retryAfter ?: 1L).coerceIn(0L, 60L) * 1000L
                        } else {
                            RETRY_DELAY_MS
                        }
                        sleep(waitMs)
                    }
                    else -> throw RouterPlusException(
                        errorType = type.ifEmpty { "http_$status" },
                        message = message,
                        requestId = requestId,
                        httpStatus = status,
                    )
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun shouldRetry(type: String, status: Int): Boolean = when {
        type == "rate_limit" -> true
        type == "upstream_error" -> true
        type == "model_unavailable" && status == 502 -> true
        type.isEmpty() && status >= 500 -> true
        else -> false
    }

    private fun openConnection(body: JSONObject): HttpURLConnection {
        val connection = URL("$baseUrl/chat/completions").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $apiKey")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "application/json")
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        return connection
    }

    private fun parseReply(payload: String, requestId: String?, provider: String?): RouterPlusReply {
        val json = JSONObject(payload)
        val text = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
        val cost = json.optJSONObject("usage")
            ?.optDouble("cost")
            ?.takeIf { !it.isNaN() }
        Log.i(TAG, "request_id=${requestId ?: "-"} cost_usd=${cost ?: "-"} provider=${provider ?: "-"}")
        return RouterPlusReply(text = text, costUsd = cost, requestId = requestId, provider = provider)
    }

    private fun errorType(payload: String, headerCode: String?): String {
        val fromBody = runCatching {
            val error = JSONObject(payload).optJSONObject("error") ?: return@runCatching null
            error.optJSONObject("metadata")?.optString("error_type")?.takeIf { it.isNotBlank() }
                ?: error.optString("error_type").takeIf { it.isNotBlank() }
                ?: error.optString("type").takeIf { it.isNotBlank() }
        }.getOrNull()
        return fromBody ?: headerCode?.takeIf { it.isNotBlank() } ?: ""
    }

    private fun errorMessage(payload: String): String? = runCatching {
        JSONObject(payload).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        const val ENV_KEY = "ROUTERPLUS_API_KEY"
        const val BASE_URL = "https://api.routerplus.com/v1"
        const val ADD_CREDIT_URL = "https://app.routerplus.com/console/billing"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        const val DEFAULT_MAX_TOKENS = 1024
        private const val RETRY_DELAY_MS = 2_000L
        private const val TAG = "RouterPlus"
    }
}
