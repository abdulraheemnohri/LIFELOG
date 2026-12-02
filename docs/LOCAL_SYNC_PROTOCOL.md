# LIFELOG local device synchronization

## Product direction

LIFELOG is Android-first. The Android application, data model, vault lifecycle, media handling, backup/restore and sync experience are completed and verified before Windows receives feature work. Windows remains a later client of the same portable sync protocol.

Synchronization is local-first. No LIFELOG cloud account, hosted relay, paid server or internet connection is required.

## Android transport foundation

`AndroidLocalSyncTransport` provides bounded, framed byte transfer over:

1. **Same Wi-Fi / phone hotspot:** Android Network Service Discovery (mDNS/DNS-SD) can advertise a LIFELOG endpoint and scan for LIFELOG peers on the current local network. Both phones should join the same Wi-Fi router, or one phone can enable its hotspot and the other join it. The authenticated Wi-Fi listener advertises and accepts on TCP port 38472. Discovery is not authentication: a QR invite, Ed25519 identity verification, X25519 key agreement, key confirmation and bilateral user approval are required before transfer. Hotspot activation and Wi-Fi credentials remain under Android system control.
2. **Bluetooth Classic:** RFCOMM client/server sockets use the LIFELOG service UUID. Both devices must be Bluetooth paired and Android Nearby devices permission must be granted. This transport is suited to small changes, not large media libraries.
3. **USB cable:** Android reads/writes a LIFELOG archive through the Storage Access Framework. Connect the phone to the computer and select Android File Transfer / File Transfer (MTP), then move the archive. This is an explicit file hand-off; it is not a claim that an Android app can silently mount every computer's USB/MTP filesystem.

All transports accept opaque byte frames only. They do not inspect diary data or decide which record wins. The common version-1 frame codec uses the exact `LSYNC1` magic, a 32-bit big-endian payload length, and a bounded opaque payload (maximum 128 MiB). Android Wi-Fi, Bluetooth and USB file hand-off now use this same framing implementation. The codec rejects bad magic, truncated headers/payloads, zero/oversized lengths and trailing bytes. Framing is not cryptographic authentication: it does not prove peer identity, prevent replay, or replace explicit approval.

## Security requirements before enabling Sync

The transport primitives are not a complete sync feature. The UI must not report devices as paired or sync as complete until all of these are implemented:

- A versioned portable LIFELOG archive format, independent of Room and SQLite schemas. Android now has a version-1 binary snapshot codec for diary and workspace records.
- End-to-end authenticated encryption of the complete archive before it reaches Wi-Fi, Bluetooth or a document provider. Android now encrypts archive payloads with Argon2id-derived AES-256-GCM keys from a separate pairing passphrase. Never send diary plaintext, a raw database file, or an unwrapped vault master key.
- A short-lived 128-bit QR invite, Ed25519-signed identity, fresh X25519 ephemeral key agreement, transcript-bound HKDF-SHA256 session key, mutual key confirmation, replay guard, AES-256-GCM record protection, sequence/replay checks and explicit approval on both devices. Live Wi-Fi sync uses the derived session key directly; Argon2id + AES-GCM remains the separate encrypted-file archive format.
- Device identity and replay protection, bounded decompression (prefer no compression initially), integrity verification, and an atomic import/rollback strategy.
- A preview of incoming changes and conflict policy. Never silently overwrite a newer local record.
- Durable per-record change tracking / tombstones so deletions synchronize correctly.
- Same protocol test vectors on Android and Windows before Windows sync is implemented.

## Conflict policy

The intended default is conservative: merge independent records by stable UUID; retain both copies when the same record was edited on both devices; propagate deletion tombstones only after peer acknowledgement; never use wall-clock timestamps alone as the sole conflict authority. A user-visible conflict screen resolves collisions.

## Current status

