# LIFELOG — Complete Project, Android and Windows Guide

This guide explains the current LIFELOG project, how to use the Android and Windows apps, how to configure each platform, and how the two installations relate. It is written for users and developers who want to run the project locally.

> **Development status:** LIFELOG is an offline-first development project. Android has the more complete feature set. Windows is a separate desktop client with its own database. Experimental Android device sync is not yet a supported Android-to-Windows sync product. Do not treat a green build as proof of physical-device, backup, sync, or security-release readiness.

## 1. What LIFELOG is

LIFELOG is a private digital journal and personal workspace. Its core design goals are:

- Local-first storage; ordinary journaling does not require an account or cloud.
- No mandatory hosted backend, paid service, AI provider, or API key.
- Android-first feature delivery, with Windows maintained as a separate desktop application.
- Shared Kotlin domain models and Compose UI where practical, with platform-specific storage and integrations.
- Voluntary donation-supported monetization; core use is not designed around subscriptions or ads.

The app is not a cloud account service. Each installation has its own local database and vault. You control backup and transfer.

## 2. Repository map

| Path | Purpose |
| --- | --- |
| `composeApp/src/commonMain` | Shared Kotlin domain, repository contracts, encrypted vault logic and Compose UI |
| `composeApp/src/androidMain` | Android Activity, Room database, Android permissions, camera/media, notifications, biometric and local-sync integrations |
| `composeApp/src/desktopMain` | Windows/JVM entry point, SQLite/JDBC, desktop file dialogs and local Ollama OCR integration |
| `composeApp/src/commonTest` | Shared domain and vault tests |
| `composeApp/src/androidUnitTest` | Android JVM unit tests |
| `composeApp/src/desktopTest` | Desktop repository and security tests |
| `composeApp/src/commonMain/sqldelight` | Shared SQLDelight schema/migrations used by the desktop repository and legacy Android import |
| `composeApp/src/androidMain/kotlin/app/lifelog/db` | Android Room entities, DAO, database and repository implementation |
| `docs/FEATURES.md` | Feature-by-feature implementation map and limitations |
| `docs/IMPLEMENTATION_STATUS.md` | Technical implementation status |
| `docs/SECURITY.md` | Vault, encryption, device identity and security limitations |
| `docs/LOCAL_SYNC_PROTOCOL.md` | Experimental Android local sync design and protocol |
| `docs/ANDROID_FIRST_ROADMAP.md` | Android release gates and later Windows priorities |
| `.github/workflows/build.yml` | CI: Android tests/debug APK and Windows tests/portable app |

The app uses Kotlin Multiplatform and Compose Multiplatform. Common code is shared, but the database and OS integrations are intentionally platform-specific.

## 3. How the application works

### Startup and local data

1. The platform entry point launches Compose.
2. LIFELOG opens that platform's local database and settings store.
3. Vault metadata is loaded. If a vault is configured, the user must unlock it before protected diary/workspace content is read or written. If no vault exists, LIFELOG opens the local dashboard in unencrypted local mode; enabling the vault later migrates existing records.
4. The shared UI loads records through the repository interface, rather than accessing Room or SQLite directly.
5. Changes are saved to the local repository. No cloud service is required for ordinary editing.

Android currently uses Room in the app-private database file `lifelog-room.db`. The previous Android SQLDelight database is retained and imported through a migration path; the old file is not intended to be manually deleted during migration.

Windows uses SQLite/JDBC under the current Windows user's home directory:

```text
%USERPROFILE%\\.lifelog\\lifelog.db
```

Database rows contain some visible metadata such as stable record IDs and timestamps. Settings and schema metadata are not all encrypted. Keep the app device account protected.

### Vault and encryption

LIFELOG uses a random vault master key, a passphrase-derived wrapping key (Argon2id), and AES-256-GCM to protect the vault master key. Diary/workspace payloads are encrypted before persistence through the encrypted repository boundary. Android optionally supports strong-biometric unlock through Android Keystore.

Important:
- The passphrase remains the primary vault unlock method.
- Windows uses the passphrase; Windows DPAPI/CNG key wrapping is not currently implemented.
- The recovery credential is a local vault-recovery feature, not a cloud reset. Keep it offline and separately from the device. The recovery envelope is local and is not currently a substitute for a full encrypted backup.
- Encrypted backups require a separate backup passphrase. Test restore with a small backup before trusting it.
- Do not delete database files, vault metadata, or old migration files manually.

See [Security Design](SECURITY.md) for the precise threat model and current limitations.

## 4. Android app guide

### Install and first launch

