# LIFELOG Android-first delivery plan

## Release order

1. Finish Android app and verify it on real Android devices.
2. Complete local encrypted data storage, vault lifecycle, Android media storage, export/restore and backup.
3. Deliver local device sync on Android using Wi-Fi hotspot, Bluetooth Classic and USB archive hand-off.
4. Test pairing, interrupted transfers, duplicate records, deletion propagation, conflict handling and recovery.
5. Freeze and document the portable sync protocol.
6. Only after Android is complete, resume Windows UI and platform integration, then implement Android ↔ Windows synchronization using the same protocol.

## Android completion gates

- [ ] Vault setup, unlock, lock, inactivity and background lifecycle behavior verified.
- [ ] All diary and workspace content encrypted at rest; sensitive settings and media addressed.
- [ ] Android Keystore-backed key protection and documented recovery process.
- [ ] Journal CRUD, search, filters, mood, timeline, goals, capsules and all workspaces tested on-device.
- [ ] Media memories: image/video import, thumbnails, metadata, storage limits and deletion.
- [ ] Voice diary: record, playback, permissions, storage and cleanup.
- [ ] Reminders, notification permission and scheduling.
- [ ] Encrypted export/restore and verified backup/restore.
- [ ] Sync pairing, encrypted bundles, conflict resolution and three local transports.
- [ ] Accessibility, adaptive layouts, rotation, process death and low-storage handling.
- [ ] Android debug and release builds, automated tests and physical-device smoke tests.

## Scope guardrails

- No AI processing.
- Offline-first. No required cloud or paid hosting.
- No plaintext diary data on network transports.
- Sync must be opt-in, user-approved and locally encrypted.
- Windows feature development is deferred until Android completion. Keep shared contracts portable without implementing Windows UI now.
