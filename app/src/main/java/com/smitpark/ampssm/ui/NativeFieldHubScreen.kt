package com.smitpark.ampssm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun NativeFieldHubScreen(
    vm: NativeProcurementViewModel,
    diagActions: HardwareDiagActions,
    onOpenWebView: () -> Unit,
    onRequestBiometric: (() -> Unit)?,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit,
    onExportBackup: () -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val ui by vm.ui.collectAsState()
    val members by vm.members.collectAsState()
    val pendingCnt by vm.pendingCount.collectAsState()
    val lastActMs by vm.lastActivityMs.collectAsState()

    var activeTab by remember { mutableStateOf("purchase") }
    var confirmLogout by remember { mutableStateOf(false) }
    var idleRemainSec by remember { mutableIntStateOf(-1) }

    // Role-based tab filtering (mirrors app.py module keys)
    val allowedTabs = remember(ui.auth, pendingCnt) {
        buildList {
            if (ui.auth.canAccessModule("procurement")) add("purchase" to "Milk")
            if (ui.auth.canAccessModule("members")) add("members" to "Members")
            if (ui.auth.canAccessModule("advances")) add("advances" to "Advances")
            if (ui.auth.canAccessModule("cattle_feed")) add("feed" to "Feed")
            if (ui.auth.canAccessModule("dashboard")) add("dashboard" to "Dashboard")
            if (ui.auth.canAccessModule("procurement")) add("sync" to (if (pendingCnt > 0) "Sync ($pendingCnt)" else "Sync"))
            add("diag" to "BT Diag")
        }
    }

    LaunchedEffect(allowedTabs) {
        if (allowedTabs.none { it.first == activeTab }) {
            activeTab = allowedTabs.firstOrNull()?.first ?: "diag"
        }
    }

    // Inactivity Auto-Lock / Auto-Logout timer (default 5 min, configurable in BT Diag)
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
                if (api.isPinEnabled()) {
                    vm.lockNow()
                } else {
                    vm.signOutLocal()
                }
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
                onOpenWebView = onOpenWebView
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

        if (idleRemainSec in 1..30) {
            val willLock = api.isPinEnabled()
            AlertDialog(
                onDismissRequest = { vm.recordActivity(); idleRemainSec = -1 },
                containerColor = Color.White,
                title = {
                    Text(
                        if (willLock) "Counter Locking Soon" else "Session Expiring Soon",
                        fontWeight = FontWeight.Bold,
                        color = AmpsWarn
                    )
                },
                text = {
                    Text(
                        "No activity detected. Auto-${if (willLock) "lock" else "logout"} in ${idleRemainSec}s.\nOffline entries remain safely saved in Room.",
                        color = AmpsInk,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                        onClick = { vm.recordActivity(); idleRemainSec = -1 }
                    ) { Text("Stay Active") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        idleRemainSec = -1
                        if (willLock) vm.lockNow() else vm.signOutLocal()
                    }) { Text(if (willLock) "Lock Now" else "Logout Now", color = AmpsDanger) }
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
                    Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = {
                        confirmLogout = false; vm.signOutLocal()
                    }) { Text("Sign Out") }
                },
                dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Stay") } }
            )
        }

        Column(modifier = Modifier.fillMaxSize().background(AmpsBg)) {
            // Navy App Bar with Role Badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmpsNavy)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        ui.auth.societyName,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${ui.auth.fullName.ifBlank { ui.auth.username }} • v3.3.1",
                            color = AmpsMint,
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                        if (ui.auth.role.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (ui.auth.isAdmin) Color(0xFF0D9488) else Color(0xFF334155))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    ui.auth.role.uppercase(Locale.US),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = vm::lockNow) { Text("Lock", color = Color(0xFFE2E8F0), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { confirmLogout = true }) { Text("Logout", color = Color(0xFFFCA5A5), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // Role-Filtered Horizontal Pill Navigation Strip
            Surface(color = AmpsNavyDark, shadowElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allowedTabs.forEach { (key, label) ->
                        val isSel = activeTab == key
                        val bg = when {
                            isSel -> AmpsTeal
                            key == "sync" && pendingCnt > 0 -> Color(0xFFB45309)
                            else -> Color(0xFF1E3A5F)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bg)
                                .clickable { activeTab = key }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Active Module Body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    "purchase" -> NativeProcurementScreen(
                        vm = vm,
                        onPrintReceipt = onPrintReceipt,
                        onExportBackup = onExportBackup
                    )
                    "members" -> NativeMembersScreen(
                        vm = vm,
                        societyName = ui.auth.societyName,
                        printerWidth = ui.auth.printerWidth,
                        onPrintReceipt = onPrintReceipt
                    )
                    "advances" -> NativeAdvancesScreen(
                        vm = vm,
                        members = members,
                        societyName = ui.auth.societyName,
                        printerWidth = ui.auth.printerWidth,
                        onPrintReceipt = onPrintReceipt
                    )
                    "feed" -> NativeCattleFeedScreen(
                        vm = vm,
                        members = members,
                        societyName = ui.auth.societyName,
                        printerWidth = ui.auth.printerWidth,
                        onPrintReceipt = onPrintReceipt
                    )
                    "dashboard" -> NativeDashboardScreen()
                    "sync" -> NativeSyncCenterScreen(vm = vm, onExportBackup = onExportBackup)
                    "diag" -> NativeDiagnosticsScreen(vm = vm, actions = diagActions)
                    else -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            modifier = Modifier.padding(16.dp).fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("No Native Modules Assigned", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 16.sp)
                                Text("Ask your administrator to enable module permissions for role '${ui.auth.role}'.", fontSize = 12.5.sp, color = AmpsMuted)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { vm.refreshPermissionsOnly(true) }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal)) { Text("Refresh Rights") }
                                    OutlinedButton(onClick = onOpenWebView) { Text("Open Web ERP") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
