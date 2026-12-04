# LIFELOG — Complete Product, Screen and Engineering Blueprint

Status: implementation blueprint for the existing Android-first Kotlin Multiplatform project  
Repository: `abdulraheemnohri/LIFELOG`  
Platforms: Android and Windows desktop  
Product principle: offline-first, private by default, donation-supported

This document is the canonical target for completing the existing project. It is not a claim that every item below is already implemented. Each capability is marked as **Implemented**, **Partial**, or **Planned** so that navigation, mock UI, and settings do not get mistaken for working functionality.

## 1. Product direction

LIFELOG is a personal life-recording workspace. It combines a private journal with tasks and reminders, income and expenses, quick notes, structured memories, habits, mood, goals, dreams, travel, time capsules, insights and digital-legacy preparation.

### Non-negotiable principles

- Local-first operation. Core journaling must work without an account, hosted backend, API key or paid service.
- Privacy by design. Encrypt private record payloads and attachments; disclose which metadata remains visible.
- User control. Explicit permission requests, clear export/delete actions, no hidden background upload.
- Cross-platform honesty. Shared features should look and behave consistently, but platform-only capabilities must be labeled.
- No fake controls. A switch must either work, be explicitly unavailable with a reason, or not be shown as active.
- Resilient data. Backups, migrations, import validation and recovery take priority over decorative features.
- Voluntary support. Donations may support development; core functionality must not depend on subscriptions or ads.

## 2. Global navigation and application shell

### Android compact layout

- Persistent bottom navigation: Journal, Goals, Mood, Timeline and More.
- More directory: Memories, Dreams, Travel, Time Capsules, Insights, Digital Legacy and Settings.
- Global top app bar: LIFELOG mark, current workspace title, contextual actions and Settings entry.
- Settings occupies a dedicated full-screen destination; bottom navigation is hidden while Settings is open.
- Back navigation returns to the previous workspace without discarding an unsaved editor silently.

### Android wide layout and Windows desktop

- Adaptive navigation rail/sidebar with icons, labels and selected-state indicator.
- Main content pane with consistent max-width, responsive grid and scroll behavior.
- Optional detail/editor pane on wide screens where it improves workflow.
- Keyboard navigation, focus indication, Escape/back behavior and standard desktop shortcuts.

### Global shell states

- First launch: open the dashboard; vault setup remains optional.
- Vault enabled: show unlock gate before loading private records.
- Empty workspace: explain the feature and offer a relevant first action.
- Loading, error, offline, permission-denied and unavailable states must be explicit.
- Destructive actions require confirmation and clear recovery consequences.

## 3. Complete screen inventory

| Screen | Target experience | Current status |
|---|---|---|
| Home / Journal dashboard | Today summary, quick capture, recent entries, mood and habit snapshot | Partial; journal is primary landing screen |
| Journal list | Search, saved filter, sort, mood/tag previews, date grouping | Implemented; continue visual polish |
| Journal editor | Title, rich text/markdown-lite, mood, tags, favorite, date, attachments, OCR review | Partial; core CRUD and OCR paths exist |
| Journal detail | Read mode, edit, share/export, attachments, related memories | Partial |
| Goals & Habits | Goal cards, progress, milestones, recurring habit check-ins, streaks, weekly tracker | Partial; goal CRUD, milestones and habit schedule analytics exist |
| Goal editor | Goal title, notes, target date, status, progress, milestone editor | Partial |
| Habit editor | Weekly schedule, start date, target, reminder time, reminder actions | Partial; schedule metadata exists; individual reminders not implemented |
| Mood calendar | Month grid, daily mood, notes, mood distribution | Partial; journal mood calendar exists, dedicated mood-only record not complete |
| Mood insights | Rolling trends, distribution, activity comparisons | Partial; deterministic local summaries exist |
| Life timeline | Unified dated events from workspaces, filters and detail navigation | Partial; basic unified timeline exists |
| Media memories | Photo, video, audio, captions, tags, dates, collections | Partial; Android encrypted attachment infrastructure exists; full cross-platform media workflow incomplete |
| Dreams | Dream capture prompts, sleep/wake context, recurring symbols/tags, search | Planned; generic record CRUD only |
| Travel | Trips, destinations, itinerary, notes, map references, expenses and media | Planned; generic record CRUD only |
| Time capsules | Compose, seal, countdown, unlock date, authenticated reveal | Partial; current sealed visibility is not cryptographic enforcement |
| Life Insights | Private statistics, streaks, mood activity, yearly recap | Partial; deterministic local insights exist |
| Digital Legacy | Trusted recipients, encrypted export, release instructions, recovery checklist | Planned; generic record CRUD only |
| Sync Center | Pairing, trusted devices, category selection, transfer, conflicts, status | Partial; Android experimental Wi-Fi pairing/transfer foundations exist |
| Backup & Restore | Encrypted export, validation, preview, restore report and recovery guidance | Partial; Android encrypted backup/restore exists; device QA pending |
| Settings | Appearance, privacy, vault, notifications, OCR, sync, storage, export, accessibility | Partial; multiple settings are implemented, others remain release gates |
| About / Support | Version, licenses, privacy, diagnostics export, voluntary donation | Partial/planned |

