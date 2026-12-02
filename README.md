# LIFELOG

**Your private digital diary for Android and Windows.**

LIFELOG is an offline-first personal journal and memory vault. Your diary remains on your devices. Optional synchronization uses end-to-end encryption so the relay stores ciphertext rather than readable diary content.

## Product principles

- Offline-first: core journaling works without an account or internet connection.
- Privacy by design: encryption keys remain under user control and are never uploaded to the sync relay.
- Cross-platform: Android and Windows desktop from a shared Kotlin Multiplatform codebase.
- No AI: Life Insights are deterministic statistics, not AI-generated analysis.
- Portable: encrypted backup, restore, and user-controlled digital legacy export.
- Donation-supported: no forced subscription for core features.

## Planned modules

- Daily diary, rich text, tags, search, calendar and favorites
- Photo, video and voice memories
- Mood tracker and deterministic Life Insights
- Life timeline and milestones
- Goals, habits and progress tracking
- Time capsules
- Dream journal and travel diary
- Digital legacy and encrypted archive export
- Automatic encrypted synchronization between paired devices

## Technology direction

- Kotlin Multiplatform + Compose Multiplatform
- SQLDelight / SQLite local persistence
- AES-256-GCM authenticated encryption
- Argon2id password-based key derivation
- Android Keystore and Windows DPAPI/CNG key protection
- X25519 authenticated device pairing; Ed25519 device signatures
- TLS 1.3 transport for the optional sync relay

Cryptographic implementations must use maintained libraries. Do not implement cryptographic primitives manually.

## Current implementation status

The current branch contains the shared Compose UI foundation, adaptive navigation, a diary editor, and deterministic local statistics. SQLDelight/SQLite storage is wired into the Compose journal: it loads existing records and persists create/edit/delete/favorite actions on device. Repository tests are in the desktop JVM test source set and cover diary CRUD, tag serialization, and settings persistence. Appearance and preference toggles are persisted locally. Android debug assembly and Windows desktop/JVM tests have passed in CI. The workflow successfully uploaded the Android debug APK. Windows packaging completed, and a corrected installer discovery/upload step is awaiting CI verification, and diary fields are currently stored as plaintext; do not use real sensitive content until the encrypted vault is implemented.

Encryption, secure recovery, media vault, pairing and sync are design contracts/planned work—not enabled production features. Do not store sensitive real diary content in this prototype. See [Implementation Status](docs/IMPLEMENTATION_STATUS.md), [Features](docs/FEATURES.md), [Security](docs/SECURITY.md) and [Sync Protocol](docs/SYNC_PROTOCOL.md).

## Build

The project currently uses a system-installed Gradle in CI; a Gradle wrapper and verified release build are still pending. Open the project in Android Studio with a compatible JDK/Android SDK, or use a system Gradle installation. Android debug build:

```bash
gradle :composeApp:assembleDebug
gradle :composeApp:run
```

Windows desktop development/build will use the Compose Multiplatform desktop tasks documented with the application module.

## Monetization

LIFELOG is free to use. Donations are voluntary and may be made through GitHub Sponsors or user-selected local payment methods. No advertising SDKs or forced subscriptions are planned.

## License

Apache License 2.0. See [LICENSE](LICENSE).
