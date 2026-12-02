# Implementation status

## Implemented foundations

- Kotlin Multiplatform Android + JVM desktop project and shared Compose UI. Android now uses a native Room database/repository; Windows uses its own SQLite JDBC/SQLDelight repository and retains `%USERPROFILE%/.lifelog/lifelog.db`.
- Adaptive navigation and diary editor with create/edit/delete/search, mood, tags and favorites.
- Windows SQLDelight schema and SQLite JDBC driver. Android's active storage path is Room (`lifelog-room.db`); the old Android SQLDelight driver is no longer used.
- Repository contract and SQLDelight adapter with CRUD and escaped tag serialization.
- Compose app bootstraps the local repository, loads existing diary records, and writes create/edit/delete/favorite changes through the repository.
- Android passes its Activity context to the database driver; desktop uses `.lifelog/lifelog.db` in the user's home directory.
- Local storage errors are surfaced in the journal UI.
- Desktop JVM tests cover repository create/read/update/delete, tag round-trip, and settings persistence round-trip.
- App preferences (appearance, compact layout, biometric preference, reminder preference, sync toggles and analytics preference) are persisted in a local SQLite settings table.
- Deterministic local statistics; no AI or analytics SDK.
- Shared typed feature-record model and SQLDelight CRUD storage for workspace records (timeline, goals, habits, capsules, dreams, travel and memory notes), including status, target date and tags; an additive database migration and repository tests were added.
- CI produces a downloadable Android debug APK (artifact retention: 14 days).

## Platform database separation\n\n- The shared UI depends on `ManagedDiaryRepository` and a platform factory, not on a shared SQL driver. Android opens `lifelog-room.db` with Room 2.8.5, Room DAOs and schema export. Windows opens its independent `.lifelog/lifelog.db` through SQLite JDBC. The old Android `lifelog.db` file is left untouched.\n- Android Room schema is currently version 1. On first open, the app now imports existing Android SQLDelight diary entries, feature records and settings from the old `lifelog.db` into `lifelog-room.db` in a Room transaction. The old file is opened read-only and never deleted. A marker prevents repeated imports; failed imports do not write the marker and can be retried. This importer still needs device-level migration tests. Windows continues using its existing database.\n- Android and Windows builds are separate CI targets and use only their own runtime database implementation. Shared domain models, repository contract and UI remain common.\n\n## Implemented security components

- An in-memory `VaultController` now owns the unlocked session, encapsulates the master key behind record encrypt/decrypt operations, supports explicit lock/unlock, and enforces an inactivity deadline on vault access. Tests cover explicit lock, wrong passphrase, timeout expiry, activity refresh and locked-operation rejection. This is a lifecycle primitive only: the UI does not yet call it, and no timer/background lifecycle observer is wired.\n- `SettingsVaultMetadataStore` persists and reloads the versioned passphrase-wrapped vault envelope in the local settings table, with bounded hex encoding and malformed-data rejection. It stores only the wrapped envelope, not the master key or diary plaintext.

## Important integration and security limits

- SQLite currently stores diary title/body/tags as plaintext. Do not enter sensitive real diary content until encrypted-at-rest storage and key lifecycle are implemented. The persisted vault envelope is passphrase-wrapped metadata only; it does not encrypt diary or feature records.
- The Windows desktop/JVM test task passes. The Windows packaging job previously failed because no native application image was being generated; CI now invokes Compose's `createDistributable` task, verifies the generated EXE, and uploads the portable app directory. This correction is pending a successful CI run.
- A storage-agnostic encrypted-record codec now wraps payloads in a versioned envelope and uses AES-GCM authenticated metadata (table, stable record ID and schema version) as length-prefixed AAD. It rejects malformed envelopes and binds ciphertext to its original record identity; desktop tests cover round-trip, nonce freshness, identity/version substitution and tampering. This codec is not yet called by the SQLDelight repository, so existing SQLite fields remain plaintext.
- A cryptographic foundation now exists: platform adapters use Bouncy Castle Argon2id (v1.3, 64 MiB, 3 iterations, parallelism 1) to derive a wrapping key and JCA AES-256-GCM with 96-bit random nonces / 128-bit tags to wrap a random 256-bit vault master key. A versioned envelope, AAD, unlock path and desktop tests cover wrong passphrase and tampering. This core is NOT yet connected to database records, persistent vault metadata, UI lock/unlock, Android Keystore, Windows DPAPI/CNG, recovery or secure migration. Do not treat diary data as encrypted.
- Persisted settings are local plaintext key/value preferences; security-sensitive controls are still UI preferences only and do not activate biometric key protection, reminders, or sync.
- Feature-record persistence is a data foundation only; dedicated per-module workflows, calendar scheduling, habit recurrence, media capture/encryption, export/import, reminders, digital legacy, authenticated pairing and sync transport are not implemented.
- Android artifact is a debug build, not a signed production release.

## Remaining implementation gates

1. Verify the portable Windows app artifact on the latest feature-record commit; the previous packaging workflow run produced both Android and Windows artifacts.
2. Wire `VaultController` and `SettingsVaultMetadataStore` into app UI/lifecycle; protect vault keys with Android Keystore and Windows DPAPI/CNG. Then integrate the record codec into repository writes and add explicit transactional plaintext migration with verified backup/rollback.
3. Add schema migration, transactional plaintext conversion, backup and rollback tests.
4. Implement photo/video/voice capture and encrypted media storage.
5. Build dedicated goals, habits, mood history, timeline, capsules, dreams and travel workflows.
6. Implement authenticated device pairing, encrypted sync outbox/inbox and a self-hostable relay.
7. Add encrypted export/restore, recovery verification, device revocation and digital legacy.
8. Complete accessibility, localization, UI tests, signing and release automation.
