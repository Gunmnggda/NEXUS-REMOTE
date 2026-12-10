package com.nexusremote.agent.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.ui.AppLockOverlayActivity

class NexusAccessibilityService : AccessibilityService() {
    private lateinit var store: AgentSecureStore

    private val systemCriticalWhitelist = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = AgentSecureStore(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || systemCriticalWhitelist.contains(pkg)) return

        val lockedPackages = store.getLockedPackages()
        if (lockedPackages.contains(pkg)) {
            val intent = Intent(this, AppLockOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(AppLockOverlayActivity.EXTRA_LOCKED_PACKAGE, pkg)
            }
            startActivity(intent)
        }
    }

    override fun onInterrupt() {
        // No-op
    }
}
