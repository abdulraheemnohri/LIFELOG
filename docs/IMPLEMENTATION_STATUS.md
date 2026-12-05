# Implementation status

## Personal management workspaces\n\n- Added shared Tasks, Income & Expenses, and Quick Notes workspaces using the existing encrypted feature-record repository.\n- Task progress is stored as bounded integer metadata; task completion updates the persisted status. The overview derives active/completed/overdue counts locally. Android schedules one-time local due-date reminders with private generic notifications and reboot/time-change restoration.\n- Finance values are stored as integer minor units with currency/category metadata. Lifetime totals are calculated per currency; monthly budgets are separate records keyed to the month start and compare against same-month expenses. Bank import, recurring entries and currency conversion remain out of scope.\n- New workspaces are excluded from sync by default and have separate opt-in toggles in Sync options.\n\n## Implemented foundations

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
- Added a shared common Kotlin `SyncFrameCodec` v1 for the `LSYNC1` magic + big-endian bounded length + opaque payload frame; Android Wi-Fi, Bluetooth and USB/MTP paths now use the same codec. Common tests cover round-trip, invalid magic, truncated data, invalid lengths and trailing bytes.

## Platform database separation\n\n- The shared UI depends on `ManagedDiaryRepository` and a platform factory, not on a shared SQL driver. Android opens `lifelog-room.db` with Room 2.8.5, Room DAOs and schema export. Windows opens its independent `.lifelog/lifelog.db` through SQLite JDBC. The old Android `lifelog.db` file is left untouched.\n- Android Room schema is currently version 1. On first open, the app now imports existing Android SQLDelight diary entries, feature records and settings from the old `lifelog.db` into `lifelog-room.db` in a Room transaction. The old file is opened read-only and never deleted. A marker prevents repeated imports; failed imports do not write the marker and can be retried. This importer still needs device-level migration tests. Windows continues using its existing database.\n- Android and Windows builds are separate CI targets and use only their own runtime database implementation. Shared domain models, repository contract and UI remain common.\n\n## Implemented security components

- An in-memory `VaultController` now owns the unlocked session, encapsulates the master key behind record encrypt/decrypt operations, supports explicit lock/unlock, and enforces an inactivity deadline on vault access. Tests cover explicit lock, wrong passphrase, timeout expiry, activity refresh and locked-operation rejection. This is a lifecycle primitive only: the UI does not yet call it, and no timer/background lifecycle observer is wired.\n- `SettingsVaultMetadataStore` persists and reloads the versioned passphrase-wrapped vault envelope in the local settings table, with bounded hex encoding and malformed-data rejection. It stores only the wrapped envelope, not the master key or diary plaintext.

## Important integration and security limits

- Diary and workspace payload fields are encrypted before persistence through `VaultEncryptedDiaryRepository`. Stable row IDs, creation timestamps, ordinary app settings and schema metadata remain plaintext. Android Keystore/Windows DPAPI protection, encrypted media and backup are not yet implemented. The persisted vault envelope is passphrase-wrapped metadata only; it does not encrypt diary or feature records.
- The Windows desktop/JVM test task passes. The Windows packaging job previously failed because no native application image was being generated; CI now invokes Compose's `createDistributable` task, verifies the generated EXE, and uploads the portable app directory. This correction is pending a successful CI run.
- A storage-agnostic encrypted-record codec now wraps payloads in a versioned envelope and uses AES-GCM authenticated metadata (table, stable record ID and schema version) as length-prefixed AAD. It rejects malformed envelopes and binds ciphertext to its original record identity; desktop tests cover round-trip, nonce freshness, identity/version substitution and tampering. This codec is not yet called by the SQLDelight repository, so existing SQLite fields remain plaintext.
- A cryptographic foundation now exists: platform adapters use Bouncy Castle Argon2id (v1.3, 64 MiB, 3 iterations, parallelism 1) to derive a wrapping key and JCA AES-256-GCM with 96-bit random nonces / 128-bit tags to wrap a random 256-bit vault master key. A versioned envelope, AAD, unlock path and desktop tests cover wrong passphrase and tampering. This core is NOT yet connected to database records, persistent vault metadata, UI lock/unlock, Android Keystore, Windows DPAPI/CNG, recovery or secure migration. Do not treat diary data as encrypted.
- Persisted settings are local plaintext key/value preferences; security-sensitive controls are still UI preferences only and do not activate biometric key protection, reminders, or sync.
- Feature-record persistence is a data foundation only; dedicated per-module workflows, calendar scheduling, habit recurrence, media capture/encryption, export/import, reminders and digital legacy remain incomplete. Android local sync now has encrypted archive, shared bounded transport framing and Wi-Fi/Bluetooth/USB transport foundations, but authenticated pairing UI, change journal, deletion tombstones, media sync and end-to-end device tests remain. The frame codec is not a security handshake; LAN advertisement still does not imply a live authenticated receiver.
- Android artifact is a debug build, not a signed production release.

## Remaining implementation gates

1. Verify the portable Windows app artifact on the latest feature-record commit; the previous packaging workflow run produced both Android and Windows artifacts.
2. Harden the integrated vault with Android Keystore and Windows DPAPI/CNG, configurable inactivity settings, explicit transactional migration backup/rollback, and Android device lifecycle tests. Android now locks on Activity background and polls the five-minute idle deadline.
3. Add schema migration, transactional plaintext conversion, backup and rollback tests.
4. Implement photo/video/voice capture and encrypted media storage.
5. Build dedicated goals, habits, mood history, timeline, capsules, dreams and travel workflows.
6. Implement authenticated device pairing, encrypted sync outbox/inbox and a self-hostable relay.
7. Add encrypted export/restore, recovery verification, device revocation and digital legacy.
8. Complete accessibility, localization, UI tests, signing and release automation.


## Latest workspace milestone

