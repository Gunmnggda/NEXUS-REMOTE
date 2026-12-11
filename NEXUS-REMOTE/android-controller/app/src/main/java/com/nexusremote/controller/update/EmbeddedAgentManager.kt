package com.nexusremote.controller.update

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.nexusremote.controller.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class EmbeddedAgentInfo(
    val embeddedAvailable: Boolean,
    val sizeBytes: Long,
    val fileName: String
)

class EmbeddedAgentManager(private val context: Context) {
    companion object {
        private const val ASSET_NAME = "nexus-agent.apk"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun inspectEmbeddedAgent(): EmbeddedAgentInfo {
        val defaultName = "NEXUS-Agen-v${BuildConfig.VERSION_NAME}.apk"
        val sizeFromFd = runCatching {
            context.assets.openFd(ASSET_NAME).use { it.length }
        }.getOrNull()
        if (sizeFromFd != null && sizeFromFd > 100_000L) {
            return EmbeddedAgentInfo(
                embeddedAvailable = true,
                sizeBytes = sizeFromFd,
                fileName = defaultName
            )
        }

        val hasAsset = runCatching {
            context.assets.list("")?.contains(ASSET_NAME) == true
        }.getOrDefault(false)
        if (!hasAsset) {
            return EmbeddedAgentInfo(embeddedAvailable = false, sizeBytes = 0L, fileName = defaultName)
        }

        val counted = runCatching {
            context.assets.open(ASSET_NAME).use { input ->
                val buf = ByteArray(16384)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                }
                total
            }
        }.getOrDefault(0L)

        return EmbeddedAgentInfo(
            embeddedAvailable = counted > 100_000L,
            sizeBytes = counted,
            fileName = defaultName
        )
    }

    private fun isValidApkArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 500_000L) return false
        return runCatching {
            file.inputStream().use { ins ->
                ins.read() == 0x50 && ins.read() == 0x4B
            }
        }.getOrDefault(false)
    }

    suspend fun prepareAgentApkFile(
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val info = inspectEmbeddedAgent()
            val targetName = info.fileName
            val cachedFile = File(updatesDir, targetName)

            if (isValidApkArchive(cachedFile)) {
                onProgress(100)
                return@runCatching cachedFile
            }

            updatesDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("NEXUS-Agen-") && old.name.endsWith(".apk")) {
                    old.delete()
                }
            }

            if (info.embeddedAvailable) {
                onProgress(15)
                context.assets.open(ASSET_NAME).use { input ->
                    FileOutputStream(cachedFile).use { output ->
                        val buf = ByteArray(16384)
                        var written = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            written += read
                            if (info.sizeBytes > 0) {
                                onProgress(((written * 100L) / info.sizeBytes).toInt().coerceIn(15, 99))
                            }
                        }
                    }
                }
                if (!isValidApkArchive(cachedFile)) {
                    cachedFile.delete()
                    throw IllegalStateException("APK Agen tertanam di dalam aplikasi tidak valid.")
                }
                onProgress(100)
                return@runCatching cachedFile
            }

            // Fallback untuk build debug lokal yang belum menyertakan assets/nexus-agent.apk
            val manifestUrl = BuildConfig.NEXUS_UPDATE_MANIFEST_URL.trim()
            if (manifestUrl.isBlank()) {
                throw IllegalStateException("APK Agen belum tertanam pada build ini dan URL unduhan tidak tersedia.")
            }
            onProgress(10)
            val manifestReq = Request.Builder()
                .url("$manifestUrl?t=${System.currentTimeMillis()}")
                .header("Accept", "application/json")
                .get()
                .build()

            val (agentUrl, remoteName) = client.newCall(manifestReq).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("Gagal mengambil manifest APK Agen (kode ${res.code}).")
                }
                val raw = res.body?.string().orEmpty().trim()
                if (!raw.startsWith("{")) {
                    throw IllegalStateException("Manifest rilis APK Agen belum tersedia.")
                }
                val json = JSONObject(raw)
                val url = json.optString("agentUrl").trim()
                val ver = json.optString("versionName", BuildConfig.VERSION_NAME).ifBlank { BuildConfig.VERSION_NAME }
                if (!url.startsWith("http")) {
                    throw IllegalStateException("Tautan unduhan APK Agen belum tersedia di rilis.")
                }
                url to ver
            }

            val fallbackFile = File(updatesDir, "NEXUS-Agen-v$remoteName.apk")
            val dlReq = Request.Builder().url(agentUrl).get().build()
            client.newCall(dlReq).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh APK Agen (kode ${res.code}).")
                }
                val body = res.body ?: throw IllegalStateException("Berkas APK Agen kosong.")
                val total = body.contentLength()
                var downloaded = 0L
                val buf = ByteArray(8192)
                body.byteStream().use { input ->
                    FileOutputStream(fallbackFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress(((downloaded * 100L) / total).toInt().coerceIn(10, 99))
                            }
                        }
                    }
                }
            }

            if (!isValidApkArchive(fallbackFile)) {
                fallbackFile.delete()
                throw IllegalStateException("Berkas APK Agen yang diunduh rusak atau tidak valid.")
            }
            onProgress(100)
            fallbackFile
        }
    }

    fun buildShareIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NEXUS Agen (${apkFile.name})")
            putExtra(
                Intent.EXTRA_TEXT,
                "Pasang APK NEXUS Agen ini di HP target, lalu pindai Kode QR atau masukkan PIN pemasangan dari aplikasi NEXUS REMOTE."
            )
            clipData = ClipData.newRawUri(apkFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Bagikan APK NEXUS Agen ke HP Target").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun saveToDownloadsFolder(apkFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isValidApkArchive(apkFile)) {
                throw IllegalStateException("Berkas APK Agen tidak valid.")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, apkFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Gagal membuat file di folder Download.")
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        apkFile.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("Tidak dapat menulis ke folder Download.")

                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
                "Tersimpan di Download/${apkFile.name}"
            } else {
                val dlDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IllegalStateException("Penyimpanan unduhan tidak tersedia.")
                dlDir.mkdirs()
                val dest = File(dlDir, apkFile.name)
                apkFile.copyTo(dest, overwrite = true)
                "Tersimpan di ${dest.name}"
            }
        }
    }
}
