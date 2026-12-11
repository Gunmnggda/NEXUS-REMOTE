package com.nexusremote.agent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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

    fun executeRemoteControlCommand(cmd: JSONObject): Pair<Boolean, String> {
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isKeyguardLocked == true) {
            return false to "Kendali diblokir saat layar perangkat terkunci (tidak melewati layar kunci)"
        }

        val activePkg = resolveActiveApplicationPackage()
        if (activePkg != null && store.isPackageLocked(activePkg)) {
            return false to "Aplikasi aktif sedang dikunci dan tidak dapat dikendalikan"
        }

        val command = cmd.optString("command").uppercase()
        return when (command) {
            "BACK" -> runOnMainSync {
                performGlobalAction(GLOBAL_ACTION_BACK) to "Tombol Kembali dijalankan"
            }
            "HOME" -> runOnMainSync {
                performGlobalAction(GLOBAL_ACTION_HOME) to "Tombol Beranda dijalankan"
            }
            "RECENTS" -> runOnMainSync {
                performGlobalAction(GLOBAL_ACTION_RECENTS) to "Layar Recent Apps dibuka"
            }
            "TAP" -> {
                val (px, py) = mapNormalizedPoint(cmd.optDouble("x", 0.5), cmd.optDouble("y", 0.5))
                val path = Path().apply { moveTo(px, py) }
                val stroke = GestureDescription.StrokeDescription(path, 0L, 55L)
                dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build(), "Sentuhan (Tap)")
            }
            "DOUBLE_TAP" -> {
                val (px, py) = mapNormalizedPoint(cmd.optDouble("x", 0.5), cmd.optDouble("y", 0.5))
                val p1 = Path().apply { moveTo(px, py) }
                val p2 = Path().apply { moveTo(px, py) }
                val s1 = GestureDescription.StrokeDescription(p1, 0L, 45L)
                val s2 = GestureDescription.StrokeDescription(p2, 110L, 45L)
                dispatchSingleGesture(
                    GestureDescription.Builder().addStroke(s1).addStroke(s2).build(),
                    "Ketuk Ganda"
                )
            }
            "LONG_PRESS" -> {
                val (px, py) = mapNormalizedPoint(cmd.optDouble("x", 0.5), cmd.optDouble("y", 0.5))
                val duration = cmd.optLong("durationMs", 650L).coerceIn(450L, 1800L)
                val path = Path().apply { moveTo(px, py) }
                val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
                dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build(), "Tekan Tahan")
            }
            "SWIPE", "SCROLL" -> {
                val hasEnd = cmd.has("x2") && cmd.has("y2")
                val x1n = cmd.optDouble("x", 0.5)
                val y1n = cmd.optDouble("y", 0.5)
                val (x2n, y2n) = if (hasEnd) {
                    cmd.optDouble("x2", x1n) to cmd.optDouble("y2", y1n)
                } else {
                    when (cmd.optString("direction", "DOWN").uppercase()) {
                        "UP" -> x1n to (y1n + 0.28).coerceIn(0.05, 0.95)
                        "LEFT" -> (x1n + 0.30).coerceIn(0.05, 0.95) to y1n
                        "RIGHT" -> (x1n - 0.30).coerceIn(0.05, 0.95) to y1n
                        else -> x1n to (y1n - 0.28).coerceIn(0.05, 0.95)
                    }
                }
                val (sx, sy) = mapNormalizedPoint(x1n, y1n)
                val (ex, ey) = mapNormalizedPoint(x2n, y2n)
                val duration = cmd.optLong("durationMs", if (command == "SCROLL") 260L else 280L).coerceIn(100L, 1200L)
                val path = Path().apply {
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
                dispatchSingleGesture(
                    GestureDescription.Builder().addStroke(stroke).build(),
                    if (command == "SCROLL") "Gulir Layar" else "Geser Layar"
                )
            }
            "TEXT_INPUT" -> {
                val text = cmd.optString("text")
                if (text.isBlank()) {
                    false to "Teks input kosong"
                } else {
                    performSafeTextInput(text.take(300))
                }
            }
            else -> false to "Perintah kendali tidak dikenal: $command"
        }
    }

    private fun performSafeTextInput(text: String): Pair<Boolean, String> {
        return runOnMainSync {
            val root = rootInActiveWindow ?: return@runOnMainSync (false to "Tidak ada jendela aktif untuk menerima teks")
            val targetNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root)
            if (targetNode == null) {
                return@runOnMainSync (false to "Ketuk kolom teks terlebih dahulu sebelum mengirim input")
            }

            val inputType = targetNode.inputType
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val inputClass = inputType and InputType.TYPE_MASK_CLASS
            val isPasswordType = targetNode.isPassword ||
                (inputClass == InputType.TYPE_CLASS_TEXT && (
                    variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                        variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                        variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    )) ||
                (inputClass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)

            if (isPasswordType) {
                return@runOnMainSync (false to "Input teks ke kolom kata sandi diblokir demi keamanan")
            }
            if (!targetNode.isEditable) {
                return@runOnMainSync (false to "Elemen yang fokus bukan kolom teks yang dapat diisi")
            }

            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (ok) true to "Teks dikirim ke kolom aktif" else false to "Kolom aktif menolak ACTION_SET_TEXT"
        }
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocusable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun mapNormalizedPoint(nx: Double, ny: Double): Pair<Float, Float> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val w: Int
        val h: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            w = b.width().coerceAtLeast(1)
            h = b.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            w = dm.widthPixels.coerceAtLeast(1)
            h = dm.heightPixels.coerceAtLeast(1)
        }
        val px = (nx.coerceIn(0.0, 1.0) * (w - 1)).toFloat()
        val py = (ny.coerceIn(0.0, 1.0) * (h - 1)).toFloat()
        return px to py
    }

    private fun dispatchSingleGesture(gesture: GestureDescription, label: String): Pair<Boolean, String> {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val accepted = dispatchGesture(gesture, null, null)
            return if (accepted) true to "$label dijalankan" else false to "$label ditolak oleh sistem Android"
        }
        val latch = CountDownLatch(1)
        var ok = false
        var msg = "$label waktu habis"
        mainHandler.post {
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    ok = true
                    msg = "$label selesai"
                    latch.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    ok = false
                    msg = "$label dibatalkan sistem"
                    latch.countDown()
                }
            }, mainHandler)
            if (!accepted) {
                ok = false
                msg = "$label tidak diizinkan atau Aksesibilitas belum mendukung gestur"
                latch.countDown()
            }
        }
        runCatching { latch.await(1500L, TimeUnit.MILLISECONDS) }
        return ok to msg
    }

    private fun runOnMainSync(block: () -> Pair<Boolean, String>): Pair<Boolean, String> {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return runCatching { block() }.getOrElse { false to (it.message ?: "Gagal") }
        }
        val latch = CountDownLatch(1)
        var result = false to "Gagal menjalankan perintah"
        mainHandler.post {
            result = runCatching { block() }.getOrElse { false to (it.message ?: "Gagal") }
            latch.countDown()
        }
        runCatching { latch.await(1000L, TimeUnit.MILLISECONDS) }
        return result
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
