# ENRAL OCRAIN — alarm delivery troubleshooting

## Alarm was saved but did not fire

1. Open Android Settings → Apps → ENRAL OCRAIN → Alarms & reminders (wording varies by device).
2. Allow exact alarms. Without this access, Android 12+ uses the app's inexact allow-while-idle fallback and may delay delivery.
3. Allow notifications. Android 13+ requires notification permission for the alarm alert notification.
4. Allow full-screen notifications / full-screen intents where the device exposes that setting. If disabled, Android may show only a notification instead of opening the ringing screen.
5. Check the device's alarm volume, Do Not Disturb rules, battery restrictions and manufacturer-specific auto-start controls.
6. Reopen ENRAL OCRAIN after force-stop. Android intentionally suppresses alarms while an app is force-stopped; reboot recovery is not a substitute for reopening it.

## Alarm was visible but silent

1. Check the device's alarm volume rather than media volume.
2. Preview the selected tone from the alarm editor.
3. If a custom ringtone URI is no longer accessible, select a new system ringtone or an offline built-in tone.
4. Check vibration separately; vibration is not proof that audio output is working.
5. Try the phone's default alarm tone to isolate a device-specific audio URI or codec issue.

## Snooze or deleted alarm behaves unexpectedly

- Snooze is scheduled with a separate PendingIntent and increments its count only after Android accepts the schedule.
- Editing, pausing or deleting an alarm cancels both the main alarm and its pending snooze.
- When exact-alarm access is unavailable, snooze uses an inexact fallback and can be delayed.

## After reboot or app update

The boot/package-replaced receiver reloads enabled alarms from Room and schedules future occurrences. Expired repeating alarms advance to the next future occurrence. If the app was force-stopped by the user or the operating system, open the app and verify the permission status.

## Diagnostic evidence to collect

When reporting a problem, include Android version, device manufacturer/model, app version, whether exact alarms/notifications/full-screen alerts are allowed, alarm repeat type, selected tone type (built-in or custom), and relevant timestamp. Never include API keys, access tokens or private account data.
