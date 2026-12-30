package com.ahmedbadr.myai


import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

import androidx.compose.ui.platform.LocalDensity



import androidx.compose.runtime.derivedStateOf






import androidx.compose.foundation.layout.PaddingValues

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.gestures.scrollBy

import androidx.compose.foundation.gestures.animateScrollBy







import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.ahmedbadr.myai.data.local.MyAiDatabase
import com.ahmedbadr.myai.data.backup.ChatBackup
import com.ahmedbadr.myai.data.backup.ChatBackupArchive
import com.ahmedbadr.myai.data.backup.cleanupAfterBackupImportFailure
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.local.entity.MemoryEntity
import com.ahmedbadr.myai.data.repository.MemorySuggestionGenerator
import com.ahmedbadr.myai.ui.theme.MyAiTheme
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens
import com.ahmedbadr.myai.data.repository.LocalDataRepository
import com.ahmedbadr.myai.data.repository.MessageSearchHit
import com.ahmedbadr.myai.data.repository.findInChatMatchMessageIds
import com.ahmedbadr.myai.data.repository.stepSearchMatchIndex
import com.ahmedbadr.myai.data.repository.defaultTitleConversationIds
import com.ahmedbadr.myai.data.repository.splitMessagesForFork
import com.ahmedbadr.myai.data.repository.SecureApiAccountRepository
import com.ahmedbadr.myai.gemini.detectLinksInText
import com.ahmedbadr.myai.gemini.GeminiChatRepository
import com.ahmedbadr.myai.gemini.GeminiOperation
import com.ahmedbadr.myai.gemini.ErrorRecoveryAction
import com.ahmedbadr.myai.gemini.estimatePreFlightTokens
import com.ahmedbadr.myai.gemini.PreFlightTokenState
import com.ahmedbadr.myai.gemini.GeminiGenerateContentClient
import com.ahmedbadr.myai.gemini.GeminiTranscriptionClient
import com.ahmedbadr.myai.gemini.GeminiAudioUnderstandingClient
import com.ahmedbadr.myai.gemini.GeminiTtsClient
import com.ahmedbadr.myai.gemini.GeminiLiveTranscriptionClient
import com.ahmedbadr.myai.gemini.GeminiLiveVoiceClient
import com.ahmedbadr.myai.gemini.GeminiLiveVoiceContextBuilder
import com.ahmedbadr.myai.gemini.LiveVoiceContextHandoff
import com.ahmedbadr.myai.gemini.LiveVoiceSession
import com.ahmedbadr.myai.gemini.VoiceStatus
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ChatFeatureFlags
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelSettingsCodec
import com.ahmedbadr.myai.gemini.ModelUsageTracker
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.SmartApiPool
import com.ahmedbadr.myai.gemini.isRecoverableApiKeyReadFailure
import com.ahmedbadr.myai.gemini.shouldFailoverLiveHandshake
import com.ahmedbadr.myai.gemini.GeminiImageAttachmentStore
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.DocumentAttachmentCategory
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.imagesToDeleteWhenDraftIsDiscarded
import com.ahmedbadr.myai.gemini.deletePersistedRecordThenCleanup
import com.ahmedbadr.myai.gemini.imagesToDeleteAfterEditSave
import com.ahmedbadr.myai.gemini.shouldDeleteImageWhenRemovedFromDraft
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import androidx.compose.ui.platform.LocalView
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.gemini.PoolReservePolicy
import com.ahmedbadr.myai.swarm.CustomSquad
import com.ahmedbadr.myai.swarm.CustomSquadEditorSheet
import com.ahmedbadr.myai.swarm.CustomSquadStore
import com.ahmedbadr.myai.swarm.CustomSquadsSheet
import com.ahmedbadr.myai.swarm.SwarmBlackBoxStore
import com.ahmedbadr.myai.swarm.SwarmExtractedDocument
import com.ahmedbadr.myai.swarm.AgentDocumentIntake
import com.ahmedbadr.myai.swarm.MAX_AGENT_DOCUMENTS
import com.ahmedbadr.myai.swarm.MAX_AGENT_TOTAL_BYTES
import com.ahmedbadr.myai.swarm.MAX_TOTAL_EXTRACTED_CHARS
import com.ahmedbadr.myai.swarm.MAP_REDUCE_DEFAULT_QUERY
import com.ahmedbadr.myai.swarm.formatAgentDocumentSummaryLabel
import com.ahmedbadr.myai.swarm.planMapReduceExecution
import com.ahmedbadr.myai.swarm.SwarmConfig
import com.ahmedbadr.myai.swarm.builtInCustomSquads
import com.ahmedbadr.myai.swarm.SwarmPreferencesStore
import com.ahmedbadr.myai.swarm.SwarmPreset
import com.ahmedbadr.myai.swarm.SwarmRecipe
import com.ahmedbadr.myai.swarm.SwarmReserveMode
import com.ahmedbadr.myai.swarm.SwarmRunTrace
import com.ahmedbadr.myai.swarm.SwarmSettingsSheet
import com.ahmedbadr.myai.swarm.SwarmForegroundService
import com.ahmedbadr.myai.swarm.SwarmLiveRadarCard
import com.ahmedbadr.myai.swarm.SwarmPartialFindingsBanner
import com.ahmedbadr.myai.swarm.SwarmTraceViewerSheet
import com.ahmedbadr.myai.swarm.WorkspaceWorld
import com.ahmedbadr.myai.swarm.estimatePreFlightSwarm
import com.ahmedbadr.myai.swarm.resolveSwarmModels
import com.ahmedbadr.myai.swarm.toSwarmModelDescriptor
import com.ahmedbadr.myai.security.ApiKeyVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

private const val DEFAULT_AUDIO_INSTRUCTION = "Summarize this recording and list its key points."

private data class PendingMarkdownExport(
    val fileName: String,
    val subtitle: String,
    val markdownWithoutTrace: String,
    val markdownWithTrace: String,
    val hasTrace: Boolean,
    val traceCount: Int
)

