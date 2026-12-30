package com.example.agent

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.ui.chat.ChatViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.WeakHashMap

private val sessionCache = WeakHashMap<ChatViewModel, AgentSession>()

/**
 * ViewModel-scoped session hosted via [OfficeProcessHost] so screen rotation, split-screen,
 * and (when Always-On in Background is enabled) app switches / Recents swipes never tear down
 * active loopback listeners. Listeners shut down automatically on sign-out, when Darren taps
 * Revoke/Stop, or when the Activity finishes with Always-On disabled.
 */
@Composable
internal fun rememberAgentSession(vm: ChatViewModel): AgentSession {
    val context = LocalContext.current.applicationContext
    return synchronized(sessionCache) {
        sessionCache.getOrPut(vm) {
            AgentSession(context, vm, vm.viewModelScope).also { created ->
                vm.addCloseable(Closeable { created.shutdown() })
            }
        }
    }
}

internal class AgentSession(
    private val context: Context,
    private val vm: ChatViewModel,
    private val scope: CoroutineScope,
) {
    private val backgroundPreferences = OfficeBackgroundPreferences(context.applicationContext)
    private val powerManager: PowerManager? =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var sharedWorkspace: AgentWorkspace? = null
    private var workspaceFeedsJob: Job? = null

    private var adminServer by mutableStateOf<LocalAgentServer?>(null)
    private var adminJob by mutableStateOf<Job?>(null)
    private var adminFailed by mutableStateOf(false)

    private var mamaServer by mutableStateOf<LocalAgentServer?>(null)
    private var mamaJob by mutableStateOf<Job?>(null)
    private var mamaFailed by mutableStateOf(false)

    private var sevenServer by mutableStateOf<LocalAgentServer?>(null)
    private var sevenJob by mutableStateOf<Job?>(null)
    private var sevenFailed by mutableStateOf(false)

    var alwaysOnEnabled by mutableStateOf(false)
        private set
    private var alwaysOnNotice by mutableStateOf("")
    private var lastFlushNotice by mutableStateOf("")

    init {
        scope.launch(Dispatchers.Main.immediate) {
            backgroundPreferences.alwaysOnEnabledFlow.collect { persisted ->
                alwaysOnEnabled = persisted
                OfficeProcessHost.setAlwaysOnEnabled(persisted)
                if (persisted || activeLanesList().isNotEmpty()) {
                    syncKeepAliveService()
                }
            }
        }
    }

    private fun ensureWorkspace(): AgentWorkspace {
        val existing = sharedWorkspace
        if (existing != null) return existing
        val created = AgentWorkspace(context, vm)
        sharedWorkspace = created
        workspaceFeedsJob?.cancel()
        workspaceFeedsJob = scope.launch(Dispatchers.Main.immediate) {
            created.subscribe(this)
            awaitCancellation()
        }
        return created
    }

    private fun activeLanesList(): List<OfficeLane> = buildList {
        if (adminJob != null) add(OfficeLane.ADMIN)
        if (mamaJob != null) add(OfficeLane.MAMA)
        if (sevenJob != null) add(OfficeLane.SEVEN)
    }

    private fun syncKeepAliveService(forceStop: Boolean = false): Boolean {
        val active = activeLanesList()
        val keepAlwaysOn = !forceStop && alwaysOnEnabled
        if (active.isEmpty() && !keepAlwaysOn) {
            OfficeLaneKeepAliveService.registerRevokeCallback(null)
            OfficeLaneKeepAliveService.registerStopAlwaysOnCallback(null)
        } else {
            OfficeLaneKeepAliveService.registerRevokeCallback {
                scope.launch(Dispatchers.Main.immediate) { disableAll() }
            }
            OfficeLaneKeepAliveService.registerStopAlwaysOnCallback {
                scope.launch(Dispatchers.Main.immediate) {
                    alwaysOnEnabled = false
                    OfficeProcessHost.setAlwaysOnEnabled(false)
                    disableAll()
                    alwaysOnNotice = "Always-On stopped from notification."
                    scope.launch { backgroundPreferences.setAlwaysOnEnabled(false) }
                }
            }
        }
        return OfficeLaneKeepAliveService.syncState(context, active, alwaysOn = keepAlwaysOn)
    }

    private fun cleanupWorkspaceIfIdle(forceStop: Boolean = false) {
        syncKeepAliveService(forceStop = forceStop)
        if (adminJob == null && mamaJob == null && sevenJob == null) {
            workspaceFeedsJob?.cancel()
            workspaceFeedsJob = null
            sharedWorkspace = null
        }
    }

    fun setAlwaysOnBackground(enabled: Boolean) {
        alwaysOnNotice = ""
        alwaysOnEnabled = enabled
        OfficeProcessHost.setAlwaysOnEnabled(enabled)
        val started = syncKeepAliveService()
        if (enabled && !started) {
            alwaysOnEnabled = false
            OfficeProcessHost.setAlwaysOnEnabled(false)
            alwaysOnNotice = "Could not start Always-On background service. Allow notifications and try again."
            scope.launch { backgroundPreferences.setAlwaysOnEnabled(false) }
            return
        }
        scope.launch { backgroundPreferences.setAlwaysOnEnabled(enabled) }
        alwaysOnNotice = if (enabled) {
            "Always-On active — GrokBot Office will stay running in the background for overnight Mama & Seven tasks."
        } else {
            "Always-On disabled — Office lanes will close when GrokBot exits."
        }
    }

    private fun enableLane(lane: OfficeLane) {
        when (lane) {
            OfficeLane.ADMIN -> if (adminJob != null) return else adminFailed = false
            OfficeLane.MAMA -> if (mamaJob != null) return else mamaFailed = false
            OfficeLane.SEVEN -> if (sevenJob != null) return else sevenFailed = false
        }
        val job = scope.launch(Dispatchers.IO) {
            try {
                LocalAgentServer(powerManager = powerManager).use { listener ->
                    withContext(Dispatchers.Main) {
                        val workspace = ensureWorkspace()
                        listener.start { request -> workspace.dispatch(request, lane) }
                        when (lane) {
                            OfficeLane.ADMIN -> adminServer = listener
                            OfficeLane.MAMA -> mamaServer = listener
                            OfficeLane.SEVEN -> sevenServer = listener
                        }
                        awaitCancellation()
                    }
                }
            } catch (_: IOException) {
                withContext(Dispatchers.Main) {
                    when (lane) {
                        OfficeLane.ADMIN -> adminFailed = true
                        OfficeLane.MAMA -> mamaFailed = true
                        OfficeLane.SEVEN -> sevenFailed = true
                    }
                    disableLane(lane)
                }
            }
        }
        when (lane) {
            OfficeLane.ADMIN -> adminJob = job
            OfficeLane.MAMA -> mamaJob = job
            OfficeLane.SEVEN -> sevenJob = job
        }
        syncKeepAliveService()
    }

    fun disableLane(lane: OfficeLane) {
        when (lane) {
            OfficeLane.ADMIN -> {
                adminJob?.cancel()
                adminJob = null
                adminServer?.close()
                adminServer = null
            }
            OfficeLane.MAMA -> {
                mamaJob?.cancel()
                mamaJob = null
                mamaServer?.close()
                mamaServer = null
                vm.stopStreaming()
            }
            OfficeLane.SEVEN -> {
                sevenJob?.cancel()
                sevenJob = null
                sevenServer?.close()
                sevenServer = null
                vm.stopStreaming()
            }
        }
        cleanupWorkspaceIfIdle()
    }

    fun flushLaneNow(lane: OfficeLane) {
        scope.launch {
            val ws = sharedWorkspace ?: AgentWorkspace(context, vm)
            val result = runCatching { ws.flushLane(lane) }.getOrNull()
            val count = result?.optInt("flushedThreads", 0) ?: 0
            lastFlushNotice = "${lane.displayName} Episodic Flush complete ($count ephemeral thread(s) cleared, skills & budget reset)."
        }
    }

    fun disable() = disableAll()

    fun disableAll() {
        disableLane(OfficeLane.MAMA)
        disableLane(OfficeLane.SEVEN)
        disableLane(OfficeLane.ADMIN)
    }

    internal fun shutdown() {
        adminJob?.cancel()
        adminJob = null
        adminServer?.close()
        adminServer = null

        mamaJob?.cancel()
        mamaJob = null
        mamaServer?.close()
        mamaServer = null

        sevenJob?.cancel()
        sevenJob = null
        sevenServer?.close()
        sevenServer = null

        vm.stopStreaming()
        cleanupWorkspaceIfIdle(forceStop = true)
    }

    private fun copyToClipboard(ctx: Context, label: String, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, "$label copied", Toast.LENGTH_SHORT).show()
    }

    @Composable
    fun Panel() {
        val ctx = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Local agent & Office lanes (127.0.0.1 only)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Each lane gets its own ephemeral loopback port, RAM-only 256-bit key, budget, and one-tap kill switch. Turn on Always-On in Background below to keep active lanes awake overnight for Mama & Seven.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AlwaysOnBackgroundCard(ctx = ctx)

            // 1. Admin Lane (Darren's full bridge)
            LaneCard(
                title = "Admin Local Agent (Full Control)",
                subtitle = "Full workspace access for Darren's trusted CLI/MCP tools. Manual kill switch only.",
                server = adminServer,
                isRunning = adminJob != null,
                failed = adminFailed,
                envPrefix = "GROKBOT",
                onToggle = { if (adminJob == null) enableLane(OfficeLane.ADMIN) else disableLane(OfficeLane.ADMIN) },
                onCopyKeyIn = null,
                onCopyExport = { s ->
                    copyToClipboard(ctx, "Admin export", "export GROKBOT_PORT=${s.port} GROKBOT_TOKEN=${s.token}")
                },
                onFlush = null,
            )

            HorizontalDivider()

            // 2. Mama Office Lane (OFF by default, draft-only, zero Seven/Titan access)
            LaneCard(
                title = "Mama Office Lane (Draft-Only)",
                subtitle = "On-demand or Always-On · workspace [mama-office] · max 8 turns · blocks Seven/Titan & destructive tools.",
                server = mamaServer,
                isRunning = mamaJob != null,
                failed = mamaFailed,
                envPrefix = "MAMA_OFFICE",
                onToggle = { if (mamaJob == null) enableLane(OfficeLane.MAMA) else disableLane(OfficeLane.MAMA) },
                onCopyKeyIn = { s ->
                    copyToClipboard(
                        ctx,
                        "Mama Office key-in",
                        OfficeLanePolicy.formatKeyInBundle(OfficeLane.MAMA, s.port, s.token),
                    )
                },
                onCopyExport = { s ->
                    copyToClipboard(ctx, "Mama Office export", "export GROKBOT_PORT=${s.port} GROKBOT_TOKEN=${s.token}")
                },
                onFlush = { flushLaneNow(OfficeLane.MAMA) },
            )

            // 3. Seven Office Lane (OFF by default, draft-only, Home-Silo + Zero-Relay + Episodic Flush)
            LaneCard(
                title = "Seven Office Lane (Draft-Only)",
                subtitle = "On-demand or Always-On · workspace [seven-office] · max 8 turns · Home-Silo Lock, Zero-Relay Guard & Episodic Flush.",
                server = sevenServer,
                isRunning = sevenJob != null,
                failed = sevenFailed,
                envPrefix = "SEVEN_OFFICE",
                onToggle = { if (sevenJob == null) enableLane(OfficeLane.SEVEN) else disableLane(OfficeLane.SEVEN) },
                onCopyKeyIn = { s ->
                    copyToClipboard(
                        ctx,
                        "Seven Office key-in",
                        OfficeLanePolicy.formatKeyInBundle(OfficeLane.SEVEN, s.port, s.token),
                    )
                },
                onCopyExport = { s ->
                    copyToClipboard(ctx, "Seven Office export", "export GROKBOT_PORT=${s.port} GROKBOT_TOKEN=${s.token}")
                },
                onFlush = { flushLaneNow(OfficeLane.SEVEN) },
            )

            if (lastFlushNotice.isNotBlank()) {
                Text(
                    text = lastFlushNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            HorizontalDivider()
            SisterNotepadPanel(ctx = ctx)
        }
    }

    @Composable
    private fun AlwaysOnBackgroundCard(ctx: Context) {
        val serviceRunning by OfficeLaneKeepAliveService.isRunning.collectAsStateWithLifecycle()
        val activeLanes = activeLanesList()
        val statusLabel = OfficeLaneKeepAliveService.formatStatusLabel(
            activeLanes = activeLanes,
            alwaysOn = alwaysOnEnabled,
            running = serviceRunning,
        )

        var batteryUnrestricted by remember(ctx) {
            mutableStateOf(OfficeLaneKeepAliveService.isIgnoringBatteryOptimizations(ctx))
        }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, ctx) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    batteryUnrestricted = OfficeLaneKeepAliveService.isIgnoringBatteryOptimizations(ctx)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val notificationPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (granted) {
                setAlwaysOnBackground(true)
            } else {
                alwaysOnNotice = "Notifications permission is required to keep GrokBot Office running in the background."
            }
        }

        val badgeColor = when {
            alwaysOnEnabled -> MaterialTheme.colorScheme.primary
            activeLanes.isNotEmpty() -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(
                1.dp,
                if (alwaysOnEnabled) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("office_always_on_card"),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Always-On in Background",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Keeps GrokBot Office & active 127.0.0.1 lanes awake overnight for Mama & Seven's automatic scheduled tasks (survives screen lock, Back exit, and Recents swipe).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = alwaysOnEnabled,
                        onCheckedChange = { wantOn ->
                            if (wantOn) {
                                val hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                                    ContextCompat.checkSelfPermission(
                                        ctx,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) == PackageManager.PERMISSION_GRANTED
                                if (hasNotifPerm) {
                                    setAlwaysOnBackground(true)
                                } else {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                setAlwaysOnBackground(false)
                            }
                        },
                        modifier = Modifier.testTag("office_always_on_switch"),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("office_always_on_status"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (batteryUnrestricted) {
                            "Battery: Unrestricted · Ready for overnight Doze"
                        } else {
                            "Battery: Optimized · Allow unrestricted so Doze won't pause overnight tasks"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (batteryUnrestricted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    if (!batteryUnrestricted) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(OfficeLaneKeepAliveService.buildBatteryOptimizationIntent(ctx))
                                }.onFailure {
                                    alwaysOnNotice = "Open Android App Info → Battery → Unrestricted for GrokBot."
                                }
                            },
                            modifier = Modifier.testTag("office_battery_unrestricted_button"),
                        ) {
                            Text("Unrestricted")
                        }
                    }
                }

                if (alwaysOnNotice.isNotBlank()) {
                    Text(
                        text = alwaysOnNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    @Composable
    private fun SisterNotepadPanel(ctx: Context) {
        val store = remember(ctx) {
            OfficeNotepadStore(File(ctx.applicationContext.filesDir, OfficeNotepadStore.FILE_NAME))
        }
        var notes by remember { mutableStateOf(store.listNotes()) }
        var page by remember { mutableStateOf(0) }
        var draftTitle by remember { mutableStateOf("") }
        var draftBody by remember { mutableStateOf("") }
        var notepadNotice by remember { mutableStateOf("") }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Sister Notepad (Mama ↔ Seven)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Plain-text shared corkboard inside GrokBot. Mama and Seven can read & post here while keeping private vaults/threads strictly isolated. Only Darren can delete or clear notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it.take(OfficeNotepadStore.MAX_TITLE_CHARS) },
                    label = { Text("Note title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draftBody,
                    onValueChange = { draftBody = it },
                    supportingText = { Text("${draftBody.length} / ${OfficeNotepadStore.MAX_BODY_CHARS} characters") },
                    isError = draftBody.length > OfficeNotepadStore.MAX_BODY_CHARS,
                    label = { Text("Leave a note as Darren") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                store.postNote(OfficeLane.ADMIN, draftTitle, draftBody, "Both")
                            }.onSuccess {
                                draftTitle = ""
                                page = 0
                                draftBody = ""
                                notes = store.listNotes()
                                notepadNotice = "Posted note (${it.id})."
                            }.onFailure {
                                notepadNotice = it.message ?: "Could not post note."
                            }
                        },
                        enabled = draftBody.isNotBlank() && draftBody.length <= OfficeNotepadStore.MAX_BODY_CHARS,
                    ) {
                        Text("Post Note")
                    }
                    OutlinedButton(onClick = {
                        notes = store.listNotes()
                        notepadNotice = "Refreshed (${notes.size} note(s))."
                    }) {
                        Text("Refresh")
                    }
                    if (notes.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                val removed = store.clearAll()
                                notes = emptyList()
                                notepadNotice = "Cleared $removed note(s)."
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("Clear All")
                        }
                    }
                }

                if (notepadNotice.isNotBlank()) {
                    Text(
                        text = notepadNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (notes.isEmpty()) {
                    Text(
                        text = "No notes posted yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val lastPage = (notes.size - 1).coerceAtLeast(0) / 10
                    val currentPage = page.coerceIn(0, lastPage)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { page = currentPage - 1 }, enabled = currentPage > 0) { Text("Newer") }
                        Text("${currentPage + 1} / ${lastPage + 1}")
                        OutlinedButton(onClick = { page = currentPage + 1 }, enabled = currentPage < lastPage) { Text("Older") }
                    }
                    notes.drop(currentPage * 10).take(10).forEach { note ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "${note.author} → ${note.recipient} · ${note.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                SelectionContainer {
                                    Text(
                                        text = note.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = note.createdAtUtc.take(19).replace('T', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            store.deleteNote(note.id)
                                            notes = store.listNotes()
                                            notepadNotice = "Deleted ${note.id}."
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error,
                                        ),
                                    ) {
                                        Text("Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LaneCard(
        title: String,
        subtitle: String,
        server: LocalAgentServer?,
        isRunning: Boolean,
        failed: Boolean,
        envPrefix: String,
        onToggle: () -> Unit,
        onCopyKeyIn: ((LocalAgentServer) -> Unit)?,
        onCopyExport: (LocalAgentServer) -> Unit,
        onFlush: (() -> Unit)?,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (server != null) {
                    Text(
                        text = "127.0.0.1:${server.port} · $envPrefix active (manual kill switch)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    SelectionContainer {
                        Text(
                            text = server.token,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onCopyKeyIn != null) {
                            OutlinedButton(onClick = { onCopyKeyIn(server) }) {
                                Text("Copy Key-In")
                            }
                        }
                        OutlinedButton(onClick = { onCopyExport(server) }) {
                            Text("Copy Export")
                        }
                    }
                }
                if (failed) {
                    Text(
                        "Could not open loopback socket.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onToggle,
                        colors = if (isRunning) {
                            ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        } else {
                            ButtonDefaults.outlinedButtonColors()
                        },
                    ) {
                        Text(if (isRunning) "Revoke & Close" else "Mint & Enable")
                    }
                    if (onFlush != null) {
                        OutlinedButton(onClick = onFlush) {
                            Text("Flush Session")
                        }
                    }
                }
            }
        }
    }
}
