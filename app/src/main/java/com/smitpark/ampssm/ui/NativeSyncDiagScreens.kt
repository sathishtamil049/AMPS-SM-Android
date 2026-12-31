package com.smitpark.ampssm.ui

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import com.smitpark.ampssm.BuildConfig
import com.smitpark.ampssm.data.AppUpdateManager
import com.smitpark.ampssm.data.ServerApkManifest
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.Context
import android.hardware.usb.UsbManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.HardwarePresets
import com.smitpark.ampssm.data.MobileApiClient
import com.smitpark.ampssm.data.UsbOtgInspector
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale

data class BtDeviceRow(val name: String, val address: String)
data class UsbDeviceRow(val deviceId: Int, val label: String)
data class UsbPrinterRow(val key: String, val name: String, val isNativeClass7: Boolean)

interface HardwareDiagActions {
    fun getBluetoothStateText(): String
    fun getPermissionsSummary(): String
    fun listPairedBt(): List<BtDeviceRow>
    fun listUsbDevices(): List<UsbDeviceRow>
    fun connectBt(kind: String, mac: String)
    fun connectUsb(kind: String, deviceId: Int, baud: Int)
    fun disconnectKind(kind: String)
    fun sendRawCommand(kind: String, cmd: String): Boolean
    fun savePrinter(mac: String, name: String)
    fun getSavedPrinterName(): String
    fun getPrintMode(): String
    fun setPrintMode(mode: String)
    fun testPrint(width: String)
    fun getPendingPrintJobsJson(): String
    fun reprintNext()
    fun clearPrintQueue()
    fun isKindConnected(kind: String): Boolean
    fun getDefaultScaleTarget(): String
    fun getDefaultScaleLabel(): String
    fun setDefaultScale(target: String, label: String)
    fun getDefaultAnalyserTarget(): String
    fun getDefaultAnalyserLabel(): String
    fun setDefaultAnalyser(target: String, label: String)
    fun getAutoConnectHw(): Boolean
    fun setAutoConnectHw(enabled: Boolean)
    fun connectDefaultHardware()
    fun getPrinterTransport(): String
    fun listUsbPrinters(): List<UsbPrinterRow>
    fun saveUsbPrinter(key: String, paperWidth: String, baud: Int)
    fun getSavedUsbPrinterName(): String
    fun getSavedUsbPrinterWidth(): String
    fun getSavedUsbPrinterBaud(): Int
    fun clearUsbPrinter()
    fun getDefaultPaperWidth(): String
    fun setDefaultPaperWidth(width: String)
    fun get4InchDotWidth(): Int
    fun set4InchDotWidth(dots: Int)
    fun getAutoCutEnabled(): Boolean
    fun setAutoCutEnabled(enabled: Boolean)
    fun getLeadInFeedDots(): Int
    fun setLeadInFeedDots(dots: Int)
    fun getFontScale2Inch(): Int
    fun setFontScale2Inch(pct: Int)
    fun getFontScale4Inch(): Int
    fun setFontScale4Inch(pct: Int)
}

