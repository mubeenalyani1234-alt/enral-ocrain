package com.enralocrain.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream

/**
 * Dropbox backup transport. DROPBOX_APP_KEY is a public OAuth app identifier.
 * Every user must authorize their own Dropbox account; never share a user access token.
 */
object DropboxBackup {
    private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
    private const val CONTENT_API = "https://content.dropboxapi.com/2"
    private const val BACKUP_PATH = "/enral-ocrain-backup.json"

    fun upload(accessToken: String, backupJson: String): String {
        require(accessToken.isNotBlank()) { "Connect your Dropbox account first." }
        validate(backupJson)
        require(backupJson.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "Backup is too large to upload (maximum 5 MB)."
        }
        val c = open("$CONTENT_API/files/upload", accessToken).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Dropbox-API-Arg", JSONObject()
                .put("path", BACKUP_PATH).put("mode", "overwrite")
                .put("autorename", false).put("mute", true).toString())
        }
        try {
            c.outputStream.use { it.write(backupJson.toByteArray(Charsets.UTF_8)) }
            JSONObject(read(c))
            return "Dropbox backup uploaded."
        } finally { c.disconnect() }
    }

    fun download(accessToken: String): String {
        require(accessToken.isNotBlank()) { "Connect your Dropbox account first." }
        val c = open("$CONTENT_API/files/download", accessToken).apply {
            setRequestProperty("Dropbox-API-Arg", JSONObject().put("path", BACKUP_PATH).toString())
        }
        try {
            val json = read(c)
            require(json.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
                "Dropbox backup exceeds the 5 MB safety limit."
            }
            validate(json)
            return json
        } finally { c.disconnect() }
    }

    private fun validate(json: String) {
        val p = JSONObject(json)
        require(p.optString("format") == "enral-ocrain-backup") { "Invalid ENRAL OCRAIN backup." }
        require(p.optInt("version", -1) >= 1 && p.optJSONArray("alarms") != null) {
            "Unsupported or incomplete backup."
        }
    }

    private fun open(url: String, token: String) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun read(c: HttpURLConnection): String {
        val status = c.responseCode
        val stream = if (status in 200..299) c.inputStream else c.errorStream
        val body = stream?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "Dropbox response exceeds the 5 MB safety limit." }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }.orEmpty()
        if (status !in 200..299) {
            val msg = runCatching { JSONObject(body).optString("error_summary") }.getOrNull()
            error(msg?.takeIf { it.isNotBlank() } ?: "Dropbox HTTP $status")
        }
        return body
    }
}
