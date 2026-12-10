package com.nexusremote.agent.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.ui.AppLockOverlayActivity

class NexusAccessibilityService : AccessibilityService() {
    private val store by lazy { AgentSecureStore(applicationContext) }
    private val hardware by lazy { HardwareController(applicationContext) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var barrierOverlayView: View? = null
    private var activeBlockedPackage: String? = null
    private var lastTriggerAt: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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

        // Jika layar kembali ke Launcher atau Settings, tutup overlay penghalang bila ada
        if (hardware.isSystemCriticalPackage(candidate)) {
            if (activeBlockedPackage != null && candidate != packageName) {
                removeBarrierOverlay()
            }
            currentForegroundPackage = candidate
            return
        }

        currentForegroundPackage = candidate
        enforceIfLocked(candidate)
    }

    fun enforceCurrentForegroundIfLocked(newlyLockedPackages: Collection<String>) {
        val resolved = resolveActiveApplicationPackage() ?: currentForegroundPackage ?: return
        if (newlyLockedPackages.contains(resolved) && !hardware.isSystemCriticalPackage(resolved)) {
            currentForegroundPackage = resolved
            triggerBarrier(resolved)
        }
    }

    fun dismissBarrierOverlay() {
        mainHandler.post { removeBarrierOverlay() }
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
            triggerBarrier(pkg)
        } else if (activeBlockedPackage == pkg) {
            removeBarrierOverlay()
        }
    }

    private fun triggerBarrier(pkg: String) {
        val now = System.currentTimeMillis()
        if (activeBlockedPackage == pkg && barrierOverlayView != null) return
        if (now - lastTriggerAt < 200L && activeBlockedPackage == pkg) return
        lastTriggerAt = now

        if (Settings.canDrawOverlays(this)) {
            mainHandler.post { showInstantWindowOverlay(pkg) }
        } else {
            launchLockOverlayActivity(pkg)
            // Pengaman ganda: jika Android menunda Activity latar belakang, paksa kembali ke Beranda
            mainHandler.postDelayed({
                val current = resolveActiveApplicationPackage()
                if (current == pkg && store.isPackageLocked(pkg)) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    launchLockOverlayActivity(pkg)
                }
            }, 320L)
        }
    }

    private fun showInstantWindowOverlay(pkg: String) {
        if (!store.isPackageLocked(pkg)) return
        if (activeBlockedPackage == pkg && barrierOverlayView != null) return
        removeBarrierOverlay()

        val wm = windowManager ?: (getSystemService(WINDOW_SERVICE) as WindowManager)
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val appLabel = hardware.getAppLabel(pkg)

        val root = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    removeBarrierOverlay()
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.parseColor("#EC050A18"))
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(24), dp(40), dp(24), dp(40))
        }

        val cardBg = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor("#CC0F172A"))
            setStroke(dp(1), Color.parseColor("#5538BDF8"))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = cardBg
            setPadding(dp(22), dp(26), dp(22), dp(26))
        }

        val badge = TextView(this).apply {
            text = "NEXUS PENJAGA"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#2438BDF8"))
                setStroke(1, Color.parseColor("#5538BDF8"))
            }
        }

        val title = TextView(this).apply {
            text = "Aplikasi Terkunci"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(14), 0, dp(4))
        }

        val appInfo = TextView(this).apply {
            text = "$appLabel ($pkg)"
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }

        val desc = TextView(this).apply {
            text = "Akses aplikasi ini dikunci dari NEXUS Pengendali. Gunakan Pengendali untuk membuka jarak jauh atau masukkan PIN Darurat Pemilik (berfungsi luring)."
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        }

        val pinSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 0, 0, dp(12))
        }

        val pinField = EditText(this).apply {
            hint = "Masukkan PIN Darurat (6–8 digit)"
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
            filters = arrayOf(InputFilter.LengthFilter(8))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#66020617"))
                setStroke(1, Color.parseColor("#44FFFFFF"))
            }
        }

        val errorView = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#FB7185"))
            visibility = View.GONE
            setPadding(0, dp(8), 0, dp(4))
        }

        val submitPinBtn = Button(this).apply {
            text = "Buka Aplikasi Ini"
            isAllCaps = false
            setTextColor(Color.parseColor("#040814"))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#22D3EE"))
            }
            setOnClickListener {
                val pin = pinField.text?.toString().orEmpty()
                when (val res = store.verifyEmergencyPinOffline(pin)) {
                    is AgentSecureStore.PinCheckResult.Success -> {
                        store.unlockPackages(listOf(pkg))
                        hardware.setPackagesSuspendedIfDeviceOwner(listOf(pkg), false)
                        store.queuePendingOfflineUnlock(pkg)
                        store.appendOfflineAudit("EMERGENCY_PIN_UNLOCK", pkg)
                        NexusForegroundService.flushPendingOfflineState()
                        NexusForegroundService.sendConfirmationUpdate(listOf(pkg))
                        removeBarrierOverlay()
                    }
                    is AgentSecureStore.PinCheckResult.Invalid -> {
                        store.appendOfflineAudit("EMERGENCY_PIN_FAILED", pkg)
                        errorView.text = "PIN salah (${res.remainingAttempts} percobaan tersisa)"
                        errorView.visibility = View.VISIBLE
                    }
                    is AgentSecureStore.PinCheckResult.LockedOut -> {
                        errorView.text = "Terlalu banyak percobaan salah. Coba lagi dalam ${res.secondsRemaining} detik."
                        errorView.visibility = View.VISIBLE
                    }
                    is AgentSecureStore.PinCheckResult.NotConfigured -> {
                        errorView.text = "PIN Darurat Pemilik belum dikonfigurasi."
                        errorView.visibility = View.VISIBLE
                    }
                }
            }
        }

        pinSection.addView(pinField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        pinSection.addView(errorView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        pinSection.addView(submitPinBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(46)
        ).apply { topMargin = dp(10) })

        val showPinBtn = Button(this).apply {
            text = "PIN Darurat Pemilik"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#3838BDF8"))
                setStroke(1, Color.parseColor("#8838BDF8"))
            }
            setOnClickListener {
                pinSection.visibility = if (pinSection.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }

        val homeBtn = Button(this).apply {
            text = "Kembali ke Layar Utama"
            isAllCaps = false
            setTextColor(Color.parseColor("#E2E8F0"))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#22FFFFFF"))
                setStroke(1, Color.parseColor("#44FFFFFF"))
            }
            setOnClickListener {
                removeBarrierOverlay()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }

        card.addView(badge)
        card.addView(title)
        card.addView(appInfo)
        card.addView(desc)
        card.addView(pinSection, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        card.addView(showPinBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(46)
        ).apply { bottomMargin = dp(10) })
        card.addView(homeBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(46)
        ))

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        root.addView(card, cardParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

        val added = runCatching {
            wm.addView(root, params)
            true
        }.getOrDefault(false)

        if (added) {
            barrierOverlayView = root
            activeBlockedPackage = pkg
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else {
            launchLockOverlayActivity(pkg)
        }
    }

    private fun removeBarrierOverlay() {
        val view = barrierOverlayView ?: return
        runCatching {
            windowManager?.removeViewImmediate(view)
        }
        barrierOverlayView = null
        activeBlockedPackage = null
    }

    private fun launchLockOverlayActivity(pkg: String) {
        val intent = Intent(this, AppLockOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(AppLockOverlayActivity.EXTRA_LOCKED_PACKAGE, pkg)
        }
        runCatching { startActivity(intent) }
    }

    override fun onInterrupt() {
        mainHandler.post { removeBarrierOverlay() }
        NexusForegroundService.notifyEnforcementStateChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        mainHandler.post { removeBarrierOverlay() }
        if (instance === this) instance = null
        NexusForegroundService.notifyEnforcementStateChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.post { removeBarrierOverlay() }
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
