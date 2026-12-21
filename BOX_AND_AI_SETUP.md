# Box backup + Docs + AI setup

## Box (free account)
1. Sign up: https://account.box.com/signup/developer
2. Developer Console: create a new app with OAuth 2.0 (user authentication).
3. Redirect URI: `http://localhost:8765/callback`
4. Enable the scope "Read and write all files and folders stored in Box", then save.
5. In the app: Box Backup > paste Client ID and Client Secret > Connect Box.
6. New phone: Restore first. Then turn on Automatic backup.

Never commit the Client Secret or any API key to GitHub.

Backups go to the "ENRAL OCRAIN Backups" folder. A dated copy is kept once per day before overwriting.
If Box is not used for 60 days, connect again.

## AI (free tiers)
- Gemini key: https://aistudio.google.com/apikey
- Groq key: https://console.groq.com/keys

Open My Docs > a document > paste the key > write the change > AI edit > Apply.
The model name can be changed in the app if a provider retires it.
Free-tier content may be used by the provider (Google says it is), so do not send private text.
