package com.mustakimzx.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun solveQuestion(
        apiKey: String,
        screenText: String,
        language: String
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext "कृपया पहले ऐप में Google Gemini API Key सेव करें।"
        }
        if (screenText.isBlank()) {
            return@withContext "स्क्रीन पर कोई सवाल या विकल्प नहीं मिला।"
        }

        val prompt = """
            You are MUSTAKIMZX AI ASSISTANT.
            Read the following captured screen text carefully. Identify the multiple-choice question and its options (A, B, C, D or equivalents).
            Find the single most accurate option and briefly explain why it is correct.
            Respond strictly in $language.

            Screen Text:
            $screenText
        """.trimIndent()

        val partsArray = JSONArray().put(JSONObject().put("text", prompt))
        val contentObj = JSONObject().put("parts", partsArray)
        val contentsArray = JSONArray().put(contentObj)
        val payload = JSONObject().put("contents", contentsArray)

        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=$apiKey"

        val maxRetries = 3
        var attempt = 0

        while (true) {
            attempt++
            val request = Request.Builder()
                .url(url)
                .post(body)
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val isRetryable = response.code == 503 || response.code == 429
                        if (isRetryable && attempt <= maxRetries) {
                            delay(attempt * 1200L)
                            return@use ""
                        }
                        return@withContext "API Error (${response.code}): $rawBody"
                    }

                    val json = JSONObject(rawBody)
                    val candidates = json.optJSONArray("candidates")
                    val firstPart = candidates
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")

                    return@withContext if (!firstPart.isNullOrBlank()) {
                        firstPart.trim()
                    } else {
                        "उत्तर प्राप्त नहीं हो सका।"
                    }
                }
            } catch (e: Exception) {
                if (attempt <= maxRetries) {
                    delay(attempt * 1200L)
                    continue
                }
                return@withContext "नेटवर्क या अनुरोध त्रुटि: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
        @Suppress("UNREACHABLE_CODE")
        "उत्तर प्राप्त नहीं हो सका।"
    }
}
