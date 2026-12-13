package com.nexusremote.agent.live

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import org.webrtc.CapturerObserver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.ThreadUtils
import org.webrtc.VideoCapturer

/**
 * Menyimpan otorisasi MediaProjection agar pengguna cukup memberi izin Live Screen 1 kali saja.
 * - Android < 14: menyimpan resultCode + Intent di memori sehingga sesi berikutnya langsung jalan tanpa dialog ulang.
 * - Android 14+: menjaga objek MediaProjection tetap hidup dalam mode siaga bila user memilih "Selalu Izinkan".
 */
object LiveProjectionVault {
    private val lock = Any()

    private var savedResultCode: Int = Activity.RESULT_CANCELED
    private var savedDataIntent: Intent? = null
    private var activeProjection: MediaProjection? = null
    private var activeCallback: MediaProjection.Callback? = null
    private var sessionRevokedListener: (() -> Unit)? = null
    private var standbyRevokedListener: (() -> Unit)? = null

    fun saveGrant(resultCode: Int, data: Intent) {
        if (resultCode != Activity.RESULT_OK) return
        synchronized(lock) {
            savedResultCode = resultCode
            savedDataIntent = Intent(data)
        }
    }

    fun hasActiveProjection(): Boolean = synchronized(lock) { activeProjection != null }

    fun hasReusableGrant(context: Context): Boolean = synchronized(lock) {
        if (activeProjection != null) return@synchronized true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return@synchronized savedResultCode == Activity.RESULT_OK && savedDataIntent != null
        }
        false
    }

    fun setStandbyRevokedListener(listener: (() -> Unit)?) {
        synchronized(lock) {
            standbyRevokedListener = listener
        }
    }

    fun acquireProjection(
        context: Context,
        resultCode: Int? = null,
        data: Intent? = null,
        onRevoked: () -> Unit
    ): MediaProjection? {
        synchronized(lock) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                savedResultCode = resultCode
                savedDataIntent = Intent(data)
            }
            sessionRevokedListener = onRevoked

            activeProjection?.let { existing ->
                return existing
            }

            val rc = savedResultCode
            val grantData = savedDataIntent
            if (rc != Activity.RESULT_OK || grantData == null) {
                return null
            }

            val manager = context.applicationContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = runCatching {
                manager.getMediaProjection(rc, Intent(grantData))
            }.getOrNull()

            if (projection == null) {
                savedResultCode = Activity.RESULT_CANCELED
                savedDataIntent = null
                return null
            }

            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    val sessionCb: (() -> Unit)?
                    val standbyCb: (() -> Unit)?
                    synchronized(lock) {
                        if (activeProjection === projection) {
                            activeProjection = null
                            activeCallback = null
                        }
                        sessionCb = sessionRevokedListener
                        standbyCb = standbyRevokedListener
                    }
                    if (sessionCb != null) {
                        sessionCb.invoke()
                    } else {
                        standbyCb?.invoke()
                    }
                }
            }
            runCatching {
                projection.registerCallback(cb, Handler(Looper.getMainLooper()))
            }.onFailure {
                runCatching { projection.stop() }
                return null
            }

            activeProjection = projection
            activeCallback = cb
            return projection
        }
    }

    fun releaseAfterSession(keepStandbyIfSupported: Boolean) {
        var toStop: MediaProjection? = null
        var callbackToUnregister: MediaProjection.Callback? = null
        synchronized(lock) {
            sessionRevokedListener = null
            val canKeepProjectionAlive = keepStandbyIfSupported &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                activeProjection != null

            if (!canKeepProjectionAlive) {
                toStop = activeProjection
                callbackToUnregister = activeCallback
                activeProjection = null
                activeCallback = null
                if (!keepStandbyIfSupported) {
                    savedResultCode = Activity.RESULT_CANCELED
                    savedDataIntent = null
                }
            }
        }
        toStop?.let { proj ->
            callbackToUnregister?.let { cb -> runCatching { proj.unregisterCallback(cb) } }
            runCatching { proj.stop() }
        }
    }

    fun revokeAll() {
        var toStop: MediaProjection? = null
        var callbackToUnregister: MediaProjection.Callback? = null
        synchronized(lock) {
            savedResultCode = Activity.RESULT_CANCELED
            savedDataIntent = null
            sessionRevokedListener = null
            standbyRevokedListener = null
            toStop = activeProjection
            callbackToUnregister = activeCallback
            activeProjection = null
            activeCallback = null
        }
        toStop?.let { proj ->
            callbackToUnregister?.let { cb -> runCatching { proj.unregisterCallback(cb) } }
            runCatching { proj.stop() }
        }
    }
}

