package com.nexusremote.agent.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.nexusremote.agent.security.AgentSecureStore

class NexusKeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        val store = AgentSecureStore(appCtx)
        if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
            runCatching {
                val svcIntent = Intent(appCtx, NexusForegroundService::class.java).apply {
                    if (!NexusForegroundService.isSocketConnected) {
                        action = NexusForegroundService.ACTION_RECONNECT_NOW
                    }
                }
                ContextCompat.startForegroundService(appCtx, svcIntent)
            }
            scheduleNextCheck(appCtx)
        }
    }

    companion object {
        private const val REQUEST_CODE = 7912
        private const val INTERVAL_MS = 45_000L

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
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                pendingIntent
            )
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
