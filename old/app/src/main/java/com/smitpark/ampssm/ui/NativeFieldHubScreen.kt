package com.smitpark.ampssm.ui

import android.widget.Toast
import androidx.compose.foundation.background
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

    var activeTab by remember { mutableStateOf("purchase") }
    var confirmLogout by remember { mutableStateOf(false) }
    var idleRemainSec by remember { mutableIntStateOf(-1) }
    var pendingLeaveTarget by remember { mutableStateOf<String?>(null) }
    var pinSetupDraft by remember { mutableStateOf("") }
    var seenLeaveTick by remember { mutableIntStateOf(ui.leaveToWebTick) }

    val canReports = ui.auth.canAccessAny("reports", "procurement", "members")
    val canRateChart = ui.auth.canAccessAny("rate_chart", "procurement")
    val canSmsLogs = ui.auth.canAccessAny("settings", "procurement", "reports")
    val canSync = ui.auth.canAccessModule("procurement")

    val primaryTabs = remember(ui.auth, pendingCnt) {
        buildList {
            if (ui.auth.canAccessModule("procurement")) add(BottomNavTab("purchase", "🥛", "Milk"))
            if (ui.auth.canAccessModule("members")) add(BottomNavTab("members", "👥", "Mem"))
            if (ui.auth.canAccessModule("advances")) add(BottomNavTab("advances", "💰", "Adv"))
            if (ui.auth.canAccessModule("cattle_feed")) add(BottomNavTab("feed", "🌾", "Feed"))
            if (ui.auth.canAccessModule("dashboard")) add(BottomNavTab("dashboard", "📊", "Dash"))
            add(BottomNavTab("more", "☰", if (pendingCnt > 0) "More·$pendingCnt" else "More"))
        }
    }

    val isMoreChild = activeTab in setOf("more", "reports", "rate_chart", "sms_logs", "sync", "diag")

    LaunchedEffect(activeTab) {
        vm.setActiveHubTab(activeTab)
    }

    LaunchedEffect(primaryTabs, activeTab) {
        val valid = primaryTabs.any { it.key == activeTab } ||
            (activeTab == "reports" && canReports) ||
            (activeTab == "rate_chart" && canRateChart) ||
            (activeTab == "sms_logs" && canSmsLogs) ||
            (activeTab == "sync" && canSync) ||
            activeTab == "diag" ||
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
        Toast.makeText(ctx, "Generating A4 PDF: $title...", Toast.LENGTH_SHORT).show()
        scope.launch {
            api.fetchPrintHtml(kind, params).fold(
                onSuccess = { html -> onPrintHtmlA4(title, html) },
                onFailure = { e ->
                    Toast.makeText(ctx, "PDF error: ${e.message}", Toast.LENGTH_LONG).show()
                    vm.notifyBanner("PDF failed: ${e.message}", isError = true)
                }
            )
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
        if (!ui.isLoggedIn) {
            NativeLoginScreen(
                ui = ui,
                onLogin = vm::signIn,
                onVerifyOtp = vm::verifyOtp,
                onCancelOtp = vm::cancelOtp,
                onUpdateServerUrl = vm::updateServerUrl,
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
                        OutlinedTextField(
                            value = pinSetupDraft,
                            onValueChange = { pinSetupDraft = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("New Counter PIN (4–6 digits)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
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

        if (confirmLogout) {
            AlertDialog(
                onDismissRequest = { confirmLogout = false },
                containerColor = Color.White,
                title = { Text("Sign Out?", fontWeight = FontWeight.Bold, color = AmpsNavy) },
                text = { Text("Unsynced offline entries stay safely stored in the phone database.", color = AmpsInk) },
                confirmButton = {
                    Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = { confirmLogout = false; vm.signOutLocal() }) { Text("Sign Out") }
                },
                dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Stay") } }
            )
        }

        Column(modifier = Modifier.fillMaxSize().background(AmpsBg)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(AmpsNavy).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(ui.auth.societyName, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${ui.auth.fullName.ifBlank { ui.auth.username }} • v3.5.0", color = AmpsMint, fontSize = 10.5.sp, maxLines = 1)
                        if (ui.auth.role.isNotBlank()) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(4.dp))
                                    .background(if (ui.auth.isAdmin) Color(0xFF0D9488) else Color(0xFF334155))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(ui.auth.role.uppercase(Locale.US), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (activeTab in setOf("reports", "rate_chart", "sms_logs", "sync", "diag")) {
                        TextButton(onClick = { activeTab = "more" }) { Text("← More", color = AmpsMint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    }
                    TextButton(onClick = vm::lockNow) { Text("Lock", color = Color(0xFFE2E8F0), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { confirmLogout = true }) { Text("Logout", color = Color(0xFFFCA5A5), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    "purchase" -> NativeProcurementScreen(vm = vm, onPrintReceipt = onPrintReceipt, onExportBackup = onExportBackup)
                    "members" -> NativeMembersScreen(vm = vm, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt)
                    "advances" -> NativeAdvancesScreen(vm = vm, members = members, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "feed" -> NativeCattleFeedScreen(vm = vm, members = members, societyName = ui.auth.societyName, printerWidth = ui.auth.printerWidth, onPrintReceipt = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "dashboard" -> NativeDashboardScreen()
                    "reports" -> NativeReportsScreen(members = members, onPrintThermal = onPrintReceipt, onPrintPdf = handlePrintPdf)
                    "rate_chart" -> NativeRateChartScreen(vm = vm)
                    "sms_logs" -> NativeSmsLogsScreen(vm = vm)
                    "sync" -> NativeSyncCenterScreen(vm = vm, onExportBackup = onExportBackup)
                    "diag" -> NativeDiagnosticsScreen(vm = vm, actions = diagActions)
                    "more" -> MoreModulesHub(
                        canReports = canReports,
                        canRateChart = canRateChart,
                        canSmsLogs = canSmsLogs,
                        canSync = canSync,
                        pendingCnt = pendingCnt,
                        onOpen = { activeTab = it },
                        onOpenWeb = { navigateTo("__WEB__") },
                        onRefreshRights = { vm.refreshPermissionsOnly(true) }
                    )
                }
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
                        val txtColor = when {
                            isSel -> AmpsTeal
                            isSyncWarn -> Color(0xFFB45309)
                            else -> AmpsMuted
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) AmpsTealSoft else Color.Transparent)
                                .clickable { navigateTo(tab.key) }
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(if (isSel) 20.dp else 0.dp)
                                    .height(2.5.dp)
                                    .background(if (isSel) AmpsTeal else Color.Transparent, RoundedCornerShape(2.dp))
                            )
                            Text(tab.icon, fontSize = 15.sp, maxLines = 1)
                            Text(
                                text = tab.label,
                                color = txtColor,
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
    canReports: Boolean,
    canRateChart: Boolean,
    canSmsLogs: Boolean,
    canSync: Boolean,
    pendingCnt: Int,
    onOpen: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onRefreshRights: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("More Tools & Modules", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 16.sp)
                OutlinedButton(onClick = onRefreshRights) { Text("Refresh Rights", fontSize = 11.sp, color = AmpsNavy) }
            }
        }
        if (canReports) {
            item {
                MoreCard("🧾", "Reports Center (2\" / 4\" / A4 PDF)", "Shift Summary (M1/M2), Single Producer Monthly & Overall Period reports", AmpsTeal) { onOpen("reports") }
            }
        }
        if (canRateChart) {
            item {
                MoreCard("📈", "Rate Chart & TS Slabs", "TS Slabs, Matrix preview, active rate mode & quick FAT/SNF tester", Color(0xFF4F46E5)) { onOpen("rate_chart") }
            }
        }
        if (canSmsLogs) {
            item {
                MoreCard("💬", "SMS / WhatsApp Logs & Resend", "Filter sent/failed logs, inspect gateway responses & batch resend", Color(0xFF0369A1)) { onOpen("sms_logs") }
            }
        }
        if (canSync) {
            item {
                MoreCard(
                    "🔄",
                    if (pendingCnt > 0) "Sync Center ($pendingCnt pending)" else "Sync Center",
                    "Inspect local Room queue, retry failed entries & export JSON backup",
                    if (pendingCnt > 0) AmpsWarn else AmpsSuccess
                ) { onOpen("sync") }
            }
        }
        item {
            MoreCard("🔧", "BT / USB Diagnostics & Settings", "Default Scale/Analyser/Printer, Auto-Connect, Leave Guard, PIN, Voice & Server Ping", AmpsNavy) { onOpen("diag") }
        }
        item {
            MoreCard("🌐", "Open Full Web ERP", "Report Designer, Accounts, Finance, HR Payroll & Admin Settings 1–6", Color(0xFF334155), onOpenWeb)
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun MoreCard(icon: String, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.width(44.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(icon, fontSize = 21.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 14.sp)
                Text(subtitle, color = AmpsMuted, fontSize = 11.5.sp)
            }
            Text("›", color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}
