# ENRAL OCRAIN integrations setup

## OpenRouter (free models only)

1. Install the app and open **Settings → OpenRouter AI**.
2. Create an API key in your OpenRouter account.
3. Paste it into the password field and choose **Save OpenRouter key**.
4. Choose **Test OpenRouter connection**. The app only accepts model IDs ending in `:free`; paid model IDs are rejected before a request is sent.
5. Use **Remove OpenRouter key** to clear the locally stored credential.

The key is encrypted with Android Keystore and stored in app-private preferences. Android cloud backup and device transfer explicitly exclude the encrypted credential preference file because its Keystore key is device-bound. The key is not committed to this repository or generated into BuildConfig. A key entered into a distributed APK can still be extracted by a determined device owner or from a compromised device. A public multi-user release should route requests through a protected backend with quotas and rate limits.

## Dropbox backup

1. Create a Dropbox API app in the Dropbox App Console.
2. Enable the **Full Dropbox** or an appropriately scoped app-folder access model and grant `files.content.read` and `files.content.write`.
3. Add this exact OAuth redirect URI to the app:
   `enralocrain://dropbox-auth`
4. In ENRAL OCRAIN Settings, enter the app's **App key** and choose **Connect Dropbox account**.
5. Complete the Dropbox authorization in the browser.
6. Use **Back up to Dropbox** or **Restore from Dropbox**. Restore asks for confirmation before replacing alarms.
7. **Disconnect Dropbox** clears the app key, access token, refresh token and pending OAuth state from this device.

Each person authorizes their own Dropbox account. Never distribute a personal Dropbox access or refresh token. The OAuth client app key is an identifier, not a secret.

## Backup format and limits

The backup is versioned JSON and contains alarm scheduling fields. Dropbox transfers are limited to 5 MiB. A restore validates the format, version, alarm IDs, trigger timestamps and repeat types before changing the local database. Imported labels are limited to 80 characters, repeat-day data to 128 characters, ringtone URIs to 2,048 characters, and categories to 24 characters. Newer backups also preserve an optional second ringtone URI; older version-1 backups without that field continue to restore with the second tone unset. These bounds protect local storage from oversized individual fields even when the overall backup is within the transfer limit.

## Build and CI

GitHub Actions runs release-safety checks, Android lint, JVM unit tests and builds a debug APK on pushes and pull requests. The debug APK is uploaded with a SHA-256 checksum; lint and unit-test reports are retained as workflow artifacts for 14 days. The workflow runs Android lint before unit tests and APK assembly. This workflow does not create a signed production release.

## Alarm sound defaults

New installations start alarms at 100% app playback volume. The Settings slider can reduce the starting level when a gradual ramp is preferred. Android's device-level alarm volume and Do Not Disturb settings remain controlled by the operating system.
