# ENRAL OCRAIN

Personal-use Android alarm app.

## Planned stack
- Kotlin
- Jetpack Compose
- Room
- AlarmManager
- WorkManager

## Build
Open this project in Android Studio with JDK 17 and Android SDK 35 installed.

> This is the initial project scaffold. Alarm scheduling, repeat rules, backup/restore, and update delivery are not implemented yet.


## Google Drive backup setup

Google Drive backup uses the Android Google Identity authorization flow and the Drive API's private `appDataFolder`. The app requests the non-sensitive `drive.appdata` scope only after the user taps a Drive backup or restore button. Short-lived access tokens are kept in memory and are not written to disk.

Before using cloud backup:

1. Create or select a Google Cloud project.
2. Enable the Google Drive API for that project.
3. Configure the OAuth consent screen and add the Google account used for testing as a test user if the app remains in testing mode.
4. Create an Android OAuth client for package name `com.enralocrain` and the SHA-1 signing-certificate fingerprint of the APK that will be installed.
5. Build and install an APK signed with that same certificate.

Official setup guidance:
- https://developer.android.com/identity/authorization
- https://developers.google.com/workspace/drive/api/guides/appdata

The cloud buttons perform manual upload and restore. Automatic background backup is not enabled yet. The app stores one backup file in its private Drive app-data area; it is not visible in the normal Drive file list.


## OpenRouter Free AI assistant

The text assistant can optionally use OpenRouter's free-model router. It uses the fixed model ID `openrouter/free`; the app does not offer paid model IDs or automatic paid fallback.

1. Create an API key at https://openrouter.ai/keys.
2. Open **AI Assistant** in ENRAL OCRAIN.
3. Paste the key into **OpenRouter API key** and tap **Save key**.
4. Enter a text alarm command and tap **Understand**.
5. Review the generated action preview and tap **Confirm action** to change alarms.

The API key is encrypted with an Android Keystore AES-GCM key and stored in the app's `noBackupFilesDir`. It is not committed to this repository or included in device backups. The app sends the user's command and current alarm labels, categories, and schedule details to OpenRouter when cloud interpretation is enabled. Removing the key returns the assistant to its existing offline parser.

**Free-only policy:** the app hardcodes `openrouter/free` and does not switch to paid models. Free-model availability, rate limits, and account eligibility are controlled by OpenRouter and can change. If the request fails, the existing offline parser is used for basic supported commands.
