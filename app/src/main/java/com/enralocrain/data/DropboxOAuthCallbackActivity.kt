package com.enralocrain.data

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import android.net.Uri
import com.enralocrain.security.CredentialVault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Handles the registered Dropbox custom-scheme OAuth redirect and exchanges the PKCE code. */
class DropboxOAuthCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        if (uri == null || uri.scheme != "enralocrain" || uri.host != "dropbox-auth") {
            finish(); return
        }
        val error = uri.getQueryParameter("error")
        val code = uri.getQueryParameter("code")
        val returnedState = uri.getQueryParameter("state")
        val expectedState = DropboxOAuth.takeState()
        val verifier = DropboxOAuth.takeVerifier()
        val appKey = CredentialVault.get(DropboxOAuth.KEY_APP)
        DropboxOAuth.clearFlow()
        if (error != null || code.isNullOrBlank() || returnedState.isNullOrBlank() ||
            !DropboxOAuth.matchesState(returnedState, expectedState) || verifier.isNullOrBlank() || appKey.isNullOrBlank()) {
            Toast.makeText(this, "Dropbox authorization cancelled or invalid. Check app key and redirect URI.", Toast.LENGTH_LONG).show()
            finish(); return
        }
        Thread {
            val result = runCatching {
                val connection = (URL("https://api.dropboxapi.com/oauth2/token").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 20000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                }
                val body = listOf(
                    "code" to code, "grant_type" to "authorization_code",
                    "client_id" to appKey, "code_verifier" to verifier,
                    "redirect_uri" to DropboxOAuth.REDIRECT_URI
                ).joinToString("&") { (k,v) -> "${k}=${java.net.URLEncoder.encode(v, "UTF-8")}" }
                try {
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val text = stream?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= 64 * 1024) { "Dropbox authorization response is unexpectedly large." }
                            output.write(buffer, 0, count)
                        }
                        output.toString(Charsets.UTF_8.name())
                    }.orEmpty()
                    check(status in 200..299) { JSONObject(text).optString("error_description", "Dropbox token exchange failed ($status)") }
                    JSONObject(text)
                } finally { connection.disconnect() }
            }
            runOnUiThread {
                result.onSuccess { token ->
                    val access = token.optString("access_token")
                    if (access.isNotBlank()) {
                        CredentialVault.put(DropboxOAuth.KEY_ACCESS, access)
                        token.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                            CredentialVault.put(DropboxOAuth.KEY_REFRESH, it)
                        }
                        Toast.makeText(this, "Dropbox connected successfully.", Toast.LENGTH_LONG).show()
                    } else Toast.makeText(this, "Dropbox did not return an access token.", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(this, "Dropbox connection failed: ${it.localizedMessage}", Toast.LENGTH_LONG).show()
                }
                finish()
            }
        }.start()
    }
}
