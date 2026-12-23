# ENRAL OCRAIN — device acceptance and release checklist

This checklist separates checks that have passed in GitHub Actions from checks that require a physical Android device or real provider authorization. A green CI build is not proof of device-level alarm delivery.

## Automated checks currently confirmed

- [x] Android lint completed successfully on the latest verified branch run.
- [x] JVM unit tests completed successfully on the latest verified branch run.
- [x] Debug APK assembly completed successfully on the latest verified branch run.
- [x] Lint, unit-test and debug-APK artifacts were uploaded by GitHub Actions.
- [x] Minimum SDK is configured as API 26.
- [x] Target SDK is configured as API 35.
- [x] OpenRouter model policy rejects non-free model IDs.
- [x] Alarm backup parser validates format, version, IDs, timestamps and recurrence types.
- [x] Built-in ringtone catalog contains 100 unique offline tones.
- [x] Android backup rules exclude device-bound credential storage.

## Twenty-two-step manual acceptance run

Run these checks on a physical device before calling the app release-ready. Record device model, Android version, result and evidence for every step.

1. Install the debug APK on Android 8 / API 26 and confirm first launch.
2. Install or upgrade on Android 11 and confirm existing alarm data remains visible.
3. Install or upgrade on Android 14+ and review notification and exact-alarm permission prompts.
4. Create an alarm one minute ahead, save it, leave the app and confirm it fires.
5. Force-stop only after understanding Android's force-stop alarm behavior; reopen and verify scheduling recovery.
6. Reboot the device and verify enabled alarms are restored by the boot receiver.
7. Deny exact-alarm access on Android 12+ and verify the alarm remains scheduled as an inexact fallback; grant access and verify precise scheduling.
8. Snooze an alarm, then edit, pause and delete it in separate runs; verify no stale snooze fires afterward.
9. Create a one-time alarm and confirm it disables after firing.
10. Create a daily alarm and confirm the next occurrence is scheduled after firing.
11. Create a weekly alarm with selected weekdays and verify the next date.
12. Create monthly and yearly alarms near month-end and leap-day boundaries.
13. Select each built-in ringtone category and preview multiple tones.
14. Select a custom system ringtone and confirm preview and actual alarm playback.
15. Test vibration enabled and disabled.
16. Confirm the ringing screen appears over the lock screen when Android permits full-screen alarm intents.
17. Test snooze, custom snooze duration, maximum snooze count and dismissal.
18. Test alarm volume ramp and confirm Android's device-level alarm volume is respected.
19. Export JSON, import it on a clean install and compare alarm fields and repeat rules.
20. Authorize a test Dropbox account, upload a backup, restore it and disconnect the account.
19. Authorize a test Google account, upload a Drive backup, restore it and revoke access.
22. Configure a user's own OpenRouter key, test a free model, test offline fallback and confirm paid model IDs are rejected.

## Known release gates

- Physical-device execution of the twenty-step checklist has not yet been evidenced by CI.
- When exact-alarm access is denied on Android 12+, ENRAL OCRAIN now retains the alarm using Android's inexact allow-while-idle fallback; delivery may be delayed until exact access is granted.
- Dropbox and Google Drive OAuth require provider-side app configuration and a real user authorization test.
- OpenRouter requires each user to supply their own key; do not embed a shared personal key in the APK.
- The current alarm data model stores one ringtone URI per alarm. Alternating dual-ringtone X/Y playback is not yet implemented.
- The current CI artifact is a debug APK, not a signed production release.
