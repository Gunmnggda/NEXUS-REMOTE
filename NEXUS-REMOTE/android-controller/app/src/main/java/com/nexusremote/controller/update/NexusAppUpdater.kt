package com.nexusremote.controller.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nexusremote.controller.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String,
    val changelogItems: List<String> = emptyList()
)

data class InstallSessionFeedback(
    val success: Boolean,
    val message: String,
    val cancelled: Boolean = false
)

class UpdateInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }.onFailure { err ->
                        UpdateInstallBus.tryEmit(
                            InstallSessionFeedback(
                                success = false,
                                message = "Tidak dapat membuka dialog konfirmasi pemasangan: ${err.message ?: "blokir sistem"}"
                            )
                        )
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = true,
                        message = "Pembaruan NEXUS REMOTE berhasil dipasang."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        cancelled = true,
                        message = "Pemasangan pembaruan dibatalkan."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        message = "Gagal pasang: tanda tangan APK berbeda dengan versi terpasang. Hapus APK lama terlebih dahulu jika berasal dari build berbeda."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        message = "Gagal pasang: ruang penyimpanan perangkat penuh."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        message = "Gagal pasang: paket APK tidak kompatibel dengan perangkat ini."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        message = "Gagal pasang: berkas APK pembaruan rusak atau tidak valid."
                    )
                )
            }
            else -> {
                val extraMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                UpdateInstallBus.tryEmit(
                    InstallSessionFeedback(
                        success = false,
                        message = if (extraMsg.isNotBlank()) "Gagal memasang pembaruan: $extraMsg" else "Gagal memasang pembaruan (status $status)."
                    )
                )
            }
        }
    }
}

object UpdateInstallBus {
    private val _events = MutableSharedFlow<InstallSessionFeedback>(extraBufferCapacity = 8)
    val events: SharedFlow<InstallSessionFeedback> = _events.asSharedFlow()

    fun tryEmit(feedback: InstallSessionFeedback) {
        _events.tryEmit(feedback)
    }
}

