package com.nexusremote.agent.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.ui.AppLockOverlayActivity

class NexusAccessibilityService : AccessibilityService() {
    private val store by lazy { AgentSecureStore(applicationContext) }
    private val hardware by lazy { HardwareController(applicationContext) }

    @Volatile
    private var lastForegroundPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || hardware.isSystemCriticalPackage(pkg)) return

        lastForegroundPackage = pkg
        enforceIfLocked(pkg)
    }

    fun enforceCurrentForegroundIfLocked(newlyLockedPackages: Collection<String>) {
        val current = lastForegroundPackage ?: return
        if (newlyLockedPackages.contains(current) && !hardware.isSystemCriticalPackage(current)) {
            launchLockOverlay(current)
        }
    }

    private fun enforceIfLocked(pkg: String) {
        if (store.getLockedPackages().contains(pkg)) {
            launchLockOverlay(pkg)
        }
    }

    private fun launchLockOverlay(pkg: String) {
        val intent = Intent(this, AppLockOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(AppLockOverlayActivity.EXTRA_LOCKED_PACKAGE, pkg)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: NexusAccessibilityService? = null
            private set
    }
}
