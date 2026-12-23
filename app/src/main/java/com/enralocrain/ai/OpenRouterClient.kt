package com.enralocrain.ai

import com.enralocrain.security.CredentialVault
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

/** OpenRouter free-model client. APK-embedded keys are extractable; use a proxy for public release. */
object OpenRouterClient {
    private const val BASE = "https://openrouter.ai/api/v1"
    private const val MAX_RESPONSE_BYTES = 1024 * 1024
    private val apiKey get() = CredentialVault.get("openrouter_api_key")?.takeIf { it.isNotBlank() }.orEmpty()

    suspend fun ask(prompt: String, systemPrompt: String = "You are ENRAL OCRAIN's helpful AI assistant."): String =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "OpenRouter key is not configured in this build." }
            require(prompt.isNotBlank()) { "Message cannot be empty." }
            val models = (runCatching { freeModels() }.getOrDefault(emptyList()) +
                listOf("meta-llama/llama-3.3-70b-instruct:free", "google/gemma-3-12b-it:free", "qwen/qwen3-4b:free"))
                .let(FreeModelPolicy::filter)
            var last: Throwable? = null
            for (model in models.distinct()) {
                try { return@withContext complete(model, systemPrompt, prompt) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (t: Exception) { last = t }
            }
            throw IllegalStateException("No free OpenRouter model is currently available.", last)
        }

    private fun freeModels(): List<String> {
        val c = open("$BASE/models", "GET")
        try {
            val data = JSONObject(read(c)).optJSONArray("data") ?: JSONArray()
            return (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("id") }
                .filter { it.endsWith(":free") }.take(12)
        } finally { c.disconnect() }
    }

    private fun complete(model: String, system: String, prompt: String): String {
        val c = open("$BASE/chat/completions", "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("HTTP-Referer", "https://github.com/mubeenalyani1234-alt/enral-ocrain")
            setRequestProperty("X-Title", "ENRAL OCRAIN")
        }
        try {
            require(FreeModelPolicy.isAllowed(model)) { "Paid models are blocked by ENRAL OCRAIN." }
            val body = JSONObject().put("model", model)
                .put("temperature", 0.4)
                .put("max_tokens", 900)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", prompt)))
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return JSONObject(read(c)).optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content")?.takeIf { it.isNotBlank() }
                ?: error("OpenRouter returned an empty response.")
        } finally { c.disconnect() }
    }

    private fun open(url: String, method: String) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 15000; readTimeout = 45000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "application/json")
        }

    private fun read(c: HttpURLConnection): String {
        val status = c.responseCode
        val stream = if (status in 200..299) c.inputStream else c.errorStream
        val body = stream?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_RESPONSE_BYTES) { "OpenRouter response exceeds the 1 MB safety limit." }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }.orEmpty()
        if (status !in 200..299) {
            val msg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
            error(msg?.takeIf { it.isNotBlank() } ?: "OpenRouter HTTP $status")
        }
        return body
    }
}
