# LIFELOG feature implementation map

This document distinguishes working local functionality from roadmap items. A navigation destination or generic record form does not mean the full feature is production-complete.

**Review date: 2026-12-04.** The current implementation includes Android per-habit daily alarms, structured dream ratings and mood-calendar intensity tint. The release-readiness review in `docs/ENGINEERING_REVIEW_2026-12-04.md` lists remaining gaps and verification status.

## Working now

### Journal
- Vault integrity verification is available in Settings while the encrypted vault is unlocked. It checks all diary and workspace rows, distinguishes valid encrypted payloads from unexpected plaintext and authentication/decoding failures, and never mutates data. The report remains a point-in-time check; it does not verify attachment files, plaintext settings, database metadata or external backups.
- Create, edit and delete entries.
- Diary title, body, mood, tags and favorite state are now encrypted by the local vault before repository persistence; record ID and timestamp remain visible.
- Store title, body, timestamp, mood, tags and favorite state in the platform database.
- Search titles, body text and tags.
- Validate entry length and tag limits.
- Android uses Room; Windows uses its own SQLite JDBC/SQLDelight database.

### Local Life Insights
- Deterministic entry, favorite, mood, date and tag counts.
- Calculations run locally; no AI model, analytics SDK or network request is used.

### Goals and habits workspace
- Create, edit and delete goal/habit workspace records.
- Mark a goal complete directly from its workspace card; the update is persisted to the platform database.
- Store status, target date, notes, tags and an optional 0–100% progress value.
- Goal cards show an optional progress bar; malformed or out-of-range progress metadata is ignored.
- Goals support up to 50 dated milestones, with per-milestone todo/done state, persisted in the encrypted workspace record. Cards show completion totals and the first three milestones, with quick Done/Reopen actions and Upcoming, Due today, Overdue or Done timing labels. Overdue labels are highlighted; completion always takes precedence over date status. The editor accepts one milestone per line in the form YYYY-MM-DD | title | done/todo; titles are normalized to avoid tag-delimiter collisions.
- Calculate total, completed, active, overdue and completion percentage from saved records.
- Completion is recognized for DONE, COMPLETED, COMPLETE and ACHIEVED statuses.
- Habit records support a configurable weekly schedule (Mon–Sun), unique daily check-ins, current and longest streaks, and seven-day consistency against scheduled days. Rest days do not break a streak; a missed scheduled day does. Legacy daily habits preserve yesterday's streak while the current day is still unchecked.
- Future-dated check-ins are excluded from totals and streak calculations. Android schedules a separate local alarm for each habit with a valid `habit-reminder:HH:mm` value and honors its `habit-days:` weekday schedule; editing replaces the alarm, clearing/deleting cancels it, and notifications use generic private wording. Windows persists per-habit reminder times and selected weekdays, schedules private system-tray notifications while the desktop app is running, restores schedules on launch, and cancels them on edit/delete. Legacy saved daily times remain readable. The desktop scheduler is process-local and does not run after LIFELOG exits or before it launches. Windows startup/background scheduling and complete notification actions remain pending.

### Mood tracker
- Journal moods are grouped by recorded calendar date.
- Settings includes explicit Load sample data and Remove sample data actions. Five labelled example journal entries span five days; loading is idempotent and cleanup targets only the reserved sample marker or ID prefix. Existing user entries are never overwritten.
- Per-day entry counts and mood distributions are shown locally.
- Month navigation supports previous/next and a one-tap Today shortcut that resets the month and selected date to the current local day.
- Month shifts support multi-month deltas and year boundaries; unit tests cover year rollover and leap-February navigation. Calendar cells now use a three-tier intensity tint based on one, two, or three-plus mood entries while preserving the dominant mood color.
- This is not yet a dedicated mood-only record or reminder system.

### Local mood trends
- Insights shows mood-entry activity for rolling 7-day and 30-day windows, the prior 7-day count, and the week-over-week entry-count change.
- A 7-day mood mix lists counts for each mood.
- Dates are interpreted in the device's current time zone; calculations are deterministic and local.
- The week-over-week metric measures journaling activity, not mood quality or a mental-health diagnosis.

### Life timeline
- Combines journal entries and workspace records from all modules.
- Orders events newest-first and shows the source module and date.
- This is a local feed, not yet a rich media timeline or calendar integration.

