# LIFELOG engineering review

Review date: 2026-12-02
Reviewed implementation head before documentation-only follow-ups: `4accb81ef0d1` (`main`)
Repository: `abdulraheemnohri/LIFELOG`
Branch: `main`

## Executive assessment

LIFELOG is a functional Android-first diary prototype with a shared Compose UI, separate Android and Windows persistence, a passphrase-unlocked record vault, and an experimental Android-to-Android authenticated Wi-Fi sync path. It is not production-ready and should not yet be used as the only copy of important personal records.

## Verified implementation areas

- Journal create/edit/delete, search, mood, tags and favorites.
- Goals and generic workspace record CRUD; deterministic local insights.
- Common UI and platform-specific SQLite persistence (Room on Android, SQLDelight/SQLite JDBC on Windows).
- AES-256-GCM encrypted diary/workspace record payloads under a passphrase-derived vault key.
- Android installation identity stored in an Android Keystore-wrapped envelope; trusted-device metadata encrypted with Android Keystore.
- Experimental Android Wi-Fi pairing: QR invite, Ed25519 identity signatures, X25519 ephemeral key agreement, transcript-bound session key, mutual key confirmation and replay guard.
- Experimental encrypted sync records with direction-separated nonces, sequence enforcement and AES-GCM authentication.
- Chunked LIFEARCH transfer with bounded archive size, per-chunk acknowledgements, digest verification, bilateral send/receive approval and receiver import receipt.
- Additive import that does not overwrite same-ID local records; conflicts are reported.
- LIFEARCH archive encoding and decoding reject blank or duplicate diary/workspace record IDs before import, preventing malformed archives from silently overwriting duplicate IDs during an upsert.
- Android debug APK and Windows portable app image are produced by CI on verified revisions.

## Release blockers

### High — data protection and recovery
- Vault metadata, settings, record IDs and timestamps are not all encrypted.
- The vault's master-key protection is not yet integrated with Android Keystore / Windows DPAPI or CNG. The Ed25519 identity and trusted-device store have separate Keystore protection; this does not mean the vault itself is Keystore-protected.
- Media attachments are not implemented as encrypted objects.
- Backup/restore and migration rollback need stronger verification and recovery testing.
- Decrypted content exists in process memory while the vault is unlocked.

### High — sync correctness and resilience
- Experimental Wi-Fi sync has not been tested between physical Android devices or across OEM/network variations.
- Conflict IDs are reported, but there is no user-facing conflict-resolution screen.
- There are no deletion tombstones or durable change journal, so deletions do not propagate.
- Interrupted transfers restart from the beginning; there is no resume protocol.
- Archive import uses best-effort rollback, not a single cross-database transaction.
- Media files, Bluetooth pairing, automatic USB transfer, background scheduling and Windows sync are not implemented.

### Medium — product completeness
- Manual pairing-code entry validates token format only; the operational path is QR scanning plus local peer discovery.
- Bluetooth Classic and USB/MTP are transport/file-handoff foundations, not a finished sync workflow.
- Reminders, recurring habit check-ins/streaks, biometric unlock, recovery key, localization and digital-legacy recipient workflows remain incomplete.
- Accessibility, rotation/process-death, low-storage and instrumentation coverage need dedicated testing.

## CI evidence and verification boundary

GitHub Actions run `46923960929` for commit `392e9b0edf4a` passed both jobs: Android sync-security unit tests + debug APK assembly, and Windows desktop tests + portable application image creation.

A later run, `46926865667` for commit `385b91c64ab9`, passed the Windows desktop tests and portable packaging but failed Android compilation at `AndroidSyncArchiveTransfer.kt:34` because an earlier sender-side digest fix referenced an undefined `output` variable. The follow-up source fix in `75064b1f44b7` corrected sender/receiver buffer selection, but no CI run for that fix was visible during this review. The subsequent Windows Xiaomi-OCR-0 connector, desktop tests and documentation commits also have no associated workflow run in the connected Actions listing. Therefore the current source head is not CI-verified. CI compilation is not a substitute for two-device sync testing, local Ollama inference validation or an independent security review.

## Recommended implementation order

1. Get a fresh Android + Windows CI pass for the latest branch head and fix every failure.
2. Add device-level Android pairing/sync tests: two phones, hotspot, wrong invite, replay, rejection, timeout, disconnect and process backgrounding.
3. Add a conflict-resolution UI and define record merge/deletion tombstone semantics.
4. Complete Android media encryption and transfer, backup/restore, and Keystore-backed vault key wrapping.
5. Complete Bluetooth and USB workflows only after the Wi-Fi protocol is stable.
6. Freeze a portable protocol and implement Windows pairing/import/export compatibility.
7. Complete accessibility, privacy, recovery and release-signing reviews before production release.

