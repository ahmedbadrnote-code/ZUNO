# AGENTS.md — ZUNO

## Repo Identity
- Repository: `ahmed-badr-0111/ZUNO`, default branch: `main`.
- Git uses SHA-256 object format (`GIT_DEFAULT_HASH=sha256`).
- Android app ID MUST stay `com.ahmedbadr.myai` to preserve install/update continuity.
- Stack: Kotlin, Jetpack Compose + Material 3, Room/SQLite (`my_ai_local.db`, schema v3 with migrations 1->2 and 2->3), OkHttp WebSocket + HTTPS REST, Java 17, minSdk 23, compile/targetSdk 36, Gradle 8.13.

## Build & Test Commands
- Default verification (use this for PRs):
  - Run the local Gradle commands below when a local shell/Gradle environment is available; otherwise rely on the automatic GitHub Actions PR workflow.
  - JVM unit tests: `gradle --no-daemon :app:testDebugUnitTest`
  - Debug APK build: `gradle --no-daemon :app:assembleDebug`
  - Signed release APK (CI/when signing env vars exist): `gradle --no-daemon :app:assembleRelease` (requires `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` in env)
- Check whether a Gradle wrapper exists before invoking `./gradlew`; use `gradle --no-daemon` when none is present.
- **Emulator / instrumentation policy (OFF by default):**
  - Do NOT run `bash scripts/run-room-tests.sh` and do NOT dispatch CI with `run_instrumentation=true` unless the user explicitly asks for it in that turn.
  - Keep `scripts/run-room-tests.sh` and `app/src/androidTest` intact in the repo (do not delete them unless asked), and do not spend turns debugging emulator flakiness.
  - In PR summaries, report instrumentation tests in one short line: `Instrumentation tests: skipped (emulator disabled by default)`. Never imply they passed.
  - When a change touches `MyAiDatabase.kt` (Room/migrations) or `ApiKeyVault.kt` (Android Keystore), rely on JVM tests + APK build, then note briefly that the user should verify on a real phone.
- CI workflows: `.github/workflows/android-build.yml` and `.github/workflows/zuno-source-export.yml`.

## CI Quota, Branching & Commit Hygiene
- Always work on a dedicated feature branch; do not commit or push directly to `main` unless the user explicitly instructs otherwise.
- The Android build workflow runs automatically for qualifying pull-request changes targeting `main`; it must NOT have an automatic `push` trigger. Do not add one without the user's explicit approval.
- Treat a successful PR workflow run as the required CI verification for the change. Do not add a duplicate post-merge build solely to repeat checks already completed on the PR.
- Keep `concurrency` enabled for the Android build workflow with `cancel-in-progress: true`, so newer updates supersede older runs for the same PR.
- Manual `workflow_dispatch` is opt-in only. Never dispatch it unless the user explicitly asks in that turn; instrumentation additionally requires explicit `run_instrumentation=true` approval.
- Batch all edits for a task into one atomic commit. Never update files one by one via per-file commits or GitHub API single-file edits, especially on `main` or an already-open PR.
- Verification policy: if local Gradle execution is available, run `gradle --no-daemon :app:testDebugUnitTest` and `gradle --no-daemon :app:assembleDebug` before opening a PR. If working in a remote GitHub-only environment without local Gradle execution, do NOT block or refuse the task — verify all imports, types, and cross-file references carefully across the repo, push one atomic commit to a feature branch, and rely on the automatic GitHub Actions PR workflow for verification. In the PR summary, state `Local Gradle verification: skipped (remote GitHub-only environment; relying on PR CI)`. Still avoid trial-and-error push loops: batch any CI fixes into a single commit.
- Minimize pushes on an open PR: batch follow-up fixes into one commit and push once instead of pushing small tweaks file by file.
- Docs/tracking files (`AGENTS.md`, `README.md`, `docs/**`) are excluded from Android build workflow path filters; doc-only commits should still include `[skip ci]` as an extra safeguard.

## Communication
- Chat language: Always reply to the user in Egyptian Arabic for explanations and summaries, while keeping code, file paths, commit messages, PR titles/descriptions, and repo documentation in English.

