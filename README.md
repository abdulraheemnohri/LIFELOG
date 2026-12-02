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

## Security status

This repository is the project starting point. Do not treat the product as production-secure until the implementation, threat-model review, recovery flows, automated tests, and independent security review are complete. See [Security](docs/SECURITY.md) and [Sync Protocol](docs/SYNC_PROTOCOL.md).

## Build

Build instructions will be finalized with the application source and Gradle wrapper. Android debug builds will use:

```bash
./gradlew :composeApp:assembleDebug
```

Windows desktop development/build will use the Compose Multiplatform desktop tasks documented with the application module.

## Monetization

LIFELOG is free to use. Donations are voluntary and may be made through GitHub Sponsors or user-selected local payment methods. No advertising SDKs or forced subscriptions are planned.

## License

Apache License 2.0. See [LICENSE](LICENSE).
