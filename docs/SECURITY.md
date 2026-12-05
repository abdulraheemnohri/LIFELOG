# LIFELOG Security Design

## Android biometric vault unlock

- Optional Android-only biometric unlock uses an Android Keystore AES-256-GCM wrapping key configured for strong biometric authentication on every use.
- Only the encrypted vault master key and its GCM nonce are stored in app-private preferences; the Keystore wrapping key is non-exportable.
- The biometric prompt releases a temporary master-key copy into the existing in-memory vault session. The repository clears the supplied key array after transferring it.
- The original passphrase-wrapped vault envelope remains authoritative for recovery. Disabling biometrics removes only the biometric wrapper and does not change diary ciphertext or the vault passphrase.
- Biometric enrollment changes invalidate the Keystore wrapper. In that case LIFELOG falls back to passphrase unlock; the user can then enrol biometrics again.
- Biometric unlock is optional and unavailable on devices without an enrolled strong biometric. Windows continues to use the vault passphrase.

## Security goals
Protect diary text, media, backups, and sync payloads from network observers, relay operators, and unauthorized paired devices. This does not protect plaintext from malware on an unlocked device, a compromised operating system, screenshots, or someone using an already-unlocked session.

## Key hierarchy
1. Generate a random 256-bit Vault Master Key (VMK) using the platform CSPRNG.
2. Derive a wrapping key from the user's passphrase using Argon2id with a unique random salt and benchmarked parameters.
3. Wrap the VMK using AES-256-GCM with a fresh 96-bit nonce and versioned associated data.
4. Encrypt each record and media chunk with AES-256-GCM using a unique nonce and authenticated associated data (vault ID, record ID, schema version, content type).
5. Store only the wrapped VMK locally. Protect platform-held key material with Android Keystore and Windows DPAPI/CNG where available.

Never reuse a nonce with the same key. Never log passphrases, keys, decrypted diary text, or media contents.

## Device pairing
- Use a short-lived QR pairing session.
- Perform authenticated ephemeral X25519 key agreement.
- Bind the full pairing transcript and vault identity.
- Display a verification fingerprint/phrase on both devices.
- Require explicit user confirmation on both devices.
- Transfer vault key material only inside the authenticated encrypted channel.
- Support device revocation and key rotation.

Device identity signatures use Ed25519. Device private keys must be protected by platform key storage where possible.

## Sync transport
Current experimental Android local Wi-Fi sync uses an authenticated ephemeral X25519 exchange, Ed25519-signed transcript, HKDF-SHA256 session derivation and transcript-bound AES-256-GCM records; it does not currently use TLS. Any future relay transport must use TLS 1.3 as defense-in-depth while retaining end-to-end encryption. A relay must never receive the VMK, passphrase, unwrapped content key, or plaintext diary data.

## Local storage
- Encrypt database content and media at rest.
- Disable OS/cloud backup of raw vault files; offer explicit encrypted export.
- Use secure temporary files and remove decrypted temporary media promptly.
- Lock the vault after configurable inactivity.
- Avoid sensitive content in notifications, logs, crash reports, filenames, and analytics.

## Recovery
Provide a user-controlled recovery key or encrypted recovery package. Clearly warn that if all devices and recovery material are lost, encrypted data cannot be recovered. Never implement a hidden master key or server-side password reset that bypasses encryption.

## Release gate
Before production:
- Use maintained, audited cryptographic libraries.
- Test wrong passphrase, corrupted ciphertext, nonce uniqueness, replay, rollback, device revocation, key rotation, and recovery.
- Fuzz parsers and sync envelope handling.
- Run dependency and static analysis scans.
- Complete independent cryptographic and application security review.


## Current local vault implementation

The application now wraps both platform repositories with a common encrypted-repository boundary:

