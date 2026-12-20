package com.example.ui.chat

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AgentSkillPreferences
import com.example.core.AiProvider
import com.example.core.AiProviderPreferences
import com.example.core.AvatarPreferences
import com.example.core.NeuralMemoryPreferences
import com.example.core.ThemeMode
import com.example.data.AttachmentKind
import com.example.data.AttachmentLoadResult
import com.example.data.AttachmentProcessor
import com.example.data.ChatAttachment
import com.example.data.ChatExportFormat
import com.example.data.ChatExportScope
import com.example.data.ChatHistoryExporter
import com.example.data.ChatRepository
import com.example.data.GitHubClient
import com.example.data.GrokAiService
import com.example.data.MAX_USER_PROMPT_CHARS
import com.example.data.PreparedChatExport
import com.example.data.VoiceRecorderManager
import com.example.data.VoiceRecordingResult
import com.example.model.AgentSkill
import com.example.model.BotPersona
import com.example.model.BuiltInAgentSkills
import com.example.model.ChatAvatarConfig
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.DefaultQuickPrompts
import com.example.model.MessageRole
import com.example.model.QuickPrompt
import com.example.model.TokenUsageEstimator
import com.example.data.LocalChatStore
import com.example.agent.OfficeProcessHost
import com.example.agent.rememberAgentSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatWorkspaceRoute(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
    currentThemeMode: ThemeMode,
    local: Boolean = false,
    onSelectTheme: (ThemeMode) -> Unit,
    onSignOut: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as Application
    val workspaceOwner = remember(currentUserId, local) {
        OfficeProcessHost.viewModelStoreOwnerFor(currentUserId, local)
    }
    val chatViewModel: ChatViewModel = viewModel(
        viewModelStoreOwner = workspaceOwner,
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    repository = if (local) LocalChatStore(app) else ChatRepository(app),
                    aiService = GrokAiService(),
                    providerPreferences = AiProviderPreferences(app),
                    neuralMemoryPreferences = NeuralMemoryPreferences(app),
                    agentSkillPreferences = AgentSkillPreferences(app),
                    avatarPreferences = AvatarPreferences(app),
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                )
            }
        },
    )

    ChatWorkspaceScreen(
        viewModel = chatViewModel,
        userDisplayName = userDisplayName,
        userEmail = userEmail,
        currentThemeMode = currentThemeMode,
        onSelectTheme = onSelectTheme,
        onSignOut = onSignOut,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatWorkspaceScreen(
    viewModel: ChatViewModel,
    userDisplayName: String,
    userEmail: String?,
    currentThemeMode: ThemeMode,
    onSelectTheme: (ThemeMode) -> Unit,
    onSignOut: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val agentSession = rememberAgentSession(viewModel)
    val threadsState by viewModel.threadsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val providerConfig by viewModel.providerConfig.collectAsStateWithLifecycle()
    val neuralMemoryConfig by viewModel.neuralMemoryConfig.collectAsStateWithLifecycle()
    val agentSkillState by viewModel.agentSkillState.collectAsStateWithLifecycle()
    val avatarConfig by viewModel.avatarConfig.collectAsStateWithLifecycle()

    val allSkills = remember(agentSkillState.customSkills) {
        BuiltInAgentSkills + agentSkillState.customSkills
    }
    val activeSkills = remember(allSkills, agentSkillState.activeSkillIds) {
        allSkills.filter { it.id in agentSkillState.activeSkillIds }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var composerText by remember { mutableStateOf("") }
    var activeAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var isLoadingAttachment by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showGitHubSheet by remember { mutableStateOf(false) }
    var showNeuralBrainSheet by remember { mutableStateOf(false) }
    var showSkillsSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showUsageSheet by remember { mutableStateOf(false) }
    var showAvatarStudioSheet by remember { mutableStateOf(false) }
    var exportTargetThread by remember { mutableStateOf<ChatThread?>(null) }
    var exportInitialScope by remember { mutableStateOf(ChatExportScope.SINGLE_THREAD) }
    var pendingSaveExport by remember { mutableStateOf<PreparedChatExport?>(null) }
    var showPersonaMenu by remember { mutableStateOf(false) }
    val gitHubClient = remember { GitHubClient() }

    val savedThreads = (threadsState as? FeedState.Success)?.data.orEmpty()
    val activeThread = remember(savedThreads, uiState.activeThreadId) {
        uiState.activeThreadId?.let { id -> savedThreads.firstOrNull { it.id == id } }
    }

    // Voice recording & speech-to-text state
    val voiceRecorder = remember(context.applicationContext) {
        VoiceRecorderManager(context.applicationContext)
    }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingElapsedSec by remember { mutableIntStateOf(0) }
    var waveformSamples by remember { mutableStateOf(List(22) { 0f }) }
    val permissionDeniedMessage = stringResource(R.string.voice_permission_denied)

    val beginVoiceRecording: () -> Unit = {
        val started = voiceRecorder.startRecording()
        if (started.isSuccess) {
            recordingElapsedSec = 0
            waveformSamples = List(22) { 0f }
            isRecordingAudio = true
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Could not access the microphone. Please check device audio.")
            }
        }
    }

    val stopAndTranscribeRecording: () -> Unit = {
        if (isRecordingAudio) {
            isRecordingAudio = false
            scope.launch {
                when (val result = voiceRecorder.stopAndReadAudio()) {
                    is VoiceRecordingResult.Success -> {
                        viewModel.transcribeVoiceAudio(
                            audioBytes = result.audio.bytes,
                            mimeType = result.audio.mimeType,
                            onTranscriptReady = { transcript ->
                                val existing = composerText.trimEnd()
                                composerText = if (existing.isEmpty()) {
                                    transcript
                                } else {
                                    "$existing $transcript"
                                }
                            },
                        )
                    }

                    is VoiceRecordingResult.TooShort -> {
                        snackbarHostState.showSnackbar(result.message)
                    }

                    is VoiceRecordingResult.Error -> {
                        snackbarHostState.showSnackbar(result.message)
                    }
                }
            }
        }
    }

    val cancelVoiceRecording: () -> Unit = {
        isRecordingAudio = false
        recordingElapsedSec = 0
        waveformSamples = List(22) { 0f }
        voiceRecorder.cancel()
    }

    DisposableEffect(voiceRecorder) {
        onDispose {
            voiceRecorder.cancel()
        }
    }

    LaunchedEffect(isRecordingAudio) {
        if (!isRecordingAudio) return@LaunchedEffect
        val startMs = System.currentTimeMillis()
        while (isRecordingAudio) {
            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
            recordingElapsedSec = elapsedSec
            val level = voiceRecorder.readNormalizedAmplitude()
            waveformSamples = waveformSamples.drop(1) + level
            if (elapsedSec >= 120) {
                stopAndTranscribeRecording()
                break
            }
            delay(75L)
        }
    }

    // Runtime RECORD_AUDIO permission request
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            beginVoiceRecording()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(permissionDeniedMessage)
            }
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            isLoadingAttachment = true
            scope.launch {
                when (val result = AttachmentProcessor.loadPhoto(context, uri)) {
                    is AttachmentLoadResult.Success -> activeAttachment = result.attachment
                    is AttachmentLoadResult.Error -> snackbarHostState.showSnackbar(result.message)
                }
                isLoadingAttachment = false
            }
        }
    }

    // Zero-permission Storage Access Framework Document Picker (PDF, TXT, MD, ZIP)
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            isLoadingAttachment = true
            scope.launch {
                when (val result = AttachmentProcessor.loadDocument(context, uri)) {
                    is AttachmentLoadResult.Success -> activeAttachment = result.attachment
                    is AttachmentLoadResult.Error -> snackbarHostState.showSnackbar(result.message)
                }
                isLoadingAttachment = false
            }
        }
    }

    // Zero-permission Storage Access Framework launchers for saving exported .md / .json files
    val handleSaveExportUri: (android.net.Uri?) -> Unit = { uri ->
        val bundle = pendingSaveExport
        pendingSaveExport = null
        if (uri != null && bundle != null) {
            scope.launch {
                val writeResult = ChatHistoryExporter.writeToDocumentUri(context, uri, bundle.content)
                if (writeResult.isSuccess) {
                    showExportSheet = false
                    viewModel.clearExportState()
                    snackbarHostState.showSnackbar("Saved ${bundle.fileName}")
                } else {
                    snackbarHostState.showSnackbar(
                        writeResult.exceptionOrNull()?.localizedMessage ?: "Failed to save export file.",
                    )
                }
            }
        }
    }

    val createMarkdownExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ChatExportFormat.MARKDOWN.mimeType),
        onResult = handleSaveExportUri,
    )

    val createJsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ChatExportFormat.JSON.mimeType),
        onResult = handleSaveExportUri,
    )

    val launchSaveExport: (PreparedChatExport) -> Unit = { bundle ->
        pendingSaveExport = bundle
        when (bundle.format) {
            ChatExportFormat.MARKDOWN -> createMarkdownExportLauncher.launch(bundle.fileName)
            ChatExportFormat.JSON -> createJsonExportLauncher.launch(bundle.fileName)
        }
    }

    val launchShareExport: (PreparedChatExport) -> Unit = { bundle ->
        scope.launch {
            val uriResult = ChatHistoryExporter.createShareableFileUri(
                context = context,
                fileName = bundle.fileName,
                content = bundle.content,
            )
            uriResult.fold(
                onSuccess = { shareUri ->
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = bundle.format.mimeType
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        putExtra(Intent.EXTRA_SUBJECT, bundle.fileName)
                        clipData = ClipData.newRawUri(bundle.fileName, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(sendIntent, "Share ${bundle.fileName}")
                    val launched = runCatching { context.startActivity(chooser) }
                    if (launched.isSuccess) {
                        showExportSheet = false
                        viewModel.clearExportState()
                    } else {
                        snackbarHostState.showSnackbar("No app available to share this file.")
                    }
                },
                onFailure = { err ->
                    snackbarHostState.showSnackbar(
                        err.localizedMessage ?: "Could not prepare file for sharing.",
                    )
                },
            )
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusBanner()
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BackHandler(enabled = isRecordingAudio) {
        cancelVoiceRecording()
    }

    val drawerContent: @Composable () -> Unit = {
        ThreadDrawerContent(
            threadsState = threadsState,
            activeThreadId = uiState.activeThreadId,
            avatarConfig = avatarConfig,
            personaAccent = personaAccent(uiState.selectedPersona),
            searchQuery = uiState.searchQuery,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onNewChat = {
                viewModel.startNewChat()
                scope.launch { drawerState.close() }
            },
            onOpenAvatarStudio = {
                showAvatarStudioSheet = true
                scope.launch { drawerState.close() }
            },
            onSelectThread = { thread ->
                viewModel.selectThread(thread)
                scope.launch { drawerState.close() }
            },
            onTogglePin = viewModel::togglePinThread,
            onRenameThread = viewModel::renameThread,
            onExportThread = { thread ->
                exportTargetThread = thread
                exportInitialScope = ChatExportScope.SINGLE_THREAD
                showExportSheet = true
                scope.launch { drawerState.close() }
            },
            onExportAllThreads = {
                exportTargetThread = activeThread
                exportInitialScope = ChatExportScope.ALL_THREADS
                showExportSheet = true
                scope.launch { drawerState.close() }
            },
            onDeleteThread = viewModel::deleteThread,
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedWidth = maxWidth >= 840.dp

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
                        ),
                        navigationIcon = {
                            if (!isExpandedWidth) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("open_drawer_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Menu,
                                        contentDescription = "Open conversation history",
                                    )
                                }
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(CircleShape)
                                        .clickable { showAvatarStudioSheet = true }
                                        .testTag("top_bar_avatar_button"),
                                ) {
                                    HumanChatAvatar(
                                        config = avatarConfig,
                                        personaAccent = personaAccent(uiState.selectedPersona),
                                        size = 34.dp,
                                        isStreaming = uiState.isStreaming,
                                        contentDescription = stringResource(R.string.action_customize_avatar),
                                    )
                                }

                                Box {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            personaAccent(uiState.selectedPersona).copy(alpha = 0.45f),
                                        ),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { showPersonaMenu = true }
                                            .testTag("persona_selector_pill"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = personaIcon(uiState.selectedPersona),
                                                contentDescription = null,
                                                tint = personaAccent(uiState.selectedPersona),
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = uiState.selectedPersona.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Switch persona mode",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showPersonaMenu,
                                        onDismissRequest = { showPersonaMenu = false },
                                    ) {
                                        BotPersona.entries.forEach { persona ->
                                            val active = persona == uiState.selectedPersona
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(
                                                            text = persona.label,
                                                            style = MaterialTheme.typography.titleSmall,
                                                        )
                                                        Text(
                                                            text = persona.tagline,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = personaIcon(persona),
                                                        contentDescription = null,
                                                        tint = personaAccent(persona),
                                                    )
                                                },
                                                trailingIcon = if (active) {
                                                    {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = "Selected",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                        )
                                                    }
                                                } else {
                                                    null
                                                },
                                                onClick = {
                                                    showPersonaMenu = false
                                                    viewModel.selectPersona(persona)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        actions = {
                            if (neuralMemoryConfig.isConfiguredAndEnabled) {
                                val activated = uiState.lastNeuralRecall?.neuronsActivated ?: 0
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            viewModel.clearNeuralMemoryStatus()
                                            showNeuralBrainSheet = true
                                        }
                                        .testTag("active_neural_memory_badge"),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        ),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Psychology,
                                                contentDescription = "Open NeuralMemory Brain",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = if (activated > 0) "NMEM $activated" else "NMEM",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                            if (providerConfig.provider != AiProvider.GEMINI) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(CircleShape)
                                        .clickable { showSettingsSheet = true }
                                        .testTag("active_provider_badge"),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                                        ),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Hub,
                                                contentDescription = "${providerConfig.provider.label} active (${providerConfig.activeExternalModelSummary()})",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = providerConfig.provider.badgeCode,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                            if (activeThread != null || savedThreads.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        exportTargetThread = activeThread
                                        exportInitialScope = if (activeThread != null) {
                                            ChatExportScope.SINGLE_THREAD
                                        } else {
                                            ChatExportScope.ALL_THREADS
                                        }
                                        showExportSheet = true
                                    },
                                    modifier = Modifier.testTag("export_chat_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.action_export_chat),
                                    )
                                }
                            }
                            IconButton(
                                onClick = viewModel::startNewChat,
                                modifier = Modifier.testTag("new_chat_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = stringResource(R.string.action_new_chat),
                                )
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.action_settings),
                                )
                            }
                        },
                    )
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val isThreadReady = (messagesState as? FeedState.Success)?.data?.threadId == uiState.activeThreadId
                    val activeMessages = remember(messagesState, uiState.activeThreadId) {
                        val loaded = (messagesState as? FeedState.Success)?.data
                        if (loaded != null && loaded.threadId == uiState.activeThreadId) {
                            loaded.messages
                        } else {
                            emptyList()
                        }
                    }
                    val threadUsageRecords = remember(uiState.sessionUsageRecords, uiState.activeThreadId) {
                        val currentId = uiState.activeThreadId
                        if (currentId == null) {
                            emptyList()
                        } else {
                            uiState.sessionUsageRecords.filter { it.threadId == currentId }
                        }
                    }
                    val conversationUsage = remember(
                        activeMessages,
                        providerConfig,
                        uiState.streamingText,
                        threadUsageRecords,
                    ) {
                        TokenUsageEstimator.estimateConversationUsage(
                            messages = activeMessages,
                            providerConfig = providerConfig,
                            streamingText = if (uiState.isStreaming) uiState.streamingText else "",
                            recordedTurnsForThread = threadUsageRecords,
                        )
                    }

                    // Compact live token usage & cost estimator header bar
                    TokenUsageHeaderBar(
                        usage = conversationUsage,
                        isStreaming = uiState.isStreaming,
                        onClick = { showUsageSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 820.dp),
                    )

                    // Main conversation or empty welcome area
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 820.dp),
                    ) {
                        when (val feed = messagesState) {
                            is FeedState.Loading -> {
                                if (uiState.isStreaming) {
                                    MessageTimeline(
                                        threadId = uiState.activeThreadId,
                                        messages = emptyList(),
                                        avatarConfig = avatarConfig,
                                        isStreaming = true,
                                        streamingText = uiState.streamingText,
                                        streamingPersona = uiState.streamingPersona,
                                        onOpenAvatarStudio = { showAvatarStudioSheet = true },
                                        onRegenerate = {},
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                                    }
                                }
                            }

                            is FeedState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ErrorNoticeCard(
                                        message = feed.message,
                                        onRetry = null,
                                        onDismiss = null,
                                    )
                                }
                            }

                            is FeedState.Success -> {
                                val loaded = feed.data
                                if (loaded.threadId != uiState.activeThreadId) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                                    }
                                } else {
                                    val messages = loaded.messages
                                    if (messages.isEmpty() && !uiState.isStreaming) {
                                        EmptyChatWelcome(
                                            userFirstName = userDisplayName.substringBefore(" ").ifBlank { "Explorer" },
                                            selectedPersona = uiState.selectedPersona,
                                            avatarConfig = avatarConfig,
                                            onOpenAvatarStudio = { showAvatarStudioSheet = true },
                                            onSelectPersona = viewModel::selectPersona,
                                            onSelectPrompt = { starter ->
                                                if (isThreadReady) {
                                                    viewModel.sendMessage(
                                                        rawPrompt = starter.prompt,
                                                        attachment = null,
                                                        personaOverride = starter.persona,
                                                    )
                                                }
                                            },
                                        )
                                    } else {
                                        MessageTimeline(
                                            threadId = uiState.activeThreadId,
                                            messages = messages,
                                            avatarConfig = avatarConfig,
                                            isStreaming = uiState.isStreaming,
                                            streamingText = uiState.streamingText,
                                            streamingPersona = uiState.streamingPersona,
                                            onOpenAvatarStudio = { showAvatarStudioSheet = true },
                                            onRegenerate = viewModel::regenerateLastReply,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Transparent inline error banner (never swallowed)
                    AnimatedVisibility(visible = uiState.errorMessage != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 820.dp)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            ErrorNoticeCard(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = if (uiState.canRetryFailedTurn) {
                                    viewModel::retryLastFailedTurn
                                } else {
                                    null
                                },
                                onDismiss = viewModel::clearError,
                            )
                        }
                    }

                    // Bottom Multimodal Chat Composer (Photos + Documents + Voice-to-Text)
                    ChatComposerBar(
                        text = composerText,
                        onTextChange = { composerText = it },
                        attachment = activeAttachment,
                        activeSkills = activeSkills,
                        isLoadingAttachment = isLoadingAttachment,
                        isStreaming = uiState.isStreaming,
                        isThreadReady = isThreadReady,
                        isRecordingAudio = isRecordingAudio,
                        recordingElapsedSec = recordingElapsedSec,
                        waveformSamples = waveformSamples,
                        isTranscribingAudio = uiState.isTranscribingAudio,
                        onPickPhoto = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onPickDocument = {
                            documentPickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "text/*",
                                    "text/markdown",
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/json",
                                    "application/octet-stream",
                                ),
                            )
                        },
                        onOpenGitHub = { showGitHubSheet = true },
                        onOpenSkills = {
                            viewModel.clearSkillStatusMessage()
                            showSkillsSheet = true
                        },
                        onRemoveSkill = viewModel::toggleSkill,
                        onStartRecording = {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                beginVoiceRecording()
                            } else {
                                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onStopRecording = stopAndTranscribeRecording,
                        onCancelRecording = cancelVoiceRecording,
                        onCancelTranscription = viewModel::cancelVoiceTranscription,
                        onRemoveAttachment = {
                            activeAttachment = null
                        },
                        onSend = {
                            val promptToSend = composerText
                            val attachmentToSend = activeAttachment
                            val accepted = viewModel.sendMessage(
                                rawPrompt = promptToSend,
                                attachment = attachmentToSend,
                            )
                            if (accepted) {
                                composerText = ""
                                activeAttachment = null
                            }
                        },
                        onStop = viewModel::stopStreaming,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 820.dp),
                    )
                }
            }
        }

        if (isExpandedWidth) {
            PermanentNavigationDrawer(
                drawerContent = drawerContent,
                content = mainScaffold,
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = drawerContent,
                content = mainScaffold,
            )
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            local = viewModel.local,
            agentPanel = { agentSession.Panel() },
            userEmail = userEmail,
            userDisplayName = userDisplayName,
            profile = profile,
            avatarConfig = avatarConfig,
            personaAccent = personaAccent(uiState.selectedPersona),
            providerConfig = providerConfig,
            neuralMemoryConfig = neuralMemoryConfig,
            providerKeyTestState = uiState.providerKeyTestState,
            neuralMemoryHealthState = uiState.neuralMemoryHealthState,
            liveOpenRouterFreeModels = uiState.liveOpenRouterFreeModels,
            isLoadingFreeModels = uiState.isLoadingFreeModels,
            freeModelsStatus = uiState.freeModelsStatus,
            currentThemeMode = currentThemeMode,
            isSaving = uiState.isSavingSettings,
            onDismiss = { showSettingsSheet = false },
            onSelectTheme = onSelectTheme,
            onOpenAvatarStudio = { showAvatarStudioSheet = true },
            onTestOpenRouterKey = viewModel::testOpenRouterKey,
            onTestOmniRouterKey = viewModel::testOmniRouterKey,
            onTestNeuralMemoryConnection = viewModel::testNeuralMemoryConnection,
            onResetProviderKeyTestState = viewModel::resetProviderKeyTestState,
            onResetNeuralMemoryHealthState = viewModel::resetNeuralMemoryHealthState,
            onRefreshOpenRouterFreeModels = viewModel::refreshOpenRouterFreeModels,
            onOpenNeuralBrainSheet = {
                viewModel.clearNeuralMemoryStatus()
                showNeuralBrainSheet = true
            },
            onSavePreferences = viewModel::savePreferences,
            onSignOut = {
                agentSession.disable()
                viewModel.stopStreaming()
                onSignOut()
            },
        )
    }

    if (showNeuralBrainSheet) {
        NeuralMemoryBrainBottomSheet(
            config = neuralMemoryConfig,
            brainStats = uiState.neuralBrainStats,
            isLoadingStats = uiState.isLoadingBrainStats,
            lastRecallResult = uiState.lastNeuralRecall,
            queryResult = uiState.neuralQueryResult,
            isQuerying = uiState.isQueryingMemory,
            isEncoding = uiState.isEncodingMemory,
            statusMessage = uiState.neuralMemoryStatus,
            onRefreshStats = viewModel::refreshNeuralBrainStats,
            onQuery = viewModel::queryNeuralMemory,
            onEncode = viewModel::encodeNeuralMemory,
            onInsertIntoPrompt = { snippet ->
                val existing = composerText.trimEnd()
                composerText = if (existing.isEmpty()) snippet else "$existing\n\n$snippet"
            },
            onOpenSettings = { showSettingsSheet = true },
            onDismiss = { showNeuralBrainSheet = false },
        )
    }

    if (showSkillsSheet) {
        SkillsPickerBottomSheet(
            allSkills = allSkills,
            activeSkillIds = agentSkillState.activeSkillIds,
            isImportingSkill = uiState.isImportingSkill,
            statusMessage = uiState.skillStatusMessage,
            onToggleSkill = viewModel::toggleSkill,
            onClearAll = viewModel::clearActiveSkills,
            onTryStarterPrompt = { skill ->
                viewModel.activateSkill(skill.id)
                if (skill.starterPrompt.isNotBlank()) {
                    composerText = skill.starterPrompt
                }
            },
            onImportFromGitHub = viewModel::importSkillFromGitHub,
            onCreateCustomSkill = viewModel::createCustomSkill,
            onDeleteCustomSkill = viewModel::deleteCustomSkill,
            onDismiss = { showSkillsSheet = false },
        )
    }

    if (showGitHubSheet) {
        GitHubExplorerBottomSheet(
            gitHubClient = gitHubClient,
            onAttachContext = { githubAttachment ->
                activeAttachment = githubAttachment
                scope.launch {
                    snackbarHostState.showSnackbar("Attached ${githubAttachment.displayName}")
                }
            },
            onDismiss = { showGitHubSheet = false },
        )
    }

    if (showExportSheet) {
        ExportChatBottomSheet(
            targetThread = exportTargetThread ?: activeThread,
            totalThreadCount = savedThreads.size,
            initialScope = exportInitialScope,
            isPreparing = uiState.isPreparingExport,
            preparedExport = uiState.preparedExport,
            exportError = uiState.exportError,
            onRequestPrepare = viewModel::prepareChatExport,
            onSaveToDevice = launchSaveExport,
            onShareFile = launchShareExport,
            onDismiss = {
                showExportSheet = false
                viewModel.clearExportState()
            },
        )
    }

    if (showUsageSheet) {
        val activeMessagesForSheet = (messagesState as? FeedState.Success)?.data
            ?.takeIf { it.threadId == uiState.activeThreadId }
            ?.messages
            .orEmpty()
        val sheetThreadRecords = uiState.activeThreadId?.let { id ->
            uiState.sessionUsageRecords.filter { it.threadId == id }
        }.orEmpty()
        val sheetUsage = TokenUsageEstimator.estimateConversationUsage(
            messages = activeMessagesForSheet,
            providerConfig = providerConfig,
            streamingText = if (uiState.isStreaming) uiState.streamingText else "",
            recordedTurnsForThread = sheetThreadRecords,
        )
        TokenUsageBottomSheet(
            conversationUsage = sheetUsage,
            sessionRecords = uiState.sessionUsageRecords,
            providerConfig = providerConfig,
            onResetSession = viewModel::resetSessionUsageCounter,
            onDismiss = { showUsageSheet = false },
        )
    }

    if (showAvatarStudioSheet) {
        AvatarCustomizerBottomSheet(
            currentConfig = avatarConfig,
            personaAccent = personaAccent(uiState.selectedPersona),
            onSaveConfig = viewModel::saveAvatarConfig,
            onDismiss = { showAvatarStudioSheet = false },
        )
    }
}

