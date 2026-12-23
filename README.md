# ENRAL OCRAIN

ENRAL OCRAIN is an Android alarm application built with Kotlin, Jetpack Compose and Material 3. The project targets Android 8.0 (API 26) and newer.

## Current project areas

- Alarm creation, editing, scheduling, repeat rules, snooze and dismissal.
- Alarm history, home-screen widget and offline built-in ringtone catalog.
- Appearance preferences, including light/dark theme and accent selection.
- Local JSON backup and manual Google Drive / Dropbox backup flows.
- Optional OpenRouter assistant integration with a free-model-only policy.

Cloud providers and OpenRouter require each user to configure their own account credentials. Do not place personal API keys or cloud tokens in source code or a distributed APK.

## Build

Open the project in Android Studio with JDK 17 and Android SDK 35 installed.

```bash
gradle lintDebug
gradle testDebugUnitTest
gradle assembleDebug
```

The debug APK is not a signed production release.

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

## Cloud and AI integrations

Setup instructions, permissions, security notes and backup limits: [Integration setup guide](docs/INTEGRATIONS_SETUP.md).

## Continuous integration

GitHub Actions runs Android lint, JVM unit tests and debug APK assembly on pushes to the development branch and pull requests targeting `main`. Lint and test reports plus the debug APK are retained as workflow artifacts for 14 days when their steps succeed.


## Alarm permission fallback

On Android 12 and newer, Android may deny exact-alarm access until the user grants it in system settings. ENRAL OCRAIN keeps an enabled alarm scheduled with an inexact allow-while-idle fallback when exact access is unavailable. Android may delay this fallback, so grant **Alarms & reminders** access for precise delivery. Snoozes use the same fallback policy. Editing, pausing or deleting an alarm also cancels any pending snooze for that alarm.

## Diagnostics and release status

- [Alarm delivery troubleshooting](docs/ALARM_DELIVERY_TROUBLESHOOTING.md)
- [Release readiness and remaining gates](docs/RELEASE_READINESS.md)