@Composable
fun NativeSyncCenterScreen(
    vm: NativeProcurementViewModel,
    onExportBackup: () -> Unit
) {
    val ui by vm.ui.collectAsState()
    val pendingCnt by vm.pendingCount.collectAsState()
    val failedCnt by vm.failedCount.collectAsState()
    val syncedCnt by vm.syncedCount.collectAsState()
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val members by vm.members.collectAsState()
    val allQ by vm.allQueue.collectAsState()

    var filterMode by remember { mutableStateOf("unsynced") } // unsynced | failed | synced | all
    val shown = remember(filterMode, allQ) {
        when (filterMode) {
            "unsynced" -> allQ.filter { it.syncStatus != "SYNCED" }
            "failed" -> allQ.filter { it.syncStatus == "FAILED" }
            "synced" -> allQ.filter { it.syncStatus == "SYNCED" }
            else -> allQ
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sync Center (Local vs Server)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                    Text("Last Catalog Sync: ${ui.lastCatalogSync}", fontSize = 11.5.sp, color = AmpsMuted)
                    Text("Last Queue Sync  : ${ui.lastQueueSync}", fontSize = 11.5.sp, color = AmpsMuted)
                    AmpsRefreshBar(ui.isBusy)
                    Text("Last Diagnostic  : ${api.getLastSyncDiagnostic()}", fontSize = 11.sp, color = AmpsNavy, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        SyncKpi("PENDING", "$pendingCnt", AmpsWarn, Modifier.weight(1f))
                        SyncKpi("FAILED", "$failedCnt", AmpsDanger, Modifier.weight(1f))
                        SyncKpi("SYNCED", "$syncedCnt", AmpsSuccess, Modifier.weight(1f))
                        SyncKpi("MEMBERS", "${members.size}", AmpsNavy, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        if (ui.auth.canAddRecord) {
                            Button(onClick = vm::syncPendingNow, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), modifier = Modifier.weight(1f)) {
                                Text("Sync Queue", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Button(onClick = vm::refreshCatalogOnly, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy), modifier = Modifier.weight(1f)) {
                            Text("Sync Catalog", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        if (ui.auth.canAddRecord) OutlinedButton(onClick = vm::retryAllFailed, modifier = Modifier.weight(1f)) { Text("Retry Failed", fontSize = 11.sp) }
                        OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text("Export JSON", fontSize = 11.sp) }
                        OutlinedButton(onClick = vm::clearSyncedHistory, modifier = Modifier.weight(1f)) { Text("Clear Synced", fontSize = 11.sp) }
                    }
                    if (ui.statusBanner.isNotBlank()) {
                        Text(ui.statusBanner, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (ui.isErrorBanner) AmpsDanger else AmpsSuccess)
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("unsynced" to "Unsynced", "failed" to "Failed", "synced" to "Synced", "all" to "All").forEach { (k, lbl) ->
                    FilterChip(selected = filterMode == k, onClick = { filterMode = k }, label = { Text(lbl, fontSize = 11.sp) })
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Text(
                        if (filterMode == "unsynced") "All entries are synced with server." else "No records in this filter.",
                        modifier = Modifier.padding(16.dp),
                        color = AmpsMuted,
                        fontSize = 13.sp
                    )
                }
            }
        }

        items(shown, key = { it.clientUuid }) { r ->
            val stCol = when (r.syncStatus) {
                "SYNCED" -> AmpsSuccess
                "FAILED" -> AmpsDanger
                else -> AmpsWarn
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#${r.memCode}  ${r.memberName}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                        Text(r.serverBillNo.ifBlank { r.syncStatus }, color = stCol, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp)
                    }
                    Text("${r.procDate} ${r.shift} • ${"%.3f".format(Locale.US, r.qtyLtr)} L • F:${r.fat} S:${r.snf} CLR:${r.lrVal} W:${r.waterPct}% • ₹${"%.2f".format(Locale.US, r.grossAmount)}", fontSize = 11.sp, color = AmpsMuted)
                    if (r.lastError.isNotBlank()) {
                        Text("Error: ${r.lastError} (attempts: ${r.attempts})", fontSize = 11.sp, color = AmpsDanger, fontWeight = FontWeight.SemiBold)
                    }
                    if (r.syncStatus != "SYNCED") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (ui.auth.canAddRecord) TextButton(onClick = { vm.retryQueueEntry(r.clientUuid) }) { Text("Retry Now", fontSize = 11.5.sp, color = AmpsTeal) }
                            if (ui.auth.canAddRecord || ui.auth.canDeleteRecord) TextButton(onClick = { vm.deleteQueueEntry(r.localId) }) { Text("Delete", fontSize = 11.5.sp, color = AmpsDanger) }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
fun NativeDiagnosticsScreen(
    vm: NativeProcurementViewModel,
    actions: HardwareDiagActions,
    initialTab: String = "devices"
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()
    val serialLogs by vm.serialLogs.collectAsState()

    var diagTab by remember(initialTab) { mutableStateOf(initialTab) } // devices | printers | console | system
    var analyzerConnMode by remember { mutableStateOf(api.getAnalyzerConnMode()) }
    var analyzerBaudPref by remember { mutableIntStateOf(api.getAnalyzerBaudPref()) }
    var scaleConnMode by remember { mutableStateOf(api.getScaleConnMode()) }
    var demoTestMode by remember { mutableStateOf(false) }
    var showInlineConsole by remember { mutableStateOf(false) }
    var connMenuOpen by remember { mutableStateOf(false) }
    var baudMenuOpen by remember { mutableStateOf(false) }
    var brandMenuOpen by remember { mutableStateOf(false) }
    var scaleMenuOpen by remember { mutableStateOf(false) }
    var scaleBaudPref by remember { mutableIntStateOf(api.getScaleBaudPref()) }
    var scaleBaudMenuOpen by remember { mutableStateOf(false) }
    var scaleDataType by remember { mutableStateOf(api.getScaleDataType()) }
    var analyzerDataType by remember { mutableStateOf(api.getAnalyzerDataType()) }
    var consoleScaleBaudMenu by remember { mutableStateOf(false) }
    var consoleAnalBaudMenu by remember { mutableStateOf(false) }
    var sampleFrameInput by remember { mutableStateOf("") }
    var decodedCheckResult by remember { mutableStateOf("") }
    var btState by remember { mutableStateOf(actions.getBluetoothStateText()) }
    var permState by remember { mutableStateOf(actions.getPermissionsSummary()) }
    var pairedBt by remember { mutableStateOf(actions.listPairedBt()) }
    var usbList by remember { mutableStateOf(actions.listUsbDevices()) }
    var usbPrinters by remember { mutableStateOf(actions.listUsbPrinters()) }
    var printerTransport by remember { mutableStateOf(actions.getPrinterTransport()) }
    var usbPrinterName by remember { mutableStateOf(actions.getSavedUsbPrinterName()) }
    var usbPrinterBaud by remember { mutableStateOf(actions.getSavedUsbPrinterBaud()) }
    var defPaperW by remember { mutableStateOf(actions.getDefaultPaperWidth()) }
    var fourInchDots by remember { mutableStateOf(actions.get4InchDotWidth()) }
    var autoCut by remember { mutableStateOf(actions.getAutoCutEnabled()) }
    var leadInDots by remember { mutableStateOf(actions.getLeadInFeedDots()) }
    var fontScale2 by remember { mutableStateOf(actions.getFontScale2Inch()) }
    var fontScale4 by remember { mutableStateOf(actions.getFontScale4Inch()) }
    var analPreset by remember { mutableStateOf(api.getAnalyserPreset()) }
    var scaleTerm by remember { mutableStateOf(api.getScaleTerminator()) }
    var devRefreshTick by remember { mutableStateOf(0) }
    var printerName by remember { mutableStateOf(actions.getSavedPrinterName()) }
    var printMode by remember { mutableStateOf(actions.getPrintMode()) }
    var printQ by remember { mutableStateOf<List<String>>(emptyList()) }
    var txKind by remember { mutableStateOf("scale") }
    var txCmd by remember { mutableStateOf("T") }
    var urlDraft by remember(ui.serverUrl) { mutableStateOf(ui.serverUrl) }
    var pinDraft by remember { mutableStateOf("") }
    var serverPing by remember { mutableStateOf("Tap Ping to test") }
    var defScaleLbl by remember { mutableStateOf(actions.getDefaultScaleLabel()) }
    var defAnalLbl by remember { mutableStateOf(actions.getDefaultAnalyserLabel()) }
    var autoConn by remember { mutableStateOf(actions.getAutoConnectHw()) }
    var timeoutMs by remember { mutableStateOf(api.getReadTimeoutMs()) }
    var apiLogs by remember { mutableStateOf(MobileApiClient.getApiDiagnostics()) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    fun refreshAll() {
        btState = actions.getBluetoothStateText()
        permState = actions.getPermissionsSummary()
        pairedBt = actions.listPairedBt()
        usbList = actions.listUsbDevices()
        usbPrinters = actions.listUsbPrinters()
        printerTransport = actions.getPrinterTransport()
        usbPrinterName = actions.getSavedUsbPrinterName()
        usbPrinterBaud = actions.getSavedUsbPrinterBaud()
        defPaperW = actions.getDefaultPaperWidth()
        fourInchDots = actions.get4InchDotWidth()
        autoCut = actions.getAutoCutEnabled()
        leadInDots = actions.getLeadInFeedDots()
        fontScale2 = actions.getFontScale2Inch()
        fontScale4 = actions.getFontScale4Inch()
        analPreset = api.getAnalyserPreset()
        scaleTerm = api.getScaleTerminator()
        printerName = actions.getSavedPrinterName()
        printMode = actions.getPrintMode()
        defScaleLbl = actions.getDefaultScaleLabel()
        defAnalLbl = actions.getDefaultAnalyserLabel()
        autoConn = actions.getAutoConnectHw()
        timeoutMs = api.getReadTimeoutMs()
        apiLogs = MobileApiClient.getApiDiagnostics()
        printQ = try {
            val arr = JSONArray(actions.getPendingPrintJobsJson())
            List(arr.length()) {
                val o = arr.getJSONObject(it)
                "#${o.optLong("id")} • ${o.optString("title")} [${o.optString("status").uppercase(Locale.US)}] ${o.optString("last_error")}"
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(Unit) { refreshAll() }
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    val scaleLive = actions.isKindConnected("scale")
    val analLive = actions.isKindConnected("analyser")
    val btOn = btState.startsWith("ON")
    val activePrinterShort = if (printerTransport == "usb") {
        usbPrinterName.ifBlank { "None" }
    } else {
        printerName.ifBlank { "None" }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmpsBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1) Executive Gradient Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(AmpsNavyDark, AmpsNavy, AmpsTeal)))
                    .padding(horizontal = 13.dp, vertical = 11.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Hardware & Diagnostics",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Bluetooth • USB-OTG • Printers • System",
                                color = AmpsMint,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .clickable { refreshAll() }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text("↻ Scan", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }

                    // Compact 2x2 Live Hardware Status Grid
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DiagStatusTile("BLUETOOTH", btState.take(18), if (btOn) AmpsSuccess else AmpsDanger, Modifier.weight(1f))
                        DiagStatusTile("SCALE (9600)", if (scaleLive) "CONNECTED" else "DISCONNECTED", if (scaleLive) AmpsSuccess else AmpsMuted, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DiagStatusTile("ANALYSER (2400)", if (analLive) "CONNECTED" else "DISCONNECTED", if (analLive) AmpsSuccess else AmpsMuted, Modifier.weight(1f))
                        DiagStatusTile(
                            "PRINTER (${printerTransport.uppercase(Locale.US)})",
                            activePrinterShort.take(18),
                            if (activePrinterShort != "None") AmpsMint else AmpsWarn,
                            Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2) Clean Segmented Category Tabs
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "devices" to "Devices",
                    "printers" to "Printers",
                    "console" to "Console",
                    "system" to "System"
                ).forEach { (key, lbl) ->
                    val sel = diagTab == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) AmpsTeal else Color.Transparent)
                            .clickable { diagTab = key; refreshAll() }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            lbl,
                            color = if (sel) Color.White else AmpsNavy,
                            fontSize = 11.5.sp,
                            fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        when (diagTab) {
            // ==================== TAB 1: DEVICES ====================
            "devices" -> {
                // 1) Enable Machine Auto-Data Capture Toggle Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmpsBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(AmpsDairyGreenSoft),
                                contentAlignment = Alignment.Center
                            ) { Text("⟳", fontSize = 18.sp, color = AmpsDairyGreen, fontWeight = FontWeight.Bold) }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Machine Auto-Data Capture", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                Text("Auto-fetch FAT, SNF and Weight directly from machine", fontSize = 10.5.sp, color = AmpsMuted)
                            }
                            Switch(
                                checked = autoConn,
                                onCheckedChange = { enabled ->
                                    autoConn = enabled
                                    actions.setAutoConnectHw(enabled)
                                    vm.notifyBanner(if (enabled) "Auto-Data Capture enabled" else "Auto-Data Capture paused", isError = false)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AmpsDairyGreen
                                )
                            )
                        }
                    }
                }

                // 2) Milk Analyzer / DPU Setup Card
                item {
                    val connOptions = listOf(
                        Triple("bt_spp", "Bluetooth SPP", "Wireless Bluetooth Serial Connection (SPP)"),
                        Triple("usb_otg", "USB OTG Serial", "Direct USB OTG Cable (UART/CDC)"),
                        Triple("wifi_tcp", "WiFi / TCP Socket", "Connect to DPU Hotspot (192.168.4.1 Client)"),
                        Triple("wifi_push", "WiFi Server (DPU Push)", "DPU sends data directly to Phone (Port 8080)")
                    )
                    val curConn = connOptions.firstOrNull { it.first == analyzerConnMode } ?: connOptions.first()
                    val curBaud = HardwarePresets.BAUD_RATE_OPTIONS.firstOrNull { it.first == analyzerBaudPref } ?: HardwarePresets.BAUD_RATE_OPTIONS.first()
                    val curBrand = HardwarePresets.findPreset(analPreset)

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmpsBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Milk Analyzer / DPU Setup", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFF0284C7))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (analLive) AmpsSuccessSoft else AmpsDangerSoft)
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (analLive) "● Connected" else "● Not Connected",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (analLive) AmpsSuccess else AmpsDanger
                                    )
                                }
                            }

                            Text("Connection Mode", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HwSelectorRow(
                                    icon = when (curConn.first) {
                                        "usb_otg" -> "🔧"
                                        "wifi_tcp", "wifi_push" -> "☁"
                                        else -> "ᛒ"
                                    },
                                    iconTint = when (curConn.first) {
                                        "usb_otg" -> Color(0xFFD97706)
                                        "wifi_tcp" -> Color(0xFF7C3AED)
                                        "wifi_push" -> AmpsDairyGreen
                                        else -> Color(0xFF2563EB)
                                    },
                                    title = curConn.second,
                                    subtitle = curConn.third,
                                    onClick = { connMenuOpen = true }
                                )
                                DropdownMenu(expanded = connMenuOpen, onDismissRequest = { connMenuOpen = false }) {
                                    connOptions.forEach { (k, ttl, sub) ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(ttl, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                                    Text(sub, fontSize = 10.5.sp, color = AmpsMuted)
                                                }
                                            },
                                            onClick = {
                                                analyzerConnMode = k
                                                api.setAnalyzerConnMode(k)
                                                connMenuOpen = false
                                                vm.notifyBanner("Analyzer mode: $ttl", isError = false)
                                            }
                                        )
                                    }
                                }
                            }

                            Text("Baud Rate", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HwSelectorRow(
                                    icon = "⚡",
                                    iconTint = AmpsSuccess,
                                    title = curBaud.second,
                                    subtitle = curBaud.third,
                                    onClick = { baudMenuOpen = true }
                                )
                                DropdownMenu(expanded = baudMenuOpen, onDismissRequest = { baudMenuOpen = false }) {
                                    HardwarePresets.BAUD_RATE_OPTIONS.forEach { (bVal, bLbl, bSub) ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(bLbl, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                                    Text(bSub, fontSize = 10.5.sp, color = AmpsMuted)
                                                }
                                            },
                                            onClick = {
                                                analyzerBaudPref = bVal
                                                api.setAnalyzerBaudPref(bVal)
                                                val effBaud = if (bVal > 0) bVal else curBrand.baud
                                                api.setAnalyserPreset(curBrand.key, effBaud, curBrand.protocol)
                                                baudMenuOpen = false
                                                vm.notifyBanner("Baud rate set: $bLbl", isError = false)
                                            }
                                        )
                                    }
                                }
                            }

                            Text("Machine Protocol / Brand", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HwSelectorRow(
                                    icon = "🧪",
                                    iconTint = AmpsDairyGreen,
                                    title = curBrand.label,
                                    subtitle = curBrand.dataLabel,
                                    onClick = { brandMenuOpen = true }
                                )
                                DropdownMenu(expanded = brandMenuOpen, onDismissRequest = { brandMenuOpen = false }) {
                                    HardwarePresets.ANALYSER_PRESETS.forEach { p ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(p.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                                    Text(p.dataLabel, fontSize = 10.5.sp, color = AmpsMuted)
                                                }
                                            },
                                            onClick = {
                                                analPreset = p.key
                                                val effBaud = if (analyzerBaudPref > 0) analyzerBaudPref else p.baud
                                                api.setAnalyserPreset(p.key, effBaud, p.protocol)
                                                brandMenuOpen = false
                                                vm.notifyBanner("Protocol: ${p.label} ($effBaud baud)", isError = false)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3) Weighing Scale / Balance Setup Card
                item {
                    val scaleOptions = listOf(
                        Triple("combined_dpu", "Same as Analyzer (Combined DPU)", "Single Bluetooth / serial port for Analyzer & Weight"),
                        Triple("bt_scale", "Separate Bluetooth Scale", "Independent Bluetooth Weighing Scale"),
                        Triple("usb_scale", "USB OTG Cable", "Connect Scale directly via USB cable"),
                        Triple("manual", "None / Manual Entry", "Do not connect scale (Type weight manually)")
                    )
                    val curScaleMode = scaleOptions.firstOrNull { it.first == scaleConnMode } ?: scaleOptions.last()
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmpsBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Weighing Scale / Balance Setup", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = AmpsSuccess)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (scaleLive) AmpsSuccessSoft else AmpsSurfaceAlt)
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (scaleLive) "● Connected" else if (scaleConnMode == "manual") "✎ Manual Entry Active" else "● Disconnected",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (scaleLive) AmpsSuccess else AmpsMuted
                                    )
                                }
                            }
                            Text("Connection Mode", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HwSelectorRow(
                                    icon = when (curScaleMode.first) {
                                        "combined_dpu" -> "✓"
                                        "bt_scale" -> "ᛒ"
                                        "usb_scale" -> "🔧"
                                        else -> "✎"
                                    },
                                    iconTint = when (curScaleMode.first) {
                                        "combined_dpu" -> AmpsSuccess
                                        "bt_scale" -> Color(0xFF2563EB)
                                        "usb_scale" -> Color(0xFFD97706)
                                        else -> AmpsDairyGreen
                                    },
                                    title = curScaleMode.second,
                                    subtitle = curScaleMode.third,
                                    onClick = { scaleMenuOpen = true }
                                )
                                DropdownMenu(expanded = scaleMenuOpen, onDismissRequest = { scaleMenuOpen = false }) {
                                    scaleOptions.forEach { (k, ttl, sub) ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(ttl, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                                    Text(sub, fontSize = 10.5.sp, color = AmpsMuted)
                                                }
                                            },
                                            onClick = {
                                                scaleConnMode = k
                                                api.setScaleConnMode(k)
                                                scaleMenuOpen = false
                                                vm.notifyBanner("Scale mode: $ttl", isError = false)
                                            }
                                        )
                                    }
                                }
                            }

                            // Scale Baud Rate Selector
                            val curScaleBaud = HardwarePresets.BAUD_RATE_OPTIONS.firstOrNull { it.first == scaleBaudPref } ?: HardwarePresets.BAUD_RATE_OPTIONS[1]
                            Text("Scale Baud Rate", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HwSelectorRow(
                                    icon = "⚡",
                                    iconTint = AmpsSuccess,
                                    title = curScaleBaud.second,
                                    subtitle = curScaleBaud.third,
                                    onClick = { scaleBaudMenuOpen = true }
                                )
                                DropdownMenu(expanded = scaleBaudMenuOpen, onDismissRequest = { scaleBaudMenuOpen = false }) {
                                    HardwarePresets.BAUD_RATE_OPTIONS.forEach { (bVal, bLbl, bSub) ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(bLbl, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                                    Text(bSub, fontSize = 10.5.sp, color = AmpsMuted)
                                                }
                                            },
                                            onClick = {
                                                scaleBaudPref = bVal
                                                api.setScaleBaudPref(bVal)
                                                scaleBaudMenuOpen = false
                                                vm.notifyBanner("Scale baud rate set: $bLbl", isError = false)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4) Live Machine Reading & Test Card (with Demo Test Mode & Expandable Real-Time Console)
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmpsBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Live Machine Reading & Test", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = AmpsInk)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (demoTestMode) AmpsDairyGoldSoft else AmpsSuccessSoft)
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (demoTestMode) "Demo Test Mode (ON)" else "Live Machine Mode",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (demoTestMode) Color(0xFFB45309) else AmpsSuccess
                                    )
                                }
                            }

                            if (demoTestMode) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AmpsDairyGoldSoft)
                                        .padding(9.dp)
                                ) {
                                    Text(
                                        "⚠ Demo Test Mode is ACTIVE. Sample readings are displayed for verification. Turn OFF to connect to real hardware.",
                                        fontSize = 11.sp,
                                        color = Color(0xFF92400E),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            val dispFat = if (demoTestMode) "4.50" else ui.fatInput.ifBlank { "--.-" }
                            val dispSnf = if (demoTestMode) "8.55" else ui.snfInput.ifBlank { "--.-" }
                            val dispClr = if (demoTestMode) "28.5" else ui.lrInput.ifBlank { "--.-" }
                            val dispWt = if (demoTestMode) "12.50" else ui.liveScaleDisplay.ifBlank { ui.qtyLtrInput.ifBlank { "--.-" } }

                            val isNegWt = !demoTestMode && ((ui.liveScaleLtr ?: 0.0) < 0.0)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                LiveReadingBox("FAT (%)", dispFat, Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f))
                                LiveReadingBox("SNF (%)", dispSnf, Color(0xFFECFDF5), Color(0xFF0F766E), Modifier.weight(1f))
                                LiveReadingBox("CLR", dispClr, Color(0xFFF5F3FF), Color(0xFF7C3AED), Modifier.weight(1f))
                                LiveReadingBox(
                                    "Weight",
                                    dispWt,
                                    if (isNegWt) Color(0xFFFEF2F2) else Color(0xFFF0FDF4),
                                    if (isNegWt) Color(0xFFB91C1C) else Color(0xFF15803D),
                                    Modifier.weight(1f)
                                )
                            }

                            if (!demoTestMode && ui.scaleConnected && ui.liveScaleRaw.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isNegWt) Color(0xFFFEF2F2) else Color(0xFFF0FDF4))
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Live RX: ${ui.liveScaleRaw}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isNegWt) Color(0xFFB91C1C) else Color(0xFF166534)
                                    )
                                    Text(
                                        "Tare (T)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AmpsDairyGreen,
                                        modifier = Modifier.clickable { vm.tareScaleNow(silent = false) }
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (demoTestMode) {
                                        vm.onQtyChanged("12.50")
                                        vm.onFatChanged("4.50")
                                        vm.onSnfChanged("8.55")
                                        vm.appendSerialLog("DEMO", "FAT:4.50 SNF:8.55 CLR:28.5 WT:12.50L")
                                        vm.notifyBanner("Demo telemetry pushed to Collection screen (4.50 / 8.55 / 12.50 L)", isError = false)
                                    } else if (scaleLive || analLive) {
                                        refreshAll()
                                        val scTxt = if (scaleLive) "Scale Live: ${ui.liveScaleDisplay.ifBlank { "waiting" }} L (${ui.liveScaleRaw.ifBlank { "connected" }})" else "Scale OFF"
                                        val anTxt = if (analLive) "Analyser Live" else "Analyser OFF"
                                        vm.notifyBanner("✓ $scTxt · $anTxt", isError = false)
                                    } else {
                                        actions.connectDefaultHardware()
                                        val usbNow = actions.listUsbDevices()
                                        if (!actions.isKindConnected("scale") && usbNow.isNotEmpty() && scaleConnMode == "usb_scale") {
                                            val effB = if (scaleBaudPref > 0) scaleBaudPref else 9600
                                            actions.connectUsb("scale", usbNow.first().deviceId, effB)
                                        }
                                        refreshAll()
                                        vm.notifyBanner("Testing & connecting configured hardware...", isError = false)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("⟳  TEST CONNECTION", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { demoTestMode = !demoTestMode },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.2.dp, if (demoTestMode) AmpsDanger else AmpsDairyGreen),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text(
                                        if (demoTestMode) "■ STOP DEMO" else "🧪 DEMO TEST",
                                        color = if (demoTestMode) AmpsDanger else AmpsDairyGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        demoTestMode = false
                                        actions.disconnectKind("scale")
                                        actions.disconnectKind("analyser")
                                        refreshAll()
                                        vm.notifyBanner("Hardware connections reset", isError = false)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.2.dp, AmpsDanger.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text("✕ RESET", color = AmpsDanger, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showInlineConsole = !showInlineConsole }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("<> Real-Time Machine Console (${serialLogs.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
                                Text(if (showInlineConsole) "▲" else "▼", fontSize = 11.sp, color = AmpsMuted)
                            }
                            if (showInlineConsole) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Scale    : ${ui.scaleStatus}", color = Color(0xFF86EFAC), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                                        Text("Analyser : ${ui.analyserStatus}", color = Color(0xFF93C5FD), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                                        if (serialLogs.isEmpty()) {
                                            Text("(waiting for serial frames...)", color = Color(0xFF94A3B8), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                        } else {
                                            serialLogs.take(6).forEach { ln ->
                                                Text(ln, color = Color(0xFFE2E8F0), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    val otgSnap = remember(ctx, devRefreshTick) { UsbOtgInspector.inspect(ctx) }
                    DiagSectionCard(
                        icon = "🔌",
                        title = "OTG USB Host Status",
                        subtitle = when {
                            !otgSnap.hostSupported -> "USB Host not supported on this device"
                            !otgSnap.connected -> "No USB OTG serial/printer device detected"
                            else -> "${otgSnap.devices.size} USB OTG device(s) attached"
                        },
                        accent = if (otgSnap.connected) AmpsSuccess else AmpsWarn
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (otgSnap.hostSupported) "USB Host: Supported" else "USB Host: Unavailable", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            OutlinedButton(onClick = { devRefreshTick += 1 }) { Text("Refresh OTG", fontSize = 10.5.sp) }
                        }
                        if (!otgSnap.hostSupported) {
                            Text("This Android device does not report USB Host (OTG) hardware support.", fontSize = 11.5.sp, color = AmpsMuted)
                        } else if (!otgSnap.connected) {
                            Text("Connect an OTG cable with RS232-to-USB adapter, scale, analyzer, or USB thermal printer.", fontSize = 11.5.sp, color = AmpsMuted)
                        } else {
                            otgSnap.devices.forEach { d ->
                                Text(
                                    "• ${d.productName} (${d.manufacturerName}) VID:${d.vendorId} PID:${d.productId} IF:${d.interfaceCount} ${if (d.hasPermission) "[OK]" else "[PERM]"}",
                                    fontSize = 11.5.sp,
                                    color = AmpsInk
                                )
                                Text("  ${d.compatibilityNote}", fontSize = 10.5.sp, color = AmpsMuted)
                            }
                        }
                    }
                }
                item {
                    DiagSectionCard(
                        icon = "🧪",
                        title = "Milk Analyzer & Scale Presets",
                        subtitle = "One-tap FAT+SNF+CLR+Water decoder & scale line ending",
                        accent = AmpsInfo
                    ) {
                        val curP = HardwarePresets.findPreset(analPreset)
                        Text("Active: ${curP.label} • ${curP.baud} baud • ${curP.protocol}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            HardwarePresets.ANALYSER_PRESETS.take(6).forEach { p ->
                                FilterChip(
                                    selected = analPreset == p.key,
                                    onClick = {
                                        analPreset = p.key
                                        api.setAnalyserPreset(p.key, p.baud, p.protocol)
                                        vm.notifyBanner("Analyzer preset: ${p.label} (${p.baud} baud)", isError = false)
                                    },
                                    label = { Text(p.label, fontSize = 10.5.sp) }
                                )
                            }
                        }
                        HorizontalDivider(color = AmpsBorderSoft)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Scale Reading Ends With", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            OutlinedButton(onClick = {
                                vm.tareScaleNow(silent = false)
                            }) { Text("Zero / Tare Scale", fontSize = 10.5.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("\n" to "New line (\n)", "\r\n" to "CRLF (\r\n)", "\r" to "CR (\r)").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = scaleTerm == k,
                                    onClick = { scaleTerm = k; api.setScaleTerminator(k) },
                                    label = { Text(lbl, fontSize = 10.5.sp) }
                                )
                            }
                        }
                    }
                }
                item {
                    DiagSectionCard(
                        icon = "⭐",
                        title = "Default Hardware Slots",
                        subtitle = "Saved devices auto-connect when enabled",
                        accent = AmpsIndigo
                    ) {
                        DiagKeyValueRow("Default Scale", defScaleLbl.ifBlank { "Not configured" }, if (defScaleLbl.isNotBlank()) AmpsNavy else AmpsMuted)
                        DiagKeyValueRow("Default Analyser", defAnalLbl.ifBlank { "Not configured" }, if (defAnalLbl.isNotBlank()) AmpsTeal else AmpsMuted)
                        DiagKeyValueRow("Default Printer", "${printerTransport.uppercase(Locale.US)} • $activePrinterShort", AmpsInk)

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = autoConn,
                                onClick = { autoConn = !autoConn; actions.setAutoConnectHw(autoConn) },
                                label = { Text(if (autoConn) "✓ Auto-Connect" else "Auto-Connect", fontSize = 10.5.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsTealSoft, selectedLabelColor = AmpsTealDark),
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = ui.leaveGuardHwWarn,
                                onClick = { vm.setLeaveGuardHwWarn(!ui.leaveGuardHwWarn) },
                                label = { Text(if (ui.leaveGuardHwWarn) "🛡️ HW Guard ON" else "HW Guard OFF", fontSize = 10.5.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsInfoSoft, selectedLabelColor = AmpsNavy),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    actions.connectDefaultHardware()
                                    vm.appendSerialLog("HW", "Connecting saved default devices...")
                                    refreshAll()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1.3f)
                            ) { Text("Connect Defaults", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                            OutlinedButton(
                                onClick = {
                                    actions.setDefaultScale("", "")
                                    actions.setDefaultAnalyser("", "")
                                    refreshAll()
                                },
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(0.9f)
                            ) { Text("Clear", fontSize = 11.5.sp, color = AmpsDanger, maxLines = 1) }
                        }
                        if (scaleLive || analLive) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                if (scaleLive) {
                                    OutlinedButton(onClick = { actions.disconnectKind("scale"); refreshAll() }, modifier = Modifier.weight(1f)) {
                                        Text("Drop Scale", fontSize = 11.sp, color = AmpsDanger)
                                    }
                                }
                                if (analLive) {
                                    OutlinedButton(onClick = { actions.disconnectKind("analyser"); refreshAll() }, modifier = Modifier.weight(1f)) {
                                        Text("Drop Analyser", fontSize = 11.sp, color = AmpsDanger)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "📶",
                        title = "Paired Bluetooth Devices (${pairedBt.size})",
                        subtitle = "Assign any device to Scale, Analyser or Printer",
                        accent = AmpsInfo
                    ) {
                        if (pairedBt.isEmpty()) {
                            Text("No paired Bluetooth devices found. Pair your Pi 3B+, RS-232 bridge, or thermal printer in Android Bluetooth Settings, then tap Scan.", fontSize = 12.sp, color = AmpsMuted)
                        } else {
                            pairedBt.forEach { d ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt),
                                    border = BorderStroke(1.dp, AmpsBorderSoft),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(d.name, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Text(d.address, fontSize = 10.sp, color = AmpsMuted, fontFamily = FontFamily.Monospace)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            DiagActionPill("→ Scale", AmpsNavy) { actions.connectBt("scale", d.address); vm.appendSerialLog("BT", "Connecting Scale → ${d.name}"); refreshAll() }
                                            DiagActionPill("→ Anal.", AmpsTeal) { actions.connectBt("analyser", d.address); vm.appendSerialLog("BT", "Connecting Analyser → ${d.name}"); refreshAll() }
                                            DiagActionPill("→ Printer", AmpsInfo) { actions.savePrinter(d.address, d.name); popupMsg = PopupMessage("Printer Saved", "Bluetooth Printer: ${d.name}"); refreshAll() }
                                            DiagActionPill("★ Def Scale", AmpsIndigo) { actions.setDefaultScale("BT:${d.address}", "BT ${d.name}"); refreshAll() }
                                            DiagActionPill("★ Def Anal.", AmpsPurple) { actions.setDefaultAnalyser("BT:${d.address}", "BT ${d.name}"); refreshAll() }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "🔌",
                        title = "USB-OTG Serial Ports (${usbList.size})",
                        subtitle = "CH340, CP210x, FTDI, PL2303 & CDC-ACM adapters",
                        accent = AmpsTeal
                    ) {
                        if (usbList.isEmpty()) {
                            Text("No USB-OTG serial adapters attached.", fontSize = 12.sp, color = AmpsMuted)
                        } else {
                            usbList.forEach { u ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt),
                                    border = BorderStroke(1.dp, AmpsBorderSoft),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(u.label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            val effScBaud = if (scaleBaudPref > 0) scaleBaudPref else 9600
                                            val effAnBaud = if (analyzerBaudPref > 0) analyzerBaudPref else api.getAnalyserBaud().takeIf { it > 0 } ?: 2400
                                            DiagActionPill("Scale $effScBaud", AmpsNavy) { actions.connectUsb("scale", u.deviceId, effScBaud); refreshAll() }
                                            DiagActionPill("Anal. $effAnBaud", AmpsTeal) { actions.connectUsb("analyser", u.deviceId, effAnBaud); refreshAll() }
                                            DiagActionPill("★ Def Scale", AmpsIndigo) { actions.setDefaultScale("USBID:${u.deviceId}", u.label); refreshAll() }
                                            DiagActionPill("★ Def Anal.", AmpsPurple) { actions.setDefaultAnalyser("USBID:${u.deviceId}", u.label); refreshAll() }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==================== TAB 2: PRINTERS ====================
            "printers" -> {
                item {
                    DiagSectionCard(
                        icon = "🖨️",
                        title = "Paper Profile & Print Quality",
                        subtitle = "Active: ${printerTransport.uppercase(Locale.US)} • $activePrinterShort",
                        accent = AmpsTeal
                    ) {
                        Text("Paper Width (Dots)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = defPaperW == "2inch", onClick = { actions.setDefaultPaperWidth("2inch"); defPaperW = "2inch" }, label = { Text("2\" (384)", fontSize = 10.5.sp) })
                            FilterChip(selected = defPaperW == "4inch" && fourInchDots == 576, onClick = { actions.setDefaultPaperWidth("4inch"); actions.set4InchDotWidth(576); defPaperW = "4inch"; fourInchDots = 576 }, label = { Text("3\"/80mm (576)", fontSize = 10.5.sp) })
                            FilterChip(selected = defPaperW == "4inch" && fourInchDots >= 800, onClick = { actions.setDefaultPaperWidth("4inch"); actions.set4InchDotWidth(832); defPaperW = "4inch"; fourInchDots = 832 }, label = { Text("4\" Wide (832)", fontSize = 10.5.sp) })
                        }

                        Text("Render Mode", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("auto" to "Auto Crisp", "raster" to "Raster", "text" to "Plain Text").forEach { (k, lbl) ->
                                FilterChip(selected = printMode == k, onClick = { actions.setPrintMode(k); printMode = k }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }

                        Text("Header Lead-In Feed & Cutter", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf(24 to "3mm", 48 to "6mm", 80 to "10mm").forEach { (dots, lbl) ->
                                FilterChip(selected = leadInDots == dots, onClick = { actions.setLeadInFeedDots(dots); leadInDots = dots }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                            FilterChip(
                                selected = autoCut,
                                onClick = { autoCut = !autoCut; actions.setAutoCutEnabled(autoCut) },
                                label = { Text(if (autoCut) "Auto-Cut ON" else "Tear-Bar (Safe)", fontSize = 10.5.sp) }
                            )
                        }

                        Text("Bill Font Size (2-inch / 4-inch)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("2\": $fontScale2%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { val n = (fontScale2 - 5).coerceAtLeast(70); actions.setFontScale2Inch(n); fontScale2 = n }) { Text("A-", fontSize = 11.sp) }
                            OutlinedButton(onClick = { val n = (fontScale2 + 5).coerceAtMost(145); actions.setFontScale2Inch(n); fontScale2 = n }) { Text("A+", fontSize = 11.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("4\": $fontScale4%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsInk, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { val n = (fontScale4 - 5).coerceAtLeast(70); actions.setFontScale4Inch(n); fontScale4 = n }) { Text("A-", fontSize = 11.sp) }
                            OutlinedButton(onClick = { val n = (fontScale4 + 5).coerceAtMost(145); actions.setFontScale4Inch(n); fontScale4 = n }) { Text("A+", fontSize = 11.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { actions.testPrint("2inch") },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Test 2\" Slip", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            Button(
                                onClick = { actions.testPrint("4inch") },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Test 4\" Slip", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "🔌",
                        title = "USB-OTG Printers (${usbPrinters.size})",
                        subtitle = "Supports Class 7 USB & USB-Serial thermal printers",
                        accent = AmpsIndigo
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Text("Serial Baud:", fontSize = 10.5.sp, color = AmpsMuted, modifier = Modifier.align(Alignment.CenterVertically))
                            listOf(9600, 19200, 38400, 115200).forEach { bd ->
                                FilterChip(selected = usbPrinterBaud == bd, onClick = { usbPrinterBaud = bd }, label = { Text("$bd", fontSize = 10.sp) })
                            }
                        }
                        if (usbPrinters.isEmpty()) {
                            Text("No USB-OTG thermal printer detected. Connect via OTG cable & power ON, then tap Scan.", fontSize = 12.sp, color = AmpsMuted)
                        } else {
                            usbPrinters.forEach { p ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt),
                                    border = BorderStroke(1.dp, AmpsBorderSoft),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${p.name} [${if (p.isNativeClass7) "Class 7" else "USB-Serial"}]", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            DiagActionPill("Map 2-inch", AmpsTeal) { actions.saveUsbPrinter(p.key, "2inch", usbPrinterBaud); refreshAll() }
                                            DiagActionPill("Map 4-inch", AmpsIndigo) { actions.saveUsbPrinter(p.key, "4inch", usbPrinterBaud); refreshAll() }
                                        }
                                    }
                                }
                            }
                        }
                        if (printerTransport == "usb" || usbPrinterName.isNotBlank()) {
                            OutlinedButton(onClick = { actions.clearUsbPrinter(); refreshAll() }, shape = RoundedCornerShape(9.dp)) {
                                Text("Switch Back to Bluetooth", fontSize = 11.5.sp, color = AmpsNavy)
                            }
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "📋",
                        title = "Print Queue (${printQ.size})",
                        subtitle = "Offline/failed receipts saved locally for reprint",
                        accent = if (printQ.isNotEmpty()) AmpsWarn else AmpsSuccess
                    ) {
                        if (printQ.isEmpty()) {
                            Text("Print queue is empty — all receipts printed cleanly.", fontSize = 12.sp, color = AmpsMuted)
                        } else {
                            printQ.forEach { line ->
                                Text(line, fontSize = 11.sp, color = AmpsInk, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { actions.reprintNext(); refreshAll() },
                                enabled = printQ.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Reprint Next", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = { actions.clearPrintQueue(); refreshAll() },
                                enabled = printQ.isNotEmpty(),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Clear Queue", fontSize = 11.5.sp, color = AmpsDanger) }
                        }
                    }
                }
            }

            // ==================== TAB 3: CONSOLE ====================
            "console" -> {
                item {
                    val scBaudLbl = HardwarePresets.BAUD_RATE_OPTIONS.firstOrNull { it.first == scaleBaudPref }?.second ?: "$scaleBaudPref bps"
                    val anBaudLbl = HardwarePresets.BAUD_RATE_OPTIONS.firstOrNull { it.first == analyzerBaudPref }?.second ?: "$analyzerBaudPref bps"
                    DiagSectionCard(
                        icon = "🔬",
                        title = "Baud Rate & Data Type Checker",
                        subtitle = "Configure Scale & Analyzer baud rates and verify incoming frame format",
                        accent = AmpsDairyGreen
                    ) {
                        // Scale Baud + Data Type
                        Text("Weighing Scale → Baud Rate & Data Type", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(onClick = { consoleScaleBaudMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Scale: $scBaudLbl ▾", fontSize = 11.sp, color = AmpsInk, maxLines = 1)
                                }
                                DropdownMenu(expanded = consoleScaleBaudMenu, onDismissRequest = { consoleScaleBaudMenu = false }) {
                                    HardwarePresets.BAUD_RATE_OPTIONS.forEach { (bv, bl, _) ->
                                        DropdownMenuItem(
                                            text = { Text(bl, fontSize = 12.sp) },
                                            onClick = { scaleBaudPref = bv; api.setScaleBaudPref(bv); consoleScaleBaudMenu = false }
                                        )
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("auto" to "Auto", "ascii" to "ASCII", "hex" to "HEX", "numeric" to "Numeric").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = scaleDataType == k,
                                    onClick = { scaleDataType = k; api.setScaleDataType(k) },
                                    label = { Text(lbl, fontSize = 10.5.sp) }
                                )
                            }
                        }

                        HorizontalDivider(color = AmpsBorderSoft)

                        // Analyzer Baud + Data Type
                        Text("Milk Analyzer → Baud Rate & Data Type", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsInfo)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(onClick = { consoleAnalBaudMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Analyzer: $anBaudLbl ▾", fontSize = 11.sp, color = AmpsInk, maxLines = 1)
                                }
                                DropdownMenu(expanded = consoleAnalBaudMenu, onDismissRequest = { consoleAnalBaudMenu = false }) {
                                    HardwarePresets.BAUD_RATE_OPTIONS.forEach { (bv, bl, _) ->
                                        DropdownMenuItem(
                                            text = { Text(bl, fontSize = 12.sp) },
                                            onClick = {
                                                analyzerBaudPref = bv
                                                api.setAnalyzerBaudPref(bv)
                                                val cp = HardwarePresets.findPreset(analPreset)
                                                api.setAnalyserPreset(cp.key, if (bv > 0) bv else cp.baud, cp.protocol)
                                                consoleAnalBaudMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("auto" to "Auto", "ascii" to "ASCII", "hex" to "HEX", "bcd_8" to "BCD-8", "brackets" to "((Brackets))").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = analyzerDataType == k,
                                    onClick = { analyzerDataType = k; api.setAnalyzerDataType(k) },
                                    label = { Text(lbl, fontSize = 10.5.sp) }
                                )
                            }
                        }

                        HorizontalDivider(color = AmpsBorderSoft)

                        // Data Type Checker Tester
                        OutlinedTextField(
                            value = sampleFrameInput,
                            onValueChange = { sampleFrameInput = it },
                            label = { Text("Frame to check (leave blank = latest log)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val rawFrame = sampleFrameInput.trim().ifBlank { serialLogs.firstOrNull().orEmpty() }
                                if (rawFrame.isBlank()) {
                                    decodedCheckResult = "No frame available yet. Connect hardware or paste a sample frame."
                                } else {
                                    val hexBytes = rawFrame.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }
                                    val isHexLike = Regex("^(?:[0-9a-fA-F]{2}[\\s:-]*){4,}$").matches(rawFrame)
                                    val detected = when {
                                        rawFrame.contains("((") -> "Bracketed ((...))"
                                        isHexLike -> "HEX / BCD Byte Stream"
                                        rawFrame.any { it.isLetter() } -> "ASCII Labeled Frame"
                                        else -> "Numeric / Plain Serial"
                                    }
                                    val parsedAnal = HardwarePresets.parseAnalyserLine(rawFrame, if (analyzerDataType == "hex") "bcd_8" else analyzerDataType)
                                    val numWt = Regex("[0-9]+(?:\\.[0-9]+)?").find(rawFrame)?.value
                                    decodedCheckResult = buildString {
                                        appendLine("Detected Format : $detected")
                                        appendLine("Scale ($scBaudLbl / ${scaleDataType.uppercase(Locale.US)}) : Weight=${numWt ?: "--"}")
                                        if (parsedAnal != null && !parsedAnal.waiting) {
                                            appendLine("Analyzer ($anBaudLbl / ${analyzerDataType.uppercase(Locale.US)}) : FAT=${parsedAnal.fat} SNF=${parsedAnal.snf} CLR=${parsedAnal.clr} W=${parsedAnal.water}")
                                        } else {
                                            appendLine("Analyzer ($anBaudLbl / ${analyzerDataType.uppercase(Locale.US)}) : No FAT/SNF match")
                                        }
                                        append("HEX : ${hexBytes.take(72)}")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Check Data Type & Decode", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                        if (decodedCheckResult.isNotBlank()) {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(decodedCheckResult, color = AmpsMint, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }
                item {
                    DiagSectionCard(
                        icon = "⌨️",
                        title = "Live Raw Serial Terminal",
                        subtitle = "Inspect RX/TX frames from Scale or Milk Analyser",
                        accent = AmpsNavy
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(selected = txKind == "scale", onClick = { txKind = "scale" }, label = { Text("Scale (${if (scaleLive) "ON" else "OFF"})", fontSize = 11.sp) })
                            FilterChip(selected = txKind == "analyser", onClick = { txKind = "analyser" }, label = { Text("Analyser (${if (analLive) "ON" else "OFF"})", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("T" to "T (Tare)", "Z" to "Z (Zero)", "R" to "R (Read)", "S" to "S (Status)").forEach { (cmd, lbl) ->
                                DiagActionPill(lbl, AmpsInfo) {
                                    txCmd = cmd
                                    val ok = actions.sendRawCommand(txKind, cmd + "\r\n")
                                    vm.appendSerialLog("TX-$txKind", if (ok) cmd else "FAILED (not connected)")
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = txCmd,
                                onValueChange = { txCmd = it },
                                label = { Text("Custom TX command") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val ok = actions.sendRawCommand(txKind, txCmd + "\r\n")
                                    vm.appendSerialLog("TX-$txKind", if (ok) txCmd else "FAILED (not connected)")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(9.dp)
                            ) { Text("Send", fontWeight = FontWeight.Bold) }
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (serialLogs.isEmpty()) {
                                    Text("Waiting for RX/TX serial frames...", color = Color(0xFF94A3B8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                                serialLogs.take(20).forEach { ln ->
                                    Text(ln, color = AmpsMint, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // ==================== TAB 4: SYSTEM ====================
            "system" -> {
                item {
                    var socCodeDraft by remember { mutableStateOf(api.getSocietyCode()) }
                    var pingBusy by remember { mutableStateOf(false) }

                    DiagSectionCard(
                        icon = "🌐",
                        title = "ERP Server URL & Society Code",
                        subtitle = "Active: ${ui.serverUrl}",
                        accent = AmpsDairyGreen
                    ) {
                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            label = { Text("HTTPS ERP Server URL") },
                            placeholder = { Text("https://milkpro.smitpark.co.in") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    val ok = vm.updateServerUrl(urlDraft.trim())
                                    if (ok) {
                                        urlDraft = api.getServerUrl()
                                        serverPing = "URL saved. Tap Ping to test."
                                        popupMsg = PopupMessage("Server URL Updated", "Connected to ${api.getServerUrl()}. If you switched to a different server, sign out and sign back in.")
                                    } else {
                                        popupMsg = PopupMessage("Invalid Server URL", ui.authError.ifBlank { "Enter a valid HTTPS domain (e.g. https://milkpro.smitpark.co.in)." }, isError = true)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Save Server URL", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                enabled = !pingBusy,
                                onClick = {
                                    pingBusy = true
                                    serverPing = "Pinging ${api.getServerUrl()}..."
                                    scope.launch {
                                        val r = api.checkHealth()
                                        pingBusy = false
                                        r.onSuccess { (j, ms) ->
                                            val st = j.optString("status", "ok")
                                            serverPing = "✓ Online ($st) • ${ms}ms"
                                        }.onFailure { err ->
                                            serverPing = "✕ Failed: ${err.message ?: "unreachable"}"
                                        }
                                        apiLogs = MobileApiClient.getApiDiagnostics()
                                    }
                                },
                                shape = RoundedCornerShape(9.dp)
                            ) { Text(if (pingBusy) "Pinging..." else "Ping Server", fontSize = 11.5.sp, color = AmpsNavy, fontWeight = FontWeight.Bold) }
                        }
                        Text(
                            serverPing,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                serverPing.startsWith("✓") -> AmpsSuccess
                                serverPing.startsWith("✕") -> AmpsDanger
                                else -> AmpsMuted
                            }
                        )
                        HorizontalDivider(color = AmpsBorderSoft)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = socCodeDraft,
                                onValueChange = { socCodeDraft = it.uppercase(Locale.US) },
                                label = { Text("Society Code (Optional)") },
                                placeholder = { Text("Blank = Primary Society") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    api.saveSocietyCode(socCodeDraft)
                                    socCodeDraft = api.getSocietyCode()
                                    popupMsg = PopupMessage("Society Code Saved", if (socCodeDraft.isBlank()) "Cleared (Primary Society mode)." else "Active Society Code: $socCodeDraft")
                                },
                                shape = RoundedCornerShape(9.dp)
                            ) { Text("Save Code", fontSize = 11.sp, color = AmpsNavy, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                item {
                    var updStatus by remember { mutableStateOf("Installed: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})") }
                    var updChecking by remember { mutableStateOf(false) }
                    var updManifest by remember { mutableStateOf<ServerApkManifest?>(null) }
                    var updDownloading by remember { mutableStateOf(false) }
                    var updProgress by remember { mutableIntStateOf(0) }
                    var updError by remember { mutableStateOf("") }
                    var updApkFile by remember { mutableStateOf<File?>(null) }
                    var showUpdDialog by remember { mutableStateOf(false) }
                    var needPermGuide by remember { mutableStateOf(false) }

                    if (showUpdDialog && updManifest != null) {
                        AppUpdateDialog(
                            manifest = updManifest!!,
                            onDismiss = { showUpdDialog = false }
                        )
                    }

                    DiagSectionCard(
                        icon = "⬆",
                        title = "App Update (Self-Hosted)",
                        subtitle = "Checks /api/mobile/app-update on your ERP server",
                        accent = AmpsInfo
                    ) {
                        val signingInfo = remember(ctx) { AppUpdateManager.getInstalledSigningSummary(ctx) }
                        Text(updStatus, fontSize = 11.5.sp, color = if (updManifest != null) AmpsTealDark else AmpsMuted, fontWeight = if (updManifest != null) FontWeight.SemiBold else FontWeight.Normal)
                        Text(signingInfo, fontSize = 10.5.sp, color = if (BuildConfig.DEBUG) AmpsWarn else AmpsSuccess, fontWeight = FontWeight.SemiBold)

                        if (updManifest != null) {
                            val m = updManifest!!
                            if (m.releaseNotes.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    m.releaseNotes.take(4).forEach { note ->
                                        Text("• $note", fontSize = 11.sp, color = AmpsMuted)
                                    }
                                }
                            }
                        }

                        if (updDownloading || updProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { (updProgress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = AmpsTeal,
                                trackColor = AmpsBorderSoft
                            )
                            Text("Downloading & verifying APK... $updProgress%", fontSize = 11.sp, color = AmpsTealDark, fontWeight = FontWeight.SemiBold)
                        }

                        if (needPermGuide) {
                            OutlinedButton(
                                onClick = { runCatching { ctx.startActivity(AppUpdateManager.buildUnknownSourcesIntent(ctx)) } },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Allow 'Install Unknown Apps' in Settings", fontSize = 11.5.sp) }
                        }

                        if (updError.isNotBlank()) {
                            Text(updError, fontSize = 11.sp, color = AmpsDanger)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                enabled = !updChecking && !updDownloading,
                                onClick = {
                                    scope.launch {
                                        updChecking = true
                                        updError = ""
                                        needPermGuide = false
                                        updStatus = "Checking server..."
                                        api.checkAppUpdate().onSuccess { j ->
                                            updChecking = false
                                            val parsed = AppUpdateManager.parseManifest(j)
                                            if (parsed == null) {
                                                updManifest = null
                                                updStatus = "Invalid update manifest from server."
                                            } else if (AppUpdateManager.isUpdateAvailable(parsed, BuildConfig.VERSION_CODE)) {
                                                updManifest = parsed
                                                updApkFile = AppUpdateManager.getCachedApkIfValid(ctx, parsed)
                                                val sz = AppUpdateManager.formatSizeMb(parsed.fileSize)
                                                updStatus = "Update available: v${parsed.versionName} (code ${parsed.versionCode})${if (sz.isNotBlank()) " · $sz" else ""}"
                                            } else {
                                                updManifest = null
                                                updStatus = "Up to date: v${BuildConfig.VERSION_NAME} (server v${parsed.versionName} / code ${parsed.versionCode})"
                                            }
                                        }.onFailure {
                                            updChecking = false
                                            updError = "Check failed: ${it.message}"
                                            updStatus = "Installed: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})"
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (updChecking) "Checking..." else "Check Update", fontSize = 11.5.sp) }

                            if (updManifest != null) {
                                Button(
                                    enabled = !updDownloading,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                    onClick = {
                                        val m = updManifest ?: return@Button
                                        val existing = updApkFile
                                        if (existing != null && existing.exists()) {
                                            if (!AppUpdateManager.canRequestPackageInstalls(ctx)) {
                                                needPermGuide = true
                                                updStatus = "Enable 'Install unknown apps' for AMPS-SM, then tap Install Now."
                                                runCatching { ctx.startActivity(AppUpdateManager.buildUnknownSourcesIntent(ctx)) }
                                            } else {
                                                needPermGuide = false
                                                runCatching { ctx.startActivity(AppUpdateManager.buildInstallIntent(ctx, existing)) }
                                                    .onFailure { updError = "Installer failed: ${it.message}" }
                                            }
                                            return@Button
                                        }
                                        updDownloading = true
                                        updProgress = 0
                                        updError = ""
                                        needPermGuide = false
                                        scope.launch {
                                            AppUpdateManager.downloadAndVerifyApk(
                                                context = ctx,
                                                manifest = m,
                                                onProgress = { pct -> updProgress = pct }
                                            ).onSuccess { apk ->
                                                updDownloading = false
                                                updApkFile = apk
                                                updProgress = 100
                                                if (!AppUpdateManager.canRequestPackageInstalls(ctx)) {
                                                    needPermGuide = true
                                                    updStatus = "Downloaded & verified! Allow 'Install unknown apps', then tap Install Now."
                                                    runCatching { ctx.startActivity(AppUpdateManager.buildUnknownSourcesIntent(ctx)) }
                                                } else {
                                                    updStatus = "Opening Android installer..."
                                                    runCatching { ctx.startActivity(AppUpdateManager.buildInstallIntent(ctx, apk)) }
                                                        .onFailure { updError = "Installer failed: ${it.message}" }
                                                }
                                            }.onFailure { err ->
                                                updDownloading = false
                                                updError = err.message ?: "Download failed."
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        when {
                                            updDownloading -> "$updProgress%"
                                            updApkFile != null && updApkFile!!.exists() -> "Install Now"
                                            updError.isNotBlank() -> "Retry Download"
                                            else -> "Download & Install"
                                        },
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }

                        if (updManifest != null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showUpdDialog = true }) {
                                    Text("View Full Update Details", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                item {
                    DiagSectionCard(
                        icon = "🛡️",
                        title = "Role, Permissions & Mode",
                        subtitle = if (ui.auth.isDemo) "Isolated 7-Day Demo Sandbox" else "Live Society Account",
                        accent = if (ui.auth.isDemo) AmpsWarn else AmpsTeal
                    ) {
                        DiagKeyValueRow("Operator", "${ui.auth.fullName.ifBlank { ui.auth.username }} (${if (ui.auth.isDemo) "DEMO" else ui.auth.role.uppercase(Locale.US)})", AmpsInk)
                        DiagKeyValueRow(
                            "Action Rights",
                            "Add:${if (ui.auth.canAddRecord) "✓" else "✕"}  •  Edit:${if (ui.auth.canEditRecord) "✓" else "✕"}  •  Del:${if (ui.auth.canDeleteRecord) "✓" else "✕"}",
                            AmpsTeal
                        )
                        val modsTxt = if (ui.auth.isAdmin) "ALL MODULES (Admin)" else if (!ui.auth.hasExplicitModules) "Pending refresh" else ui.auth.allowedModules.joinToString(", ").ifBlank { "None" }
                        Text("Modules: $modsTxt", fontSize = 11.sp, color = AmpsMuted)
                        Text("Runtime Perms: $permState", fontSize = 10.5.sp, color = AmpsMuted, fontFamily = FontFamily.Monospace)
                        OutlinedButton(onClick = { vm.refreshPermissionsOnly(true) }, shape = RoundedCornerShape(9.dp)) {
                            Text("↻ Refresh Role & Rights", fontSize = 11.5.sp, color = AmpsNavy, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "📶",
                        title = "Network Timeout & API Diagnostics",
                        subtitle = "Auto-retry on slow rural networks",
                        accent = AmpsInfo
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(15_000 to "Fast 15s", 25_000 to "Normal 25s", 45_000 to "Rural 45s").forEach { (ms, lbl) ->
                                FilterChip(selected = timeoutMs == ms, onClick = { api.setReadTimeoutMs(ms); timeoutMs = ms }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Recent API Calls (${apiLogs.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            TextButton(onClick = { MobileApiClient.clearApiDiagnostics(); apiLogs = emptyList() }) { Text("Clear", fontSize = 11.sp) }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (apiLogs.isEmpty()) Text("No API calls logged yet.", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                                apiLogs.take(12).forEach { ln ->
                                    Text(ln, color = AmpsMint, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                item {
                    DiagSectionCard(
                        icon = "⚙️",
                        title = "App Behavior & Security",
                        subtitle = "Shift cutoff • Voice • Idle Lock • Quick PIN",
                        accent = AmpsPurple
                    ) {
                        Text(
                            "Rate: ${ui.auth.rateMode.uppercase(Locale.US)} • TS: ${"%.2f".format(Locale.US, ui.auth.tsFactor)} • KGS: ${if (ui.showKgs) "Shown" else "Hidden"} (×${"%.3f".format(Locale.US, ui.auth.kgsFactor)})",
                            fontSize = 11.sp, color = AmpsNavy, fontWeight = FontWeight.SemiBold
                        )
                        HorizontalDivider(color = AmpsBorderSoft)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("Voice Readout Language", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                                Text("Code + Name + Litres + Rate + Total", fontSize = 10.sp, color = AmpsMuted)
                            }
                            OutlinedButton(onClick = vm::testVoice) { Text("Test Voice", fontSize = 10.5.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("english" to "English", "tamil" to "தமிழ்", "hindi" to "हिन्दी", "both" to "EN+TA", "en_hi" to "EN+HI").forEach { (k, lbl) ->
                                FilterChip(selected = ui.voiceLang == k, onClick = { vm.setVoiceLang(k) }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }
                        HorizontalDivider(color = AmpsBorderSoft)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("Shift Auto-Detect Cutoff", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                                Text("Before cutoff = AM • From cutoff = PM", fontSize = 10.sp, color = AmpsMuted)
                            }
                            OutlinedButton(onClick = { vm.setAutoShiftMode() }) { Text("Sync Now", fontSize = 10.5.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(11 to "11:00", 12 to "12:00", 13 to "13:00", 14 to "14:00").forEach { (hr, lbl) ->
                                FilterChip(selected = ui.shiftCutoffHour == hr, onClick = { vm.setShiftCutoffHour(hr) }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }
                        HorizontalDivider(color = AmpsBorderSoft)
                        Text("Idle Auto-Lock / Logout Timeout (0 = Off)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf(0 to "Off", 2 to "2m", 5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m").forEach { (m, lbl) ->
                                FilterChip(selected = ui.idleTimeoutMinutes == m, onClick = { vm.setIdleTimeoutMinutes(m) }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }
                        Text("When PIN is set, idle timeout locks to Fingerprint/PIN. Without PIN, it signs out cleanly.", fontSize = 10.sp, color = AmpsMuted)
                        HorizontalDivider(color = AmpsBorderSoft)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = pinDraft,
                                onValueChange = { pinDraft = it.filter { c -> c.isDigit() }.take(6) },
                                label = { Text("Set Counter PIN (4-6 digits)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    vm.savePin(pinDraft.ifBlank { null })
                                    popupMsg = PopupMessage("Quick PIN Updated", if (pinDraft.isBlank()) "Quick PIN disabled." else "Counter PIN saved securely (PBKDF2).")
                                    pinDraft = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(9.dp)
                            ) { Text("Save PIN", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun DiagStatusTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accent))
            Text(label, color = Color(0xFFCBD5E1), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiagSectionCard(
    icon: String,
    title: String,
    subtitle: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) { Text(icon, fontSize = 16.sp) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = AmpsMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = AmpsBorderSoft)
            content()
        }
    }
}

@Composable
private fun DiagKeyValueRow(label: String, value: String, valueColor: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.5.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 11.5.sp, color = valueColor, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiagActionPill(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SyncKpi(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = accent)
        }
    }
}


@Composable
private fun HwSelectorRow(
    icon: String,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF9FAFB))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, fontSize = 15.sp, color = iconTint, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 10.5.sp, color = AmpsMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("▾", fontSize = 14.sp, color = AmpsMuted)
    }
}

@Composable
private fun LiveReadingBox(
    label: String,
    value: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Black, color = AmpsInk, maxLines = 1)
    }
}