@Composable
fun MyAiApp(
    incomingShare: IncomingSharePayload? = null,
    onConsumeIncomingShare: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val clipboardManager = LocalClipboardManager.current
    val database = remember(context) { MyAiDatabase.getInstance(context) }
    val localData = remember(database) { LocalDataRepository(database) }
    val accountRepository = remember(database, context) {
        SecureApiAccountRepository(database, ApiKeyVault(context))
    }
    val usageTracker = remember(context) { ModelUsageTracker(context) }
    val smartApiPool = remember(context) { SmartApiPool(context) }
    val imageStore = remember(context) { GeminiImageAttachmentStore(context) }
    val documentStore = remember(context) { GeminiDocumentAttachmentStore(context) }
    val contextCheckpointStore = remember(context) { ContextCheckpointStore(context) }
    val chatRepository = remember(localData, accountRepository, usageTracker, imageStore, documentStore, smartApiPool, contextCheckpointStore) {
        GeminiChatRepository(localData, accountRepository, usageTracker, imageStore = imageStore, apiPool = smartApiPool, documentStore = documentStore, contextCheckpointStore = contextCheckpointStore)
    }
    val transcriptionClient = remember { GeminiTranscriptionClient() }
    val audioUnderstandingClient = remember { GeminiAudioUnderstandingClient() }
    val ttsClient = remember { GeminiTtsClient() }
    val liveTranscriptionClient = remember { GeminiLiveTranscriptionClient() }
    val liveVoiceClient = remember(context) { GeminiLiveVoiceClient(context) }
    val ttsPlayer = remember(context) { TtsAudioPlayer(context) }
    val conversations by remember(localData) { localData.observeConversations() }
        .collectAsState(initial = null as List<ConversationEntity>?)
    val conversationList = conversations.orEmpty()
    val conversationPreferences = remember(context) {
        context.getSharedPreferences("my_ai_preferences", 0)
    }
    var privacyNoticePreference by remember(conversationPreferences) {
        mutableStateOf(PrivacyNoticePreferenceState(
            suppressNotices = conversationPreferences.getBoolean(PrivacyNoticePreferenceState.KEY, false)
        ))
    }
    var dontShowPrivacyAgainChecked by remember { mutableStateOf(false) }
    val loadedAccounts by remember(localData) { localData.observeApiAccounts() }.collectAsState(initial = null)
    val accounts = loadedAccounts.orEmpty()
    val memories by remember(localData) { localData.observeMemories() }
        .collectAsState(initial = emptyList<MemoryEntity>())
    val memorySuggestionGenerator = remember { MemorySuggestionGenerator() }
    val swarmPreferencesStore = remember(context) { SwarmPreferencesStore(context) }
    val swarmBlackBoxStore = remember(context) { SwarmBlackBoxStore(context) }
    val customSquadStore = remember(context) { CustomSquadStore(context) }

    val activity = remember(context) { context.findActivity() }
        ?: error("ZUNO requires an Activity context.")
    val viewModelStoreOwner = activity as? ViewModelStoreOwner
        ?: error("ZUNO requires a ViewModelStoreOwner Activity.")
    val generationOwner = remember(viewModelStoreOwner, localData, chatRepository, accountRepository, usageTracker, memorySuggestionGenerator, smartApiPool, contextCheckpointStore) {
        ViewModelProvider.create(viewModelStoreOwner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (!modelClass.isAssignableFrom(GenerationViewModel::class.java)) {
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
                return GenerationViewModel(
                    localData = localData,
                    chatRepository = chatRepository,
                    accountRepository = accountRepository,
                    usageTracker = usageTracker,
                    memorySuggestionGenerator = memorySuggestionGenerator,
                    apiPool = smartApiPool,
                    swarmBlackBoxStore = swarmBlackBoxStore,
                    contextCheckpointStore = contextCheckpointStore
                ) as T
            }
        })[GenerationViewModel::class.java]
    }

    val isSwarmRunning = generationOwner.isSwarmRunning.value
    val swarmState = generationOwner.swarmState.value
    val pendingSwarmPartial = generationOwner.pendingSwarmPartial.value
    val pendingSwarmRetry by generationOwner.pendingSwarmRetry
    var workspaceWorldName by rememberSaveable { mutableStateOf(WorkspaceWorld.CHAT.name) }
    val workspaceWorld = if (workspaceWorldName == WorkspaceWorld.AGENT.name) WorkspaceWorld.AGENT else WorkspaceWorld.CHAT
    val availableSwarmModels = remember { ModelCapabilityRegistry.chatModels.map { it.toSwarmModelDescriptor() } }
    var swarmConfig by remember { mutableStateOf(SwarmConfig()) }
    var agentAttachedDocuments by remember { mutableStateOf<List<SwarmExtractedDocument>>(emptyList<SwarmExtractedDocument>()) }
    var isExtractingAgentDocument by remember { mutableStateOf(false) }
    var agentDocumentError by remember { mutableStateOf<String?>(null) }
    var customSquads by remember { mutableStateOf<List<CustomSquad>>(builtInCustomSquads()) }
    var showCustomSquadsSheet by remember { mutableStateOf(false) }
    var editingCustomSquad by remember { mutableStateOf<CustomSquad?>(null) }
    var showCustomSquadEditor by remember { mutableStateOf(false) }
    val activeCustomSquad = remember(customSquads, swarmConfig.selectedCustomSquadId) {
        customSquads.firstOrNull { it.id == swarmConfig.selectedCustomSquadId }
            ?: customSquads.firstOrNull() ?: builtInCustomSquads().first()
    }
    var customAgentSafetySettings by remember { mutableStateOf<List<ModelSafetySetting>>(emptyList<ModelSafetySetting>()) }
    var showAgentSettingsSheet by remember { mutableStateOf(false) }
    var inspectedSwarmTrace by remember { mutableStateOf<SwarmRunTrace?>(null) }
    var conversationSwarmTraces by remember { mutableStateOf<Map<String, SwarmRunTrace>>(emptyMap()) }
    var escalateTargetMessageId by remember { mutableStateOf<String?>(null) }
    var pendingMarkdownExport by remember { mutableStateOf<PendingMarkdownExport?>(null) }
    var pendingMarkdownSaveContent by remember { mutableStateOf<String?>(null) }
    var markdownExportLoading by remember { mutableStateOf(false) }
    var swarmReadyKeysCount by remember { mutableStateOf(0) }
    val currentView = LocalView.current
    DisposableEffect(currentView, isSwarmRunning, swarmConfig.backgroundRunServiceEnabled) {
        currentView.keepScreenOn = isSwarmRunning && !swarmConfig.backgroundRunServiceEnabled
        onDispose { currentView.keepScreenOn = false }
    }

    // A fresh app launch always starts without an active conversation. Saved chats remain in the drawer.
    var selectedConversationId by generationOwner.selectedConversationId
    var persistedSelectedAccountId by remember(conversationPreferences) {
        mutableStateOf(conversationPreferences.getString("selected_account_id", null))
    }
    var selectedAccountId by remember(conversationPreferences) {
        mutableStateOf(persistedSelectedAccountId)
    }
    val accountHydration = resolveAccountHydrationUiState(
        persistedAccountId = persistedSelectedAccountId,
        loadedAccountIds = loadedAccounts?.map { it.id },
        defaultAccountId = loadedAccounts?.firstOrNull { it.isDefault }?.id,
        currentSelectedAccountId = selectedAccountId
    )
    LaunchedEffect(
        accountHydration.isHydrated,
        accountHydration.effectiveSelectedAccountId,
        accountHydration.shouldPersistSelectedAccountId
    ) {
        if (!accountHydration.isHydrated) return@LaunchedEffect
        if (selectedAccountId != accountHydration.effectiveSelectedAccountId) {
            selectedAccountId = accountHydration.effectiveSelectedAccountId
        }
        if (accountHydration.shouldPersistSelectedAccountId) {
            if (accountHydration.effectiveSelectedAccountId != null) {
                conversationPreferences.edit()
                    .putString("selected_account_id", accountHydration.effectiveSelectedAccountId)
                    .apply()
            } else {
                conversationPreferences.edit().remove("selected_account_id").apply()
            }
            persistedSelectedAccountId = accountHydration.effectiveSelectedAccountId
        }
    }
    var smartApiPoolEnabled by remember(smartApiPool) { mutableStateOf(smartApiPool.isEnabled) }
    // Keep the last explicitly selected chat model across process death and app restarts.
    var selectedModelId by remember {
        mutableStateOf(
            conversationPreferences.getString("selected_model_id", null)
                ?.takeIf { ModelCapabilityRegistry.find(it) != null }
                ?: ModelCapabilityRegistry.chatModels.first().id
        )
    }
    val restoreConversationModel: (String) -> Unit = { conversationId ->
        conversations.orEmpty()
            .firstOrNull { it.id == conversationId }
            ?.selectedModelId
            ?.takeIf { ModelCapabilityRegistry.find(it) != null }
            ?.let { selectedModelId = it }
    }
    var googleSearchEnabled by rememberSaveable { mutableStateOf(false) }
    var urlContextEnabled by rememberSaveable { mutableStateOf(false) }
    var youtubeAutoAnalyzeEnabled by rememberSaveable { mutableStateOf(true) }
    val effectiveFeatureFlags = remember(selectedModelId, googleSearchEnabled, urlContextEnabled, youtubeAutoAnalyzeEnabled) {
        ModelCapabilityRegistry.sanitizeFeatureFlags(selectedModelId, ChatFeatureFlags(
            googleSearchEnabled = googleSearchEnabled,
            urlContextEnabled = urlContextEnabled,
            youtubeUnderstandingEnabled = youtubeAutoAnalyzeEnabled
        ))
    }
    val openSafeExternalUrl: (String) -> Unit = { rawUrl ->
        GeminiGroundingMetadata.sanitizeHttpUrl(rawUrl)?.let { safeUrl ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))) }
                .onFailure { Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show() }
        }
    }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var settingsInitialTab by rememberSaveable { mutableStateOf(SettingsTab.API_QUOTA) }
    var memoryEnabled by remember(conversationPreferences) { mutableStateOf(conversationPreferences.getBoolean("memory_enabled", false)) }
    var memorySuggestionsEnabled by remember(conversationPreferences) { mutableStateOf(conversationPreferences.getBoolean("memory_suggestions_enabled", true)) }
    var compactUserMessages by remember(conversationPreferences) { mutableStateOf(conversationPreferences.getBoolean("compact_user_messages", true)) }
    var autoCompactEnabled by remember(conversationPreferences) { mutableStateOf(conversationPreferences.getBoolean("auto_compact_enabled", true)) }
    var contextWorkingCeiling by remember(conversationPreferences) { mutableStateOf(sanitizeWorkingCeiling(conversationPreferences.getInt("context_working_ceiling", DEFAULT_CONTEXT_WORKING_CEILING))) }
    var memoryStatus by generationOwner.memoryStatus
    var draft by rememberSaveable { mutableStateOf("") }
    val detectedDraftLinks = remember(draft) { detectLinksInText(draft) }
    LaunchedEffect(detectedDraftLinks.hasYouTube) {
        if (!detectedDraftLinks.hasYouTube) youtubeAutoAnalyzeEnabled = true
    }
    var composerToolsExpanded by rememberSaveable { mutableStateOf(false) }
    val isSending by generationOwner.isSending
    val isPreparingSend by generationOwner.isPreparingSend
    val branchCompactionSheet by generationOwner.branchCompactionSheet
    val isCompacting by generationOwner.isCompacting
    var isForking by remember { mutableStateOf(false) }
    val isBranchOrCompactionBusy = isForking || isCompacting || (branchCompactionSheet?.isCreatingBranch == true)
    val streamingText by generationOwner.streamingText
    var retryContext by generationOwner.retryContext
    val partialSaved by generationOwner.partialSaved
    val generationErrorText by generationOwner.errorText
    val generationErrorAction by generationOwner.errorRecoveryAction
    val generationErrorIsWarning by generationOwner.errorIsWarning
    var errorText by remember { mutableStateOf<String?>(null) }
    var modelSettingsErrorText by remember { mutableStateOf<String?>(null) }
    var editingMessageId by generationOwner.editingMessageId
    var editingOriginalImageNames by generationOwner.editingOriginalImageNames
    var editingOriginalDocumentNames by generationOwner.editingOriginalDocumentNames
    var addAccountDialogState by remember { mutableStateOf(SettingsDialogState()) }
    var updateApiKeyDialogState by remember { mutableStateOf(SettingsDialogState()) }
    var apiKeyUpdateAccountId by remember { mutableStateOf<String?>(null) }
    var accountToDelete by remember { mutableStateOf<ApiAccountEntity?>(null) }
    var deleteApiAccountError by remember { mutableStateOf<String?>(null) }
    var isDeletingApiAccount by remember { mutableStateOf(false) }
    var showDeleteConversationDialog by remember { mutableStateOf(false) }
    var backupBusy by generationOwner.backupBusy
    var backupStatus by generationOwner.backupStatus
    var showRenameConversationDialog by remember { mutableStateOf(false) }
    var conversationActionId by remember { mutableStateOf<String?>(null) }
    var exportConversationId by rememberSaveable { mutableStateOf<String?>(null) }
    var conversationSearchQuery by rememberSaveable { mutableStateOf("") }
    var globalMessageSearchHits by remember { mutableStateOf<List<MessageSearchHit>>(emptyList<MessageSearchHit>()) }
    var isSearchingGlobalMessages by remember { mutableStateOf(false) }
    var inChatSearchOpen by rememberSaveable { mutableStateOf(false) }
    var inChatSearchQuery by rememberSaveable { mutableStateOf("") }
    var activeSearchMatchIndex by remember { mutableStateOf(0) }
    var savedDraftWasEditing by rememberSaveable { mutableStateOf(false) }
    var hasReconciledProcessDeath by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val reconciliation = resolveProcessDeathReconciliation(
            selectedConversationId = selectedConversationId,
            editingMessageId = editingMessageId,
            savedDraftWasEditing = savedDraftWasEditing,
            inChatSearchOpen = inChatSearchOpen,
            inChatSearchQuery = inChatSearchQuery
        )
        if (reconciliation.shouldClearDraft) draft = ""
        if (reconciliation.shouldResetInChatSearch) {
            inChatSearchOpen = false
            inChatSearchQuery = ""
            activeSearchMatchIndex = 0
        }
        savedDraftWasEditing = editingMessageId != null
        hasReconciledProcessDeath = true
    }
    LaunchedEffect(hasReconciledProcessDeath, editingMessageId) {
        if (hasReconciledProcessDeath) savedDraftWasEditing = editingMessageId != null
    }
    var pendingJumpMessageId by remember { mutableStateOf<String?>(null) }
    var activeContextRecord by remember(selectedConversationId) { mutableStateOf<ConversationContextRecord?>(null) }
    var showContextCheckpointSheet by remember(selectedConversationId) { mutableStateOf(false) }
    var chatPoolPulseText by remember { mutableStateOf<String?>(null) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(conversationSearchQuery) {
        if (conversationSearchQuery.isBlank()) {
            globalMessageSearchHits = emptyList<MessageSearchHit>()
            isSearchingGlobalMessages = false
            return@LaunchedEffect
        }
        isSearchingGlobalMessages = true
        try {
            delay(180)
            val hits = withContext(Dispatchers.IO) {
                localData.searchMessages(conversationSearchQuery, limit = 50)
            }
            globalMessageSearchHits = hits
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            globalMessageSearchHits = emptyList<MessageSearchHit>()
        } finally {
            isSearchingGlobalMessages = false
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var renameConversationDraft by rememberSaveable { mutableStateOf("") }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var conversationMenuExpanded by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var isHomeModelMenuExpanded by remember { mutableStateOf(false) }
    var isHomePresetMenuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(showSettings, drawerState.isOpen, workspaceWorld) {
        if (showSettings || drawerState.isOpen || workspaceWorld != WorkspaceWorld.AGENT) {
            isHomeModelMenuExpanded = false
            isHomePresetMenuExpanded = false
            modelMenuExpanded = false
        }
    }
    var selectedAudioFile by remember { mutableStateOf<AudioFileSelection?>(null) }
    var selectedImages by generationOwner.selectedImages
    var selectedDocuments by generationOwner.selectedDocuments
    var showImagePrivacyDialog by remember { mutableStateOf(false) }
    var showAudioPrivacyDialog by remember { mutableStateOf(false) }
    var isTranscribing by remember { mutableStateOf(false) }
    var transcriptionResult by remember { mutableStateOf<String?>(null) }
    var transcriptionFileName by remember { mutableStateOf<String?>(null) }
    var transcriptionError by remember { mutableStateOf<String?>(null) }
    var audioInstruction by rememberSaveable { mutableStateOf(DEFAULT_AUDIO_INSTRUCTION) }
    var showAudioAnalysisPrivacyDialog by remember { mutableStateOf(false) }
    var isAnalyzingAudio by remember { mutableStateOf(false) }
    var audioTaskJob by remember { mutableStateOf<Job?>(null) }
    val audioTaskGuard = remember { MonotonicOperationGuard() }
    var audioAnalysisResult by remember { mutableStateOf<String?>(null) }
    var audioAnalysisError by remember { mutableStateOf<String?>(null) }
    var showTtsPrivacyDialog by remember { mutableStateOf(false) }
    var pendingTtsMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var ttsLoadingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsPlayingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsError by remember { mutableStateOf<String?>(null) }
    var ttsJob by remember { mutableStateOf<Job?>(null) }
    val ttsGuard = remember { MonotonicOperationGuard() }
    var showLivePrivacyDialog by remember { mutableStateOf(false) }
    var shouldStartLiveSession by remember { mutableStateOf(false) }
    var isLiveConnecting by remember { mutableStateOf(false) }
    var isLiveTranscribing by remember { mutableStateOf(false) }
    var liveTranscript by remember { mutableStateOf("") }
    var liveInterim by remember { mutableStateOf("") }
    var liveLanguageCode by remember { mutableStateOf<String?>(null) }
    var liveTranscriptionError by remember { mutableStateOf<String?>(null) }
    var liveTranscriptionDiagnostic by remember { mutableStateOf<String?>(null) }
    var liveSession by remember { mutableStateOf<com.ahmedbadr.myai.gemini.LiveTranscriptionSession?>(null) }
    var liveTranscriptionJob by remember { mutableStateOf<Job?>(null) }
    var showLiveVoicePrivacyDialog by remember { mutableStateOf(false) }
    var shouldStartLiveVoiceSession by remember { mutableStateOf(false) }
    var isLiveVoiceConnecting by remember { mutableStateOf(false) }
    var liveVoiceStatus by remember { mutableStateOf(VoiceStatus.STOPPED) }
    var liveVoiceInputText by remember { mutableStateOf("") }
    var liveVoiceInputInterim by remember { mutableStateOf("") }
    var liveVoiceAssistantText by remember { mutableStateOf("") }
    var liveVoiceAssistantPending by remember { mutableStateOf("") }
    var liveVoiceError by remember { mutableStateOf<String?>(null) }
    var liveVoiceMuted by remember { mutableStateOf(false) }
    var liveVoiceSession by remember { mutableStateOf<LiveVoiceSession?>(null) }
    var liveVoiceJob by remember { mutableStateOf<Job?>(null) }

    fun isBackupAllowed(): Boolean = canStartBackupOperation(
        backupBusy = backupBusy,
        isSending = isSending,
        isPreparingSend = isPreparingSend,
        isForking = isForking,
        isTranscribing = isTranscribing,
        isAnalyzingAudio = isAnalyzingAudio,
        isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
        isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting
    ) && ttsLoadingMessageId == null && ttsPlayingMessageId == null && !isBranchOrCompactionBusy && !isSwarmRunning
    val canRunBackup = isBackupAllowed()

    var showSharedPresets by generationOwner.showSharedPresets
    LaunchedEffect(draft, selectedImages, selectedDocuments) {
        if (draft.isBlank() && selectedImages.isEmpty() && selectedDocuments.isEmpty()) {
            showSharedPresets = false
        }
    }
    LaunchedEffect(incomingShare?.id) {
        val payload = incomingShare ?: return@LaunchedEffect
        var wasCancelled = false
        val importedImages = mutableListOf<StoredGeminiImage>()
        val importedDocuments = mutableListOf<StoredGeminiDocument>()
        var stagedAudio: AudioFileSelection? = null
        try {
            showSettings = false
            val blockReason = incomingShareBlockReason(
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isTranscribing = isTranscribing,
                isAnalyzingAudio = isAnalyzingAudio,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
                isEditingMessage = editingMessageId != null
            )
            if (blockReason != null) {
                Toast.makeText(
                    context,
                    incomingShareBlockMessage(blockReason),
                    Toast.LENGTH_SHORT
                ).show()
                return@LaunchedEffect
            }

            val warnings = mutableListOf<String>()
            var stagedForChat = payload.text.isNotBlank()
            val imageItems = payload.items.filter {
                classifySharedMimeType(it.mimeType) == ShareMediaKind.IMAGE
            }
            val documentItems = payload.items.filter {
                classifySharedMimeType(it.mimeType) == ShareMediaKind.DOCUMENT
            }
            val audioItems = payload.items.filter {
                classifySharedMimeType(it.mimeType) == ShareMediaKind.AUDIO
            }
            val unsupportedItems = payload.items.filter {
                classifySharedMimeType(it.mimeType) == ShareMediaKind.UNSUPPORTED
            }
            if (unsupportedItems.isNotEmpty()) {
                warnings += "Some shared files are not supported by ZUNO."
            }

            if (imageItems.isNotEmpty()) {
                if (!ModelCapabilityRegistry.require(selectedModelId).supportsImages) {
                    warnings += "The selected model does not support image attachments."
                } else {
                    val remainingSlots =
                        GeminiGenerateContentClient.MAX_IMAGES_PER_REQUEST - selectedImages.size
                    if (imageItems.size > remainingSlots.coerceAtLeast(0)) {
                        warnings += "You can attach up to four images in one message."
                    }
                    imageItems.take(remainingSlots.coerceAtLeast(0)).forEach { item ->
                        try {
                            importedImages += imageStore.saveFromUri(context, item.uri)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            warnings += error.message ?: "Unable to add the shared images."
                        }
                    }
                    if ((selectedImages + importedImages).sumOf { it.sizeBytes } >
                        GeminiGenerateContentClient.MAX_TOTAL_IMAGE_BYTES
                    ) {
                        imageStore.delete(importedImages)
                        importedImages.clear()
                        warnings += "The combined images must not exceed 12 MB."
                    }
                }
            }

            if (documentItems.isNotEmpty()) {
                for (item in documentItems) {
                    if (selectedDocuments.size + importedDocuments.size >=
                        GeminiDocumentAttachmentStore.MAX_DOCUMENTS_PER_REQUEST
                    ) {
                        warnings += "You can attach up to 2 documents per message."
                        break
                    }
                    try {
                        val saved = documentStore.saveFromUri(
                            context,
                            item.uri,
                            ModelCapabilityRegistry.require(selectedModelId)
                        )
                        val candidateDocuments = selectedDocuments + importedDocuments + saved
                        val combinedBinaryBytes = candidateDocuments
                            .filter { it.category != DocumentAttachmentCategory.TEXT }
                            .sumOf { it.sizeBytes }
                        if (combinedBinaryBytes >
                            GeminiDocumentAttachmentStore.MAX_TOTAL_DOCUMENT_BYTES
                        ) {
                            documentStore.delete(listOf(saved))
                            warnings += "Combined PDF and Office documents must not exceed 20 MB."
                        } else {
                            importedDocuments += saved
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        warnings += error.message ?: "Unable to add a shared document."
                    }
                }
            }

            if (audioItems.isNotEmpty()) {
                val metadata = withContext(Dispatchers.IO) {
                    readAudioMetadata(context, audioItems.first().uri)
                }
                when {
                    metadata == null -> warnings +=
                        "Unable to read this audio file's name, type, or size. Choose another file."
                    metadata.size <= 0L ||
                        metadata.size > GeminiTranscriptionClient.MAX_FILE_BYTES ->
                        warnings += "Audio file must be larger than 0 bytes and no larger than 2 GB."
                    !metadata.mimeType.startsWith("audio/") ->
                        warnings += "This file is not recognized as audio. Choose an audio file."
                    else -> stagedAudio = metadata
                }
                if (audioItems.size > 1) {
                    warnings += "Only the first shared audio file was staged."
                }
            }

            if (payload.text.isNotBlank()) {
                draft = if (draft.isBlank()) payload.text else "$draft\n\n${payload.text}"
            }
            if (importedImages.isNotEmpty()) selectedImages = selectedImages + importedImages
            if (importedDocuments.isNotEmpty()) selectedDocuments = selectedDocuments + importedDocuments
            if (stagedAudio != null) {
                selectedAudioFile = stagedAudio
                transcriptionError = null
                transcriptionResult = null
            }
            if (payload.text.isNotBlank() || importedImages.isNotEmpty() || importedDocuments.isNotEmpty()) {
                stagedForChat = true
            }
            if (stagedForChat) showSharedPresets = true
            if (warnings.isNotEmpty()) {
                errorText = warnings.first()
                Toast.makeText(context, warnings.first(), Toast.LENGTH_SHORT).show()
            } else if (stagedForChat || stagedAudio != null) {
                errorText = null
            }
        } catch (cancelled: CancellationException) {
            wasCancelled = true
            withContext(NonCancellable) {
                runCatching {
                    if (importedImages.isNotEmpty()) imageStore.delete(importedImages)
                }
                runCatching {
                    if (importedDocuments.isNotEmpty()) documentStore.delete(importedDocuments)
                }
            }
            throw cancelled
        } catch (error: Exception) {
            errorText = error.message ?: "Unable to import shared content."
        } finally {
            if (shouldConsumeIncomingShare(wasCancelled)) onConsumeIncomingShare(payload.id)
        }
    }
    var liveVoiceConversationId by remember { mutableStateOf<String?>(null) }
    var liveVoiceAttachChatContext by remember(conversationPreferences) {
        mutableStateOf(conversationPreferences.getBoolean("live_voice_attach_chat_context", true))
    }
    var ttsVoice by remember(conversationPreferences) {
        mutableStateOf(GeminiTtsClient.resolveVoice(conversationPreferences.getString("tts_voice", null)))
    }
    val ttsPreviewCache = remember { mutableMapOf<String, ByteArray>() }
    val ttsPreviewGuard = remember { MonotonicOperationGuard() }
    var ttsPreviewJob by remember { mutableStateOf<Job?>(null) }
    var isTtsPreviewLoading by remember { mutableStateOf(false) }
    var isTtsPreviewPlaying by remember { mutableStateOf(false) }
    var ttsPreviewError by remember { mutableStateOf<String?>(null) }
    var liveVoiceAttachedContextCount by remember { mutableStateOf(0) }
    LaunchedEffect(localData) {
        runCatching { localData.unarchiveAllConversations() }
            .onFailure { errorText = it.message ?: "Unable to restore conversations." }
    }
    fun stopSettingsTtsPreview() {
        ttsPreviewGuard.invalidate()
        ttsPreviewJob?.cancel()
        ttsPreviewJob = null
        if (isTtsPreviewPlaying || isTtsPreviewLoading) ttsPlayer.stop()
        isTtsPreviewLoading = false
        isTtsPreviewPlaying = false
    }

    fun stopTtsPlayback() {
        stopSettingsTtsPreview()
        ttsGuard.invalidate()
        ttsJob?.cancel()
        ttsJob = null
        ttsPlayer.stop()
        ttsLoadingMessageId = null
        ttsPlayingMessageId = null
    }

    LaunchedEffect(selectedConversationId) {
        stopTtsPlayback()
        escalateTargetMessageId = null
    }
    DisposableEffect(ttsPlayer) { onDispose { ttsPlayer.release() } }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val metadata = readAudioMetadata(context, uri)
            if (metadata == null) {
                transcriptionError = "Unable to read this audio file's name, type, or size. Choose another file."
            } else if (metadata.size <= 0L || metadata.size > GeminiTranscriptionClient.MAX_FILE_BYTES) {
                transcriptionError = "Audio file must be larger than 0 bytes and no larger than 2 GB."
            } else if (!metadata.mimeType.startsWith("audio/")) {
                transcriptionError = "This file is not recognized as audio. Choose an audio file."
            } else {
                selectedAudioFile = metadata
                audioInstruction = DEFAULT_AUDIO_INSTRUCTION
                transcriptionError = null
                transcriptionResult = null
            }
        }
    }
    val scope = rememberCoroutineScope()
    val updateSwarmConfig: (SwarmConfig) -> Unit = { updated ->
        swarmConfig = updated
        scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            updateSwarmConfig(swarmConfig.copy(backgroundRunServiceEnabled = true))
            generationOwner.errorText.value = null
            generationOwner.errorRecoveryAction.value = ErrorRecoveryAction.NONE
            generationOwner.errorIsWarning.value = false
        } else {
            updateSwarmConfig(swarmConfig.copy(backgroundRunServiceEnabled = false))
            generationOwner.errorText.value =
                "Notification permission is required to show live progress and the Stop button for Background Swarm Runs."
            generationOwner.errorRecoveryAction.value = ErrorRecoveryAction.NONE
            generationOwner.errorIsWarning.value = true
        }
    }
    val agentDocumentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isExtractingAgentDocument = true
            agentDocumentError = null
            try {
                val (currentDocs, firstError) = withContext(Dispatchers.IO) {
                    val docs = agentAttachedDocuments.toMutableList()
                    var currentTotalBytes = docs.sumOf { it.sizeBytes }
                    var currentTotalChars = docs.sumOf { it.totalChars }
                    var error: String? = null
                    for (uri in uris) {
                        if (docs.size >= MAX_AGENT_DOCUMENTS) {
                            error = error ?: "Up to $MAX_AGENT_DOCUMENTS documents can be attached for Agent Map-Reduce."
                            break
                        }
                        val result = runCatching { AgentDocumentIntake.extractFromUri(context, uri) }
                        val extracted = result.getOrElse { err ->
                            error = error ?: (err.message ?: "Unable to read one of the selected documents.")
                            continue
                        }
                        if (currentTotalBytes + extracted.sizeBytes > MAX_AGENT_TOTAL_BYTES) {
                            error = error ?: "The selected documents exceed the total Agent attachment size limit."
                            continue
                        }
                        if (currentTotalChars + extracted.totalChars > MAX_TOTAL_EXTRACTED_CHARS) {
                            error = error ?: "The selected documents exceed the total extracted-text limit."
                            continue
                        }
                        docs += extracted
                        currentTotalBytes += extracted.sizeBytes
                        currentTotalChars += extracted.totalChars
                    }
                    docs to error
                }
                agentAttachedDocuments = currentDocs
                agentDocumentError = firstError
            } finally {
                isExtractingAgentDocument = false
            }
        }
    }
    fun toggleSettingsTtsPreview() {
        if (isTtsPreviewPlaying || isTtsPreviewLoading) {
            stopSettingsTtsPreview()
            return
        }
        val accountId = selectedAccountId ?: return
        stopTtsPlayback()
        ttsPreviewError = null
        val resolvedVoice = GeminiTtsClient.resolveVoice(ttsVoice)
        val opId = ttsPreviewGuard.begin()
        suspend fun playPreview(wav: ByteArray) {
            ttsPlayer.play(
                wavBytes = wav.copyOf(),
                onStarted = {
                    if (ttsPreviewGuard.isCurrent(opId)) {
                        isTtsPreviewLoading = false
                        isTtsPreviewPlaying = true
                    }
                },
                onCompleted = {
                    if (ttsPreviewGuard.isCurrent(opId)) {
                        isTtsPreviewLoading = false
                        isTtsPreviewPlaying = false
                    }
                },
                onError = { error ->
                    if (ttsPreviewGuard.isCurrent(opId)) {
                        isTtsPreviewLoading = false
                        isTtsPreviewPlaying = false
                        ttsPreviewError = error.message?.takeIf { it.isNotBlank() } ?: "Audio playback failed."
                    }
                }
            )
        }
        val cachedAudio = ttsPreviewCache[resolvedVoice]
        if (cachedAudio != null) {
            ttsPreviewJob = scope.launch {
                try {
                    playPreview(cachedAudio)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (ttsPreviewGuard.isCurrent(opId)) {
                        isTtsPreviewLoading = false
                        isTtsPreviewPlaying = false
                        ttsPreviewError = e.message?.takeIf { it.isNotBlank() } ?: "Audio playback failed."
                    }
                }
            }
            return
        }
        isTtsPreviewLoading = true
        ttsPreviewJob = scope.launch {
            try {
                val (audio, _) = runPooledApiRequestWithUsage(
                    pool = smartApiPool,
                    accounts = accounts,
                    preferredAccountId = accountId,
                    modelId = GeminiTtsClient.MODEL_ID,
                    accountRepository = accountRepository,
                    usageTracker = usageTracker
                ) { requestKey, onRequest, onTokenUsage ->
                    ttsClient.synthesize(
                        apiKey = requestKey,
                        text = "Hello, I am ZUNO. This is a preview of my voice.",
                        voice = resolvedVoice,
                        onRequestAccepted = onRequest,
                        onTokenUsage = onTokenUsage
                    )
                }
                if (!ttsPreviewGuard.isCurrent(opId)) return@launch
                ttsPreviewCache[resolvedVoice] = audio.copyOf()
                playPreview(audio)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (ttsPreviewGuard.isCurrent(opId)) {
                    isTtsPreviewLoading = false
                    isTtsPreviewPlaying = false
                    ttsPreviewError = error.message?.takeIf { it.isNotBlank() } ?: "Unable to preview voice."
                }
            }
        }
    }

    val markdownExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri == null) {
            pendingMarkdownSaveContent = null
        } else {
            val content = pendingMarkdownSaveContent
            pendingMarkdownSaveContent = null
            if (content != null) scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException("Unable to create the selected Markdown file.")
                        output.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                    }
                }.onSuccess {
                    Toast.makeText(context, "Markdown exported successfully.", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Toast.makeText(context, error.message ?: "Unable to export Markdown file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ChatBackupArchive.MIME_TYPE)
    ) { uri ->
        if (uri != null) generationOwner.launch {
            if (!isBackupAllowed()) return@launch
            val appContext = context.applicationContext
            backupBusy = true
            backupStatus = null
            val imageBytes = linkedMapOf<String, ByteArray>()
            val documentBytes = linkedMapOf<String, ByteArray>()
            var archive: ByteArray? = null
            try {
                val snapshot = withContext(Dispatchers.IO) { localData.snapshotConversations() }
                snapshot.flatMap { it.messages }.forEach { message ->
                    if (!message.attachmentsJson.isNullOrBlank()) {
                        imageStore.decodeMetadata(message.attachmentsJson).forEach { image ->
                            if (!imageBytes.containsKey(image.fileName)) {
                                val total = imageBytes.values.sumOf { it.size.toLong() } +
                                    documentBytes.values.sumOf { it.size.toLong() } + image.sizeBytes
                                require(total <= ChatBackupArchive.MAX_TOTAL_ATTACHMENT_BYTES) {
                                    "Attachments exceed the 56 MB backup limit."
                                }
                                imageBytes[image.fileName] = withContext(Dispatchers.IO) { imageStore.read(image) }
                            }
                        }
                        GeminiDocumentAttachmentStore.decodeDocumentMetadata(message.attachmentsJson).forEach { doc ->
                            if (!documentBytes.containsKey(doc.fileName)) {
                                val total = imageBytes.values.sumOf { it.size.toLong() } +
                                    documentBytes.values.sumOf { it.size.toLong() } + doc.sizeBytes
                                require(total <= ChatBackupArchive.MAX_TOTAL_ATTACHMENT_BYTES) {
                                    "Attachments exceed the 56 MB backup limit."
                                }
                                documentBytes[doc.fileName] = withContext(Dispatchers.IO) { documentStore.readBytes(doc) }
                            }
                        }
                    }
                }
                archive = withContext(Dispatchers.IO) {
                    ChatBackupArchive.encode(ChatBackup(snapshot, imageBytes, documentBytes))
                }
                withContext(Dispatchers.IO) {
                    val output = appContext.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Unable to create the selected backup file.")
                    output.use { it.write(archive!!) }
                }
                backupStatus = "Backup exported successfully."
            } catch (error: Exception) {
                backupStatus = error.message ?: "Unable to export chats."
            } finally {
                archive?.fill(0)
                imageBytes.values.forEach { it.fill(0) }
                documentBytes.values.forEach { it.fill(0) }
                backupBusy = false
            }
        }
    }
    val exportConversationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ChatBackupArchive.MIME_TYPE)
    ) { uri ->
        val targetId = exportConversationId
        if (uri != null && targetId != null) generationOwner.launch {
            if (!isBackupAllowed()) return@launch
            val appContext = context.applicationContext
            backupBusy = true
            backupStatus = null
            val imageBytes = linkedMapOf<String, ByteArray>()
            val documentBytes = linkedMapOf<String, ByteArray>()
            var archive: ByteArray? = null
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    localData.snapshotConversations().filter { it.conversation.id == targetId }
                }
                require(snapshot.isNotEmpty()) { "Conversation no longer exists." }
                snapshot.flatMap { it.messages }.forEach { message ->
                    if (!message.attachmentsJson.isNullOrBlank()) {
                        imageStore.decodeMetadata(message.attachmentsJson).forEach { image ->
                            if (!imageBytes.containsKey(image.fileName)) {
                                val total = imageBytes.values.sumOf { it.size.toLong() } +
                                    documentBytes.values.sumOf { it.size.toLong() } + image.sizeBytes
                                require(total <= ChatBackupArchive.MAX_TOTAL_ATTACHMENT_BYTES) {
                                    "Attachments exceed the 56 MB backup limit."
                                }
                                imageBytes[image.fileName] = withContext(Dispatchers.IO) { imageStore.read(image) }
                            }
                        }
                        GeminiDocumentAttachmentStore.decodeDocumentMetadata(message.attachmentsJson).forEach { doc ->
                            if (!documentBytes.containsKey(doc.fileName)) {
                                val total = imageBytes.values.sumOf { it.size.toLong() } +
                                    documentBytes.values.sumOf { it.size.toLong() } + doc.sizeBytes
                                require(total <= ChatBackupArchive.MAX_TOTAL_ATTACHMENT_BYTES) {
                                    "Attachments exceed the 56 MB backup limit."
                                }
                                documentBytes[doc.fileName] = withContext(Dispatchers.IO) { documentStore.readBytes(doc) }
                            }
                        }
                    }
                }
                archive = withContext(Dispatchers.IO) {
                    ChatBackupArchive.encode(ChatBackup(snapshot, imageBytes, documentBytes))
                }
                withContext(Dispatchers.IO) {
                    val output = appContext.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Unable to create the selected backup file.")
                    output.use { it.write(archive!!) }
                }
                backupStatus = "Conversation exported successfully."
            } catch (error: Exception) {
                backupStatus = error.message ?: "Unable to export this conversation."
            } finally {
                archive?.fill(0)
                imageBytes.values.forEach { it.fill(0) }
                documentBytes.values.forEach { it.fill(0) }
                backupBusy = false
                exportConversationId = null
            }
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) generationOwner.launch {
            if (!isBackupAllowed()) return@launch
            val appContext = context.applicationContext
            backupBusy = true
            backupStatus = null
            val restoredImages = mutableListOf<StoredGeminiImage>()
            val restoredDocuments = mutableListOf<StoredGeminiDocument>()
            try {
                val raw = withContext(Dispatchers.IO) {
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to open the selected backup.")
                    input.use { stream ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= ChatBackupArchive.MAX_ARCHIVE_BYTES) {
                                "Backup file exceeds the 64 MB limit."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                }
                val backup = withContext(Dispatchers.IO) { ChatBackupArchive.decode(raw) }
                raw.fill(0)
                val metadataByName = backup.conversations.flatMap { it.messages }
                    .flatMap { message ->
                        if (message.attachmentsJson.isNullOrBlank()) emptyList<StoredGeminiImage>()
                        else imageStore.decodeMetadata(message.attachmentsJson)
                    }.associateBy { it.fileName }
                val documentMetadataByName = backup.conversations.flatMap { it.messages }
                    .flatMap { message ->
                        if (message.attachmentsJson.isNullOrBlank()) emptyList<StoredGeminiDocument>()
                        else GeminiDocumentAttachmentStore.decodeDocumentMetadata(message.attachmentsJson)
                    }.associateBy { it.fileName }
                try {
                    backup.images.forEach { (fileName, bytes) ->
                        val metadata = metadataByName[fileName]
                            ?: throw IllegalArgumentException("Backup image metadata is missing.")
                        restoredImages += withContext(Dispatchers.IO) {
                            imageStore.restoreBackupImage(fileName, metadata.mimeType, metadata.displayName, bytes)
                        }
                    }
                    backup.documents.forEach { (fileName, bytes) ->
                        val metadata = documentMetadataByName[fileName]
                            ?: throw IllegalArgumentException("Backup document metadata is missing.")
                        restoredDocuments += withContext(Dispatchers.IO) {
                            documentStore.restoreBackupDocument(
                                fileName, metadata.mimeType, metadata.displayName, metadata.category, bytes
                            )
                        }
                    }
                    withContext(Dispatchers.IO) { localData.importConversations(backup) }
                    val target = resolvePostBackupImportTarget(
                        importedConversationIds = backup.conversations.map { it.conversation.id },
                        importedModelIdByConversationId = backup.conversations.associate {
                            it.conversation.id to it.conversation.selectedModelId
                        },
                        currentSelectedConversationId = selectedConversationId,
                        isValidModelId = { ModelCapabilityRegistry.find(it) != null }
                    )
                    generationOwner.recordCompletedBackupImport(target)
                    backupStatus = "Imported ${backup.conversations.size} conversations successfully."
                } catch (cancelled: CancellationException) {
                    runCatching {
                        cleanupAfterBackupImportFailure {
                            runCatching { imageStore.delete(restoredImages) }
                            runCatching { documentStore.delete(restoredDocuments) }
                        }
                    }
                    throw cancelled
                } catch (error: Exception) {
                    runCatching {
                        cleanupAfterBackupImportFailure {
                            runCatching { imageStore.delete(restoredImages) }
                            runCatching { documentStore.delete(restoredDocuments) }
                        }
                    }
                    throw error
                } finally {
                    backup.images.values.forEach { it.fill(0) }
                    backup.documents.values.forEach { it.fill(0) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                backupStatus = error.message ?: "Unable to import this backup."
            } finally {
                backupBusy = false
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                try {
                    require(selectedImages.size + uris.size <= GeminiGenerateContentClient.MAX_IMAGES_PER_REQUEST) {
                        "Choose up to four images in one message."
                    }
                    val imported = mutableListOf<StoredGeminiImage>()
                    try {
                        uris.forEach { imported += imageStore.saveFromUri(context, it) }
                        require((selectedImages + imported).sumOf { it.sizeBytes } <= GeminiGenerateContentClient.MAX_TOTAL_IMAGE_BYTES) {
                            "The combined images must not exceed 12 MB."
                        }
                        selectedImages = selectedImages + imported
                        errorText = null
                    } catch (error: Exception) {
                        imageStore.delete(imported)
                        throw error
                    }
                } catch (error: Exception) {
                    errorText = error.message ?: "Unable to add the selected images."
                }
            }
        }
    }
    val documentPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    if (selectedDocuments.size >= GeminiDocumentAttachmentStore.MAX_DOCUMENTS_PER_REQUEST) {
                        errorText = "You can attach up to 2 documents per message."
                        return@launch
                    }
                    val saved = documentStore.saveFromUri(context, uri, ModelCapabilityRegistry.require(selectedModelId))
                    val combinedBinaryBytes = (selectedDocuments + saved)
                        .filter { it.category != DocumentAttachmentCategory.TEXT }
                        .sumOf { it.sizeBytes }
                    if (combinedBinaryBytes > GeminiDocumentAttachmentStore.MAX_TOTAL_DOCUMENT_BYTES) {
                        documentStore.delete(listOf(saved))
                        errorText = "Combined PDF and Office documents must not exceed 20 MB."
                        return@launch
                    }
                    selectedDocuments = selectedDocuments + saved
                    errorText = null
                } catch (error: Exception) {
                    errorText = error.message ?: "Unable to add the selected document."
                }
            }
        }
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            shouldStartLiveSession = true
        } else {
            liveTranscriptionError = "Microphone permission was denied. Allow microphone access to use Live transcription."
        }
    }
    val liveVoicePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            shouldStartLiveVoiceSession = true
        } else {
            liveVoiceError = "Microphone permission was denied. Allow microphone access to use Live voice."
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isAppStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val liveTranscriptionAttemptSeq = remember { AtomicInteger(0) }
    val liveVoiceAttemptSeq = remember { AtomicInteger(0) }
    fun stopLiveTranscription() {
        liveTranscriptionAttemptSeq.incrementAndGet()
        liveTranscriptionJob?.cancel()
        liveTranscriptionJob = null
        liveSession?.stop()
        liveSession = null
        isLiveConnecting = false
        isLiveTranscribing = false
        liveInterim = ""
    }
    LaunchedEffect(shouldStartLiveSession) {
        if (shouldStartLiveSession) {
            stopTtsPlayback()
            stopLiveTranscription()
            shouldStartLiveSession = false
            val accountId = selectedAccountId
            if (accountId == null) {
                liveTranscriptionError = "Select an API account in Settings before starting Live transcription."
                return@LaunchedEffect
            }
            liveTranscriptionJob = lifecycleOwner.lifecycleScope.launch {
                if (!shouldContinueLiveHandshake(
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true
                    )
                ) {
                    isLiveConnecting = false
                    return@launch
                }
                isLiveConnecting = true
                isLiveTranscribing = false
                liveTranscript = ""
                liveInterim = ""
                liveLanguageCode = null
                liveTranscriptionError = null
                liveTranscriptionDiagnostic = null
                var session: com.ahmedbadr.myai.gemini.LiveTranscriptionSession? = null
                var lastError: Exception? = null
                var startedSession = false
                try {
                    val candidates = smartApiPool.candidates(accounts, GeminiLiveTranscriptionClient.MODEL_ID, accountId)
                    if (candidates.isEmpty()) throw IllegalStateException("No API account is currently available for Live transcription.")
                    for ((index, sessionAccount) in candidates.withIndex()) {
                        if (!shouldContinueLiveHandshake(
                                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true
                            )
                        ) {
                            isLiveConnecting = false
                            return@launch
                        }
                        val requestKey = try {
                            accountRepository.readApiKey(sessionAccount.id)
                        } catch (error: Exception) {
                            if (!isRecoverableApiKeyReadFailure(error)) throw error
                            smartApiPool.recordCredentialError(sessionAccount.id)
                            lastError = error
                            continue
                        }
                        val attemptId = liveTranscriptionAttemptSeq.incrementAndGet()
                        var attemptReady = false
                        val handshakeShouldRetryNext = CompletableDeferred<Boolean>()
                        smartApiPool.recordAttempt(sessionAccount.id, GeminiLiveTranscriptionClient.MODEL_ID)
                        try {
                            session = liveTranscriptionClient.start(requestKey,
                                object : GeminiLiveTranscriptionClient.Callbacks {
                                    override fun onConnecting() {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        isLiveConnecting = true
                                    }
                                    override fun onDiagnostic(message: String) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        liveTranscriptionDiagnostic = message
                                    }
                                    override fun onReady() {
                                        if (!shouldContinueLiveHandshake(
                                                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                                                liveTranscriptionAttemptSeq.get() == attemptId
                                            )
                                        ) {
                                            session?.stop()
                                            return
                                        }
                                        attemptReady = true
                                        isLiveConnecting = false
                                        isLiveTranscribing = true
                                        usageTracker.recordRequest(sessionAccount.id, GeminiLiveTranscriptionClient.MODEL_ID)
                                        smartApiPool.recordSuccess(sessionAccount.id, GeminiLiveTranscriptionClient.MODEL_ID)
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                    override fun onInterim(text: String) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        liveInterim = text
                                    }
                                    override fun onFinal(text: String, languageCode: String?) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        if (text.isNotBlank()) liveTranscript = appendLiveTranscript(liveTranscript, text)
                                        if (!languageCode.isNullOrBlank()) liveLanguageCode = languageCode
                                        liveInterim = ""
                                    }
                                    override fun onStopped() {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        if (isLiveConnecting && liveTranscriptionError == null) {
                                            liveTranscriptionError = "Live session ended before microphone capture started. No server or network error was received; please retry while the app stays in the foreground."
                                        }
                                        isLiveConnecting = false
                                        isLiveTranscribing = false
                                        liveSession = null
                                        liveInterim = ""
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                    override fun onError(message: String) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        onError(message, null, null, false, false)
                                    }
                                    override fun onError(message: String, httpStatus: Int?) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        onError(message, httpStatus, null, false, false)
                                    }
                                    override fun onError(
                                        message: String,
                                        httpStatus: Int?,
                                        retryAfterSeconds: Long?,
                                        isInvalidApiKey: Boolean,
                                        isDailyQuotaExceeded: Boolean
                                    ) {
                                        if (liveTranscriptionAttemptSeq.get() != attemptId) return
                                        if (httpStatus != null) {
                                            smartApiPool.recordFailure(
                                                sessionAccount.id, GeminiLiveTranscriptionClient.MODEL_ID,
                                                httpStatus, retryAfterSeconds,
                                                isInvalidApiKey = isInvalidApiKey,
                                                isDailyQuotaExceeded = isDailyQuotaExceeded
                                            )
                                        }
                                        if (shouldFailoverLiveHandshake(
                                                reachedReady = attemptReady,
                                                userStopped = false,
                                                httpStatus = httpStatus,
                                                isInvalidApiKey = isInvalidApiKey,
                                                hasNextCandidate = index < candidates.lastIndex &&
                                                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                                            )
                                        ) {
                                            liveTranscriptionAttemptSeq.compareAndSet(attemptId, attemptId + 1)
                                            handshakeShouldRetryNext.complete(true)
                                            return
                                        }
                                        liveTranscriptionError = message
                                        isLiveConnecting = false
                                        isLiveTranscribing = false
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                }
                            )
                            startedSession = true
                            liveSession = session
                        } finally {
                            requestKey.fill(0)
                        }
                        val retryNext = try {
                            handshakeShouldRetryNext.await()
                        } catch (cancelled: CancellationException) {
                            session?.stop()
                            throw cancelled
                        }
                        if (!retryNext) break
                        session?.stop()
                        session = null
                        liveSession = null
                    }
                    if (!startedSession) throw (lastError ?: IllegalStateException("No API account is available for Live transcription."))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    liveTranscriptionError = error.message ?: "Unable to start Live transcription."
                    isLiveConnecting = false
                    isLiveTranscribing = false
                }
            }
        }
    }

    fun stopLiveVoice() {
        liveVoiceAttemptSeq.incrementAndGet()
        liveVoiceJob?.cancel()
        liveVoiceJob = null
        liveVoiceSession?.stop()
        liveVoiceSession = null
        isLiveVoiceConnecting = false
        liveVoiceStatus = VoiceStatus.STOPPED
        liveVoiceConversationId = null
        liveVoiceMuted = false
        liveVoiceInputInterim = ""
        liveVoiceAssistantPending = ""
        liveVoiceAssistantText = ""
        liveVoiceAttachedContextCount = 0
    }

    LaunchedEffect(shouldStartLiveVoiceSession) {
        if (shouldStartLiveVoiceSession) {
            stopTtsPlayback()
            stopLiveVoice()
            shouldStartLiveVoiceSession = false
            liveVoiceAttachedContextCount = 0
            val accountId = selectedAccountId
            if (accountId == null) {
                liveVoiceError = "Select an API account in Settings before starting Live voice."
                return@LaunchedEffect
            }
            liveVoiceJob = lifecycleOwner.lifecycleScope.launch {
                if (!shouldContinueLiveHandshake(
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true
                    )
                ) {
                    liveVoiceError = "Return to ZUNO before starting a live voice call."
                    return@launch
                }
                isLiveVoiceConnecting = true
                liveVoiceStatus = VoiceStatus.CONNECTING
                liveVoiceInputText = ""
                liveVoiceInputInterim = ""
                liveVoiceAssistantText = ""
                liveVoiceAssistantPending = ""
                liveVoiceError = null
                liveVoiceMuted = false
                var session: LiveVoiceSession? = null
                var lastError: Exception? = null
                var startedSession = false
                try {
                    val conversationId = selectedConversationId
                        ?: localData.createConversation(selectedModelId = selectedModelId).id
                    selectedConversationId = conversationId
                    liveVoiceConversationId = conversationId
                    val handoff = if (liveVoiceAttachChatContext) {
                        val storedMessages = withContext(Dispatchers.IO) {
                            localData.observeMessages(conversationId).first()
                        }
                        GeminiLiveVoiceContextBuilder.buildHandoff(storedMessages)
                    } else {
                        LiveVoiceContextHandoff()
                    }
                    liveVoiceAttachedContextCount = handoff.includedMessageCount
                    val candidates = smartApiPool.candidates(accounts, GeminiLiveVoiceClient.MODEL_ID, accountId)
                    if (candidates.isEmpty()) throw IllegalStateException("No API account is currently available for Live voice.")
                    for ((index, sessionAccount) in candidates.withIndex()) {
                        if (!shouldContinueLiveHandshake(
                                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true
                            )
                        ) {
                            isLiveVoiceConnecting = false
                            return@launch
                        }
                        val requestKey = try {
                            accountRepository.readApiKey(sessionAccount.id)
                        } catch (error: Exception) {
                            if (!isRecoverableApiKeyReadFailure(error)) throw error
                            smartApiPool.recordCredentialError(sessionAccount.id)
                            lastError = error
                            continue
                        }
                        val attemptId = liveVoiceAttemptSeq.incrementAndGet()
                        var attemptReady = false
                        val handshakeShouldRetryNext = CompletableDeferred<Boolean>()
                        smartApiPool.recordAttempt(sessionAccount.id, GeminiLiveVoiceClient.MODEL_ID)
                        try {
                            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                liveVoiceError = "The app left the foreground before the voice connection started."
                                liveVoiceStatus = VoiceStatus.STOPPED
                                liveVoiceConversationId = null
                                return@launch
                            }
                            session = liveVoiceClient.start(
                                requestKey,
                                object : GeminiLiveVoiceClient.Callbacks {
                                    override fun onConnecting() {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        isLiveVoiceConnecting = true
                                        liveVoiceStatus = VoiceStatus.CONNECTING
                                    }
                                    override fun onReady() {
                                        if (!shouldContinueLiveHandshake(
                                                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                                                liveVoiceAttemptSeq.get() == attemptId
                                            )
                                        ) {
                                            session?.stop()
                                            return
                                        }
                                        attemptReady = true
                                        isLiveVoiceConnecting = false
                                        liveVoiceStatus = VoiceStatus.LISTENING
                                        usageTracker.recordRequest(sessionAccount.id, GeminiLiveVoiceClient.MODEL_ID)
                                        smartApiPool.recordSuccess(sessionAccount.id, GeminiLiveVoiceClient.MODEL_ID)
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                    override fun onStatus(status: VoiceStatus) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        liveVoiceStatus = status
                                        liveVoiceMuted = status == VoiceStatus.MUTED
                                    }
                                    override fun onInputTranscript(text: String, interim: Boolean) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        if (interim) {
                                            liveVoiceInputInterim = text
                                        } else if (text.isNotBlank()) {
                                            liveVoiceInputText = if (liveVoiceInputText.isBlank()) text else liveVoiceInputText + "\n" + text
                                            liveVoiceInputInterim = ""
                                            scope.launch {
                                                if (liveVoiceAttemptSeq.get() != attemptId) return@launch
                                                runCatching {
                                                    localData.appendMessage(conversationId, "user", text, GeminiLiveVoiceClient.MODEL_ID)
                                                }.onFailure {
                                                    if (liveVoiceAttemptSeq.get() == attemptId) liveVoiceError = "Could not save the recognized speech to this conversation."
                                                }
                                            }
                                        }
                                    }
                                    override fun onOutputTranscript(text: String) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        if (text.isNotBlank()) {
                                            liveVoiceAssistantPending += text
                                            liveVoiceAssistantText = liveVoiceAssistantPending
                                        }
                                    }
                                    override fun onTurnComplete() {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        val assistantText = liveVoiceAssistantPending.trim()
                                        liveVoiceAssistantPending = ""
                                        liveVoiceAssistantText = ""
                                        if (assistantText.isNotBlank()) {
                                            scope.launch {
                                                if (liveVoiceAttemptSeq.get() != attemptId) return@launch
                                                runCatching {
                                                    localData.appendMessage(conversationId, "model", assistantText, GeminiLiveVoiceClient.MODEL_ID)
                                                }.onFailure {
                                                    if (liveVoiceAttemptSeq.get() == attemptId) liveVoiceError = "Could not save Gemini's reply to this conversation."
                                                }
                                            }
                                        }
                                    }
                                    override fun onSessionEnding() {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        liveVoiceError = "Gemini is ending this connection. The current call will stop safely."
                                    }
                                    override fun onError(message: String) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        onError(message, null, null, false, false)
                                    }
                                    override fun onError(message: String, httpStatus: Int?) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        onError(message, httpStatus, null, false, false)
                                    }
                                    override fun onError(message: String, httpStatus: Int?, retryAfterSeconds: Long?) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        onError(message, httpStatus, retryAfterSeconds, false, false)
                                    }
                                    override fun onError(
                                        message: String,
                                        httpStatus: Int?,
                                        retryAfterSeconds: Long?,
                                        isInvalidApiKey: Boolean,
                                        isDailyQuotaExceeded: Boolean
                                    ) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        if (httpStatus != null) {
                                            smartApiPool.recordFailure(
                                                sessionAccount.id, GeminiLiveVoiceClient.MODEL_ID, httpStatus, retryAfterSeconds,
                                                isInvalidApiKey = isInvalidApiKey,
                                                isDailyQuotaExceeded = isDailyQuotaExceeded
                                            )
                                        }
                                        if (shouldFailoverLiveHandshake(
                                                reachedReady = attemptReady,
                                                userStopped = false,
                                                httpStatus = httpStatus,
                                                isInvalidApiKey = isInvalidApiKey,
                                                hasNextCandidate = index < candidates.lastIndex &&
                                                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                                            )
                                        ) {
                                            liveVoiceAttemptSeq.compareAndSet(attemptId, attemptId + 1)
                                            handshakeShouldRetryNext.complete(true)
                                            return
                                        }
                                        liveVoiceError = message
                                        isLiveVoiceConnecting = false
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                    override fun onTokenUsage(totalTokens: Int) {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        usageTracker.recordTokenUsage(sessionAccount.id, GeminiLiveVoiceClient.MODEL_ID, totalTokens)
                                    }
                                    override fun onStopped() {
                                        if (liveVoiceAttemptSeq.get() != attemptId) return
                                        isLiveVoiceConnecting = false
                                        liveVoiceStatus = VoiceStatus.STOPPED
                                        liveVoiceSession = null
                                        liveVoiceConversationId = null
                                        liveVoiceMuted = false
                                        liveVoiceInputInterim = ""
                                        liveVoiceAssistantPending = ""
                                        liveVoiceAssistantText = ""
                                        liveVoiceAttachedContextCount = 0
                                        handshakeShouldRetryNext.complete(false)
                                    }
                                }
                                ,
                                chatContext = handoff.contextText.takeIf { handoff.hasContext }
                            )
                            startedSession = true
                            liveVoiceSession = session
                            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) session?.stop()
                        } finally {
                            requestKey.fill(0)
                        }
                        val retryNext = try {
                            handshakeShouldRetryNext.await()
                        } catch (cancelled: CancellationException) {
                            session?.stop()
                            throw cancelled
                        }
                        if (!retryNext) break
                        session?.stop()
                        session = null
                        liveVoiceSession = null
                    }
                    if (!startedSession) throw (lastError ?: IllegalStateException("No API account is available for Live voice."))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    liveVoiceError = error.message ?: "Unable to start Live voice."
                    isLiveVoiceConnecting = false
                    liveVoiceStatus = VoiceStatus.STOPPED
                    liveVoiceConversationId = null
                    liveVoiceAttachedContextCount = 0
                }
            }
        }
    }

    // Keep this effect stable for the screen lifetime. Keying it by liveSession
    // disposes the previous effect as soon as a session is assigned; its onDispose
    // would then stop the very session that has just been created.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isAppStarted = true
                Lifecycle.Event.ON_STOP -> {
                    isAppStarted = false
                    stopTtsPlayback()
                    stopLiveTranscription()
                    stopLiveVoice()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopTtsPlayback()
            stopLiveTranscription()
            stopLiveVoice()
        }
    }
    LaunchedEffect(selectedConversationId) {
        stopLiveTranscription()
        if (liveVoiceConversationId != null && selectedConversationId != liveVoiceConversationId) {
            stopLiveVoice()
        }
    }
    data class SettingsPoolRefresh(
        val nowMillis: Long,
        val selectedUsageSnapshot: ModelUsageSnapshot?,
        val accounts: List<PoolAccountHealthUi>,
        val summary: PoolAggregateUsageSummary?
    )

    val selectedCapability = remember(selectedModelId) {
        ModelCapabilityRegistry.require(selectedModelId)
    }
    var poolHealthRefreshTrigger by remember { mutableStateOf(0) }
    var selectedUsageSnapshot by remember { mutableStateOf<ModelUsageSnapshot?>(null) }
    var poolUsageSummary by remember { mutableStateOf<PoolAggregateUsageSummary?>(null) }
    var poolHealthAccounts by remember { mutableStateOf<List<PoolAccountHealthUi>>(emptyList<PoolAccountHealthUi>()) }
    var poolHealthNowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val monitoredPoolModels = remember(selectedCapability) {
        listOf(
            PoolMonitoredModel("Chat · ${selectedCapability.displayName}", selectedCapability.id),
            PoolMonitoredModel("Audio transcription", GeminiTranscriptionClient.MODEL_ID),
            PoolMonitoredModel("Audio analysis", GeminiAudioUnderstandingClient.MODEL_ID),
            PoolMonitoredModel("Live transcription", GeminiLiveTranscriptionClient.MODEL_ID),
            PoolMonitoredModel("Live voice", GeminiLiveVoiceClient.MODEL_ID),
            PoolMonitoredModel("Text to speech", GeminiTtsClient.MODEL_ID)
        ).distinctBy { it.modelId }
    }

    LaunchedEffect(
        showSettings,
        accounts,
        selectedAccountId,
        selectedCapability,
        monitoredPoolModels,
        poolHealthRefreshTrigger,
        isAppStarted
    ) {
        if (showSettings && isAppStarted) {
            while (true) {
                val result = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val selectedSnap = selectedAccountId?.let {
                        usageTracker.snapshot(it, selectedCapability.id, now)
                    }
                    val accountHealthList = buildPoolHealthUi(
                        accounts, monitoredPoolModels, smartApiPool, usageTracker, now
                    )
                    val summary = if (accounts.isEmpty()) null else aggregatePoolUsage(
                        accounts.map { account ->
                            smartApiPool.snapshot(account.id, selectedCapability.id) to
                                usageTracker.snapshot(account.id, selectedCapability.id, now)
                        }
                    )
                    SettingsPoolRefresh(now, selectedSnap, accountHealthList, summary)
                }
                poolHealthNowMillis = result.nowMillis
                selectedUsageSnapshot = result.selectedUsageSnapshot
                poolHealthAccounts = result.accounts
                poolUsageSummary = result.summary
                delay(1_000)
            }
        }
    }
    val modelSettingsEntity by remember(localData, selectedModelId) {
        localData.observeModelSettings(selectedModelId)
    }.collectAsState(initial = null)
    val persistedModelSettings = remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        ModelSettingsCodec.decode(selectedModelId, modelSettingsEntity?.settingsJson)
    }
    var showDiscardModelChangesDialog by remember { mutableStateOf(false) }
    var thinkingLevel by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.thinkingLevel)
    }
    var maxOutputTokensText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.maxOutputTokens.toString())
    }
    var temperatureText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.temperature?.toString().orEmpty())
    }
    var topPText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.topP?.toString().orEmpty())
    }
    var topKText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.topK?.toString().orEmpty())
    }
    var systemInstructionText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.systemInstruction)
    }
    var stopSequencesText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.stopSequences.joinToString("\n"))
    }
    var seedText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.seed?.toString().orEmpty())
    }
    var presencePenaltyText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.presencePenalty?.toString().orEmpty())
    }
    var frequencyPenaltyText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.frequencyPenalty?.toString().orEmpty())
    }
    var thinkingBudgetText by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.thinkingBudget?.toString().orEmpty())
    }
    var includeThoughts by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.includeThoughts)
    }
    var creativity by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.creativity)
    }
    var safetySettings by remember(selectedModelId, modelSettingsEntity?.settingsJson) {
        mutableStateOf(persistedModelSettings.safetySettings)
    }
    val hasUnsavedModelChanges = remember(selectedCapability, persistedModelSettings, thinkingLevel, maxOutputTokensText, thinkingBudgetText, systemInstructionText, creativity, safetySettings) {
        hasUnsavedModelSettingsChanges(
            capability = selectedCapability,
            persisted = persistedModelSettings,
            thinkingLevel = thinkingLevel,
            maxOutputTokensText = maxOutputTokensText,
            thinkingBudgetText = thinkingBudgetText,
            systemInstruction = systemInstructionText,
            creativity = creativity,
            safetySettings = safetySettings
        )
    }

    fun saveModelSettingsDraft(settings: ModelGenerationSettings, closeSettingsOnSuccess: Boolean = false) {
        modelSettingsErrorText = null
        scope.launch {
            try {
                val preservedSettings = settings.copy(
                    topP = persistedModelSettings.topP ?: settings.topP,
                    topK = persistedModelSettings.topK ?: settings.topK,
                    stopSequences = persistedModelSettings.stopSequences,
                    seed = persistedModelSettings.seed,
                    presencePenalty = persistedModelSettings.presencePenalty,
                    frequencyPenalty = persistedModelSettings.frequencyPenalty,
                    thinkingBudget = if (selectedCapability.supportsThinkingBudget) settings.thinkingBudget else persistedModelSettings.thinkingBudget,
                    includeThoughts = persistedModelSettings.includeThoughts
                )
                val validated = ModelCapabilityRegistry.validate(selectedModelId, preservedSettings)
                localData.saveModelSettings(selectedModelId, ModelSettingsCodec.encode(validated))
                modelSettingsErrorText = null
                Toast.makeText(context, "Model settings saved.", Toast.LENGTH_SHORT).show()
                if (closeSettingsOnSuccess) {
                    stopSettingsTtsPreview()
                    showSettings = false
                }
            } catch (error: Exception) {
                modelSettingsErrorText = error.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to save model settings"
            }
        }
    }

    fun discardUnsavedModelChanges() {
        thinkingLevel = persistedModelSettings.thinkingLevel
        maxOutputTokensText = persistedModelSettings.maxOutputTokens.toString()
        thinkingBudgetText = persistedModelSettings.thinkingBudget?.toString().orEmpty()
        systemInstructionText = persistedModelSettings.systemInstruction
        creativity = persistedModelSettings.creativity
        safetySettings = persistedModelSettings.safetySettings
        modelSettingsErrorText = null
    }

    fun requestCloseSettings() {
        if (hasUnsavedModelChanges) {
            showDiscardModelChangesDialog = true
        } else {
            stopSettingsTtsPreview()
            showSettings = false
        }
    }

    LaunchedEffect(showSettings) {
        if (!showSettings) {
            stopSettingsTtsPreview()
            ttsPreviewError = null
            showDiscardModelChangesDialog = false
        }
    }

    val currentModelSettings = maxOutputTokensText.toIntOrNull()?.let { outputLimit ->
        runCatching {
            ModelCapabilityRegistry.validate(
                selectedModelId,
                ModelGenerationSettings(
                    thinkingLevel = if (selectedCapability.supportsThinking) thinkingLevel else "",
                    maxOutputTokens = outputLimit,
                    temperature = if (selectedCapability.supportsSampling) temperatureText.toDoubleOrNull() else null,
                    topP = if (selectedCapability.supportsSampling) topPText.toDoubleOrNull() else null,
                    topK = if (selectedCapability.supportsSampling) topKText.toIntOrNull() else null,
                    systemInstruction = if (selectedCapability.supportsSystemInstruction) systemInstructionText else "",
                    stopSequences = if (selectedCapability.supportsStopSequences) stopSequencesText.lines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList<String>(),
                    seed = if (selectedCapability.supportsSeed) {
                        if (seedText.isBlank()) null else seedText.toIntOrNull() ?: -1
                    } else null,
                    presencePenalty = if (selectedCapability.supportsPenalties) {
                        if (presencePenaltyText.isBlank()) null else presencePenaltyText.toDoubleOrNull() ?: -3.0
                    } else null,
                    frequencyPenalty = if (selectedCapability.supportsPenalties) {
                        if (frequencyPenaltyText.isBlank()) null else frequencyPenaltyText.toDoubleOrNull() ?: -3.0
                    } else null,
                    thinkingBudget = if (selectedCapability.supportsThinkingBudget) {
                        if (thinkingBudgetText.isBlank()) null else thinkingBudgetText.toIntOrNull() ?: -1
                    } else null,
                    includeThoughts = selectedCapability.supportsIncludeThoughts && includeThoughts,
                    creativity = if (selectedCapability.supportsSampling) creativity else "balanced",
                    safetySettings = if (selectedCapability.supportsSafetySettings) safetySettings else emptyList<ModelSafetySetting>()
                )
            )
        }.getOrNull()
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val preferences = runCatching {
                swarmPreferencesStore.loadConfig() to swarmPreferencesStore.loadCustomSafetySettings()
            }.getOrElse { SwarmConfig() to emptyList<ModelSafetySetting>() }
            val loadedSquads = runCatching { customSquadStore.loadAllSquads() }
                .getOrElse { builtInCustomSquads() }
            Triple(preferences.first, preferences.second, loadedSquads)
        }
        swarmConfig = loaded.first
        customAgentSafetySettings = loaded.second
        customSquads = loaded.third
    }
    LaunchedEffect(selectedConversationId) {
        val traces = selectedConversationId?.let { convId ->
            withContext(Dispatchers.IO) {
                runCatching { swarmBlackBoxStore.loadTracesForConversation(convId) }
                    .getOrDefault(emptyList<SwarmRunTrace>())
                    .filter { it.messageId != null }
                    .associateBy { it.messageId!! }
            }
        } ?: emptyMap<String, SwarmRunTrace>()
        conversationSwarmTraces = traces
    }
    LaunchedEffect(generationOwner.lastPersistedSwarmTrace.value, selectedConversationId) {
        val trace = generationOwner.lastPersistedSwarmTrace.value
        if (trace != null && trace.conversationId == selectedConversationId && trace.messageId != null) {
            conversationSwarmTraces = conversationSwarmTraces + (trace.messageId to trace)
        }
    }
    LaunchedEffect(generationOwner.pendingReturnToChatAfterSwarm.value) {
        if (generationOwner.pendingReturnToChatAfterSwarm.value) {
            workspaceWorldName = WorkspaceWorld.CHAT.name
            generationOwner.consumeReturnToChatAfterSwarm()
        }
    }
    LaunchedEffect(accounts, selectedAccountId, smartApiPoolEnabled, swarmConfig, selectedModelId, isSwarmRunning) {
        val readyCount = if (!smartApiPoolEnabled || accounts.isEmpty()) 0 else {
            withContext(Dispatchers.IO) {
                val resolved = resolveSwarmModels(swarmConfig, availableSwarmModels, selectedModelId)
                val refModelId = if (swarmConfig.recipe == SwarmRecipe.DEEP_RESEARCH) resolved.searchWorkerModelId
                    else resolved.nonSearchWorkerModelId
                val usageMap = accounts.associate { it.id to usageTracker.snapshot(it.id, refModelId) }
                val reservePolicy = when (swarmConfig.reserveMode) {
                    SwarmReserveMode.SOFT -> PoolReservePolicy.SOFT
                    SwarmReserveMode.STRICT -> PoolReservePolicy.STRICT
                }
                smartApiPool.countReadyAccountsForSwarm(
                    accounts = accounts, modelId = refModelId, preferredAccountId = selectedAccountId,
                    usageByAccountId = usageMap, reservePolicy = reservePolicy,
                    reserveFraction = swarmConfig.reserveFraction
                )
            }
        }
        swarmReadyKeysCount = readyCount
    }

    LaunchedEffect(selectedModelId) {
        conversationPreferences.edit().putString("selected_model_id", selectedModelId).apply()
    }

    val titleEligibleConversationIds = remember(conversations) {
        defaultTitleConversationIds(conversations.orEmpty())
    }
    LaunchedEffect(titleEligibleConversationIds) {
        if (titleEligibleConversationIds.isNotEmpty()) {
            localData.ensureGeneratedConversationTitles(titleEligibleConversationIds)
        }
    }

    LaunchedEffect(conversations != null) {
        if (conversations != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val persistedConversations = localData.snapshotConversations()
                    val persistedMessages = persistedConversations.flatMap { it.messages }
                    val validConversationIds = persistedConversations.map { it.conversation.id }.toSet()
                    val validMessageIds = persistedMessages.map { it.id }.toSet()
                    swarmBlackBoxStore.cleanupOrphanedTraces(validConversationIds = validConversationIds, validMessageIds = validMessageIds)
                    contextCheckpointStore.cleanupOrphanedCheckpoints(validConversationIds = validConversationIds, validMessageIds = validMessageIds)
                    val referencedImageNames = persistedMessages
                        .flatMap { message -> message.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty() }
                        .map { it.fileName }.toSet()
                    imageStore.cleanupOrphanedImages(referencedImageNames)
                    val referencedDocNames = persistedMessages
                        .flatMap { message -> message.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty() }
                        .map { it.fileName }.toSet()
                    documentStore.cleanupOrphanedDocuments(referencedDocNames)
                }
            }
        }
    }
    val messagesFlow = remember(localData, selectedConversationId) {
        selectedConversationId?.let { localData.observeMessages(it) }
            ?: flowOf(emptyList<MessageEntity>())
    }
    val rawMessages by messagesFlow.collectAsState(initial = emptyList<MessageEntity>())
    val messages = remember(selectedConversationId, rawMessages) {
        filterItemsForConversation(selectedConversationId, rawMessages) { it.conversationId }
    }
    val interruptedUserMessage = findInterruptedUserMessage(messages)
    val showWelcome = shouldShowWelcomeEmptyState(messageCount = messages.size, selectedConversationId = selectedConversationId, streamingText = streamingText, isSending = isSending, isSwarmRunning = isSwarmRunning)
    val isAutoCompactingAny by generationOwner.isAutoCompacting
    val autoCompactingConvId by generationOwner.autoCompactingConversationId
    val autoCompactionVersion by generationOwner.autoCompactionVersion
    val autoCompactionStatusMessage by generationOwner.autoCompactionStatusMessage
    LaunchedEffect(accounts, selectedCapability.id, smartApiPoolEnabled, isSending, isSwarmRunning, showSettings, autoCompactionVersion) {
        if (!showSettings && smartApiPoolEnabled && accounts.size > 1) {
            val summary = withContext(Dispatchers.IO) {
                aggregatePoolUsage(accounts.map { account ->
                    smartApiPool.snapshot(account.id, selectedCapability.id) to
                        usageTracker.snapshot(account.id, selectedCapability.id, System.currentTimeMillis())
                })
            }
            chatPoolPulseText = "${summary.readyAccountCount}/${summary.accountCount} keys"
        } else chatPoolPulseText = null
    }

    val isAutoCompactingThisChat = isAutoCompactingAny && autoCompactingConvId == selectedConversationId
    LaunchedEffect(selectedConversationId, autoCompactionVersion) {
        val loaded = selectedConversationId?.let { convId ->
            withContext(Dispatchers.IO) { runCatching { contextCheckpointStore.loadRecord(convId) }.getOrNull() }
        }
        activeContextRecord = loaded
        if (loaded?.checkpoint == null) showContextCheckpointSheet = false
    }
    val activeCheckpoint = activeContextRecord?.checkpoint
    val activeCheckpointBoundaryIndex = remember(messages, activeCheckpoint) {
        resolveActiveCheckpointBoundaryIndex(messages, activeCheckpoint)
    }
    val hasCompactionDivider = activeCheckpointBoundaryIndex != null && activeCheckpoint != null
    val activeMemoryText = remember(memories, memoryEnabled) {
        if (memoryEnabled) memories.filter { it.status == "active" }.joinToString("\n") { "- ${it.title}: ${it.content}" } else ""
    }
    val contextMeterBreakdown = remember(messages, activeContextRecord, draft, currentModelSettings?.systemInstruction, activeMemoryText, selectedImages.size, selectedDocuments, selectedCapability, contextWorkingCeiling) {
        computeContextMeterBreakdown(messages = messages, record = activeContextRecord, draft = draft, systemInstruction = currentModelSettings?.systemInstruction.orEmpty(), activeMemoryText = activeMemoryText, stagedImageCount = selectedImages.size, stagedDocuments = selectedDocuments, capability = selectedCapability, selectedWorkingCeiling = contextWorkingCeiling)
    }

    val listState = rememberLazyListState()
    var autoFollowStreaming by remember(selectedConversationId) { mutableStateOf(true) }
    val canLaunchSwarmNow = canStartSwarm(
        hasAccount = accountHydration.effectiveSelectedAccountId != null,
        isSending = isSending,
        isPreparingSend = isPreparingSend,
        isForking = isForking,
        isCompacting = isBranchOrCompactionBusy,
        backupBusy = backupBusy,
        isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
        isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
        isAnalyzingAudio = isAnalyzingAudio,
        isSwarmRunning = isSwarmRunning
    )

    var verifiedTokenCount by remember { mutableStateOf<Int?>(null) }
    var verifiedIncludesLargeFileEstimate by remember { mutableStateOf(false) }
    var isVerifyingTokens by remember { mutableStateOf(false) }
    var tokenVerifyError by remember { mutableStateOf<String?>(null) }
    var tokenVerifyJob by remember { mutableStateOf<Job?>(null) }
    val tokenVerifyGuard = remember { MonotonicOperationGuard() }

    LaunchedEffect(
        selectedConversationId,
        selectedModelId,
        messages.size,
        draft,
        selectedImages,
        selectedDocuments,
        currentModelSettings?.systemInstruction,
        effectiveFeatureFlags,
        memoryEnabled
    ) {
        tokenVerifyGuard.invalidate()
        tokenVerifyJob?.cancel()
        tokenVerifyJob = null
        verifiedTokenCount = null
        verifiedIncludesLargeFileEstimate = false
        isVerifyingTokens = false
        tokenVerifyError = null
    }

    val estimatedPreFlightTokens = remember(
        messages,
        draft,
        currentModelSettings?.systemInstruction,
        selectedImages.size,
        selectedDocuments,
        selectedCapability
    ) {
        estimatePreFlightTokens(
            messages = messages,
            draft = draft,
            systemInstruction = currentModelSettings?.systemInstruction.orEmpty(),
            stagedImageCount = selectedImages.size,
            stagedDocuments = selectedDocuments,
            capability = selectedCapability
        )
    }
    val preFlightTokenState: PreFlightTokenState? =
        if (draft.isBlank() && selectedImages.isEmpty() && selectedDocuments.isEmpty()) {
            null
        } else if (verifiedTokenCount != null) {
            estimatedPreFlightTokens.copy(
                tokenCount = verifiedTokenCount!!,
                isVerified = true,
                includesLargeFileEstimate = verifiedIncludesLargeFileEstimate,
                isVerifying = isVerifyingTokens,
                errorMessage = tokenVerifyError
            )
        } else {
            estimatedPreFlightTokens.copy(
                isVerifying = isVerifyingTokens,
                errorMessage = tokenVerifyError
            )
        }

    val currentContextTokens = verifiedTokenCount ?: estimatedPreFlightTokens.tokenCount
    val showCompactSuggestion = selectedConversationId != null && selectedAccountId != null &&
        shouldSuggestCompaction(
            messageCount = messages.size,
            estimatedOrVerifiedTokens = currentContextTokens,
            modelTpmLimit = selectedCapability.tokensPerMinute ?: 0
        )
    val canTriggerCompact = canStartFork(
        selectedConversationId = selectedConversationId,
        isSending = isSending,
        isPreparingSend = isPreparingSend,
        isForking = isForking,
        isTranscribing = isTranscribing,
        isAnalyzingAudio = isAnalyzingAudio,
        isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
        backupBusy = backupBusy,
        isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
        isCompacting = isBranchOrCompactionBusy
    ) && selectedAccountId != null && messages.size >= MIN_MESSAGES_TO_SUMMARIZE && !isSwarmRunning

    val canVerifyTokens = selectedCapability.supportsCountTokens &&
        !isSwarmRunning &&
        selectedAccountId != null &&
        currentModelSettings != null &&
        !isSending &&
        !isPreparingSend &&
        !isTranscribing &&
        !isAnalyzingAudio &&
        liveSession == null &&
        liveVoiceSession == null &&
        !isLiveVoiceConnecting &&
        selectedDocuments.all {
            GeminiDocumentAttachmentStore.isSupportedByCapability(it, selectedCapability)
        }
    val inChatMatchIds = remember(messages, inChatSearchOpen, inChatSearchQuery) {
        if (!inChatSearchOpen) emptyList<String>() else findInChatMatchMessageIds(messages, inChatSearchQuery)
    }
    val inChatMatchIdSet = remember(inChatMatchIds) { inChatMatchIds.toSet() }
    val safeActiveMatchIndex = if (inChatMatchIds.isEmpty()) -1 else activeSearchMatchIndex.coerceIn(0, inChatMatchIds.lastIndex)
    val activeSearchMatchMessageId = if (safeActiveMatchIndex in inChatMatchIds.indices) inChatMatchIds[safeActiveMatchIndex] else null

    LaunchedEffect(selectedConversationId, messages, pendingJumpMessageId, showWelcome, activeCheckpointBoundaryIndex) {
        val targetMessageId = pendingJumpMessageId ?: return@LaunchedEffect
        val targetIndex = messages.indexOfFirst { it.id == targetMessageId }
        val lazyIndex = resolveMessageLazyItemIndex(targetIndex, showWelcome, activeCheckpointBoundaryIndex)
        if (lazyIndex >= 0) {
            listState.animateScrollToItem(lazyIndex)
            pendingJumpMessageId = null
        }
    }
    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(2600)
            highlightedMessageId = null
        }
    }
    LaunchedEffect(activeSearchMatchMessageId, showWelcome, activeCheckpointBoundaryIndex) {
        if (activeSearchMatchMessageId != null) {
            val targetIndex = messages.indexOfFirst { it.id == activeSearchMatchMessageId }
            val lazyIndex = resolveMessageLazyItemIndex(targetIndex, showWelcome, activeCheckpointBoundaryIndex)
            if (lazyIndex >= 0) listState.animateScrollToItem(lazyIndex)
        }
    }

    fun documentsToDeleteWhenDraftIsDiscarded(): List<StoredGeminiDocument> =
        selectedDocuments.filter { it.fileName !in editingOriginalDocumentNames }

    LaunchedEffect(generationOwner.postBackupImportEventId.value) {
        val target = generationOwner.pendingPostBackupImportTarget.value ?: return@LaunchedEffect
        generationOwner.pendingPostBackupImportTarget.value = null
        val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
        val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
        generationOwner.launch {
            imageStore.delete(discardedImages)
            documentStore.delete(discardedDocuments)
        }
        draft = ""
        selectedImages = emptyList<StoredGeminiImage>()
        selectedDocuments = emptyList<StoredGeminiDocument>()
        editingMessageId = null
        editingOriginalImageNames = emptySet()
        editingOriginalDocumentNames = emptySet()
        showSharedPresets = false
        generationOwner.clearRetryContext()
        errorText = null
        inChatSearchOpen = false
        inChatSearchQuery = ""
        activeSearchMatchIndex = 0
        pendingJumpMessageId = null
        highlightedMessageId = null
        target.restoredModelId?.let { selectedModelId = it }
        selectedConversationId = target.conversationId
    }

    fun buildCompactionSourceMessages(prefix: List<MessageEntity>): List<CompactionSourceMessage> =
        prefix.map { message ->
            val json = message.attachmentsJson
            val imageTags = json?.takeIf { it.isNotBlank() }?.let { value ->
                runCatching { imageStore.decodeMetadata(value) }.getOrDefault(emptyList<StoredGeminiImage>())
                    .map { img -> "[Image: ${img.displayName}]" }
            }.orEmpty()
            val documentTags = json?.takeIf { it.isNotBlank() }?.let { value ->
                runCatching { GeminiDocumentAttachmentStore.decodeDocumentMetadata(value) }.getOrDefault(emptyList<StoredGeminiDocument>())
                    .map { doc -> "[Document: ${doc.displayName}]" }
            }.orEmpty()
            CompactionSourceMessage(
                id = message.id, role = message.role, content = message.content,
                createdAt = message.createdAt, modelId = message.modelId, status = message.status,
                attachmentTags = imageTags + documentTags, attachmentsJson = json,
                generationSettingsJson = message.generationSettingsJson
            )
        }

    LaunchedEffect(
        selectedConversationId, selectedCapability.id, messages.size, autoCompactionVersion,
        activeContextRecord?.updatedAtMillis, activeContextRecord?.lastMeasuredPromptTokens,
        autoCompactEnabled, contextWorkingCeiling,
        isSending, isPreparingSend, isSwarmRunning, isBranchOrCompactionBusy, backupBusy,
        isForking, isTranscribing, isAnalyzingAudio, liveVoiceSession, isLiveVoiceConnecting,
        liveSession, isLiveConnecting, workspaceWorld
    ) {
        if (!autoCompactEnabled || workspaceWorld != WorkspaceWorld.CHAT) return@LaunchedEffect
        val convId = selectedConversationId ?: return@LaunchedEffect
        val accId = accountHydration.effectiveSelectedAccountId ?: return@LaunchedEffect
        if (isSending || isPreparingSend || isSwarmRunning || isBranchOrCompactionBusy ||
            backupBusy || isForking || isTranscribing || isAnalyzingAudio ||
            liveVoiceSession != null || isLiveVoiceConnecting || liveSession != null || isLiveConnecting
        ) return@LaunchedEffect
        val lastMsg = messages.lastOrNull() ?: return@LaunchedEffect
        if (lastMsg.role == "user" || lastMsg.status != "complete") return@LaunchedEffect
        if (!contextMeterBreakdown.isOverCompactionThreshold) return@LaunchedEffect
        generationOwner.triggerRollingCompaction(
            conversationId = convId,
            preferredAccountId = accId,
            activeModelId = selectedModelId,
            messages = buildCompactionSourceMessages(messages.filter { it.status == "complete" }),
            isManual = false
        )
    }
    fun estimateMessageListTokens(items: List<CompactionSourceMessage>): Int =
        items.sumOf { msg -> estimateTextTokens(msg.content) + (if (msg.attachmentsJson.isNullOrBlank()) 0 else 128) }

    fun openBranchSheetForMessage(targetMessageId: String, initialMode: BranchSheetMode) {
        if (!canStartFork(
                selectedConversationId = selectedConversationId, isSending = isSending,
                isPreparingSend = isPreparingSend, isForking = isForking,
                isTranscribing = isTranscribing, isAnalyzingAudio = isAnalyzingAudio,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
                backupBusy = backupBusy,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isCompacting = isBranchOrCompactionBusy,
                isSwarmRunning = isSwarmRunning
            )) return
        val convId = selectedConversationId ?: return
        val split = runCatching { splitMessagesForFork(messages, targetMessageId) }.getOrNull() ?: return
        val sourceMessages = buildCompactionSourceMessages(split.persistedPrefix)
        val plan = planConversationCompaction(sourceMessages, keepRecentVerbatim = true)
        val modelOptions = ModelCapabilityRegistry.chatModels.map { capability ->
            CompactionModelOption(
                modelId = capability.id,
                tpmLimit = capability.tokensPerMinute ?: 0,
                rpdLimit = capability.requestsPerDay ?: 0
            )
        }
        val recommendedModelId = selectRecommendedCompactionModelId(selectedModelId, modelOptions)
        val beforeTokens = estimateMessageListTokens(sourceMessages)
        generationOwner.openBranchCompactionSheet(
            BranchCompactionSheetState(
                conversationId = convId, targetMessageId = targetMessageId,
                targetIsUserMessage = split.prefillUserMessage != null,
                mode = if (initialMode == BranchSheetMode.COMPACT && !plan.canCompact) BranchSheetMode.FULL else initialMode,
                keepRecentVerbatim = true, useRecommendedSummarizer = true,
                activeModelId = selectedModelId, recommendedSummarizerModelId = recommendedModelId,
                beforeTokens = beforeTokens, messageCountToBranch = split.persistedPrefix.size,
                canCompact = plan.canCompact, compactUnavailableReason = plan.reasonIfUnavailable,
                summarizedMessageCount = plan.messagesToSummarize.size,
                preservedVerbatimCount = plan.preservedVerbatimMessages.size
            )
        )
    }

    suspend fun reconcileContextCheckpointAfterMutation(conversationId: String, editedMessageId: String? = null) {
        generationOwner.cancelAutoCompaction()
        generationOwner.clearAutoCompactionBackoff(conversationId)
        withContext(Dispatchers.IO) {
            val remaining = localData.observeMessages(conversationId).first()
            val existing = contextCheckpointStore.loadRecord(conversationId)
            val next = invalidateCheckpointForMutation(existing, remaining, editedMessageId = editedMessageId)
            if (next == null) contextCheckpointStore.deleteCheckpointForConversation(conversationId)
            else contextCheckpointStore.saveRecord(next)
        }
        generationOwner.notifyContextRecordChanged()
    }

    fun startNewChat(closeDrawer: Boolean = false) {
        if (isSwarmRunning) {
            Toast.makeText(context, "Stop the active Swarm run first.", Toast.LENGTH_SHORT).show()
            return
        }
        val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
        val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
        scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
        selectedConversationId = null
        draft = ""
        selectedImages = emptyList<StoredGeminiImage>()
        selectedDocuments = emptyList<StoredGeminiDocument>()
        editingMessageId = null
        editingOriginalImageNames = emptySet()
        editingOriginalDocumentNames = emptySet()
        generationOwner.clearRetryContext()
        errorText = null
        inChatSearchOpen = false
        inChatSearchQuery = ""
        activeSearchMatchIndex = 0
        pendingJumpMessageId = null
        highlightedMessageId = null
        if (closeDrawer) scope.launch { drawerState.close() }
    }

    fun forkConversationAt(messageId: String) {
        if (!canStartFork(
                selectedConversationId = selectedConversationId,
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isForking = isForking,
                isTranscribing = isTranscribing,
                isAnalyzingAudio = isAnalyzingAudio,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
                backupBusy = backupBusy,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isCompacting = isBranchOrCompactionBusy,
                isSwarmRunning = isSwarmRunning
            )) return
        val conversationId = selectedConversationId ?: return
        isForking = true
        generationOwner.setBranchCompactionCreating(true)
        generationOwner.updateBranchCompactionSheet { it.copy(errorMessage = null) }
        scope.launch {
            val createdClonedImages = mutableListOf<StoredGeminiImage>()
            val createdClonedDocuments = mutableListOf<StoredGeminiDocument>()
            val clonedAttachmentsByMessageId = mutableMapOf<String, String?>()
            try {
                val (sourceConversation, split) = localData.getForkSource(conversationId, messageId)
                split.persistedPrefix.forEach { msg ->
                    val attachmentsJson = msg.attachmentsJson
                    if (!attachmentsJson.isNullOrBlank()) {
                        val originals = imageStore.decodeMetadata(attachmentsJson)
                        val cloned = imageStore.cloneImages(originals)
                        createdClonedImages += cloned
                        val originalDocs = GeminiDocumentAttachmentStore.decodeDocumentMetadata(attachmentsJson)
                        val clonedDocs = documentStore.cloneDocuments(originalDocs)
                        createdClonedDocuments += clonedDocs
                        clonedAttachmentsByMessageId[msg.id] = GeminiDocumentAttachmentStore.encodeCombinedMetadata(cloned, clonedDocs)
                    }
                }
                val draftAttachmentsJson = split.prefillUserMessage?.attachmentsJson
                val clonedDraftImages = draftAttachmentsJson?.takeIf { it.isNotBlank() }?.let { json ->
                    imageStore.cloneImages(imageStore.decodeMetadata(json)).also { createdClonedImages += it }
                }.orEmpty()
                val clonedDraftDocuments = draftAttachmentsJson?.takeIf { it.isNotBlank() }?.let { json ->
                    documentStore.cloneDocuments(GeminiDocumentAttachmentStore.decodeDocumentMetadata(json))
                        .also { createdClonedDocuments += it }
                }.orEmpty()
                val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                if (split.persistedPrefix.isNotEmpty()) {
                    val existingTitles = withContext(Dispatchers.IO) {
                        localData.observeConversations().first().map { it.title }
                    }
                    val forked = localData.createForkedConversation(
                        sourceConversation = sourceConversation,
                        sourceMessages = split.persistedPrefix,
                        clonedAttachmentsByMessageId = clonedAttachmentsByMessageId,
                        existingTitles = existingTitles
                    )
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val sourceRecord = contextCheckpointStore.loadRecord(conversationId)
                            val forkedMessages = localData.observeMessages(forked.id).first()
                            val remapped = remapCheckpointForFork(sourceRecord, split.persistedPrefix, forkedMessages, forked.id)
                            if (remapped != null) contextCheckpointStore.saveRecord(remapped)
                        }
                    }
                    runCatching { imageStore.delete(discardedImages) }
                    runCatching { documentStore.delete(discardedDocuments) }
                    selectedConversationId = forked.id
                    draft = split.prefillUserMessage?.content.orEmpty()
                    selectedImages = clonedDraftImages
                    selectedDocuments = clonedDraftDocuments
                    editingMessageId = null
                    editingOriginalImageNames = emptySet()
                    editingOriginalDocumentNames = emptySet()
                    showSharedPresets = false
                    inChatSearchOpen = false
                    inChatSearchQuery = ""
                    activeSearchMatchIndex = 0
                    pendingJumpMessageId = null
                    highlightedMessageId = null
                    generationOwner.clearRetryContext()
                    errorText = null
                    val toast = if (split.prefillUserMessage != null) "Branch created · message ready to send" else "Branch created"
                    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
                } else {
                    runCatching { imageStore.delete(discardedImages) }
                    runCatching { documentStore.delete(discardedDocuments) }
                    selectedConversationId = null
                    draft = split.prefillUserMessage?.content.orEmpty()
                    selectedImages = clonedDraftImages
                    selectedDocuments = clonedDraftDocuments
                    editingMessageId = null
                    editingOriginalImageNames = emptySet()
                    editingOriginalDocumentNames = emptySet()
                    showSharedPresets = false
                    inChatSearchOpen = false
                    inChatSearchQuery = ""
                    activeSearchMatchIndex = 0
                    pendingJumpMessageId = null
                    highlightedMessageId = null
                    generationOwner.clearRetryContext()
                    errorText = null
                    Toast.makeText(context, "New branch ready in composer", Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    if (createdClonedImages.isNotEmpty()) runCatching { imageStore.delete(createdClonedImages) }
                    if (createdClonedDocuments.isNotEmpty()) runCatching { documentStore.delete(createdClonedDocuments) }
                }
                throw cancelled
            } catch (error: Exception) {
                if (createdClonedImages.isNotEmpty()) runCatching { imageStore.delete(createdClonedImages) }
                if (createdClonedDocuments.isNotEmpty()) runCatching { documentStore.delete(createdClonedDocuments) }
                val failureMessage = error.message?.takeIf { it.isNotBlank() } ?: "Unable to branch conversation."
                errorText = failureMessage
                generationOwner.updateBranchCompactionSheet { it.copy(errorMessage = failureMessage) }
            } finally {
                isForking = false
                generationOwner.setBranchCompactionCreating(false)
            }
        }
    }

    fun triggerCompactionSummary(sheet: BranchCompactionSheetState) {
        val accountId = selectedAccountId ?: return
        if (isForking || isCompacting || sheet.isCreatingBranch || sheet.status == CompactionGenerationStatus.GENERATING) return
        generationOwner.updateBranchCompactionSheet {
            it.copy(status = CompactionGenerationStatus.GENERATING, errorMessage = null)
        }
        generationOwner.launch {
            try {
                val (transcript, summarizedCount, preservedCount) = withContext(Dispatchers.IO) {
                    val (_, split) = localData.getForkSource(sheet.conversationId, sheet.targetMessageId)
                    val sourceMessages = buildCompactionSourceMessages(split.persistedPrefix)
                    val plan = planConversationCompaction(sourceMessages, keepRecentVerbatim = sheet.keepRecentVerbatim)
                    require(plan.canCompact) {
                        plan.reasonIfUnavailable ?: "At least 2 messages are required to summarize and compact."
                    }
                    Triple(buildCompactionTranscript(plan.messagesToSummarize), plan.messagesToSummarize.size, plan.preservedVerbatimMessages.size)
                }
                val latestSheet = generationOwner.branchCompactionSheet.value
                if (latestSheet == null || latestSheet.conversationId != sheet.conversationId ||
                    latestSheet.targetMessageId != sheet.targetMessageId ||
                    latestSheet.keepRecentVerbatim != sheet.keepRecentVerbatim ||
                    latestSheet.useRecommendedSummarizer != sheet.useRecommendedSummarizer ||
                    latestSheet.status != CompactionGenerationStatus.GENERATING
                ) return@launch
                val summarizerModelId = if (latestSheet.useRecommendedSummarizer) {
                    latestSheet.recommendedSummarizerModelId
                } else latestSheet.activeModelId
                generationOwner.generateCompactionSummary(
                    preferredAccountId = accountId, summarizerModelId = summarizerModelId,
                    transcript = transcript, summarizedMessageCount = summarizedCount,
                    preservedVerbatimCount = preservedCount
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val current = generationOwner.branchCompactionSheet.value
                if (current?.conversationId == sheet.conversationId &&
                    current.targetMessageId == sheet.targetMessageId &&
                    current.status == CompactionGenerationStatus.GENERATING
                ) {
                    generationOwner.updateBranchCompactionSheet {
                        it.copy(status = CompactionGenerationStatus.ERROR, errorMessage = error.message ?: "Unable to prepare summary.")
                    }
                }
            }
        }
    }

    fun createCompactedBranchFromSheet(sheet: BranchCompactionSheetState) {
        if (isForking || isCompacting || sheet.isCreatingBranch || sheet.summaryDraft.isBlank()) return
        isForking = true
        generationOwner.setBranchCompactionCreating(true)
        generationOwner.updateBranchCompactionSheet { it.copy(errorMessage = null) }
        val appContext = context.applicationContext
        generationOwner.launch {
            val createdClonedImages = mutableListOf<StoredGeminiImage>()
            val createdClonedDocuments = mutableListOf<StoredGeminiDocument>()
            val clonedAttachmentsBySourceMessageId = mutableMapOf<String, String?>()
            try {
                val (sourceConversation, split) = withContext(Dispatchers.IO) {
                    localData.getForkSource(sheet.conversationId, sheet.targetMessageId)
                }
                val sourceMessages = withContext(Dispatchers.IO) {
                    buildCompactionSourceMessages(split.persistedPrefix)
                }
                val plan = planConversationCompaction(sourceMessages, keepRecentVerbatim = sheet.keepRecentVerbatim)
                require(plan.canCompact) { plan.reasonIfUnavailable ?: "At least 2 messages are required to compact." }
                suspend fun cloneAttachments(message: CompactionSourceMessage) {
                    val json = message.attachmentsJson
                    if (json.isNullOrBlank()) return
                    val clonedImages = imageStore.cloneImages(
                        runCatching { imageStore.decodeMetadata(json) }.getOrDefault(emptyList<StoredGeminiImage>())
                    )
                    createdClonedImages += clonedImages
                    val clonedDocuments = documentStore.cloneDocuments(
                        runCatching { GeminiDocumentAttachmentStore.decodeDocumentMetadata(json) }.getOrDefault(emptyList<StoredGeminiDocument>())
                    )
                    createdClonedDocuments += clonedDocuments
                    clonedAttachmentsBySourceMessageId[message.id] =
                        GeminiDocumentAttachmentStore.encodeCombinedMetadata(clonedImages, clonedDocuments)
                }
                plan.preservedVerbatimMessages.forEach { cloneAttachments(it) }
                val prefillJson = split.prefillUserMessage?.attachmentsJson
                val clonedDraftImages = prefillJson?.takeIf { it.isNotBlank() }?.let { json ->
                    imageStore.cloneImages(runCatching { imageStore.decodeMetadata(json) }.getOrDefault(emptyList<StoredGeminiImage>()))
                        .also { createdClonedImages += it }
                }.orEmpty()
                val clonedDraftDocuments = prefillJson?.takeIf { it.isNotBlank() }?.let { json ->
                    documentStore.cloneDocuments(
                        runCatching { GeminiDocumentAttachmentStore.decodeDocumentMetadata(json) }.getOrDefault(emptyList<StoredGeminiDocument>())
                    ).also { createdClonedDocuments += it }
                }.orEmpty()
                val nowMillis = System.currentTimeMillis()
                val blueprints = buildCompactedMessageBlueprints(
                    summaryText = sheet.summaryDraft,
                    summarizedMessageCount = plan.messagesToSummarize.size,
                    preservedVerbatimMessages = plan.preservedVerbatimMessages,
                    activeModelId = sourceConversation.selectedModelId ?: selectedModelId,
                    baseTimestampMillis = nowMillis
                )
                val existingTitles = withContext(Dispatchers.IO) {
                    localData.observeConversations().first().map { it.title }
                }
                val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                val compacted = localData.createCompactedConversation(
                    sourceConversation = sourceConversation, blueprints = blueprints,
                    clonedAttachmentsBySourceMessageId = clonedAttachmentsBySourceMessageId,
                    existingTitles = existingTitles, nowMillis = nowMillis
                )
                runCatching { imageStore.delete(discardedImages) }
                runCatching { documentStore.delete(discardedDocuments) }
                selectedConversationId = compacted.id
                compacted.selectedModelId?.takeIf { ModelCapabilityRegistry.find(it) != null }
                    ?.let { selectedModelId = it }
                draft = split.prefillUserMessage?.content.orEmpty()
                selectedImages = clonedDraftImages
                selectedDocuments = clonedDraftDocuments
                editingMessageId = null
                editingOriginalImageNames = emptySet()
                editingOriginalDocumentNames = emptySet()
                showSharedPresets = false
                inChatSearchOpen = false
                inChatSearchQuery = ""
                activeSearchMatchIndex = 0
                pendingJumpMessageId = null
                highlightedMessageId = null
                generationOwner.clearRetryContext()
                errorText = null
                Toast.makeText(
                    appContext,
                    if (split.prefillUserMessage != null) "Compact branch created · message ready to send" else "Compact branch created",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    if (createdClonedImages.isNotEmpty()) runCatching { imageStore.delete(createdClonedImages) }
                    if (createdClonedDocuments.isNotEmpty()) runCatching { documentStore.delete(createdClonedDocuments) }
                }
                throw cancelled
            } catch (error: Exception) {
                if (createdClonedImages.isNotEmpty()) runCatching { imageStore.delete(createdClonedImages) }
                if (createdClonedDocuments.isNotEmpty()) runCatching { documentStore.delete(createdClonedDocuments) }
                generationOwner.updateBranchCompactionSheet {
                    it.copy(errorMessage = error.message?.takeIf { message -> message.isNotBlank() } ?: "Unable to create compact branch.")
                }
            } finally {
                isForking = false
                generationOwner.setBranchCompactionCreating(false)
            }
        }
    }

    fun startStreaming(context: RetryContext, retry: Boolean, existingMessage: Boolean = false, expectedRunId: Long? = null) {
        generationOwner.startStreaming(
            context = context,
            retry = retry,
            existingMessage = existingMessage,
            memoryEnabled = memoryEnabled,
            memorySuggestionsEnabled = memorySuggestionsEnabled,
            expectedRunId = expectedRunId
        )
    }

    fun startSendingDraft() {
        val message = draft.trim()
        if (!canStartSendDraft(
                hasAccount = selectedAccountId != null,
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isForking = isForking,
                hasTextOrAttachments = message.isNotBlank() || selectedImages.isNotEmpty() || selectedDocuments.isNotEmpty(),
                isSwarmRunning = isSwarmRunning
            )) return
        val accountId = selectedAccountId ?: return
        val editingId = editingMessageId
        val sourceMessage = editingId?.let { id -> messages.firstOrNull { it.id == id } }
        val modelId = if (editingId != null) {
            ModelCapabilityRegistry.resolveChatModelId(sourceMessage?.modelId, selectedModelId)
        } else selectedModelId
        val settings = if (modelId == selectedModelId) currentModelSettings
            ?: ModelCapabilityRegistry.defaultSettings(modelId)
            else ModelCapabilityRegistry.defaultSettings(modelId)
        val attachmentsJson = GeminiDocumentAttachmentStore.encodeCombinedMetadata(selectedImages, selectedDocuments)
        val imagesBeingSent = selectedImages.toList()
        val documentsBeingSent = selectedDocuments.toList()
        val retainedNames = imagesBeingSent.map { it.fileName }.toSet()
        val retainedDocumentNames = documentsBeingSent.map { it.fileName }.toSet()
        draft = ""
        selectedImages = emptyList<StoredGeminiImage>()
        selectedDocuments = emptyList<StoredGeminiDocument>()
        editingOriginalDocumentNames = emptySet()
        val started = generationOwner.launchPreparation { prepRunId ->
            try {
                val conversationId = selectedConversationId
                    ?: localData.createConversation(selectedModelId = modelId).id
                if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                selectedConversationId = conversationId
                generationOwner.clearPendingSwarmRetry(conversationId)
                val retry = RetryContext(
                    conversationId = conversationId,
                    accountId = accountId,
                    modelId = modelId,
                    message = message,
                    settings = settings,
                    attachmentsJson = attachmentsJson,
                    featureFlags = effectiveFeatureFlags
                )
                if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                if (editingId != null) {
                    try {
                        val oldImages = sourceMessage?.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                        val oldDocuments = sourceMessage?.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty()
                        val removed = localData.replaceMessageAndDeleteFollowing(
                            editingId, message, attachmentsJson, ModelSettingsCodec.encode(settings)
                        )
                        reconcileContextCheckpointAfterMutation(conversationId, editedMessageId = editingId)
                        val stillReferencedNames = localData.observeMessages(conversationId).first().flatMap { stored ->
                            stored.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                        }.map { it.fileName }.toSet() + retainedNames
                        val noLongerOwnedImages = removed.flatMap { stored ->
                            stored.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                        } + oldImages
                        imageStore.delete(imagesToDeleteAfterEditSave(
                            saveSucceeded = true,
                            candidates = noLongerOwnedImages,
                            stillReferencedNames = stillReferencedNames
                        ))
                        val stillReferencedDocumentNames = localData.observeMessages(conversationId).first()
                            .flatMap { stored -> stored.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty() }
                            .map { it.fileName }.toSet() + retainedDocumentNames
                        val noLongerOwnedDocuments = removed.flatMap { stored ->
                            stored.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty()
                        } + oldDocuments
                        documentStore.delete(noLongerOwnedDocuments.distinctBy { it.fileName }
                            .filterNot { it.fileName in stillReferencedDocumentNames })
                        editingMessageId = null
                        editingOriginalImageNames = emptySet()
                        editingOriginalDocumentNames = emptySet()
                        retryContext = retry
                        if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                        startStreaming(retry, retry = false, existingMessage = true, expectedRunId = prepRunId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (generationOwner.isCurrentRun(prepRunId)) {
                            draft = message
                            selectedImages = imagesBeingSent
                            selectedDocuments = documentsBeingSent
                            editingOriginalDocumentNames = sourceMessage?.attachmentsJson
                                ?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata)
                                .orEmpty().map { it.fileName }.toSet()
                            errorText = error.message ?: "Unable to edit this message."
                        }
                    }
                } else {
                    if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                    retryContext = retry
                    startStreaming(retry, retry = false, expectedRunId = prepRunId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generationOwner.isCurrentRun(prepRunId)) {
                    draft = message
                    selectedImages = imagesBeingSent
                    selectedDocuments = documentsBeingSent
                    editingOriginalDocumentNames = sourceMessage?.attachmentsJson
                        ?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata)
                        .orEmpty().map { it.fileName }.toSet()
                    errorText = error.message ?: "Unable to send this message."
                }
            }
        }
        if (!started) {
            draft = message
            selectedImages = imagesBeingSent
            selectedDocuments = documentsBeingSent
            editingOriginalDocumentNames = sourceMessage?.attachmentsJson
                ?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata)
                .orEmpty().map { it.fileName }.toSet()
        }
    }

    fun savePrivacyNoticeChoice() {
        if (dontShowPrivacyAgainChecked) {
            privacyNoticePreference = privacyNoticePreference.onContinue(dontShowAgain = true)
            conversationPreferences.edit().putBoolean(PrivacyNoticePreferenceState.KEY, true).apply()
        }
        dontShowPrivacyAgainChecked = false
    }

    fun confirmImagePrivacy() {
        savePrivacyNoticeChoice()
        showImagePrivacyDialog = false
        startSendingDraft()
    }

    fun confirmAudioTranscriptionPrivacy() {
        if (isBranchOrCompactionBusy) return
        if (!canStartRecordedAudioTask(
                hasAccount = selectedAccountId != null,
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isTranscribing = isTranscribing,
                isAnalyzingAudio = isAnalyzingAudio,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting
            )
        ) return
        val file = selectedAudioFile ?: return
        val accountId = selectedAccountId ?: return
        savePrivacyNoticeChoice()
        showAudioPrivacyDialog = false
        stopTtsPlayback()
        val audioOpId = audioTaskGuard.begin()
        audioTaskJob?.cancel()
        isTranscribing = true
        transcriptionError = null
        audioTaskJob = scope.launch {
                                try {
                                    val (transcript, _) = runPooledApiRequestWithUsage(
                                        pool = smartApiPool,
                                        accounts = accounts,
                                        preferredAccountId = accountId,
                                        modelId = GeminiTranscriptionClient.MODEL_ID,
                                        accountRepository = accountRepository,
                                        usageTracker = usageTracker
                                    ) { requestKey, onRequest, onTokenUsage ->
                                        val audioInput = context.contentResolver.openInputStream(file.uri)
                                            ?: throw IllegalStateException("Unable to open the selected audio file")
                                        audioInput.use {
                                            transcriptionClient.transcribe(
                                                apiKey = requestKey,
                                                input = it,
                                                fileSize = file.size,
                                                fileName = file.name,
                                                mimeType = file.mimeType,
                                                languageCode = null,
                                                onTranscriptionRequest = onRequest,
                                                onTokenUsage = onTokenUsage
                                            )
                                        }
                                    }
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        transcriptionResult = transcript
                                        transcriptionFileName = file.name
                                        selectedAudioFile = null
                                        audioInstruction = DEFAULT_AUDIO_INSTRUCTION
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        transcriptionError = explainGeminiErrorDetails(error, GeminiOperation.TRANSCRIPTION).message
                                    }
                                } finally {
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        isTranscribing = false
                                        audioTaskJob = null
                                    }
                                }
                            }
    }

    fun confirmAudioAnalysisPrivacy() {
        if (isBranchOrCompactionBusy) return
        if (!canStartRecordedAudioTask(
                hasAccount = selectedAccountId != null,
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isTranscribing = isTranscribing,
                isAnalyzingAudio = isAnalyzingAudio,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting
            )
        ) return
        val file = selectedAudioFile ?: return
        val accountId = selectedAccountId ?: return
        val instruction = audioInstruction.trim()
        savePrivacyNoticeChoice()
        showAudioAnalysisPrivacyDialog = false
        stopTtsPlayback()
        val audioOpId = audioTaskGuard.begin()
        audioTaskJob?.cancel()
        isAnalyzingAudio = true
        audioAnalysisError = null
        audioAnalysisResult = null
        audioTaskJob = scope.launch {
                                try {
                                    val (result, _) = runPooledApiRequestWithUsage(
                                        pool = smartApiPool,
                                        accounts = accounts,
                                        preferredAccountId = accountId,
                                        modelId = GeminiAudioUnderstandingClient.MODEL_ID,
                                        accountRepository = accountRepository,
                                        usageTracker = usageTracker
                                    ) { requestKey, onRequest, onTokenUsage ->
                                        val audioInput = context.contentResolver.openInputStream(file.uri)
                                            ?: throw IllegalStateException("Unable to open the selected audio file")
                                        audioInput.use {
                                            audioUnderstandingClient.analyze(
                                                apiKey = requestKey,
                                                input = it,
                                                fileSize = file.size,
                                                fileName = file.name,
                                                mimeType = file.mimeType,
                                                instruction = instruction,
                                                onModelRequest = onRequest,
                                                onTokenUsage = onTokenUsage
                                            )
                                        }
                                    }
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        audioAnalysisResult = result
                                        transcriptionFileName = file.name
                                        selectedAudioFile = null
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        audioAnalysisError = explainGeminiErrorDetails(error, GeminiOperation.AUDIO_ANALYSIS).message
                                    }
                                } finally {
                                    if (audioTaskGuard.isCurrent(audioOpId)) {
                                        isAnalyzingAudio = false
                                        audioTaskJob = null
                                    }
                                }
                            }
    }

    fun confirmLiveVoicePrivacy() {
        savePrivacyNoticeChoice()
        showLiveVoicePrivacyDialog = false
        liveVoiceError = null
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                shouldStartLiveVoiceSession = true
                            } else {
                                liveVoicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
    }

    fun confirmLiveTranscriptionPrivacy() {
        savePrivacyNoticeChoice()
        showLivePrivacyDialog = false
        liveTranscriptionError = null
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                shouldStartLiveSession = true
                            } else {
                                microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
    }

    fun confirmTtsPrivacy() {
        if (isBranchOrCompactionBusy) return
        savePrivacyNoticeChoice()
        showTtsPrivacyDialog = false
        val message = pendingTtsMessage ?: return
        if (!canStartTtsPlayback(
                hasAccount = selectedAccountId != null,
                isSending = isSending,
                isPreparingSend = isPreparingSend,
                isTranscribing = isTranscribing,
                isAnalyzingAudio = isAnalyzingAudio,
                isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting
            )
        ) return
        val accountId = selectedAccountId ?: return
        pendingTtsMessage = null
        stopTtsPlayback()
        val ttsOpId = ttsGuard.begin()
        ttsLoadingMessageId = message.id
        ttsError = null
        ttsJob = scope.launch {
                                try {
                                    // Validate locally before selecting an account or recording usage.
                                    GeminiTtsClient.validatedText(message.content)
                                    val (audio, _) = runPooledApiRequestWithUsage(
                                        pool = smartApiPool,
                                        accounts = accounts,
                                        preferredAccountId = accountId,
                                        modelId = GeminiTtsClient.MODEL_ID,
                                        accountRepository = accountRepository,
                                        usageTracker = usageTracker
                                    ) { requestKey, onRequest, onTokenUsage ->
                                        ttsClient.synthesize(
                                            apiKey = requestKey,
                                            text = message.content,
                                            voice = ttsVoice,
                                            onRequestAccepted = onRequest,
                                            onTokenUsage = onTokenUsage
                                        )
                                    }
                                    ttsPlayer.play(
                                        wavBytes = audio,
                                        onStarted = {
                                            if (ttsGuard.isCurrent(ttsOpId)) {
                                                ttsLoadingMessageId = null
                                                ttsPlayingMessageId = message.id
                                            }
                                        },
                                        onCompleted = {
                                            if (ttsGuard.isCurrent(ttsOpId)) {
                                                ttsPlayingMessageId = null
                                                ttsLoadingMessageId = null
                                            }
                                        },
                                        onError = { error ->
                                            if (ttsGuard.isCurrent(ttsOpId)) {
                                                ttsPlayingMessageId = null
                                                ttsLoadingMessageId = null
                                                ttsError = error.message ?: "Audio playback failed"
                                            }
                                        }
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    if (ttsGuard.isCurrent(ttsOpId)) {
                                        ttsLoadingMessageId = null
                                        ttsPlayingMessageId = null
                                        ttsError = explainGeminiErrorDetails(error, GeminiOperation.TTS).message
                                    }
                                } finally {
                                    // Request keys are cleared by the Smart API Pool after each attempt.
                                }
                            }
    }


    fun startRegenerating(userMessage: MessageEntity) {
        generationOwner.clearPendingSwarmRetry(userMessage.conversationId)
        val accountId = selectedAccountId ?: return
        if (isSending || isPreparingSend || isForking || selectedConversationId != userMessage.conversationId) return
        val modelId = selectedModelId
        val settings = userMessage.generationSettingsJson?.let { ModelSettingsCodec.decode(modelId, it) }
            ?: currentModelSettings ?: ModelCapabilityRegistry.defaultSettings(modelId)
        generationOwner.launchPreparation { prepRunId ->
            try {
                val removed = localData.deleteMessagesAfter(userMessage.id)
                reconcileContextCheckpointAfterMutation(userMessage.conversationId, editedMessageId = null)
                if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                val stillReferencedNames = localData.observeMessages(userMessage.conversationId).first().flatMap { stored ->
                    stored.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                }.map { it.fileName }.toSet()
                val orphanedImages = removed.flatMap { stored ->
                    stored.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                }.filterNot { it.fileName in stillReferencedNames }
                imageStore.delete(orphanedImages.distinctBy { it.fileName })
                val stillReferencedDocumentNames = localData.observeMessages(userMessage.conversationId).first()
                    .flatMap { stored -> stored.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty() }
                    .map { it.fileName }.toSet()
                val orphanedDocuments = removed.flatMap { stored ->
                    stored.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty()
                }.filterNot { it.fileName in stillReferencedDocumentNames }
                documentStore.delete(orphanedDocuments.distinctBy { it.fileName })
                if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                val retry = RetryContext(
                    conversationId = userMessage.conversationId,
                    accountId = accountId,
                    modelId = modelId,
                    message = userMessage.content,
                    settings = settings,
                    attachmentsJson = userMessage.attachmentsJson,
                    featureFlags = effectiveFeatureFlags
                )
                retryContext = retry
                errorText = null
                if (!generationOwner.isCurrentRun(prepRunId)) return@launchPreparation
                startStreaming(retry, retry = false, existingMessage = true, expectedRunId = prepRunId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generationOwner.isCurrentRun(prepRunId)) {
                    errorText = error.message ?: "Unable to regenerate this response."
                }
            }
        }
    }

    fun retryInterruptedMessage(userMessage: MessageEntity) {
        val accountId = selectedAccountId ?: return
        if (isSending || isSwarmRunning || selectedConversationId != userMessage.conversationId) return
        val modelId = userMessage.modelId
            ?.takeIf { ModelCapabilityRegistry.find(it) != null }
            ?: selectedModelId
        val retry = RetryContext(
            conversationId = userMessage.conversationId,
            accountId = accountId,
            modelId = modelId,
            message = userMessage.content,
            settings = ModelSettingsCodec.decode(modelId, userMessage.generationSettingsJson),
            attachmentsJson = userMessage.attachmentsJson,
            featureFlags = effectiveFeatureFlags
        )
        retryContext = retry
        errorText = null
        startStreaming(retry, retry = true)
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        MyAiTheme {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = ZunoDesignTokens.DrawerScrim,
                gesturesEnabled = !isSending && !isPreparingSend && !isForking && !isBranchOrCompactionBusy && !isTranscribing && !isAnalyzingAudio && liveVoiceSession == null && !isLiveVoiceConnecting,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        drawerContentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        ChatHistoryDrawerContent(
                            conversations = conversationList,
                            selectedConversationId = selectedConversationId,
                            searchQuery = conversationSearchQuery,
                            onSearchQueryChange = { conversationSearchQuery = it },
                            onNewChat = {
                                if (isSwarmRunning) Toast.makeText(context, "Stop the active Swarm run first.", Toast.LENGTH_SHORT).show()
                                else startNewChat(closeDrawer = true)
                            },
                            onImportBackup = {
                                if (isBackupAllowed()) {
                                    importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                }
                            },
                            onExportAll = {
                                if (isBackupAllowed()) {
                                    exportBackupLauncher.launch("ZUNO-Backup${ChatBackupArchive.FILE_SUFFIX}")
                                }
                            },
                            onSelect = { id ->
                                if (isSwarmRunning) {
                                    Toast.makeText(context, "Stop the active Swarm run first.", Toast.LENGTH_SHORT).show()
                                    return@ChatHistoryDrawerContent
                                }
                                val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                                val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                                scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                                draft = ""
                                selectedImages = emptyList<StoredGeminiImage>()
                                selectedDocuments = emptyList<StoredGeminiDocument>()
                                editingMessageId = null
                                editingOriginalImageNames = emptySet()
                                editingOriginalDocumentNames = emptySet()
                                generationOwner.clearRetryContext()
                                errorText = null
                                inChatSearchOpen = false
                                inChatSearchQuery = ""
                                activeSearchMatchIndex = 0
                                pendingJumpMessageId = null
                                highlightedMessageId = null
                                restoreConversationModel(id)
                                selectedConversationId = id
                                scope.launch { drawerState.close() }
                            },
                            onRename = { id ->
                                conversationActionId = id
                                renameConversationDraft = conversationList.firstOrNull { it.id == id }?.title.orEmpty()
                                showRenameConversationDialog = true
                                scope.launch { drawerState.close() }
                            },
                            onExport = { id ->
                                if (isBackupAllowed()) {
                                    exportConversationId = id
                                    val title = conversationList.firstOrNull { it.id == id }?.title.orEmpty()
                                    val safeName = title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifBlank { "conversation" }
                                    exportConversationLauncher.launch("$safeName${ChatBackupArchive.FILE_SUFFIX}")
                                }
                            },
                            onDelete = { id ->
                                if (isSwarmRunning) {
                                    Toast.makeText(context, "Stop the active Swarm run first.", Toast.LENGTH_SHORT).show()
                                    return@ChatHistoryDrawerContent
                                }
                                conversationActionId = id
                                showDeleteConversationDialog = true
                                scope.launch { drawerState.close() }
                            },
                            messageSearchHits = globalMessageSearchHits,
                            isSearchingMessages = isSearchingGlobalMessages,
                            onSelectMessageHit = { convId, msgId ->
                                if (isSwarmRunning) {
                                    Toast.makeText(context, "Stop the active Swarm run first.", Toast.LENGTH_SHORT).show()
                                    return@ChatHistoryDrawerContent
                                }
                                val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                                val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                                scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                                draft = ""
                                selectedImages = emptyList<StoredGeminiImage>()
                                selectedDocuments = emptyList<StoredGeminiDocument>()
                                editingMessageId = null
                                editingOriginalImageNames = emptySet()
                                editingOriginalDocumentNames = emptySet()
                                generationOwner.clearRetryContext()
                                errorText = null
                                inChatSearchOpen = false
                                inChatSearchQuery = ""
                                activeSearchMatchIndex = 0
                                pendingJumpMessageId = msgId
                                highlightedMessageId = msgId
                                restoreConversationModel(convId)
                                selectedConversationId = convId
                                scope.launch { drawerState.close() }
                            },
                            backupActionsEnabled = canRunBackup,
                            onExportMarkdown = { convId ->
                                if (!markdownExportLoading) {
                                    val conversation = conversationList.firstOrNull { it.id == convId }
                                    if (conversation == null) {
                                        Toast.makeText(context, "Conversation no longer exists.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        markdownExportLoading = true
                                        scope.launch {
                                            try {
                                                val snapshot = withContext(Dispatchers.IO) {
                                                    val storedMessages = localData.observeMessages(convId).first()
                                                    val traces = swarmBlackBoxStore.loadTracesForConversation(convId)
                                                    val attachmentLabels = storedMessages.mapNotNull { item ->
                                                        val json = item.attachmentsJson?.takeIf { it.isNotBlank() }
                                                            ?: return@mapNotNull null
                                                        val imageNames = runCatching {
                                                            imageStore.decodeMetadata(json).map { it.displayName }
                                                        }.getOrDefault(emptyList<String>())
                                                        val documentNames = runCatching {
                                                            GeminiDocumentAttachmentStore.decodeDocumentMetadata(json).map { it.displayName }
                                                        }.getOrDefault(emptyList<String>())
                                                        val labels = (imageNames + documentNames).distinct()
                                                        if (labels.isEmpty()) null else item.id to labels
                                                    }.toMap()
                                                    Triple(storedMessages, traces, attachmentLabels)
                                                }
                                                val tracesByMessageId = snapshot.second.mapNotNull { trace ->
                                                    trace.messageId?.let { messageId -> messageId to trace }
                                                }.toMap()
                                                val markdownWithoutTrace = formatConversationToMarkdown(
                                                    conversation, snapshot.first, tracesByMessageId,
                                                    snapshot.third, includeTraces = false
                                                )
                                                val markdownWithTrace = formatConversationToMarkdown(
                                                    conversation, snapshot.first, tracesByMessageId,
                                                    snapshot.third, includeTraces = true
                                                )
                                                drawerState.close()
                                                pendingMarkdownExport = PendingMarkdownExport(
                                                    fileName = buildSafeMarkdownFileName(conversation.title),
                                                    subtitle = "${snapshot.first.size} messages · ${snapshot.second.size} saved trace(s)",
                                                    markdownWithoutTrace = markdownWithoutTrace,
                                                    markdownWithTrace = markdownWithTrace,
                                                    hasTrace = snapshot.second.isNotEmpty(),
                                                    traceCount = snapshot.second.size
                                                )
                                            } catch (error: Exception) {
                                                Toast.makeText(context, error.message ?: "Unable to prepare Markdown export.", Toast.LENGTH_LONG).show()
                                            } finally {
                                                markdownExportLoading = false
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            ) {
            BackHandler(enabled = true) {
                when {
                    drawerState.isOpen -> scope.launch { drawerState.close() }
                    showSettings -> requestCloseSettings()
                    else -> context.findActivity()?.moveTaskToBack(true)
                }
            }
            Scaffold(modifier = Modifier.imePadding()) { innerPadding ->
                Box(Modifier.fillMaxSize()) {
                if (showSettings) {
                    SettingsScreen(
                        modifier = Modifier.fillMaxSize().padding(innerPadding)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        accounts = accounts,
                        selectedAccountId = selectedAccountId,
                        smartApiPoolEnabled = smartApiPoolEnabled,
                        poolHealthAccounts = poolHealthAccounts,
                        poolHealthNowMillis = poolHealthNowMillis,
                        poolUsageSummary = poolUsageSummary,
                        onResetAccountCooldowns = { targetAccountId ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    smartApiPool.clearCooldowns(targetAccountId)
                                }
                                poolHealthRefreshTrigger++
                            }
                        },
                        autoCompactEnabled = autoCompactEnabled,
                        onAutoCompactEnabledChange = { enabled ->
                            autoCompactEnabled = enabled
                            conversationPreferences.edit().putBoolean("auto_compact_enabled", enabled).apply()
                        },
                        contextWorkingCeiling = contextWorkingCeiling,
                        onContextWorkingCeilingChange = { ceiling ->
                            val safe = sanitizeWorkingCeiling(ceiling)
                            contextWorkingCeiling = safe
                            conversationPreferences.edit().putInt("context_working_ceiling", safe).apply()
                        },
                        onResetAllAccountCooldowns = {
                            scope.launch {
                                val resetCount = withContext(Dispatchers.IO) {
                                    smartApiPool.clearAllCooldowns(accounts.map { it.id })
                                }
                                poolHealthRefreshTrigger++
                                val message = if (resetCount > 0) {
                                    "Reset cooldowns for $resetCount account${if (resetCount == 1) "" else "s"}."
                                } else {
                                    "No active cooldowns to reset."
                                }

                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modelSettingsErrorText = modelSettingsErrorText,
                        onDismissModelSettingsError = { modelSettingsErrorText = null },
                        onSmartApiPoolEnabledChange = { enabled ->
                            smartApiPool.setEnabled(enabled)
                            smartApiPoolEnabled = enabled
                        },
                        onAccountSelected = {
                            selectedAccountId = it
                            conversationPreferences.edit().putString("selected_account_id", it).apply()
                        },
                        onAddAccount = { addAccountDialogState = addAccountDialogState.open() },
                        onUpdateAccountKey = {
                            selectedAccountId?.let { accountId ->
                                apiKeyUpdateAccountId = accountId
                                updateApiKeyDialogState = updateApiKeyDialogState.open()
                            }
                        },
                        onDeleteAccount = {
                            accountToDelete = accounts.firstOrNull { it.id == selectedAccountId }
                            deleteApiAccountError = null
                        },
                        capability = selectedCapability,
                        usageSnapshot = selectedUsageSnapshot,
                        thinkingLevel = thinkingLevel,
                        onThinkingLevelChange = { thinkingLevel = it },
                        maxOutputTokens = maxOutputTokensText,
                        onMaxOutputTokensChange = { maxOutputTokensText = it },
                        temperature = temperatureText,
                        onTemperatureChange = { temperatureText = it },
                        topP = topPText,
                        onTopPChange = { topPText = it },
                        topK = topKText,
                        onTopKChange = { topKText = it },
                        systemInstruction = systemInstructionText,
                        onSystemInstructionChange = { systemInstructionText = it },
                        stopSequences = stopSequencesText,
                        onStopSequencesChange = { stopSequencesText = it },
                        seed = seedText,
                        onSeedChange = { seedText = it },
                        presencePenalty = presencePenaltyText,
                        onPresencePenaltyChange = { presencePenaltyText = it },
                        frequencyPenalty = frequencyPenaltyText,
                        onFrequencyPenaltyChange = { frequencyPenaltyText = it },
                        thinkingBudget = thinkingBudgetText,
                        onThinkingBudgetChange = { thinkingBudgetText = it },
                        creativity = creativity,
                        onCreativityChange = { creativity = it },
                        safetySettings = safetySettings,
                        onSafetySettingsChange = { safetySettings = it },
                        hasUnsavedModelChanges = hasUnsavedModelChanges,
                        onSaveModelSettings = { saveModelSettingsDraft(it) },
                        onResetModelSettings = {
                            modelSettingsErrorText = null
                            scope.launch {
                                try {
                                    localData.resetModelSettings(selectedModelId)
                                    val defaults = ModelCapabilityRegistry.defaultSettings(selectedModelId)
                                    thinkingLevel = defaults.thinkingLevel
                                    maxOutputTokensText = defaults.maxOutputTokens.toString()
                                    temperatureText = defaults.temperature?.toString().orEmpty()
                                    topPText = defaults.topP?.toString().orEmpty()
                                    topKText = defaults.topK?.toString().orEmpty()
                                    systemInstructionText = defaults.systemInstruction
                                    stopSequencesText = defaults.stopSequences.joinToString("\n")
                                    seedText = defaults.seed?.toString().orEmpty()
                                    presencePenaltyText = defaults.presencePenalty?.toString().orEmpty()
                                    frequencyPenaltyText = defaults.frequencyPenalty?.toString().orEmpty()
                                    thinkingBudgetText = defaults.thinkingBudget?.toString().orEmpty()
                                    includeThoughts = defaults.includeThoughts
                                    creativity = defaults.creativity
                                    safetySettings = defaults.safetySettings
                                    Toast.makeText(context, "Model settings reset to defaults.", Toast.LENGTH_SHORT).show()
                                } catch (error: Exception) {
                                    modelSettingsErrorText = error.message?.takeIf { it.isNotBlank() }
                                        ?: "Unable to reset model settings"
                                }
                            }
                        },
                        onBack = { requestCloseSettings() },
                        isBusy = isSending || isPreparingSend || isTranscribing || isAnalyzingAudio ||
                            liveSession != null || liveVoiceSession != null || isLiveConnecting || isLiveVoiceConnecting,
                        memories = memories,
                        memoryEnabled = memoryEnabled,
                        onMemoryEnabledChange = { enabled ->
                            memoryEnabled = enabled
                            conversationPreferences.edit().putBoolean("memory_enabled", enabled).apply()
                        },
                        suggestionsEnabled = memorySuggestionsEnabled,
                        onSuggestionsEnabledChange = { enabled ->
                            memorySuggestionsEnabled = enabled
                            conversationPreferences.edit().putBoolean("memory_suggestions_enabled", enabled).apply()
                        },
                        memoryStatus = memoryStatus,
                        onAddMemory = { title, content -> scope.launch { runCatching { localData.addMemory(title, content) }.onFailure { memoryStatus = it.message } } },
                        onUpdateMemory = { id, title, content -> scope.launch { runCatching { localData.updateMemory(id, title, content) }.onFailure { memoryStatus = it.message } } },
                        onDeleteMemory = { id -> scope.launch { localData.deleteMemory(id) } },
                        onAcceptMemory = { id -> scope.launch { localData.acceptMemorySuggestion(id) } },
                        onRejectMemory = { id -> scope.launch { localData.deleteMemory(id) } },
                        onClearMemories = { scope.launch { localData.deleteAllMemories(); memoryStatus = "All memories deleted." } },
                        compactUserMessages = compactUserMessages,
                        onCompactUserMessagesChange = { enabled ->
                            compactUserMessages = enabled
                            conversationPreferences.edit().putBoolean("compact_user_messages", enabled).apply()
                        },
                        ttsVoice = ttsVoice,
                        onTtsVoiceChange = { chosen ->
                            val resolved = GeminiTtsClient.resolveVoice(chosen)
                            stopSettingsTtsPreview()
                            ttsPreviewError = null
                            ttsVoice = resolved
                            conversationPreferences.edit().putString("tts_voice", resolved).apply()
                        },
                        initialTab = settingsInitialTab,
                        isTtsPreviewLoading = isTtsPreviewLoading,
                        isTtsPreviewPlaying = isTtsPreviewPlaying,
                        canPreviewTtsVoice = selectedAccountId != null && !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveVoiceSession == null && !isLiveVoiceConnecting && liveSession == null && !isLiveConnecting,
                        onToggleTtsVoicePreview = { toggleSettingsTtsPreview() },
                        ttsPreviewError = ttsPreviewError,
                        privacyNoticesSuppressed = privacyNoticePreference.suppressNotices,
                        onRestorePrivacyNotices = {
                            privacyNoticePreference = privacyNoticePreference.restore()
                            conversationPreferences.edit().putBoolean(PrivacyNoticePreferenceState.KEY, false).apply()
                            Toast.makeText(context, "Privacy notices restored.", Toast.LENGTH_SHORT).show()
                        }
                    )
                    if (showDiscardModelChangesDialog) {
                        ZunoAlertDialog(
                            onDismissRequest = { showDiscardModelChangesDialog = false },
                            title = "Discard unsaved model changes?",
                            icon = Icons.Rounded.EditNote,
                            isDestructive = true,
                            text = {
                                Text("You have unsaved changes for ${selectedCapability.displayName}. Save them before leaving or discard them?")
                            },
                            dismissButton = {
                                ZunoDialogCancelButton(text = "Cancel", onClick = { showDiscardModelChangesDialog = false })
                            },
                            confirmButton = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = {
                                            discardUnsavedModelChanges()
                                            showDiscardModelChangesDialog = false
                                            stopSettingsTtsPreview()
                                            showSettings = false
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFF87171))
                                    ) { Text("Discard") }
                                    ZunoDialogPrimaryButton(
                                        text = "Save",
                                        enabled = isModelSettingsDraftValid(selectedCapability, thinkingLevel, maxOutputTokensText, thinkingBudgetText),
                                        onClick = {
                                            val built = buildModelGenerationSettingsFromDraft(
                                                selectedCapability, thinkingLevel, maxOutputTokensText, thinkingBudgetText,
                                                systemInstructionText, creativity, safetySettings
                                            )
                                            if (built != null) {
                                                showDiscardModelChangesDialog = false
                                                saveModelSettingsDraft(built, closeSettingsOnSuccess = true)
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
 else {
                    Column(
                        modifier = Modifier.fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val hasAgentDocuments = agentAttachedDocuments.isNotEmpty()
                        val effectiveAgentRecipe = if (hasAgentDocuments) SwarmRecipe.MAP_REDUCE else swarmConfig.recipe
                        val activeMapReducePlan = remember(agentAttachedDocuments, swarmConfig.preset, swarmReadyKeysCount, swarmConfig.maxCallsPerRun, swarmConfig.manualConcurrencyCap) {
                            if (agentAttachedDocuments.isEmpty()) null else planMapReduceExecution(
                                documents = agentAttachedDocuments, preset = swarmConfig.preset,
                                readyKeyCount = swarmReadyKeysCount, maxCallsPerRun = swarmConfig.maxCallsPerRun,
                                manualConcurrencyCap = swarmConfig.manualConcurrencyCap
                            )
                        }
                        val preFlight = estimatePreFlightSwarm(
                            recipe = effectiveAgentRecipe, readyKeyCount = swarmReadyKeysCount, preset = swarmConfig.preset,
                            manualConcurrencyCap = swarmConfig.manualConcurrencyCap, maxCallsPerRun = swarmConfig.maxCallsPerRun,
                            customSquad = if (effectiveAgentRecipe == SwarmRecipe.CUSTOM_SQUAD) activeCustomSquad else null,
                            attachedDocuments = agentAttachedDocuments
                        )
                        ChatTopBar(
                            selectedModelId = selectedModelId,
                            modelMenuExpanded = modelMenuExpanded,
                            onModelMenuExpandedChange = {
                                modelMenuExpanded = it
                                isHomeModelMenuExpanded = it
                            },
                            onSelectModel = { newModelId ->
                                selectedModelId = newModelId
                                modelMenuExpanded = false
                                selectedConversationId?.let { activeConversationId ->
                                    scope.launch {
                                        runCatching {
                                            localData.updateConversationModel(activeConversationId, newModelId)
                                        }
                                    }
                                }
                            },
                            accountStatus = if (accountHydration.shouldShowNoApiKeyWarning) "No API account configured" else "Ready to chat",
                            isStreaming = isSending,
                            isSwarmRunning = isSwarmRunning,
                            swarmPreset = swarmConfig.preset,
                            onSelectSwarmPreset = { newPreset ->
                                val updated = swarmConfig.copy(preset = newPreset)
                                swarmConfig = updated
                                scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
                            },
                            swarmPreFlightEstimate = preFlight,
                            onPresetMenuExpandedChange = { isHomePresetMenuExpanded = it },
                            hasAccount = accountHydration.effectiveSelectedAccountId != null,
                            controlsEnabled = !isSending && !isPreparingSend && !isForking && !isBranchOrCompactionBusy && !isTranscribing && !isAnalyzingAudio && !isSwarmRunning &&
                                liveVoiceSession == null && !isLiveVoiceConnecting,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onOpenSettings = { showSettings = true },
                            showNewChatAction = shouldShowTopBarNewChatAction(messageCount = messages.size, streamingText = streamingText, isSending = isSending, isSwarmRunning = isSwarmRunning),
                            onNewChat = { startNewChat(closeDrawer = false) },
                            showInChatSearchAction = messages.isNotEmpty(),
                            inChatSearchActive = inChatSearchOpen,
                            showNoAccountWarning = accountHydration.shouldShowNoApiKeyWarning,
                            isAgentWorld = workspaceWorld == WorkspaceWorld.AGENT,
                            onToggleInChatSearch = {
                                if (inChatSearchOpen) {
                                    inChatSearchOpen = false
                                    inChatSearchQuery = ""
                                    activeSearchMatchIndex = 0
                                } else {
                                    inChatSearchOpen = true
                                    highlightedMessageId = null
                                }
                            }
                        )

                        if (inChatSearchOpen) {
                            InChatSearchBar(
                                query = inChatSearchQuery,
                                onQueryChange = { inChatSearchQuery = it; activeSearchMatchIndex = 0 },
                                matchCount = inChatMatchIds.size,
                                activeMatchIndex = safeActiveMatchIndex.coerceAtLeast(0),
                                onPrevious = { activeSearchMatchIndex = stepSearchMatchIndex(safeActiveMatchIndex, inChatMatchIds.size, -1) },
                                onNext = { activeSearchMatchIndex = stepSearchMatchIndex(safeActiveMatchIndex, inChatMatchIds.size, 1) },
                                onClose = { inChatSearchOpen = false; inChatSearchQuery = ""; activeSearchMatchIndex = 0 }
                            )
                        }

                        backupStatus?.let { status ->
                            val isSuccess = status.contains("successfully", ignoreCase = true)
                            ZunoStatusBanner(
                                message = status,
                                tone = if (isSuccess) ZunoBannerTone.SUCCESS else ZunoBannerTone.ERROR,
                                onDismiss = { backupStatus = null }
                            )
                        }

                        if (accountHydration.shouldShowNoAccountPrompt) {
                            NoApiAccountCard(enabled = !isSending, onOpenSettings = { showSettings = true })
                        }
                        if (!isSending && !isPreparingSend && !isSwarmRunning &&
                            liveVoiceSession == null && !isLiveVoiceConnecting &&
                            pendingSwarmPartial?.conversationId != selectedConversationId &&
                            interruptedUserMessage != null &&
                            retryContext?.conversationId != interruptedUserMessage.conversationId
                        ) {
                            val interrupted = interruptedUserMessage
                            val matchingSwarmRetry = pendingSwarmRetry?.takeIf {
                                it.conversationId == interrupted.conversationId && it.userMessageId == interrupted.id
                            }
                            if (matchingSwarmRetry != null) {
                                InterruptedResponseCard(
                                    enabled = swarmReadyKeysCount > 0 && !isSending && !isSwarmRunning,
                                    subtitle = if (matchingSwarmRetry.attachedDocuments.isNotEmpty()) {
                                        "The Agent Map-Reduce run was interrupted. Retry with your attached documents without duplicating the message."
                                    } else {
                                        "The Agent Swarm run was interrupted. Retry without duplicating the message."
                                    },
                                    onRetry = {
                                        generationOwner.retryFailedSwarmRun(
                                            accountsOverride = accounts,
                                            preferredAccountIdOverride = selectedAccountId,
                                            onBackgroundServiceStart = { SwarmForegroundService.startSafely(appContext) }
                                        )
                                    }
                                )
                            } else {
                                InterruptedResponseCard(
                                    enabled = selectedAccountId != null && !isSending && !isSwarmRunning,
                                    onRetry = { retryInterruptedMessage(interrupted) }
                                )
                            }
                        }

                        val showStreaming = streamingText.isNotEmpty() || isSending
                        val totalChatItems = chatTotalLazyItemCount(messages.size, showWelcome, showStreaming, hasCompactionDivider = hasCompactionDivider)
                        val bottomChatItemIndex = resolveChatBottomItemIndex(
                            messages.size, showWelcome, showStreaming, hasCompactionDivider = hasCompactionDivider
                        )
                        escalateTargetMessageId?.let { targetId ->
                            val targetTrace = conversationSwarmTraces[targetId]
                            val targetReplyAgentLabel = targetTrace?.let {
                                formatSwarmRecipeDisplayLabel(it.recipe, it.customSquadName)
                            }
                            val defaultRecipe = if (targetTrace?.recipe == SwarmRecipe.WAR_ROOM) {
                                SwarmRecipe.DEEP_RESEARCH
                            } else SwarmRecipe.WAR_ROOM
                            val preview = buildEscalationPayload(messages, targetId, defaultRecipe)
                            EscalateToAgentSheet(
                                targetMessageId = targetId,
                                targetQuestionPreview = preview?.targetQuestionPreview.orEmpty(),
                                targetReplyPreview = preview?.targetReplyPreview.orEmpty(),
                                priorTurnsCount = preview?.priorContextTurns?.size ?: 0,
                                defaultRecipe = defaultRecipe,
                                canLaunch = canLaunchSwarmNow && swarmReadyKeysCount > 0,
                                availableCustomSquads = customSquads,
                                defaultCustomSquadId = activeCustomSquad.id,
                                targetReplyFullText = preview?.targetReplyFullText.orEmpty(),
                                targetReplyAgentLabel = targetReplyAgentLabel,
                                readyKeysCount = swarmReadyKeysCount,
                                onDismiss = { escalateTargetMessageId = null },
                                onLaunch = { chosenRecipe, focusNote, chosenSquad ->
                                    val effectiveSquad = if (chosenRecipe == SwarmRecipe.CUSTOM_SQUAD) {
                                        chosenSquad ?: activeCustomSquad
                                    } else null
                                    val payload = buildEscalationPayload(
                                        messages, targetId, chosenRecipe, focusNote, customSquad = effectiveSquad
                                    )
                                    if (payload == null) {
                                        escalateTargetMessageId = null
                                        Toast.makeText(context, "The selected assistant reply is no longer available.", Toast.LENGTH_SHORT).show()
                                    } else if (swarmReadyKeysCount <= 0) {
                                        Toast.makeText(context, "No ready API keys available for Agent Swarm.", Toast.LENGTH_SHORT).show()
                                    } else if (!canLaunchSwarmNow) {
                                        Toast.makeText(context, "Agent Swarm is currently unavailable.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        escalateTargetMessageId = null
                                        generationOwner.startSwarmRun(
                                            conversationId = selectedConversationId,
                                            query = payload.engineQuery,
                                            config = swarmConfig.copy(
                                                recipe = chosenRecipe,
                                                selectedCustomSquadId = effectiveSquad?.id ?: swarmConfig.selectedCustomSquadId
                                            ),
                                            accounts = accounts,
                                            preferredAccountId = selectedAccountId,
                                            activeChatModelId = selectedModelId,
                                            recentChatTurns = payload.priorContextTurns,
                                            chatSystemInstruction = currentModelSettings?.systemInstruction.orEmpty(),
                                            chatSafetySettings = currentModelSettings?.safetySettings.orEmpty(),
                                            customAgentSafetySettings = customAgentSafetySettings,
                                            onConversationCreated = { newId -> selectedConversationId = newId },
                                            persistedUserContent = payload.persistedUserContent,
                                            customSquad = effectiveSquad,
                                            persistedUserGenerationSettingsJson =
                                                encodeUserEscalationMetadata(payload.escalationMetadata),
                                            onBackgroundServiceStart = { SwarmForegroundService.startSafely(appContext) }
                                        )
                                        autoFollowStreaming = true
                                        bottomChatItemIndex?.let { index ->
                                            scope.launch { scrollChatToBottom(listState, index, animate = true) }
                                        }
                                    }
                                }
                            )
                        }
                        pendingMarkdownExport?.let { export ->
                            MarkdownExportSheet(
                                fileName = export.fileName,
                                subtitle = export.subtitle,
                                hasTrace = export.hasTrace,
                                traceCount = export.traceCount,
                                onDismiss = { pendingMarkdownExport = null },
                                onSaveFile = { includeTrace ->
                                    pendingMarkdownSaveContent = if (includeTrace) export.markdownWithTrace else export.markdownWithoutTrace
                                    pendingMarkdownExport = null
                                    markdownExportLauncher.launch(export.fileName)
                                },
                                onShareFile = { includeTrace ->
                                    if (!markdownExportLoading) {
                                        markdownExportLoading = true
                                        val content = if (includeTrace) export.markdownWithTrace else export.markdownWithoutTrace
                                        scope.launch {
                                            runCatching {
                                                val uri = withContext(Dispatchers.IO) {
                                                    writeMarkdownFileToCache(context.applicationContext, export.fileName, content)
                                                }
                                                launchShareMarkdownIntent(context, export.fileName, uri)
                                            }.onFailure { error ->
                                                Toast.makeText(context, error.message ?: "Unable to share Markdown file.", Toast.LENGTH_LONG).show()
                                            }
                                            markdownExportLoading = false
                                        }
                                    }
                                }
                            )
                        }
                        val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
                        val jumpOverflowThresholdPx = with(LocalDensity.current) { 56.dp.roundToPx() }
                        val showJumpToBottom by remember(totalChatItems, jumpOverflowThresholdPx) {
                            derivedStateOf {
                                val info = listState.layoutInfo
                                val lastVisible = info.visibleItemsInfo.lastOrNull()
                                val overflowPx = if (lastVisible != null) {
                                    (lastVisible.offset + lastVisible.size - info.viewportEndOffset +
                                        info.afterContentPadding).coerceAtLeast(0)
                                } else 0
                                shouldShowJumpToBottomButton(
                                    totalItemCount = totalChatItems,
                                    canScrollForward = listState.canScrollForward,
                                    lastVisibleItemIndex = lastVisible?.index,
                                    lastItemOverflowPx = overflowPx,
                                    minOverflowPx = jumpOverflowThresholdPx
                                )
                            }
                        }
                        val latestIsUserDragging by rememberUpdatedState(isUserDragging)
                        val latestShowJumpToBottom by rememberUpdatedState(showJumpToBottom)
                        LaunchedEffect(isSending) {
                            if (isSending) autoFollowStreaming = true
                        }
                        LaunchedEffect(listState, selectedConversationId) {
                            snapshotFlow {
                                Triple(latestIsUserDragging, listState.isScrollInProgress, latestShowJumpToBottom)
                            }.distinctUntilChanged().collect { (dragging, scrolling, awayFromBottom) ->
                                autoFollowStreaming = nextAutoFollowAfterScrollEvent(
                                    currentAutoFollow = autoFollowStreaming,
                                    isUserDragging = dragging,
                                    isScrollInProgress = scrolling,
                                    isAwayFromBottom = awayFromBottom
                                )
                            }
                        }

                        val previousUserMessages = remember(messages) {
                            previousUserMessagesByMessageId(messages)
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                state = listState,
                                contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (showWelcome) {
                                    item(key = "zuno-welcome", contentType = "welcome") {
                                        val isLiveVoiceHeroActive = liveVoiceSession != null || isLiveVoiceConnecting
                                        val effectiveLiveVoiceHeroStatus = if (isLiveVoiceConnecting && liveVoiceSession == null) VoiceStatus.CONNECTING else liveVoiceStatus
                                        ChatWelcomeEmptyState(
                                            modifier = Modifier.fillParentMaxSize(),
                                            isLiveVoiceActive = isLiveVoiceHeroActive,
                                            liveVoiceStatus = effectiveLiveVoiceHeroStatus,
                                            canStartLiveVoice = !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && ttsLoadingMessageId == null && ttsPlayingMessageId == null && liveSession == null && !isLiveConnecting && liveVoiceSession == null && !isLiveVoiceConnecting && selectedAccountId != null,
                                            canUseAudioToText = !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting,
                                            supportsUrlContext = selectedCapability.supportsUrlContext,
                                            canAddImage = selectedCapability.inputTypes.contains("image") && !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting && selectedImages.size < GeminiGenerateContentClient.MAX_IMAGES_PER_REQUEST,
                                            onStartLiveVoice = { composerToolsExpanded = false; if (privacyNoticePreference.suppressNotices) confirmLiveVoicePrivacy() else showLiveVoicePrivacyDialog = true },
                                            onAudioToText = { composerToolsExpanded = false; audioPicker.launch(arrayOf("audio/*")) },
                                            onAnalyzeUrl = { if (!effectiveFeatureFlags.urlContextEnabled) urlContextEnabled = true },
                                            onAddImage = { composerToolsExpanded = false; imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")) },
                                            isAgentWorld = workspaceWorld == WorkspaceWorld.AGENT,
                                            activeAgentRecipe = effectiveAgentRecipe,
                                            activeCustomSquad = activeCustomSquad
                                        )
                                    }
                                }
                                messages.forEachIndexed { index, message ->
                                    item(
                                        key = message.id,
                                        contentType = if (message.role == "user") "user-message" else "assistant-message"
                                    ) {
                                    val previousUserMessage = previousUserMessages[message.id]
                                    MessageBubble(
                                        message = message,
                                        imageStore = imageStore,
                                        canSpeak = message.role != "user" && selectedAccountId != null && !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveVoiceSession == null,
                                        isGeneratingSpeech = ttsLoadingMessageId == message.id,
                                        isPlayingSpeech = ttsPlayingMessageId == message.id,
                                        canEdit = message.role == "user" && !isSending && !isSwarmRunning && !isForking && !isBranchOrCompactionBusy && selectedAccountId != null &&
                                            !isTranscribing && !isAnalyzingAudio && liveVoiceSession == null && !isLiveVoiceConnecting,
                                        canRegenerate = message.role != "user" && previousUserMessage != null &&
                                            !isSending && !isSwarmRunning && !isForking && !isBranchOrCompactionBusy && selectedAccountId != null && !isTranscribing && !isAnalyzingAudio &&
                                            liveVoiceSession == null && !isLiveVoiceConnecting,
                                        onCopy = { copiedText ->
                                            clipboardManager.setText(AnnotatedString(copiedText))
                                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                        },
                                        onEdit = {
                                            val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                                            val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                                            scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                                            val originalImages = message.attachmentsJson?.let(imageStore::decodeMetadata).orEmpty()
                                            val originalDocuments = message.attachmentsJson?.let(GeminiDocumentAttachmentStore::decodeDocumentMetadata).orEmpty()
                                            generationOwner.clearPendingSwarmRetry(message.conversationId)
                                            editingMessageId = message.id
                                            draft = message.content
                                            selectedImages = originalImages
                                            selectedDocuments = originalDocuments
                                            editingOriginalImageNames = originalImages.map { it.fileName }.toSet()
                                            editingOriginalDocumentNames = originalDocuments.map { it.fileName }.toSet()
                                        },
                                        onRegenerate = { if (!isSwarmRunning) previousUserMessage?.let(::startRegenerating) },
                                        onShare = { sharedText ->
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, sharedText)
                                            }
                                            context.startActivity(Intent.createChooser(sendIntent, "Share message"))
                                        },
                                        onReadAloud = {
                                            pendingTtsMessage = message
                                            ttsError = null
                                            if (privacyNoticePreference.suppressNotices) confirmTtsPrivacy() else showTtsPrivacyDialog = true
                                        },
                                        onStopSpeech = { stopTtsPlayback() },
                                        compactUserMessages = compactUserMessages,
                                        canFork = canStartFork(
                                            selectedConversationId = selectedConversationId,
                                            isSending = isSending,
                                            isPreparingSend = isPreparingSend,
                                            isForking = isForking,
                                            isTranscribing = isTranscribing,
                                            isAnalyzingAudio = isAnalyzingAudio,
                                            isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
                                            backupBusy = backupBusy,
                                            isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                                            isCompacting = isBranchOrCompactionBusy,
                                             isSwarmRunning = isSwarmRunning
                                        ),
                                        onFork = { openBranchSheetForMessage(message.id, BranchSheetMode.FULL) },
                                        onOpenUrl = openSafeExternalUrl,
                                        isSearchMatch = message.id in inChatMatchIdSet,
                                        isActiveSearchMatch = message.id == activeSearchMatchMessageId || message.id == highlightedMessageId,
                                        documentStore = documentStore,
                                        highlightQuery = if (inChatSearchOpen) inChatSearchQuery else "",
                                         hasSwarmTrace = message.role != "user" && conversationSwarmTraces.containsKey(message.id),
                                         onInspectSwarm = { conversationSwarmTraces[message.id]?.let { inspectedSwarmTrace = it } },
                                        canEscalateToAgent = canLaunchSwarmNow && message.role != "user" && message.content.isNotBlank(),
                                        onEscalateToAgent = { escalateTargetMessageId = message.id },
                                        onExportMarkdown = {
                                            val title = conversationList.firstOrNull { it.id == message.conversationId }?.title
                                            val trace = conversationSwarmTraces[message.id]
                                            pendingMarkdownExport = PendingMarkdownExport(
                                                fileName = buildSafeMarkdownFileName(title),
                                                subtitle = "Single assistant message · ${message.modelId.orEmpty().ifBlank { "Chat" }}",
                                                markdownWithoutTrace = formatMessageToMarkdown(title, message, trace, includeTrace = false),
                                                markdownWithTrace = formatMessageToMarkdown(title, message, trace, includeTrace = true),
                                                hasTrace = trace != null,
                                                traceCount = if (trace == null) 0 else 1
                                            )
                                        }
                                    )
                                    }
                                    if (hasCompactionDivider && index == activeCheckpointBoundaryIndex) {
                                        item(key = "zuno-context-compaction-divider", contentType = "context-compaction-divider") {
                                            ContextCompactionDividerRow(
                                                compactedMessageCount = activeCheckpoint!!.compactedMessageCount,
                                                onClick = { showContextCheckpointSheet = true }
                                            )
                                        }
                                    }
                                }
                                if (showStreaming) {
                                    item(key = "streaming-response", contentType = "streaming-response") {
                                        StreamingBubble(
                                            text = streamingText,
                                            isStreaming = isSending,
                                            isSaved = partialSaved,
                                            grounding = generationOwner.streamingGrounding.value,
                                            onOpenUrl = openSafeExternalUrl
                                        )
                                    }
                                }
                                val showSwarmRadar = isSwarmRunning &&
                                    (swarmState.conversationId.isEmpty() || swarmState.conversationId == selectedConversationId)
                                if (showSwarmRadar) {
                                    item(key = "swarm-live-radar", contentType = "swarm-live-radar") {
                                        SwarmLiveRadarCard(
                                            state = swarmState,
                                            onSkipLane = { laneId -> generationOwner.skipSwarmLane(laneId) },
                                            onStopRun = { generationOwner.stopSwarmRun() },
                                            pendingPlanDrafts = generationOwner.pendingPlanDrafts.value,
                                            onUpdatePlanAngle = generationOwner::updatePendingPlanAngle,
                                            onRemovePlanAngle = generationOwner::removePendingPlanAngle,
                                            onAddPlanAngle = { generationOwner.addPendingPlanAngle() },
                                            onApprovePlan = { generationOwner.approvePendingPlan() },
                                            onCancelPlan = { generationOwner.cancelPendingPlan() }
                                        )
                                    }
                                    if (swarmState.streamingJudgeText.isNotBlank()) {
                                        item(key = "swarm-judge-stream", contentType = "streaming-response") {
                                            StreamingBubble(text = swarmState.streamingJudgeText, isStreaming = true,
                                                isSaved = false, grounding = null, onOpenUrl = openSafeExternalUrl)
                                        }
                                    }
                                }
                                if (!isSwarmRunning && pendingSwarmPartial != null &&
                                    pendingSwarmPartial.conversationId == selectedConversationId
                                ) {
                                    item(key = "swarm-partial-banner", contentType = "swarm-partial-banner") {
                                        SwarmPartialFindingsBanner(partialMarkdown = pendingSwarmPartial.markdown,
                                            onSavePartial = { generationOwner.savePendingSwarmPartial() },
                                            onDismiss = { generationOwner.dismissSwarmPartial() })
                                    }
                                }
                            }
                        }
                        LaunchedEffect(
                            showStreaming,
                            autoFollowStreaming,
                            inChatSearchOpen,
                            pendingJumpMessageId != null,
                            highlightedMessageId != null,
                            bottomChatItemIndex
                        ) {
                            if (shouldAutoFollowStreaming(
                                    isStreamingOrSending = showStreaming,
                                    autoFollowEnabled = autoFollowStreaming,
                                    inChatSearchOpen = inChatSearchOpen,
                                    hasPendingJump = pendingJumpMessageId != null,
                                    hasHighlightedMessage = highlightedMessageId != null
                                ) && bottomChatItemIndex != null
                            ) {
                                snapshotFlow { streamingText.length }
                                    .distinctUntilChanged()
                                    .collect {
                                        delay(80)
                                        if (autoFollowStreaming && !latestIsUserDragging) {
                                            scrollChatToBottom(listState, bottomChatItemIndex, animate = false)
                                        }
                                    }
                            }
                        }
                        LaunchedEffect(selectedConversationId, messages.size, showStreaming) {
                            if (!showStreaming && messages.isNotEmpty() && autoFollowStreaming &&
                                pendingJumpMessageId == null && !inChatSearchOpen && highlightedMessageId == null
                            ) {
                                bottomChatItemIndex?.let {
                                    scrollChatToBottom(listState, it, animate = true)
                                }
                            }
                        }

                        ttsError?.let { ZunoStatusBanner(message = it, tone = ZunoBannerTone.ERROR, onDismiss = { ttsError = null }) }
                        if (!isSending && retryContext != null && (generationErrorText != null || errorText != null)) {
                            RetryAndPartialActionsRow(
                                showSavePartial = streamingText.isNotBlank() && !partialSaved,
                                onSavePartial = { generationOwner.savePartialResponse() },
                                onRetry = {
                                    if (pendingSwarmRetry?.conversationId == selectedConversationId) {
                                        if (swarmReadyKeysCount > 0) {
                                            generationOwner.retryFailedSwarmRun(
                                                accountsOverride = accounts,
                                                preferredAccountIdOverride = selectedAccountId,
                                                onBackgroundServiceStart = { SwarmForegroundService.startSafely(appContext) }
                                            )
                                        }
                                    } else {
                                        retryContext?.let { startStreaming(it, retry = true) }
                                    }
                                }
                            )
                        }

                        generationErrorText?.let { msg ->
                            val bannerActionLabel = when (generationErrorAction) {
                                ErrorRecoveryAction.OPEN_SETTINGS -> "Open Settings"
                                ErrorRecoveryAction.NEW_CHAT -> "New chat"
                                else -> null
                            }
                            val bannerOnAction: (() -> Unit)? = when (generationErrorAction) {
                                ErrorRecoveryAction.OPEN_SETTINGS -> { { showSettings = true } }
                                ErrorRecoveryAction.NEW_CHAT -> { { startNewChat(closeDrawer = false) } }
                                else -> null
                            }
                            ZunoStatusBanner(
                                message = msg,
                                tone = if (generationErrorIsWarning) ZunoBannerTone.WARNING else ZunoBannerTone.ERROR,
                                actionLabel = bannerActionLabel,
                                actionEnabled = !isSending,
                                onAction = bannerOnAction,
                                onDismiss = { generationOwner.clearError() }
                            )
                        }
                        errorText?.let { msg ->
                            val suggestsSettings = msg.contains("Settings", ignoreCase = true)
                            ZunoStatusBanner(
                                message = msg,
                                tone = ZunoBannerTone.ERROR,
                                actionLabel = if (suggestsSettings) "Open Settings" else null,
                                actionEnabled = !isSending,
                                onAction = if (suggestsSettings) { { showSettings = true } } else null,
                                onDismiss = { errorText = null }
                            )
                        }

                        if (workspaceWorld == WorkspaceWorld.CHAT) {
                        SelectedImagesPanel(
                            selectedImages = selectedImages,
                            imageStore = imageStore,
                            onRemoveImage = { index, image ->
                                if (shouldDeleteImageWhenRemovedFromDraft(image, editingOriginalImageNames)) {
                                    scope.launch { imageStore.delete(listOf(image)) }
                                }
                                selectedImages = selectedImages.filterIndexed { itemIndex, _ -> itemIndex != index }
                            }
                        )
                        SelectedDocumentsPanel(
                            selectedDocuments = selectedDocuments,
                            capability = selectedCapability,
                            onRemoveDocument = { index, removed ->
                                selectedDocuments = selectedDocuments.filterIndexed { i, _ -> i != index }
                                if (removed.fileName !in editingOriginalDocumentNames) {
                                    scope.launch { documentStore.delete(listOf(removed)) }
                                }
                            }
                        )
                        SelectedAudioPanel(
                            selectedAudioFile = selectedAudioFile,
                            audioInstruction = audioInstruction,
                            isTranscribing = isTranscribing,
                            isAnalyzingAudio = isAnalyzingAudio,
                            isSending = isSending,
                            isLiveVoiceConnecting = isLiveVoiceConnecting,
                            hasLiveVoiceSession = liveVoiceSession != null,
                            hasSelectedAccount = selectedAccountId != null,
                            audioAnalysisError = audioAnalysisError,
                            audioAnalysisResult = audioAnalysisResult,
                            onAudioInstructionChange = { audioInstruction = it },
                            onTranscribe = {
                                if (privacyNoticePreference.suppressNotices) confirmAudioTranscriptionPrivacy() else showAudioPrivacyDialog = true
                            },
                            onAnalyze = {
                                if (privacyNoticePreference.suppressNotices) confirmAudioAnalysisPrivacy() else showAudioAnalysisPrivacyDialog = true
                            },
                            onRemoveAudio = { selectedAudioFile = null; audioInstruction = DEFAULT_AUDIO_INSTRUCTION },
                            onAddAnalysisToChat = { result ->
                                val content = "Audio analysis (${transcriptionFileName ?: selectedAudioFile?.name ?: "recording"}):\n\n$audioInstruction\n\n$result"
                                audioInstruction = DEFAULT_AUDIO_INSTRUCTION
                                scope.launch {
                                    val conversationId = selectedConversationId ?: localData.createConversation(selectedModelId = selectedModelId).id
                                    selectedConversationId = conversationId
                                    localData.appendMessage(conversationId, "user", content, selectedModelId)
                                    audioAnalysisResult = null
                                }
                            },
                            onDiscardAnalysis = { audioAnalysisResult = null; audioInstruction = DEFAULT_AUDIO_INSTRUCTION },
                            onDismissAudioAnalysisError = { audioAnalysisError = null }
                        )
                        }
                        LiveTranscriptionPanel(
                            hasLiveSession = liveSession != null,
                            liveTranscript = liveTranscript,
                            liveTranscriptionError = liveTranscriptionError,
                            liveTranscriptionDiagnostic = liveTranscriptionDiagnostic,
                            isLiveConnecting = isLiveConnecting,
                            isLiveTranscribing = isLiveTranscribing,
                            liveLanguageCode = liveLanguageCode,
                            liveInterim = liveInterim,
                            isSending = isSending,
                            canReconnect = selectedAccountId != null && !isSending && !isLiveConnecting && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting,
                            onReconnect = {
                                liveTranscriptionError = null
                                liveTranscriptionDiagnostic = null
                                if (privacyNoticePreference.suppressNotices) confirmLiveTranscriptionPrivacy() else showLivePrivacyDialog = true
                            },
                            onStop = { liveSession?.stop() },
                            onAddToChat = { transcript ->
                                scope.launch {
                                    val conversationId = selectedConversationId
                                        ?: localData.createConversation(selectedModelId = selectedModelId).id
                                    selectedConversationId = conversationId
                                    localData.appendMessage(conversationId, "user", "Live transcript:\n\n" + transcript, selectedModelId)
                                    liveTranscript = ""
                                    liveLanguageCode = null
                                }
                            },
                            onDiscard = {
                                liveTranscript = ""
                                liveInterim = ""
                                liveLanguageCode = null
                                liveTranscriptionError = null
                                liveTranscriptionDiagnostic = null
                            }
                        )
                        LiveVoicePanel(
                            hasLiveVoiceSession = liveVoiceSession != null,
                            liveVoiceInputText = liveVoiceInputText,
                            liveVoiceAssistantText = liveVoiceAssistantText,
                            liveVoiceError = liveVoiceError,
                            isLiveVoiceConnecting = isLiveVoiceConnecting,
                            liveVoiceStatus = liveVoiceStatus,
                            liveVoiceInputInterim = liveVoiceInputInterim,
                            liveVoiceMuted = liveVoiceMuted,
                            onToggleMute = {
                                val nextMuted = !liveVoiceMuted
                                liveVoiceSession?.setMuted(nextMuted)
                                liveVoiceMuted = nextMuted
                            },
                            onEndCall = { liveVoiceSession?.stop() },
                            canReconnect = selectedAccountId != null && !isSending && !isLiveVoiceConnecting && liveVoiceSession == null && liveSession == null && !isLiveConnecting,
                            onReconnect = {
                                liveVoiceError = null
                                if (privacyNoticePreference.suppressNotices) confirmLiveVoicePrivacy() else showLiveVoicePrivacyDialog = true
                            },
                            attachedContextMessageCount = if (liveVoiceSession != null || isLiveVoiceConnecting) liveVoiceAttachedContextCount else 0,
                            onDismiss = {
                                liveVoiceAttachedContextCount = 0
                                liveVoiceInputText = ""
                                liveVoiceInputInterim = ""
                                liveVoiceAssistantText = ""
                                liveVoiceAssistantPending = ""
                                liveVoiceError = null
                            }
                        )
                        TranscriptionResultPanel(
                            transcriptionError = transcriptionError,
                            transcriptionResult = transcriptionResult,
                            isSending = isSending,
                            isTranscribing = isTranscribing,
                            onAddToChat = { transcript ->
                                val content = "Transcript from ${transcriptionFileName ?: "audio file"}:\n\n$transcript"
                                scope.launch {
                                    val conversationId = selectedConversationId
                                        ?: localData.createConversation(selectedModelId = selectedModelId).id
                                    selectedConversationId = conversationId
                                    localData.appendMessage(conversationId, "user", content, selectedModelId)
                                    transcriptionResult = null
                                    transcriptionFileName = null
                                }
                            },
                            onDiscard = { transcriptionResult = null; transcriptionFileName = null },
                            onDismissTranscriptionError = { transcriptionError = null }
                        )
                        val canToggleWorld = canToggleWorkspaceWorld(
                            isSending = isSending, isPreparingSend = isPreparingSend, isSwarmRunning = isSwarmRunning,
                            isForking = isForking, isCompacting = isBranchOrCompactionBusy, backupBusy = backupBusy,
                            isLiveVoiceActiveOrConnecting = liveVoiceSession != null || isLiveVoiceConnecting,
                            isLiveTranscriptionActiveOrConnecting = liveSession != null || isLiveConnecting,
                            isAnalyzingAudio = isAnalyzingAudio
                        )
                        if (workspaceWorld == WorkspaceWorld.AGENT || selectedAudioFile == null) {
                        ChatComposer(
                            isEditing = editingMessageId != null,
                            onCancelEdit = {
                                val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                                val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                                scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                                editingMessageId = null
                                editingOriginalImageNames = emptySet()
                                editingOriginalDocumentNames = emptySet()
                                draft = ""
                                selectedImages = emptyList<StoredGeminiImage>()
                                selectedDocuments = emptyList<StoredGeminiDocument>()
                            },
                            toolsExpanded = composerToolsExpanded,
                            onToolsExpandedChange = { composerToolsExpanded = it },
                            canOpenTools = !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting,
                            canStartLiveTranscription = !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && ttsLoadingMessageId == null && ttsPlayingMessageId == null && liveSession == null && !isLiveConnecting && liveVoiceSession == null && !isLiveVoiceConnecting && selectedAccountId != null,
                            canStartLiveVoice = !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && ttsLoadingMessageId == null && ttsPlayingMessageId == null && liveSession == null && !isLiveConnecting && liveVoiceSession == null && !isLiveVoiceConnecting && selectedAccountId != null,
                            supportsImageInput = selectedCapability.inputTypes.contains("image"),
                            canAddImage = !isSending && !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting && selectedImages.size < GeminiGenerateContentClient.MAX_IMAGES_PER_REQUEST,
                            supportsPdfInput = selectedCapability.supportsPdf,
                            supportsOfficeInput = selectedCapability.supportsOfficeDocuments,
                            canAddDocument = selectedAccountId != null && !isSending && !isSwarmRunning && !isPreparingSend && !isTranscribing && !isAnalyzingAudio && liveVoiceSession == null && !isLiveVoiceConnecting && selectedDocuments.size < GeminiDocumentAttachmentStore.MAX_DOCUMENTS_PER_REQUEST,
                            onAddPdf = { composerToolsExpanded = false; documentPickerLauncher.launch(arrayOf("application/pdf")) },
                            onAddOfficeDocument = { composerToolsExpanded = false; documentPickerLauncher.launch(GeminiDocumentAttachmentStore.OFFICE_MIME_TYPES.toTypedArray()) },
                            onAddTextDocument = { composerToolsExpanded = false; documentPickerLauncher.launch(arrayOf("text/*", "application/json", "application/xml", "application/octet-stream")) },
                            canUseAudioToText = !isSwarmRunning && !isTranscribing && !isAnalyzingAudio && liveSession == null && liveVoiceSession == null && !isLiveVoiceConnecting,
                            onLiveTranscription = { composerToolsExpanded = false; if (privacyNoticePreference.suppressNotices) confirmLiveTranscriptionPrivacy() else showLivePrivacyDialog = true },
                            onLiveVoice = { composerToolsExpanded = false; if (privacyNoticePreference.suppressNotices) confirmLiveVoicePrivacy() else showLiveVoicePrivacyDialog = true },
                            canAttachLiveVoiceContext = messages.any { it.status.equals("complete", ignoreCase = true) && it.content.isNotBlank() },
                            liveVoiceAttachChatContext = liveVoiceAttachChatContext,
                            onToggleLiveVoiceAttachChatContext = {
                                val next = !liveVoiceAttachChatContext
                                liveVoiceAttachChatContext = next
                                conversationPreferences.edit().putBoolean("live_voice_attach_chat_context", next).apply()
                            },
                            showSharedPresets = showSharedPresets && !isSending && editingMessageId == null,
                            onApplySharedPreset = { preset ->
                                draft = applySharedPromptPreset(preset, draft)
                                showSharedPresets = false
                            },
                            onDismissSharedPresets = { showSharedPresets = false },
                            showCompactAction = showCompactSuggestion,
                            canCompact = canTriggerCompact && !isSwarmRunning,
                            onCompact = { messages.lastOrNull()?.let { openBranchSheetForMessage(it.id, BranchSheetMode.COMPACT) } },
                            onAddImage = { composerToolsExpanded = false; imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")) },
                            onAudioToText = { composerToolsExpanded = false; audioPicker.launch(arrayOf("audio/*")) },
                            draft = draft,
                            onDraftChange = { draft = it },
                            canEditText = !isSending && !isTranscribing && liveVoiceSession == null && !isLiveVoiceConnecting,
                            canSend = if (isSending) true else if (isSwarmRunning) false else {
                                val allStagedDocumentsSupported = selectedDocuments.all {
                                    GeminiDocumentAttachmentStore.isSupportedByCapability(it, selectedCapability)
                                }
                                (draft.isNotBlank() || selectedImages.isNotEmpty() || selectedDocuments.isNotEmpty()) &&
                                    allStagedDocumentsSupported && selectedAccountId != null && currentModelSettings != null &&
                                    !isPreparingSend && !isForking && !isBranchOrCompactionBusy && !isTranscribing && !isAnalyzingAudio && liveSession == null && !isLiveConnecting &&
                                    liveVoiceSession == null && !isLiveVoiceConnecting
                            },
                            isSending = isSending,
                            onSendOrStop = {
                                if (isSending) generationOwner.cancelGeneration()
                                else if (selectedImages.isNotEmpty()) {
                                    if (privacyNoticePreference.suppressNotices) confirmImagePrivacy() else showImagePrivacyDialog = true
                                } else startSendingDraft()
                            },
                            supportsGoogleSearch = selectedCapability.supportsGoogleSearchGrounding,
                            supportsUrlContext = selectedCapability.supportsUrlContext,
                            googleSearchEnabled = effectiveFeatureFlags.googleSearchEnabled,
                            urlContextEnabled = effectiveFeatureFlags.urlContextEnabled,
                            supportsYouTubeUrl = selectedCapability.supportsYouTubeUrl,
                            detectedYouTubeCount = detectedDraftLinks.youtubeUrls.size,
                            youtubeUnderstandingEnabled = youtubeAutoAnalyzeEnabled,
                            onToggleYouTubeUnderstanding = { youtubeAutoAnalyzeEnabled = !youtubeAutoAnalyzeEnabled },
                            detectedWebUrlCount = detectedDraftLinks.webUrls.size,

                            onToggleGoogleSearch = { googleSearchEnabled = !googleSearchEnabled },
                            onToggleUrlContext = { urlContextEnabled = !urlContextEnabled },
                            tokenState = preFlightTokenState,
                            canVerifyTokens = canVerifyTokens && !isSwarmRunning,
                            onVerifyTokens = verify@{
                                if (!canVerifyTokens || isVerifyingTokens) return@verify
                                val accountId = selectedAccountId ?: return@verify
                                val settings = currentModelSettings ?: return@verify
                                val opId = tokenVerifyGuard.begin()
                                tokenVerifyJob?.cancel()
                                isVerifyingTokens = true
                                tokenVerifyError = null
                                tokenVerifyJob = scope.launch {
                                    try {
                                        val memoryContext = if (memoryEnabled) {
                                            withContext(Dispatchers.IO) {
                                                localData.activeMemories().joinToString("\n") {
                                                    "- ${it.title}: ${it.content}"
                                                }
                                            }
                                        } else ""
                                        val (exactTokens, hasLargeEstimate) = chatRepository.countDraftTokens(
                                            conversationId = selectedConversationId,
                                            accountId = accountId,
                                            modelId = selectedModelId,
                                            draft = draft,
                                            settings = settings,
                                            stagedImages = selectedImages,
                                            stagedDocuments = selectedDocuments,
                                            memoryContext = memoryContext,
                                            featureFlags = effectiveFeatureFlags
                                        )
                                        if (tokenVerifyGuard.isCurrent(opId)) {
                                            verifiedTokenCount = exactTokens
                                            verifiedIncludesLargeFileEstimate = hasLargeEstimate
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        if (tokenVerifyGuard.isCurrent(opId)) {
                                            val msg = explainGeminiErrorDetails(error, GeminiOperation.TOKEN_COUNT).message
                                            tokenVerifyError = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    } finally {
                                        if (tokenVerifyGuard.isCurrent(opId)) {
                                            isVerifyingTokens = false
                                            tokenVerifyJob = null
                                        }
                                    }
                                }
                            },
                            showJumpToBottom = showJumpToBottom,
                            showWelcome = showWelcome,
                            hasStagedAttachments = selectedImages.isNotEmpty() || selectedDocuments.isNotEmpty(),
                            hasSelectedAudio = selectedAudioFile != null,
                            onJumpToBottom = {
                                autoFollowStreaming = true
                                bottomChatItemIndex?.let { idx ->
                                    scope.launch { scrollChatToBottom(listState, idx, animate = true) }
                                }
                            },
                            swarmUiState = SwarmComposerUiState(
                                world = workspaceWorld, canToggleWorld = canToggleWorld,
                                onSelectWorld = { newWorld ->
                                    if (canToggleWorld) {
                                        if (newWorld == WorkspaceWorld.AGENT && editingMessageId != null) {
                                            val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                                            val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                                            scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                                            editingMessageId = null
                                            editingOriginalImageNames = emptySet()
                                            editingOriginalDocumentNames = emptySet()
                                            draft = ""
                                            selectedImages = emptyList<StoredGeminiImage>()
                                            selectedDocuments = emptyList<StoredGeminiDocument>()
                                        }
                                        workspaceWorldName = newWorld.name
                                    }
                                },
                                config = swarmConfig,
                                onSelectRecipe = { newRecipe ->
                                    val updated = swarmConfig.copy(recipe = newRecipe); swarmConfig = updated
                                    scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
                                },
                                onToggleRequirePlanApproval = {
                                    val updated = swarmConfig.copy(requirePlanApproval = !swarmConfig.requirePlanApproval)
                                    swarmConfig = updated
                                    scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
                                },
                                onCyclePreset = {
                                    val nextPreset = when (swarmConfig.preset) {
                                        SwarmPreset.TURBO -> SwarmPreset.BALANCED
                                        SwarmPreset.BALANCED -> SwarmPreset.GOD_MODE
                                        SwarmPreset.GOD_MODE -> SwarmPreset.TURBO
                                    }
                                    val updated = swarmConfig.copy(preset = nextPreset); swarmConfig = updated
                                    scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
                                },
                                onOpenAgentSettings = { showAgentSettingsSheet = true },
                                selectedCustomSquadName = activeCustomSquad.name,
                                onOpenCustomSquads = { showCustomSquadsSheet = true },
                                preFlightEstimate = preFlight, isSwarmRunning = isSwarmRunning,
                                canLaunchSwarm = canLaunchSwarmNow && swarmReadyKeysCount > 0 && !isExtractingAgentDocument,
                                attachedDocuments = agentAttachedDocuments,
                                isExtractingDocument = isExtractingAgentDocument,
                                documentIntakeError = agentDocumentError,
                                mapReducePlan = activeMapReducePlan,
                                onAttachDocuments = {
                                    if (!isSwarmRunning && !isExtractingAgentDocument) {
                                        agentDocumentError = null
                                        agentDocumentPicker.launch(arrayOf("*/*"))
                                    }
                                },
                                onRemoveAttachedDocument = { docId ->
                                    if (!isSwarmRunning) {
                                        agentAttachedDocuments = agentAttachedDocuments.filterNot { it.id == docId }
                                        agentDocumentError = null
                                    }
                                },
                                onClearAttachedDocuments = {
                                    if (!isSwarmRunning) {
                                        agentAttachedDocuments = emptyList<SwarmExtractedDocument>()
                                        agentDocumentError = null
                                    }
                                },
                                onDismissDocumentError = { agentDocumentError = null },
                                onLaunchOrStopSwarm = {
                                    if (isSwarmRunning) {
                                        generationOwner.stopSwarmRun()
                                    } else if (canLaunchSwarmNow && swarmReadyKeysCount > 0 && !isExtractingAgentDocument &&
                                        (draft.isNotBlank() || agentAttachedDocuments.isNotEmpty())
                                    ) {
                                        val rawDraft = draft.trim()
                                        val docsSnapshot = agentAttachedDocuments
                                        val isMapReduceLaunch = docsSnapshot.isNotEmpty()
                                        val launchConfig = if (isMapReduceLaunch) swarmConfig.copy(recipe = SwarmRecipe.MAP_REDUCE) else swarmConfig
                                        val queryForEngine = if (isMapReduceLaunch) rawDraft.ifBlank { MAP_REDUCE_DEFAULT_QUERY } else rawDraft
                                        val docLabel = formatAgentDocumentSummaryLabel(docsSnapshot)
                                        val persistedUser = if (isMapReduceLaunch) {
                                            if (rawDraft.isNotBlank()) "Map-Reduce ($docLabel): $rawDraft" else "Map-Reduce: Analyze $docLabel"
                                        } else rawDraft
                                        draft = ""
                                        if (isMapReduceLaunch) {
                                            agentAttachedDocuments = emptyList<SwarmExtractedDocument>()
                                            agentDocumentError = null
                                        }
                                        val recentTurns = messages.takeLast(6).map { it.role to it.content }
                                        generationOwner.startSwarmRun(
                                            conversationId = selectedConversationId, query = queryForEngine, config = launchConfig,
                                            accounts = accounts, preferredAccountId = selectedAccountId,
                                            activeChatModelId = selectedModelId, recentChatTurns = recentTurns,
                                            chatSystemInstruction = currentModelSettings?.systemInstruction.orEmpty(),
                                            chatSafetySettings = currentModelSettings?.safetySettings.orEmpty(),
                                            customAgentSafetySettings = customAgentSafetySettings,
                                            persistedUserContent = persistedUser,
                                            customSquad = if (!isMapReduceLaunch && swarmConfig.recipe == SwarmRecipe.CUSTOM_SQUAD) activeCustomSquad else null,
                                            attachedDocuments = docsSnapshot,
                                            onConversationCreated = { newId -> selectedConversationId = newId },
                                            onBackgroundServiceStart = { SwarmForegroundService.startSafely(appContext) }
                                        )
                                    } else if (canLaunchSwarmNow && swarmReadyKeysCount <= 0 &&
                                        (draft.isNotBlank() || agentAttachedDocuments.isNotEmpty())
                                    ) {
                                        Toast.makeText(context, "No ready API keys available for Agent Swarm.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            ),
                            contextMeterBreakdown = if (workspaceWorld == WorkspaceWorld.CHAT && !showWelcome && messages.isNotEmpty()) contextMeterBreakdown else null,
                                autoCompactEnabled = autoCompactEnabled,
                                isAutoCompacting = isAutoCompactingThisChat,
                                autoCompactionStatusMessage = autoCompactionStatusMessage,
                                poolPulseText = chatPoolPulseText,
                                hasActiveCheckpoint = hasCompactionDivider,
                                canCompactContextNow = selectedConversationId != null &&
                                    accountHydration.effectiveSelectedAccountId != null && !isSending &&
                                    !isPreparingSend && !isSwarmRunning && !isBranchOrCompactionBusy &&
                                    !backupBusy && !isForking && !isAutoCompactingThisChat &&
                                    messages.count { it.status == "complete" } >= 4,
                                onCompactContextNow = {
                                    val convId = selectedConversationId
                                    val accId = accountHydration.effectiveSelectedAccountId
                                    if (convId != null && accId != null) {
                                        generationOwner.triggerRollingCompaction(
                                            conversationId = convId,
                                            preferredAccountId = accId,
                                            activeModelId = selectedModelId,
                                            messages = buildCompactionSourceMessages(messages.filter { it.status == "complete" }),
                                            isManual = true
                                        )
                                    }
                                },
                                onOpenContextCheckpoint = { if (activeCheckpoint != null) showContextCheckpointSheet = true },
                                onDismissAutoCompactionStatus = { generationOwner.clearAutoCompactionStatusMessage() }
                        )
                        }
                    }
                }
                    AnimatedVisibility(
                        visible = isHomeModelMenuExpanded || isHomePresetMenuExpanded,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize()
                                .background(ZunoDesignTokens.DropdownBackdropScrim)
                        )
                    }
                }
            }
            }
    if (showContextCheckpointSheet && activeCheckpoint != null && selectedConversationId != null) {
        ContextCheckpointSheet(
            checkpoint = activeCheckpoint,
            isBusy = isSending || isPreparingSend || isSwarmRunning || isAutoCompactingThisChat,
            onDismiss = { showContextCheckpointSheet = false },
            onSaveEditedSummary = { edited ->
                val convId = selectedConversationId ?: return@ContextCheckpointSheet
                scope.launch {
                    val updated = activeCheckpoint.copy(summaryText = edited, updatedAtMillis = System.currentTimeMillis())
                    withContext(Dispatchers.IO) { contextCheckpointStore.saveCheckpoint(convId, updated, clearPromptAnchor = true) }
                    generationOwner.notifyContextRecordChanged()
                    showContextCheckpointSheet = false
                    Toast.makeText(context, "Context checkpoint updated.", Toast.LENGTH_SHORT).show()
                }
            },
            onUndoCheckpoint = {
                val convId = selectedConversationId ?: return@ContextCheckpointSheet
                scope.launch {
                    withContext(Dispatchers.IO) { contextCheckpointStore.undoCheckpoint(convId) }
                    generationOwner.clearAutoCompactionBackoff(convId)
                    generationOwner.notifyContextRecordChanged()
                    showContextCheckpointSheet = false
                    Toast.makeText(context, "Context compaction undone.", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    if (showCustomSquadsSheet) {
        CustomSquadsSheet(
            squads = customSquads,
            selectedSquadId = activeCustomSquad.id,
            isCustomSquadRecipeActive = swarmConfig.recipe == SwarmRecipe.CUSTOM_SQUAD,
            onSelectSquad = { squad ->
                val updated = swarmConfig.copy(recipe = SwarmRecipe.CUSTOM_SQUAD, selectedCustomSquadId = squad.id)
                swarmConfig = updated
                scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
                showCustomSquadsSheet = false
            },
            onCreateNewSquad = {
                showCustomSquadsSheet = false
                editingCustomSquad = null
                showCustomSquadEditor = true
            },
            onEditSquad = { squad ->
                showCustomSquadsSheet = false
                editingCustomSquad = squad
                showCustomSquadEditor = true
            },
            onCloneSquad = { squad ->
                scope.launch {
                    val cloned = withContext(Dispatchers.IO) {
                        val copy = customSquadStore.cloneSquad(squad)
                        copy to customSquadStore.loadAllSquads()
                    }
                    customSquads = cloned.second
                    showCustomSquadsSheet = false
                    editingCustomSquad = cloned.first
                    showCustomSquadEditor = true
                    Toast.makeText(context, "Cloned '${cloned.first.name}'", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteSquad = { squad ->
                scope.launch {
                    val refreshed = withContext(Dispatchers.IO) {
                        customSquadStore.deleteUserSquad(squad.id)
                        customSquadStore.loadAllSquads()
                    }
                    customSquads = refreshed
                    if (swarmConfig.selectedCustomSquadId == squad.id) {
                        val updated = swarmConfig.copy(selectedCustomSquadId = refreshed.firstOrNull()?.id)
                        swarmConfig = updated
                        withContext(Dispatchers.IO) { swarmPreferencesStore.saveConfig(updated) }
                    }
                }
            },
            onDismiss = { showCustomSquadsSheet = false }
        )
    }
    if (showCustomSquadEditor) {
        CustomSquadEditorSheet(
            initialSquad = editingCustomSquad,
            onSave = { draftSquad ->
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        val saved = customSquadStore.upsertUserSquad(draftSquad)
                        saved to customSquadStore.loadAllSquads()
                    }
                    val saved = result.first
                    customSquads = result.second
                    val updated = swarmConfig.copy(
                        recipe = SwarmRecipe.CUSTOM_SQUAD,
                        selectedCustomSquadId = saved.id
                    )
                    swarmConfig = updated
                    withContext(Dispatchers.IO) { swarmPreferencesStore.saveConfig(updated) }
                    showCustomSquadEditor = false
                    editingCustomSquad = null
                    Toast.makeText(context, "Saved '${saved.name}'", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = {
                showCustomSquadEditor = false
                editingCustomSquad = null
            }
        )
    }
    if (!showSettings && showAgentSettingsSheet) {
        SwarmSettingsSheet(
            config = swarmConfig, customSafetySettings = customAgentSafetySettings,
            availableModels = availableSwarmModels, activeChatModelId = selectedModelId,
            readyKeysCount = swarmReadyKeysCount,
            onUpdateConfig = { updated ->
                swarmConfig = updated
                scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveConfig(updated) } }
            },
            onUpdateCustomSafetySettings = { updated ->
                customAgentSafetySettings = updated
                scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.saveCustomSafetySettings(updated) } }
            },
            onResetDefaults = {
                val defaults = SwarmConfig(); swarmConfig = defaults
                customAgentSafetySettings = emptyList<ModelSafetySetting>()
                scope.launch(Dispatchers.IO) { runCatching { swarmPreferencesStore.resetToDefaults() } }
            },
            onOpenApiPoolSettings = {
                settingsInitialTab = SettingsTab.API_QUOTA
                showAgentSettingsSheet = false
                showSettings = true
            },
            onDismiss = { showAgentSettingsSheet = false },
            onToggleBackgroundRunService = { enabled ->
                if (!enabled) {
                    updateSwarmConfig(swarmConfig.copy(backgroundRunServiceEnabled = false))
                    if (!isSwarmRunning) SwarmForegroundService.stopSafely(appContext)
                } else if (SwarmForegroundService.canPostNotifications(appContext)) {
                    updateSwarmConfig(swarmConfig.copy(backgroundRunServiceEnabled = true))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    updateSwarmConfig(swarmConfig.copy(backgroundRunServiceEnabled = true))
                }
            }
        )
    }
    if (!showSettings) inspectedSwarmTrace?.let { trace ->
        SwarmTraceViewerSheet(trace = trace, onOpenUrl = openSafeExternalUrl,
            onDismiss = { inspectedSwarmTrace = null })
    }

    val sheet = branchCompactionSheet
    if (sheet != null) {
        val plannedPlan = remember(sheet.conversationId, sheet.targetMessageId, sheet.keepRecentVerbatim, messages) {
            runCatching {
                val split = splitMessagesForFork(messages, sheet.targetMessageId)
                val source = buildCompactionSourceMessages(split.persistedPrefix)
                planConversationCompaction(source, keepRecentVerbatim = sheet.keepRecentVerbatim)
            }.getOrNull()
        }
        val plannedSummarizedCount = plannedPlan?.messagesToSummarize?.size ?: sheet.summarizedMessageCount
        val plannedPreservedCount = plannedPlan?.preservedVerbatimMessages?.size ?: sheet.preservedVerbatimCount
        val preservedVerbatimTokens = plannedPlan?.let { estimateMessageListTokens(it.preservedVerbatimMessages) } ?: 0
        BranchCompactionSheet(
            state = sheet,
            hasAccount = selectedAccountId != null,
            activeModelDisplayName = ModelCapabilityRegistry.find(sheet.activeModelId)?.displayName ?: sheet.activeModelId,
            recommendedSummarizerDisplayName = ModelCapabilityRegistry.find(sheet.recommendedSummarizerModelId)?.displayName
                ?: sheet.recommendedSummarizerModelId,
            plannedSummarizedCount = plannedSummarizedCount,
            plannedPreservedCount = plannedPreservedCount,
            preservedVerbatimTokens = preservedVerbatimTokens,
            onSelectMode = { newMode ->
                generationOwner.updateBranchCompactionSheet { it.copy(mode = newMode, errorMessage = null) }
            },
            onToggleKeepRecentVerbatim = { enabled ->
                generationOwner.cancelCompactionSummary()
                generationOwner.updateBranchCompactionSheet {
                    it.copy(keepRecentVerbatim = enabled, status = CompactionGenerationStatus.IDLE, summaryDraft = "", errorMessage = null)
                }
            },
            onToggleUseRecommendedSummarizer = { enabled ->
                generationOwner.cancelCompactionSummary()
                generationOwner.updateBranchCompactionSheet {
                    it.copy(useRecommendedSummarizer = enabled, status = CompactionGenerationStatus.IDLE, summaryDraft = "", errorMessage = null)
                }
            },
            onGenerateSummary = { triggerCompactionSummary(sheet) },
            onCancelGeneration = { generationOwner.cancelCompactionSummary() },
            onSummaryDraftChange = { updated ->
                generationOwner.updateBranchCompactionSheet { it.copy(summaryDraft = updated, errorMessage = null) }
            },
            onCreateFullBranch = { forkConversationAt(sheet.targetMessageId) },
            onCreateCompactBranch = { createCompactedBranchFromSheet(sheet) },
            onDismiss = { generationOwner.dismissBranchCompactionSheet() }
        )
    }

    if (showImagePrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Send images to Google Gemini?",
            disclosure = "The selected images and your message will be sent to Google Gemini for analysis. On the Free Tier, Google may use submitted content to improve its products. ZUNO keeps local copies in its private app storage for this conversation. Images are removed when you remove them or delete the conversation. Continue only if you are comfortable sharing these images with Google.",
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = { showImagePrivacyDialog = false; dontShowPrivacyAgainChecked = false },
            onContinue = { confirmImagePrivacy() }
        )
    }

    if (showAudioPrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Upload audio to Google?",
            disclosure = "The selected audio will be uploaded to Google Gemini for transcription. On the Free Tier, Google may use submitted content to improve its products. Google stores Files API uploads for up to 48 hours; ZUNO requests deletion immediately after transcription. Continue only if you are comfortable sharing this recording.",
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = { showAudioPrivacyDialog = false; dontShowPrivacyAgainChecked = false },
            onContinue = { confirmAudioTranscriptionPrivacy() }
        )
    }

    if (showAudioAnalysisPrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Upload audio for AI analysis?",
            disclosure = GeminiAudioUnderstandingClient.audioAnalysisPrivacyDisclosure(GeminiAudioUnderstandingClient.MODEL_ID),
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = { showAudioAnalysisPrivacyDialog = false; dontShowPrivacyAgainChecked = false },
            onContinue = { confirmAudioAnalysisPrivacy() }
        )
    }

    val willAttachContext = liveVoiceAttachChatContext &&
        messages.any { it.status.equals("complete", ignoreCase = true) && it.content.isNotBlank() }

    if (showLiveVoicePrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Start live voice conversation?",
            disclosure = "ZUNO will stream microphone audio to Google Gemini 3.8 Live and play Gemini's spoken replies. On the Free Tier, Google may use submitted content to improve its products. ZUNO does not save raw audio; only finalized speech transcripts are added to the selected chat. ${if (willAttachContext) "Up to 12 recent messages from this chat (capped at 4,000 characters) will be included in the initial setup so Gemini remembers your recent conversation. You can turn off Voice chat context in the + menu anytime." else "Voice chat context is off (or this chat has no saved messages yet); this Live voice call will start with a fresh Gemini context."} The microphone starts only after you confirm and grant permission. Mute stops microphone capture; you can end the call at any time. Direct API-key use is intended for this personal app; Google recommends ephemeral tokens for production client apps.",
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = { showLiveVoicePrivacyDialog = false; dontShowPrivacyAgainChecked = false },
            onContinue = { confirmLiveVoicePrivacy() },
            darkStyle = true
        )
    }

    if (showLivePrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Start live transcription?",
            disclosure = "ZUNO will use your microphone only after you grant permission and confirm here. Live audio will be streamed to Google Gemini Transcribe Live 1 for real-time text transcription. On the Free Tier, Google may use submitted content to improve its products. ZUNO does not save the audio recording. The live session stops when you press Stop, leave the app, or reach the 10-minute connection limit. Continue only if you are comfortable streaming your speech to Google.",
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = { showLivePrivacyDialog = false; dontShowPrivacyAgainChecked = false },
            onContinue = { confirmLiveTranscriptionPrivacy() },
            darkStyle = true
        )
    }

    if (showTtsPrivacyDialog) {
        PrivacyNoticeDialog(
            title = "Generate speech for this reply?",
            disclosure = "The selected assistant reply will be sent to Google Gemini TTS to create audio. Your project dashboard previously showed a limit of 10 TTS requests per day. Free Tier content may be used by Google to improve its products. The generated WAV is kept temporarily in app cache and deleted after playback or when you stop it. Continue only if you are comfortable sharing this reply.",
            checked = dontShowPrivacyAgainChecked,
            onCheckedChange = { dontShowPrivacyAgainChecked = it },
            onDismiss = {
                showTtsPrivacyDialog = false
                pendingTtsMessage = null
                dontShowPrivacyAgainChecked = false
            },
            onContinue = { confirmTtsPrivacy() }
        )
    }

    if (showRenameConversationDialog) {
        RenameConversationDialog(
            value = renameConversationDraft,
            onValueChange = { renameConversationDraft = it },
            onDismiss = { showRenameConversationDialog = false },
            onSave = {
                val renamingId = conversationActionId
                showRenameConversationDialog = false
                if (renamingId != null) scope.launch {
                    runCatching { localData.renameConversation(renamingId, renameConversationDraft) }
                        .onFailure { errorText = it.message ?: "Unable to rename conversation." }
                }
            }
        )
    }

    if (showDeleteConversationDialog) {
        DeleteConversationDialog(
            onDismiss = { showDeleteConversationDialog = false },
            onConfirm = {
                val deletingId = conversationActionId
                showDeleteConversationDialog = false
                if (deletingId != null) {
                    scope.launch {
                        if (shouldCancelGenerationOnConversationDelete(
                                deletingId,
                                selectedConversationId,
                                retryContext?.conversationId
                            )) {
                            generationOwner.clearRetryContext()
                        }
                        generationOwner.clearPendingSwarmRetry(deletingId)
                        if (shouldResetActiveChatUiOnConversationDelete(deletingId, selectedConversationId)) {
                            val discardedImages = imagesToDeleteWhenDraftIsDiscarded(selectedImages, editingOriginalImageNames)
                            val discardedDocuments = documentsToDeleteWhenDraftIsDiscarded()
                            scope.launch { imageStore.delete(discardedImages); documentStore.delete(discardedDocuments) }
                            draft = ""
                            selectedImages = emptyList<StoredGeminiImage>()
                            selectedDocuments = emptyList<StoredGeminiDocument>()
                            editingMessageId = null
                            editingOriginalImageNames = emptySet()
                            editingOriginalDocumentNames = emptySet()
                            showSharedPresets = false
                            errorText = null
                            inChatSearchOpen = false
                            inChatSearchQuery = ""
                            activeSearchMatchIndex = 0
                            pendingJumpMessageId = null
                            highlightedMessageId = null
                        }
                        generationOwner.cancelAutoCompaction()
                        generationOwner.clearAutoCompactionBackoff(deletingId)
                        withContext(Dispatchers.IO) {
                            runCatching { contextCheckpointStore.deleteCheckpointForConversation(deletingId) }
                        }
                        deletePersistedRecordThenCleanup(
                            deleteRecord = { localData.deleteConversation(deletingId) },
                            cleanup = { deletedMessages ->
                                val images = deletedMessages.flatMap { stored ->
                                    stored.attachmentsJson?.let { json ->
                                        runCatching { imageStore.decodeMetadata(json) }.getOrDefault(emptyList<StoredGeminiImage>())
                                    }.orEmpty()
                                }.distinctBy { it.fileName }
                                val documents = deletedMessages.flatMap { stored ->
                                    stored.attachmentsJson?.let { json ->
                                        runCatching { GeminiDocumentAttachmentStore.decodeDocumentMetadata(json) }.getOrDefault(emptyList<StoredGeminiDocument>())
                                    }.orEmpty()
                                }.distinctBy { it.fileName }
                                runCatching { imageStore.delete(images) }
                                runCatching { documentStore.delete(documents) }
                                withContext(Dispatchers.IO) {
                                    runCatching { swarmBlackBoxStore.deleteTracesForConversation(deletingId) }
                                }
                                if (deletingId == selectedConversationId) {
                                    inspectedSwarmTrace = null
                                    conversationSwarmTraces = emptyMap<String, SwarmRunTrace>()
                                }
                            }
                        )
                        val remaining = localData.observeConversations().first()
                        if (selectedConversationId == deletingId) {
                            val nextConversation = remaining.firstOrNull { !it.isArchived } ?: remaining.firstOrNull()
                            nextConversation?.selectedModelId
                                ?.takeIf { ModelCapabilityRegistry.find(it) != null }
                                ?.let { selectedModelId = it }
                            selectedConversationId = nextConversation?.id
                        }
                    }
                }
            }
        )
    }

    if (updateApiKeyDialogState.isVisible) {
        val accountToUpdate = accounts.firstOrNull { it.id == apiKeyUpdateAccountId }
        if (accountToUpdate != null) {
            UpdateApiKeyDialog(
                accountLabel = accountToUpdate.accountLabel,
                projectLabel = accountToUpdate.projectLabel,
                errorMessage = updateApiKeyDialogState.errorMessage,
                onDismiss = {
                    updateApiKeyDialogState = updateApiKeyDialogState.dismiss()
                    apiKeyUpdateAccountId = null
                },
                onSave = { key ->
                    val targetAccountId = accountToUpdate.id
                    updateApiKeyDialogState = updateApiKeyDialogState.copy(errorMessage = null)
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                accountRepository.updateApiKey(targetAccountId, key.toCharArray())
                                smartApiPool.clearInvalidApiKeyBlock(targetAccountId)
                            }
                            poolHealthRefreshTrigger++
                            updateApiKeyDialogState = updateApiKeyDialogState.succeeded()
                            apiKeyUpdateAccountId = null
                            errorText = null
                        } catch (error: Exception) {
                            updateApiKeyDialogState = updateApiKeyDialogState.failed(
                                error.message, "Unable to update the API key"
                            )
                        }
                    }
                }
            )
        }
    }

    if (accountToDelete != null) {
        DeleteApiAccountDialog(
            accountLabel = accountToDelete?.accountLabel.orEmpty(),
            projectLabel = accountToDelete?.projectLabel.orEmpty(),
            errorMessage = deleteApiAccountError,
            isDeleting = isDeletingApiAccount,
            onDismiss = {
                if (!isDeletingApiAccount) {
                    accountToDelete = null
                    deleteApiAccountError = null
                }
            },
            onConfirm = onConfirm@{
                val deleting = accountToDelete ?: return@onConfirm
                isDeletingApiAccount = true
                deleteApiAccountError = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            accountRepository.deleteAccount(deleting.id)
                        }
                        smartApiPool.clearAccountState(deleting.id)
                        poolHealthRefreshTrigger++
                        usageTracker.clearAccount(deleting.id)
                        if (selectedAccountId == deleting.id) {
                            val remaining = accounts.filterNot { it.id == deleting.id }
                            selectedAccountId = remaining.firstOrNull { it.isDefault }?.id
                                ?: remaining.firstOrNull()?.id
                        }
                        if (apiKeyUpdateAccountId == deleting.id) {
                            apiKeyUpdateAccountId = null
                            updateApiKeyDialogState = updateApiKeyDialogState.dismiss()
                        }
                        accountToDelete = null
                    } catch (error: Exception) {
                        deleteApiAccountError = error.message?.takeIf { it.isNotBlank() }
                            ?: "Unable to delete the API account"
                    } finally {
                        isDeletingApiAccount = false
                    }
                }
            }
        )
    }

    if (addAccountDialogState.isVisible) {
        AddApiAccountDialog(
            errorMessage = addAccountDialogState.errorMessage,
            onDismiss = { addAccountDialogState = addAccountDialogState.dismiss() },
            onSave = { label, project, key ->
                addAccountDialogState = addAccountDialogState.copy(errorMessage = null)
                scope.launch {
                    try {
                        accountRepository.addAccount(
                            accountLabel = label,
                            projectLabel = project,
                            apiKey = key.toCharArray(),
                            makeDefault = accounts.isEmpty()
                        )
                        addAccountDialogState = addAccountDialogState.succeeded()
                        errorText = null
                    } catch (error: Exception) {
                        addAccountDialogState = addAccountDialogState.failed(
                            error.message, "Unable to save the account"
                        )
                    }
                }
            }
        )
    }
        }
    }
}

private suspend fun scrollChatToBottom(
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomIndex: Int,
    animate: Boolean
) {
    val info = listState.layoutInfo
    val lastVisible = info.visibleItemsInfo.lastOrNull()
    if (lastVisible != null && lastVisible.index == bottomIndex) {
        val remainingPx = (
            lastVisible.offset + lastVisible.size - info.viewportEndOffset + info.afterContentPadding
        ).coerceAtLeast(0)
        if (remainingPx > 0) {
            if (animate) listState.animateScrollBy(remainingPx.toFloat())
            else listState.scrollBy(remainingPx.toFloat())
        }
    } else {
        if (animate) listState.animateScrollToItem(bottomIndex)
        else listState.scrollToItem(bottomIndex)
        val updatedInfo = listState.layoutInfo
        val updatedLast = updatedInfo.visibleItemsInfo.lastOrNull()
        if (updatedLast != null && updatedLast.index == bottomIndex) {
            val remainingPx = (
                updatedLast.offset + updatedLast.size - updatedInfo.viewportEndOffset +
                    updatedInfo.afterContentPadding
            ).coerceAtLeast(0)
            if (remainingPx > 0) {
                if (animate) listState.animateScrollBy(remainingPx.toFloat())
                else listState.scrollBy(remainingPx.toFloat())
            }
        }
    }
}
