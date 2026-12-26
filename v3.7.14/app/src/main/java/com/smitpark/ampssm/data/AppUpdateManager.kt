package com.smitpark.ampssm.data

import android.content.Context
import com.smitpark.ampssm.BuildConfig
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class ServerApkManifest(
    val versionCode: Int,
    val versionName: String,
    val minSupportedVersion: Int,
    val forceUpdate: Boolean,
    val releaseTitle: String,
    val releaseNotes: List<String>,
    val apkUrl: String,
    val sha256: String,
    val fileSize: Long
)

object AppUpdateManager {
    fun parseManifest(json: JSONObject): ServerApkManifest? {
        val code = json.optInt("version_code", -1)
        val url = json.optString("apk_url", "").trim()
        val sha = json.optString("sha256", "").trim().lowercase(Locale.US)
        if (code <= 0 || url.isEmpty()) return null
        val notesArr = json.optJSONArray("release_notes")
        val notes = mutableListOf<String>()
        if (notesArr != null) {
            for (i in 0 until notesArr.length()) {
                val item = notesArr.optString(i, "").trim()
                if (item.isNotEmpty()) notes.add(item)
            }
        }
        return ServerApkManifest(
            versionCode = code,
            versionName = json.optString("version_name", "").ifBlank { "code $code" },
            minSupportedVersion = json.optInt("minimum_supported_version", 0),
            forceUpdate = json.optBoolean("force_update", false),
            releaseTitle = json.optString("release_title", "New AMPS-SM version available").ifBlank { "New AMPS-SM version available" },
            releaseNotes = notes,
            apkUrl = url,
            sha256 = sha,
            fileSize = json.optLong("file_size", 0L)
        )
    }

    fun isUpdateAvailable(manifest: ServerApkManifest, installedVersionCode: Int): Boolean {
        return manifest.versionCode > installedVersionCode
    }

    fun isMandatory(manifest: ServerApkManifest, installedVersionCode: Int): Boolean {
        return manifest.forceUpdate || (manifest.minSupportedVersion > 0 && installedVersionCode < manifest.minSupportedVersion)
    }

    fun formatSizeMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        return "%.2f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun buildUnknownSourcesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun getCachedApkIfValid(context: Context, manifest: ServerApkManifest): File? {
        val dir = File(context.cacheDir, "updates")
        val f = File(dir, "amps_sm_${manifest.versionCode}.apk")
        if (!f.exists() || f.length() <= 0L) return null
        if (manifest.sha256.length == 64) {
            val actual = computeFileSha256(f) ?: return null
            if (!actual.equals(manifest.sha256, ignoreCase = true)) {
                runCatching { f.delete() }
                return null
            }
        }
        return f
    }

    private fun computeFileSha256(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16384)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    digest.update(buf, 0, r)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerDigests(pkgInfo: PackageInfo?): Set<String> {
        if (pkgInfo == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = pkgInfo.signingInfo
            si?.apkContentsSigners ?: si?.signingCertificateHistory
        } else {
            pkgInfo.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.mapNotNull { sig ->
            runCatching {
                md.reset()
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    @Suppress("DEPRECATION")
    fun getInstalledSigningSummary(context: Context): String {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageInfo(context.packageName, flags)
            val digest = extractSignerDigests(info).firstOrNull().orEmpty()
            val shortHex = if (digest.length >= 16) {
                digest.substring(0, 16).uppercase(Locale.US).chunked(2).joinToString(":")
            } else {
                "UNKNOWN"
            }
            val buildTag = if (BuildConfig.DEBUG) "DEBUG (ephemeral key)" else "RELEASE (signed)"
            "$buildTag · Cert $shortHex..."
        } catch (_: Exception) {
            if (BuildConfig.DEBUG) "DEBUG build" else "RELEASE build"
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyMatchingSignature(context: Context, apkFile: File): String? {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            val installedDigests = extractSignerDigests(installedInfo)
            val archiveDigests = extractSignerDigests(archiveInfo)
            if (installedDigests.isNotEmpty() && archiveDigests.isNotEmpty()) {
                if (installedDigests.intersect(archiveDigests).isEmpty()) {
                    return "Signing key mismatch: installed app and downloaded APK use different signing certificates. Sync all offline entries in More -> Sync first, then uninstall the old build before installing this APK."
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        manifest: ServerApkManifest,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!manifest.apkUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("HTTPS APK URL required"))
        }
        if (manifest.sha256.length != 64 || !manifest.sha256.all { it in '0'..'9' || it in 'a'..'f' }) {
            return@withContext Result.failure(IllegalStateException("Server manifest is missing a valid 64-char SHA-256 checksum. Re-upload the APK under Settings -> 7. App Updates."))
        }
        cleanupStaleApks(context, manifest.versionCode)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "amps_sm_${manifest.versionCode}.apk")
        val partFile = File(dir, "amps_sm_${manifest.versionCode}.apk.part")
        var conn: HttpURLConnection? = null
        try {
            withContext(Dispatchers.Main) { onProgress(0) }
            conn = (URL(manifest.apkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            }
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download failed: HTTP $code"))
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: manifest.fileSize
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReportedPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(partFile, false).use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                    output.flush()
                }
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(manifest.sha256, ignoreCase = true)) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(SecurityException("SHA-256 integrity mismatch (download corrupted or manifest outdated)."))
            }
            if (outFile.exists()) runCatching { outFile.delete() }
            if (!partFile.renameTo(outFile)) {
                partFile.copyTo(outFile, overwrite = true)
                runCatching { partFile.delete() }
            }

            val pm = context.packageManager
            val pkgInfo = pm.getPackageArchiveInfo(outFile.absolutePath, 0)
                ?: return@withContext Result.failure(IllegalStateException("Downloaded file is not a valid Android APK."))
            if (pkgInfo.packageName != context.packageName) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(SecurityException("Package ID mismatch: ${pkgInfo.packageName}"))
            }
            @Suppress("DEPRECATION")
            val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else pkgInfo.versionCode.toLong()
            if (archiveCode != manifest.versionCode.toLong()) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(IllegalStateException("APK versionCode ($archiveCode) does not match manifest (${manifest.versionCode})."))
            }
            val sigErr = verifyMatchingSignature(context, outFile)
            if (sigErr != null) {
                return@withContext Result.failure(SecurityException(sigErr))
            }
            withContext(Dispatchers.Main) { onProgress(100) }
            Result.success(outFile)
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            Result.failure(e)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun cleanupStaleApks(context: Context, keepVersionCode: Int) {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) return
        dir.listFiles()?.forEach { f ->
            if (!f.name.contains("_${keepVersionCode}.apk")) {
                runCatching { f.delete() }
            }
        }
    }
}
