# ENRAL OCRAIN — release readiness

## Verified by the latest completed CI run

- Release-safety script completed successfully.
- Earlier branch-head CI completed Android lint, JVM unit tests and debug APK assembly successfully.
- API 26 minimum SDK and API 35 target SDK are guarded by CI.
- Alarm exact-permission fallback and stale-snooze cancellation are guarded by CI.
- Calendar recurrence and exact-alarm policy regression tests are included.

## Pending verification

- Current reliability-change CI run: in progress at the time this file was added.
- Physical-device checks on Android 8 / API 26, Android 11 and Android 14+.
- Exact-alarm denied/granted behavior and notification/full-screen-intent behavior on real devices.
- Reboot, force-stop/reopen, ringtone audio, vibration, snooze and stale-snooze cancellation.
- Live Dropbox, Google Drive and OpenRouter account authorization.
- Signed release build and installation/upgrade verification.

## Known product gaps

- Alternating dual-ringtone X/Y playback is not implemented.
- The GitHub Actions artifact is a debug APK, not a signed production APK.
- Exact-alarm permission fallback is intentionally inexact; Android can delay it.
- Cloud provider credentials must be authorized by each app user; personal keys/tokens must never be embedded in the APK.

Do not mark the app production-ready until all pending physical-device and provider-authorization checks have recorded results.
