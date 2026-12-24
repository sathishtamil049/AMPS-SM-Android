package com.smitpark.ampssm.ui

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale

data class BtDeviceRow(val name: String, val address: String)
data class UsbDeviceRow(val deviceId: Int, val label: String)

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
    actions: HardwareDiagActions
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()
    val serialLogs by vm.serialLogs.collectAsState()

    var btState by remember { mutableStateOf(actions.getBluetoothStateText()) }
    var permState by remember { mutableStateOf(actions.getPermissionsSummary()) }
    var pairedBt by remember { mutableStateOf(actions.listPairedBt()) }
    var usbList by remember { mutableStateOf(actions.listUsbDevices()) }
    var printerName by remember { mutableStateOf(actions.getSavedPrinterName()) }
    var printMode by remember { mutableStateOf(actions.getPrintMode()) }
    var printQ by remember { mutableStateOf<List<String>>(emptyList()) }
    var txKind by remember { mutableStateOf("scale") }
    var txCmd by remember { mutableStateOf("T") }
    var serverPing by remember { mutableStateOf("Tap Ping to test") }
    var defScaleLbl by remember { mutableStateOf(actions.getDefaultScaleLabel()) }
    var defAnalLbl by remember { mutableStateOf(actions.getDefaultAnalyserLabel()) }
    var autoConn by remember { mutableStateOf(actions.getAutoConnectHw()) }
    var urlDraft by remember(ui.serverUrl) { mutableStateOf(ui.serverUrl) }
    var pinDraft by remember { mutableStateOf("") }

    fun refreshAll() {
        btState = actions.getBluetoothStateText()
        permState = actions.getPermissionsSummary()
        pairedBt = actions.listPairedBt()
        usbList = actions.listUsbDevices()
        printerName = actions.getSavedPrinterName()
        printMode = actions.getPrintMode()
        defScaleLbl = actions.getDefaultScaleLabel()
        defAnalLbl = actions.getDefaultAnalyserLabel()
        autoConn = actions.getAutoConnectHw()
        try {
            val arr = JSONArray(actions.getPendingPrintJobsJson())
            printQ = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                "#${o.optLong("id")} ${o.optString("title")} [${o.optString("status")}] ${o.optString("last_error")}"
            }
        } catch (_: Exception) { printQ = emptyList() }
    }
    LaunchedEffect(Unit) { refreshAll() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("BT & Hardware Diagnostics", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                        OutlinedButton(onClick = { refreshAll() }) { Text("Scan", fontSize = 11.5.sp) }
                    }
                    Text("Bluetooth: $btState", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk)
                    Text("Permissions: $permState", fontSize = 11.5.sp, color = AmpsMuted)
                    Text("Scale: ${ui.scaleStatus}", fontSize = 12.sp, color = AmpsNavy)
                    Text("Analyser: ${ui.analyserStatus}", fontSize = 12.sp, color = AmpsTeal)
                    Text("Printer: ${printerName.ifBlank { "Not Selected" }} (Mode: ${printMode.uppercase(Locale.US)})", fontSize = 12.sp, color = AmpsInk)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { actions.disconnectKind("scale"); refreshAll() }, modifier = Modifier.weight(1f)) { Text("Drop Scale", fontSize = 10.5.sp) }
                        OutlinedButton(onClick = { actions.disconnectKind("analyser"); refreshAll() }, modifier = Modifier.weight(1f)) { Text("Drop Anal.", fontSize = 10.5.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { actions.testPrint("2inch") }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), modifier = Modifier.weight(1f)) { Text("Test 2\"", fontSize = 11.5.sp) }
                        Button(onClick = { actions.testPrint("4inch") }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy), modifier = Modifier.weight(1f)) { Text("Test 4\"", fontSize = 11.5.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("auto" to "Auto Crisp", "raster" to "Image", "text" to "Plain Text").forEach { (k, lbl) ->
                            FilterChip(selected = printMode == k, onClick = { actions.setPrintMode(k); printMode = k }, label = { Text(lbl, fontSize = 10.5.sp) })
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Default Devices & Auto-Connect", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    Text("Default Scale: ${defScaleLbl.ifBlank { "Not set" }}", fontSize = 11.5.sp, color = AmpsInk)
                    Text("Default Analyser: ${defAnalLbl.ifBlank { "Not set" }}", fontSize = 11.5.sp, color = AmpsInk)
                    Text("Default Printer: ${printerName.ifBlank { "Not set" }}", fontSize = 11.5.sp, color = AmpsInk)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = autoConn,
                            onClick = { autoConn = !autoConn; actions.setAutoConnectHw(autoConn) },
                            label = { Text(if (autoConn) "✓ Auto-Connect ON" else "Auto-Connect OFF", fontSize = 10.5.sp) }
                        )
                        FilterChip(
                            selected = ui.leaveGuardHwWarn,
                            onClick = { vm.setLeaveGuardHwWarn(!ui.leaveGuardHwWarn) },
                            label = { Text(if (ui.leaveGuardHwWarn) "🛡️ HW Guard ON" else "HW Guard OFF", fontSize = 10.5.sp) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { actions.connectDefaultHardware(); vm.appendSerialLog("HW", "Connecting saved default devices...") },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                            modifier = Modifier.weight(1f)
                        ) { Text("Connect Defaults", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = {
                                actions.setDefaultScale("", ""); actions.setDefaultAnalyser("", "")
                                refreshAll()
                            },
                            modifier = Modifier.weight(0.8f)
                        ) { Text("Clear Defaults", fontSize = 10.5.sp) }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Paired Bluetooth Devices (${pairedBt.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    if (pairedBt.isEmpty()) Text("No paired BT devices found. Pair Pi 3B+ / printer in Android Bluetooth settings.", fontSize = 12.sp, color = AmpsMuted)
                    pairedBt.forEach { d ->
                        Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(8.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${d.name}  (${d.address})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton(onClick = { actions.connectBt("scale", d.address); vm.appendSerialLog("BT", "Connecting Scale → ${d.name}") }) { Text("→Scale", fontSize = 10.5.sp) }
                                    TextButton(onClick = { actions.connectBt("analyser", d.address); vm.appendSerialLog("BT", "Connecting Analyser → ${d.name}") }) { Text("→Anal.", fontSize = 10.5.sp) }
                                    TextButton(onClick = { actions.savePrinter(d.address, d.name); refreshAll() }) { Text("→Printer", fontSize = 10.5.sp, color = AmpsTeal) }
                                    TextButton(onClick = { actions.setDefaultScale("BT:${d.address}", "BT ${d.name}"); refreshAll() }) { Text("★Def Scale", fontSize = 10.5.sp, color = Color(0xFF4F46E5)) }
                                    TextButton(onClick = { actions.setDefaultAnalyser("BT:${d.address}", "BT ${d.name}"); refreshAll() }) { Text("★Def Anal.", fontSize = 10.5.sp, color = Color(0xFF7C3AED)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("USB-OTG Serial Devices (${usbList.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    if (usbList.isEmpty()) Text("No USB-OTG serial adapter connected.", fontSize = 12.sp, color = AmpsMuted)
                    usbList.forEach { u ->
                        Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(8.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(u.label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton(onClick = { actions.connectUsb("scale", u.deviceId, 9600) }) { Text("Scale (9600)", fontSize = 10.5.sp) }
                                    TextButton(onClick = { actions.connectUsb("analyser", u.deviceId, 2400) }) { Text("Anal. (2400)", fontSize = 10.5.sp) }
                                    TextButton(onClick = { actions.setDefaultScale("USBID:${u.deviceId}", u.label); refreshAll() }) { Text("★Def Scale", fontSize = 10.5.sp, color = Color(0xFF4F46E5)) }
                                    TextButton(onClick = { actions.setDefaultAnalyser("USBID:${u.deviceId}", u.label); refreshAll() }) { Text("★Def Anal.", fontSize = 10.5.sp, color = Color(0xFF7C3AED)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Live Raw Serial Terminal (TX / RX)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                        TextButton(onClick = vm::clearSerialLog) { Text("Clear", fontSize = 11.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = txKind == "scale", onClick = { txKind = "scale" }, label = { Text("Scale") })
                        FilterChip(selected = txKind == "analyser", onClick = { txKind = "analyser" }, label = { Text("Analyser") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = txCmd, onValueChange = { txCmd = it }, label = { Text("Cmd (e.g. T, W, R, AT)") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), modifier = Modifier.weight(1f))
                        Button(onClick = {
                            val ok = actions.sendRawCommand(txKind, txCmd + "\r\n")
                            vm.appendSerialLog("TX-$txKind", if (ok) txCmd else "FAILED (not connected)")
                        }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal)) { Text("Send") }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (serialLogs.isEmpty()) Text("Waiting for RX/TX lines...", color = Color(0xFF94A3B8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            serialLogs.take(15).forEach { ln ->
                                Text(ln, color = AmpsMint, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Print Queue (${printQ.size} pending/failed)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    if (printQ.isEmpty()) Text("Print queue is empty.", fontSize = 12.sp, color = AmpsMuted)
                    printQ.forEach { line -> Text(line, fontSize = 11.sp, color = AmpsInk) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { actions.reprintNext(); refreshAll() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal)) { Text("Reprint Next", fontSize = 11.5.sp) }
                        OutlinedButton(onClick = { actions.clearPrintQueue(); refreshAll() }) { Text("Clear Queue", fontSize = 11.5.sp) }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Server Ping & Quick PIN", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = urlDraft, onValueChange = { urlDraft = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { vm.updateServerUrl(urlDraft) }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Save") }
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(serverPing, fontSize = 11.5.sp, color = AmpsTeal, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            serverPing = "Pinging..."
                            scope.launch {
                                api.checkHealth().onSuccess { (j, ms) ->
                                    serverPing = "OK (${ms}ms) • ERP ${j.optString("version")} • DB: ${j.optString("database")}"
                                }.onFailure { serverPing = "FAIL: ${it.message}" }
                            }
                        }) { Text("Ping Server", fontSize = 11.5.sp) }
                    }
                    HorizontalDivider(color = AmpsBorder)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = pinDraft, onValueChange = { pinDraft = it.filter { c -> c.isDigit() }.take(6) }, label = { Text("Set Counter PIN (4-6 digits)") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { vm.savePin(pinDraft.ifBlank { null }); pinDraft = "" }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal)) { Text("Save PIN", fontSize = 11.sp) }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Active Role & Business Rules", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                        OutlinedButton(onClick = { vm.refreshPermissionsOnly(true) }) { Text("Refresh Rights", fontSize = 11.sp) }
                    }
                    Text("User: ${ui.auth.fullName.ifBlank { ui.auth.username }} (${ui.auth.role.ifBlank { "user" }.uppercase(Locale.US)})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk)
                    Text(
                        "Rights: Add=${if (ui.auth.canAddRecord) "YES" else "NO"} • Edit=${if (ui.auth.canEditRecord) "YES" else "NO"} • Delete=${if (ui.auth.canDeleteRecord) "YES" else "NO"}",
                        fontSize = 11.5.sp,
                        color = AmpsTeal,
                        fontWeight = FontWeight.Bold
                    )
                    val modsTxt = if (ui.auth.isAdmin) "ALL MODULES (Admin)" else if (!ui.auth.hasExplicitModules) "Pending refresh" else ui.auth.allowedModules.joinToString(", ").ifBlank { "None" }
                    Text("Modules: $modsTxt", fontSize = 11.sp, color = AmpsMuted)
                    Text(
                        "Rate Mode: ${ui.auth.rateMode.uppercase(Locale.US)} • TS Factor: ${"%.2f".format(Locale.US, ui.auth.tsFactor)} • KGS: ${if (ui.showKgs) "Shown" else "Hidden"} (×${"%.3f".format(Locale.US, ui.auth.kgsFactor)})",
                        fontSize = 11.sp,
                        color = AmpsNavy,
                        fontWeight = FontWeight.SemiBold
                    )
                    HorizontalDivider(color = AmpsBorder)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Voice Readout Language", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        OutlinedButton(onClick = vm::testVoice) { Text("Test Voice", fontSize = 11.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("english" to "English", "tamil" to "தமிழ்", "both" to "Both").forEach { (k, lbl) ->
                            FilterChip(
                                selected = ui.voiceLang == k,
                                onClick = { vm.setVoiceLang(k) },
                                label = { Text(lbl, fontSize = 10.5.sp) }
                            )
                        }
                    }
                    HorizontalDivider(color = AmpsBorder)
                    Text("Idle Auto-Lock / Logout Timeout (0 = Off)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(0 to "Off", 2 to "2m", 5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m").forEach { (m, lbl) ->
                            FilterChip(
                                selected = ui.idleTimeoutMinutes == m,
                                onClick = { vm.setIdleTimeoutMinutes(m) },
                                label = { Text(lbl, fontSize = 10.5.sp) }
                            )
                        }
                    }
                    Text("When PIN is set, idle timeout locks to Fingerprint/PIN. Without PIN, it signs out (Room offline queue stays safe).", fontSize = 10.5.sp, color = AmpsMuted)
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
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