### Time capsules
- Capsule records can be created, edited and deleted with an optional target date.
- A shared domain rule classifies future-dated capsules as sealed; their body is hidden, editing is disabled, and they are excluded from the unified timeline until the target date arrives.
- The unlock boundary is inclusive: a capsule becomes available on its target calendar date, using the device-local date supplied by the workspace.
- Invalid target dates or invalid current-date input fail closed and keep the capsule sealed. Undated capsules remain available.
- This is an application visibility rule only. It does not encrypt capsule content separately, protect against direct database access, or provide cryptographic time-locking.

### Tasks, reminders and progress
- Tasks are encrypted workspace records with title, details, due date, status, tags, priority and 0–100% progress.
- Task overview shows completed, active, overdue and overall completion percentage. Cards show progress bars and allow one-tap completion.
- Android supports one-time local reminders for a task due date and selected HH:mm time. Notifications use generic private wording, require notification permission, are restored after reboot/time changes and are cancelled when a task is edited without a reminder or deleted.
- Task reminders are Android-only in this implementation. Windows task notification scheduling is not yet implemented.

### Income and expenses
- Record income or expense transactions with positive decimal amounts, a three-letter currency code (PKR by default) and a category.
- Values are stored as integer minor units in encrypted record metadata to avoid floating-point rounding.
- Income, expense and net balance summaries are calculated locally. Currency totals are never mixed.
- Finance overview shows lifetime income, expenses and net balance for the selected currency, plus month-specific budget, spending and remaining-budget totals. Different currencies are never mixed.
- Add monthly budgets as separate records using the first day of the month (`YYYY-MM-01`) and a category such as Overall, Food or Bills. Budget records are not counted as income or expenses.
- Recurring transactions, bank import, receipt OCR and currency conversion remain planned, not implemented.

### Quick notes
- Create, edit, search and delete private notes using the shared encrypted workspace record store.
- Notes support title, body, tags and target date; favorites and pinning are not yet implemented.
- Tasks, finance records and notes are included in device sync only after the user explicitly enables their separate Sync options. Finance sync is opt-in because transaction values are sensitive.

### Other workspaces
- Workspace record feature, title, body, target date, status and tags are encrypted by the local vault before repository persistence.
- Memories support structured people, place, remembered date and named collection metadata. The workspace now derives distinct collection names and provides All memories, Unfiled and per-collection filters. Search includes people, places, remembered dates and collection names; collection matching is case-insensitive. Collection names remain user-defined labels rather than separately managed entities; collection renaming, cover art, media gallery views and dedicated archive export remain incomplete.
- Dreams, Travel and Digital Legacy have shared local record CRUD and feature-specific capture templates. Dreams support optional validated user ratings for sleep quality and lucidity (1–5), stored as personal notes rather than analysis. Travel now supports a validated structured itinerary (up to 100 stops) with date, optional 24-hour local time, place and note; stops are sorted chronologically and shown on the Travel card while the trip narrative remains separate. Itinerary data is stored in the encrypted workspace record body and does not require network access. Map/geocoding, time-zone-aware travel planning, archive export and digital-legacy recipient/release workflows remain incomplete.

### Image OCR
- Android Journal can select an image through the system photo picker or capture a full-resolution photo through the system camera app, then extract Latin, Devanagari, Chinese, Japanese or Korean script text with bundled ML Kit Text Recognition v2. The selected script is remembered locally. These bundled script engines add roughly 16 MB total to the APK (about 4 MB per script architecture for each of four additional scripts). Arabic-script languages including Urdu are not supported by this ML Kit API.
- Recognition runs locally on the Android device; no image upload, broad media permission or automatic save is used.
- Settings includes a persisted Enable OCR switch. When disabled, the Journal hides OCR actions and cannot launch recognition.
- Android recognition engines are bundled with the APK, so no separate model download is required and OCR works offline after installation. The Android settings action explains this instead of pretending to download a second copy.
- Windows Settings provides a model download action that runs `ollama pull longwayxu/xiaomi-ocr-0:bf16` and stores the model in Ollama's local model store. Ollama must already be installed; the download requires network access and roughly 1.8 GB of disk space. Recognition remains restricted to the local Ollama endpoint.
- Windows desktop Journal can send a selected PNG/JPG/JPEG/WEBP image or a PDF of up to 20 pages to Xiaomi-OCR-0 through the user's local Ollama process at 127.0.0.1:11434, after an explicit confirmation dialog. PDF pages are rasterized and processed sequentially.
- The desktop connector rejects remote/LAN endpoints, HTTPS, credentials, custom paths and redirects; image, PDF, page dimensions, page count, combined text and response sizes are bounded; requests have a timeout.
- Extracted text is shown for review and can prefill a new encrypted diary entry. Nothing is saved until the user confirms in the diary editor.
- Model weights are not bundled; Ollama and the optional model must be installed separately. Urdu OCR, camera capture and Android Xiaomi native inference remain pending. See `docs/XIAOMI_OCR_0.md`.

