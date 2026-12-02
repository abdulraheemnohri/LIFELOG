# Implementation status

## Implemented foundations

- Kotlin Multiplatform Android + JVM desktop project and shared Compose UI.
- Adaptive navigation and the interactive in-memory diary prototype (create/edit/delete/search, mood, tags and favorites).
- Deterministic local statistics; no AI or analytics SDK.
- SQLDelight schema and generated database configuration for diary records.
- SQLite platform drivers: Android uses the app database; desktop stores `.lifelog/lifelog.db` in the user's home directory.
- `SqlDelightDiaryRepository` implements the repository contract with CRUD operations and tag escaping.
- Common tests cover repository create/read/update/delete and tag serialization round-trip.

## Important integration and security limits

- The SQLDelight repository is implemented but the current Compose screen still uses an in-memory list. The UI does not yet load or save through this repository; app entries can still disappear when the process closes.
- SQLite currently stores diary text as plaintext. Do not enter sensitive real diary content until the encrypted vault and key lifecycle are implemented.
- No AES-GCM / Argon2id implementation is wired. Vault creation, biometric key release and recovery are not enabled.
- No media capture/encryption, export/import, reminders, digital legacy, authenticated pairing or sync transport is implemented.
- Settings are UI state only and are not persisted.
- CI has been triggered for the SQLDelight milestone. Android and Windows compile/test status is not yet verified; no APK or installer is claimed.

## Next implementation gates

1. Wire repository into app lifecycle and UI with coroutine state, loading/error states, and durable settings.
2. Add platform key storage and vetted cryptographic libraries; implement encrypted-at-rest storage before real diary use.
3. Add schema migration tests and verify Android + Windows CI builds.
4. Implement media import/capture and encrypted media storage.
5. Implement goals, habits, mood, timeline, capsules, dreams and travel workflows.
6. Implement authenticated pairing, encrypted outbox/inbox and self-hostable relay.
7. Add export/restore, backup verification, device revocation and digital legacy.
8. Add accessibility, localization, UI tests and signed release pipeline.