Use the Android debug APK produced by CI or build it locally (instructions in section 7). Install the APK and launch **LIFELOG**. A new install opens the dashboard without requiring a passphrase. Diary and workspace records remain local but are not vault-encrypted until you enable the vault in **Settings → Privacy & Security → Enable encrypted vault**. Vault setup is optional; once enabled, choose a strong passphrase and confirm it carefully. There is no server-side password reset.

For existing installations, allow the database migration to complete. Keep the old app data and a verified backup until you have confirmed that your entries appear correctly.

### Main workflows

#### Tasks, notes and money

- Open **Tasks & reminders** from the More workspace directory to create a task, set its due date, choose a priority, record progress and optionally set a local Android reminder time.
- A task reminder needs both a due date and a 24-hour time such as `08:30`. Android notification permission must be allowed. Notifications intentionally use generic wording and do not reveal task titles on the lock screen.
- Open **Income & expenses** to record an income, expense or monthly budget. Amounts use up to two decimal places; use an ISO currency code such as `PKR` or `USD`. The finance summary never adds different currencies together. For a monthly budget, choose Budget and set the month start to `YYYY-MM-01`.
- Open **Quick notes** to create searchable private notes with tags. All three workspaces use the same local encrypted workspace-record path when the vault is enabled.

- **Journal:** create, edit, delete, search and favorite entries; filter all or saved memories; sort newest-first, oldest-first or saved-first; add mood and tags.
- **Workspaces:** goals/habits, timeline, mood summaries, time capsules, memories and other record-based modules. Workspace lists support searching titles, notes and tags, sorting newest-first, oldest-first or by target date, and showing the filtered result count. Goals also support All, Active, Completed and Overdue filters; overdue means an incomplete goal with a target date before the device's local current date. Goal items can store an optional 0–100% progress value; the editor validates it and cards show a progress bar. Goals can also store up to 50 dated milestones. Add one per line in the goal editor using `YYYY-MM-DD | milestone title | todo` (or `done`); cards show the completion count and up to three milestones, each with a quick Done/Reopen action. Habit cards show the current streak, best streak, total unique check-in days and check-ins in the rolling seven-day window. A check-in is stored once per habit per date; future-dated check-ins do not inflate totals or streaks. Goal items can store a weekly habit schedule using weekday abbreviations (Mon–Sun); an empty schedule means every day. The schedule is editable in the goal item form and displayed on the habit card. Scheduled weekdays define the weekly consistency denominator and streak opportunities: rest days are skipped, while a missed scheduled day breaks the current streak. For legacy every-day habits, an unchecked current day remains pending and preserves yesterday's streak. Check-ins remain available on any day, so the schedule does not block unscheduled-day check-ins. Per-habit reminder alarms are not yet implemented. Some modules are still generic record workflows rather than fully specialized experiences.
- **Attachments:** attach supported files to a saved diary entry. Android imports the selected content through the system document picker and encrypts it into app-private storage. Current import limit is 25 MiB per attachment. Image preview and encrypted deletion are available; general document open/share and attachment sync are still limited.
- **Voice/video:** Android can record voice notes and use the system camera for video, then import the result into encrypted attachment storage. The OS camera/microphone UI handles capture.
- **OCR:** Android OCR is local. The bundled ML Kit scripts include Latin, Devanagari, Chinese, Japanese and Korean. Urdu uses the optional Tesseract model: open Settings → OCR, download the Urdu model while online, then use Urdu script recognition offline after installation. OCR output is shown for review; it is not automatically saved. Nastaliq quality depends on the image and model and needs real-device validation.
- **Backup/restore:** use the encrypted archive workflow from Settings. Choose and securely store a backup passphrase that is separate from the vault passphrase. A backup is only useful if you have tested importing it.
- **Reminders:** enable the daily reminder and grant notification permission when Android asks. The reminder uses an inexact local schedule; it is not a guaranteed exact alarm. The notification includes a **Snooze 10 min** action that schedules a separate one-time reminder without changing the next daily reminder.

### Android permissions

Android requests access in context. Denying an optional permission should not prevent ordinary text journaling.

| Permission / system access | Used for |
| --- | --- |
| Notifications (Android 13+) | Daily reminder notifications |
| Microphone | Recording voice notes |
| Bluetooth / Nearby devices | Bluetooth sync transport foundations |
| Network / Wi-Fi state | Local Wi-Fi discovery and experimental sync |
| System photo/document picker | Selecting OCR images and diary attachments |
| System camera app | Capturing OCR photos or video; LIFELOG uses the system capture flow |
| Biometric prompt | Optional strong-biometric vault unlock |

Do not grant permissions simply because the app lists them. Grant them when you use the corresponding feature. QR scanning is handled by Google Play services Code Scanner and does not require LIFELOG to request broad camera permission for that scanner flow.

