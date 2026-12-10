package com.nexusremote.agent.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore

class NexusAccessibilityService : AccessibilityService() {
    private val store by lazy { AgentSecureStore(applicationContext) }
    private val hardware by lazy { HardwareController(applicationContext) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastTriggerPkg: String? = null
    private var lastTriggerAt: Long = 0L
    private var lastLogPkg: String? = null
    private var lastLogAt: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        NexusForegroundService.notifyEnforcementStateChanged()

        mainHandler.post {
            val active = resolveActiveApplicationPackage()
            if (active != null && store.isPackageLocked(active) && !hardware.isSystemCriticalPackage(active)) {
                currentForegroundPackage = active
                enforceIfLocked(active)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (
            event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val eventPkg = event.packageName?.toString()
        val resolvedPkg = resolveActiveApplicationPackage()
        val candidate = when {
            resolvedPkg != null && resolvedPkg != packageName && resolvedPkg != "com.android.systemui" -> resolvedPkg
            eventPkg != null && eventPkg != packageName && eventPkg != "com.android.systemui" -> eventPkg
            else -> null
        } ?: return

        if (hardware.isSystemCriticalPackage(candidate)) {
            currentForegroundPackage = candidate
            return
        }

        currentForegroundPackage = candidate
        enforceIfLocked(candidate)
    }

    fun enforceCurrentForegroundIfLocked(newlyLockedPackages: Collection<String>) {
        mainHandler.post {
            val resolved = resolveActiveApplicationPackage() ?: currentForegroundPackage ?: return@post
            if (newlyLockedPackages.contains(resolved) && !hardware.isSystemCriticalPackage(resolved)) {
                currentForegroundPackage = resolved
                forceCloseLockedApp(resolved)
            }
        }
    }

    fun dismissBarrierOverlay() {
        // Mode Force Close otomatis tidak menahan jendela penghalang tetap terbuka
    }

    private fun resolveActiveApplicationPackage(): String? {
        runCatching {
            val interactiveWindows = windows
            if (!interactiveWindows.isNullOrEmpty()) {
                val focusedApp = interactiveWindows
                    .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                    .sortedByDescending { if (it.isFocused || it.isActive) 1 else 0 }
                    .mapNotNull { it.root?.packageName?.toString() }
                    .firstOrNull { it != packageName && it != "com.android.systemui" }
                if (!focusedApp.isNullOrBlank()) return focusedApp
            }
        }
        return runCatching {
            rootInActiveWindow?.packageName?.toString()?.takeIf {
                it != packageName && it != "com.android.systemui"
            }
        }.getOrNull()
    }

    private fun enforceIfLocked(pkg: String) {
        if (store.isPackageLocked(pkg) && !hardware.isSystemCriticalPackage(pkg)) {
            forceCloseLockedApp(pkg)
        }
    }

    private fun forceCloseLockedApp(pkg: String) {
        val now = System.currentTimeMillis()
        if (lastTriggerPkg == pkg && now - lastTriggerAt < 140L) return
        lastTriggerPkg = pkg
        lastTriggerAt = now

        if (lastLogPkg != pkg || now - lastLogAt > 1800L) {
            lastLogPkg = pkg
            lastLogAt = now
            val appLabel = hardware.getAppLabel(pkg)
            store.addActivityLog(
                "Force Close Otomatis",
                "Aplikasi $appLabel ($pkg) otomatis keluar saat dibuka.",
                true
            )
        }

        mainHandler.post {
            executeExitSequence(pkg)
            mainHandler.postDelayed({ verifyAndForceExitAgain(pkg) }, 160L)
            mainHandler.postDelayed({ verifyAndForceExitAgain(pkg) }, 420L)
        }
    }

    private fun executeExitSequence(pkg: String) {
        if (!store.isPackageLocked(pkg) || hardware.isSystemCriticalPackage(pkg)) return
        runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
        hardware.forceClosePackage(pkg)
    }

    private fun verifyAndForceExitAgain(pkg: String) {
        if (!store.isPackageLocked(pkg)) return
        val current = resolveActiveApplicationPackage()
        if (current == pkg) {
            runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
            hardware.forceClosePackage(pkg)
        }
    }

    override fun onInterrupt() {
        NexusForegroundService.notifyEnforcementStateChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        NexusForegroundService.notifyEnforcementStateChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (instance === this) instance = null
        NexusForegroundService.notifyEnforcementStateChanged()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: NexusAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set
    }
}
