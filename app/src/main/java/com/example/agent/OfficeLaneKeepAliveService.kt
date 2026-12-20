package com.example.agent

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Foreground service that prevents Android 14+ Cached-Apps Freezer from stalling GrokBot's
 * loopback Office sockets (`127.0.0.1`) while Darren switches to Mama or Seven or leaves
 * GrokBot Office running overnight for scheduled companion tasks.
 *
 * Uses `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` on API 34+ so Android 15/16's 6-hour `dataSync`
 * rolling timeout never kills overnight companion sessions.
 *
 * Modes:
 * - On-demand (default, Always-On OFF): starts only when Darren taps "Mint & Enable", stops
 *   immediately when all lanes close or when the app task is removed.
 * - Always-On Background (opt-in, OFF by default): stays active across app switches, screen lock,
 *   and Recents swipe so Mama & Seven's overnight scheduled tasks can reach active Office lanes
 *   and Sister Notepad until Darren revokes lanes or taps "Stop Always-On".
 */
class OfficeLaneKeepAliveService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REVOKE_ALL -> {
                revokeCallbackRef.get()?.invoke()
                if (!alwaysOnActiveRef.get()) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                // Always-On remains enabled: drop back to standby notification cleanly.
                val standbyNotification = buildNotification(
                    lanesSummary = "",
                    alwaysOn = true,
                )
                promoteToForeground(standbyNotification)
                _isRunning.value = true
                _statusText.value = formatStatusLabel(emptyList(), alwaysOn = true, running = true)
                return START_STICKY
            }

            ACTION_STOP_ALWAYS_ON -> {
                alwaysOnActiveRef.set(false)
                val stopCb = stopAlwaysOnCallbackRef.get()
                if (stopCb != null) {
                    stopCb.invoke()
                } else {
                    revokeCallbackRef.get()?.invoke()
                }
                serviceScope.launch {
                    runCatching { OfficeBackgroundPreferences(applicationContext).setAlwaysOnEnabled(false) }
                }
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val isSystemStickyRestart = intent == null
        val alwaysOn = intent?.getBooleanExtra(EXTRA_ALWAYS_ON, alwaysOnActiveRef.get())
            ?: true
        val lanesSummary = intent?.getStringExtra(EXTRA_LANES_SUMMARY).orEmpty()

        alwaysOnActiveRef.set(alwaysOn)
        ensureNotificationChannel()
        val notification = buildNotification(lanesSummary = lanesSummary, alwaysOn = alwaysOn)
        val promoted = promoteToForeground(notification)
        if (!promoted) {
            _isRunning.value = false
            _statusText.value = "OFF"
            stopSelf(startId)
            return START_NOT_STICKY
        }

        _isRunning.value = true
        _statusText.value = when {
            alwaysOn && lanesSummary.isNotBlank() -> "ACTIVE · $lanesSummary"
            alwaysOn -> "STANDBY · Waiting for lanes"
            lanesSummary.isNotBlank() -> "ON-DEMAND · $lanesSummary"
            else -> "ACTIVE"
        }

        if (isSystemStickyRestart) {
            // Verify persisted preference after a process restart so we never stay up if user disabled Always-On.
            serviceScope.launch {
                val persisted = runCatching {
                    OfficeBackgroundPreferences(applicationContext).alwaysOnEnabledFlow.first()
                }.getOrDefault(false)
                if (!persisted) {
                    alwaysOnActiveRef.set(false)
                    stopForegroundAndSelf()
                }
            }
        }

        return if (alwaysOn) START_STICKY else START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Defensive fallback if the OS ever invokes a foreground service timeout.
        revokeCallbackRef.get()?.invoke()
        stopForegroundAndSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!alwaysOnActiveRef.get()) {
            revokeCallbackRef.get()?.invoke()
            stopForegroundAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        _isRunning.value = false
        _statusText.value = "OFF"
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteToForeground(notification: Notification): Boolean {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        return runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            true
        }.getOrDefault(false)
    }

    private fun stopForegroundAndSelf() {
        _isRunning.value = false
        _statusText.value = "OFF"
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "GrokBot Office Background",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Keeps GrokBot Office loopback lanes awake in the background for Mama and Seven."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(lanesSummary: String, alwaysOn: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val revokeIntent = Intent(this, OfficeLaneKeepAliveService::class.java).apply {
            action = ACTION_REVOKE_ALL
        }
        val revokePi = PendingIntent.getService(
            this,
            101,
            revokeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopAlwaysOnIntent = Intent(this, OfficeLaneKeepAliveService::class.java).apply {
            action = ACTION_STOP_ALWAYS_ON
        }
        val stopAlwaysOnPi = PendingIntent.getService(
            this,
            102,
            stopAlwaysOnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val hasLanes = lanesSummary.isNotBlank()
        val title = when {
            alwaysOn && hasLanes -> "GrokBot Office · Always-On"
            alwaysOn -> "GrokBot Office · Always-On Standby"
            else -> "GrokBot Office Active"
        }
        val text = when {
            hasLanes -> "127.0.0.1 · $lanesSummary"
            alwaysOn -> "Background ready · Mint Mama or Seven lane in Settings"
            else -> "127.0.0.1 · Office lane active"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)

        if (hasLanes) {
            builder.addAction(0, if (alwaysOn) "Revoke Lanes" else "Revoke All", revokePi)
        }
        if (alwaysOn) {
            builder.addAction(0, "Stop Always-On", stopAlwaysOnPi)
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "grokbot_office_lane_channel"
        private const val NOTIFICATION_ID = 48765
        const val ACTION_REVOKE_ALL = "com.example.agent.ACTION_REVOKE_ALL_OFFICE_LANES"
        const val ACTION_STOP_ALWAYS_ON = "com.example.agent.ACTION_STOP_OFFICE_ALWAYS_ON"
        private const val EXTRA_LANES_SUMMARY = "extra_lanes_summary"
        private const val EXTRA_ALWAYS_ON = "extra_always_on"

        private val revokeCallbackRef = AtomicReference<(() -> Unit)?>(null)
        private val stopAlwaysOnCallbackRef = AtomicReference<(() -> Unit)?>(null)
        private val alwaysOnActiveRef = AtomicBoolean(false)

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _statusText = MutableStateFlow("OFF")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        fun isAlwaysOnActive(): Boolean = alwaysOnActiveRef.get()

        fun registerRevokeCallback(callback: (() -> Unit)?) {
            revokeCallbackRef.set(callback)
        }

        fun registerStopAlwaysOnCallback(callback: (() -> Unit)?) {
            stopAlwaysOnCallbackRef.set(callback)
        }

        fun formatActiveSummary(activeLanes: List<OfficeLane>): String =
            activeLanes.joinToString(", ") { it.displayName }

        fun formatStatusLabel(
            activeLanes: List<OfficeLane>,
            alwaysOn: Boolean,
            running: Boolean = _isRunning.value,
        ): String {
            val summary = formatActiveSummary(activeLanes)
            return when {
                alwaysOn && summary.isNotBlank() -> "ACTIVE · Always-On ($summary)"
                alwaysOn && running -> "ACTIVE · Always-On Standby"
                alwaysOn -> "STARTING · Always-On"
                summary.isNotBlank() -> "ON-DEMAND · $summary"
                else -> "OFF · Closes on exit"
            }
        }

        fun syncActiveLanes(context: Context, activeLanes: List<OfficeLane>) {
            syncState(context, activeLanes, alwaysOn = alwaysOnActiveRef.get())
        }

        fun syncState(
            context: Context,
            activeLanes: List<OfficeLane>,
            alwaysOn: Boolean,
        ): Boolean {
            val appCtx = context.applicationContext
            alwaysOnActiveRef.set(alwaysOn)
            if (activeLanes.isEmpty() && !alwaysOn) {
                _isRunning.value = false
                _statusText.value = "OFF"
                runCatching {
                    appCtx.stopService(Intent(appCtx, OfficeLaneKeepAliveService::class.java))
                }
                return true
            }
            val intent = Intent(appCtx, OfficeLaneKeepAliveService::class.java).apply {
                putExtra(EXTRA_LANES_SUMMARY, formatActiveSummary(activeLanes))
                putExtra(EXTRA_ALWAYS_ON, alwaysOn)
            }
            return runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return false
            return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
        }

        @SuppressLint("BatteryLife")
        fun buildBatteryOptimizationIntent(context: Context): Intent {
            val pkgUri = Uri.parse("package:${context.packageName}")
            val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (direct.resolveActivity(context.packageManager) != null) {
                return direct
            }
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (listIntent.resolveActivity(context.packageManager) != null) {
                return listIntent
            }
            return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