## Product and monetization

Keep core diary functionality offline-first and AI-free. Donation support can remain voluntary; do not add an ad SDK or mandatory subscription as a prerequisite for privacy or core journaling.

## OCR and latest verification boundary

- Android has bundled ML Kit Text Recognition v2: select one image through the system picker, recognize Latin-script text on-device, review the result, and explicitly add it to a new encrypted diary entry.
- Windows desktop now has a consent-gated Xiaomi-OCR-0 connector to the local Ollama process at 127.0.0.1:11434. It accepts selected images and PDFs (up to 20 pages), rasterizes PDF pages sequentially, rejects remote/LAN endpoints and redirects, bounds file/page/image/response/combined-text sizes, applies a request timeout, and routes output through the existing review/editor flow.
- Xiaomi-OCR-0 weights and Ollama are not bundled; the optional BF16 model is a community conversion and has not been benchmarked by LIFELOG. Urdu OCR, Android camera capture and Android native Xiaomi model inference remain unimplemented.
- Desktop unit tests cover loopback endpoint policy, response parsing, supported document extensions and PDF page bounds. No live Ollama inference, complex-PDF test or physical-device OCR test has been performed.
- Remaining high-priority release gates include Urdu/non-Latin OCR, PDF/image batching, real-device sync validation, conflict resolution, deletion tombstones, encrypted media and backups, platform-backed vault key protection, and Windows/Android sync interoperability.


## Latest document OCR implementation review

- Windows PDF OCR is implemented in the desktop/JVM source set with PDFBox 3.0.5; Android does not depend on PDFBox.
- PDF page rendering is sequential at 120 DPI. The connector enforces a 25 MiB source PDF limit, 20-page limit, 2,000-point maximum page dimensions, 10 MiB rendered-page image limit, 2 MiB per-response limit and 8 MiB combined-text limit.
- Extracted pages are labeled and passed to the existing review-before-save diary flow. The model and Ollama runtime remain user-installed and local; no cloud or LAN endpoint is accepted.
- Source revision reviewed: `45a128536ba8`. GitHub Actions reports no push workflow run associated with that revision at review time. Android compilation and Windows desktop tests/package are therefore unverified for this milestone.

## Multilingual and camera OCR review

- Android Journal now offers image selection and full-resolution camera capture through the system camera app. Camera output is written to a cache-only FileProvider URI and deleted after OCR processing; no camera permission is requested by LIFELOG because capture is delegated to the system camera app.
- Bundled ML Kit Text Recognition v2 supports Latin, Devanagari, Chinese, Japanese and Korean. Script choice is persisted in app-private preferences.
- Four additional bundled recognizers increase APK size. Google documents an approximate 4 MB per script per architecture size increase for bundled engines. Urdu/Arabic-script OCR remains unsupported by this implementation.
- An Android unit test covers the supported script catalog. No new CI run is associated with the source commits at review time; APK compilation and real camera capture remain unverified on a physical device.
- Google API reference: https://developers.google.com/ml-kit/vision/text-recognition/v2/android



## Settings integrity review

- Removed unused persisted preference state for biometric unlock, reminders, sync enablement/Wi-Fi-only and analytics. These settings did not activate the named capabilities and could misleadingly imply otherwise.
- Biometric unlock and reminders remain clearly marked unavailable; Android biometric unlock is not claimed. The vault remains passphrase-based, with the configured inactivity timeout and Android foreground-exit lock.
- This cleanup does not close the platform key-protection, backup/recovery, notification scheduling, automatic sync, or telemetry release gates.
- Source revision: `296dd885b55f97803db3262db5e0b9b0da46a24c5bf33b9b9021fbec045b97c3`; no CI result is claimed for this change.

## OCR model controls and launcher branding review

- Common settings now persist `ocr.enabled`; Journal OCR entry points are gated by this setting. This is a UI capability gate, not a runtime unload of the bundled Android ML Kit libraries.
- Android ML Kit recognizers are bundled dependencies. The Android model-management action reports that separate downloads are not applicable; no dynamic model downloader is claimed.
- Windows model download is delegated to `ollama pull longwayxu/xiaomi-ocr-0:bf16` through ProcessBuilder. The user must install Ollama first; the model download is optional and network-dependent. Recognition still permits only loopback Ollama.
- Added an Android vector launcher icon and configured it as the app and round icon. Desktop packaging icon branding is not yet configured.
- Download process execution, Windows model download, Android/Windows builds and UI behavior have not been verified by a fresh CI run or physical-device test.