### Android settings

- **Appearance:** light/dark theme and compact layout; values are stored locally.
- **Vault:** optional passphrase encryption. If enabled, settings provide passphrase management, auto-lock duration, optional biometric unlock, and recovery-key controls when available in the build. Without a vault, local diary/workspace data is stored without vault encryption; encrypted attachments, voice notes and video imports require enabling the vault.
- **OCR:** enable/disable OCR, select script, download/remove optional Urdu trained data, check model status.
- **Notifications:** daily reminder enable/time and notification permission/settings.
- **Attachments/storage:** inspect encrypted attachment storage and run supported cleanup/repair actions.
- **Sync Center / Sync Options:** configure local sync preferences, choose content categories, select a transport, and control discovery/pairing.

A saved sync option does not automatically mean a background sync worker is active. Background scheduling and cross-platform sync remain unfinished.

### Android local sync — experimental

For the current experimental Wi-Fi flow, both Android phones should be on the same Wi-Fi network or one phone's hotspot. One device makes itself visible/listens; the other discovers it or scans the invite QR. Compare the identity fingerprint and approve the intended send/receive direction on both devices.

Discovery alone does not establish trust. Do not approve an unexpected fingerprint. Bluetooth transport is not yet an active end-to-end sync workflow. USB/MTP is intentionally excluded from sync; use encrypted backup/restore for file-based migration. Android-to-Windows sync is not currently available.

## 5. Windows desktop app guide

### First launch

Run the LIFELOG Windows executable from the portable app directory (or run the desktop target from the project). The desktop app stores its own data in `%USERPROFILE%\\.lifelog\\lifelog.db`. It does not automatically open or share the Android Room database.

Create/unlock the Windows vault with your passphrase. For security and portability, keep the Windows vault passphrase and backup passphrase safely recorded. The Android biometric wrapper does not transfer to Windows.

### Windows features and workflow

Windows provides the shared journal and workspace UI, local SQLite persistence, vault-protected record payloads, and desktop file dialogs. Some Android-only features (Room, Android notifications, biometric prompt, Android attachment provider, camera/voice capture and local sync UI) do not automatically exist on Windows.

### Optional Windows OCR with Xiaomi-OCR-0

This is an optional local model workflow and is not required for journaling.

1. Install Ollama for Windows and start it.
2. Open PowerShell in the LIFELOG repository.
3. Run:

   ```powershell
   .\\scripts\\setup-xiaomi-ocr.ps1
   ```

   To pull the model and start an interactive Ollama session, use:

   ```powershell
   .\\scripts\\setup-xiaomi-ocr.ps1 -RunModel
   ```

4. Confirm Ollama is listening locally at `http://127.0.0.1:11434`.
5. In LIFELOG, choose **Scan image or PDF with OCR**, select a supported image or PDF, and approve the local processing confirmation.
6. Review the extracted text. Choose **Add to diary** to open the normal editor; save explicitly to store it in the vault.

The model is approximately 1.8 GB and is downloaded separately. LIFELOG does not send the selected image to a cloud OCR endpoint; the connector is restricted to the local Ollama loopback address. Performance depends on the PC's RAM, CPU/GPU and Ollama configuration. Details and size limits are in [Windows OCR guide](XIAOMI_OCR_0.md).

## 6. Configure Android and Windows together

### Current reality

Android and Windows are separate local installations:
- Android database: app-private Room database.
- Windows database: `%USERPROFILE%\\.lifelog\\lifelog.db`.
- Each has its own vault envelope and local settings.
- A record appearing on one platform does not automatically make it appear on the other.
- The experimental Android sync protocol is not yet a supported Windows peer implementation.

### Recommended safe setup

1. Install and open LIFELOG on each device separately.
2. Create a vault on each installation. Use a unique, strong passphrase for each local vault unless the app's tested transfer workflow explicitly requires otherwise.
3. Keep the encrypted backup of each device in a separate location, and keep its backup passphrase separately.
4. Do not copy the raw Android Room database into the Windows `.lifelog` folder or vice versa. The schemas, drivers, vault metadata and migration behavior are different.
5. Until Android↔Windows sync is implemented and tested, move data only through a documented encrypted export/import workflow supported by the build. Do not assume the Android experimental pairing screen can pair with Windows.
6. Before importing, keep a verified backup of the destination device. Review conflicts and avoid overwriting existing records.

### Network and API configuration

There is no required LIFELOG server, account, API key, Firebase project, or paid hosting configuration. The Android sync listener uses the documented local experimental transport; Windows OCR uses the local Ollama endpoint. Do not expose Ollama or the sync port to the public internet.