## 4. Workspace requirements

### 4.1 Journal

- Create, edit, view and delete diary entries.
- Search title, body and tags; filter All/Saved; sort Newest/Oldest/Saved first.
- Mood selector, tag editor, favorite toggle and date display.
- Draft protection and unsaved-change confirmation.
- Attach photos, documents, audio and video through platform-safe pickers.
- Encrypted attachment import, preview, delete and backup; non-image open/share and Windows parity remain planned.
- OCR flow: select/capture image, select supported script/model, review extracted text, then explicitly insert into an entry. Never auto-save OCR output.
- Optional templates: Daily reflection, Gratitude, Work log, Travel note and Free writing.

### 4.2 Goals and Habits

- Goals: status, target date, progress percentage, notes, tags and dated milestones.
- Habits: unique daily check-ins, configurable Mon–Sun schedule, streaks and seven-day completion strip.
- Rest days must not break streaks; missed scheduled days must.
- Future check-ins must not inflate progress.
- Individual reminder time, repeat policy, notification actions, snooze and permission state are **Planned** until actual platform schedulers are connected.
- Goal filters and workspace sort preferences persist independently.

### 4.3 Mood

- Mood records must be distinguishable from inferred sentiment.
- Calendar heatmap, daily notes, mood distribution and trend comparisons.
- Explain that activity statistics are not a diagnosis or clinical assessment.
- Optional reminder must be user-configured and use generic notification text.

### 4.4 Media Memories

- Encrypted attachment objects linked to journal entries or standalone memory records.
- Collections, captions, date, tags, type filters and local search.
- Safe image preview; audio/video playback with temporary decrypted buffers.
- Storage usage, attachment cleanup and backup inclusion status.
- Windows support and complete media sync are release-gated.

### 4.5 Dreams

- Fast capture immediately after waking.
- Optional fields: dream title, narrative, date/time, sleep quality (user-entered), tags, recurring themes and lucidity (user-entered).
- Search and calendar/history views.
- No AI interpretation by default; any future interpretation must be optional and clearly labeled as speculative.

### 4.6 Travel

- Trips with name, dates, destinations and notes.
- Day-by-day itinerary, places, checklist, travel documents and linked media.
- Optional map links/coordinates; map/network use must be opt-in.
- Local-first manual trip capture must work offline.
- Expenses/currency conversion are future optional modules, not prerequisites.

### 4.7 Time Capsules

- Compose content and set a release date.
- Real security requires encrypted content plus authenticated release checks; hiding content in a list is not sufficient.
- Define timezone behavior, clock-change behavior, backup/restore semantics and what happens if device time is changed.
- No claim of tamper-proof time release without a trusted time source. Offline mode should disclose the local-device-time limitation.

### 4.8 Digital Legacy

- Store a user-authored legacy plan and emergency instructions.
- Recipient identity and contact data require explicit consent and careful protection.
- Encrypted archive preparation, release conditions, recovery instructions and audit trail.
- No automatic email, cloud release or recipient notification until a secure and user-approved delivery system exists.
- Clearly distinguish a prepared local plan from a legally binding will or guaranteed release service.

### 4.9 Insights and Timeline

- All calculations deterministic and local by default.
- Explain metric definitions, time zone and date range.
- Timeline items link to their source records and respect capsule visibility rules.
- No mood diagnosis, behavioral profiling or external analytics.

### 4.10 Tasks and reminders
- Create tasks with due dates, priority, details and 0–100% progress.
- Surface active, completed and overdue totals with completion progress.
- Android one-shot reminders use local alarms and generic private notifications; Windows reminders remain a future parity item.

### 4.11 Income, expenses and budgets
- Record positive amounts as integer minor units with currency code and category.
- Show income, expenses and net balance without mixing currencies.
- Support monthly category budgets and compare recorded monthly expenses with budget totals.
- Bank imports, recurring transactions, exchange-rate conversion and receipt OCR remain planned.

### 4.12 Quick notes
- Private title/body notes with tags, search and edit/delete actions.
- Keep notes local and encrypted through the shared workspace-record repository.

## 5. Settings catalogue

Settings should be grouped into searchable sections. Every persisted preference needs a stable key, default, validation and migration behavior.

### Appearance & experience