- A random 256-bit vault master key is wrapped by the user's passphrase using the existing Argon2id + AES-GCM envelope.
- Diary title/body, mood, tags and favorite state are encrypted as one authenticated record payload.
- Workspace feature, title/body, target date, status and tags are encrypted as one authenticated record payload.
- Stable row ID and creation timestamp remain visible to SQLite for identity and ordering. These metadata fields are not secret in this version.
- Existing plaintext rows are migrated incrementally after vault creation or unlock. Each encrypted row is recognizable and a later unlock can resume a partially completed migration.
- When a vault is configured, new record reads and writes are blocked while it is locked. Privacy-first startup now prompts for vault creation/unlock before private records are loaded into the UI. The setup gate still offers an explicit “Not now — continue without vault” opt-out, which enters unencrypted local mode. Existing plaintext rows migrate incrementally after vault creation/unlock; keep a verified backup before migration.
- The passphrase-wrapped vault envelope remains in the local settings table. It is not the plaintext master key.
- Vault creation/unlock clears caller-supplied passphrase arrays and temporary passphrase, wrapping-key, salt, wrapped-key and decoded-envelope buffers on completion/failure where those arrays are owned by the implementation. JVM-managed intermediate strings cannot be reliably erased.

## Current limitations and migration precautions

- Android optionally stores a biometric-authenticated AES-256-GCM wrapper of the vault master key. The wrapping key is non-exportable in Android Keystore and requires strong biometric authentication for each use. Windows continues to use the passphrase envelope; Windows DPAPI/CNG wrapping is not implemented.
- The vault passphrase is the recovery mechanism. Losing it means the vault cannot be unlocked; there is no password reset bypass.
- Settings and the database schema metadata remain plaintext. Record IDs and timestamps remain visible.
- Decrypted records are present in application memory while the vault is open. Android now refreshes the inactivity deadline on Activity user interaction, checks expiry every 15 seconds, and locks/clears visible UI state on Activity `onStop`. This does not guarantee secure memory erasure; values may remain in runtime-managed memory until reclaimed.
- The legacy migration is idempotent per row but is not one cross-platform database transaction. Keep a verified backup before first enabling the vault on important existing data.
- Android media attachments are encrypted at rest in app-private storage, with encrypted metadata, picker/list/preview/delete flows and archive v2 backup inclusion. Encrypted backup uses a separate passphrase and AES-GCM authentication; archive decoding validates record/attachment limits, duplicate IDs and attachment-to-entry references. Restore is additive and does not overwrite conflicting IDs. A non-destructive verifyEncryptedBackup preflight now authenticates and fully parses the archive and reports record/media counts without writing to the destination. It does not guarantee future storage capacity or platform file-write success. Physical-device restore/rollback testing and independent security review remain outstanding. Android biometric vault unlock is implemented but still requires physical-device validation across supported Android versions and biometric-enrollment changes. Experimental Android Wi-Fi sync uses authenticated X25519-derived AES-GCM sessions, but has not passed physical-device or independent security review.
- The security implementation requires Android and Windows build/test verification and an independent review before production use.


## Independent vault recovery credential

- Android and Windows shared vault code can generate a random 256-bit recovery credential, displayed as 64 hexadecimal characters.
- The credential wraps the existing vault master key directly with AES-256-GCM and domain-separated associated data. The encrypted recovery envelope is stored in the local settings database; the raw recovery credential is not persisted.
- The recovery credential can unlock the existing vault and resume an interrupted record migration without changing record ciphertext or the passphrase envelope.
- Generating a replacement overwrites the previous local recovery envelope. Settings also provides an explicit, confirmation-protected removal action; revocation deletes only the local wrapper and leaves diary ciphertext and the passphrase unchanged. The passphrase remains valid. A missing or revoked recovery envelope cannot be recreated from the recovery credential alone.
- This is a same-device passphrase recovery path, not a device-loss recovery system. The recovery envelope is not currently included in the encrypted archive export. Keep a separate verified encrypted backup.
- The recovery credential is displayed once. Anyone who obtains both the credential and the local recovery envelope can unlock the vault. No server or cloud recovery is involved.
- Common repository tests cover recovery-key creation, vault unlock, revocation, and continued passphrase access. CI and real-device verification are required before production use.

## Android foreground and idle locking