@Composable
private fun EmptyChatWelcome(
    userFirstName: String,
    selectedPersona: BotPersona,
    avatarConfig: ChatAvatarConfig,
    onOpenAvatarStudio: () -> Unit,
    onSelectPersona: (BotPersona) -> Unit,
    onSelectPrompt: (QuickPrompt) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(MaterialTheme.shapes.large),
            ) {
                AsyncImage(
                    model = R.drawable.img_empty_chat_1796832737492,
                    contentDescription = "GrokBot cosmic prism",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                ),
                            ),
                        ),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HumanChatAvatar(
                        config = avatarConfig,
                        personaAccent = personaAccent(selectedPersona),
                        size = 56.dp,
                        onClick = onOpenAvatarStudio,
                        modifier = Modifier.testTag("welcome_avatar_button"),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ready to orbit, $userFirstName?",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Chatting with ${avatarConfig.resolvedDisplayName()} · Tap avatar to style",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "PERSONA MODES",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(BotPersona.entries) { persona ->
                        val active = persona == selectedPersona
                        val accent = personaAccent(persona)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (active) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) accent else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .width(156.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelectPersona(persona) }
                                .testTag("persona_card_${persona.name.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = personaIcon(persona),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = persona.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = persona.tagline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "QUICK LAUNCH PROMPTS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        items(DefaultQuickPrompts) { starter ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onSelectPrompt(starter) }
                    .testTag("quick_prompt_${starter.persona.name.lowercase()}"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(personaAccent(starter.persona).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = personaIcon(starter.persona),
                            contentDescription = null,
                            tint = personaAccent(starter.persona),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = starter.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = starter.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = starter.persona.shortLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = personaAccent(starter.persona),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageTimeline(
    threadId: String?,
    messages: List<ChatMessage>,
    avatarConfig: ChatAvatarConfig,
    isStreaming: Boolean,
    streamingText: String,
    streamingPersona: BotPersona,
    onOpenAvatarStudio: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val listState = rememberLazyListState()

    // Track message keys already rendered in this thread so scrolling back through history
    // does not replay entrance animations, while every newly arriving message animates in smoothly.
    val alreadyRenderedKeys = remember(threadId) {
        val initial = mutableSetOf<String>()
        if (!isStreaming) {
            messages.forEachIndexed { idx, msg ->
                initial.add(msg.id.ifBlank { "msg_$idx" })
            }
        }
        initial
    }

    LaunchedEffect(messages.size, streamingText.length, isStreaming) {
        val totalItems = messages.size + if (isStreaming) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(
            items = messages,
            key = { idx, msg -> msg.id.ifBlank { "msg_$idx" } },
        ) { index, message ->
            val itemKey = message.id.ifBlank { "msg_$index" }
            val shouldAnimateEntrance = remember(threadId, itemKey) {
                alreadyRenderedKeys.add(itemKey)
            }
            val isLastAssistant = index == messages.lastIndex &&
                message.resolvedRole() == MessageRole.ASSISTANT &&
                !isStreaming

            MessageEntranceContainer(
                itemKey = itemKey,
                animateEntrance = shouldAnimateEntrance,
                modifier = Modifier.animateItem(),
            ) {
                if (message.resolvedRole() == MessageRole.USER) {
                    UserMessageBubble(message = message)
                } else {
                    AssistantMessageCard(
                        content = message.content,
                        persona = message.resolvedPersona(),
                        avatarConfig = avatarConfig,
                        isStreaming = false,
                        showRegenerate = isLastAssistant,
                        onOpenAvatarStudio = onOpenAvatarStudio,
                        onRegenerate = onRegenerate,
                    )
                }
            }
        }

        if (isStreaming) {
            item(key = "streaming_assistant_bubble") {
                MessageEntranceContainer(
                    itemKey = "streaming_assistant_bubble",
                    animateEntrance = true,
                    modifier = Modifier.animateItem(),
                ) {
                    AssistantMessageCard(
                        content = streamingText,
                        persona = streamingPersona,
                        avatarConfig = avatarConfig,
                        isStreaming = true,
                        showRegenerate = false,
                        onOpenAvatarStudio = onOpenAvatarStudio,
                        onRegenerate = {},
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageEntranceContainer(
    itemKey: String,
    animateEntrance: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val visibleState = remember(itemKey) {
        MutableTransitionState(!animateEntrance).apply {
            targetState = true
        }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight / 3).coerceIn(28, 120) },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ) + fadeIn(
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        ),
        exit = fadeOut(animationSpec = tween(durationMillis = 150)),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
    ) {
        content()
    }
}

@Composable
private fun UserMessageBubble(message: ChatMessage) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 6.dp,
            ),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 320.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (message.hasAttachment) {
                    val label = message.attachmentLabel.ifBlank { "Attachment included" }
                    val badgeIcon = when {
                        label.contains(".pdf", ignoreCase = true) -> Icons.Rounded.PictureAsPdf
                        label.contains(".zip", ignoreCase = true) -> Icons.Rounded.FolderZip
                        label.startsWith("Photo", ignoreCase = true) -> Icons.Rounded.Image
                        else -> Icons.Rounded.Description
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = badgeIcon,
                                contentDescription = "Attachment",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageCard(
    content: String,
    persona: BotPersona,
    avatarConfig: ChatAvatarConfig,
    isStreaming: Boolean,
    showRegenerate: Boolean,
    onOpenAvatarStudio: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(content) { mutableStateOf(false) }
    val accent = personaAccent(persona)

    val bubblePulse = if (isStreaming) {
        val transition = rememberInfiniteTransition(label = "assistant_bubble_pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bubble_glow_phase",
        ).value
    } else {
        0f
    }

    val borderColor = if (isStreaming) {
        accent.copy(alpha = 0.28f + 0.54f * bubblePulse)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val bubbleGlowBrush = if (isStreaming) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.04f + 0.07f * bubblePulse),
                Color.Transparent,
            ),
        )
    } else {
        null
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isStreaming) 1.25.dp else 1.dp,
            color = borderColor,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .then(
                if (isStreaming) {
                    Modifier.testTag("ai_typing_indicator_bubble")
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (bubbleGlowBrush != null) {
                        Modifier.background(bubbleGlowBrush)
                    } else {
                        Modifier
                    },
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HumanChatAvatar(
                    config = avatarConfig,
                    personaAccent = accent,
                    size = 32.dp,
                    isStreaming = isStreaming,
                    onClick = onOpenAvatarStudio,
                )
                Text(
                    text = avatarConfig.resolvedDisplayName(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = persona.shortLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (isStreaming) {
                    Spacer(modifier = Modifier.weight(1f))
                    PulsingStreamDot(color = accent)
                }
            }

            if (isStreaming && content.isBlank()) {
                TypingPulseIndicator(
                    accent = accent,
                    personaLabel = persona.label,
                    pulsePhase = bubblePulse,
                )
            } else {
                MarkdownContent(
                    text = if (isStreaming) "$content ▍" else content,
                    textColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (!isStreaming && content.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(content))
                            copied = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (copied) R.string.action_copied else R.string.action_copy),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    if (showRegenerate) {
                        TextButton(
                            onClick = onRegenerate,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("regenerate_reply_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_regenerate),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TypingPulseIndicator(
    accent: Color,
    personaLabel: String,
    pulsePhase: Float,
) {
    val transition = rememberInfiniteTransition(label = "typing_dots_wave")

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.08f + 0.06f * pulsePhase),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.2f + 0.25f * pulsePhase)),
        modifier = Modifier.graphicsLayer {
            val breathe = 0.99f + 0.015f * pulsePhase
            scaleX = breathe
            scaleY = breathe
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(3) { index ->
                    val dotProgress by transition.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(
                                durationMillis = 680,
                                easing = FastOutSlowInEasing,
                            ),
                            repeatMode = RepeatMode.Reverse,
                            initialStartOffset = StartOffset(index * 160),
                        ),
                        label = "typing_dot_$index",
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .graphicsLayer {
                                val s = 0.68f + 0.48f * dotProgress
                                scaleX = s
                                scaleY = s
                                translationY = -3.dp.toPx() * dotProgress
                                alpha = 0.30f + 0.70f * dotProgress
                            }
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }

            Text(
                text = "Thinking in $personaLabel...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = 0.72f + 0.28f * pulsePhase,
                ),
            )
        }
    }
}

@Composable
private fun PulsingStreamDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "stream_pulse")
    val coreScale by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_core_scale",
    )
    val rippleProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_ripple",
    )

    Box(
        modifier = Modifier.size(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .scale(1f + 0.95f * rippleProgress)
                .alpha((1f - rippleProgress) * 0.55f)
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(8.dp)
                .scale(coreScale)
                .clip(CircleShape)
                .background(color),
        )
    }
}

@Composable
private fun ErrorNoticeCard(
    message: String,
    onRetry: (() -> Unit)?,
    onDismiss: (() -> Unit)?,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("retry_message_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_retry),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss error",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    attachment: ChatAttachment?,
    activeSkills: List<AgentSkill>,
    isLoadingAttachment: Boolean,
    isStreaming: Boolean,
    isThreadReady: Boolean,
    isRecordingAudio: Boolean,
    recordingElapsedSec: Int,
    waveformSamples: List<Float>,
    isTranscribingAudio: Boolean,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenSkills: () -> Unit,
    onRemoveSkill: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onCancelTranscription: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trimmedLength = text.trim().length
    val isOverCharLimit = trimmedLength > MAX_USER_PROMPT_CHARS
    val showCharCounter = trimmedLength >= 25_000

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedVisibility(visible = activeSkills.isNotEmpty()) {
                ActiveSkillsStrip(
                    activeSkills = activeSkills,
                    onRemoveSkill = onRemoveSkill,
                    onOpenPicker = onOpenSkills,
                )
            }

            AnimatedVisibility(visible = attachment != null || isLoadingAttachment) {
                AttachmentPreviewChip(
                    attachment = attachment,
                    isLoading = isLoadingAttachment,
                    onRemove = onRemoveAttachment,
                )
            }

            AnimatedVisibility(visible = isTranscribingAudio) {
                VoiceTranscribingStrip(onCancel = onCancelTranscription)
            }

            if (isRecordingAudio) {
                VoiceRecordingStrip(
                    elapsedSeconds = recordingElapsedSec,
                    amplitudes = waveformSamples,
                    onCancel = onCancelRecording,
                    onStopAndTranscribe = onStopRecording,
                )
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    isError = isOverCharLimit,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.composer_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_input"),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(
                        onClick = onPickDocument,
                        enabled = !isStreaming && !isLoadingAttachment && !isTranscribingAudio,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("attach_document_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = stringResource(R.string.action_attach_document),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = onPickPhoto,
                        enabled = !isStreaming && !isLoadingAttachment && !isTranscribingAudio,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("attach_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = stringResource(R.string.action_attach_photo),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }

                    IconButton(
                        onClick = onOpenGitHub,
                        enabled = !isStreaming && !isLoadingAttachment && !isTranscribingAudio,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("attach_github_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = stringResource(R.string.action_attach_github),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = onOpenSkills,
                        enabled = !isStreaming && !isTranscribingAudio,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_skills_picker_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = stringResource(R.string.action_open_skills),
                                tint = if (activeSkills.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                            )
                            if (activeSkills.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(16.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = activeSkills.size.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (showCharCounter) {
                        Text(
                            text = "$trimmedLength / $MAX_USER_PROMPT_CHARS",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOverCharLimit) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .testTag("prompt_char_counter"),
                        )
                    }

                    IconButton(
                        onClick = onStartRecording,
                        enabled = !isStreaming && !isLoadingAttachment && !isTranscribingAudio,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("record_audio_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.action_record_audio),
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                    }

                    val canSend = isThreadReady &&
                        (text.isNotBlank() || attachment != null) &&
                        !isOverCharLimit &&
                        !isLoadingAttachment &&
                        !isTranscribingAudio
                    FilledIconButton(
                        onClick = { if (isStreaming) onStop() else onSend() },
                        enabled = isStreaming || canSend,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isStreaming) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (isStreaming) {
                                MaterialTheme.colorScheme.onError
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_message_button"),
                    ) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(
                                if (isStreaming) R.string.action_stop else R.string.action_send,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreviewChip(
    attachment: ChatAttachment?,
    isLoading: Boolean,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("attachment_preview_chip"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Reading attachment...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }

                attachment is ChatAttachment.Image -> {
                    AsyncImage(
                        model = attachment.uri,
                        contentDescription = "Attached photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Photo ready for visual analysis",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }

                attachment != null -> {
                    val (icon, tint, subtitle) = when (attachment) {
                        is ChatAttachment.Pdf -> Triple(
                            Icons.Rounded.PictureAsPdf,
                            MaterialTheme.colorScheme.tertiary,
                            "PDF document · ${attachment.badgeLabel.substringAfter(" · ", "Ready")}",
                        )

                        is ChatAttachment.ZipArchive -> Triple(
                            Icons.Rounded.FolderZip,
                            MaterialTheme.colorScheme.primary,
                            buildString {
                                append(if (attachment.isPartial) "ZIP partial preview · " else "ZIP archive · ")
                                append(attachment.totalFiles)
                                if (attachment.scanTruncated) append("+")
                                append(" files (")
                                append(attachment.readableFiles)
                                append(" extracted)")
                            },
                        )

                        is ChatAttachment.TextDocument -> Triple(
                            Icons.Rounded.Description,
                            MaterialTheme.colorScheme.secondary,
                            buildString {
                                append(if (attachment.kind == AttachmentKind.MARKDOWN) "Markdown" else "Text document")
                                append(" · ")
                                append(attachment.badgeLabel.substringAfter(" · ", "Ready"))
                                if (attachment.truncated) append(" · trimmed")
                            },
                        )

                        is ChatAttachment.GitHubContext -> Triple(
                            Icons.Rounded.Code,
                            MaterialTheme.colorScheme.primary,
                            buildString {
                                append("GitHub ")
                                append(attachment.contextType)
                                append(" · ")
                                append(attachment.repoFullName)
                                if (attachment.truncated) append(" · trimmed")
                            },
                        )

                        is ChatAttachment.Image -> Triple(
                            Icons.Rounded.Image,
                            MaterialTheme.colorScheme.secondary,
                            "Image",
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!isLoading) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("remove_attachment_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove attachment",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun personaAccent(persona: BotPersona): Color = when (persona) {
    BotPersona.REGULAR -> MaterialTheme.colorScheme.onSurface
    BotPersona.WITTY -> MaterialTheme.colorScheme.primary
    BotPersona.DEEP -> MaterialTheme.colorScheme.secondary
    BotPersona.CODER -> MaterialTheme.colorScheme.tertiary
}

private fun personaIcon(persona: BotPersona): ImageVector = when (persona) {
    BotPersona.REGULAR -> Icons.Rounded.Bolt
    BotPersona.WITTY -> Icons.Rounded.AutoAwesome
    BotPersona.DEEP -> Icons.Rounded.Psychology
    BotPersona.CODER -> Icons.Rounded.Code
}
