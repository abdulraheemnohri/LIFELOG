# LIFELOG Security Design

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
Use TLS 1.3 as transport protection. TLS is defense-in-depth; end-to-end encryption is the content confidentiality boundary. The relay must never receive the VMK, passphrase, unwrapped content key, or plaintext diary data.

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