### Android navigation
- Compact Android layouts use a persistent five-item bottom bar for Journal, Goals, Mood and Timeline, plus More.
- More opens a scrollable workspace directory for every LIFELOG feature, including Memories, Insights, Capsules, Dreams, Travel and Digital Legacy, and provides a direct Settings entry.
- Selecting a workspace closes Settings and routes to that feature. The bottom bar is hidden while Settings is open; the app header's close/settings control remains available.
- Wide layouts continue to use the navigation rail.

### Settings
- Light/dark appearance, compact journal layout, and accent theme (Forest, Ocean, Violet or Sunset) are persisted locally. Accent palettes adapt to light and dark Material 3 schemes.
- Journal collection filter (All / Saved) and sort order (Newest / Oldest / Saved first) are persisted locally and restored after app restart; changing either control writes the preference to the platform settings store.
- Vault inactivity auto-lock is configurable from 1, 5, 10, 15, 30 or 60 minutes and persisted locally. Android still locks on app background and checks expiry every 15 seconds.
- Android biometric unlock is optional and implemented using a strong-biometric-bound Keystore wrapper; physical-device validation is outstanding. Android daily reminders now use an inexact AlarmManager schedule, a runtime notification-permission request on Android 13+, a private notification channel, and reboot rescheduling. Settings includes a permission-gated “Send test reminder” action that posts the same private reminder notification immediately without changing the daily schedule. Background sync is not implemented. Experimental Android Wi-Fi sync is wired through the Sync Center; Bluetooth transport and Windows sync are not active. USB is deliberately excluded from sync; encrypted backup/restore remains the file-based migration path.

## Branding
- Added a LIFELOG vector launcher icon to the Android application manifest.

## Not implemented / release gates

- Full settings encryption and remaining media workflows. Android already has encrypted attachment storage, picker/list/image preview/deletion, and encrypted backup/restore; non-image document open/share and authenticated device-sync transfer remain pending.
- Android Keystore and Windows DPAPI/CNG integration; the current vault is passphrase-unlocked.
- Biometric unlock, proactive background/inactivity locking and recovery key flow.
- Windows startup/background reminder delivery, richer notification actions (complete/snooze), and physical-device alarm/Doze/OEM battery testing remain outstanding. Android and Windows now honor configured habit weekdays.
- Android now has a Room v1→v2 migration for attachment metadata and a repository that stores display name/MIME/size metadata encrypted under the vault key, linked to a diary-entry ID. The repository supports bounded document-provider URI import (maximum 25 MiB), without retaining the source URI or writing plaintext to disk; reads verify decrypted content length against authenticated metadata. The Android picker, listing, image preview, deletion cleanup and encrypted backup/restore are implemented; device sync transfer and Windows support remain pending.
- Mood calendar heatmap and local activity trends are implemented. Dedicated mood-only records, mood-specific notes and reminders remain pending.
- Time capsule encryption and authenticated unlock.
- Physical-device encrypted backup/restore verification and recovery UX.
- Production-ready cross-platform sync, media sync, Bluetooth pairing, conflict resolution, tombstones and Windows sync. Experimental Android Wi-Fi pairing and encrypted archive sync are implemented but require physical-device validation.
- Digital legacy recipient designation, delayed release and recovery.
- Accessibility audit, localization, UI/instrumentation coverage and signed release automation.

## Privacy defaults

No diary content is sent to an external server. Optional Windows OCR sends only the selected image to the user's local Ollama process at 127.0.0.1 after confirmation; Android OCR stays on-device. No analytics or crash-reporting SDK is enabled. Current database metadata and settings are not all encrypted. Do not store highly sensitive content until encryption, platform key protection and recovery are fully tested.


## Android diary attachments — UI integration

- Journal cards now expose an **Add attachment** action for saved entries. Android opens the system Storage Access Framework document picker and imports the selected file through `AndroidAttachmentRepository.addFromUri`.
- The import is encrypted into the app-private attachment store; the source URI is not persisted. The repository enforces the 25 MiB limit and authenticated metadata size verification.
- The Android UI reports success or failure through a system toast. Diary deletion first removes all encrypted attachments for that entry; if attachment cleanup fails, the diary entry is not deleted.
- Attachment listing and image preview are wired into the Journal; non-image document open/share and device sync transfer remain pending.


## Android attachment browsing and image preview

