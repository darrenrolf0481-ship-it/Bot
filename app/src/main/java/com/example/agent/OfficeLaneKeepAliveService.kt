package com.example.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import java.util.concurrent.atomic.AtomicReference

/**
 * Strictly on-demand foreground service that prevents Android 14+ Cached-Apps Freezer
 * from freezing GrokBot's loopback Office sockets while Darren switches to Mama or Seven.
 *
 * Home/Office discipline:
 * - OFF by default; NEVER starts on app launch or boot, ZERO timers or auto-wakes.
 * - Starts ONLY when Darren manually taps "Mint & Enable" on a lane.
 * - Stops itself immediately (`stopSelf`) when all lanes are revoked/closed or on OS FGS timeout.
 */
class OfficeLaneKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REVOKE_ALL) {
            revokeCallbackRef.get()?.invoke()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val lanesSummary = intent?.getStringExtra(EXTRA_LANES_SUMMARY).orEmpty()
            .ifBlank { "Office lane active" }

        ensureNotificationChannel()
        val notification = buildNotification(lanesSummary)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ (API 35+) dataSync FGS timeout: revoke all lanes and stop cleanly.
        revokeCallbackRef.get()?.invoke()
        stopForegroundAndSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        revokeCallbackRef.get()?.invoke()
        stopForegroundAndSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun stopForegroundAndSelf() {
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
                    "GrokBot Office Active Lane",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Keeps manually enabled loopback Office lanes responsive while using Mama or Seven."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(lanesSummary: String): Notification {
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

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("GrokBot Office Active")
            .setContentText("127.0.0.1 · $lanesSummary")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(0, "Revoke All", revokePi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "grokbot_office_lane_channel"
        private const val NOTIFICATION_ID = 48765
        private const val ACTION_REVOKE_ALL = "com.example.agent.ACTION_REVOKE_ALL_OFFICE_LANES"
        private const val EXTRA_LANES_SUMMARY = "extra_lanes_summary"

        private val revokeCallbackRef = AtomicReference<(() -> Unit)?>(null)

        fun registerRevokeCallback(callback: (() -> Unit)?) {
            revokeCallbackRef.set(callback)
        }

        fun formatActiveSummary(activeLanes: List<OfficeLane>): String =
            activeLanes.joinToString(", ") { it.displayName }

        fun syncActiveLanes(context: Context, activeLanes: List<OfficeLane>) {
            val appCtx = context.applicationContext
            if (activeLanes.isEmpty()) {
                runCatching {
                    appCtx.stopService(Intent(appCtx, OfficeLaneKeepAliveService::class.java))
                }
                return
            }
            val intent = Intent(appCtx, OfficeLaneKeepAliveService::class.java).apply {
                putExtra(EXTRA_LANES_SUMMARY, formatActiveSummary(activeLanes))
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }
    }
}
