# LIFELOG

**Your private digital diary — Android first, Windows desktop companion.**

LIFELOG is an offline-first personal journal and memory workspace. It is designed to work locally without a LIFELOG account, required cloud backend, AI provider key, Firebase project, or paid hosting.

## Complete guide

**Product and screen blueprint:** [Complete Product, Screen, Features and UI/UX Blueprint](docs/COMPLETE_PRODUCT_BLUEPRINT.md)

**Android visual redesign:** [LIFELOG Android UI Redesign](docs/ANDROID_UI_REDESIGN.md) — shared design system, adaptive navigation, dashboard and phased screen redesign.

**Start here:** [Complete Project, Android and Windows Guide](docs/USER_AND_PLATFORM_GUIDE.md)

It explains the architecture, Android and Windows app workflows, setup/configuration, permissions, build commands, local OCR, backup, troubleshooting, and the current Android↔Windows sync limitation.

## Product principles

- Local-first: journal and local workspace use device storage.
- Privacy by design: vault-backed encryption protects diary/workspace record payloads; database IDs, timestamps and some settings remain visible.
- Android-first: Android receives platform feature work first; Windows has a separate desktop database and platform integrations.
- No required AI: core insights are deterministic local statistics.
- Portable formats: encrypted backup and sync foundations are being developed; cross-platform sync is not yet a supported feature.
- Donation-supported: voluntary donations; no mandatory subscription or advertising SDK is planned.

## Current app capabilities

- Journal CRUD, search, mood, tags and favorites.
- Local deterministic Life Insights, mood summaries, timeline and goal/workspace summaries.
- Tasks with due dates, priorities, progress tracking and Android local reminders.
- Income, expenses and monthly budgets with exact minor-unit arithmetic and per-currency summaries.
- Private quick notes with tags and search.
- Optional vault: first launch opens the dashboard; enabling a passphrase later encrypts existing diary/workspace records.
- Vault passphrase unlock and encrypted diary/workspace payloads when protection is enabled.
- Android encrypted attachment import/storage, image preview, voice/video capture import, encrypted backup/restore, biometric unlock, reminders and local OCR.
- Android experimental Wi-Fi/hotspot pairing and encrypted sync workflow; requires real-device QA and is not Windows-compatible yet.
- Windows desktop journal/workspaces with a separate SQLite database.
- Optional Windows Xiaomi-OCR-0 via a user-installed local Ollama service at `127.0.0.1:11434`.
- Android Urdu OCR is optional: download the verified Urdu Tesseract trained data in OCR settings; after installation, recognition is local/offline. Other bundled scripts include Latin, Devanagari, Chinese, Japanese and Korean.

Feature-by-feature detail: [Features](docs/FEATURES.md). Engineering state: [Implementation Status](docs/IMPLEMENTATION_STATUS.md). Current release-gate review: [Engineering Review — 2026-12-04](docs/ENGINEERING_REVIEW_2026-12-04.md).

## Technology

- Kotlin Multiplatform + Compose Multiplatform
- Android: Room / SQLite
- Windows: SQLite JDBC / SQLDelight
- Vault: Argon2id key derivation and AES-256-GCM authenticated encryption
- Android optional biometric wrapper: Android Keystore
- Android OCR: ML Kit and optional Tesseract Urdu model
- Windows OCR: optional local Ollama + Xiaomi-OCR-0

Do not implement cryptographic primitives manually. Review [Security Design](docs/SECURITY.md) before working on vault or sync code.

## Build locally

Requirements: JDK 17, Gradle 8.14.3, and Android SDK Platform 36 / Build Tools 36.0.0 for Android builds.

Android debug APK:

```powershell
gradle :composeApp:testDebugUnitTest
gradle :composeApp:assembleDebug
```

Windows desktop tests and portable app:

```powershell
gradle :composeApp:desktopTest
gradle :composeApp:createDistributable
```

The complete commands, output paths, ADB install command and CI artifact workflow are in the [Complete Guide](docs/USER_AND_PLATFORM_GUIDE.md#7-developer-setup-and-build).

## Important development limitations

LIFELOG is not a production security release. Android and Windows data stores are separate; raw database copying between platforms is unsupported. Android local sync is experimental and requires physical-device validation. Android↔Windows sync, complete Windows media workflows, background auto-sync, full conflict/deletion propagation, release signing and full accessibility/device QA remain unfinished. See [Android-first roadmap](docs/ANDROID_FIRST_ROADMAP.md), [Local Sync Protocol](docs/LOCAL_SYNC_PROTOCOL.md), and [Engineering Review](docs/ENGINEERING_REVIEW.md).

## Monetization

Core LIFELOG use is free. Donations are voluntary. No mandatory subscription or advertising SDK is planned.

## License

Apache License 2.0. See [LICENSE](LICENSE).
