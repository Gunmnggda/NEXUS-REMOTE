package com.nexusremote.agent.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nexusremote.agent.security.AgentSecureStore

class NexusBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_USER_PRESENT ||
            action == Intent.ACTION_POWER_CONNECTED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            val appCtx = context.applicationContext
            val store = AgentSecureStore(appCtx)
            if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
                NexusForegroundService.ensureRunningAndReconnect(appCtx)
                NexusKeepAliveReceiver.scheduleNextCheck(appCtx, delayMs = 15_000L)
                NexusReconnectJobService.scheduleImmediateNetworkJob(appCtx, delayMs = 1_500L)
            }
        }
    }
}