- Added deterministic common-domain analytics for mood-by-day aggregation, goal completion/active/overdue summaries, time-capsule availability, and a unified newest-first timeline.
- Wired the mood calendar summary, goal progress, capsule sealed/available counts and cross-workspace timeline into the shared Compose UI.
- Added common tests for mood grouping, goal status/overdue calculations, capsule date boundaries and mixed-source timeline ordering.
- These additions do not make the underlying generic workspace forms specialized media, dream, travel or legacy workflows. They also do not implement recurring habit scheduling or encrypted capsule content.
- Target-date comparisons use the device's current local date. Mood calendar grouping converts each entry timestamp into the device's local time zone before assigning its calendar day; a fixed Asia/Karachi timezone boundary regression test covers UTC-to-local date rollover.

## Verification status for this milestone

- GitHub source commits were created for the analytics domain, tests, UI integration and feature matrix.
- A workflow run result was not available through the connected GitHub Actions query at the time of this update. Do not interpret the commits as a verified Android or Windows build until the repository's Actions page reports success.


## Follow-up workspace hardening

- Goal cards now provide a direct persisted "Mark complete" action.
- Future-dated time capsules no longer expose their body in the capsule card, cannot be opened through the edit action, and are excluded from the unified timeline until their target date.
- Added a regression test ensuring future capsules remain absent from the timeline.
- Normalized malformed vault-envelope hex decoding to consistently throw an argument-validation exception.
- These are application-level visibility controls, not cryptographic access controls. Database contents remain plaintext and can be read by someone with direct access to the app's private files.
- The connected GitHub status query returned no check statuses for the latest commit; Android and Windows build success is therefore unverified.


## Latest follow-up commits

- Added persisted one-tap goal completion from the Goals workspace.
- Hardened future-dated capsule visibility: body hidden in the workspace, editing disabled until the target date, and the capsule omitted from the cross-module timeline until then.
- Added regression coverage for the capsule timeline rule.
- Added vault metadata store tests for save/load/clear, malformed hex, odd-length values and oversized envelopes; added the multiplatform coroutine test dependency.
- Corrected malformed low-nibble vault metadata decoding to throw IllegalArgumentException consistently.
- No Android/Windows build result is confirmed for these commits yet. The GitHub status endpoint currently reports no checks for the inspected commit.


## Local encrypted vault integration milestone

- Added a common `VaultEncryptedDiaryRepository` decorator around Android Room and Windows SQLite repositories.
- The app now requires vault creation on first launch or passphrase unlock on subsequent launches before loading private records.
- Diary title, body, mood, tags and favorite state are encrypted as an authenticated record payload. Workspace feature, title, body, target date, status and tags are encrypted.
- Record IDs and creation timestamps remain plaintext for stable row identity and ordering.
- Existing plaintext rows migrate incrementally after vault creation/unlock. The migration is idempotent per row and can resume after interruption.
- Private record reads and writes are blocked while the vault is locked. A manual Lock action clears the visible in-memory record lists.
- Added common tests for migration/encryption round-trip, lock gating and wrong-passphrase rejection.
- This is not the final platform key-storage implementation: Android Keystore, Windows DPAPI/CNG, proactive background lock, encrypted media and encrypted backup remain outstanding.
- No build/test result is confirmed for this commit series yet. Verify Android and Windows CI before using this build with important personal records.


## Android vault lifecycle hardening

- Android Activity user interaction events refresh the vault's five-minute inactivity deadline.
- The Compose UI polls vault state every 15 seconds; when the deadline expires, it switches back to the vault gate and clears diary/workspace lists and editor state.
- Android Activity `onStop` locks the vault and clears private UI state when the app leaves the foreground (including app switching and screen lock).
- This is a best-effort application lifecycle control, not secure memory erasure. Decrypted values may remain in runtime-managed memory until reclaimed, and biometric/Keystore integration remains outstanding.
- Android and desktop CI must pass for the lifecycle changes before treating them as build-verified.


## Android Sync Center pairing UI milestone

- Added a Settings entry for the Android Sync Center.
- Added QR invite generation using 128 bits of cryptographically secure randomness, URL-safe Base64 encoding, and a five-minute expiry.
- Added QR rendering through ZXing and QR scanning through Google Play services Code Scanner.
- Added a manual pairing-code entry path using the same high-entropy token carried by the QR invite.
- The UI validates invite structure and expiry and clearly reports that a valid invite is not yet a paired device.
- This is pairing UI and invite-format groundwork only. Two-sided authenticated approval, network handshake, persistent device identity, revocation, and encrypted sync transfer remain unimplemented. No records are transferred by this screen.


## Android Sync options and same-Wi-Fi discovery milestone

- Added a persistent Sync Options screen accessible from Settings.
- Added preferences for same-Wi-Fi-only mode; Wi-Fi, phone hotspot, Bluetooth, USB/MTP and optional user-operated relay methods.
- Added automatic-sync preferences: enable/disable, interval, Wi-Fi-only condition, charging condition and app-open check.
- Added per-category include/exclude settings for diary, photos, videos, voice diaries, mood, goals/habits, timeline, time capsules, travel, dreams, settings and attachments.
- Added conflict-policy, import-confirmation and media-on-Wi-Fi preferences.
- Added Android NSD/mDNS service advertisement and local-network peer discovery controls in Sync Center.
- Added network-state permissions needed for Android service discovery.
- Important: preferences are persisted but do not yet schedule or perform automatic sync. Category selections are not yet applied to archive export. NSD discovery only finds a service advertisement; it does not authenticate, pair or transfer records. The secure pairing handshake, live sync receiver, WorkManager scheduler, tombstones, media pipeline and cross-device tests remain pending.


## Sync Center adaptive UX milestone