- Implemented: shared common Kotlin `SyncFrameCodec` v1 and regression tests for exact `LSYNC1` framing, payload length bounds, malformed headers, truncation and trailing bytes. Android Wi-Fi, Bluetooth and USB/MTP archive helpers now use this one wire codec.
- Implemented: Android TCP transport primitives for same Wi-Fi network / phone hotspot.
- Implemented: Android NSD/mDNS local-network service advertisement and peer discovery foundations, surfaced in Sync Center with make-visible, find-devices and stop-visibility controls. Each installation advertises the stable device ID derived from its Ed25519 installation public key; the same ID is verified by the authenticated handshake and used by the trusted-device registry. A discovered endpoint is not yet a trusted or paired device.
- Implemented: Android Bluetooth Classic RFCOMM framed transport primitives.
- Implemented: Android encrypted-archive file read/write helpers for USB/MTP hand-off.
- Implemented: Android binary archive codec for diary and workspace records, plus pairing-passphrase encryption/decryption.
- Implemented: additive import planner that skips identical records, reports same-ID conflicts and never silently overwrites existing content; failed imports attempt rollback of inserted rows.
- Implemented: Android manifest declarations for Internet and Bluetooth Classic connection permissions.
- Implemented: Android Sync Center entry in Settings, QR invite generation/display, QR scanning through Google Play services Code Scanner, and manual high-entropy pairing-code entry. A shared version-1 invite codec now validates the exact payload shape, ASCII URL-safe 22-character token, expiry and maximum five-minute remaining lifetime; unit tests cover round-trip, expiry, malformed tokens, unknown versions and excessive lifetime. Invite tokens contain 128 bits of randomness.
- Implemented: Android Keystore-backed AES-256-GCM encrypted local trusted-device registry, bounded/versioned metadata encoding, last-seen/last-sync fields, explicit-approval gate on the registry write API, and a Forget device action. The Sync Center displays saved peers as Available now only when their stable local device ID is discovered on the current LAN; otherwise it displays Offline.
- Implemented experimentally: Android authenticated TCP pairing, Ed25519 identity and fingerprint display, X25519/HKDF session establishment, encrypted ordered records, bilateral approval with complementary send/receive roles, bounded 4 MiB chunk transfer, receiver digest verification, import receipt and additive repository import. Trust is saved after successful import confirmation.
- Implemented: persistent Sync Options UI for same-network-only preference, Wi-Fi/hotspot/Bluetooth/USB/optional-relay preferences, automatic-sync interval/conditions, selected content categories, conflict policy, import confirmation and media-on-Wi-Fi preference. These are configuration values; the Android archive exporter/importer now filters diary and supported workspace records using the selected category switches. The media subtypes are still grouped under the existing Memories workspace and actual photo/video/audio files are not transferred yet. Network/transport toggles and scheduler preferences are not yet wired to background execution.
- Not yet implemented: user-facing encrypted export/import screens, end-to-end device-to-device integration tests, and Windows-compatible test vectors. Google Play services Code Scanner owns its camera flow; it does not require the app to request camera permission.

The QR flow now establishes an authenticated Android TCP session when both devices are on the same Wi-Fi/hotspot and one device is advertising/listening. The mDNS service ID is derived from the same Ed25519 installation identity used by the handshake. Both users must compare fingerprints and approve opposite transfer directions. Transfer completion is confirmed only after the receiver reports repository import. Availability still means 'seen during the most recent manual LAN scan', not continuous real-time reachability. This remains experimental: no physical-device test has been completed; conflict details are reported but not resolved in UI; there are no deletion tombstones, media transfer, background scheduling, Bluetooth pairing, USB automation or Windows sync implementation.


## Version-1 Android archive wire format

The transport frame starts with ASCII `LSYNC1` (6 bytes), a 32-bit big-endian payload length, then the opaque encrypted payload; the payload is bounded to 128 MiB and must consume the complete frame. The inner binary snapshot starts with ASCII `LIFEARCH`, a 32-bit big-endian version (1), export timestamp, diary-entry count and entries, then workspace-record count and records. Strings are UTF-8 with a 32-bit byte length; nullable strings use a boolean presence marker; tags use a bounded 32-bit count. Record and field sizes are validated before allocation.

The encrypted wrapper starts with ASCII `LIFESYNC`, one version byte, 16-byte Argon2id salt, 12-byte AES-GCM nonce, then authenticated ciphertext and tag. AAD is the fixed domain string plus header/version/salt. The separate pairing passphrase is not the LIFELOG vault passphrase by requirement; the vault master key is never exported. Windows must implement byte-for-byte compatibility with this format before cross-platform sync.


## Sync preferences