class NexusScreenCapturer(
    private val projectionProvider: () -> MediaProjection?,
    private val onProjectionUnavailable: () -> Unit
) : VideoCapturer {

    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var capturerObserver: CapturerObserver? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var captureSurface: Surface? = null
    private var densityDpi: Int = 320
    @Volatile
    private var isDisposed = false

    override fun initialize(
        surfaceTextureHelper: SurfaceTextureHelper?,
        applicationContext: Context?,
        capturerObserver: CapturerObserver?
    ) {
        this.surfaceTextureHelper = surfaceTextureHelper
        this.capturerObserver = capturerObserver
        if (applicationContext != null) {
            densityDpi = applicationContext.resources.displayMetrics.densityDpi.coerceAtLeast(160)
        }
    }

    override fun startCapture(width: Int, height: Int, framerate: Int) {
        if (isDisposed) return
        val helper = surfaceTextureHelper
        val observer = capturerObserver
        if (helper == null || observer == null) return

        val projection = projectionProvider()
        if (projection == null) {
            observer.onCapturerStarted(false)
            onProjectionUnavailable()
            return
        }

        val safeW = width.coerceAtLeast(320)
        val safeH = height.coerceAtLeast(320)

        ThreadUtils.invokeAtFrontUninterruptibly(helper.handler) {
            if (isDisposed) return@invokeAtFrontUninterruptibly
            runCatching {
                helper.setTextureSize(safeW, safeH)
                val surface = Surface(helper.surfaceTexture)
                captureSurface = surface
                virtualDisplay = projection.createVirtualDisplay(
                    "NEXUS-LiveScreen",
                    safeW,
                    safeH,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC,
                    surface,
                    null,
                    helper.handler
                )
                helper.startListening { frame ->
                    if (!isDisposed) {
                        observer.onFrameCaptured(frame)
                    }
                }
                observer.onCapturerStarted(true)
            }.onFailure {
                runCatching { helper.stopListening() }
                runCatching { virtualDisplay?.release() }
                virtualDisplay = null
                runCatching { captureSurface?.release() }
                captureSurface = null
                observer.onCapturerStarted(false)
                onProjectionUnavailable()
            }
        }
    }

    override fun changeCaptureFormat(width: Int, height: Int, framerate: Int) {
        val helper = surfaceTextureHelper ?: return
        if (isDisposed) return
        val safeW = width.coerceAtLeast(320)
        val safeH = height.coerceAtLeast(320)
        helper.handler.post {
            if (isDisposed || virtualDisplay == null) return@post
            runCatching {
                helper.setTextureSize(safeW, safeH)
                virtualDisplay?.resize(safeW, safeH, densityDpi)
            }
        }
    }

    override fun stopCapture() {
        val helper = surfaceTextureHelper
        if (helper != null) {
            runCatching {
                ThreadUtils.invokeAtFrontUninterruptibly(helper.handler) {
                    runCatching { helper.stopListening() }
                    runCatching { virtualDisplay?.release() }
                    virtualDisplay = null
                    runCatching { captureSurface?.release() }
                    captureSurface = null
                    capturerObserver?.onCapturerStopped()
                }
            }
        } else {
            runCatching { virtualDisplay?.release() }
            virtualDisplay = null
            runCatching { captureSurface?.release() }
            captureSurface = null
        }
    }

    override fun dispose() {
        isDisposed = true
        stopCapture()
    }

    override fun isScreencast(): Boolean = true
}
