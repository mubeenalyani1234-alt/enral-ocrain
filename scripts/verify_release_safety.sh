#!/usr/bin/env bash
set -euo pipefail

GRADLE_FILE="app/build.gradle.kts"
MANIFEST_FILE="app/src/main/AndroidManifest.xml"
SCHEDULER_FILE="app/src/main/java/com/enralocrain/alarm/AlarmScheduler.kt"
SNOOZE_FILE="app/src/main/java/com/enralocrain/alarm/SnoozeReceiver.kt"
TIMING_POLICY_TEST="app/src/test/java/com/enralocrain/alarm/AlarmTimingPolicyTest.kt"
BACKUP_FILE="app/src/main/java/com/enralocrain/data/AlarmBackup.kt"
SNOOZE_POLICY="app/src/main/java/com/enralocrain/alarm/SnoozePolicy.kt"
BACKUP_TEST="app/src/test/java/com/enralocrain/data/AlarmBackupTest.kt"
SNOOZE_POLICY_TEST="app/src/test/java/com/enralocrain/alarm/SnoozePolicyTest.kt"

fail() {
  echo "Release safety check failed: $1" >&2
  exit 1
}

[[ -f "$GRADLE_FILE" ]] || fail "Missing $GRADLE_FILE"
[[ -f "$MANIFEST_FILE" ]] || fail "Missing $MANIFEST_FILE"

grep -Eq 'minSdk[[:space:]]*=[[:space:]]*26([[:space:]]|$)' "$GRADLE_FILE" \
  || fail "Minimum Android version must remain API 26 (Android 8.0)."
grep -Eq 'targetSdk[[:space:]]*=[[:space:]]*35([[:space:]]|$)' "$GRADLE_FILE" \
  || fail "Target SDK must remain explicitly configured to API 35."
grep -q 'android:fullBackupContent="@xml/backup_rules"' "$MANIFEST_FILE" \
  || fail "Legacy Android backup exclusions are not configured."
grep -q 'android:dataExtractionRules="@xml/data_extraction_rules"' "$MANIFEST_FILE" \
  || fail "Android 12+ data extraction exclusions are not configured."

if grep -RInE \
  --exclude-dir=.git --exclude-dir=build --exclude='*.md' \
  '(sk-or-v1-[A-Za-z0-9]{40,}|sl\.[A-Za-z0-9_-]{30,}|ya29\.[A-Za-z0-9_-]{30,})' \
  app; then
  fail "A token-shaped credential was found under app/. Remove it and rotate the credential."
fi

grep -q 'setAndAllowWhileIdle' "$SCHEDULER_FILE" || fail "Alarm scheduling must retain the inexact fallback."
grep -q 'setAndAllowWhileIdle' "$SNOOZE_FILE" || fail "Snooze scheduling must retain the inexact fallback."
grep -q 'SNOOZE_REQUEST_CODE_XOR' "$SCHEDULER_FILE" || fail "Cancelling an alarm must also cancel its pending snooze."
[[ -f "$TIMING_POLICY_TEST" ]] || fail "Exact-alarm permission policy regression tests are missing."
[[ -f "$BACKUP_FILE" ]] || fail "Backup import validation is missing."
[[ -f "$SNOOZE_POLICY" ]] || fail "Shared snooze-limit policy is missing."
[[ -f "$BACKUP_TEST" ]] || fail "Backup import regression tests are missing."
[[ -f "$SNOOZE_POLICY_TEST" ]] || fail "Snooze-limit regression tests are missing."
grep -q 'MAX_LABEL_LENGTH = 80' "$BACKUP_FILE" || fail "Imported alarm labels must have a strict length bound."
grep -q 'MAX_RINGTONE_URI_LENGTH = 2_048' "$BACKUP_FILE" || fail "Imported ringtone URIs must have a strict length bound."
grep -q 'secondRingtoneUri' "$BACKUP_FILE" || fail "Second ringtone backup compatibility is missing."
grep -q 'MIGRATION_6_7' app/src/main/java/com/enralocrain/data/AlarmDatabase.kt || fail "Second ringtone database migration is missing."
grep -q 'MAX_REPEAT_DAYS_LENGTH = 128' "$BACKUP_FILE" || fail "Imported repeat-day data must have a strict length bound."
grep -q 'SnoozePolicy.isLimitReached' "$SNOOZE_FILE" || fail "Snooze receiver must enforce the shared snooze limit."

if grep -Eq 'android:usesCleartextTraffic="true"' "$MANIFEST_FILE"; then
  fail "Cleartext HTTP traffic must not be enabled in the app manifest."
fi

echo "Release safety checks passed: API 26 floor, SDK target, backup exclusions, no token-shaped secrets, HTTPS-only manifest policy."