The Android Settings screen exposes a persistent Sync Options panel. It stores network preferences, transport preferences, background-sync conditions and interval, per-category include/exclude switches, conflict handling, import confirmation and media network restrictions in the local settings store. Until the sync engine is wired to these values, they are user preferences and do not trigger network activity or background transfer. The same-Wi-Fi discovery UI uses Android NSD/mDNS to find LIFELOG service advertisements on the current LAN; it does not automatically trust a discovered peer. Android's current target SDK is 36; Android's official guidance describes local-network runtime permission enforcement for apps targeting API 37+, so the permission model must be revisited before raising target SDK to 37. See the [Android local network permission guidance](https://developer.android.com/privacy-and-security/local-network-permission).


## Trusted devices and availability

Android stores trusted-peer metadata in a dedicated SharedPreferences envelope encrypted with an AES-256-GCM key held by Android Keystore. The registry has a versioned, bounded binary format and stores device ID, user-facing label, SHA-256 identity fingerprint, trust timestamp, last-seen timestamp, last successful sync timestamp and allowed transport labels. It does not store pairing invite tokens, vault passphrases or the LIFELOG vault master key.

The registry API requires an explicit approval flag and validates the identity fingerprint. It is intentionally not called by QR scanning or LAN discovery. Only the future authenticated two-device handshake may call it after both devices approve. Forget removes the selected peer from this local registry.

A device is marked Available now only when its stable installation ID is present in the latest same-LAN NSD scan. Otherwise it is Offline. This is a snapshot from a manual scan, not push presence or continuous reachability. The stable ID is broadcast in the local service name; it is not a secret or cryptographic identity. A cryptographic identity key and verified fingerprint exchange are still required before trusted pairing can be enabled.


## Android installation identity primitive

Android now has an Ed25519 installation identity primitive. Its X.509 public key is fingerprinted with SHA-256; its stable device ID is derived from the public key. The PKCS#8 private key is persisted inside a versioned AES-GCM envelope, with the wrapping AES-256 key held by Android Keystore and fixed domain-separated AAD. The API signs bounded transcript bytes and verifies bounded Ed25519 signatures.

This primitive is not yet part of the wire handshake. The existing LAN presence ID remains separate and must not be treated as a cryptographic identity. Before pairing can be marked complete, the protocol must bind both device IDs, both public keys, both fresh nonces, the invite secret, protocol version and role into a canonical transcript; authenticate that transcript in both directions; show and compare the peer fingerprint; require explicit approval on both devices; and only then persist the peer in the trusted-device registry. No identity key, invite secret or vault key may be transmitted in plaintext. The active advertised port must remain documented as discovery-only until the authenticated receiver is implemented.


## Pairing handshake core (Android implementation)

The Android-only handshake implementation uses a fresh X25519 ephemeral key pair and 32-byte nonce per hello. Each hello carries role, stable identity-derived device ID, Ed25519 public key, ephemeral public key, nonce, HMAC-SHA256 invite-token proof and Ed25519 signature over the exact canonical unsigned hello plus proof. The receiving side verifies bounds, device-ID/public-key binding, invite-token proof and identity signature before deriving a session key.

The session key is HKDF-SHA256 over the X25519 shared secret, with a salt derived from the invite token and role-ordered complete transcript. Output is 32 bytes. This prevents a passive network observer from learning the key and binds it to the authenticated pairing attempt, assuming the invite token remains secret and the identity private keys are protected.

**Integration gate:** this class is not yet used by the live transports or UI. There is no live listener/handshake exchange, one-time invite consumption, replay cache, key-confirmation message, simultaneous user approval, trust-store write, encrypted transfer/import, or end-to-end test. No pairing/sync status should be shown as complete until all of those gates are implemented. The current advertised service remains discovery-only.


The Android handshake core now also has a strict bounded hello wire encoder/decoder and HMAC key-confirmation helpers. The serialized hello carries the protocol magic/version, role, device ID, identity and ephemeral public keys, nonce, token proof and identity signature; parsing rejects unknown versions, invalid role/field lengths and trailing bytes. Each peer can send a role-bound confirmation HMAC over the derived session key and transcript hash. These helpers are not yet called by the socket receiver, and no live key-confirmation exchange or replay/one-time-invite state is in place.
