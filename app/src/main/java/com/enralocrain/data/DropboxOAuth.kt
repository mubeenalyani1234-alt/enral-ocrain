package com.enralocrain.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.enralocrain.security.CredentialVault
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

/** Dropbox OAuth 2.0 Authorization Code + PKCE helpers. Register this redirect URI in Dropbox App Console. */
object DropboxOAuth {
    const val REDIRECT_URI = "enralocrain://dropbox-auth"
    private const val KEY_VERIFIER = "dropbox_pkce_verifier"
    private const val KEY_STATE = "dropbox_oauth_state"
    const val KEY_APP = "dropbox_app_key"
    const val KEY_ACCESS = "dropbox_access_token"
    const val KEY_REFRESH = "dropbox_refresh_token"

    fun start(context: Context, appKey: String) {
        require(appKey.isNotBlank()) { "Enter your Dropbox app key first." }
        val verifier = random(64)
        val state = random(24)
        CredentialVault.put(KEY_VERIFIER, verifier)
        CredentialVault.put(KEY_STATE, state)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val url = Uri.parse("https://www.dropbox.com/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", appKey)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("token_access_type", "offline")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state).build()
        context.startActivity(Intent(Intent.ACTION_VIEW, url))
    }

    fun takeVerifier(): String? = CredentialVault.get(KEY_VERIFIER)
    fun takeState(): String? = CredentialVault.get(KEY_STATE)
    fun clearFlow() { CredentialVault.remove(KEY_VERIFIER); CredentialVault.remove(KEY_STATE) }

    fun matchesState(returned: String?, expected: String?): Boolean {
        if (returned.isNullOrBlank() || expected.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            returned.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    fun disconnect() {
        clearFlow()
        CredentialVault.remove(KEY_ACCESS)
        CredentialVault.remove(KEY_REFRESH)
        CredentialVault.remove(KEY_APP)
    }

    /** Refreshes the short-lived access token using the user's long-lived refresh token. */
    fun getAccessToken(): String {
        val refresh = CredentialVault.get(KEY_REFRESH)
        if (refresh.isNullOrBlank()) {
            return CredentialVault.get(KEY_ACCESS)?.takeIf { it.isNotBlank() }
                ?: error("Connect your Dropbox account first.")
        }
        val appKey = CredentialVault.get(KEY_APP)?.takeIf { it.isNotBlank() }
            ?: error("Dropbox app key is missing.")
        val connection = (java.net.URL("https://api.dropboxapi.com/oauth2/token").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20000
            readTimeout = 20000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            val body = "grant_type=refresh_token&refresh_token=" +
                java.net.URLEncoder.encode(refresh, "UTF-8") +
                "&client_id=" + java.net.URLEncoder.encode(appKey, "UTF-8")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 64 * 1024) { "Dropbox token response is unexpectedly large." }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }.orEmpty()
            check(status in 200..299) { org.json.JSONObject(response).optString("error_description", "Dropbox token refresh failed ($status)") }
            val token = org.json.JSONObject(response).optString("access_token")
            require(token.isNotBlank()) { "Dropbox returned an empty access token." }
            CredentialVault.put(KEY_ACCESS, token)
            return token
        } finally { connection.disconnect() }
    }

    private fun random(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