- Saved Journal entries can expand an attachment list showing the authenticated display name, MIME type and size. Each item supports individual encrypted deletion.
- Image attachments can be previewed using a downsampled in-memory bitmap. The app decrypts bytes only for the preview session, zeroes the temporary byte array, and recycles the bitmap when the dialog closes; it does not create a plaintext preview/cache file.
- Non-image document preview/open/share and secure device sync transfer are not yet supported. Encrypted backup/restore now includes attachment metadata and bytes inside the authenticated backup envelope.

- The Journal attachment list refreshes automatically after a successful import, so the newly encrypted file appears without leaving the entry.


## Encrypted attachment backup and restore

- LIFEARCH archive format v2 carries attachment IDs, parent diary-entry IDs, display names, MIME types, creation timestamps and bounded file bytes. The existing authenticated backup encryption envelope protects the entire payload; the vault master key is never exported.
- Archive decoder remains backward-compatible with v1 backups, which contain diary/workspace records but no attachment section.
- Export decrypts attachment bytes only in memory and clears temporary byte arrays after archive encryption. No plaintext attachment temp files are created.
- Restore requires the unlocked Android vault, validates attachment-to-entry references, enforces a 25 MiB per-file and 120 MiB total media limit, and preserves attachment IDs.
- Restore is additive: identical attachment IDs/content are counted as unchanged; different content under an existing ID is reported as a conflict; conflicting diary-entry records do not receive their archived attachments. New attachment writes are cleaned up if a later attachment write fails.
- Attachment sync over the authenticated Wi-Fi session, Windows attachment interoperability and physical-device restore validation remain pending.


### Android daily reminders and permissions
- Settings exposes an enable/disable switch and local-time choices for the daily diary reminder.
- Android 13+ requests POST_NOTIFICATIONS only when the user enables reminders; denial leaves the reminder preference saved but no alarm is scheduled until permission is granted. If app notifications are blocked in Android settings, LIFELOG offers a direct link to the app notification settings instead of repeatedly showing the runtime permission prompt.
- Reminders use an inexact daily RTC alarm (no exact-alarm permission), a dedicated notification channel, a generic notification that contains no diary content, and a boot receiver protected by RECEIVE_BOOT_COMPLETED that restores the next alarm after restart.
- The reminder schedule is duplicated in app-private preferences for reliable boot restoration; the selected state and time are also persisted in the local settings repository.
- LIFELOG does not request camera or broad photo/media permissions for OCR/attachments; it uses system pickers and the scanner-owned camera flow. Bluetooth permissions are declared for future supported Bluetooth transport, but Bluetooth transport is not yet active.


### Authenticated Wi-Fi attachment sync
- Manual paired-device Wi-Fi sync can include attachment bytes inside the authenticated, record-encrypted archive transfer.
- Photos, videos, voice/audio and other files follow their separate Sync Options category switches. All categories default to disabled.
- Attachments are exported only when their parent diary entry is selected for sync; the receiver applies its own local category selection before import.
- The vault must be unlocked on both Android devices when the selected transfer includes attachments. If attachment transfer is selected but the vault repository is unavailable, sync fails clearly instead of silently omitting media.
- Attachment bytes remain encrypted at rest on each device. Transfer uses the existing authenticated encrypted session; no plaintext media files are written.
- Same-ID identical attachments are unchanged; same-ID different-content attachments are reported as conflicts and never overwritten. Attachments whose parent entry conflicts or is unavailable are skipped. Newly imported media is rolled back if a later media import fails.
- Sender and receiver clear in-memory attachment payload arrays after encoding/import.
- Bluetooth and automatic background sync remain inactive; the manual Wi-Fi session is the active transport. USB/MTP is intentionally not supported as a sync transport.


### Encrypted attachment storage maintenance
- Android Settings includes an attachment storage inspection and repair action available only while the vault is unlocked.
- Reports attachment count and logical plaintext size without exposing file paths or decrypting data to external apps.
- Removes metadata rows whose encrypted files are missing and deletes orphaned encrypted media files only after a 24-hour grace period. The grace period avoids racing recent/in-progress writes.
- Temporary `.tmp` files are eligible for cleanup only after the same grace period. No broad storage permission is requested; all operations remain inside app-private storage.