class NexusAppUpdater(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkForUpdate(serverBaseUrl: String? = null): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val configuredUrl = BuildConfig.NEXUS_UPDATE_MANIFEST_URL.trim()
            val ownerRepo = extractGithubOwnerRepo(configuredUrl)
            val repoList = linkedSetOf(ownerRepo, DEFAULT_GITHUB_REPO)

            val manifestCandidates = linkedSetOf<String>()
            if (configuredUrl.isNotBlank()) manifestCandidates.add(configuredUrl)
            for (repo in repoList) {
                manifestCandidates.add("https://github.com/$repo/releases/download/latest/version.json")
                manifestCandidates.add("https://github.com/$repo/releases/latest/download/version.json")
            }

            var hadValidManifestComparison = false
            var lastError: Throwable? = null

            for (manifestUrl in manifestCandidates) {
                try {
                    val json = fetchManifestJson(withCacheBuster(manifestUrl))
                    if (json != null) {
                        val parsed = parseManifestUpdateInfo(json)
                        if (parsed != null) return@runCatching parsed
                        if (hasValidManifestVersion(json)) {
                            hadValidManifestComparison = true
                        }
                    }
                } catch (err: Throwable) {
                    lastError = err
                }
            }

            // Selalu periksa GitHub Releases API bila version.json gagal, null/rusak, atau terkena cache CDN
            for (repo in repoList) {
                try {
                    val apiOutcome = fetchFromGithubReleasesApi(repo)
                    if (apiOutcome.update != null) return@runCatching apiOutcome.update
                    if (apiOutcome.confirmedUpToDate) hadValidManifestComparison = true
                } catch (err: Throwable) {
                    lastError = err
                }
            }

            // Fallback terakhir melalui server backend NEXUS bila koneksi langsung ke GitHub diblokir/lambat
            val backendUrl = normalizeBackendManifestUrl(serverBaseUrl)
            if (backendUrl != null) {
                try {
                    val backendJson = fetchManifestJson(withCacheBuster(backendUrl))
                    if (backendJson != null) {
                        val parsed = parseManifestUpdateInfo(backendJson)
                        if (parsed != null) return@runCatching parsed
                        if (hasValidManifestVersion(backendJson)) {
                            hadValidManifestComparison = true
                        }
                    }
                } catch (err: Throwable) {
                    lastError = err
                }
            }

            if (hadValidManifestComparison) {
                return@runCatching null
            }
            if (lastError != null) throw lastError
            null
        }
    }

    private data class ReleaseApiOutcome(
        val update: AppUpdateInfo?,
        val confirmedUpToDate: Boolean
    )

    private fun withCacheBuster(url: String): String {
        val sep = if (url.contains("?")) "&" else "?"
        return "${url}${sep}t=${System.currentTimeMillis()}"
    }

    private fun normalizeBackendManifestUrl(rawBaseUrl: String?): String? {
        val trimmed = rawBaseUrl?.trim()?.trimEnd('/') ?: return null
        if (trimmed.isBlank() || trimmed.contains("example.com", ignoreCase = true)) return null
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return null
        return "$trimmed/api/app/latest-manifest"
    }

    private fun fetchManifestJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache, no-store")
            .header("Pragma", "no-cache")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        apiClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                if (res.code == 404) return null
                throw IllegalStateException("Gagal cek pembaruan (kode ${res.code})")
            }
            val raw = res.body?.string().orEmpty().trim()
            if (!raw.startsWith("{")) return null
            return JSONObject(raw)
        }
    }

    private fun fetchGithubJson(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache, no-store")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        apiClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                if (res.code == 404) return null
                throw IllegalStateException("Gagal cek rilis GitHub (kode ${res.code})")
            }
            return res.body?.string().orEmpty().trim()
        }
    }

    private fun fetchFromGithubReleasesApi(ownerRepo: String): ReleaseApiOutcome {
        val releases = mutableListOf<JSONObject>()
        val latestRaw = fetchGithubJson("https://api.github.com/repos/$ownerRepo/releases/latest")
        if (!latestRaw.isNullOrBlank() && latestRaw.startsWith("{")) {
            releases.add(JSONObject(latestRaw))
        }
        val listRaw = runCatching {
            fetchGithubJson("https://api.github.com/repos/$ownerRepo/releases?per_page=5")
        }.getOrNull()
        if (!listRaw.isNullOrBlank() && listRaw.startsWith("[")) {
            val arr = JSONArray(listRaw)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (!item.optBoolean("draft", false)) {
                    releases.add(item)
                }
            }
        }
        if (releases.isEmpty()) {
            return ReleaseApiOutcome(update = null, confirmedUpToDate = false)
        }

        var confirmedUpToDate = false
        var bestUpdate: AppUpdateInfo? = null

        for (release in releases) {
            val candidate = parseReleaseObject(release)
            if (candidate.update != null) {
                if (bestUpdate == null || compareCandidate(candidate.update, bestUpdate) > 0) {
                    bestUpdate = candidate.update
                }
            } else if (candidate.confirmedUpToDate) {
                confirmedUpToDate = true
            }
        }
        return ReleaseApiOutcome(update = bestUpdate, confirmedUpToDate = confirmedUpToDate)
    }

    private fun parseReleaseObject(release: JSONObject): ReleaseApiOutcome {
        val assets = release.optJSONArray("assets") ?: JSONArray()
        var confirmedUpToDate = false

        // 1. Cek aset version.json di dalam rilis
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optCleanString("name").equals("version.json", ignoreCase = true)) {
                val assetUrl = asset.optCleanString("browser_download_url")
                if (isTrustedGithubUrl(assetUrl)) {
                    val manifest = runCatching { fetchManifestJson(withCacheBuster(assetUrl)) }.getOrNull()
                    if (manifest != null) {
                        val parsed = parseManifestUpdateInfo(manifest)
                        if (parsed != null) return ReleaseApiOutcome(parsed, true)
                        if (hasValidManifestVersion(manifest)) confirmedUpToDate = true
                    }
                }
            }
        }

        // 2. Fallback: ekstrak versi & build dari judul rilis, body catatan, atau tag_name
        var controllerAssetUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optCleanString("name").lowercase()
            if (name.contains("controller") && name.endsWith(".apk")) {
                val candidateUrl = asset.optCleanString("browser_download_url")
                if (isTrustedGithubUrl(candidateUrl)) {
                    controllerAssetUrl = candidateUrl
                    break
                }
            }
        }
        if (controllerAssetUrl.isBlank()) {
            return ReleaseApiOutcome(null, confirmedUpToDate)
        }

        val releaseName = release.optCleanString("name")
        val bodyNotes = release.optCleanString("body")
        val tagName = release.optCleanString("tag_name").removePrefix("v").removePrefix("V")

        val extractedBuild = extractBuildNumber(releaseName)
            ?: extractBuildNumber(bodyNotes)
            ?: 0
        val extractedVer = extractSemverString(releaseName)
            ?: extractSemverString(tagName)
            ?: extractSemverString(bodyNotes)
            ?: ""

        if (extractedBuild > 0 || extractedVer.isNotBlank()) {
            if (isNewerVersion(extractedBuild, extractedVer)) {
                val items = extractChangelogItems(null, bodyNotes)
                return ReleaseApiOutcome(
                    update = AppUpdateInfo(
                        versionCode = if (extractedBuild > 0) extractedBuild else BuildConfig.VERSION_CODE + 1,
                        versionName = extractedVer.ifBlank { BuildConfig.VERSION_NAME },
                        downloadUrl = controllerAssetUrl,
                        releaseNotes = bodyNotes.ifBlank { items.joinToString("\n") },
                        changelogItems = items
                    ),
                    confirmedUpToDate = true
                )
            }
            confirmedUpToDate = true
        }
        return ReleaseApiOutcome(null, confirmedUpToDate)
    }

    private fun compareCandidate(a: AppUpdateInfo, b: AppUpdateInfo): Int {
        if (a.versionCode != b.versionCode) return a.versionCode.compareTo(b.versionCode)
        return compareSemver(a.versionName, b.versionName)
    }

    private fun extractBuildNumber(text: String): Int? {
        if (text.isBlank()) return null
        val match = Regex("""(?:Build|build)\s*[:#]?\s*(\d{2,6})""").find(text)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun extractSemverString(text: String): String? {
        if (text.isBlank()) return null
        val match = Regex("""(?i)\bv?(\d+\.\d+\.\d+(?:\.\d+)?)\b""").find(text)
        return match?.groupValues?.getOrNull(1)
    }

    private fun hasValidManifestVersion(json: JSONObject): Boolean {
        val code = if (json.isNull("versionCode")) 0 else json.optInt("versionCode", 0)
        val name = json.optCleanString("versionName")
        return code > 0 || parseNumericParts(name).isNotEmpty()
    }

    private fun parseManifestUpdateInfo(json: JSONObject): AppUpdateInfo? {
        val remoteCode = if (json.isNull("versionCode")) 0 else json.optInt("versionCode", 0)
        val remoteName = json.optCleanString("versionName")
        val apkUrl = json.optCleanString("controllerUrl")
        val notes = json.optCleanString("releaseNotes")
        val changelogArr = json.optJSONArray("changelog")
        val items = extractChangelogItems(changelogArr, notes)

        if (isTrustedGithubUrl(apkUrl) && (remoteCode > 0 || remoteName.isNotBlank()) && isNewerVersion(remoteCode, remoteName)) {
            return AppUpdateInfo(
                versionCode = if (remoteCode > 0) remoteCode else BuildConfig.VERSION_CODE + 1,
                versionName = remoteName.ifBlank { "1.1.$remoteCode" },
                downloadUrl = apkUrl,
                releaseNotes = notes.ifBlank { items.joinToString("\n") },
                changelogItems = items
            )
        }
        return null
    }

    private fun isTrustedGithubUrl(rawUrl: String): Boolean {
        if (rawUrl.isBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "github.com" ||
            host == "objects.githubusercontent.com" ||
            host == "release-assets.githubusercontent.com" ||
            host == "github-releases.githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        val raw = optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true) || raw.equals("undefined", ignoreCase = true)) "" else raw
    }

    private fun isNewerVersion(remoteCode: Int, remoteName: String): Boolean {
        if (remoteCode > BuildConfig.VERSION_CODE) return true
        return compareSemver(remoteName, BuildConfig.VERSION_NAME) > 0
    }

    private fun compareSemver(remote: String, local: String): Int {
        val rParts = parseNumericParts(remote)
        val lParts = parseNumericParts(local)
        if (rParts.isEmpty() || lParts.isEmpty()) return 0
        val count = maxOf(rParts.size, lParts.size)
        for (i in 0 until count) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    private fun parseNumericParts(version: String): List<Int> {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isBlank() || !cleaned.first().isDigit()) return emptyList()
        return cleaned.split(".", "-", "_")
            .mapNotNull { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() }
    }

    private fun extractChangelogItems(changelogArr: JSONArray?, rawNotes: String): List<String> {
        val out = mutableListOf<String>()
        if (changelogArr != null) {
            for (i in 0 until changelogArr.length()) {
                val item = changelogArr.optString(i).trim()
                if (item.isNotBlank()) out.add(item)
            }
        }
        if (out.isEmpty() && rawNotes.isNotBlank()) {
            rawNotes.lines()
                .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                .filter { line ->
                    line.isNotBlank() &&
                        !line.startsWith("#") &&
                        !line.startsWith("**") &&
                        !line.startsWith("Pembaruan otomatis NEXUS", ignoreCase = true) &&
                        !line.startsWith("Pembaruan NEXUS REMOTE vundefined", ignoreCase = true) &&
                        !line.startsWith("APK rilis resmi", ignoreCase = true)
                }
                .forEach { out.add(it) }
        }
        if (out.isEmpty()) {
            out.addAll(
                listOf(
                    "Peningkatan performa & koneksi real-time.",
                    "Perbaikan bug Live Screen & sinkronisasi perangkat.",
                    "Optimalisasi antarmuka & stabilitas sistem.",
                    "Peningkatan keamanan sesi & auto-update.",
                    "Pembaruan fitur NEXUS REMOTE terbaru."
                )
            )
        }
        return out.distinct().take(5)
    }

    private fun extractGithubOwnerRepo(url: String): String {
        val match = Regex("""github\.com/([^/]+/[^/]+)/""", RegexOption.IGNORE_CASE).find(url)
        val parsed = match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (parsed == null || parsed.equals("gunXofficial/NEXUS-REMOTE", ignoreCase = true)) {
            return DEFAULT_GITHUB_REPO
        }
        return parsed
    }

    suspend fun downloadApk(
        url: String,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isTrustedGithubUrl(url)) { "URL unduhan APK tidak diizinkan (wajib HTTPS GitHub resmi)." }
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { old -> if (old.name.endsWith(".apk")) old.delete() }
            val outFile = File(dir, "nexus-controller-update.apk")

            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            downloadClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh APK pembaruan (kode ${res.code})")
                }
                val body = res.body ?: throw IllegalStateException("Berkas APK pembaruan kosong")
                val total = body.contentLength()
                var downloaded = 0L
                var lastReportedPct = -1
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = if (total > 0L) {
                                ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            } else {
                                ((downloaded / 350_000L).toInt() * 2).coerceIn(2, 95)
                            }
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
                onProgress(100)
            }

            if (!isValidApkArchive(outFile)) {
                outFile.delete()
                throw IllegalStateException("Berkas APK yang diunduh rusak atau bukan paket NEXUS REMOTE yang valid.")
            }
            outFile
        }
    }

    fun isValidApkArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 500_000L) return false
        val hasZipMagic = runCatching {
            file.inputStream().use { ins ->
                val b0 = ins.read()
                val b1 = ins.read()
                b0 == 0x50 && b1 == 0x4B
            }
        }.getOrDefault(false)
        if (!hasZipMagic) return false

        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            }
        }.getOrNull()
        return pkgInfo == null || pkgInfo.packageName == context.packageName
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun savePendingInstall(apkFile: File, info: AppUpdateInfo, waitingPermission: Boolean) {
        prefs.edit()
            .putString(KEY_PENDING_APK_PATH, apkFile.absolutePath)
            .putInt(KEY_PENDING_VERSION_CODE, info.versionCode)
            .putString(KEY_PENDING_VERSION_NAME, info.versionName)
            .putString(KEY_PENDING_DOWNLOAD_URL, info.downloadUrl)
            .putString(KEY_PENDING_NOTES, info.releaseNotes)
            .putString(KEY_PENDING_CHANGELOG, JSONArray(info.changelogItems).toString())
            .putBoolean(KEY_WAITING_PERMISSION, waitingPermission)
            .apply()
    }

    fun clearPendingInstall() {
        prefs.edit()
            .remove(KEY_PENDING_APK_PATH)
            .remove(KEY_PENDING_VERSION_CODE)
            .remove(KEY_PENDING_VERSION_NAME)
            .remove(KEY_PENDING_DOWNLOAD_URL)
            .remove(KEY_PENDING_NOTES)
            .remove(KEY_PENDING_CHANGELOG)
            .putBoolean(KEY_WAITING_PERMISSION, false)
            .apply()
    }

    fun loadPendingInstall(): Pair<File, AppUpdateInfo>? {
        val waiting = prefs.getBoolean(KEY_WAITING_PERMISSION, false)
        if (!waiting) return null
        val path = prefs.getString(KEY_PENDING_APK_PATH, null) ?: return null
        val file = File(path)
        if (!isValidApkArchive(file)) {
            clearPendingInstall()
            return null
        }
        val code = prefs.getInt(KEY_PENDING_VERSION_CODE, 0)
        val name = prefs.getString(KEY_PENDING_VERSION_NAME, "").orEmpty()
        val url = prefs.getString(KEY_PENDING_DOWNLOAD_URL, "").orEmpty()
        val notes = prefs.getString(KEY_PENDING_NOTES, "").orEmpty()
        val changelogRaw = prefs.getString(KEY_PENDING_CHANGELOG, "[]").orEmpty()
        val arr = runCatching { JSONArray(changelogRaw) }.getOrNull()
        val items = extractChangelogItems(arr, notes)
        if (name.isBlank() || !isNewerVersion(code, name)) {
            clearPendingInstall()
            return null
        }
        return file to AppUpdateInfo(
            versionCode = code,
            versionName = name,
            downloadUrl = url,
            releaseNotes = notes,
            changelogItems = items
        )
    }

    suspend fun installApk(apkFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isValidApkArchive(apkFile)) {
            return@withContext Result.failure(IllegalStateException("Berkas APK tidak valid atau korup."))
        }
        val packageInstallerAttempt = runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                FileInputStream(apkFile).use { input ->
                    session.openWrite("nexus-controller-update", 0, apkFile.length()).use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                        session.fsync(out)
                    }
                }
                val callbackIntent = Intent(context, UpdateInstallResultReceiver::class.java).apply {
                    action = ACTION_INSTALL_COMMIT
                }
                val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusPendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, piFlags)
                session.commit(statusPendingIntent.intentSender)
            } catch (err: Throwable) {
                runCatching { session.abandon() }
                throw err
            }
        }
        if (packageInstallerAttempt.isSuccess) {
            return@withContext Result.success(Unit)
        }

        // Fallback via FileProvider ACTION_VIEW bila PackageInstaller gagal di ROM tertentu
        val viewAttempt = runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
        if (viewAttempt.isSuccess) {
            return@withContext Result.success(Unit)
        }

        val rootErr = viewAttempt.exceptionOrNull() ?: packageInstallerAttempt.exceptionOrNull()
        Result.failure(IllegalStateException(rootErr?.message ?: "Sistem menolak membuka pemasang APK."))
    }

    companion object {
        private const val DEFAULT_GITHUB_REPO = "Gunmnggda/NEXUS-REMOTE"
        private const val USER_AGENT = "NEXUS-REMOTE-Controller-Updater/2.0"
        private const val PREFS_NAME = "nexus_controller_updater_prefs"
        private const val ACTION_INSTALL_COMMIT = "com.nexusremote.controller.UPDATE_INSTALL_COMMIT"
        private const val KEY_PENDING_APK_PATH = "pending_apk_path"
        private const val KEY_PENDING_VERSION_CODE = "pending_version_code"
        private const val KEY_PENDING_VERSION_NAME = "pending_version_name"
        private const val KEY_PENDING_DOWNLOAD_URL = "pending_download_url"
        private const val KEY_PENDING_NOTES = "pending_notes"
        private const val KEY_PENDING_CHANGELOG = "pending_changelog"
        private const val KEY_WAITING_PERMISSION = "waiting_install_permission"
    }
}