The Android Activity forwards user interaction and `onStop` events to the shared vault UI. Interaction refreshes the controller's five-minute idle deadline. A 15-second UI poll checks the deadline and returns to the vault gate when it expires. `onStop` locks immediately, covering app switching and screen lock. The idle timeout is configurable from 1 to 60 minutes in Settings and persisted locally. Optional Android biometric unlock uses a strong-biometric-bound Keystore AES-GCM key; the passphrase-wrapped vault envelope remains the recovery path. Biometric enrollment changes can invalidate the wrapper, in which case the user must unlock with the passphrase and enrol again.


## Media attachment security status — 2026-12-03

- Common vault code encrypts attachment bytes with AES-GCM using the attachment ID and schema version as authenticated record context. Plaintext is capped at 25 MiB.
- Android `AndroidEncryptedAttachmentStore` writes encrypted bytes only to app-private files, uses opaque SHA-256 filenames, validates file size before reads, syncs a temporary ciphertext file and atomically replaces the target. Attachment display name, MIME type and size metadata are encrypted under the vault key; the Room row still exposes the diary-entry relationship, opaque ID and creation timestamp. It does not write decrypted temporary media to disk.
- Android attachment persistence, metadata, import picker, image preview, deletion, document open/share and archive backup/restore are implemented. Archive v2 includes encrypted attachment bytes; v1 archives remain readable. Authenticated Wi-Fi attachment transfer exists in the experimental Android sync path, but still requires device QA. Windows attachment interoperability is not implemented.


## Read-only vault integrity audit

`VaultEncryptedDiaryRepository.verifyVaultIntegrity()` is a read-only audit available while the vault is unlocked. It attempts authenticated decryption of every encrypted diary and workspace payload and separately counts valid encrypted rows, unexpected plaintext rows, and encrypted rows that fail authentication or decoding. `isComplete` is true only when every persisted row is valid ciphertext and no plaintext row remains. The audit does not repair, rewrite, delete, or recover damaged data; keep an independent encrypted backup and investigate any non-zero plaintext or invalid counts. Settings exposes the audit while the vault is unlocked. It does not inspect attachments, plaintext settings, database metadata or external backup files.


## Encrypted backup verification

AndroidSyncArchiveService.verifyEncryptedBackup() decrypts the supplied archive in memory, authenticates its AES-GCM envelope, parses the complete LIFEARCH payload with the same bounds/identity/reference checks used by restore, and returns export time plus diary, workspace and attachment counts/bytes. It never writes to the destination repository. The caller-supplied backup passphrase and decrypted attachment buffers are cleared when the operation completes. A successful preflight is not a guarantee of sufficient free storage, successful filesystem writes, or a complete rollback after process termination; keep a second independent backup and test restore on a spare device.


## Backup restore failure handling

Android encrypted backup restore is additive: existing diary records, workspace records and attachment IDs are not overwritten. If attachment restoration fails after new records have been inserted, LIFELOG attempts to delete every attachment and record created by that restore, in reverse insertion order. Cleanup continues after an individual deletion fails; cleanup failures are attached to the reported restore exception, which explicitly warns when rollback is incomplete. This is compensating rollback, not a single ACID transaction across Room and encrypted file storage. A process kill, device shutdown, storage failure or concurrent writer can still interrupt cleanup. Keep a second independent backup and verify recovery on a spare device before relying on a backup as the sole copy.


## Desktop inactivity timer integration

- Windows desktop now forwards pointer events and keyboard preview events from the Compose window to the shared vault interaction signal. This refreshes the configured inactivity deadline while the user interacts with desktop controls.
- The desktop activity tracking and privacy-first startup changes have been committed to main. Android and desktop CI jobs are pending; treat them as unverified until they pass.
- This is inactivity activity tracking only. A separate desktop window-deactivation/background-lock policy and real Windows 10/11 lifecycle testing remain to be completed.


## Read-only backup preflight

The Android Settings “Verify backup file” action uses the same authenticated decryption and complete archive parser as restore, but does not write to the vault. It reports archive record and attachment counts. A successful verification proves archive authentication/structure only; it is not a restore simulation and cannot guarantee available storage, attachment filesystem writes, or future device compatibility. The user must retain the backup passphrase separately.
