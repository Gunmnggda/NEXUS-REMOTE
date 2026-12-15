package com.nexusremote.agent.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.nexusremote.agent.security.AgentSecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NexusReconnectJobService : JobService() {
    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val ctx = applicationContext
        val store = AgentSecureStore(ctx)
        if (store.deviceId.isNullOrBlank() || store.agentToken.isNullOrBlank()) {
            return false
        }

        jobScope.launch {
            runCatching {
                NexusForegroundService.ensureRunningAndReconnect(ctx)
                NexusForegroundService.probeHeartbeatDirect(ctx)
            }
            jobFinished(params, !NexusForegroundService.isSocketConnected)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        return !NexusForegroundService.isSocketConnected
    }

    override fun onDestroy() {
        jobScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val PERIODIC_JOB_ID = 7931
        private const val IMMEDIATE_JOB_ID = 7932

        fun schedulePeriodicAndNetworkRecovery(context: Context) {
            val ctx = context.applicationContext
            val store = AgentSecureStore(ctx)
            if (store.deviceId.isNullOrBlank() || store.agentToken.isNullOrBlank()) return
            val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val comp = ComponentName(ctx, NexusReconnectJobService::class.java)

            if (scheduler.getPendingJob(PERIODIC_JOB_ID) == null) {
                val periodic = JobInfo.Builder(PERIODIC_JOB_ID, comp)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(15 * 60 * 1000L)
                    .build()
                runCatching { scheduler.schedule(periodic) }
            }
        }

        fun scheduleImmediateNetworkJob(context: Context, delayMs: Long = 2_000L) {
            val ctx = context.applicationContext
            val store = AgentSecureStore(ctx)
            if (store.deviceId.isNullOrBlank() || store.agentToken.isNullOrBlank()) return
            val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val comp = ComponentName(ctx, NexusReconnectJobService::class.java)

            val oneShot = JobInfo.Builder(IMMEDIATE_JOB_ID, comp)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(delayMs.coerceAtLeast(500L))
                .setOverrideDeadline((delayMs + 25_000L).coerceAtLeast(10_000L))
                .setBackoffCriteria(10_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .build()
            runCatching { scheduler.schedule(oneShot) }
            schedulePeriodicAndNetworkRecovery(ctx)
        }

        fun cancelAll(context: Context) {
            val scheduler = context.applicationContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            runCatching {
                scheduler.cancel(PERIODIC_JOB_ID)
                scheduler.cancel(IMMEDIATE_JOB_ID)
            }
        }
    }
}
