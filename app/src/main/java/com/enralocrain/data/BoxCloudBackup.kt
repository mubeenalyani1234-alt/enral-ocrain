package com.enralocrain.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Box storage adapter for ENRAL OCRAIN backups.
 *
 * Authentication is deliberately supplied by the caller. Do not persist Box access
 * tokens in plain text or embed a Box client secret in the APK.
 */
object BoxCloudBackup {
    private const val API = "https://api.box.com/2.0"
    private const val UPLOAD_API = "https://upload.box.com/api/2.0"
    private const val BACKUP_FOLDER = "ENRAL OCRAIN Backups"
    const val ALARM_FILE = "enral-ocrain-backup.json"
    const val DOCS_FILE = "enral-ocrain-docs.json"

    /** Creates the backup folder/file once, then uploads a new version of that file. */
    fun upload(accessToken: String, json: String, fileName: String = ALARM_FILE): String {
        require(accessToken.isNotBlank()) { "Box access token is missing." }
        validate(json, fileName)

        val folderId = findOrCreateBackupFolder(accessToken)
        val fileId = findBackupFileId(accessToken, folderId, fileName)
        val boundary = "ENRAL_BOX_${System.currentTimeMillis()}"
        if (fileId != null) keepDatedCopy(accessToken, folderId, fileId, fileName)
        val url = if (fileId == null) "$UPLOAD_API/files/content" else "$UPLOAD_API/files/$fileId/content"
        val connection = openConnection(url, accessToken, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        try {
            connection.outputStream.use { output ->
                if (fileId == null) {
                    writePart(
                        output, boundary, "attributes", "application/json",
                        JSONObject().put("name", fileName)
                            .put("parent", JSONObject().put("id", folderId)).toString().toByteArray()
                    )
                }
                writePart(
                    output, boundary, "file", "application/json",
                    json.toByteArray(Charsets.UTF_8), fileName
                )
                output.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val entries = JSONObject(readResponse(connection)).getJSONArray("entries")
            require(entries.length() > 0) { "Box did not confirm the uploaded backup." }
            return if (fileId == null) "Box backup created" else "Box backup updated"
        } finally {
            connection.disconnect()
        }
    }

    /** Downloads the current content of the ENRAL backup file from the app folder. */
    fun downloadLatest(accessToken: String, fileName: String = ALARM_FILE): String {
        require(accessToken.isNotBlank()) { "Box access token is missing." }
        val folderId = findBackupFolderId(accessToken)
            ?: error("No ENRAL OCRAIN backup folder was found in this Box account.")
        val fileId = findBackupFileId(accessToken, folderId, fileName)
            ?: error("No ENRAL OCRAIN backup was found in this Box account.")

        val connection = openConnection("$API/files/$fileId/content", accessToken, "GET")
        try {
            val json = readResponse(connection)
            validate(json, fileName)
            return json
        } finally {
            connection.disconnect()
        }
    }

    /** Free Box accounts may not keep versions, so keep one copy per day before overwriting. */
    private fun keepDatedCopy(token: String, folderId: String, fileId: String, fileName: String) {
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val copyName = "$day-$fileName"
        if (findBackupFileId(token, folderId, copyName) != null) return
        val connection = openConnection("$API/files/$fileId/copy", token, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            val body = JSONObject().put("name", copyName).put("parent", JSONObject().put("id", folderId))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            readResponse(connection)
        } finally {
            connection.disconnect()
        }
    }

    fun exists(accessToken: String, fileName: String): Boolean {
        val folderId = findBackupFolderId(accessToken) ?: return false
        return findBackupFileId(accessToken, folderId, fileName) != null
    }

    private fun validate(json: String, fileName: String) {
        if (fileName == DOCS_FILE) DocStore.parse(json) else validateBackup(json)
    }

    private fun validateBackup(json: String) {
        val payload = JSONObject(json)
        require(payload.optString("format") == "enral-ocrain-backup") {
            "This is not a valid ENRAL OCRAIN backup."
        }
        require(payload.optInt("version", -1) >= 1) { "Unsupported ENRAL OCRAIN backup version." }
        require(payload.optJSONArray("alarms") != null) { "Backup alarm data is missing." }
    }

    private fun findOrCreateBackupFolder(accessToken: String): String {
        findBackupFolderId(accessToken)?.let { return it }
        val connection = openConnection("$API/folders", accessToken, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            val body = JSONObject()
                .put("name", BACKUP_FOLDER)
                .put("parent", JSONObject().put("id", "0"))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return JSONObject(readResponse(connection)).getString("id")
        } finally {
            connection.disconnect()
        }
    }

    private fun findBackupFolderId(accessToken: String): String? {
        val entries = listFolderItems(accessToken, "0")
        return (0 until entries.length()).asSequence()
            .mapNotNull { entries.optJSONObject(it) }
            .firstOrNull {
                it.optString("type") == "folder" && it.optString("name") == BACKUP_FOLDER
            }?.optString("id")?.takeIf { it.isNotBlank() }
    }

    private fun findBackupFileId(accessToken: String, folderId: String, fileName: String): String? {
        val entries = listFolderItems(accessToken, folderId)
        return (0 until entries.length()).asSequence()
            .mapNotNull { entries.optJSONObject(it) }
            .firstOrNull {
                it.optString("type") == "file" && it.optString("name") == fileName
            }?.optString("id")?.takeIf { it.isNotBlank() }
    }

    private fun listFolderItems(accessToken: String, folderId: String): JSONArray {
        val fields = URLEncoder.encode("id,name,type,modified_at", "UTF-8")
        val connection = openConnection(
            "$API/folders/$folderId/items?limit=1000&fields=$fields",
            accessToken,
            "GET"
        )
        try {
            return JSONObject(readResponse(connection)).optJSONArray("entries") ?: JSONArray()
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String, token: String, method: String) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            instanceFollowRedirects = true
        }

    private fun writePart(
        output: java.io.OutputStream,
        boundary: String,
        name: String,
        contentType: String,
        bytes: ByteArray,
        filename: String? = null
    ) {
        val filenameHeader = filename?.let { "; filename=\"$it\"" }.orEmpty()
        output.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
        output.write("Content-Disposition: form-data; name=\"$name\"$filenameHeader\r\n".toByteArray(Charsets.UTF_8))
        output.write("Content-Type: $contentType\r\n\r\n".toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun readResponse(connection: HttpURLConnection): String {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status !in 200..299) {
            val message = runCatching {
                JSONObject(body).optString("message").ifBlank {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }
            }.getOrNull()
            throw IllegalStateException(
                message?.takeIf { it.isNotBlank() } ?: "Box request failed (HTTP $status)."
            )
        }
        return body
    }
}
