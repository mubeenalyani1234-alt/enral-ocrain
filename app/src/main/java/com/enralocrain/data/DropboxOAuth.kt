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

    private fun random(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
