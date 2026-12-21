# ENRAL OCRAIN — 100 Abilities Project

## Phase A: AI foundation

Repository: `mubeenalyani1234-alt/enral-ocrain`

Implementation branch: `feature/100-abilities-phase-a`

### API-key lifecycle

- The user enters an OpenRouter API key once in the app's settings UI (UI wiring is a later Phase A task).
- Store the key encrypted with AES/GCM using an AES key held by Android Keystore.
- The encrypted value and IV are stored in app-private SharedPreferences.
- App updates that preserve app data should retain the key.
- Uninstalling the app, clearing app data, or some device migrations can require entering the key again.
- Never hardcode the key in source code, APK resources, BuildConfig, GitHub Actions logs, or repository secrets for a client-side app.
- The key is sent only to OpenRouter over HTTPS when an online AI request is made.
- The key is never logged by this implementation.

### Online/offline policy

1. Try OpenRouter only when a key is configured and the user invokes online assistance.
2. If the key is missing, network is unavailable, or the provider fails, fall back to the existing local `AlarmAssistantEngine` / `AlarmCommandParser`.
3. A model response is an interpretation, not an executed operation.
4. Parse and validate all proposed alarm fields locally.
5. Show a preview and require explicit confirmation before create/edit/delete actions.
6. Do not let an AI response bypass exact-alarm permissions or Android scheduling constraints.

### Initial code delivered

- `SecureApiKeyStore.kt`: Android Keystore AES-GCM encrypted key storage.
- `OpenRouterClient.kt`: HTTPS chat-completions client using the OpenRouter free-model router (`openrouter/free`).
- This batch does not yet wire a settings screen or route AI results into alarm mutations.

### 100 ability categories

1. Advanced alarm commands (01–10)
2. OpenRouter text assistant (11–20)
3. Smart scheduling (21–30)
4. Alarm management (31–40)
5. Text intelligence (41–50)
6. Ringtone and sound (51–60)
7. Backup and cloud (61–70)
8. Automation and background (71–80)
9. Security and personalization (81–90)
10. Diagnostics and system abilities (91–100)

### Compatibility target

- minSdk 26 (Android 8.0)
- Existing Kotlin, Jetpack Compose, Room and Coroutines dependencies
- No new Gradle dependency required by this batch