### Android visual design
- Shared Compose Material 3 visual refresh: coordinated light/dark forest-and-sage palettes, consistent rounded component shapes, improved app header, adaptive navigation rail on wide layouts, and a labeled five-destination bottom navigation bar on compact layouts.
- Journal screen now has a privacy-first welcome panel, clearer offline/encryption messaging, image-capture OCR controls, searchable memories with a clear action and result count, and cleaner entry cards with visible mood, tags, save, edit, delete and attachment actions.
- Android launcher now uses adaptive icon assets with a separate foreground/background and Android 13 monochrome artwork for themed icons.
- This is a UI implementation update; accessibility review, screenshots across device sizes, and physical-device visual QA remain required.
- Bottom-navigation icons use a restrained spring scale on selection, and the dashboard privacy welcome card animates size changes with a low-bounce spring. Motion is decorative only and does not delay navigation or data operations.
- Settings includes a persisted **Motion & transitions** switch. Turning it off snaps animated elements to their final state and makes animated content-size changes immediate, reducing decorative movement. The brand mark responds subtly to the Settings destination, and settings cards use consistent 20 dp corners. Workspace changes use a short fade cross-transition; the same preference disables that transition.

### Android encrypted attachment open/share
- Journal attachments now expose image preview plus an Open with… / Share… flow for non-image files.
- Non-image content is read from encrypted attachment storage and streamed through a private, non-exported ContentProvider using a one-shot `content://` URI and temporary read grant. No decrypted attachment temp file is created on disk.
- The provider exposes display name and byte size, accepts read-only access, removes the in-memory payload after the first open, and wipes unused payloads after five minutes or when the app process exits.
- Open/share hands content to the selected external app. Once another app receives the file, its handling and any copy it creates are outside LIFELOG's control; the user should only share with trusted apps/recipients.

## Android voice notes
- Added a Journal **Record** action for saved diary entries. Android requests `RECORD_AUDIO` only after the user taps Record; denial leaves the rest of the diary usable.
- Voice capture uses AAC in an M4A container and writes through a pipe into bounded memory, then immediately stores the bytes using the existing vault-encrypted attachment repository. No plaintext recording file is created.
- Recording is capped at 10 minutes and 25 MiB. Voice notes appear in the normal attachment list and use the existing encrypted backup, selected sync category, and Open / share handling.
- The app wipes the recording byte array after encrypted storage succeeds or fails. Added in-app audio playback with play/pause/resume, seek bar, elapsed/total time and replay. Playback uses `MediaPlayer` with a custom in-memory `MediaDataSource`; it does not write decrypted audio to disk. External Open / share remains available.
- Device QA remains required for microphone permission allow/deny, Bluetooth/headset routing, interruption handling, long recordings, and codec compatibility. This feature has not been physically device-tested.

## Android video capture and playback
- Journal entries now offer **Capture video** using the device's installed system camera app. LIFELOG does not request camera permission for this flow; the system camera handles capture.
- Capture is limited to 120 seconds and requests low-quality output to fit the existing 25 MiB encrypted-attachment cap. The camera writes to a private app-cache file exposed only through a temporary FileProvider grant. After capture, LIFELOG imports the file into encrypted attachment storage and deletes the temporary file; cancellation and failed import also delete it.
- The captured file is briefly plaintext in private cache while the camera records and while import runs. This is not equivalent to direct-to-encrypted streaming. If the process is killed, stale capture cache files are removed after 24 hours on the next app launch.
- Video attachments now offer in-app playback with play/pause/resume, seek, elapsed/total time and replay using `MediaPlayer` plus a custom in-memory `MediaDataSource`. Decrypted video bytes are held in bounded memory and wiped when playback closes; external Open / share remains available.
- Device QA is required for camera-app compatibility, capture cancellation, 25 MiB rejection, process death cleanup, codecs, seek behavior, rotation and audio playback. No physical-device test is claimed.

## Mood calendar and habit streaks
- Mood workspace includes a navigable Monday-first month calendar with day selection, mood tint, entry counts and month totals. It uses only journal entries with a recorded mood and aggregates multiple moods per day deterministically.
- Goals & habits supports a daily **Mark today done** check-in per saved goal/habit, current streak, best streak and total check-ins. Check-ins are stored as ordinary vault-protected workspace records with stable habit/date IDs, so repeat taps do not duplicate a day. Check-ins are excluded from goal completion totals and the main timeline.
- Analytics are local and rule-based. Streak logic counts through today when checked in, otherwise through yesterday; duplicate dates count once. No cloud service or AI is required.

