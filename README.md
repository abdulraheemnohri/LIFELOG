# LIFELOG

**Your private digital diary — Android first, Windows next.**

LIFELOG is an offline-first personal journal and memory vault. The product direction is local-first, private, no-AI and donation-supported.

## Product principles

- Offline-first: journaling works without an account or internet connection.
- Privacy by design: diary and workspace record payloads use a passphrase-unlocked AES-256-GCM vault. Production hardening and platform key protection remain required.
- Android-first delivery: finish and verify the Android experience before further Windows feature work. Keep the data and sync formats portable for Windows later.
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
- Local encrypted sync foundation: Wi-Fi hotspot, Bluetooth Classic and USB/MTP archive hand-off

## Technology direction

- Kotlin Multiplatform + Compose Multiplatform
- Android: Room / SQLite local persistence\n- Windows: SQLite JDBC through SQLDelight
- AES-256-GCM and Argon2id using maintained cryptographic libraries
- Android Keystore and Windows DPAPI/CNG key protection
- Argon2id + AES-256-GCM encrypted sync archives; authenticated pairing and Windows client are pending

Do not implement cryptographic primitives manually.

## Current implementation status

The current application includes adaptive shared UI, diary CRUD/search, mood/tags/favorites, deterministic statistics, separate Room (Android) and SQLite/JDBC (Windows) persistence, and a passphrase-unlocked vault that encrypts diary and workspace record payloads before storage. Record IDs, timestamps and ordinary app settings remain visible in the local database. Android migrates legacy SQLDelight records into Room transactionally while preserving the old database file.

Android local-sync foundations now include a versioned archive codec, Argon2id-derived AES-256-GCM archive encryption, conflict-safe additive import, TCP transfer over the same Wi-Fi/hotspot network, Bluetooth Classic RFCOMM transport, and encrypted archive file helpers for USB/MTP transfer. **Sync is not yet exposed as a finished user workflow:** pairing approval, runtime permission UI, conflict resolution, media transfer and end-to-end device testing remain. The Android debug APK build and Windows desktop build are checked by CI, but every new commit must pass its own checks before being treated as verified.

This is still a development build, not a finished security product. Android Keystore integration, background lock lifecycle, encrypted media and settings, robust backup/restore, and full sync workflow remain outstanding. Do not store highly sensitive material until the security checklist is complete. See [Android-first roadmap](docs/ANDROID_FIRST_ROADMAP.md), [Implementation Status](docs/IMPLEMENTATION_STATUS.md), [Features](docs/FEATURES.md), [Security](docs/SECURITY.md) and [Local Sync Protocol](docs/LOCAL_SYNC_PROTOCOL.md).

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
