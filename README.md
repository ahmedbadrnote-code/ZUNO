# ZUNO

ZUNO is a local-first Android AI workspace built with Kotlin and Jetpack Compose (AMOLED Material 3). It connects directly to Google's Gemini APIs for dual-world **Chat** and multi-agent **Agent Swarm** workflows, multimodal document and image understanding, live voice, audio transcription/analysis, and text-to-speech. All conversations, memories, traces, and settings stay on your device; ZUNO has no application backend.

> **Project status:** Version **0.4.1** (version code **32**). Targets Android 16 (API **36**) and supports Android 6.0 (API **23**) and newer.

---

## Key Features

### 1. Dual-World Chat Experience
- **Streaming Gemini Chat:** Real-time streaming via `streamGenerateContent`, response retry/regeneration, editing any previous user turn to regenerate from that point, and explicit saving of interrupted partial responses instead of silently discarding or marking them complete.
- **Rich Message Rendering:** Markdown support for headings, lists, blockquotes, dividers, and pipe tables; zero-dependency O(N) syntax highlighting for fenced code blocks; and pure-Kotlin LaTeX-to-Unicode math formatting with BiDi isolation.
- **Multimodal Attachments (Capability-Gated):**
  - **Images:** JPEG, PNG, WebP, HEIC, and HEIF — up to **4 images** (8 MB/image, **12 MB combined** per request) with a full-screen pinch-to-zoom lightbox.
  - **Documents:** Plain text/code for all models (up to 512 KB), PDF for PDF-capable models, and Office/OpenDocument files (`DOC/DOCX`, `XLS/XLSX`, `PPT/PPTX`, `ODT/ODS/ODP`) for supported models (such as Gemini 4 Hydrogen and Gemini Helium) — up to **2 documents** (15 MB/binary file, **20 MB combined**). Files over the 4 MB inline limit automatically upload through the resumable Gemini Files API with remote cleanup, paired with an in-app document preview sheet.
  - **Web Tools & YouTube Links:** Capability-gated Google Search grounding and URL Context (`http`/`https` source links persisted per message in `generationSettingsJson`), plus automatic YouTube URL detection and analysis (up to **2 YouTube URLs** per request on the latest user turn, included in `:countTokens` checks).
  - *Note: Raw video file upload is not implemented; audio uses dedicated tools.*
- **Context Meter, Checkpoints & Branching:** Live four-segment context meter, rolling local context checkpoints with view/edit/undo, turn-safe sliding-window compaction, and a Branch & Compaction sheet supporting **Full Branch** or **Summarize & Branch**.
- **Search, Escalation & Export:** Offline global search across conversations and in-chat search, one-tap **Escalate to Agent** from chat turns, and **Markdown export** (single message, full conversation, or Swarm trace) via SAF Save or Android Share (`FileProvider`).

### 2. Agent Swarm (Multi-Agent World)
- **Orchestration Recipes:**
  - **Deep Research:** Multi-angle planning, parallel lanes, Smart Fast-Exit gap analysis, and judge synthesis.
  - **War Room:** Architect, critic, and judge debate workflow.
  - **Best-of-N Tournament:** Parallel contestant drafts evaluated by a final judge.
  - **Custom Squads:** Build user-owned squads (2–5 members, custom roles and temperatures) using **Parallel Specialists + Judge** or **Lead + Critics + Judge**, plus 3 built-in starter templates (*Android Code Review*, *Study & Simplifier*, and *Decision & Risk Strategy*).
  - **Map-Reduce Document Analysis:** Budget-aware chunking with overlap, adaptive parallel Map lanes, and hierarchical Tree Reduce synthesis.
- **Offline Agent Document Intake:** Extracts text locally on-device from up to **6 documents** (**20 MB/file**, **35 MB combined**) across **PDF** (`pdfbox-android`), **DOCX**, **PPTX**, **ODT**, **ZIP** source archives, code, and plain text, with archive traversal and size safeguards.
- **Execution Controls & Live Radar:** Presets (**Turbo**, **Balanced**, **God Mode**), adaptive thinking tiers, optional **Pre-Flight Plan Approval** editor, **Adaptive Turbo Hedge** (races eligible worker calls while strictly protecting Chat Reserve; Judge calls are never hedged), and a hybrid streaming Judge.
- **Live Swarm Radar & Black Box Traces:** Real-time lane monitoring with Live Peek, Skip Stuck Lane, Stop, and Partial Findings banners; secret-free local run traces saved in `filesDir/swarm-traces/` (capped at 250 KB) with an **Inspect Swarm** viewer.
- **Opt-In Background Execution:** Optional user-enabled `dataSync` foreground service (`SwarmForegroundService`, Android 14–16 / `targetSdk 36` compliant) with progress notification, actionable Stop button, and `onTimeout` cleanup.
- **No Web Tools in Swarm:** Agent Swarm runs strictly **without** web search or URL context tools (`googleSearchEnabled = false`, `urlContextEnabled = false`).