## Android settings and OCR UX refinement
- Reminder time picker now exposes every half-hour slot across the full local day (00:00 through 23:30), rather than a short hard-coded evening-only list. The persisted format remains validated 24-hour `HH:mm`.
- OCR settings now explicitly enumerate the bundled Android scripts (Latin, Devanagari, Chinese, Japanese and Korean) and clearly warn that Urdu/Arabic-script recognition is not supported by the current Android ML Kit processor. Latin recognition must not be presented as an Urdu fallback.
- Android OCR model files are bundled with the application; the separate model-management action is for desktop OCR. No Android model download or Urdu engine is claimed by this UI change.
- These are settings/UI improvements. Device-level visual QA and OCR accuracy tests on representative languages remain outstanding.

## Android screen privacy protection
- Privacy & security settings include an opt-in screen-protection toggle. When enabled, Android `FLAG_SECURE` blocks screenshots and screen recording and obscures the app in the recent-apps overview.
- The preference is persisted in the encrypted app settings store and restored when settings are loaded. Disabling it removes the Android secure-window flag.
- Android capture, casting and some accessibility workflows can be affected while protection is enabled. Real-device verification remains required.

## Optional offline Urdu OCR on Android
- Added Tesseract 5 through the maintained Tesseract4Android 4.9.0 Android library. Existing bundled ML Kit engines remain unchanged.
- Urdu is an optional script choice. Its `urd.traineddata` file is downloaded only after the user explicitly requests it; the language data is about 1.4 MB and stored in app-private storage.
- The download is bounded by a 10 MiB limit, written to a temporary file, checked against the pinned upstream Git blob SHA-1, and only then installed. Interrupted, incomplete or mismatched downloads are rejected.
- Users can remove the optional Urdu model from Settings. Recognition runs locally after installation; no image is uploaded.
- This is printed-text OCR, not a guarantee for Urdu Nastaliq handwriting, low-resolution pages or complex layouts. Accuracy and memory use still require physical-device tests.


### Vault recovery key
- Generate a separate random 256-bit recovery credential, displayed as 64 hexadecimal characters only once.
- The credential wraps the existing vault master key with AES-256-GCM and domain-separated associated data. Only the encrypted recovery envelope is stored locally.
- Unlock the existing vault with the recovery credential and resume interrupted record migration without re-encrypting records.
- Generating a replacement invalidates the previous recovery credential. The passphrase remains valid.
- The recovery envelope currently stays in this device's local settings and is not included in encrypted backup archives. This is a same-device passphrase recovery path, not a device-loss recovery feature.
- Store the displayed credential offline. Anyone who obtains both the credential and its envelope can unlock the vault.

### Workspace view preferences

- Each workspace remembers its selected sort order independently: Newest, Oldest, or Due date.
- Sort choices are stored in the local settings database and restored when the app is reopened. Unsupported or malformed stored values fall back to Newest.
- The Goals workspace also remembers its All, Active, Completed or Overdue status filter across restarts. Each workspace has its own saved sort choice; invalid stored values safely fall back to defaults.

### Goals & habits weekly tracker

- Habit cards show a chronological seven-day strip with weekday, date, completion, scheduled/rest-day and missed scheduled-day states.
- The weekly consistency bar uses scheduled days as its denominator; rest days do not reduce the rate.
- The shared domain model returns deterministic day states and excludes future check-ins and check-ins belonging to other habits. This is a visual history only; it does not schedule notifications.


### Shared workspace UI components
- Added common Compose components for workspace hero headers, consistent local item counts, primary/secondary actions, empty/no-results states and insight stat cards.
- Connected the shared components to all feature workspace screens and the existing mood/insights statistics. This is a UI architecture and UX consistency increment; it does not change repository persistence or claim new backend workflows.
- Empty workspaces now expose a single clear first-item action, while empty search results explain how to recover without presenting a misleading create action.


### Guided workspace capture prompts
- New Dream, Travel, Memory, Time Capsule and Digital Legacy records offer optional starter prompts in the editor. Prompts are inserted only after the user taps the action; no content is prefilled or saved automatically.
- Each workspace uses a context-specific body label and a larger writing field. Existing records are not modified by this UX change.


### Home dashboard
- LIFELOG opens to a dedicated home dashboard with live journal-entry, today-entry and active-goal summaries.
- Quick actions provide a direct path to create a journal entry or open a workspace.
- Workspace shortcuts cover Goals, Mood, Memories, Dreams, Travel, Time Capsules, Timeline, Insights and Digital Legacy.
- The dashboard shows the three most recent journal entries and reuses the shared workspace hero, stat-card and empty-state components.


