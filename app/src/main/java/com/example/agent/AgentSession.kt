package com.example.agent

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.ui.chat.ChatViewModel
import kotlinx.coroutines.*
import java.io.IOException

@Composable
internal fun rememberAgentSession(vm: ChatViewModel): AgentSession {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val session = remember(vm) { AgentSession(context, vm, scope) }
    DisposableEffect(session) {
        onDispose { session.disable() }
    }
    return session
}

internal class AgentSession(
    private val context: Context,
    private val vm: ChatViewModel,
    private val scope: CoroutineScope,
) {
    private var server by mutableStateOf<LocalAgentServer?>(null)
    private var running by mutableStateOf<Job?>(null)
    private var failed by mutableStateOf(false)

    private fun enable() {
        if (running != null) return
        failed = false
        running = scope.launch(Dispatchers.IO) {
            try {
                LocalAgentServer().use { listener ->
                    withContext(Dispatchers.Main) {
                        val workspace = AgentWorkspace(context, vm)
                        workspace.subscribe(this)
                        listener.start(workspace::dispatch)
                        server = listener
                        awaitCancellation()
                    }
                }
            } catch (_: IOException) {
                withContext(Dispatchers.Main) {
                    failed = true
                    disable()
                }
            }
        }
    }

    fun disable() {
        running?.cancel()
        running = null
        server?.close()
        server = null
    }

    @Composable
    fun Panel() {
        Column {
            Text("Local agent control", style = MaterialTheme.typography.titleMedium)
            Text(
                "A connected agent can read, export and delete conversations, change settings, " +
                    "and use paid services. Share the session key only with trusted agents.",
                style = MaterialTheme.typography.bodyMedium,
            )
            val active = server
            if (active != null) {
                Text("Listening on 127.0.0.1 · Port " + active.port)
                Text("Select and copy the session key. Disabling access invalidates it.")
                SelectionContainer {
                    Text(active.token, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (failed) Text("Could not open the local socket.", color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { if (running == null) enable() else disable() }) {
                Text(if (running == null) "Enable local agents" else "Disable local agents")
            }
        }
    }
}