## Architecture & Security Invariants
- Local-first app with no ZUNO backend. Never store API keys in Room, logs, commits, or chat. Keys live encrypted via AES-256-GCM in `noBackupFilesDir` backed by Android Keystore (`ApiKeyVault.kt`).
- Never hardcode, print, or ask the user to paste raw signing keystores/passwords into chat. Keep signing secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`) out of untrusted/PR build paths when touching CI.
- `SmartApiPool` is a local request scheduler, NOT a quota bypass.
- Tap-to-verify `:countTokens` uses `SmartApiPool` failover and zeroes API keys/inline buffers without incrementing generation RPD/TPM usage counters.
- Android Share Sheet ingestion reuses the same MIME, size, and capability validators as the in-app pickers with zero auto-send; the Quick Settings Tile is enabled by default in the manifest (always-on), automatically resets a previously disabled component to its manifest default during app startup after upgrades, and has no Settings toggle card.
- Chat composer supports image attachments plus capability-gated document attachments (text/code for all models, PDF for Gemini models with supportsPdf, and Office/OpenDocument files for models with supportsOfficeDocuments such as Hydrogen/Helium); audio uses dedicated tools, and video file upload is not implemented.
- Web tools (`google_search` grounding on free-tier `gemini-2.5-flash-lite` and `url_context` on Gemini models) are strictly capability-gated via `ModelCapabilityRegistry.sanitizeFeatureFlags`; returned source URLs are restricted to `http`/`https` schemes and persisted in assistant `generationSettingsJson` with zero Room schema changes.
- YouTube video URLs are capability-gated via `supportsYouTubeUrl`, capped at 2 per request, serialized as `fileData.fileUri` on the latest user turn only to protect free-tier TPM, and automatically included in `:countTokens` checks.
- Chat-to-Live Voice context handoff is user-controllable, bounded to 12 recent completed messages / 4,000 characters inside `setup.systemInstruction`, and never alters Live Voice audio capture/playback pipelines.
- Memory suggestions trigger a separate Gemini API request (not offline); pending suggestions require user approval before activation.
- Do not add generic HTTP 400 failover. Any HTTP 400 retry must match the exact credential-invalid reason + Google service within the same error detail.
- User-facing Gemini REST, audio, TTS, token-check, and abnormal `finishReason` (`MAX_TOKENS`, `SAFETY`, `RECITATION`) explanations route through `GeminiErrorExplainer`; strict HTTP 400 failover logic in `GeminiApiErrorParser` remains unchanged.
- Do not enable R8/resource shrinking speculatively without an agreed target and regression test plan.

## Project File Map
The following map covers every current Kotlin source file under `app/src/main/java/com/ahmedbadr/myai/` (96 files). Keep it synchronized with the source tree whenever files are added, renamed, or deleted.

### Root (`com.ahmedbadr.myai`)
- `AppDialogs.kt` — Privacy notices and conversation/API-account dialogs.
- `AppHelpers.kt` — Shared app helpers for audio metadata, API requests, errors, and context lookup.
- `AppLifecyclePolicy.kt` — Pure JVM lifecycle policies for atomic cold-start account hydration, process-death reconciliation, and incoming share guards.
- `AudioAndBackupPolicy.kt` — Pure JVM policies for live handshake foreground guards, cross-tool TTS/audio coordination, backup concurrency protection, and post-import target resolution.
- `BranchCompactionSheet.kt` — AMOLED Material 3 bottom sheet for Full Branch and Summarize & Branch compaction with live token savings and editable summary preview.
- `ChatCodeHighlighter.kt` — Lightweight zero-dependency O(N) syntax highlighter tokenizer for Markdown code blocks.\n- `ChatMathFormatter.kt` — Lightweight pure-Kotlin LaTeX-to-Unicode math formatter with LRI/PDI BiDi isolation and currency-safe inline math detection.\n- `ChatConcurrencyPolicy.kt` — Pure JVM concurrency guards for dual-world Chat/Agent execution, Swarm send/fork exclusion, conversation-switch ghosting prevention, deletion cleanup, and auto-scroll state transitions.\n- `ChatAttachmentOverlays.kt` — Full-screen pinch-to-zoom image lightbox and AMOLED document preview dialogs.
- `ChatDrawerComponents.kt` — Chat-history drawer components.
- `ChatEscalationAndExport.kt` — Pure Kotlin escalation-context builder, safe Markdown filename sanitizer, and message/conversation/Swarm-trace Markdown formatters.
- `ChatEscalationAndExportSheets.kt` — AMOLED Escalate to Agent and Markdown export sheets with SAF Save and FileProvider Share helpers.
- `ChatMarkdownParser.kt` — Parses Markdown content into renderable chat blocks.
- `ChatMarkdownRenderer.kt` — Renders parsed Markdown blocks in chat messages.
- `ChatMediaPanels.kt` — Selected media, transcription, and live-session panels and related state helpers.
- `ChatMessageComponents.kt` — Message bubbles, streaming UI, Agent-world trace indicators and Inspect Swarm actions, thumbnails, and message-list helpers.
- `ChatScrollPolicy.kt` — Pure JVM policy helpers for smart auto-scroll, welcome/streaming indexing, jump-to-bottom visibility, and streaming Markdown throttle cadence.
- `ConversationCompactionPolicy.kt` — Pure JVM policies for turn-safe sliding-window compaction, quota-aware summarizer routing, ascending timestamps, unique branch titles, and token savings estimation.
- `ContextCheckpointStore.kt` — Atomic local JSON sidecar persistence for rolling context checkpoints, prompt-token anchors, undo history, and orphan cleanup without Room schema changes.
- `ContextMeterPolicy.kt` — Practical model/TPM working ceilings, four-segment context accounting, rolling checkpoint planning, mutation/fork integrity, and exponential auto-compaction backoff.
- `ContextMeterUi.kt` — Shared Chat Context Meter, compaction divider, and checkpoint View/Edit/Undo sheet.
- `ChatScreenUi.kt` — Dual-World Chat/Agent screen chrome, world-aware composer controls, status/welcome cards, and retry actions.
- `GenerationViewModel.kt` — Chat and Agent Swarm generation jobs, streaming lifecycle, cancellation, partial findings, and persisted run-trace coordination.
- `MainActivity.kt` — Android activity entry point and Compose host.
- `ModelSettingsPanel.kt` — Model configuration panel UI.
- `ModelUsagePanel.kt` — Model usage and quota display UI.
- `MyAiApp.kt` — Root Dual-World Chat/Agent coordinator for Swarm state, context-aware settings, Live Radar, keep-screen-on, trace lifecycle, and feature orchestration.
- `SelectionPickers.kt` — Reusable selection controls and picker UI.
- `ShareIntentHandler.kt` — Android ACTION_SEND / ACTION_SEND_MULTIPLE parser, MIME classifier, and shared-content prompt presets.
- `SettingsScreen.kt` — Settings screen and API-account/model configuration dialogs.
- `TtsAudioPlayer.kt` — Text-to-speech audio playback controller.
- `ZunoQuickSettingsTileService.kt` — Always-on Quick Settings Tile service (API 24+) and PackageManager upgrade-reset helper.

### `data/`
#### `data/backup/`
- `BackupImportCleanup.kt` — Cleanup and reconciliation after backup import.
- `ChatBackupArchive.kt` — Chat backup archive serialization and import/export handling.

#### `data/local/`
- `MyAiDatabase.kt` — Room database definition, entities, and migrations.

#### `data/local/dao/`
- `LocalDaos.kt` — Room DAO interfaces and local database queries.

#### `data/local/entity/`
- `ApiAccountEntity.kt` — Persisted API-account records.
- `ConversationEntity.kt` — Persisted conversation records.
- `MemoryEntity.kt` — Persisted memory records.
- `MessageEntity.kt` — Persisted chat-message records.
- `ModelSettingsEntity.kt` — Persisted model and generation settings.

#### `data/repository/`
- `LocalDataRepository.kt` — Repository operations over local conversations and data.
- `ConversationSearch.kt` — Offline global message search hit model, SQL LIKE escaping, snippet builder, and in-chat search helpers.
- `MemorySuggestionGenerator.kt` — Generates candidate memory suggestions from conversation content.
- `SecureApiAccountRepository.kt` — Coordinates secure API-account storage and access.

### `gemini/`
- `ApiAccountRemovalState.kt` — State and rules for API-account removal flows.
- `GeminiApiErrorParser.kt` — Shared ErrorInfo, RetryInfo, QuotaFailure, token usage, and Live handshake failover parser and policy.
- `GeminiAudioUnderstandingClient.kt` — Gemini audio-understanding requests.
- `GeminiChatRepository.kt` — Chat orchestration, request execution, and response handling.
- `GeminiDocumentAttachmentStore.kt` — Stores, validates, classifies, clones, and cleans up private PDF, Office, and text/code document attachments.
- `GeminiErrorExplainer.kt` — Pure JVM unified error classifier, user-facing message builder, recovery action recommender, and abnormal finishReason explainer.
- `GeminiFilesClient.kt` — Resumable Gemini Files API upload and remote cleanup client for large document attachments.
- `GeminiGroundingMetadata.kt` — Parses, sanitizes, merges, and persists Google Search grounding sources and URL context metadata on assistant messages.
- `GeminiGenerateContentClient.kt` — Gemini generate-content HTTP client with optional responseMimeType and structured generateDetailed safety isolation and grounding extraction.
- `GeminiImageAttachmentStore.kt` — Stores and manages image attachments for requests.
- `GeminiLinkDetector.kt` — Pure JVM detector and canonicalizer for YouTube video URLs and safe HTTP/HTTPS web links in chat drafts.
- `GeminiImageContextSelector.kt` — Selects image context for chat requests.
- `GeminiLiveTranscriptionClient.kt` — Gemini live-audio transcription WebSocket client.
- `GeminiLiveVoiceClient.kt` — Gemini live voice WebSocket client.
- `GeminiLiveVoiceContextBuilder.kt` — Pure JVM builder for bounded Chat-to-Live Voice context handoff (up to 12 completed messages / 4,000 chars) embedded in Live Voice setup.
- `GeminiStreamParser.kt` — Parses streamed Gemini response events and content.
- `GeminiTextContextSelector.kt` — Selects text/history context for chat requests.
- `GeminiTranscriptionClient.kt` — Gemini audio transcription client.
- `GeminiTtsClient.kt` — Gemini text-to-speech client.
- `ImageAttachmentLifecycle.kt` — Image-attachment lifecycle and cleanup state.
- `LiveVoiceAudioLifecycle.kt` — Live Voice audio resource lifecycle management.
- `ModelCapabilityRegistry.kt` — Model capability metadata and feature support registry.
- `PoolHealthUiState.kt` — Immutable Pool health UI state models, English status formatters, countdowns, and aggregate usage helpers.
- `ModelSettingsCodec.kt` — Encodes and decodes persisted model settings.
- `ModelUsageBucketState.kt` — Usage-bucket state and accounting helpers.
- `ModelUsageTracker.kt` — Tracks model usage and quota consumption.
- `SharedPreferencesMutationLocks.kt` — Coordinates serialized SharedPreferences mutations.
- `SmartApiPool.kt` — Schedules API requests across configured accounts.
- `SmartApiPoolFairShare.kt` — Pure JVM Fair-Share lease models, minute-saturation & Chat Reserve policy, and RPD/RPM/TPM/LRU account ranker.
- `TokenBudgetEstimator.kt` — Local pre-flight token estimator, model TPM/context ceiling resolver, severity classifier, and compact formatter.
- `SmartApiPoolPolicy.kt` — Smart API pool selection and retry policy.
### `swarm/` (`com.ahmedbadr.myai.swarm`)
- `SwarmBlackBoxStore.kt` — Secret-free local trace persistence in filesDir/swarm-traces/ with 250KB capping, messageId promotion, and orphan/stale-temp cleanup.
- `SwarmDocumentExtractor.kt` — Offline Agent document intake and extraction for PDF (via pdfbox-android 2.0.27.0), DOCX, PPTX, ODT, ZIP source archives, code, and text with size, archive traversal, binary-content, and scanned-PDF safeguards.
- `SwarmMapReducePolicy.kt` — Budget-aware document chunking with overlap, adaptive parallel Map lanes, and balanced hierarchical Tree Reduce planning.
- `CustomSquadStore.kt` — Local JSON persistence for user-owned Custom Squads, three built-in starter templates, clone/CRUD operations, and input sanitization without Room migrations.
- `SwarmExecutionState.kt` — Pure JVM live radar StateFlow models, execution phases, run request/outcome contracts, and partial-findings Markdown formatter.
- `SwarmModels.kt` — Pure JVM ZunoSwarmEngine domain contracts, configuration, routing descriptors, and secret-free trace models.
- `SwarmPolicy.kt` — Pure JVM swarm policies for adaptive concurrency, 3-way model/thinking routing, ironclad JSON parsing, fast-exit gap analysis, source deduplication, and trace size capping.
- V3 D2: Adaptive Turbo Hedge races eligible worker calls with first-valid-wins semantics; `SmartApiPool.acquireHedgeSpareLease` enforces STRICT Chat Reserve protection and preserves primary spare capacity. Judge calls are never hedged.
- V3 D3: Optional, user-enabled `targetSdk 36` `dataSync` `SwarmForegroundService` supports Android 14–16, `POST_NOTIFICATIONS`, an actionable Stop notification, `onTimeout` cleanup, and battery-safe `keepScreenOn` integration through `SwarmBackgroundRunBridge`.
- `SwarmForegroundService.kt` — Opt-in Android 14–16 `targetSdk 36` `dataSync` foreground service, notification/Stop action lifecycle, pure notification formatter, and `SwarmBackgroundRunBridge` state handoff.
- `SwarmPreferencesStore.kt` — SharedPreferences persistence for Agent SwarmConfig and standalone custom SafetySettings without Room schema changes.
- `SwarmPromptBuilder.kt` — Pure JVM clean-room prompt builders for Deep Research and War Room recipes plus ModelCapability descriptor mapping.
- `SwarmRadarAndTraceUi.kt` — AMOLED Live Swarm Radar card (Live Peek, Skip Stuck Lane, Stop), Partial Findings banner, inline Pre-Flight Plan Approval editor, and Inspect Swarm trace viewer sheet.
- `SwarmSettingsSheet.kt` — Standalone Context-Aware Agent Swarm settings bottom sheet (models, adaptive thinking, presets, quota guardrails, isolated judge style, safety, Review Plan Before Launch toggle, One-Shot, and Pool Health shortcut).
- `CustomSquadSheets.kt` — AMOLED My Squads builder and editor sheets for starter templates, custom member roles, temperatures, and execution patterns.
- `ZunoSwarmEngine.kt` — Unified multi-agent orchestrator with Custom Squad Builder execution (Parallel Specialists + Judge and Lead + Critics + Judge), Best-of-N tournament, Pre-Flight Plan Approval, Fair-Share leasing, per-lane cancellation, safety isolation, Smart Fast-Exit, and hybrid streaming Judge; Custom Squads use zero web tools and require no Room migration.

### `security/`
- `ApiKeyVault.kt` — Encrypts and securely stores API keys using Android Keystore.

### `ui/`
- `MemoryManagerPanel.kt` — Memory management panel UI.

##### `ui/components/`
- `ZunoButtons.kt` — Shared AMOLED CTA button variants and icon-button primitives.
- `ZunoCardsAndHeaders.kt` — Shared elevated card surfaces, section headers, and reusable content containers.
- `ZunoMenusAndPickers.kt` — Elevated dropdown menus, grouped model pickers, and unified safety-threshold catalog.

### `ui/theme/`
- `MyAiTheme.kt` — Compose theme, colors, and typography definitions.

### Android Resources (`app/src/main/res/`)
- `drawable/zuno_robot.xml` — App launcher icon and welcome mascot vector drawable.
- `values/themes.xml` — Base AMOLED black `Theme.Zuno` cold-start window theme.
- `values-v31/themes.xml` — Android 12+ AMOLED black splash screen theme attributes.
- `xml/file_paths.xml` — Restricts the Markdown export FileProvider to `cacheDir/exports/`.

## Tracking & Batching Rules
- Do NOT maintain a giant narrative audit file in the repo. Track active work strictly in `docs/BACKLOG.md` (one short line per item).
- Delete completed items from `docs/BACKLOG.md` once their PR is merged — merged PRs and git log are the archive.
- Group related small/medium fixes into one focused PR (typically 3-5 items) by subsystem bucket:
  - `ci-security` (workflow triggers, secret exposure, scanners, dependency pins)
  - `data-backup` (Room queries, backup export/import, orphan cleanup, migrations)
  - `chat-state` (composer, editing, rotation/SavedStateHandle, partial replies)
  - `audio-live` (Live Voice, Live Transcription, recorded audio, TTS)
  - `pool-usage` (SmartApiPool, ApiKeyVault, usage/token accounting)
  - `ui-perf-docs` (Compose recomposition, error feedback, README sync)
- Separate into a dedicated PR whenever a change touches Room schema/migrations, release signing/secrets, or introduces a risky refactor.
- In every PR summary, list included backlog items, tests run, and any unverified areas in a few short lines.
- Update `README.md` only when user-visible behavior changes — keep it aligned with `main`, not aspirations.

## Audit Cap (Anti-Paranoia)
- During any code review, report at most **15 actionable findings** per pass, sorted by real user impact: `P1` (crash, data loss, secret exposure), `P2` (broken UX, wrong state, main-thread I/O, inaccurate accounting), `P3` (meaningful perf/cleanup).
- Omit theoretical edge cases without practical impact, style preferences, and duplicate entries. Verify external API claims against official docs before recording them as bugs.
