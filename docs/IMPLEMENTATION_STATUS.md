# Implementation status

## Implemented foundations

- Kotlin Multiplatform Android + JVM desktop project and shared Compose UI.
- Adaptive navigation and diary editor with create/edit/delete/search, mood, tags and favorites.
- SQLDelight schema and SQLite drivers for Android and desktop.
- Repository contract and SQLDelight adapter with CRUD and escaped tag serialization.
- Compose app bootstraps the local repository, loads existing diary records, and writes create/edit/delete/favorite changes through the repository.
- Android passes its Activity context to the database driver; desktop uses `.lifelog/lifelog.db` in the user's home directory.
- Local storage errors are surfaced in the journal UI.
- Desktop JVM tests cover repository create/read/update/delete, tag round-trip, and settings persistence round-trip.
- App preferences (appearance, compact layout, biometric preference, reminder preference, sync toggles and analytics preference) are persisted in a local SQLite settings table.
- Deterministic local statistics; no AI or analytics SDK.

## Important integration and security limits

- SQLite currently stores diary title/body/tags as plaintext. Do not enter sensitive real diary content until encrypted-at-rest storage and key lifecycle are implemented.
- Android debug assembly and Windows desktop/JVM test jobs have passed in CI for commit `40692a66`.
- CI successfully published the Android debug APK artifact on the first packaging run.
- Windows desktop compilation and packaging succeeded, but the first upload glob targeted the wrong output folder. The workflow now searches actual MSI/EXE/ZIP package outputs and fails clearly if none are produced; this fix is awaiting CI verification.
- No AES-GCM / Argon2id implementation is wired. Vault creation, biometric key release and recovery are not enabled.
- Persisted settings are local plaintext key/value preferences; security-sensitive controls are still UI preferences only and do not activate biometric key protection, reminders, or sync.
- No media capture/encryption, export/import, reminders, digital legacy, authenticated pairing or sync transport is implemented.
- No APK or installer is claimed until CI completes and artifacts are verified.

## Next implementation gates

1. Verify the new Android and Windows downloadable artifacts are produced by CI; resolve packaging issues.
2. Add platform key storage and vetted cryptographic libraries; implement encrypted-at-rest storage before real diary use.
3. Add explicit schema migration tests and migration/rollback handling for existing databases.
4. Implement media import/capture and encrypted media storage.
5. Implement goals, habits, mood, timeline, capsules, dreams and travel workflows.
6. Implement authenticated pairing, encrypted outbox/inbox and self-hostable relay.
7. Add export/restore, backup verification, device revocation and digital legacy.
8. Add accessibility, localization, UI tests and signed release pipeline.