- Light / Dark / System appearance.
- Accent palette: Forest, Ocean, Violet, Sunset.
- Compact / Comfortable density.
- Motion: Full / Reduced.
- Haptics (Android only, where supported).
- Font scale follows OS accessibility settings.
- Date format, first day of week and 12/24-hour clock.

### Journal & capture

- Default journal sort and collection filter.
- Default mood and entry template.
- Draft autosave behavior.
- Attachment import size limit and preview behavior.
- OCR enablement, supported language/script selection and local model status.

### Privacy & vault

- Optional vault activation; first-run dashboard must not force a passphrase.
- Change passphrase, inactivity timeout, manual lock and lock-on-background behavior.
- Biometric unlock only when platform-backed implementation and recovery tests pass.
- Export recovery guidance and vault status.
- Explain visible metadata and encrypted fields.

### Notifications

- Daily diary reminder enable/time.
- Per-habit reminder configuration (planned until actual schedulers exist).
- Mood reminder (planned).
- Permission status, test notification and open system notification settings.
- No sensitive journal body in lock-screen notification content by default.

### Sync & devices

- Nearby discovery, pairing approval, trusted-device list and revoke action.
- Per-category sync inclusion.
- Wi-Fi-only and charging conditions.
- Manual sync, last result, transfer progress and retry.
- Conflict review and deletion propagation.
- Clearly label unsupported transport/platform combinations.
- Automatic sync must remain disabled until scheduler, policy enforcement and tests exist.

### Storage & data

- Local database and attachment storage usage.
- Encrypted backup create/restore with validation report.
- Export selected records in documented portable formats.
- Import preview, duplicate/conflict report and rollback.
- Clear cache, delete attachments, delete all data with explicit confirmation.
- Retention and deletion behavior documented.

### Accessibility, language & support

- App language and localized date/time labels.
- Reduced motion, contrast and screen-reader semantics.
- Keyboard shortcuts on Windows.
- Privacy policy, open-source licenses, app version and diagnostic report.
- Voluntary donation/support link; no mandatory payment gate.

## 6. Futuristic visual design system

The aesthetic should feel premium and futuristic without sacrificing readability or accessibility. Use Material 3 foundations, not excessive neon or glass effects.

### Visual language

- Deep graphite / midnight surfaces in dark mode; warm neutral surfaces in light mode.
- Forest/Ocean/Violet/Sunset accents with semantic colors for success, warning, error and information.
- Subtle gradient hero surfaces for dashboard summaries only.
- Soft elevation, thin borders, 16–24 dp card radii and consistent spacing.
- restrained blur/glass treatment only where platform performance permits.
- Clear typography hierarchy, high contrast body text and tabular numerals for dates/counts.
- Avoid decorative animation on every element; use purposeful state transitions and micro-interactions.

### Reusable UI components to standardize

- AppScaffold, AdaptiveNavigation, WorkspaceHeader.
- DashboardSummaryCard, QuickCaptureAction, EmptyState, ErrorState.
- JournalEntryCard, MoodPill, TagChip, SearchAndFilterBar.
- GoalProgressCard, MilestoneRow, HabitWeekStrip, StreakBadge.
- MoodCalendarGrid, MoodDistributionChart, TimelineEventCard.
- AttachmentTile, AttachmentPreviewDialog, OCRReviewPanel.
- CapsuleCountdownCard, CapsuleUnlockGate.
- SyncDeviceCard, PairingStatusPanel, TransferProgressCard, ConflictReviewRow.
- SettingsSection, SettingsPreferenceRow, PermissionStatusCard.
- ConfirmActionDialog, Snackbar/Toast host and accessible loading indicator.

### Motion and responsive behavior

- Respect Reduced Motion globally.
- Use short fade/scale transitions for navigation and dialog presentation.
- Animate progress only when the value changes; do not loop decorative motion.
- Support Android phone/tablet and Windows resizable windows.
- No horizontal overflow at narrow widths; preserve usable touch targets and desktop focus rings.

## 7. Existing project structure and target organization

The current repository already contains the following foundation. Preserve it and split large UI files into focused files incrementally.

