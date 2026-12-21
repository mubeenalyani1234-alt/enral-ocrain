package com.enralocrain.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Box OAuth 2.0 for a personal-use app. The user types their own Client ID and
 * Secret on the phone; nothing secret is committed to the repository or the APK.
 */
object BoxAuth {
    const val PORT = 8765
    const val REDIRECT_URI = "http://localhost:8765/callback"

    fun isConnected(context: Context) = SecureStore(context).get("box_refresh") != null

    fun saveClient(context: Context, clientId: String, clientSecret: String) {
        SecureStore(context).apply {
            put("box_client_id", clientId.trim())
            put("box_client_secret", clientSecret.trim())
        }
    }

    fun disconnect(context: Context) = SecureStore(context).remove("box_refresh", "box_access", "box_expires")

    fun newState(): String = UUID.randomUUID().toString()

    fun authorizeUrl(context: Context, state: String): String {
        val clientId = SecureStore(context).get("box_client_id") ?: error("Box Client ID missing.")
        return "https://account.box.com/api/oauth2/authorize?response_type=code" +
            "&client_id=${encode(clientId)}&redirect_uri=${encode(REDIRECT_URI)}&state=${encode(state)}"
    }

    fun openCallbackServer() = ServerSocket(PORT, 5, InetAddress.getByName("127.0.0.1"))

    /** Blocks until the browser returns to localhost, then returns the authorization code. */
    fun awaitCode(server: ServerSocket, state: String): String {
        server.soTimeout = 5 * 60 * 1000
        while (true) {
            server.accept().use { socket ->
                socket.soTimeout = 5000
                val line = runCatching {
                    val reader = socket.getInputStream().bufferedReader()
                    val first = reader.readLine()
                    while (!reader.readLine().isNullOrEmpty()) { /* drain headers */ }
                    first
                }.getOrNull()
                val target = line?.split(" ")?.getOrNull(1)
                val uri = target?.let { Uri.parse("http://localhost$it") }
                val ours = uri?.path == "/callback" && uri.getQueryParameter("state") == state
                val code = if (ours) uri?.getQueryParameter("code") else null
                val text = if (code != null) "Box connected. Return to ENRAL OCRAIN." else "Box was not connected."
                runCatching {
                    socket.getOutputStream().write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\n\r\n$text")
                            .toByteArray()
                    )
                }
                if (code != null) return code
                if (ours) error(uri?.getQueryParameter("error_description") ?: "Box access was denied.")
            }
        }
    }

    fun exchangeCode(context: Context, code: String) =
        requestToken(context, mapOf("grant_type" to "authorization_code", "code" to code))

    /** Refresh tokens are single-use, so refreshing is synchronized and saved at once. */
    @Synchronized
    fun accessToken(context: Context): String {
        val store = SecureStore(context)
        val cached = store.get("box_access")
        val expires = store.get("box_expires")?.toLongOrNull() ?: 0L
        if (cached != null && System.currentTimeMillis() < expires) return cached
        val refresh = store.get("box_refresh") ?: error("Box is not connected.")
        requestToken(context, mapOf("grant_type" to "refresh_token", "refresh_token" to refresh))
        return store.get("box_access") ?: error("Box did not return an access token.")
    }

    private fun requestToken(context: Context, fields: Map<String, String>) {
        val store = SecureStore(context)
        val all = fields + mapOf(
            "client_id" to (store.get("box_client_id") ?: error("Box Client ID missing.")),
            "client_secret" to (store.get("box_client_secret") ?: error("Box Client Secret missing."))
        )
        val body = all.entries.joinToString("&") { "${it.key}=${encode(it.value)}" }
        val connection = (URL("https://api.box.com/oauth2/token").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val ok = connection.responseCode in 200..299
            val text = (if (ok) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) {
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (json?.optString("error") == "invalid_grant") disconnect(context)
                error(json?.optString("error_description")?.ifBlank { null } ?: "Box login failed (HTTP ${connection.responseCode}).")
            }
            val json = JSONObject(text)
            store.put("box_refresh", json.getString("refresh_token"))
            store.put("box_access", json.getString("access_token"))
            store.put("box_expires", (System.currentTimeMillis() + (json.getLong("expires_in") - 120) * 1000).toString())
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
}
