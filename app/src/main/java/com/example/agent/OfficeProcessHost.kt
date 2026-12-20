package com.example.agent

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * Process-scoped [ViewModelStoreOwner] for the active GrokBot workspace so that when
 * "Always-On in Background" is enabled, closing [com.example.MainActivity] (Back press,
 * Recents swipe, or background Activity destruction) does NOT cancel `ChatViewModel` or tear
 * down active `127.0.0.1` Office lanes overnight.
 *
 * Security & lifecycle invariants:
 * - When Always-On is OFF (default), [onMainActivityDestroyed] clears the store immediately,
 *   preserving exact Activity-scoped cleanup behavior.
 * - Sign-out ([clearAll]) ALWAYS revokes all Office lanes, clears the store, and stops the
 *   foreground service regardless of Always-On state.
 */
internal object OfficeProcessHost {

    private data class WorkspaceKey(val userId: String, val local: Boolean)

    private var currentKey: WorkspaceKey? = null
    private var store: ViewModelStore? = null
    private var owner: ViewModelStoreOwner? = null
    private var alwaysOnEnabled: Boolean = false

    @Synchronized
    fun setAlwaysOnEnabled(enabled: Boolean) {
        alwaysOnEnabled = enabled
    }

    @Synchronized
    fun isAlwaysOnEnabled(): Boolean = alwaysOnEnabled

    @Synchronized
    fun viewModelStoreOwnerFor(userId: String, local: Boolean): ViewModelStoreOwner {
        val requested = WorkspaceKey(userId, local)
        val existingOwner = owner
        if (currentKey == requested && existingOwner != null) {
            return existingOwner
        }
        store?.clear()
        val freshStore = ViewModelStore()
        val freshOwner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore get() = freshStore
        }
        currentKey = requested
        store = freshStore
        owner = freshOwner
        return freshOwner
    }

    @Synchronized
    fun onMainActivityDestroyed(context: Context) {
        if (alwaysOnEnabled) {
            // Keep ChatViewModel, AgentSession, and loopback listeners alive overnight.
            return
        }
        clearAllLocked(context)
    }

    @Synchronized
    fun clearAll(context: Context) {
        clearAllLocked(context)
    }

    private fun clearAllLocked(context: Context) {
        store?.clear()
        store = null
        owner = null
        currentKey = null
        OfficeLaneKeepAliveService.syncState(context, emptyList(), alwaysOn = false)
    }
}
