package com.smitpark.ampssm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProducerPickerDialog(
    members: List<CachedMemberEntity>,
    onPick: (CachedMemberEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, members) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) members.take(80)
        else members.filter {
            it.memCode.lowercase(Locale.US).contains(q) ||
                it.name.lowercase(Locale.US).contains(q) ||
                it.mobileNo.contains(q)
        }.take(80)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Select Producer (${members.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AmpsNavy) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search code, name, or mobile") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(filtered, key = { it.id }) { m ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt),
                            modifier = Modifier.fillMaxWidth().clickable { onPick(m) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("#${m.memCode}  ${m.name}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                    if (m.mobileNo.isNotBlank()) Text(m.mobileNo, fontSize = 11.sp, color = AmpsMuted)
                                }
                                Text(m.animalType, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun NativeProcurementScreen(
    vm: NativeProcurementViewModel,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit,
    onExportBackup: () -> Unit
) {
    val ui by vm.ui.collectAsState()
    val members by vm.members.collectAsState()
    val pendingCnt by vm.pendingCount.collectAsState()
    val queue by vm.shiftQueue.collectAsState()

    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    val codeFocus = remember { FocusRequester() }
    val qtyFocus = remember { FocusRequester() }
    val kgsFocus = remember { FocusRequester() }
    val fatFocus = remember { FocusRequester() }
    val snfFocus = remember { FocusRequester() }

    var showPicker by remember { mutableStateOf(false) }
    var serverEntries by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var filterDate by remember { mutableStateOf(ui.procDate) }
    var filterShift by remember { mutableStateOf(ui.shift) } // AM | PM | "" (All)
    var searchTxt by remember { mutableStateOf("") }
    var shiftBills by remember { mutableStateOf(0) }
    var shiftLtr by remember { mutableStateOf(0.0) }
    var shiftAvgFat by remember { mutableStateOf(0.0) }
    var shiftAvgSnf by remember { mutableStateOf(0.0) }
    var shiftAvgRate by remember { mutableStateOf(0.0) }
    var shiftCans by remember { mutableStateOf(0) }
    var shiftAmt by remember { mutableStateOf(0.0) }
    var serverMsg by remember { mutableStateOf("") }
    var serverErr by remember { mutableStateOf(false) }
    var editEntry by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDeleteEntry by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDeleteLocalId by remember { mutableStateOf<Long?>(null) }
    var dupConfirmMsg by remember { mutableStateOf<String?>(null) }
    var inactiveConfirmMsg by remember { mutableStateOf<String?>(null) }
    var pendingAllowDup by remember { mutableStateOf(false) }

    fun loadServerShift() {
        scope.launch {
            api.fetchProcurementList(filterDate, filterShift, searchTxt).onSuccess { root ->
                val st = root.optJSONObject("stats") ?: JSONObject()
                shiftBills = st.optInt("bills", 0)
                shiftLtr = st.optDouble("ltr", 0.0)
                shiftAvgFat = st.optDouble("avg_fat", 0.0)
                shiftAvgSnf = st.optDouble("avg_snf", 0.0)
                shiftAvgRate = st.optDouble("avg_rate", 0.0)
                shiftCans = root.optInt("total_cans", 0)
                shiftAmt = st.optDouble("amt", 0.0)
                val nextCanSrv = root.optString("next_can", "")
                if (nextCanSrv.isNotBlank() && searchTxt.isBlank() && filterDate == ui.procDate) {
                    vm.setCanNoFromServer(nextCanSrv)
                }
                val arr = root.optJSONArray("entries") ?: JSONArray()
                serverEntries = List(arr.length()) { arr.getJSONObject(it) }
                if (serverErr) { serverErr = false; serverMsg = "" }
            }.onFailure {
                serverErr = true
                serverMsg = it.message ?: "Failed to load shift register"
            }
        }
    }

    LaunchedEffect(ui.isLoggedIn, filterDate, filterShift, pendingCnt, ui.syncTick) {
        if (ui.isLoggedIn && !ui.isLocked) loadServerShift()
    }

    fun attemptSave(allowDup: Boolean = false, skipInactiveCheck: Boolean = false) {
        vm.commitFatShorthand()
        vm.commitSnfShorthand()
        val stNow = vm.ui.value
        val code = stNow.memCodeInput.trim()
        val qty = stNow.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
        val fat = vm.normalizeFatSnf(stNow.fatInput)
        val snf = vm.normalizeFatSnf(stNow.snfInput)
        if (code.isBlank() || qty <= 0.0 || fat <= 0.0 || snf <= 0.0 || fat > 12.0 || snf > 12.0) {
            serverMsg = ""
            vm.saveEntryNative(onPrintReceipt, allowDuplicate = allowDup) { codeFocus.requestFocus() }
            return
        }
        val m = stNow.matchedMember
        if (!skipInactiveCheck && m != null && m.status.isNotBlank() && !m.status.equals("Active", ignoreCase = true)) {
            pendingAllowDup = allowDup
            inactiveConfirmMsg = "Producer #${m.memCode} (${m.name}) is marked '${m.status}'. Do you still want to record milk?"
            return
        }
        if (!allowDup) {
            val localDup = vm.findLocalDuplicate(stNow.procDate, stNow.shift, code)
            val norm = code.trimStart('0').ifEmpty { "0" }
            val srvDup = serverEntries.firstOrNull {
                it.optString("proc_date") == stNow.procDate &&
                    it.optString("shift").equals(stNow.shift, ignoreCase = true) &&
                    (it.optString("mem_code").equals(code, ignoreCase = true) ||
                        it.optString("mem_code").trimStart('0').ifEmpty { "0" } == norm)
            }
            if (localDup != null) {
                dupConfirmMsg = "Duplicate in local queue: #${localDup.memCode} already has ${"%.3f".format(Locale.US, localDup.qtyLtr)} L (${localDup.procTime}) in ${stNow.shift} shift."
                return
            }
            if (srvDup != null) {
                dupConfirmMsg = "Duplicate on server: Bill ${srvDup.optString("bill_no")} already has ${"%.3f".format(Locale.US, srvDup.optDouble("qty_ltr"))} L (${srvDup.optString("proc_time")}) for #${srvDup.optString("mem_code")} in ${stNow.shift} shift."
                return
            }
        }
        serverMsg = ""
        vm.saveEntryNative(onPrintReceipt, allowDuplicate = allowDup) { codeFocus.requestFocus() }
    }

    if (showPicker) {
        ProducerPickerDialog(
            members = members,
            onPick = { m ->
                vm.onMemberCodeChanged(m.memCode)
                showPicker = false
                qtyFocus.requestFocus()
            },
            onDismiss = { showPicker = false }
        )
    }

    inactiveConfirmMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { inactiveConfirmMsg = null },
            containerColor = Color.White,
            title = { Text("Inactive Producer Warning", fontWeight = FontWeight.Bold, color = AmpsWarn) },
            text = { Text(msg, color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsWarn), onClick = {
                    inactiveConfirmMsg = null
                    attemptSave(allowDup = pendingAllowDup, skipInactiveCheck = true)
                }) { Text("Proceed Anyway") }
            },
            dismissButton = { TextButton(onClick = { inactiveConfirmMsg = null }) { Text("Cancel") } }
        )
    }

    dupConfirmMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { dupConfirmMsg = null },
            containerColor = Color.White,
            title = { Text("Duplicate Shift Entry", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("$msg\n\nSave an extra bill for the same shift?", color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = {
                    dupConfirmMsg = null
                    attemptSave(allowDup = true, skipInactiveCheck = true)
                }) { Text("Allow Duplicate") }
            },
            dismissButton = { TextButton(onClick = { dupConfirmMsg = null }) { Text("Cancel") } }
        )
    }

    confirmDeleteEntry?.let { row ->
        val billNo = row.optString("bill_no")
        val id = row.optLong("id", 0L)
        AlertDialog(
            onDismissRequest = { confirmDeleteEntry = null },
            containerColor = Color.White,
            title = { Text("Delete Milk Entry?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete bill $billNo (#${row.optString("mem_code")} ${row.optString("member_name")}) for ₹${"%.2f".format(Locale.US, row.optDouble("gross_amount"))}?", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    onClick = {
                        confirmDeleteEntry = null
                        scope.launch {
                            api.deleteProcurement(id).onSuccess { j ->
                                val m = j.optString("message", "Deleted bill $billNo")
                                serverErr = false; serverMsg = m
                                vm.removeSyncedQueueByServer(id, billNo)
                                vm.notifyBanner(m, isError = false, title = "Milk Entry Deleted", pushSystem = true)
                                loadServerShift()
                            }.onFailure {
                                serverErr = true
                                serverMsg = it.message ?: "Delete failed"
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteEntry = null }) { Text("Cancel") } }
        )
    }

    confirmDeleteLocalId?.let { lid ->
        AlertDialog(
            onDismissRequest = { confirmDeleteLocalId = null },
            containerColor = Color.White,
            title = { Text("Remove Local Entry?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete this unsynced entry from the local phone queue?", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    onClick = { confirmDeleteLocalId = null; vm.deleteQueueEntry(lid) }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteLocalId = null }) { Text("Cancel") } }
        )
    }

    editEntry?.let { row ->
        var eCan by remember(row) { mutableStateOf(row.optString("can_no", "1")) }
        var eShift by remember(row) { mutableStateOf(row.optString("shift", "AM")) }
        var eQty by remember(row) { mutableStateOf("%.3f".format(Locale.US, row.optDouble("qty_ltr", 0.0))) }
        var eFat by remember(row) { mutableStateOf("%.1f".format(Locale.US, row.optDouble("fat", 0.0))) }
        var eSnf by remember(row) { mutableStateOf("%.1f".format(Locale.US, row.optDouble("snf", 0.0))) }
        var eClr by remember(row) { mutableStateOf("%.1f".format(Locale.US, row.optDouble("lr_val", 0.0))) }
        var eWtr by remember(row) { mutableStateOf("%.1f".format(Locale.US, row.optDouble("water_pct", 0.0))) }
        var eSms by remember(row) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editEntry = null },
            containerColor = Color.White,
            title = { Text("Edit Bill ${row.optString("bill_no")} (#${row.optString("mem_code")})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AmpsNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = eShift == "AM", onClick = { eShift = "AM" }, label = { Text("AM") })
                        FilterChip(selected = eShift == "PM", onClick = { eShift = "PM" }, label = { Text("PM") })
                        OutlinedTextField(value = eCan, onValueChange = { eCan = it }, label = { Text("Can") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = eQty, onValueChange = { eQty = it }, label = { Text("Litres (L)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = eFat, onValueChange = { eFat = it }, label = { Text("FAT (45→4.5)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = eSnf, onValueChange = { eSnf = it }, label = { Text("SNF (85→8.5)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = eClr, onValueChange = { eClr = it }, label = { Text("CLR") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = eWtr, onValueChange = { eWtr = it }, label = { Text("Water %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = eSms, onCheckedChange = { eSms = it })
                        Text("Resend SMS/WA after update", fontSize = 12.sp, color = AmpsInk)
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                    onClick = {
                        val id = row.optLong("id", 0L)
                        scope.launch {
                            api.updateProcurement(
                                id = id,
                                shift = eShift,
                                canNo = eCan,
                                qtyLtr = eQty.toDoubleOrNull() ?: 0.0,
                                fat = vm.normalizeFatSnf(eFat),
                                snf = vm.normalizeFatSnf(eSnf),
                                lrVal = eClr.toDoubleOrNull() ?: 0.0,
                                waterPct = eWtr.toDoubleOrNull() ?: 0.0,
                                sendSms = eSms
                            ).onSuccess { j ->
                                val m = j.optString("message", "Updated!")
                                serverErr = false; serverMsg = m
                                editEntry = null
                                vm.notifyBanner(m, isError = false, title = "Milk Entry Updated", pushSystem = true)
                                loadServerShift()
                            }.onFailure {
                                serverErr = true
                                serverMsg = it.message ?: "Update failed"
                            }
                        }
                    }
                ) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editEntry = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Shift KPI Cards (Bills, Litres, Avg FAT, Avg SNF, Avg Rate, Amount)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "SHIFT KPI • ${filterDate.uppercase(Locale.US)} (${filterShift.ifEmpty { "ALL" }}) • T.Can: $shiftCans",
                        color = AmpsNavy,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (pendingCnt > 0) {
                            Card(colors = CardDefaults.cardColors(containerColor = AmpsWarn), shape = RoundedCornerShape(999.dp)) {
                                Text("Queue $pendingCnt", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                        }
                        if (vm.hasProcUnsavedInputs() || pendingCnt > 0) {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE0F2FE)), shape = RoundedCornerShape(999.dp)) {
                                Text("🛡️ Guard", color = AmpsNavy, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    ProcKpiCard("BILLS", "$shiftBills", AmpsNavy, Modifier.weight(1f))
                    ProcKpiCard("LITRES", "${"%.2f".format(Locale.US, shiftLtr)} L", AmpsTeal, Modifier.weight(1f))
                    ProcKpiCard("AMOUNT", "₹${"%.2f".format(Locale.US, shiftAmt)}", AmpsSuccess, Modifier.weight(1.25f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    ProcKpiCard("AVG FAT", "%.2f%%".format(Locale.US, shiftAvgFat), Color(0xFF0369A1), Modifier.weight(1f))
                    ProcKpiCard("AVG SNF", "%.2f%%".format(Locale.US, shiftAvgSnf), Color(0xFF7C3AED), Modifier.weight(1f))
                    ProcKpiCard("AVG RATE", "₹${"%.2f".format(Locale.US, shiftAvgRate)}/L", AmpsWarn, Modifier.weight(1.25f))
                }
            }
        }

        val bannerTxt = serverMsg.ifBlank { ui.statusBanner }
        val bannerIsErr = if (serverMsg.isNotBlank()) serverErr else ui.isErrorBanner
        if (bannerTxt.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (bannerIsErr) Color(0xFFFEE2E2) else Color(0xFFDCFCE7)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        bannerTxt,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        color = if (bannerIsErr) Color(0xFF991B1B) else Color(0xFF166534),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Entry Card (gated by RBAC canAddRecord)
        item {
            if (!ui.auth.canAddRecord) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        "Read-only mode: Your role (${ui.auth.role.ifBlank { "user" }}) does not have Add permission for Milk Purchase.",
                        color = Color(0xFF92400E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = ui.shift == "AM", onClick = { vm.setShiftAndDate(ui.procDate, "AM"); filterShift = "AM" }, label = { Text("AM Shift", fontWeight = FontWeight.Bold) })
                        FilterChip(selected = ui.shift == "PM", onClick = { vm.setShiftAndDate(ui.procDate, "PM"); filterShift = "PM" }, label = { Text("PM Shift", fontWeight = FontWeight.Bold) })
                        Spacer(Modifier.weight(1f))
                        Text("Can #${ui.canNo}", fontWeight = FontWeight.ExtraBold, color = AmpsNavy, fontSize = 13.5.sp)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = ui.memCodeInput,
                            onValueChange = vm::onMemberCodeChanged,
                            label = { Text("Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { qtyFocus.requestFocus() }),
                            modifier = Modifier.weight(0.32f).focusRequester(codeFocus)
                        )
                        OutlinedTextField(
                            value = ui.matchedMember?.name ?: if (members.isEmpty()) "Syncing..." else "Select →",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Producer (${members.size})") },
                            singleLine = true,
                            modifier = Modifier.weight(0.46f)
                        )
                        OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(0.22f).height(52.dp)) {
                            Text("Pick", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        }
                    }

                    if (ui.showKgs) {
                        val kFacLbl = "%.3f".format(Locale.US, ui.auth.kgsFactor.takeIf { it > 0 } ?: 1.030)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ui.qtyLtrInput,
                                onValueChange = vm::onQtyChanged,
                                label = { Text("Litres (L)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { kgsFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(qtyFocus)
                            )
                            OutlinedTextField(
                                value = ui.kgsInput,
                                onValueChange = vm::onKgsChanged,
                                label = { Text("KGS (×$kFacLbl)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { fatFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(kgsFocus)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ui.fatInput,
                                onValueChange = vm::onFatChanged,
                                label = { Text("FAT %") },
                                placeholder = { Text("45→4.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { vm.commitFatShorthand(); snfFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(fatFocus).onFocusChanged { if (!it.isFocused) vm.commitFatShorthand() }
                            )
                            OutlinedTextField(
                                value = ui.snfInput,
                                onValueChange = vm::onSnfChanged,
                                label = { Text("SNF %") },
                                placeholder = { Text("85→8.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { attemptSave() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(snfFocus).onFocusChanged { if (!it.isFocused) vm.commitSnfShorthand() }
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ui.qtyLtrInput,
                                onValueChange = vm::onQtyChanged,
                                label = { Text("Litres (L)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { fatFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(qtyFocus)
                            )
                            OutlinedTextField(
                                value = ui.fatInput,
                                onValueChange = vm::onFatChanged,
                                label = { Text("FAT %") },
                                placeholder = { Text("45→4.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { vm.commitFatShorthand(); snfFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(fatFocus).onFocusChanged { if (!it.isFocused) vm.commitFatShorthand() }
                            )
                            OutlinedTextField(
                                value = ui.snfInput,
                                onValueChange = vm::onSnfChanged,
                                label = { Text("SNF %") },
                                placeholder = { Text("85→8.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { attemptSave() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(snfFocus).onFocusChanged { if (!it.isFocused) vm.commitSnfShorthand() }
                            )
                        }
                    }

                    // CLR & Water % row (auto-filled by EKOMILK analyser or manual edit)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = ui.lrInput,
                            onValueChange = vm::onLrChanged,
                            label = { Text("CLR / LR") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                            singleLine = true,
                            modifier = Modifier.weight(0.5f)
                        )
                        OutlinedTextField(
                            value = ui.waterInput,
                            onValueChange = vm::onWaterChanged,
                            label = { Text("Water %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                            singleLine = true,
                            modifier = Modifier.weight(0.5f)
                        )
                        Column(modifier = Modifier.weight(0.75f), horizontalAlignment = Alignment.End) {
                            Text("Rate: ₹${"%.2f".format(Locale.US, ui.computedRate)}/L", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                            if (ui.rateSourceLabel.isNotBlank()) Text(ui.rateSourceLabel, color = AmpsMuted, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("₹${"%.2f".format(Locale.US, ui.computedAmount)}", fontWeight = FontWeight.Black, fontSize = 18.sp, color = AmpsNavy)
                        }
                    }

                    if (ui.memberRuleNote.isNotBlank()) {
                        val isInact = ui.memberRuleNote.startsWith("INACTIVE")
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isInact) Color(0xFFFEE2E2) else Color(0xFFE0F2FE)
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                ui.memberRuleNote,
                                color = if (isInact) Color(0xFF991B1B) else AmpsNavy,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = ui.showKgs, onCheckedChange = vm::toggleShowKgs); Text("KG", fontSize = 11.5.sp, color = AmpsInk) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = ui.printBill, onCheckedChange = vm::togglePrint); Text("Print", fontSize = 11.5.sp, color = AmpsInk) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = ui.sendSms, onCheckedChange = vm::toggleSms); Text("SMS", fontSize = 11.5.sp, color = AmpsInk) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = ui.ttsEnabled, onCheckedChange = vm::toggleTts); Text("Voice", fontSize = 11.5.sp, color = AmpsInk) }
                    }
                    if (ui.ttsEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Voice Lang:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
                            listOf("english" to "EN", "tamil" to "தமிழ்", "both" to "EN+TA").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = ui.voiceLang == k,
                                    onClick = { vm.setVoiceLang(k) },
                                    label = { Text(lbl, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { attemptSave() },
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Save Milk Entry (Auto-Sync)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
            }
        }

        // Local Queue (if any unsynced)
        if (queue.isNotEmpty()) {
            item {
                Text("Local Queue (${queue.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.sp)
            }
            items(queue, key = { it.clientUuid }) { row ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("#${row.memCode} ${row.memberName}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                            Text(
                                "${"%.3f".format(Locale.US, row.qtyLtr)} L • F:${row.fat} S:${row.snf} CLR:${row.lrVal} W:${row.waterPct}% • ₹${"%.2f".format(Locale.US, row.grossAmount)}",
                                fontSize = 11.sp,
                                color = AmpsMuted
                            )
                        }
                        Text(
                            row.serverBillNo.ifBlank { row.syncStatus },
                            color = when (row.syncStatus) {
                                "SYNCED" -> AmpsSuccess
                                "FAILED" -> AmpsDanger
                                else -> AmpsWarn
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        if (row.syncStatus != "SYNCED" && (ui.auth.canAddRecord || ui.auth.canDeleteRecord)) {
                            TextButton(onClick = { confirmDeleteLocalId = row.localId }) { Text("Del", color = AmpsDanger, fontSize = 11.sp) }
                        }
                    }
                }
            }
        }

        // View Existing Data Filter Bar
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Existing Entries (${serverEntries.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(selected = filterDate == SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()), onClick = { filterDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }, label = { Text("Today", fontSize = 10.5.sp) })
                            FilterChip(selected = filterDate == "all", onClick = { filterDate = "all" }, label = { Text("All Days", fontSize = 10.5.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchTxt,
                            onValueChange = { searchTxt = it },
                            label = { Text("Search code, name, bill") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { loadServerShift() }),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { loadServerShift() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) {
                            Text("Go", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("" to "All Shifts", "AM" to "AM", "PM" to "PM").forEach { (k, lbl) ->
                            FilterChip(selected = filterShift == k, onClick = { filterShift = k }, label = { Text(lbl, fontSize = 11.sp) })
                        }
                    }
                }
            }
        }

        items(serverEntries) { r ->
            val id = r.optLong("id", 0L)
            val billNo = r.optString("bill_no", "")
            val mc = r.optString("mem_code", "")
            val mName = r.optString("member_name", "")
            val qty = r.optDouble("qty_ltr", 0.0)
            val fat = r.optDouble("fat", 0.0)
            val snf = r.optDouble("snf", 0.0)
            val clr = r.optDouble("lr_val", 0.0)
            val wtr = r.optDouble("water_pct", 0.0)
            val rate = r.optDouble("rate_per_ltr", 0.0)
            val amt = r.optDouble("gross_amount", 0.0)
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#$mc  $mName", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                        Text("₹${"%.2f".format(Locale.US, amt)}", fontWeight = FontWeight.Black, color = AmpsTeal, fontSize = 14.sp)
                    }
                    Text(
                        "$billNo • ${r.optString("proc_date")} ${r.optString("shift")} • ${"%.3f".format(Locale.US, qty)} L • ₹${"%.2f".format(Locale.US, rate)}/L",
                        fontSize = 11.5.sp,
                        color = AmpsMuted
                    )
                    Text(
                        "FAT: $fat  |  SNF: $snf  |  CLR: $clr  |  Water: $wtr%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmpsNavy
                    )
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ui.auth.canEditRecord) TextButton(onClick = { editEntry = r }) { Text("Edit", fontSize = 11.5.sp, color = AmpsNavy) }
                        TextButton(onClick = {
                            val slip = "${ui.auth.societyName.uppercase(Locale.US)}\n--------------------------------\nBILL: $billNo  SHIFT: ${r.optString("shift")}\nDATE: ${r.optString("proc_date")} ${r.optString("proc_time")}\nCODE: #$mc $mName\n--------------------------------\nQTY : ${"%.3f".format(Locale.US, qty)} L   FAT: $fat\nRATE: ${"%.2f".format(Locale.US, rate)}     SNF: $snf\nCLR : $clr       WTR: $wtr%\n--------------------------------\nNET TOTAL : Rs.${"%.2f".format(Locale.US, amt)}"
                            onPrintReceipt(ui.auth.printerWidth, "Bill $billNo", slip)
                        }) { Text("Print", fontSize = 11.5.sp, color = AmpsTeal) }
                        TextButton(onClick = {
                            scope.launch {
                                api.sendProcurementSms(id).onSuccess {
                                    val m = it.optString("message", "SMS/WA queued")
                                    serverErr = false; serverMsg = m
                                    vm.notifyBanner(m, isError = false, title = "SMS/WA Sent", pushSystem = true)
                                }.onFailure { serverErr = true; serverMsg = it.message ?: "SMS failed" }
                            }
                        }) { Text("SMS/WA", fontSize = 11.5.sp, color = Color(0xFF2563EB)) }
                        if (ui.auth.canDeleteRecord) TextButton(onClick = { confirmDeleteEntry = r }) { Text("Delete", fontSize = 11.5.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun ProcKpiCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1)
        }
    }
}
