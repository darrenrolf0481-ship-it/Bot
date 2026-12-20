package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent.OfficeProcessHost
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.core.ThemeMode
import com.example.core.ThemePreferences
import com.example.core.configureAppCheck
import com.example.ui.chat.ChatWorkspaceRoute
import com.example.ui.theme.GrokBotTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.example.data.LocalChatStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            GrokBotAppRoot()
        }
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            OfficeProcessHost.onMainActivityDestroyed(applicationContext)
        }
        super.onDestroy()
    }
}

@Composable
private fun GrokBotAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
    val themeMode by themePreferences.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)
    if (remember { FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME } }) {
        GrokBotTheme(themeMode = themeMode) {
            ChatWorkspaceRoute(
                currentUserId = LocalChatStore.USER,
                userDisplayName = "On this device",
                userEmail = "Local history · Configure a router in Settings for AI replies",
                currentThemeMode = themeMode,
                onSelectTheme = { scope.launch { themePreferences.setThemeMode(it) } },
                local = true,
                onSignOut = {},
            )
        }
        return
    }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    GrokBotTheme(themeMode = themeMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = Firebase.auth.currentUser
                },
            )
        } else {
            val uid = user.uid
            key(uid) {
                ChatWorkspaceRoute(
                    currentUserId = uid,
                    userDisplayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Explorer",
                    userEmail = user.email,
                    currentThemeMode = themeMode,
                    onSelectTheme = { mode ->
                        scope.launch { themePreferences.setThemeMode(mode) }
                    },
                    onSignOut = {
                        OfficeProcessHost.clearAll(context)
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                        )
                    },
                )
            }
        }
    }
}
