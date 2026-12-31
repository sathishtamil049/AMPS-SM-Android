package com.smitpark.ampssm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import com.smitpark.ampssm.BuildConfig
import com.smitpark.ampssm.data.AppUpdateManager
import com.smitpark.ampssm.data.ServerApkManifest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.smitpark.ampssm.data.AppNotifier
import org.json.JSONObject
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private data class BottomNavTab(val key: String, val icon: String, val label: String)

@Composable
fun NativeFieldHubScreen(
    vm: NativeProcurementViewModel,
    diagActions: HardwareDiagActions,
    resumeTick: Int = 0,
    notifAction: Pair<Int, String> = 0 to "",
    navTabAction: Pair<Int, String> = 0 to "",
    onForceNativeForUpdate: () -> Unit = {},
    onRequestExitDialog: () -> Unit = {},
    onOpenWebView: () -> Unit,
    onOpenWebLogin: () -> Unit,
    onRequestBiometric: (() -> Unit)?,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit,
    onPrintHtmlA4: (title: String, html: String) -> Unit,
    onExportBackup: () -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()
    val members by vm.members.collectAsState()
    val pendingCnt by vm.pendingCount.collectAsState()
    val lastActMs by vm.lastActivityMs.collectAsState()

    var activeTab by remember { mutableStateOf("dashboard") }
    var diagInitialTab by remember { mutableStateOf("devices") }
    var showFirstLoginQuickAuth by remember { mutableStateOf(false) }
    var quickAuthPinDraft by remember { mutableStateOf("") }
    var quickAuthShowPin by remember { mutableStateOf(false) }
    var pinNotSetShowPin by remember { mutableStateOf(false) }
    var quickAuthBioEnabled by remember { mutableStateOf(api.isBiometricEnabled()) }
    var wasLoggedIn by remember { mutableStateOf(ui.isLoggedIn) }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmDemoReset by remember { mutableStateOf(false) }
    var idleRemainSec by remember { mutableIntStateOf(-1) }
    var pendingLeaveTarget by remember { mutableStateOf<String?>(null) }
    var pinSetupDraft by remember { mutableStateOf("") }
    var pdfBusyLabel by remember { mutableStateOf<String?>(null) }
    var seenLeaveTick by remember { mutableIntStateOf(ui.leaveToWebTick) }
    var serverNotifs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var showNotifDialog by remember { mutableStateOf(false) }
    var unreadNotifCount by remember { mutableIntStateOf(0) }
    var liveAlertBanner by remember { mutableStateOf<JSONObject?>(null) }
    var activeUpdateManifest by remember { mutableStateOf<ServerApkManifest?>(null) }
    var showUpdatePopup by remember { mutableStateOf(false) }
    var handledNotifActionSeq by remember { mutableIntStateOf(0) }
    var handledNavTabSeq by remember { mutableIntStateOf(0) }

    suspend fun pollAppUpdateNow() {
        api.checkAppUpdate().onSuccess { j ->
            val m = AppUpdateManager.parseManifest(j)
            if (m != null && AppUpdateManager.isUpdateAvailable(m, BuildConfig.VERSION_CODE)) {
                activeUpdateManifest = m
                val mandatory = AppUpdateManager.isMandatory(m, BuildConfig.VERSION_CODE)
                if (mandatory) {
                    // Force update pops up immediately on ANY page (including Login, Lock, or WebView)
                    onForceNativeForUpdate()
                    showUpdatePopup = true
                } else {
                    // Optional update: notify once via high-priority Android notification & show popup if not dismissed with "Later"
                    if (api.getNotifiedOptionalUpdateCode() < m.versionCode) {
                        AppNotifier.notifyLiveAlert(
                            ctx,
                            "Update Available: v${m.versionName}",
                            "New AMPS-SM v${m.versionName} is ready. Tap to update anytime.",
                            idOffset = 880,
                            openAction = "open_update"
                        )
                        api.setNotifiedOptionalUpdateCode(m.versionCode)
                    }
                    if (api.getDismissedOptionalUpdateCode() < m.versionCode) {
                        showUpdatePopup = true
                    }
                }
            } else {
                activeUpdateManifest = null
                showUpdatePopup = false
            }
        }
    }

    suspend fun pollNotificationsNow() {
        if (!ui.isLoggedIn) {
            serverNotifs = emptyList()
            unreadNotifCount = 0
            liveAlertBanner = null
            return
        }
        api.fetchNotifications().onSuccess { list ->
            serverNotifs = list
            val newlyArrived = list.filter { !api.hasNotifiedId(it.optString("id", "")) }
            val unread = list.count { !api.hasReadNotificationId(it.optString("id", "")) }
            unreadNotifCount = unread
            if (newlyArrived.isNotEmpty()) {
                liveAlertBanner = newlyArrived.first()
                newlyArrived.take(3).forEachIndexed { idx, item ->
                    AppNotifier.notifyLiveAlert(
                        ctx,
                        item.optString("title", "AMPS-SM Alert"),
                        item.optString("message", ""),
                        idOffset = 700 + idx,
                        openAction = "open_alerts"
                    )
                }
                api.markIdsNotified(newlyArrived.map { it.optString("id", "") })
            }
        }
    }

    // Live app-update watcher across ALL pages (runs every 20s even on Login/Lock/WebView)
    LaunchedEffect(Unit) {
        while (true) {
            pollAppUpdateNow()
            kotlinx.coroutines.delay(20_000L)
        }
    }

    // Live notifications watcher (runs every 15s while logged in)
    LaunchedEffect(ui.isLoggedIn, ui.auth.username) {
        if (!ui.isLoggedIn) {
            serverNotifs = emptyList()
            unreadNotifCount = 0
            liveAlertBanner = null
            return@LaunchedEffect
        }
        while (true) {
            pollNotificationsNow()
            kotlinx.coroutines.delay(15_000L)
        }
    }

    // Immediate refresh whenever returning to app (onResume), switching tabs, or changing auth state
    LaunchedEffect(resumeTick, activeTab, ui.isLoggedIn) {
        pollAppUpdateNow()
        if (ui.isLoggedIn) pollNotificationsNow()
    }

    // Handle WebView Settings-only redirect back into native module tab
    LaunchedEffect(navTabAction) {
        val (seq, targetTab) = navTabAction
        if (seq > 0 && seq != handledNavTabSeq && targetTab.isNotBlank()) {
            handledNavTabSeq = seq
            activeTab = targetTab
        }
    }

    // Collect User Data + GPS Geo-Location for BOTH Society and Demo accounts on login & app resume
    LaunchedEffect(ui.isLoggedIn, ui.auth.username, resumeTick) {
        if (!ui.isLoggedIn) return@LaunchedEffect
        val evType = if (resumeTick <= 1) "app_open" else "app_resume"
        api.sendTelemetry(evType)
    }

    // Handle tapping Android status-bar notification (open Update Dialog or Alerts Sheet directly)
    LaunchedEffect(notifAction) {
        val (seq, act) = notifAction
        if (seq > 0 && seq != handledNotifActionSeq) {
            handledNotifActionSeq = seq
            if (act == "open_update") {
                pollAppUpdateNow()
                if (activeUpdateManifest != null) showUpdatePopup = true
            } else if (act == "open_alerts") {
                if (ui.isLoggedIn) {
                    showNotifDialog = true
                    liveAlertBanner = null
                    pollNotificationsNow()
                    api.markNotificationIdsRead(serverNotifs.map { it.optString("id", "") })
                    unreadNotifCount = 0
                }
            }
        }
    }

    LaunchedEffect(ui.isLoggedIn) {
        if (ui.isLoggedIn && !wasLoggedIn) {
            if (ui.auth.canAccessModule("dashboard")) {
                activeTab = "dashboard"
            }
            if (!api.isPinEnabled() && !api.hasCompletedQuickAuthPrompt()) {
                showFirstLoginQuickAuth = true
            }
        }
        wasLoggedIn = ui.isLoggedIn
    }

    val canReports = ui.auth.canAccessAny("reports", "procurement", "members")
    val canRateChart = ui.auth.canAccessAny("rate_chart", "procurement")
    val canSmsLogs = ui.auth.canAccessAny("settings", "procurement", "reports")
    val canSync = ui.auth.canAccessModule("procurement")

    val primaryTabs = remember(ui.auth, pendingCnt) {
        buildList {
            if (ui.auth.canAccessModule("procurement")) add(BottomNavTab("purchase", "◎", "Milk"))
            if (ui.auth.canAccessModule("members")) add(BottomNavTab("members", "○", "Mem"))
            if (ui.auth.canAccessModule("advances")) add(BottomNavTab("advances", "₹", "Adv"))
            if (ui.auth.canAccessModule("cattle_feed")) add(BottomNavTab("feed", "⊞", "Feed"))
            if (ui.auth.canAccessModule("dashboard")) add(BottomNavTab("dashboard", "▥", "Dash"))
            add(BottomNavTab("more", "☰", if (pendingCnt > 0) "More·$pendingCnt" else "More"))
        }
    }

    val isMoreChild = activeTab in setOf("more", "reports", "rate_chart", "sms_logs", "sync", "diag", "dispatch", "product_sales", "product_sales_report", "product_stock", "profit_loss")

    LaunchedEffect(activeTab) {
        vm.setActiveHubTab(activeTab)
        vm.clearStatusBanner()
    }

    LaunchedEffect(primaryTabs, activeTab) {
        val valid = primaryTabs.any { it.key == activeTab } ||
            (activeTab == "reports" && canReports) ||
            (activeTab == "rate_chart" && canRateChart) ||
            (activeTab == "sms_logs" && canSmsLogs) ||
            (activeTab == "sync" && canSync) ||
            activeTab in setOf("diag", "dispatch", "product_sales", "product_sales_report", "product_stock", "profit_loss") ||
            activeTab == "more"
        if (!valid) {
            activeTab = primaryTabs.firstOrNull()?.key ?: "more"
        }
    }

    fun shouldGuardLeavingPurchase(): Boolean {
        if (!ui.isLoggedIn || ui.isLocked || activeTab != "purchase") return false
        val hwLive = ui.leaveGuardHwWarn &&
            (diagActions.isKindConnected("scale") || diagActions.isKindConnected("analyser"))
        return vm.hasProcUnsavedInputs() || pendingCnt > 0 || hwLive
    }

    fun navigateTo(target: String) {
        if (target == activeTab) return
        if (activeTab == "purchase" && shouldGuardLeavingPurchase()) {
            pendingLeaveTarget = target
            return
        }
        if (target == "__WEB__") {
            onOpenWebView()
        } else {
            activeTab = target
        }
    }

    LaunchedEffect(ui.leaveToWebTick) {
        if (ui.leaveToWebTick != seenLeaveTick) {
            seenLeaveTick = ui.leaveToWebTick
            navigateTo("__WEB__")
        }
    }

    val handlePrintPdf: (String, String, Map<String, String>) -> Unit = { kind, title, params ->
        pdfBusyLabel = "Preparing A4 PDF: $title..."
        scope.launch {
            api.fetchPrintHtml(kind, params).fold(
                onSuccess = { html ->
                    pdfBusyLabel = null
                    onPrintHtmlA4(title, html)
                },
                onFailure = { e ->
                    pdfBusyLabel = null
                    vm.notifyBanner("PDF failed: ${e.message}", isError = true)
                }
            )
        }
    }

    // Live AM/PM & date clock watcher (keeps Procurement shift synced across noon & midnight)
    LaunchedEffect(ui.isLoggedIn, ui.isLocked, ui.isManualShiftMode, ui.shiftCutoffHour) {
        if (!ui.isLoggedIn || ui.isLocked) return@LaunchedEffect
        while (true) {
            vm.syncAutoShiftIfNeeded(force = false)
            delay(30_000L)
        }
    }

    LaunchedEffect(ui.isLoggedIn, ui.isLocked, ui.idleTimeoutMinutes, lastActMs) {
        if (!ui.isLoggedIn || ui.isLocked || ui.idleTimeoutMinutes <= 0) {
            idleRemainSec = -1
            return@LaunchedEffect
        }
        val timeoutMs = ui.idleTimeoutMinutes * 60_000L
        while (true) {
            val elapsedMs = System.currentTimeMillis() - lastActMs
            val remSec = ((timeoutMs - elapsedMs) / 1000L).toInt()
            if (remSec <= 0) {
                idleRemainSec = -1
                if (api.isPinEnabled()) vm.lockNow() else vm.signOutLocal()
                break
            } else if (remSec <= 30) {
                idleRemainSec = remSec
            } else {
                idleRemainSec = -1
            }
            delay(1000L)
        }
    }

    AmpsTheme {
        if (showUpdatePopup && activeUpdateManifest != null) {
            val updM = activeUpdateManifest!!
            AppUpdateDialog(
                manifest = updM,
                onDismiss = { showUpdatePopup = false },
                onLater = {
                    if (!AppUpdateManager.isMandatory(updM, BuildConfig.VERSION_CODE)) {
                        api.setDismissedOptionalUpdateCode(updM.versionCode)
                        AppNotifier.notifyLiveAlert(
                            ctx,
                            "Update Available: v${updM.versionName}",
                            "Optional update saved for later. Tap this notification or open Alerts anytime to install.",
                            idOffset = 881,
                            openAction = "open_update"
                        )
                    }
                }
            )
        }

        if (!ui.isLoggedIn) {
            NativeLoginScreen(
                ui = ui,
                onLogin = vm::signIn,
                onVerifyOtp = vm::verifyOtp,
                onCancelOtp = vm::cancelOtp,
                onUpdateServerUrl = { vm.updateServerUrl(it) },
                onOpenWebView = onOpenWebLogin
            )
            return@AmpsTheme
        }

        if (ui.isLocked) {
            NativePinLockCard(
                error = ui.authError,
                onUnlockPin = vm::unlockWithPin,
                onBiometric = onRequestBiometric,
                onSignOut = vm::signOutLocal
            )
            return@AmpsTheme
        }

        if (showFirstLoginQuickAuth) {
            AlertDialog(
                onDismissRequest = {
                    api.setCompletedQuickAuthPrompt(true)
                    showFirstLoginQuickAuth = false
                },
                containerColor = Color.White,
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Quick Login Setup", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 16.5.sp)
                        Text("Set a 4-digit Security PIN & Fingerprint for instant unlock next time", fontSize = 11.5.sp, color = AmpsMuted)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        FourDigitPinBoxes(
                            pin = quickAuthPinDraft,
                            onPinChange = { quickAuthPinDraft = it },
                            showPin = quickAuthShowPin,
                            onToggleShow = { quickAuthShowPin = !quickAuthShowPin },
                            onAutoComplete = { p4 ->
                                vm.savePin(p4)
                                api.setBiometricEnabled(quickAuthBioEnabled)
                                api.setCompletedQuickAuthPrompt(true)
                                quickAuthPinDraft = ""
                                showFirstLoginQuickAuth = false
                                Toast.makeText(ctx, "4-digit Security PIN saved for quick unlock!", Toast.LENGTH_SHORT).show()
                            }
                        )
                        if (onRequestBiometric != null) {
                            OutlinedButton(
                                onClick = {
                                    quickAuthBioEnabled = true
                                    api.setBiometricEnabled(true)
                                    onRequestBiometric()
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, AmpsDairyGreen),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (quickAuthBioEnabled) "✓ Fingerprint Enabled (Tap to Test)" else "🔒 Enable Fingerprint Unlock",
                                    color = AmpsDairyGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = quickAuthPinDraft.length == 4,
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            vm.savePin(quickAuthPinDraft)
                            api.setBiometricEnabled(quickAuthBioEnabled)
                            api.setCompletedQuickAuthPrompt(true)
                            quickAuthPinDraft = ""
                            showFirstLoginQuickAuth = false
                            Toast.makeText(ctx, "Quick Login PIN & Fingerprint saved!", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Save PIN") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        api.setCompletedQuickAuthPrompt(true)
                        quickAuthPinDraft = ""
                        showFirstLoginQuickAuth = false
                    }) { Text("Skip for Now") }
                }
            )
        }

        if (ui.auth.isMemberPortal) {
            NativeMemberPortalScreen(
                auth = ui.auth,
                onPrintThermal = onPrintReceipt,
                onPrintHtmlA4 = onPrintHtmlA4,
                onLockNow = {
                    if (api.isPinEnabled()) vm.lockNow()
                    else showFirstLoginQuickAuth = true
                },
                onSavePin = { pinOrNull -> vm.savePin(pinOrNull) },
                onRequestBiometric = onRequestBiometric,
                onRequestExitDialog = onRequestExitDialog,
                onSignOut = vm::signOutLocal
            )
            return@AmpsTheme
        }

        BackHandler(enabled = ui.isLoggedIn && !ui.isLocked) {
            when {
                showNotifDialog -> showNotifDialog = false
                confirmLogout -> confirmLogout = false
                confirmDemoReset -> confirmDemoReset = false
                showFirstLoginQuickAuth -> {
                    api.setCompletedQuickAuthPrompt(true)
                    showFirstLoginQuickAuth = false
                }
                pendingLeaveTarget != null -> pendingLeaveTarget = null
                activeTab in setOf("reports", "rate_chart", "sms_logs", "sync", "diag", "dispatch", "product_sales", "product_sales_report", "product_stock", "profit_loss") -> activeTab = "more"
                activeTab != "dashboard" && ui.auth.canAccessModule("dashboard") -> navigateTo("dashboard")
                else -> onRequestExitDialog()
            }
        }

        if (ui.pinNotSetDialog) {
            AlertDialog(
                onDismissRequest = { vm.dismissPinNotSetDialog(); pinSetupDraft = "" },
                containerColor = Color.White,
                title = { Text("Enable Quick PIN First", fontWeight = FontWeight.Bold, color = AmpsNavy) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "No counter PIN is configured yet. Set a 4–6 digit Quick PIN below to lock immediately, or open BT & USB Diagnostics.",
                            fontSize = 12.5.sp,
                            color = AmpsInk
                        )
                        FourDigitPinBoxes(
                            pin = pinSetupDraft,
                            onPinChange = { pinSetupDraft = it },
                            showPin = pinNotSetShowPin,
                            onToggleShow = { pinNotSetShowPin = !pinNotSetShowPin },
                            onAutoComplete = { p4 ->
                                vm.savePin(p4)
                                pinSetupDraft = ""
                                vm.dismissPinNotSetDialog()
                                vm.lockNow()
                            }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = pinSetupDraft.length in 4..6,
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                        onClick = {
                            vm.savePin(pinSetupDraft)
                            pinSetupDraft = ""
                            vm.dismissPinNotSetDialog()
                            vm.lockNow()
                        }
                    ) { Text("Save & Lock") }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = {
                            pinSetupDraft = ""
                            vm.dismissPinNotSetDialog()
                            activeTab = "diag"
                        }) { Text("Open Diag", color = AmpsNavy) }
                        TextButton(onClick = {
                            pinSetupDraft = ""
                            vm.dismissPinNotSetDialog()
                        }) { Text("Cancel") }
                    }
                }
            )
        }

        pendingLeaveTarget?.let { target ->
            val hasUnsaved = vm.hasProcUnsavedInputs()
            val scaleLive = diagActions.isKindConnected("scale")
            val analLive = diagActions.isKindConnected("analyser")
            val hwLive = ui.leaveGuardHwWarn && (scaleLive || analLive)
            AlertDialog(
                onDismissRequest = { pendingLeaveTarget = null },
                containerColor = Color.White,
                title = { Text("🛡️ Leave Milk Purchase?", fontWeight = FontWeight.Bold, color = AmpsWarn) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hasUnsaved) Text("• You have unsaved entry values in the Milk form (Code / Litres / FAT / SNF).", fontSize = 12.sp, color = AmpsInk, fontWeight = FontWeight.SemiBold)
                        if (pendingCnt > 0) Text("• $pendingCnt milk entry(ies) are still waiting in the local offline queue.", fontSize = 12.sp, color = AmpsDanger, fontWeight = FontWeight.SemiBold)
                        if (hwLive) {
                            val liveNames = buildList {
                                if (scaleLive) add("Scale")
                                if (analLive) add("Analyser")
                            }.joinToString(" & ")
                            Text("• Live hardware connected: $liveNames. Keep it connected in the background or disconnect before leaving.", fontSize = 12.sp, color = AmpsNavy, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            if (pendingCnt > 0) {
                                OutlinedButton(onClick = { vm.syncPendingNow() }, modifier = Modifier.weight(1f)) { Text("Sync Now", fontSize = 11.sp) }
                                OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text("Export JSON", fontSize = 11.sp) }
                            }
                        }
                        if (hwLive) {
                            Button(
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                                onClick = {
                                    diagActions.disconnectKind("scale")
                                    diagActions.disconnectKind("analyser")
                                    val dst = target
                                    pendingLeaveTarget = null
                                    if (dst == "__WEB__") onOpenWebView() else activeTab = dst
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Disconnect HW & Leave", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                        onClick = {
                            val dst = target
                            pendingLeaveTarget = null
                            if (dst == "__WEB__") onOpenWebView() else activeTab = dst
                        }
                    ) { Text(if (hwLive) "Keep HW & Leave" else "Leave Anyway", fontSize = 12.sp) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingLeaveTarget = null }) { Text("Stay on Milk", color = AmpsNavy, fontWeight = FontWeight.Bold) }
                }
            )
        }

        if (idleRemainSec in 1..30) {
            val willLock = api.isPinEnabled()
            AlertDialog(
                onDismissRequest = { vm.recordActivity(); idleRemainSec = -1 },
                containerColor = Color.White,
                title = { Text(if (willLock) "Counter Locking Soon" else "Session Expiring Soon", fontWeight = FontWeight.Bold, color = AmpsWarn) },
                text = { Text("No activity detected. Auto-${if (willLock) "lock" else "logout"} in ${idleRemainSec}s.\nOffline entries remain safely saved in Room.", color = AmpsInk, fontSize = 13.sp) },
                confirmButton = {
                    Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), onClick = { vm.recordActivity(); idleRemainSec = -1 }) { Text("Stay Active") }
                },
                dismissButton = {
                    TextButton(onClick = { idleRemainSec = -1; if (willLock) vm.lockNow() else vm.signOutLocal() }) {
                        Text(if (willLock) "Lock Now" else "Logout Now", color = AmpsDanger)
                    }
                }
            )
        }

        if (confirmDemoReset) {
            AlertDialog(
                onDismissRequest = { confirmDemoReset = false },
                containerColor = Color.White,
                title = { Text("Reset Demo Sandbox?", fontWeight = FontWeight.Bold, color = AmpsWarn) },
                text = { Text("This deletes your test milk entries, advances, and feed vouchers inside your isolated 7-day sandbox and reloads fresh sample data.", color = AmpsInk, fontSize = 13.sp) },
                confirmButton = {
                    Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsWarn), onClick = {
                        confirmDemoReset = false
                        vm.resetDemoSandbox()
                    }) { Text("Reset Demo", fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { confirmDemoReset = false }) { Text("Cancel") } }
            )
        }

        if (confirmLogout) {
            AlertDialog(
                onDismissRequest = { confirmLogout = false },
                containerColor = Color.White,
                title = { Text("Sign Out?", fontWeight = FontWeight.Bold, color = AmpsNavy) },
                text = { Text(if (ui.auth.isDemo) "Demo sandbox cache on this phone will be cleared on sign-out so demo entries never mix with live data." else "Unsynced offline entries stay safely stored in the phone database.", color = AmpsInk) },
                confirmButton = {
                    Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = { confirmLogout = false; vm.signOutLocal() }) { Text("Sign Out") }
                },
                dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Stay") } }
            )
        }

        if (showNotifDialog) {
            AlertDialog(
                onDismissRequest = { showNotifDialog = false },
                containerColor = Color.White,
                title = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Notifications & Shift Alerts", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                        TextButton(onClick = {
                            scope.launch {
                                pollNotificationsNow()
                                pollAppUpdateNow()
                                api.markNotificationIdsRead(serverNotifs.map { it.optString("id", "") })
                                unreadNotifCount = 0
                            }
                        }) { Text("Refresh", fontSize = 11.5.sp) }
                    }
                },
                text = {
                    val updAvail = activeUpdateManifest
                    if (serverNotifs.isEmpty() && updAvail == null) {
                        Text("No active notifications or shift alerts right now.", color = AmpsMuted, fontSize = 13.sp)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (updAvail != null) {
                                item(key = "app_update_banner_${updAvail.versionCode}") {
                                    val isMand = AppUpdateManager.isMandatory(updAvail, BuildConfig.VERSION_CODE)
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = if (isMand) AmpsWarnSoft else AmpsInfoSoft),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (isMand) AmpsWarnBorder else AmpsTeal),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "⬆ App Update: v${updAvail.versionName}",
                                                    fontWeight = FontWeight.Bold,
                                                    color = AmpsNavy,
                                                    fontSize = 13.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(Color.White)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        if (isMand) "REQUIRED" else "OPTIONAL",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isMand) AmpsDanger else AmpsTealDark
                                                    )
                                                }
                                            }
                                            if (updAvail.releaseNotes.isNotEmpty()) {
                                                Text(
                                                    updAvail.releaseNotes.take(2).joinToString(" · "),
                                                    fontSize = 11.5.sp,
                                                    color = AmpsMuted
                                                )
                                            }
                                            Button(
                                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                                onClick = {
                                                    showNotifDialog = false
                                                    showUpdatePopup = true
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) { Text("Update Now (v${updAvail.versionName})", fontSize = 12.sp) }
                                        }
                                    }
                                }
                            }
                            items(serverNotifs, key = { it.optString("id", it.hashCode().toString()) }) { n ->
                                val nType = n.optString("notif_type", "announcement")
                                val kind = n.optString("kind", "custom")
                                val exp = n.optString("expires_at", "")
                                val kpi = n.optJSONObject("kpi")
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = if (nType == "alert") AmpsWarnSoft else AmpsBg),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (nType == "alert") AmpsWarnBorder else AmpsBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                n.optString("title", "Notification"),
                                                fontWeight = FontWeight.Bold,
                                                color = AmpsInk,
                                                fontSize = 13.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (kind == "auto") AmpsInfoSoft else Color.White)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    if (kind == "auto") "AUTO" else nType.uppercase(Locale.US),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AmpsTealDark
                                                )
                                            }
                                        }
                                        Text(n.optString("message", ""), fontSize = 12.sp, color = AmpsMuted)
                                        if (kpi != null) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, AmpsBorder), modifier = Modifier.weight(1f)) {
                                                    Column(modifier = Modifier.padding(6.dp)) {
                                                        Text("BILLS", fontSize = 8.5.sp, color = AmpsMuted, fontWeight = FontWeight.Bold)
                                                        Text("${kpi.optInt("bills", 0)}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = AmpsInk)
                                                    }
                                                }
                                                Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, AmpsBorder), modifier = Modifier.weight(1f)) {
                                                    Column(modifier = Modifier.padding(6.dp)) {
                                                        Text("LITRES", fontSize = 8.5.sp, color = AmpsMuted, fontWeight = FontWeight.Bold)
                                                        Text("%.2f L".format(Locale.US, kpi.optDouble("litres", 0.0)), fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsTealDark)
                                                    }
                                                }
                                                Card(colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, AmpsBorder), modifier = Modifier.weight(1f)) {
                                                    Column(modifier = Modifier.padding(6.dp)) {
                                                        Text("TOTAL", fontSize = 8.5.sp, color = AmpsMuted, fontWeight = FontWeight.Bold)
                                                        Text("₹%.0f".format(Locale.US, kpi.optDouble("total_amount", 0.0)), fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsSuccess)
                                                    }
                                                }
                                            }
                                            val kShift = kpi.optString("shift", "").uppercase(Locale.US)
                                            val shiftTxt = if (kShift == "AM" || kShift == "PM") "$kShift Shift · " else "(AM %.1fL / PM %.1fL) · ".format(Locale.US, kpi.optDouble("am_litres", 0.0), kpi.optDouble("pm_litres", 0.0))
                                            Text(
                                                "${shiftTxt}Avg FAT %.2f%% · SNF %.2f%% · Rate ₹%.2f/L".format(
                                                    Locale.US,
                                                    kpi.optDouble("avg_fat", 0.0),
                                                    kpi.optDouble("avg_snf", 0.0),
                                                    kpi.optDouble("avg_rate", 0.0)
                                                ),
                                                fontSize = 10.5.sp,
                                                color = AmpsNavy,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        if (exp.isNotBlank()) {
                                            Text("Expires: $exp", fontSize = 10.sp, color = AmpsMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showNotifDialog = false }) { Text("Close") }
                }
            )
        }

        AmpsBlockingLoader(pdfBusyLabel)
        Column(modifier = Modifier.fillMaxSize().background(AmpsBg)) {
            Surface(color = AmpsDairyGreen, shadowElevation = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                ui.auth.societyName.ifBlank { "VRPD-19 Koovadu MPCS" },
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "${ui.auth.fullName.ifBlank { ui.auth.username }} · v${BuildConfig.VERSION_NAME}",
                                    color = AmpsMint,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (ui.auth.role.isNotBlank() || ui.auth.isDemo) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (ui.auth.isDemo) AmpsDairyGold else Color.White.copy(alpha = 0.20f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (ui.auth.isDemo) "DEMO" else ui.auth.role.uppercase(Locale.US),
                                            color = if (ui.auth.isDemo) AmpsInk else Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (activeTab in setOf("reports", "rate_chart", "sms_logs", "sync", "diag", "dispatch", "product_sales", "product_sales_report", "product_stock", "profit_loss")) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .clickable { activeTab = "more" }
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Text("← Back", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                            val totalAlertBadge = serverNotifs.size + (if (activeUpdateManifest != null) 1 else 0)
                            val hasFreshAlert = unreadNotifCount > 0 || activeUpdateManifest != null
                            // Bell Icon Button with compact count badge
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (hasFreshAlert) AmpsDairyGold.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.16f))
                                    .clickable {
                                        showNotifDialog = true
                                        liveAlertBanner = null
                                        api.markNotificationIdsRead(serverNotifs.map { it.optString("id", "") })
                                        unreadNotifCount = 0
                                        scope.launch {
                                            pollNotificationsNow()
                                            pollAppUpdateNow()
                                            api.markNotificationIdsRead(serverNotifs.map { it.optString("id", "") })
                                            unreadNotifCount = 0
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(18.dp)) {
                                    val w = size.width
                                    val h = size.height
                                    val st = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
                                    // Bell dome
                                    drawArc(
                                        color = Color.White,
                                        startAngle = 180f,
                                        sweepAngle = 180f,
                                        useCenter = false,
                                        topLeft = Offset(w * 0.22f, h * 0.16f),
                                        size = Size(w * 0.56f, h * 0.52f),
                                        style = st
                                    )
                                    // Bell sides & base rim
                                    drawLine(Color.White, Offset(w * 0.22f, h * 0.42f), Offset(w * 0.16f, h * 0.72f), st.width, StrokeCap.Round)
                                    drawLine(Color.White, Offset(w * 0.78f, h * 0.42f), Offset(w * 0.84f, h * 0.72f), st.width, StrokeCap.Round)
                                    drawLine(Color.White, Offset(w * 0.12f, h * 0.72f), Offset(w * 0.88f, h * 0.72f), st.width, StrokeCap.Round)
                                    // Bell clapper
                                    drawCircle(Color.White, radius = w * 0.08f, center = Offset(w * 0.5f, h * 0.86f))
                                }
                                if (totalAlertBadge > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(AmpsDairyGold),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (totalAlertBadge > 9) "9+" else "$totalAlertBadge",
                                            color = AmpsInk,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            // Padlock Icon Button
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable { vm.lockNow() },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(17.dp)) {
                                    val w = size.width
                                    val h = size.height
                                    val st = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
                                    // Shackle arch
                                    drawArc(
                                        color = Color.White,
                                        startAngle = 180f,
                                        sweepAngle = 180f,
                                        useCenter = false,
                                        topLeft = Offset(w * 0.26f, h * 0.12f),
                                        size = Size(w * 0.48f, h * 0.46f),
                                        style = st
                                    )
                                    // Lock body
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(w * 0.18f, h * 0.44f),
                                        size = Size(w * 0.64f, h * 0.46f),
                                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                        style = st
                                    )
                                    // Keyhole dot
                                    drawCircle(Color.White, radius = w * 0.07f, center = Offset(w * 0.50f, h * 0.66f))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFFDC2626))
                                    .clickable { confirmLogout = true }
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text("Logout", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = AmpsBorder, thickness = 1.dp)

            AnimatedVisibility(visible = liveAlertBanner != null) {
                val b = liveAlertBanner
                if (b != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AmpsInfoSoft)
                            .clickable {
                                liveAlertBanner = null
                                showNotifDialog = true
                                api.markNotificationIdsRead(serverNotifs.map { it.optString("id", "") })
                                unreadNotifCount = 0
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "🔔 ${b.optString("title", "New Notification")}",
                                color = AmpsNavy,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                b.optString("message", ""),
                                color = AmpsTealDark,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            "Dismiss",
                            color = AmpsMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { liveAlertBanner = null }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            val showPlanWarn = !ui.auth.isDemo && (ui.auth.planReadOnly || ui.auth.planStatus.equals("expiring_soon", true) || ui.auth.planStatus.equals("grace", true))
            AnimatedVisibility(visible = showPlanWarn) {
                val bgC = if (ui.auth.planReadOnly) Color(0xFFFEE2E2) else AmpsWarnSoft
                val fgC = if (ui.auth.planReadOnly) Color(0xFF991B1B) else Color(0xFF92400E)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bgC)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (ui.auth.planReadOnly) {
                            "🔒 Subscription Expired (${ui.auth.planExpiresAt}) · Read-Only Mode — Renew in Web ERP"
                        } else {
                            "⏳ ${ui.auth.planName.ifBlank { "Plan" }} (${ui.auth.planStatus.uppercase(Locale.US)}) · Exp: ${ui.auth.planExpiresAt}"
                        },
                        color = fgC,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            AnimatedVisibility(visible = ui.auth.isDemo) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AmpsWarnSoft)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val expLbl = ui.auth.demoExpiresAt.take(16).ifBlank { "48h Trial" }
                    Text(
                        "🧪 DEMO SANDBOX · Exp: $expLbl · SMS Simulated",
                        color = Color(0xFF92400E),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AmpsWarn)
                            .clickable { confirmDemoReset = true }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("Reset", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Crossfade(
                    targetState = activeTab,
                    animationSpec = tween(durationMillis = 100),
                    label = "hubTabFade"
                ) { tabKey ->
                when (tabKey) {
                    "purchase" -> NativeProcurementScreen(vm = vm, onPrintReceipt = onPrintReceipt, onExportBackup = onExportBackup, onOpenRateChart = { if (canRateChart) navigateTo("rate_chart") else vm.notifyBanner("Rate Chart permission required.", isError = true) }, onOpenHardware = { diagInitialTab = "devices"; activeTab = "diag" })
                    "members" -> NativeMembersScreen(vm = vm, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt)
                    "advances" -> NativeAdvancesScreen(vm = vm, members = members, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "feed" -> NativeCattleFeedScreen(vm = vm, members = members, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "dashboard" -> NativeDashboardScreen(onNavigate = { target -> navigateTo(target) })
                    "reports" -> NativeReportsScreen(members = members, onPrintThermal = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "rate_chart" -> NativeRateChartScreen(vm = vm)
                    "sms_logs" -> NativeSmsLogsScreen(vm = vm)
                    "sync" -> NativeSyncCenterScreen(vm = vm, onExportBackup = onExportBackup)
                    "dispatch" -> NativeDairyDispatchScreen(vm = vm, members = members, societyName = ui.auth.societyName, onPrintReceipt = onPrintReceipt, onPrintHtmlA4 = onPrintHtmlA4)
                    "product_sales" -> NativeProductSalesScreen(
                        members = members,
                        societyName = ui.auth.societyName,
                        onPrintReceipt = onPrintReceipt,
                        onOpenReport = { activeTab = "product_sales_report" },
                        onOpenStock = { activeTab = "product_stock" }
                    )
                    "product_sales_report" -> NativeProductSalesReportScreen(
                        societyName = ui.auth.societyName,
                        onPrintReceipt = onPrintReceipt,
                        onPrintHtmlA4 = onPrintHtmlA4
                    )
                    "product_stock" -> NativeProductStockScreen()
                    "profit_loss" -> NativeProfitLossScreen(
                        societyName = ui.auth.societyName,
                        onPrintReceipt = onPrintReceipt
                    )
                    "diag" -> NativeDiagnosticsScreen(vm = vm, actions = diagActions, initialTab = diagInitialTab)
                    "more" -> MoreModulesHub(
                        auth = ui.auth,
                        canReports = canReports,
                        canRateChart = canRateChart,
                        canSmsLogs = canSmsLogs && ui.auth.hasPlanFeature("sms_wa"),
                        canSync = canSync,
                        pendingCnt = pendingCnt,
                        onOpen = { target ->
                            when (target) {
                                "diag_devices" -> { diagInitialTab = "devices"; activeTab = "diag" }
                                "diag_printers" -> { diagInitialTab = "printers"; activeTab = "diag" }
                                "diag_system" -> { diagInitialTab = "system"; activeTab = "diag" }
                                else -> activeTab = target
                            }
                        },
                        onOpenWeb = { navigateTo("__WEB__") },
                        onExportBackup = onExportBackup,
                        onRefreshRights = { vm.refreshPermissionsOnly(true) }
                    )
                }
                }
                AmpsTopToastHost(
                    event = ui.toastEvent,
                    onDismiss = vm::dismissToast,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            HorizontalDivider(color = AmpsBorder, thickness = 1.dp)
            Surface(color = Color.White, shadowElevation = 6.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    primaryTabs.forEach { tab ->
                        val isSel = (activeTab == tab.key) || (tab.key == "more" && isMoreChild)
                        val isSyncWarn = (tab.key == "more" && pendingCnt > 0 && !isSel)
                        val bgCol by animateColorAsState(
                            targetValue = if (isSel) AmpsTealSoft else Color.Transparent,
                            animationSpec = tween(200),
                            label = "navBg"
                        )
                        val txtCol by animateColorAsState(
                            targetValue = when {
                                isSel -> AmpsTealDark
                                isSyncWarn -> Color(0xFFB45309)
                                else -> AmpsMuted
                            },
                            animationSpec = tween(180),
                            label = "navTxt"
                        )
                        val pillW by animateDpAsState(
                            targetValue = if (isSel) 26.dp else 0.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "navPill"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSel) 1.14f else 1.0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "navScale"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgCol)
                                .clickable { navigateTo(tab.key) }
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(pillW)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isSel) AmpsTeal else Color.Transparent)
                            )
                            Spacer(Modifier.height(1.dp))
                            if (tab.key == "members") {
                                Canvas(modifier = Modifier.size(18.dp).scale(iconScale)) {
                                    val w = size.width
                                    val h = size.height
                                    val st = Stroke(width = 1.6.dp.toPx())
                                    // Primary person head + shoulders
                                    drawCircle(color = txtCol, radius = w * 0.16f, center = Offset(w * 0.36f, h * 0.30f), style = st)
                                    drawArc(
                                        color = txtCol,
                                        startAngle = 180f,
                                        sweepAngle = 180f,
                                        useCenter = false,
                                        topLeft = Offset(w * 0.08f, h * 0.56f),
                                        size = Size(w * 0.56f, h * 0.44f),
                                        style = st
                                    )
                                    // Secondary person head + shoulder
                                    drawCircle(color = txtCol, radius = w * 0.13f, center = Offset(w * 0.70f, h * 0.34f), style = st)
                                    drawArc(
                                        color = txtCol,
                                        startAngle = 180f,
                                        sweepAngle = 140f,
                                        useCenter = false,
                                        topLeft = Offset(w * 0.50f, h * 0.58f),
                                        size = Size(w * 0.44f, h * 0.38f),
                                        style = st
                                    )
                                }
                            } else {
                                Text(
                                    tab.icon,
                                    color = txtCol,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    modifier = Modifier.scale(iconScale)
                                )
                            }
                            Text(
                                text = tab.label,
                                color = txtCol,
                                fontSize = 10.sp,
                                fontWeight = if (isSel || isSyncWarn) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreModulesHub(
    auth: com.smitpark.ampssm.data.MobileAuthState,
    canReports: Boolean,
    canRateChart: Boolean,
    canSmsLogs: Boolean,
    canSync: Boolean,
    pendingCnt: Int,
    onOpen: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onExportBackup: () -> Unit,
    onRefreshRights: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmpsBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🔧 Operations & Data Management", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                TextButton(onClick = onRefreshRights) {
                    Text("↻ Sync Rights", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                }
            }
        }

        if (auth.canAccessModule("procurement")) {
            val dispatchOk = auth.hasPlanFeature("dairy_dispatch")
            item {
                MoreCard(
                    if (dispatchOk) "🚚" else "🔒",
                    if (dispatchOk) "Dairy Dispatch / Bulk Sale" else "Dairy Dispatch (Upgrade Plan)",
                    if (dispatchOk) "Dispatch to Dairy, BMC or Company (Can / Tanker)" else "Locked on ${auth.planName.ifBlank { "current" }} plan — Upgrade in Web ERP",
                    if (dispatchOk) Color(0xFFEA580C) else AmpsMuted
                ) { if (dispatchOk) onOpen("dispatch") else onOpenWeb() }
            }
            val prodOk = auth.hasPlanFeature("product_sales")
            item {
                MoreCard(
                    if (prodOk) "🛍" else "🔒",
                    if (prodOk) "Milk & Product Sales" else "Product Sales (Upgrade Plan)",
                    if (prodOk) "Local dairy product sales, Quick Pay & 2\"/4\" slip" else "Locked on ${auth.planName.ifBlank { "current" }} plan — Upgrade in Web ERP",
                    if (prodOk) AmpsDairyGreenLight else AmpsMuted
                ) { if (prodOk) onOpen("product_sales") else onOpenWeb() }
            }
            if (canReports) {
                item {
                    MoreCard(
                        if (prodOk) "📋" else "🔒",
                        if (prodOk) "Product Sales Report" else "Product Sales Report (Upgrade Plan)",
                        if (prodOk) "Item-wise & payment ledger with 2\"/4\"/A4 print" else "Locked on ${auth.planName.ifBlank { "current" }} plan",
                        if (prodOk) Color(0xFF0284C7) else AmpsMuted
                    ) { if (prodOk) onOpen("product_sales_report") else onOpenWeb() }
                }
            }
            item {
                MoreCard(
                    if (prodOk) "📦" else "🔒",
                    if (prodOk) "Product Stock Management" else "Product Stock (Upgrade Plan)",
                    if (prodOk) "Dairy product inventory, Stock In/Out & ledger" else "Locked on ${auth.planName.ifBlank { "current" }} plan",
                    if (prodOk) Color(0xFF7C3AED) else AmpsMuted
                ) { if (prodOk) onOpen("product_stock") else onOpenWeb() }
            }
        }
        if (auth.canAccessAny("analytics", "reports")) {
            val plOk = auth.hasPlanFeature("profit_loss")
            item {
                MoreCard(
                    if (plOk) "💹" else "🔒",
                    if (plOk) "Milk Profit & Loss Analytics" else "Profit & Loss (Upgrade Plan)",
                    if (plOk) "Procurement vs Dispatch + Local Sales + Expenses" else "Locked on ${auth.planName.ifBlank { "current" }} plan — Upgrade in Web ERP",
                    if (plOk) Color(0xFF15803D) else AmpsMuted
                ) { if (plOk) onOpen("profit_loss") else onOpenWeb() }
            }
        }
        val hwOk = auth.hasPlanFeature("hardware_serial")
        item {
            MoreCard(
                if (hwOk) "🧪" else "🔒",
                if (hwOk) "Hardware Diagnostics & Setup" else "Scale & Analyzer Setup (Upgrade Plan)",
                if (hwOk) "Connect Analyzer, DPU, USB OTG & Weighing Scale" else "Serial Auto-Fill requires Standard / Pro plan (Printer still available)",
                if (hwOk) Color(0xFF0284C7) else AmpsMuted
            ) { if (hwOk) onOpen("diag_devices") else onOpenWeb() }
        }
        item {
            MoreCard("🖨", "Bluetooth & USB Thermal Printer", "Scan, pair & configure 2\" / 4\" receipt printer", Color(0xFFDC2626)) { onOpen("diag_printers") }
        }
        if (canReports) {
            item {
                MoreCard("📊", "Milk & Payment Reports", "Shift Summary, Producer Monthly & Overall PDF", Color(0xFF4F46E5)) { onOpen("reports") }
            }
        }
        if (canRateChart) {
            item {
                MoreCard("📈", "Rate Chart & TS Slabs", "Matrix rates, TS slabs, cell editor & Excel import", Color(0xFFD97706)) { onOpen("rate_chart") }
            }
        }
        if (canSmsLogs) {
            item {
                MoreCard("✉", "SMS / WhatsApp Logs", "Delivery status, gateway responses & resend", Color(0xFF15803D)) { onOpen("sms_logs") }
            }
        }
        if (canSync) {
            item {
                MoreCard(
                    "☁",
                    if (pendingCnt > 0) "Cloud Sync Center ($pendingCnt pending)" else "Cloud Sync Center",
                    "Upload local milk entries, retry failed & inspect queue",
                    if (pendingCnt > 0) AmpsWarn else Color(0xFF0284C7)
                ) { onOpen("sync") }
            }
        }
        item {
            MoreCard("★", "Check for App Updates & PIN", "Self-hosted APK updates, security PIN & voice readout", Color(0xFF7C3AED)) { onOpen("diag_system") }
        }
        item {
            MoreCard("⚙", "Web Settings (Admin Only)", "Restricted web view for ERP Settings configuration only", AmpsDairyGreen) { onOpenWeb() }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AmpsBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth().clickable { onExportBackup() }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AmpsSuccessSoft)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text("☁ SECONDARY BACKUP", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsSuccess)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AmpsDairyGoldSoft)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text("🛡 LOCAL SAFETY VAULT", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF92400E))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFF3E8FF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("💾", fontSize = 20.sp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Offline Backup & Export JSON", fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 14.sp)
                            Text("Save local Room database entries safely to Downloads", color = AmpsMuted, fontSize = 11.5.sp)
                        }
                        Text("›", color = AmpsMuted, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun MoreCard(icon: String, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, AmpsBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(icon, fontSize = 19.sp, color = accent)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = AmpsMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("›", color = AmpsMuted, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
