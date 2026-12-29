package com.smitpark.ampssm.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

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
        val sha = json.optString("sha256", "").trim().lowercase()
        if (code <= 0 || url.isEmpty() || sha.length != 64) return null
        val notesArr = json.optJSONArray("release_notes")
        val notes = mutableListOf<String>()
        if (notesArr != null) {
            for (i in 0 until notesArr.length()) notes.add(notesArr.optString(i))
        }
        return ServerApkManifest(
            versionCode = code,
            versionName = json.optString("version_name", ""),
            minSupportedVersion = json.optInt("minimum_supported_version", 0),
            forceUpdate = json.optBoolean("force_update", false),
            releaseTitle = json.optString("release_title", "AMPS-SM Update"),
            releaseNotes = notes,
            apkUrl = url,
            sha256 = sha,
            fileSize = json.optLong("file_size", 0L)
        )
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        manifest: ServerApkManifest,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!manifest.apkUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("HTTPS APK URL required"))
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "amps_sm_${manifest.versionCode}.apk")
        val partFile = File(dir, "amps_sm_${manifest.versionCode}.apk.part")
        try {
            val conn = (URL(manifest.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20000
                readTimeout = 60000
                instanceFollowRedirects = true
            }
            conn.connect()
            if (conn.responseCode !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download failed: HTTP ${conn.responseCode}"))
            }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: manifest.fileSize
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile, false).use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                    output.flush()
                }
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(manifest.sha256, ignoreCase = true)) {
                partFile.delete()
                return@withContext Result.failure(SecurityException("SHA-256 mismatch"))
            }
            if (partFile.exists()) {
                partFile.renameTo(outFile)
            }
            val pm = context.packageManager
            val pkgInfo = pm.getPackageArchiveInfo(outFile.absolutePath, 0)
                ?: return@withContext Result.failure(IllegalStateException("Invalid APK archive"))
            if (pkgInfo.packageName != context.packageName) {
                return@withContext Result.failure(SecurityException("Package ID mismatch: ${pkgInfo.packageName}"))
            }
            val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else pkgInfo.versionCode.toLong()
            if (archiveCode != manifest.versionCode.toLong()) {
                return@withContext Result.failure(IllegalStateException("APK versionCode mismatch: $archiveCode != ${manifest.versionCode}"))
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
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
