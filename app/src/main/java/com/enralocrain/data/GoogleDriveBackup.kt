package com.enralocrain.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Stores backups in Google's private appDataFolder. OAuth tokens are never persisted. */
object GoogleDriveBackup {
    private const val FILE_NAME = "enral-ocrain-backup.json"
    private const val BASE = "https://www.googleapis.com/drive/v3"

    fun upload(accessToken: String, json: String): String {
        val boundary = "ENRAL_${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", FILE_NAME)
            put("parents", org.json.JSONArray().put("appDataFolder"))
            put("mimeType", "application/json")
        }.toString()
        val connection = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }
        connection.outputStream.use { output ->
            output.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
            output.write(metadata.toByteArray(Charsets.UTF_8))
            output.write("\r\n--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
            output.write(json.toByteArray(Charsets.UTF_8))
            output.write("\r\n--$boundary--".toByteArray())
        }
        val response = readResponse(connection)
        connection.disconnect()
        return JSONObject(response).optString("modifiedTime").ifBlank { "Backup uploaded" }
    }

    fun downloadLatest(accessToken: String): String {
        val query = "name='$FILE_NAME' and 'appDataFolder' in parents and trashed=false"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val listConnection = (URL("$BASE/files?spaces=appDataFolder&q=$encoded&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,modifiedTime)").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        val listResponse = readResponse(listConnection)
        listConnection.disconnect()
        val files = JSONObject(listResponse).optJSONArray("files")
        require(files != null && files.length() > 0) { "No ENRAL backup was found in this Google account." }
        val fileId = files.getJSONObject(0).getString("id")
        val download = (URL("$BASE/files/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        val json = readResponse(download)
        download.disconnect()
        return json
    }

    private fun readResponse(connection: HttpURLConnection): String {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status !in 200..299) {
            val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
            throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Google Drive request failed (HTTP $status).")
        }
        return body
    }
}