- Reworked the Android Sync Center dialog to use a near-full-width, max-640dp adaptive surface with a larger scrollable content area and rounded modern Material 3 styling.
- Added a compact Sync Center hero with local-network status, nearby-device and trusted-device counts, and clear local-only labeling.
- Existing sections retain their actions: make visible, discover peers, stop visibility, create/scan invite, validate manual code, inspect trusted device fingerprint/last-seen/last-sync and forget a device.
- UI copy explicitly distinguishes discovery and invite-format validation from authenticated pairing. It does not claim sync is active or transfer data.
- The shared framing milestone passed Android and Windows CI. The current UI changes are awaiting their own Android and desktop CI results.


## Android device identity foundation

- Added an Android installation identity based on Ed25519. The public key is encoded in X.509 form and its SHA-256 fingerprint is stable for that key; the device ID is derived from the public key rather than a random LAN advertisement ID.
- The Ed25519 PKCS#8 private key is stored only inside an AES-GCM envelope protected by a non-exportable AES-256 key in Android Keystore. The envelope is versioned, authenticated with fixed domain-separation AAD, length-bounded and rejects trailing bytes. The identity API can sign bounded exact transcript bytes and verify bounded peer signatures.
- This is a crypto/storage foundation, not complete pairing. The key has not yet been added to the handshake, the LAN service still advertises its existing presence ID, the fingerprint is not yet shown/compared in a two-device approval flow, and trusted-device persistence is not invoked. No sync receiver or transfer is enabled by this commit.
- Device-level tests are still required for key persistence across process restart, Keystore invalidation/recovery, signature interoperability across Android versions, and identity reset/re-pair behavior. Android and desktop CI must pass before treating this source addition as build-verified.


## Android authenticated-pairing cryptographic core

- Added a versioned Android handshake primitive with explicit initiator/responder roles, fresh 32-byte nonces, fresh X25519 ephemeral key pairs, Ed25519 installation identity signatures, and HMAC-SHA256 proof of the short-lived 128-bit invite token.
- The peer device ID is recomputed from its presented identity public key and checked before acceptance. Signature and token proof are checked before X25519 session-key derivation. The canonical transcript includes both role-ordered hello messages, proofs and signatures; HKDF-SHA256 derives a 256-bit session key bound to the invite secret and transcript.
- Inputs are length-bounded and proof comparison uses constant-time MessageDigest.isEqual. The derived key and transcript hash are caller-owned secret material and expose a clear method. The invite token is cleared by closing the handshake instance.
- This is a cryptographic core only. It is not wired to TCP/Bluetooth, QR scanning, two-sided approval, trusted-device persistence, replay/session state, confirmation messages, encrypted archive transfer, or UI. The existing discovery ID remains distinct from the cryptographic identity. Do not mark pairing or sync complete until those integrations and protocol tests are added.
- CI compile/test status is pending for this commit. Device interoperability tests, negative tests, one-time invite consumption and approval UI remain required.


## Pairing hello codec and local invite replay guard

- Moved the versioned pairing hello wire representation into common Kotlin code so Android and desktop can share the exact bounded format.
- Added common tests for round-trip fields, invalid roles and lengths, bad magic, truncation, trailing bytes and oversized messages.
- Android handshake encode/decode now delegates to the shared codec.
- Added an Android persistent invite replay guard. It stores SHA-256 digests of consumed invite tokens (not the raw tokens), prunes expired entries, bounds retained entries, and atomically persists a consumed token before allowing the caller to continue.
- The replay guard is a local building block only and is not yet invoked by QR/manual invite acceptance or the handshake flow. It does not replace server/receiver-side replay handling, active-session timeouts, or authenticated two-device approval.
- CI for the shared codec and Android adapter is still running; the replay guard commit has also triggered CI. Do not treat these latest changes as build-verified until those workflow runs finish successfully.


## Live Android authenticated TCP pairing exchange

- Added `AndroidAuthenticatedPairingChannel` for same-Wi-Fi / phone-hotspot TCP pairing. The initiator connects to a user-supplied host/port; the responder explicitly starts a bounded listener.
- The invite replay guard is now consumed only after a TCP connection is established and immediately before the cryptographic exchange, so merely scanning or validating a QR code does not burn the invite.
- The exchange sends bounded shared-codec hello frames, verifies the invite-token proof and Ed25519 installation identity, derives a fresh X25519/HKDF session key, and completes mutual HMAC key confirmation before returning a verified peer candidate.
- The candidate exposes the peer device ID and SHA-256 identity fingerprint. Trust persistence is a separate explicit `approveAndTrust(..., userApproved=true)` operation; closing the candidate clears its in-memory session key and transcript copy.
- The TCP socket is closed after pairing. This milestone does NOT yet provide an encrypted application-data channel, archive transfer, receiver-side import confirmation, a peer-approval screen, Bluetooth pairing, or Windows pairing. The current Sync Center UI is not yet wired to call this channel, so users cannot complete pairing from the UI yet.
- The responder currently needs the same still-valid invite payload/token supplied to the initiator. The UI must pass it through a secure local pairing flow and must never log or persist the raw token.
- Android/Windows CI is required to verify compilation after this change; device-to-device tests are still required for socket behavior, timeout handling, Android versions, and real network conditions.


## Encrypted sync record protection

- Added Android-only `AndroidSecureSyncRecordCodec`: AES-256-GCM records bound to the verified pairing transcript hash, with direction-separated nonce prefixes derived from the ephemeral session key.
- Every record carries a monotonically increasing 64-bit sequence number. Receive-side processing accepts only the exact next sequence, rejecting replay, gaps, reordering, truncation, oversized records and authentication failures.
- Each plaintext record is limited to 8 MiB; stream transport must wrap it with the existing `SyncFrameCodec` framing. Keys, nonce prefixes and transcript copies are cleared when the codec is closed.
- `AndroidAuthenticatedPairingChannel.VerifiedPeer.createRecordCodec()` now creates this codec without exposing the transcript hash to UI code.
- This remains a codec building block, not a completed live sync session: the current TCP pairing socket is closed after key confirmation, and no record channel, archive transfer, receiver import, or end-to-end sync UI is wired yet. Do not treat a successful pairing as evidence that records have synchronized.

