# LIFELOG Encrypted Sync Protocol

## Design
Sync is optional. Each device commits changes locally first. A background sync worker sends encrypted, authenticated operation envelopes to a relay. The relay stores opaque ciphertext and encrypted media blobs only.

## Envelope
A versioned envelope contains:
- protocol_version
- vault_id
- device_id
- device_sequence
- previous_envelope_hash
- nonce
- ciphertext
- signature
- created_at

The client encrypts the payload with AES-256-GCM and signs the envelope with the paired device's Ed25519 key. The relay validates envelope shape, size limits, authentication metadata, sequence rules, and quotas without decrypting the payload.

## Automatic sync lifecycle
1. Commit the user's change to the local database.
2. Add a durable operation to the local sync outbox in the same transaction.
3. Wait until network connectivity is available and sync is not paused.
4. Encrypt and sign the operation locally.
5. Upload over TLS 1.3.
6. Relay stores ciphertext and returns an acknowledgement.
7. Paired devices fetch new envelopes, verify signatures and sequence/replay state, decrypt locally, and apply idempotently.
8. Retry transient failures with exponential backoff and jitter.

## Conflict policy
- Concurrent diary text edits must preserve both versions and ask the user to resolve them. Never silently use last-write-wins for diary body text.
- Mood logs and habit check-ins merge by stable IDs.
- Media uses encrypted content-addressed blobs.
- Deletes use signed tombstones that remain available long enough to reach active devices.
- Time capsule payloads remain encrypted until the client-side unlock time and user authorization.

## Privacy limitations
The relay may still observe metadata such as ciphertext size, approximate sync time, and device connectivity. Minimize metadata and consider size padding for sensitive payloads. Document residual leakage.

## Offline behavior
All writes remain local while offline. The durable outbox resumes when connectivity returns. Users can pause sync, inspect paired devices, revoke a device, and request a full encrypted export.
