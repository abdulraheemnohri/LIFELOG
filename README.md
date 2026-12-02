# LIFELOG

**Your private digital diary for Android and Windows.**

LIFELOG is an offline-first personal journal and memory vault. The product direction is local-first, private, no-AI and donation-supported.

## Product principles

- Offline-first: journaling works without an account or internet connection.
- Privacy by design: encryption is a required production gate; keys must remain user-controlled.
- Cross-platform: Android and Windows desktop from a shared Kotlin Multiplatform codebase.
- No AI: Life Insights are deterministic local statistics.
- Portable: encrypted backup, restore and user-controlled digital legacy are planned.
- Donation-supported: no forced subscription for core features.

## Product modules

- Daily journal, editor, tags, search, mood and favorites
- Photo, video and voice memories
- Mood history and deterministic Life Insights
- Life timeline and milestones
- Goals, habits and progress tracking
- Time capsules
- Dream journal and travel diary
- Encrypted archive and digital legacy
- Optional end-to-end encrypted sync

## Technology direction

- Kotlin Multiplatform + Compose Multiplatform
- Android: Room / SQLite local persistence\n- Windows: SQLite JDBC through SQLDelight
- AES-256-GCM and Argon2id using maintained cryptographic libraries
- Android Keystore and Windows DPAPI/CNG key protection
- Authenticated device pairing and ciphertext-only relay

Do not implement cryptographic primitives manually.

## Current implementation status

The current prototype has adaptive shared UI, diary CRUD/search, mood/tags/favorites and deterministic statistics. Android and Windows now select separate database implementations: Room on Android and SQLite JDBC on Windows. Android performs a one-time transactional import from the previous Android SQLDelight database into a new Room database while preserving the old file. CI builds the Android debug APK and Windows portable desktop app. Diary fields and settings are currently stored as plaintext; **do not use this prototype for sensitive real diary content**.

The remaining modules listed above are not represented as complete merely because navigation placeholders exist. Encryption, recovery, media vault, pairing, sync, backup and digital legacy are not yet enabled. See [Implementation Status](docs/IMPLEMENTATION_STATUS.md), [Features](docs/FEATURES.md), [Security](docs/SECURITY.md) and [Sync Protocol](docs/SYNC_PROTOCOL.md).

## Build

A system-installed Gradle is currently used in CI. Android debug build:

```bash
gradle :composeApp:assembleDebug
```

Run desktop repository tests:

```bash
gradle :composeApp:desktopTest
```

Create a portable Windows app image on Windows:

```powershell
gradle :composeApp:createDistributable
```

## Monetization

LIFELOG is free to use. Donations are voluntary. No advertising SDKs or mandatory subscriptions are planned.

## License

Apache License 2.0. See [LICENSE](LICENSE).
