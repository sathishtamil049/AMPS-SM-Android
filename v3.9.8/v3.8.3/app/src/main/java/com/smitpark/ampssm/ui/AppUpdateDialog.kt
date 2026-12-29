package com.smitpark.ampssm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.smitpark.ampssm.BuildConfig
import com.smitpark.ampssm.data.AppUpdateManager
import com.smitpark.ampssm.data.ServerApkManifest
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun AppUpdateDialog(
    manifest: ServerApkManifest,
    onDismiss: () -> Unit,
    onLater: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mandatory = remember(manifest) { AppUpdateManager.isMandatory(manifest, BuildConfig.VERSION_CODE) }

    var isDownloading by remember(manifest) { mutableStateOf(false) }
    var progressPct by remember(manifest) { mutableIntStateOf(0) }
    var statusText by remember(manifest) { mutableStateOf("") }
    var errorText by remember(manifest) { mutableStateOf("") }
    var downloadedApk by remember(manifest) { mutableStateOf(AppUpdateManager.getCachedApkIfValid(ctx, manifest)) }
    var needsInstallPerm by remember(manifest) { mutableStateOf(false) }

    fun launchInstaller(apkFile: File) {
        if (!AppUpdateManager.canRequestPackageInstalls(ctx)) {
            needsInstallPerm = true
            statusText = "Allow 'Install unknown apps' for AMPS-SM, then return and tap Install Now."
            runCatching { ctx.startActivity(AppUpdateManager.buildUnknownSourcesIntent(ctx)) }
                .onFailure { errorText = "Could not open install permission settings: ${it.message}" }
            return
        }
        needsInstallPerm = false
        errorText = ""
        statusText = "Opening Android installer..."
        runCatching {
            ctx.startActivity(AppUpdateManager.buildInstallIntent(ctx, apkFile))
        }.onFailure {
            errorText = "Installer could not start: ${it.message}"
        }
    }

    fun startDownloadAndInstall() {
        val cached = downloadedApk
        if (cached != null && cached.exists()) {
            launchInstaller(cached)
            return
        }
        if (isDownloading) return
        isDownloading = true
        progressPct = 0
        errorText = ""
        needsInstallPerm = false
        statusText = "Downloading APK from server..."
        scope.launch {
            AppUpdateManager.downloadAndVerifyApk(
                context = ctx,
                manifest = manifest,
                onProgress = { pct ->
                    progressPct = pct
                    statusText = if (pct in 1..99) "Downloading & verifying... $pct%" else if (pct >= 100) "Verified SHA-256 & package metadata." else "Connecting..."
                }
            ).onSuccess { apkFile ->
                isDownloading = false
                downloadedApk = apkFile
                progressPct = 100
                launchInstaller(apkFile)
            }.onFailure { err ->
                isDownloading = false
                errorText = err.message ?: "Download or verification failed."
                statusText = ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!mandatory && !isDownloading) { onLater?.invoke(); onDismiss() } },
        properties = DialogProperties(
            dismissOnBackPress = !mandatory && !isDownloading,
            dismissOnClickOutside = !mandatory && !isDownloading
        ),
        containerColor = Color.White,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(manifest.releaseTitle, fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 16.sp)
                val sz = AppUpdateManager.formatSizeMb(manifest.fileSize)
                Text(
                    "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) → v${manifest.versionName} (${manifest.versionCode})${if (sz.isNotBlank()) " · $sz" else ""}",
                    fontSize = 11.5.sp,
                    color = AmpsTealDark,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (mandatory) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmpsWarnSoft)
                            .padding(9.dp)
                    ) {
                        Text(
                            "Required update: Your current build is below the minimum supported version (${manifest.minSupportedVersion}) or marked mandatory by your ERP administrator.",
                            fontSize = 11.5.sp,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (manifest.releaseNotes.isNotEmpty()) {
                    Text("What's new:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        manifest.releaseNotes.forEach { note ->
                            Text("• $note", fontSize = 12.sp, color = AmpsMuted)
                        }
                    }
                }

                if (isDownloading || progressPct in 1..99) {
                    HorizontalDivider(color = AmpsBorderSoft)
                    LinearProgressIndicator(
                        progress = { (progressPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = AmpsTeal,
                        trackColor = AmpsBorderSoft
                    )
                    Text(
                        statusText.ifBlank { "Downloading... $progressPct%" },
                        fontSize = 11.5.sp,
                        color = AmpsTealDark,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (statusText.isNotBlank()) {
                    Text(statusText, fontSize = 11.5.sp, color = AmpsSuccess, fontWeight = FontWeight.SemiBold)
                }

                if (needsInstallPerm) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmpsInfoSoft)
                            .padding(9.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Permission required: Enable 'Allow from this source' for AMPS-SM in Android Settings, then tap Install Now.",
                                fontSize = 11.5.sp,
                                color = AmpsNavy
                            )
                            OutlinedButton(
                                onClick = { runCatching { ctx.startActivity(AppUpdateManager.buildUnknownSourcesIntent(ctx)) } },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open Install Permission Settings", fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                if (errorText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmpsDangerSoft)
                            .padding(9.dp)
                    ) {
                        Text(errorText, fontSize = 11.5.sp, color = AmpsDanger)
                    }
                }

                Text(
                    "Verified via HTTPS + SHA-256. Your offline database & settings stay preserved during normal updates.",
                    fontSize = 10.5.sp,
                    color = AmpsMuted
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isDownloading,
                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                onClick = { startDownloadAndInstall() }
            ) {
                val lbl = when {
                    isDownloading -> "Downloading $progressPct%"
                    downloadedApk != null && downloadedApk!!.exists() -> "Install Now"
                    errorText.isNotBlank() -> "Retry Download"
                    else -> "Update Now"
                }
                Text(lbl)
            }
        },
        dismissButton = {
            if (!mandatory && !isDownloading) {
                TextButton(onClick = { onLater?.invoke(); onDismiss() }) { Text("Later") }
            }
        }
    )
}