### Adaptive Android navigation and screen layouts
- The shared Compose shell classifies available width as compact (<600 dp), medium (600–839 dp), or expanded (840 dp and above), so rotation, fold/unfold and multi-window resizing update navigation without an orientation lock.
- Compact phone layouts use a five-destination bottom bar: Home, Journal, Goals, Mood and More. More opens the complete workspace directory and Settings.
- Medium and expanded layouts use a navigation rail with Home, primary workspaces, More and Settings. The More destination opens the complete workspace directory.
- Content padding increases from 20 dp on compact screens to 24 dp on medium and 32 dp on expanded windows. The dashboard workspace directory uses two columns on compact/medium and three on expanded screens.
- The layout remains responsive to the available Compose window width; it does not force portrait or landscape orientation.

### Per-habit reminder preferences
- Goal/habit records can store an optional local reminder time in validated 24-hour HH:mm format.
- The goal editor exposes the reminder time; blank disables the preference. Editing the reminder preserves the habit weekday schedule, milestones, progress and user tags.
- Domain helpers validate, read, replace and clear the reminder metadata, and malformed stored values are ignored.
- Per-habit reminder time is persisted separately from the daily journal reminder. Android and Windows schedulers honor the habit's configured weekdays and are wired to habit create/edit/delete; Windows background delivery and advanced notification actions remain outstanding.

## Adaptive Android navigation and responsive layouts

- Android and shared Compose UI now classify available width using compact (<600 dp), medium (600–839 dp) and expanded (≥840 dp) breakpoints.
- Compact phones use a persistent five-destination bottom bar: Home, Journal, Goals, Mood and More. More opens the full workspace directory and Settings.
- Medium and expanded windows use a navigation rail, keeping navigation available on tablets and foldables without consuming the bottom content area. The rail also exposes More for the complete workspace directory.
- The compact bottom bar remains visible while Settings is open; More remains the route to the full workspace directory and Settings.
- Header horizontal spacing adapts by width class (20 dp compact, 24 dp medium, 32 dp expanded).
- Dashboard statistics use two columns on compact/medium layouts and three columns on expanded layouts to avoid squeezing labels on phones.
- These are responsive layout and navigation changes; device QA is still required on narrow phones, landscape, split-screen, foldables and tablets. No emulator or physical-device screenshot audit is claimed by the source change alone.


### Android per-habit reminder scheduling

- Goal/habit records with a validated `habit-reminder:HH:mm` preference now schedule an independent local Android daily alarm. Editing the time replaces that habit alarm; clearing the preference or deleting the habit cancels its alarm and any displayed notification.
- Alarm identities are derived from stable habit IDs, so multiple habits can have different reminder times without overwriting one another. Notifications use generic wording and do not reveal the habit title on a locked screen.
- Reminder preferences are retained in app-private Android preferences and restored after device boot, date/time changes, timezone changes, app replacement and notification permission becoming available. Scheduling uses inexact `setAndAllowWhileIdle`; LIFELOG does not request exact-alarm access.
- Android 13+ notification permission remains user-controlled. A saved preference is retained when permission is denied; alarms are restored after permission is granted. The daily diary reminder remains independent.
- Windows startup/background delivery, notification action buttons (complete/snooze), and physical-device alarm/Doze testing remain outstanding. Android OEM battery restrictions can delay inexact alarms.


### Futuristic dashboard visual system

- The dashboard uses a premium layered hero panel with a restrained gradient, private/on-device status labels, and a primary capture action.
- Workspace destinations use consistent rounded tiles, symbolic visual anchors, subtle press feedback, and content-size transitions. Section headings now carry supporting context and a consistent action placement.
- Summary cards use a consistent bordered surface and larger metric hierarchy. Empty states include a clear visual anchor and retain their contextual next action.
- Motion follows the existing reduced-motion preference for hero accent and workspace press feedback; disabling motion removes the animated accent/scale response. No perpetual shimmer or looping animation is used.
- Layout remains responsive: two workspace columns on compact/medium windows and three on expanded windows, with adaptive navigation retained.


### Live journal overview metrics

- The Journal workspace shows live totals for all entries, favorited memories, and entries created in the rolling last-seven-day window.
- Metrics are derived from the already-loaded local diary collection; no additional network request or persisted duplicate counter is introduced.
- Counts update with the in-memory journal collection after saves, deletes, and favorite changes.

- The journal editor displays a live word and character count while writing, without changing the saved entry format.


### Persistent journal mood filters

- Journal entries can be filtered by any mood or an individual mood category, alongside the existing text search, saved-only filter, and sort order.
- The selected mood filter is persisted in local app settings and restored on the next launch; invalid stored values safely fall back to all moods.
- Mood chips scroll horizontally on narrow screens so every mood remains reachable on compact Android displays.

