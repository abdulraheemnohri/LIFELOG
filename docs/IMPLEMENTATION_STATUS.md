# Implementation status

## Foundation milestone

This commit introduces a Kotlin Multiplatform Android + JVM desktop project skeleton, shared Compose UI, adaptive navigation (rail on wide windows; bottom navigation on compact windows), feature catalog, settings model, repository/crypto/sync boundaries, and a small common test suite.

## Not production-complete

- The current dashboard is a UI prototype. Diary creation buttons and feature cards are not wired to persistence or feature workflows.
- No SQLDelight adapter is wired yet; no data durability is claimed.
- No AES-GCM / Argon2id implementation is wired. Vault creation and biometric key release are not enabled.
- No media capture, file encryption, export/import, reminders, digital legacy, device pairing, or sync transport is implemented.
- Settings currently demonstrate UI state only and are not persisted.
- Android/Windows builds and tests must run in CI before release. No APK or installer is claimed.

## Next implementation gates

1. Add persistent SQLDelight schema, migrations and platform drivers.
2. Integrate maintained cryptographic providers and complete key lifecycle/recovery tests.
3. Implement diary editor, search, calendar, tags, favorites and conflict-safe revision history.
4. Add media import/capture and encrypted media storage.
5. Implement goals, habits, mood, timeline, capsules, dreams and travel workflows.
6. Implement authenticated pairing, encrypted outbox/inbox and self-hostable relay.
7. Add export/restore, backup verification, device revocation and digital legacy.
8. Add accessibility, localization, UI tests, CI build matrix and signed release pipeline.
