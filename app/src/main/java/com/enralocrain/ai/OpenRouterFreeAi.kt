package com.enralocrain.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.enralocrain.data.AlarmEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Stores the user's OpenRouter key encrypted with a non-exportable Android Keystore key.
 * The encrypted file lives in noBackupFilesDir and is excluded from device/cloud backup.
 */
object OpenRouterKeyStore {
    private const val KEY_ALIAS = "enral_openrouter_api_key_v1"
    private const val FILE_NAME = "openrouter_api_key.bin"

    fun read(context: Context): String? = runCatching {
        val file = File(context.noBackupFilesDir, FILE_NAME)
        if (!file.exists()) {
            null
        } else {
            val packed = Base64.decode(file.readText(Charsets.UTF_8), Base64.NO_WRAP)
            require(packed.isNotEmpty()) { "Stored API key is empty." }
            val ivLength = packed[0].toInt() and 0xff
            require(ivLength in 12..16 && packed.size > ivLength + 1) { "Stored API key is invalid." }
            val iv = packed.copyOfRange(1, 1 + ivLength)
            val encrypted = packed.copyOfRange(1 + ivLength, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }
    }.getOrNull()

    fun save(context: Context, apiKey: String) {
        require(apiKey.isNotBlank()) { "Enter an OpenRouter API key." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(apiKey.trim().toByteArray(Charsets.UTF_8))
        val packed = byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + encrypted
        File(context.noBackupFilesDir, FILE_NAME).writeText(
            Base64.encodeToString(packed, Base64.NO_WRAP),
            Charsets.UTF_8
        )
    }

    fun clear(context: Context) {
        File(context.noBackupFilesDir, FILE_NAME).delete()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}

data class OpenRouterInterpretation(
    val action: String,
    val normalizedCommand: String,
    val targetQuery: String,
    val clarification: String
) {
    val needsClarification: Boolean
        get() = action == "CLARIFY" || clarification.isNotBlank()
}

/**
 * OpenRouter-only natural-language interpreter. It never executes alarm actions;
 * its output is passed to the existing local parser and preview/confirmation flow.
 */
object OpenRouterFreeAi {
    private const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
    private const val MODEL = "openrouter/free"

    suspend fun interpret(
        apiKey: String,
        userCommand: String,
        alarms: List<AlarmEntity>
    ): OpenRouterInterpretation = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "OpenRouter API key is missing." }
        require(userCommand.isNotBlank()) { "Write an alarm command first." }

        val timeFormat = java.text.SimpleDateFormat("EEE yyyy-MM-dd h:mm a", java.util.Locale.ENGLISH)
        val alarmContext = alarms.joinToString(separator = "\n") { alarm ->
            "- ${alarm.label} | category: ${alarm.category} | time: ${timeFormat.format(java.util.Date(alarm.triggerAtMillis))} | repeat: ${alarm.repeatType} | ${if (alarm.enabled) "active" else "paused"}"
        }.ifBlank { "No saved alarms." }

        val localTime = java.text.SimpleDateFormat(
            "yyyy-MM-dd HH:mm EEEE z",
            java.util.Locale.ENGLISH
        ).format(java.util.Date())

        val systemPrompt = """
            You are ENRAL OCRAIN, a text-only assistant that translates one user's alarm request
            into a safe command for an existing Android alarm parser.
            The device local date/time is: $localTime.
            Existing alarms:
            $alarmContext

            Return ONLY one JSON object with exactly these string fields:
            action, normalizedCommand, targetQuery, clarification.
            action must be CREATE, EDIT, DELETE, PAUSE, RESUME, LIST, or CLARIFY.
            Never claim an alarm was created, edited, deleted, paused, or resumed.
            Never execute tools or actions. The app will show a preview and require confirmation.

            For CREATE, normalizedCommand must be a short English/Roman-Urdu command the app can parse,
            such as "tomorrow 6 am daily wake up", "monday 7 am", or "in 20 minutes".
            For EDIT, use a command such as "change Study alarm to 8 am" and set targetQuery to the
            exact existing alarm label/category that identifies the target.
            For DELETE, PAUSE, and RESUME, set targetQuery to the exact existing alarm label/category.
            For LIST, use normalizedCommand "show alarms".
            Use only one alarm action per request. If multiple alarms/actions are requested, ask the
            user to send one at a time using action CLARIFY.
            If the target is missing/ambiguous, the date/time is unclear, or the request cannot be
            represented safely by one supported command, use action CLARIFY and explain briefly.
            Do not invent a missing time, date, target alarm, or repeat schedule.
            Supported date expressions are tomorrow, day after tomorrow, and weekdays. For today, only use a time that is still in the future; otherwise ask the user to clarify.
            Supported repeats are none, daily, weekly, monthly, and yearly.
        """.trimIndent()

        val requestBody = JSONObject()
            .put("model", MODEL)
            .put("temperature", 0.1)
            .put("max_tokens", 350)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userCommand))
            )

        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Title", "ENRAL OCRAIN")
        }

        try {
            connection.outputStream.use { it.write(requestBody.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()

            if (status !in 200..299) {
                val detail = runCatching { JSONObject(responseText).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IOException("OpenRouter request failed (HTTP $status)${detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}")
            }

            val response = JSONObject(responseText)
            val content = response.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
                .trim()
            val jsonText = content.removePrefix("```json").removePrefix("```")
                .removeSuffix("```").trim()
            val result = JSONObject(jsonText)
            val action = result.optString("action").uppercase(java.util.Locale.ROOT)
            require(action in setOf("CREATE", "EDIT", "DELETE", "PAUSE", "RESUME", "LIST", "CLARIFY")) {
                "OpenRouter returned an unsupported action."
            }
            val normalized = result.optString("normalizedCommand").trim()
            val target = result.optString("targetQuery").trim()
            val clarification = result.optString("clarification").trim()
            if (action != "CLARIFY") require(normalized.isNotBlank()) { "OpenRouter returned an empty command." }

            OpenRouterInterpretation(action, normalized, target, clarification)
        } finally {
            connection.disconnect()
        }
    }
}