- Journal filtering and sorting are implemented in a shared pure domain helper and covered by common unit tests for mood selection, combined search/favorite filters, ordering, and invalid stored mood values.

### Searchable Settings categories
- Settings now includes an inline search field that narrows the page to matching categories for privacy/security, OCR, sync, and experience preferences.
- Search supports common setting terms and synonyms such as passphrase, recovery, biometric, Urdu, pairing, Wi-Fi, reminders, notifications, backup, and accessibility-adjacent display preferences.
- Clearing the query restores the complete settings page; unmatched queries show a clear empty result message.
- Search text is transient UI state and is not persisted, so private search terms are not written into the local settings store.

### Shared workspace tag filters
- Record-based workspaces expose horizontally scrollable tag chips when user tags exist, with an All tags reset.
- Tag selection combines with the existing workspace text search, goal status filters, and sort order; it does not modify record content or persisted tags.
- Reserved application metadata tags (habit schedules/reminders, goal progress/milestones, capsule, legacy and sync metadata) are excluded from the user-facing tag list.
- Tag matching is case-insensitive. If a selected tag disappears after a record edit or delete, the view safely falls back to All tags.
- The shared tag helper is covered by common tests for deduplication, metadata exclusion, case-insensitive matching, and the unfiltered state.

### Searchable unified timeline
- The Timeline workspace supports source filters for all events, journal-only entries, and non-journal workspace records.
- Timeline search matches title, body, source label, and date, case-insensitively; source and search filters combine.
- The timeline now displays every matching event rather than silently truncating the view to the first 30 items.
- An empty-state message explains that the search or source filter can be changed.
- Pure common-domain filtering is covered by tests for source matching, text/date search, combined filters, and newest-first ordering.

### Mood calendar day details
- Selecting a date in the month calendar now shows the journal entries recorded on that local calendar day, including title, a short body preview, and recorded mood.
- The date detail uses the device time zone, follows the selected day, and updates when journal records change.
- Empty dates clearly show that no journal entries were recorded; this does not create or alter diary data.


### Structured dream capture
- Dream records support optional user-entered sleep-quality and lucidity ratings on a 1–5 scale. Ratings are validated and stored as reserved local metadata tags; blank values are omitted.
- Editing ratings replaces only the corresponding metadata and preserves custom tags. Invalid legacy values are ignored. These are personal capture notes, not sleep analysis or medical advice.


## Encrypted backup preflight verification

- Android exposes a non-destructive service operation to verify an encrypted backup before restore. It authenticates the passphrase-encrypted envelope and parses the entire archive using restore's version, size, duplicate-ID and attachment-reference validation.
- The report includes archive export time, diary-entry count, workspace-record count, attachment count and total attachment bytes. Verification does not write to the local database or attachment store.
- The supplied passphrase and decoded attachment buffers are cleared after verification. A successful check cannot predict free storage, filesystem errors, process termination or device-specific restore behavior; it is not a substitute for a tested second backup.


## Backup restore rollback

- Android encrypted backup restore remains additive and never overwrites existing diary, workspace or attachment IDs.
- If attachment restoration fails after records were imported, the restore flow attempts compensating rollback of newly restored media, workspace records and diary entries. It continues cleanup after individual failures and reports incomplete rollback with suppressed cleanup errors.
- This is not an atomic cross-store transaction: process termination, device shutdown, storage failure or concurrent writes can still interrupt recovery. Keep independent backups and test restore on a spare device.


### Accessibility text scaling
- Android and shared Compose UI Settings now offers Small (85%), Default (100%), Large (115%) and Extra large (130%) app text scales.
- The selected scale is persisted in the local settings store and restored at startup. It scales Material typography font sizes and line heights without overriding Android's system-wide font-size preference.
- This is an app-level typography preference; custom text drawn with fixed sizes outside Material typography may not scale uniformly and still requires device/accessibility QA.


- Android Settings now exposes a non-destructive “Verify backup file” action. It asks for the backup passphrase, authenticates and fully parses the selected archive, and reports record/attachment counts without importing data. This preflight does not guarantee later storage capacity or filesystem write success.


### Android attachment library
- Settings → Privacy & security → Attachment library lists attachments across diary entries without exposing storage paths.
- Search matches file names and diary record IDs; filters separate images, audio, video and other file types.
- Files can be opened using the existing protected attachment preview flow or deleted after a confirmation dialog. Delete removes the encrypted media and metadata record.
- The list is read-only until the user explicitly deletes an item; missing encrypted files are skipped and can be reconciled separately using Inspect & repair.
- Attachment contents and metadata remain encrypted at rest; this library does not export files or create USB sync.
