package com.nexusremote.agent.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.nexusremote.agent.security.AgentSecureStore

class NexusKeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        val store = AgentSecureStore(appCtx)
        if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
            val nextDelay = if (NexusForegroundService.isSocketConnected) 25_000L else 15_000L
            scheduleNextCheck(appCtx, nextDelay)
            NexusReconnectJobService.scheduleImmediateNetworkJob(appCtx, delayMs = 2_000L)
            NexusForegroundService.ensureRunningAndReconnect(appCtx)

            val pending = goAsync()
            Thread {
                try {
                    if (!NexusForegroundService.isSocketConnected) {
                        NexusForegroundService.probeHeartbeatDirect(appCtx)
                    }
                } finally {
                    runCatching { pending.finish() }
                }
            }.start()
        }
    }

    companion object {
        private const val REQUEST_CODE = 7912
        private const val INTERVAL_MS = 20_000L

        fun scheduleNextCheck(context: Context, delayMs: Long = INTERVAL_MS) {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, NexusKeepAliveReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_500L)
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else {
                true
            }
            runCatching {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            }.onFailure {
                runCatching {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            }
        }

        fun cancel(context: Context) {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, NexusKeepAliveReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            alarmManager.cancel(pendingIntent)
        }
    }
}