## Persistent authenticated Android TCP sync session

- Added additive `connectSession(...)` and `acceptSession(...)` APIs. They complete the existing mutual-authentication and key-confirmation handshake, then retain the accepted TCP socket instead of closing it.
- Added `AndroidAuthenticatedSyncSession`. Its `send` method encrypts each bounded plaintext record with the transcript-bound AES-GCM codec and sends it inside the shared `LSYNC1` stream frame. Its `receive` method validates the frame limit and authenticates/decrypts the next ordered record before returning plaintext.
- Send and receive use independent locks so a caller can run full-duplex I/O. Closing the session closes the socket first to unblock a pending read, then clears codec secrets.
- The older `connect` and `accept` pairing-only APIs remain available and retain their original behavior.
- This is a transport API, not a finished sync feature: no LIFEARCH serialization/transfer, receiver import transaction, progress/cancellation protocol, UI approval flow, automatic discovery-to-session wiring, Bluetooth session, or Windows counterpart is connected yet. The caller must still obtain explicit user approval before persisting the verified peer as trusted. Device-to-device tests are required before relying on this on real diary data.

## Authenticated Android archive transfer foundation

- Added raw LIFEARCH export/import entry points intended only for use inside the authenticated session. The existing passphrase-encrypted LIFESYNC file/USB archive path remains separate.
- Added a stop-and-wait transfer protocol over `AndroidAuthenticatedSyncSession`: bounded manifest (maximum 128 MiB), 4 MiB chunks, per-chunk acknowledgements, ordered chunk indexes, final SHA-256 verification and completion acknowledgement. Each protocol message is separately protected by the session AES-GCM record layer.
- Added a 120-second read timeout after successful pairing so large archive chunks are not constrained by the shorter handshake timeout.
- Added Android unit coverage for multi-chunk transfer over a local TCP socket pair, in addition to record encryption/replay/tamper tests.
- The transfer returns plaintext archive bytes to the caller; callers must clear them after import. This transfer layer does not itself call the repository import method, show a user approval screen, resolve conflicts, or update last-sync metadata. Do not expose raw archive bytes in logs or persist them unencrypted.

## Explicit-approval sync coordinator

- Added `AndroidAuthenticatedSyncCoordinator` with separate sender and receiver operations. Both require an explicit `userApprovedPeer=true` decision before trusting the peer or transferring diary data.
- The coordinator stores the authenticated peer identity/fingerprint through the encrypted trusted-device registry, exports or receives a LIFEARCH payload through the encrypted chunk protocol, imports only after transfer verification, and updates last-sync metadata only after successful transfer/import.
- Session API now provides `approveAndTrust`; callers must show the exact peer fingerprint to the user before passing approval. The boolean is an API guard, not a substitute for a real confirmation UI.
- These services are not yet wired into MainActivity/Sync Center. Users still cannot initiate/approve a live session from the app UI. Device-to-device interoperability and interrupted-transfer recovery remain outstanding.

## Android authenticated Wi-Fi sync integration (experimental)

- Connected Sync Center actions to Android's persistent authenticated TCP session: the listener advertises the same port it accepts on, and a scanned invite connects to the discovered peer endpoint.
- Device discovery now uses the stable Ed25519 installation identity ID rather than a separate random LAN ID, so trusted-device presence can be matched to the authenticated peer identity.
- The UI displays the peer's SHA-256 identity fingerprint and offers explicit send, receive or reject actions. The listener can be stopped on app background/visibility stop.
- Added a bilateral approval exchange inside the encrypted session. Both devices must approve and select complementary directions (one sends, one receives) before archive transfer begins.
- Added a receiver import receipt. The sender does not mark last-sync successful until the receiver confirms repository import; the UI shows imported counts and conflict count on both sides.
- Trusted-device persistence now occurs after successful archive transfer/import rather than immediately after local approval.
- This is experimental Android-to-Android Wi-Fi/hotspot sync only. No physical-device interoperability test has been performed here. The current transfer is diary/workspace record-only: media, attachments, robust interrupted-transfer resume, conflict-resolution UI, background/automatic sync, Bluetooth pairing, USB automation and Windows implementation remain outstanding. Latest integration commits have not yet appeared in GitHub Actions, so do not mark this revision CI-verified until fresh runs pass.


## Android offline OCR milestone
- Expanded bundled Android OCR from Latin-only to Latin, Devanagari, Chinese, Japanese and Korean script engines. The selected script is stored locally and used for the next image-picker request.
- Added an Android unit test for the supported script catalog. The Journal also offers full-resolution camera capture through the system camera app using a narrowly scoped, non-exported FileProvider cache URI; temporary camera images are deleted after OCR completes. Urdu/Arabic-script recognition remains unsupported by ML Kit Text Recognition v2; no unsupported Urdu capability is claimed. The four additional bundled script models add an estimated ~16 MB across one ABI build according to Google's per-script size guidance.

- Added bundled Google ML Kit Text Recognition v2 and an Android system image picker.
- OCR runs on a background dispatcher on-device; no image is uploaded by this feature.
- Results are displayed in a review dialog and can prefill a new diary entry. The normal encrypted repository save path persists the text only after user confirmation.
- Xiaomi-OCR-0 model details and Windows 10 Ollama setup are documented in `docs/XIAOMI_OCR_0.md`. The 0.8B model is not embedded in the APK and is not yet connected to the LIFELOG app; Android native deployment and a consent-based desktop connector remain future work.
- Android OCR build/test status is pending a fresh CI run.


## Windows Xiaomi-OCR-0 local connector milestone

