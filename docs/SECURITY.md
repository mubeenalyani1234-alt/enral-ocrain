# Security notes

## User credentials

- OpenRouter API keys are entered by each user in the app and stored using Android Keystore-backed encryption.
- Dropbox access and refresh tokens are obtained through the user's OAuth authorization flow.
- Google Drive authorization is requested through the Android Google Identity flow.
- Credential preferences are excluded from Android cloud backup and device transfer because their encryption key is device-bound.

## Never commit credentials

Do not commit API keys, OAuth client secrets, access tokens, refresh tokens, signing keys, or keystore files. If a credential is exposed, revoke it with its provider and create a replacement. Do not paste replacement secrets into source files or public issue reports.

## Distribution

A key entered into an APK can be extracted by a determined device owner or from a compromised device. A public multi-user service should use a protected backend with per-user authorization, quotas, monitoring and rate limits. Do not ship a shared OpenRouter key in the APK.

## Cloud backup

Each user must authorize their own cloud account. Never embed a personal Dropbox token or Google access token in the application.
