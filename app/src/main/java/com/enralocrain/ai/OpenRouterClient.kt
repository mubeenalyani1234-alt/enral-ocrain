package com.enralocrain.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional online language-understanding provider.
 *
 * The app remains usable without this client: callers should fall back to
 * AlarmAssistantEngine when there is no key, no network, or a provider error.
 * The API key is read from Android-Keystore-backed storage and is never logged.
 */
class OpenRouterClient(
    context: Context,
    private val model: String = DEFAULT_MODEL
) {
    private val keyStore = SecureApiKeyStore(context)

    suspend fun understandCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(command.isNotBlank()) { "Command cannot be empty." }
            val apiKey = keyStore.read()
                ?: throw IllegalStateException("OpenRouter API key is not configured.")

            val requestBody = JSONObject().apply {
                put("model", model)
                put("temperature", 0.1)
                put("max_tokens", 700)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put(
                            "content",
                            "You are ENRAL OCRAIN, a text-only alarm assistant. " +
                                "Rewrite the user request as ONE short, explicit command in English using only details the user supplied. " +
                                "Preserve the action (create, edit, delete, pause, resume, list), alarm label, date, time, and recurrence. " +
                                "Do not invent missing details. If anything essential is ambiguous or missing, reply with " +
                                "the prefix NEEDS_CLARIFICATION: followed by one short question. " +
                                "If it is a list request, reply exactly: show my alarms. " +
                                "Return only the normalized command or clarification, with no extra commentary. " +
                                "Never claim an alarm was saved and never request secrets."
                        )
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", command)
                    })
                })
            }

            val connection = (URL(CHAT_COMPLETIONS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("HTTP-Referer", APP_REFERER)
                setRequestProperty("X-Title", APP_TITLE)
            }

            try {
                connection.outputStream.use { it.write(requestBody.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val providerMessage = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    }.getOrNull()
                    throw IOException(
                        providerMessage?.takeIf { it.isNotBlank() }
                            ?: "OpenRouter request failed (HTTP $status)."
                    )
                }

                val content = JSONObject(body)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()

                if (content.isBlank() || content == "null") {
                    throw IOException("OpenRouter returned an empty response.")
                }
                content
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        const val DEFAULT_MODEL = "openrouter/free"
        private const val CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val APP_REFERER = "https://github.com/mubeenalyani1234-alt/enral-ocrain"
        private const val APP_TITLE = "ENRAL OCRAIN"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
    }
}