- Added a Windows desktop image picker and a local Ollama adapter using the Xiaomi-OCR-0 BF16 model tag `longwayxu/xiaomi-ocr-0:bf16`.
- Before each image is processed, the user sees a confirmation naming the local destination `127.0.0.1:11434). The connector accepts loopback HTTP only, disables redirects, rejects remote/LAN endpoints and credentials, limits images to 10 MiB and responses to 2 MiB, and applies a five-minute request timeout.
- The desktop OCR result uses the existing review dialog and pre-fills the normal diary editor; the encrypted repository is written only after the user saves.
- Added desktop unit tests for loopback endpoint restrictions and JSON response parsing.
- Model weights and Ollama are not bundled or silently installed. The optional model must be installed separately using `scripts/setup-xiaomi-ocr.ps1`.
- CI has not yet verified this milestone. No Windows build/test result or live Ollama inference test is claimed. The BF16 community model conversion is experimental; LIFELOG has not benchmarked accuracy or performance.

## Windows document OCR milestone

- Windows desktop OCR now accepts PNG/JPG/JPEG/WEBP images and PDFs through the user-selected file picker.
- PDFBox is included only in the desktop/JVM source set. PDFs are rasterized sequentially at 120 DPI and each page is submitted to the user's local Ollama instance running at 127.0.0.1.
- Bounds: PDF file 25 MiB, 1–20 pages, page dimensions no greater than 2,000 PDF points per side, rendered page image 10 MiB, each Ollama response 2 MiB and combined extracted text 8 MiB. HTTP redirects remain disabled and non-loopback endpoints are rejected.
- Each PDF page is labeled in the extracted result. The user reviews the result and explicitly saves it through the existing encrypted diary editor.
- Desktop unit tests cover supported extensions, PDF page-count and page-dimension validation. Actual model inference and large/complex PDF behavior remain unverified.
- Xiaomi-OCR-0 remains an optional local model; LIFELOG does not download weights or install Ollama automatically.
- Source revision for this milestone: `45a128536ba8`. No Actions run is currently associated with this commit; Android and Windows CI verification is pending.

## Configurable vault auto-lock milestone

- The vault controller now supports changing its inactivity timeout while unlocked without resetting the last-activity timestamp.
- Settings exposes 1, 5, 10, 15, 30 and 60 minute choices; the selection is stored in the local settings table and restored when the app opens.
- The setting is applied to the active vault session. Shortening the timeout can lock the vault at the next expiry check if the existing idle duration already exceeds the new limit.
- The controller enforces a hard range of 1–60 minutes; Android's foreground-exit lock remains in effect regardless of this setting.
- Desktop unit tests cover runtime timeout changes and invalid bounds.
- Source revision for this milestone: `657915f116ad`. CI verification for the latest revision is pending.



## Settings integrity cleanup

- Removed dormant biometric, reminders, sync-toggle and analytics preference state from the common UI. These values previously persisted booleans without activating the corresponding platform capability.
- The settings screen continues to explicitly identify biometric unlock and reminders as unavailable; sync and analytics descriptions remain informational rather than presenting nonfunctional switches.
- This is a correctness/privacy cleanup, not implementation of biometric unlock, reminders, automatic sync or telemetry. Android Keystore vault-key wrapping and Windows DPAPI/CNG remain separate release gates.
- Source revision: `296dd885b55f97803db3262db5e0b9b0da46a24c5bf33b9b9021fbec045b97c3`. CI verification is pending.

## OCR model controls and branding milestone

- Added a persisted `ocr.enabled` setting. Disabling OCR hides Journal OCR controls and prevents launching image/document recognition from the common UI; the preference is stored in the local settings repository.
- Android uses bundled ML Kit models and therefore does not require a separate model download. Its settings action explicitly reports that the models ship with the app and are available offline after installation.
- Windows Settings now exposes a download action that invokes the installed local Ollama CLI to pull `longwayxu/xiaomi-ocr-0:bf16`. Download output is streamed to the desktop process console; completion or failure is reported in a desktop dialog. Ollama must be installed separately; this is not a silent installation or a cloud upload. The model is approximately 1.8 GB.
- Added an Android vector launcher/round icon for LIFELOG.
- This milestone does not add Urdu/Arabic OCR, does not bundle Xiaomi-OCR-0 in the app, and does not make model downloads available on Android. Windows model download requires network access and a working Ollama installation.
- Source commits: `a247d3e2`, `a7fd3c8b`, `ef24c1b7`, `7dad5c05`, `34a59b3e`, `74666942`. CI/build verification remains pending.

## Vault passphrase rotation foundation

- Added a vault-manager operation that validates the current passphrase and re-wraps the same random vault master key with a new passphrase, fresh salt and AES-GCM nonce. Diary/workspace record ciphertext is not re-encrypted during this operation.
- Added a repository API that replaces the stored wrapped-key envelope while keeping the current unlocked session active.
- Added desktop crypto tests for master-key continuity and rejection of the previous passphrase, plus a common repository test that verifies encrypted diary records remain readable after rotation and reopening with the new passphrase.
- Passphrase rotation is currently an API/test milestone; a user-facing Settings dialog is not wired yet. Android Keystore biometric unlock and Windows DPAPI/CNG protection remain separate work.
- Latest code commit workflow was queued when checked; no successful build/test result is confirmed yet.

## Android encrypted backup and restore

- Added a complete Android encrypted backup service that exports every diary entry and workspace record, independent of the selective sync toggles.
- Backup files use the versioned LIFESYNC archive envelope with Argon2id key derivation (64 MiB, 3 iterations, parallelism 1) and AES-256-GCM authentication. The backup passphrase is entered by the user and is not saved by LIFELOG.
- Added Settings controls and Android Storage Access Framework file pickers for creating and restoring `.lifelog-backup` files.
- Restore verifies/decrypts and decodes the archive before writing. It is additive: new IDs are inserted, identical records are skipped, and same-ID/different-content conflicts are reported without overwriting existing records. The normal vault repository re-encrypts restored diary/workspace payloads under the local vault key.
- File import is capped at 128 MiB; the backup format does not include photos, audio, video, attachments, or platform database files. Keep the backup passphrase separately; losing it makes the backup unreadable.
- Android backup UI and service are committed, but CI and device-level SAF/restore testing must pass before treating this feature as release-verified.

- Backup regression coverage now checks that a wrong passphrase and a modified authenticated ciphertext are rejected before any record is imported; repeated restore is idempotent for matching IDs.
- Backup passphrase character arrays are zeroed by the archive service on both successful and failed encryption/decryption paths. This is best-effort memory hygiene, not a guarantee that all runtime copies are erased.


## Latest verified source state — 2026-12-03

- Android biometric vault unlock is implemented as an optional strong-biometric-only Android Keystore AES-256-GCM wrapper around the existing 256-bit vault master key. The passphrase envelope remains the recovery path. Device-level validation is still required.
- Android encrypted full-record backup/restore is implemented with a separate backup passphrase, authenticated encryption, additive import, conflict reporting and rollback handling. Attachment inclusion is now implemented in archive format v2; CI and device restore validation are still required.
- Android Wi-Fi sync includes authenticated device pairing, encrypted session records, bounded chunked archive transfer, import receipts and additive conflict-safe record import. Physical-device validation and media transfer remain outstanding; Bluetooth/USB and Windows interoperability are not complete.
- Media encryption primitives are implemented in the common vault repository. AES-GCM ciphertext is authenticated against the attachment ID; plaintext size is capped at 25 MiB. Common tests cover encryption/decryption, attachment-ID substitution, locked-vault rejection and payload bounds.
- Android now has an app-private encrypted attachment file store plus Room schema v2 metadata records. Metadata payloads (display name, MIME type, size and creation time) are encrypted with the vault key; the Room row links the opaque attachment ID to the diary entry. The repository coordinates add/list/read/delete and per-entry bulk deletion. Picker, attachment listing, image preview, individual deletion, diary-delete cleanup and encrypted backup/restore inclusion are now code-implemented. Secure Wi-Fi attachment transfer and Windows attachment support remain outstanding.
- The first CI run for the media primitives failed because the new attachment size/schema constants were not added to the repository companion object. This was corrected in a follow-up commit; the latest CI run for that fix is queued. Do not call this milestone build-verified until Android and Windows CI both pass.
- Do not estimate overall product completion as a single percentage: the feature catalogue includes several substantial workflows not yet built (media, recurring habits, dedicated mood history, reminders, capsule cryptographic release, digital legacy, and production sync). The Android core is substantially implemented, but LIFELOG is not release-complete.


- Attachment repository hardening: reads now decrypt authenticated metadata and compare the plaintext file length with the authenticated recorded size before returning bytes; mismatches zero the buffer and fail. A per-entry reconciliation operation removes stale metadata rows when encrypted files are missing. This is complemented by the Android picker, Journal listing/image preview, per-entry deletion cleanup and encrypted backup/restore; authenticated media sync and Windows support remain pending.


## Android attachment picker and diary lifecycle integration

- Added an **Add attachment** action to each saved Journal entry. The Android Storage Access Framework `OpenDocument` picker imports the selected document through the encrypted attachment repository.
- Import uses the unlocked vault instance, runs repository I/O off the main thread, and reports success/failure without exposing file contents or persisting the source URI.
- Diary deletion now invokes attachment cleanup first. If any encrypted attachment cannot be removed, the diary deletion is aborted rather than silently leaving orphaned media.
- The picker, attachment listing, image-only in-memory preview, individual deletion and diary-delete cleanup are code-committed; latest Android CI must pass before calling the change build-verified. Non-image document open/share, backup/sync inclusion and Windows attachment support remain outstanding.


## Android attachment browsing and preview integration

- Added attachment metadata listing in Journal cards, expandable/collapsible per entry, with display name, MIME type and approximate size.
- Added per-attachment encrypted deletion with list refresh after successful removal.
- Added image-only preview using authenticated repository reads and downsampled in-memory Bitmap decoding. Temporary plaintext byte arrays are zeroed after decode; the bitmap is recycled when the preview dialog closes. No plaintext preview file is written.
- Non-image document open/share, authenticated sync transfer, media lifecycle reconciliation beyond diary deletion, and Windows attachment support remain outstanding. The backup/restore integration is implemented; CI and physical-device validation are tracked separately.


## Encrypted attachment backup/restore implementation — 2026-12-03

- LIFEARCH v2 stores attachment metadata and file bytes inside the same authenticated encrypted backup payload as diary and workspace records. The vault master key is never included.
- LIFEARCH v1 remains readable; v1 archives restore with an empty attachment collection.
- Android export uses the unlocked vault-backed attachment repository, decrypts each file in memory, validates its authenticated metadata/size, and clears plaintext buffers after archive encryption.
- Android restore requires the unlocked vault and the attachment repository. It validates parent-entry references and duplicate IDs, caps each attachment at 25 MiB, caps aggregate attachment bytes at 120 MiB, and never writes plaintext attachment files to disk.
- Restore is additive and idempotent for identical attachment IDs/content. Conflicting IDs are reported instead of overwritten. Newly written attachments are removed if a later attachment write fails; diary/workspace records imported before a media failure are not part of a single cross-store transaction and may remain.
- Added codec tests for v2 attachment round-trip, missing parent/duplicate ID rejection, and v1 backward compatibility. These tests are committed but not yet confirmed by the latest Android CI run.
- Not implemented yet: attachment transfer through authenticated Wi-Fi sync, non-image document open/share, Windows attachment support, and physical-device backup/restore validation.


## Android reminder and permission integration — 2026-12-03
- Added daily reminder enable/disable and reminder-time controls to Settings. Values are persisted in the existing local settings repository.
- Added Android notification permission handling: Android 13+ requests POST_NOTIFICATIONS only after the user enables reminders; older Android versions do not prompt.
- Added an inexact AlarmManager RTC schedule, a generic notification channel/content that does not expose diary text, cancellation when disabled or permission is revoked, and reboot rescheduling.
- Reminder state/time are mirrored into app-private SharedPreferences so the boot receiver can restore scheduling without opening the diary database or vault.
- No exact-alarm permission, full-screen intent, wake lock, camera permission, or broad media permission was added.
- Physical-device verification (permission allow/deny, reboot, timezone changes, battery/doze behavior and notification channel settings) remains required. Inexact alarms can be delayed by Android power management.


## Authenticated Wi-Fi attachment sync — 2026-12-03
- Wired AndroidAttachmentRepository into the authenticated send/receive coordinator.
- Sender exports only selected MIME categories (image/photo, video, audio/voice, and other files), only for diary entries selected for sync. Category toggles default off.
- Receiver independently filters the incoming categories using its own settings. Attachments are not imported when their parent diary entry is excluded, conflicting, or absent locally.
- Media import is additive and ID-preserving: identical content is unchanged; differing content with the same ID is a conflict; no existing attachment is overwritten.
- Newly imported attachments are rolled back if a subsequent attachment write fails. All decoded/exported attachment byte arrays are cleared in finally blocks.
- The existing encrypted authenticated session protects the archive in transit; local media remains encrypted by the vault-backed attachment repository.
- Added MIME-category selection tests covering default-off behavior, each media category, generic files, and parent-entry exclusion.
- Remaining: receipt protocol still reports the existing record counts (no attachment-specific sender receipt field to preserve peer wire compatibility); physical two-device transfer, large archive and locked-vault behavior need device testing. Automatic background sync, Bluetooth and USB transports remain unimplemented.


## Encrypted attachment storage maintenance — 2026-12-03
- Added vault-gated storage inspection/repair action in Android Settings.
- Repository reconciles Room attachment rows with encrypted media files, removes missing-file metadata rows, calculates logical attachment usage, and cleans orphaned opaque media files after a 24-hour grace period.
- The store cleanup only touches its app-private attachment directory and only deletes stale files; no broad storage permission or external file access is used.
- Physical-device testing is still required for concurrent sync/import and interrupted-write recovery.

## Android UI and launcher polish

- Refreshed the shared Compose Material 3 color system for coordinated light and dark themes, with a consistent rounded shape scale.
- Updated the app header, compact bottom navigation and wide-screen navigation rail presentation.
- Refined the Journal welcome panel, OCR entry points, search/clear affordance, result count, mood chips and diary cards while retaining existing data and callback behavior.
- Added adaptive launcher icon foreground/background assets and a monochrome layer for Android themed icons; the manifest now references the adaptive icon resources.
- UI changes are committed but still require a successful CI run for the newest commit and physical Android visual/accessibility checks.

## Android encrypted attachment open/share
- Implemented non-image attachment Open with… and Share… actions from the Journal.
- Added a private, non-exported `AndroidAttachmentContentProvider` that streams a one-shot in-memory payload over a pipe with URI read grants; no plaintext temp file is written. Payload bytes are wiped after consumption or after a five-minute unused-payload expiry.
- Image attachments continue to use the in-app bitmap preview path. External apps receive the selected document only after the user explicitly chooses Open or Share; their subsequent handling is outside LIFELOG's security boundary.
- Still requires CI verification and real-device testing with multiple document MIME types and target apps.

## Android voice recording milestone — 2026-12-03
- Added a Journal Record action and a permission-on-demand microphone flow. `RECORD_AUDIO` is requested only after an explicit user tap; no camera or broad media permission was added.
- `AndroidVoiceRecorderSession` configures AAC/MPEG-4 capture and streams recorder output through a pipe to bounded memory; it does not create a plaintext audio file in cache or app storage.
- Recording is limited to 10 minutes and 25 MiB. On save, the in-memory bytes are immediately passed to `AndroidAttachmentRepository.add()` and zeroed in a `finally` block. Audio uses the existing encrypted attachment metadata/file store, backup/restore, sync category filtering, and explicit Open / share action.
- Pipe reader continues draining after the size limit is reached to avoid back-pressure deadlock; stop/cancel cleanup closes descriptors and clears buffered bytes.
- Added in-app playback for audio attachments with play/pause/resume, seek, elapsed/total time and replay. `MediaPlayer` reads from a custom in-memory `MediaDataSource`; playback bytes are cleared when the dialog closes. External Open / share remains available.
- CI and physical-device tests are required. No microphone/codec hardware result is claimed; verify permission denial, interruptions, headset routing, stop/cancel, and device-specific MediaRecorder behavior.

## Android video capture and playback — 2026-12-03
- Added a Journal Capture video action that launches `ACTION_VIDEO_CAPTURE` with a private FileProvider output URI, 120-second limit and low-quality preference. No camera permission is requested by LIFELOG; capture is performed by the system camera app.
- Capture output temporarily exists as plaintext in app-private `cache/video_capture`. The repository's bounded URI importer enforces the 25 MiB attachment limit, stores the media using the encrypted attachment repository, and the source cache file is deleted after success, failure or cancellation. Files left by process death are cleaned after 24 hours on a subsequent app launch.
- Added in-app video playback for encrypted video attachments with play/pause/resume, seek, time display and replay. `MediaPlayer` reads from a custom in-memory `MediaDataSource`; no decrypted video temp file is created for playback. External Open / share remains available.
- CI and real-device testing are required for the latest revision; system camera behavior and MediaPlayer codec support vary by device.

## Mood calendar and habit streak milestone — 2026-12-03
- Added `MoodCalendarModel` with Monday-first month cells, previous/next month navigation, mood aggregation and year-boundary shifting. The Mood workspace now renders an interactive calendar with selected-day details, color coding and monthly counts.
- Mood calendar data now excludes entries without a mood, so its mood-day and mood-entry totals represent actual mood logging.
- Added daily habit check-in records in the Goals workspace. Each habit gets one stable check-in record per local date; check-ins persist in the existing workspace repository and are not counted as separate goals or timeline events.
- Added deterministic current/best streak and total check-in calculations, including a grace rule that a streak remains current through yesterday if today's check-in is not yet completed.
- Added common tests for month grid/year rollover and habit streak behavior. Latest commit still requires CI completion and visual/device QA.

## Verified Android-first status — 2026-12-03

- GitHub Actions run [47098262139](https://github.com/abdulraheemnohri/LIFELOG/actions/runs/47098262139) completed successfully for commit `06984e4097d28a5ec656a9b8c287bacdd8e2a973f7ce51629bf9c2ba2b26ca4c`: both Android and desktop jobs passed.
- That run published the `lifelog-android-debug` APK artifact and `lifelog-windows-portable` artifact. These are CI artifacts, not signed production releases.
- Fixed a local sync transport memory-hygiene issue in the next commit: temporary framed USB/Wi-Fi/Bluetooth byte arrays and partially read payload/header buffers are now cleared in `finally` blocks, including exceptional reads and writes. Verification for this newer commit is pending.
- Android OCR bundles ML Kit v2 engines for Latin, Devanagari, Chinese, Japanese and Korean. Urdu is additionally supported through a separate optional Tesseract4Android engine with an explicitly downloaded, SHA-1-verified `urd.traineddata` file; other Arabic-script languages remain unsupported. Nastaliq and low-quality scan accuracy and device memory behavior still require physical-device validation.
- Same-Wi-Fi authenticated manual sync, QR/manual invite pairing, fingerprint approval, encrypted archive transfer, trusted-device persistence and attachment category selection have implementation foundations. Background automatic sync is still a saved preference only; Bluetooth and USB currently provide transport/file-handoff primitives rather than the same end-to-end authenticated session workflow.
- Android screen privacy protection is implemented as an opt-in persisted setting backed by `FLAG_SECURE`; screenshot, recording, casting and recent-app preview behavior still needs physical-device QA.
- Device-level acceptance remains open: two physical Android devices, permission denial/grant paths, Wi-Fi/hotspot loss, interrupted transfers, large attachments, vault lock during sync, backup restore rollback, camera/audio/video lifecycle, and Android OS reboot/timezone/doze reminder behavior.
- Windows remains a separate local-data application. Android-to-Windows encrypted sync requires a Windows implementation of the authenticated pairing/session and archive wire protocol; it is not yet an available cross-platform feature.

### Next implementation gates

1. Verify the local-sync buffer cleanup commit in Android and desktop CI.
2. Implement a real persistent automatic-sync worker only after trusted-device session credentials, user consent, network/charging constraints, and cancellation/retry semantics are safely integrated. Do not schedule background transfers from the current preference flags alone.
3. Validate optional Urdu OCR on physical devices, including model download interruption, hash mismatch, deletion, low-memory images and Nastaliq text. Extend the same model lifecycle only for additional scripts after their model provenance is verified.
4. Complete authenticated Bluetooth sync, then implement the matching Windows protocol. USB sync is out of scope; encrypted backup/restore remains separate.
5. Add instrumented/device tests and signed release packaging; keep the debug APK clearly labelled until then.


## Latest vault recovery implementation

- Added an independent random 256-bit recovery credential (64 hexadecimal characters) that wraps the existing vault master key with AES-256-GCM and domain-separated associated data.
- The raw recovery credential is displayed once and is never persisted. The encrypted recovery envelope is stored in the local settings database.
- The vault gate supports recovery-key unlock and resumes interrupted record migration. The Privacy & Security settings can generate or replace the credential; replacing it invalidates the previous one.
- Common tests cover generation, successful recovery unlock, revocation, and continued passphrase access.
- Scope limitation: the recovery envelope is not included in encrypted backup archives and does not support device-loss recovery. Keep a separate verified encrypted backup. Physical-device testing and the latest CI run remain release gates.


## Accessibility settings milestone
- Added a persisted app-level text-size preference with four choices (85%, 100%, 115%, 130%). The preference is validated on load, defaults safely to 100%, and scales the shared Material typography font sizes and line heights.
- The control is searchable under Experience using text-size, font or accessibility keywords. Android system font scaling remains supported independently.
- Latest implementation commit: `05ba39dc`. GitHub Actions verification is pending; physical-device testing remains required.


## USB sync scope decision

- Removed USB/MTP from Sync Options and from the Android local sync transport API. LIFELOG does not offer USB cable, MTP file hand-off, or USB-based device sync.
- Encrypted backup and restore remain separate features and may use Android system document/file-sharing workflows; this is not device sync.
- Legacy `sync.transport.usb` preference values are ignored and no longer displayed.


## Encrypted backup verification UI

- Added an Android Settings action to select an encrypted backup and run the existing authenticated, read-only archive verification service.
- The workflow reports diary, workspace and attachment counts/bytes; it does not import records or mutate the current vault.
- The file read remains capped at 128 MiB. The entered passphrase and temporary input buffers are cleared after verification. A successful preflight does not guarantee that a future restore will fit available storage or complete filesystem writes.
- CI and physical-device document-picker verification remain pending.


## Android attachment library milestone

- Added a read-only cross-entry attachment index using authenticated encrypted metadata and private encrypted media files.
- Added Settings → Privacy & security → Attachment library with filename/diary-ID search and MIME category filters (images, audio, video, other).
- Added explicit Open and confirmed Delete actions. Open reuses the existing Android attachment content-provider/preview path; Delete removes the encrypted file and its metadata row.
- Missing encrypted files are omitted from the library without automatic mutation; the existing Inspect & repair action remains the explicit reconciliation path.
- Added ciphertext buffer clearing while enumerating attachments. Device-level verification and Android/Windows CI remain pending.


## Sample data

- Added explicit, removable five-entry mood/journal sample data from Settings. Entries are labelled with a reserved sample marker and stable IDs; repeat loading does not duplicate them. Removal targets only those marked sample rows. Sample records are local diary data and follow the vault's existing persistence/encryption behavior.