### 3. Models, Smart API Pool & Quota Controls
- **Capability-Aware Model Catalog:** Supports Gemini and Gemma chat models alongside specialized transcription, Live API, and TTS models.
- **Per-Model Validated Settings:** Thinking levels/budgets, optional thought summaries, max output tokens, sampling (`temperature`, `topP`, `topK`), creativity presets, system instructions, stop sequences, seed, penalties, and safety thresholds — all validated against each model's declared capabilities.
- **Smart API Pool:** Client-side multi-account scheduler with Fair-Share leasing, Chat Reserve protection, cooldown/`Retry-After` tracking, Pool Health status dashboard, and strict HTTP 400 failover (only on `API_KEY_INVALID` for `generativelanguage.googleapis.com`). This is a local request scheduler, **not** a quota bypass.
- **Token Estimation & Accounting:** Local pre-flight token estimator, tap-to-verify `:countTokens` (using pool failover without incrementing generation RPD/TPM counters), and local per-account/per-model RPD, RPM, and TPM tracking.

### 4. Audio, Live Voice & Text-to-Speech
- **Recorded Audio:** Transcription via Gemini Transcribe and audio understanding/analysis with custom instructions.
- **Live Microphone Transcription:** Real-time WebSocket transcription with interim and final transcript updates.
- **Full-Duplex Gemini Live Voice:** Bidirectional voice conversations with mute, playback, supported Bluetooth communication routing, and optional bounded **Chat-to-Live Voice context handoff** (up to 12 recent completed messages / 4,000 characters injected into `setup.systemInstruction`).
- **Text-to-Speech:** On-demand assistant reply playback using temporary WAV cache files that are deleted when playback stops or finishes.

### 5. Local Memory
- User-managed memories that can be added, edited, approved, or deleted locally.
- Optional AI-generated memory suggestions triggered via a separate Gemini API request (not offline); suggested memories remain pending until explicitly approved by the user.

### 6. Android System Integration
- **Share Sheet (`Ask ZUNO`):** Accepts text, images, audio, PDFs, and Office/OpenDocument files via `ACTION_SEND` and `ACTION_SEND_MULTIPLE`, reusing the same MIME, size, and capability validators as in-app pickers with **zero auto-send**.
- **Quick Settings Tile:** Always-on Quick Settings tile (Android 7.0 / API 24+) for fast launch into ZUNO.

### 7. Offline Backup & Restore
- Export all conversations or a single conversation to a versioned `.myai-backup.zip` archive (up to 64 MB archive / 56 MB combined attachments).
- Backups include conversations, messages, image and document attachments, and per-message generation-settings snapshots.
- Import always generates fresh conversation, message, image, and document IDs.
- API accounts, API keys, and per-model settings are intentionally excluded from backups.

---

## Privacy & Security

- **Local-First & No Backend:** Chat history, memories, preferences, checkpoints, custom squads, and traces live locally in Room/SQLite and app-private storage. Android Auto Backup is disabled (`android:allowBackup="false"`).
- **Encrypted API Key Vault:** API keys are encrypted with **AES-256-GCM** using keys generated and retained inside **Android Keystore**, and written atomically to `noBackupFilesDir` (`ApiKeyVault.kt`). API keys are never stored in Room, logs, backups, or traces.
- **Permissions:** Requests `INTERNET` (Gemini APIs), `RECORD_AUDIO` and `MODIFY_AUDIO_SETTINGS` (live audio/voice), and `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC` / `POST_NOTIFICATIONS` (opt-in Swarm background execution).
- **User Disclosures & External Handling:** Displays privacy notices before sending images or audio, starting live sessions, or generating speech (with an option to suppress future prompts). Content you send is transmitted directly to Google's Gemini APIs under Google's own data handling and Free Tier terms.
- **Live Voice Auth Note:** Live Voice uses a standard API key for this personal app; production third-party apps should use Google's ephemeral-token architecture instead.

---

## Tech Stack

| Area | Technology |
|---|---|
| Language | Kotlin (`2.2.21`) |
| UI | Jetpack Compose (BOM `2026.04.01`), Material 3 |
| Persistence | Room / SQLite (`2.8.5`, KSP `2.3.15`) + atomic local JSON/SharedPreferences sidecars |
| Networking | OkHttp (`4.12.0`) WebSocket & HTTPS REST |
| Document Extraction | `pdfbox-android` (`2.0.27.0`) + pure-Kotlin Office/ZIP/XML extractors |
| Secret Storage | Android Keystore, AES-256-GCM, `AtomicFile` |
| Concurrency | Kotlin Coroutines & `StateFlow` |
| Build System | Gradle `8.13`, Android Gradle Plugin `8.13.2`, Kotlin DSL |

