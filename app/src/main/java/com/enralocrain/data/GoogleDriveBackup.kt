package com.enralocrain.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Stores one rolling backup in Google's private appDataFolder. OAuth tokens are never persisted. */
object GoogleDriveBackup {
    private const val FILE_NAME = "enral-ocrain-backup.json"
    private const val BASE = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3/files"
    private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

    /**
     * Creates the backup on first use, then updates that same Drive file on later uploads.
     * Returns a short status suitable for the Settings screen.
     */
    fun upload(accessToken: String, json: String): String {
        require(accessToken.isNotBlank()) { "Google access token is missing." }
        // Validate the payload before sending it to Drive.
        val backup = JSONObject(json)
        require(backup.optString("format") == "enral-ocrain-backup") {
            "This is not a valid ENRAL OCRAIN backup."
        }

        require(json.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "Backup is too large to upload (maximum 5 MB)."
        }
        val existingId = findLatestBackupId(accessToken)
        val boundary = "ENRAL_${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", FILE_NAME)
            put("mimeType", "application/json")
            if (existingId == null) {
                put("parents", org.json.JSONArray().put("appDataFolder"))
            }
        }.toString()

        val method = if (existingId == null) "POST" else "PATCH"
        val target = if (existingId == null) {
            "$UPLOAD_BASE?uploadType=multipart&fields=id,name,modifiedTime"
        } else {
            "$UPLOAD_BASE/$existingId?uploadType=multipart&fields=id,name,modifiedTime"
        }
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            doOutput = true
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }

        try {
            connection.outputStream.use { output ->
                output.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
                output.write(metadata.toByteArray(Charsets.UTF_8))
                output.write("\r\n--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
                output.write(json.toByteArray(Charsets.UTF_8))
                output.write("\r\n--$boundary--\r\n".toByteArray())
            }
            val response = readResponse(connection)
            val modifiedTime = JSONObject(response).optString("modifiedTime")
            return if (existingId == null) {
                "Cloud backup created" + modifiedTime.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            } else {
                "Cloud backup updated" + modifiedTime.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            }
        } finally {
            connection.disconnect()
        }
    }

    fun downloadLatest(accessToken: String): String {
        require(accessToken.isNotBlank()) { "Google access token is missing." }
        val fileId = findLatestBackupId(accessToken)
            ?: error("No ENRAL backup was found in this Google account.")
        val download = (URL("$BASE/files/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            return readResponse(download)
        } finally {
            download.disconnect()
        }
    }

    private fun findLatestBackupId(accessToken: String): String? {
        val query = "name='$FILE_NAME' and 'appDataFolder' in parents and trashed=false"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val connection = (URL("$BASE/files?spaces=appDataFolder&q=$encoded&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,modifiedTime)").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            val response = JSONObject(readResponse(connection))
            return response.optJSONArray("files")
                ?.takeIf { it.length() > 0 }
                ?.optJSONObject(0)
                ?.optString("id")
                ?.takeIf { it.isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }

    private fun readResponse(connection: HttpURLConnection): String {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "Google Drive response exceeds the 5 MB safety limit." }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }.orEmpty()
        if (status !in 200..299) {
            val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
            throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Google Drive request failed (HTTP $status).")
        }
        return body
    }
}
