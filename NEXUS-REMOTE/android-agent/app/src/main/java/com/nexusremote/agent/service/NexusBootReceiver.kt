package com.nexusremote.agent.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.nexusremote.agent.security.AgentSecureStore

class NexusBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val store = AgentSecureStore(context.applicationContext)
            if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, NexusForegroundService::class.java)
                )
            }
        }
    }
}