---

## Project Structure

```text
.
├── app/
│   ├── src/main/
│   │   ├── java/com/ahmedbadr/myai/
│   │   │   ├── data/         # Room v3 entities, DAOs, repositories, search, ZIP backup
│   │   │   ├── gemini/       # Gemini REST/WebSocket clients, Files API, grounding, pool, audio/live
│   │   │   ├── security/     # Android Keystore AES-256-GCM ApiKeyVault
│   │   │   ├── swarm/        # Multi-agent engine, Map-Reduce, Custom Squads, offline doc extractor, FGS
│   │   │   ├── ui/           # Memory manager, AMOLED theme, shared design-system components
│   │   │   └── *.kt          # Dual-world Chat/Agent UI, Context Meter, Markdown/Math/Code, ViewModel
│   │   ├── res/              # AMOLED themes, icons, FileProvider paths
│   │   └── AndroidManifest.xml
│   ├── src/test/             # JVM unit test suite (67 test files)
│   ├── src/androidTest/      # Room migration & Keystore instrumentation tests (4 test files)
│   └── schemas/              # Exported Room database schemas (v3)
├── docs/
│   └── BACKLOG.md            # Active, actionable work items
├── scripts/
│   └── run-room-tests.sh     # Bounded ADB boot checks & instrumentation runner
├── .github/workflows/
│   ├── android-build.yml     # PR-triggered JVM tests, APK build & optional manual instrumentation
│   └── zuno-source-export.yml # Manual source export with secret scanning
└── AGENTS.md                 # Repository engineering & AI agent rules
```

---

## Requirements

- **JDK 17**
- **Android SDK** Platform `36` & Build Tools `36.0.0`
- **Gradle `8.13`** *(no Gradle wrapper is included; invoke `gradle` directly)*
- **Git with SHA-256 object format support** (`GIT_DEFAULT_HASH=sha256`)
- An Android device or emulator running **API 23+** (microphone required for live audio/voice)
- At least one **Google Gemini API key**

---

## Build & Test

Run from the repository root:

```bash
# Run JVM unit tests
gradle --no-daemon :app:testDebugUnitTest

# Compile Android instrumentation tests without launching an emulator
gradle --no-daemon :app:compileDebugAndroidTestKotlin

# Build a debug APK (applicationId: com.ahmedbadr.myai.debug)
gradle --no-daemon :app:assembleDebug

# Build a signed release APK (applicationId: com.ahmedbadr.myai)
gradle --no-daemon :app:assembleRelease
```

### Release Signing

Release builds read these environment variables (PKCS12 uses the same store and key password):

- `ANDROID_KEYSTORE_PATH`: path to a `.p12` keystore file
- `ANDROID_KEYSTORE_PASSWORD`: keystore password
- `ANDROID_KEY_ALIAS`: release key alias

For GitHub Actions CI, configure these repository secrets:

- `ANDROID_KEYSTORE_BASE64`: Base64-encoded PKCS12 keystore
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`

Never commit keystores, passwords, API keys, or other signing material. The signed release APK is output to:

```text
app/build/outputs/apk/release/app-release.apk
```

---

## Continuous Integration

- **Android APK (`.github/workflows/android-build.yml`):**
  - Triggers automatically on **pull requests targeting `main`** (code/build paths only; docs excluded, `cancel-in-progress: true`, no automatic `push` trigger) and via opt-in manual **`workflow_dispatch`**.
  - Runs `:app:testDebugUnitTest` and `:app:compileDebugAndroidTestKotlin`, uploads Room schemas, and builds a **signed Release APK** for same-repository PRs/manual runs (or an **unsigned Debug APK** without signing secrets for fork PRs).
  - **Android Instrumentation Tests are OFF by default.** To run them explicitly, trigger **Actions → Android APK → Run workflow** with `run_instrumentation = true`, which provisions KVM and runs `bash scripts/run-room-tests.sh` (`:app:connectedDebugAndroidTest`). Never interpret skipped instrumentation steps on ordinary PR runs as passing tests.
- **ZUNO Source Export (`.github/workflows/zuno-source-export.yml`):** Manual `workflow_dispatch` workflow that packages repository source files into text bundles after scanning for accidental secret leaks.

---

## Data & Compatibility Notes

- **Application ID:** `com.ahmedbadr.myai` *(keep unchanged to preserve app update continuity)*
- **Room Database:** `my_ai_local.db`, schema **v3** with `MIGRATION_1_2` and `MIGRATION_2_3`
- **SDK Levels:** `minSdk 23`, `compileSdk 36`, `targetSdk 36`
- **JVM Target:** Java 17
- **Minification:** `isMinifyEnabled = false`

---

## License

No license file is currently present in this repository. Unless and until a license is added, do not assume the source is available for unrestricted reuse.