```text
LIFELOG/
├── .github/workflows/build.yml
├── composeApp/
│   ├── src/commonMain/kotlin/app/lifelog/
│   │   ├── data/              # repository contracts and implementations
│   │   ├── domain/            # diary, feature records, analytics, settings
│   │   ├── security/          # vault contracts, encryption, controller
│   │   ├── sync/              # portable protocol, pairing and sync UI
│   │   └── ui/                # shared Compose application (split progressively)
│   ├── src/commonMain/sqldelight/
│   ├── src/commonTest/        # cross-platform domain/security/protocol tests
│   ├── src/androidMain/       # Activity, Room, notifications, OCR, media, sync
│   ├── src/androidUnitTest/   # Android platform tests
│   ├── src/desktopMain/       # Windows entry point, SQLite, OCR, crypto
│   └── src/desktopTest/       # desktop persistence, OCR and security tests
├── docs/                     # product, security, sync and user guides
├── scripts/                  # developer setup helpers
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

### Recommended UI decomposition

Move code out of `LifelogApp.kt` in small compile-safe steps:

- `ui/app/LifelogApp.kt` — root state, navigation and dependency wiring.
- `ui/navigation/` — destinations, adaptive navigation and back behavior.
- `ui/theme/` — color palettes, typography, shapes, spacing and motion.
- `ui/components/` — shared cards, chips, dialogs, empty/error/loading states.
- `ui/screens/journal/` — list, editor, detail and OCR review.
- `ui/screens/goals/` — goals, habit editor, weekly tracker and milestones.
- `ui/screens/mood/` — calendar, daily detail and trends.
- `ui/screens/timeline/` — timeline and filters.
- `ui/screens/memories/`, `dreams/`, `travel/`, `capsules/`, `insights/`, `legacy/`.
- `ui/screens/settings/` — settings overview and focused settings sections.

Do not create empty files solely to make the tree look complete. Each file must own a real component or responsibility and have a compiling call site.

## 8. Engineering and quality gates

Every feature should include:

1. Domain model and validation rules.
2. Repository persistence and migration, if data is stored.
3. Shared UI state and empty/loading/error states.
4. Platform implementation where the feature requires OS APIs.
5. Unit tests for date boundaries, invalid input, duplicate actions and privacy behavior.
6. Android and Windows build verification.
7. Feature documentation with implemented/partial/planned status.
8. Manual device/desktop QA for permissions, lifecycle, accessibility and data recovery.

### Security gates

- Never roll custom cryptography.
- Authenticated encryption must validate all decoded metadata and enforce size bounds.
- Avoid plaintext temporary files for encrypted attachments and backups.
- Validate archive IDs, references, duplicate records and rollback behavior.
- Do not equate hidden UI with access control.
- Do not enable automatic sync until authentication, authorization, deletion semantics, conflict handling and platform tests are complete.

### Release gates

- Fresh Android debug build and unit tests.
- Fresh Windows desktop tests and portable distribution build.
- Physical Android tests for vault, notifications, media, backup/restore and two-device sync.
- Windows data migration, backup and keyboard/accessibility QA.
- No critical unresolved data-loss or privacy issues.
- Signed release configuration and reproducible release notes.

## 9. Delivery sequence

### Phase A — Foundation and screen architecture
- Verify current branch builds.
- Split the monolithic Compose UI into focused screen/component/theme files without changing behavior.
- Define navigation destinations, shared design tokens and screen state patterns.
- Add screen-level tests and responsive layout checks.

### Phase B — Complete core daily workflows
- Finish Journal detail/editor, drafts and attachment UX.
- Finish Goals/Habits editor and actual per-habit reminders.
- Complete dedicated Mood records/calendar and timeline navigation.
- Add dashboard quick capture and useful empty states.

### Phase C — Specialized workspaces
- Build Memories collections and media playback.
- Build Dreams capture and history.
- Build Travel trips, itinerary and optional map references.
- Harden Time Capsule encryption and unlock policy.
- Build Digital Legacy local plan and encrypted archive preparation.

### Phase D — Data safety and sync
- Complete vault platform key protection and recovery.
- Complete backup/restore UX and verification.
- Implement sync conflict resolution, deletion tombstones and transfer recovery.
- Implement Windows interoperability only after the protocol is stable.

### Phase E — Settings, polish and release
- Complete settings catalogue with truthful capability status.
- Finish localization, accessibility, keyboard support and motion preferences.
- Add app branding, support/donation page and release automation.
- Run platform QA and security review.

## 10. Current known implementation boundary

The current repository already has a meaningful implementation: journal CRUD/search/favorites, encrypted record vault, Android attachment storage and backup foundations, Android OCR, Windows local OCR connector, local insights, goal/milestone logic, scheduled habit analytics, mood calendar, timeline, capsule visibility rules, Android reminder infrastructure, and experimental Android Wi-Fi sync foundations.

The following must not be represented as complete until their real workflows are implemented and tested: per-habit reminder scheduling, dedicated Dreams/Travel/Legacy workflows, cryptographically enforced time-capsule release, full Windows media parity, Android↔Windows sync, conflict resolution, deletion tombstones, automatic sync, biometric vault unlock, and production recovery.

---

**Implementation rule:** Work in small, verifiable commits. Preserve existing user data and APIs. Prefer complete vertical slices over large placeholder screens. Never claim a feature or build is complete without the corresponding implementation and verification evidence.