## 7. Developer setup and build

### Requirements

- Windows 10/11 or a supported development OS.
- JDK 17.
- Gradle 8.14.3 (the CI workflow pins this version).
- Android SDK platform 36 and build-tools 36.0.0 for Android builds.
- Android Studio is recommended for Android SDK/ADB and device debugging, but the project CI invokes Gradle directly.
- Internet is needed to download Gradle/dependencies and the optional OCR model. After dependencies/models are cached, ordinary app usage is offline.

### Clone

```powershell
git clone https://github.com/abdulraheemnohri/LIFELOG.git
cd LIFELOG
```

### Android debug APK

Connect an Android device with USB debugging enabled, or use an emulator. From the repository root:

```powershell
gradle :composeApp:testDebugUnitTest
gradle :composeApp:assembleDebug
```

APK output:

```text
composeApp\\build\\outputs\\apk\\debug\\
```

Install with ADB:

```powershell
adb install -r composeApp\\build\\outputs\\apk\\debug\\composeApp-debug.apk
```

The APK is a **debug build**, not a signed production release.

### Windows desktop tests and portable app

```powershell
gradle :composeApp:desktopTest
gradle :composeApp:createDistributable
```

The portable Windows app image is generated under:

```text
composeApp\\build\\compose\\binaries\\main\\app\\
```

Run the generated LIFELOG executable from that folder. The folder contains the runtime files; do not copy only the EXE by itself.

### CI artifacts

GitHub Actions runs Android unit tests and assembles a debug APK, and runs Windows desktop tests and creates a portable Windows app image. Successful workflow artifacts are retained for 14 days. Download the artifact from the successful workflow run; verify the run's commit SHA matches the source you intend to test.

## 8. Troubleshooting

**Gradle cannot find Java / wrong Java version**  
Install JDK 17 and configure `JAVA_HOME` to its installation directory. Open a new terminal and run `java -version`.

**Android SDK/platform missing**  
Install Android SDK Platform 36 and Build Tools 36.0.0 using Android Studio SDK Manager, or use the SDK setup in the CI workflow. Confirm `ANDROID_HOME` points to your SDK folder.

**APK installs but old entries are missing**  
Do not clear app data or delete the old database. Confirm the migration completed, check the app's storage error message, and preserve a copy of the old database before attempting recovery.

**Vault will not unlock**  
Check the exact passphrase and keyboard layout. There is no server reset. Try the recovery key only if it was configured and the local recovery envelope still exists. Restore from a verified encrypted backup if necessary.

**Android OCR says Urdu model missing**  
Connect to the internet, open OCR settings, download the optional Urdu trained data, and wait for the verified install status. After installation, OCR runs locally. If the download fails integrity verification, it should not install the model; retry from a trusted network.

**Windows OCR cannot connect**  
Start Ollama, check that the local service responds at `127.0.0.1:11434`, and confirm the model was downloaded. LIFELOG intentionally rejects remote/LAN Ollama endpoints.

**Sync cannot find the other phone**  
Confirm both devices are on the same Wi-Fi/hotspot, local discovery is enabled, and the listener is active. Discovery may be blocked by router client isolation. Compare fingerprints and approve on both sides. Current sync is experimental; it may not support background or cross-platform transfer.

**Portable Windows app fails when moved**  
Move the entire generated `app` directory, not only the executable. Rebuild the distributable on Windows if runtime files are missing.

## 9. Feature maturity

Use [FEATURES.md](FEATURES.md) for the live feature map and [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md) for engineering details. In general:

- Journal, local storage, vault-backed record payloads and local statistics are the core working foundation.
- Android has more platform features: attachments, voice/video import, reminders, biometrics, backup/restore, OCR and experimental Wi-Fi sync.
- Windows has a separate desktop database and optional local Ollama OCR.
- Specialized workspace depth, complete media workflows on Windows, automated background sync, Bluetooth pairing, Android↔Windows sync, deletion/conflict UI, release signing and physical-device QA remain release gates.

## 10. Privacy, backup and support checklist

Before storing important personal data:

- Set a strong vault passphrase and test unlock after restarting the app.
- Create an encrypted backup and verify restore on a test installation.
- Keep recovery material and backup passphrase separate from the device.
- Keep OS account/device lock enabled.
- Do not expose local sync or Ollama ports to the public internet.
- Review incoming device fingerprints and approve only the intended peer.
- Keep a backup before database migrations, imports or experimental sync.

LIFELOG is local-first and designed to avoid required cloud infrastructure, but it is still under development. Treat experimental features as experimental until their release gates and real-device tests are complete.
