#!/usr/bin/env bash
set -euo pipefail

GRADLE_FILE="app/build.gradle.kts"
MANIFEST_FILE="app/src/main/AndroidManifest.xml"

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

if grep -Eq 'android:usesCleartextTraffic="true"' "$MANIFEST_FILE"; then
  fail "Cleartext HTTP traffic must not be enabled in the app manifest."
fi

echo "Release safety checks passed: API 26 floor, SDK target, backup exclusions, no token-shaped secrets, HTTPS-only manifest policy."
