package com.smitpark.ampssm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import java.text.NumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.BluetoothThermalPrinter
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private fun normCode(c: String): String = c.trim().trimStart('0').ifEmpty { "0" }

private fun findMember(members: List<CachedMemberEntity>, code: String): CachedMemberEntity? {
    val clean = code.trim()
    if (clean.isEmpty()) return null
    val n = normCode(clean)
    return members.firstOrNull {
        it.memCode.equals(clean, ignoreCase = true) || normCode(it.memCode) == n
    }
}

private fun isMemberEligibleForFreeFeed(product: JSONObject, memCode: String): Boolean {
    val isFreeProd = product.optInt("is_free", 0) == 1
    if (!isFreeProd) return true
    val eligOnly = product.optInt("eligible_only", 0) == 1
    val eligRaw = product.optString("eligible_mem_codes", "").trim()
    if (!eligOnly || eligRaw.isEmpty()) return true
    val target = normCode(memCode)
    if (memCode.trim().isEmpty()) return true
    val allowed = eligRaw.split(",").map { normCode(it) }.filter { it.isNotEmpty() }.toSet()
    return allowed.contains(target)
}

private fun memberIssuedBagsForProduct(memberItems: List<JSONObject>, feedName: String): Double {
    val target = feedName.trim().lowercase(Locale.US)
    var sum = 0.0
    for (r in memberItems) {
        if (r.optString("txn_type", "supply").equals("supply", ignoreCase = true) &&
            r.optString("feed_name", "").trim().lowercase(Locale.US) == target
        ) {
            sum += r.optDouble("bags", 0.0)
        }
    }
    return sum
}

@Composable
private fun AdvanceContinuityDialog(
    memCode: String,
    api: MobileApiClient,
    onPrintPdf: (kind: String, title: String, params: Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var yearFlt by remember { mutableStateOf("all") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf("") }

    fun load(yr: String) {
        scope.launch {
            api.fetchAdvanceHistory(memCode, yr).onSuccess {
                data = it; err = ""
            }.onFailure { err = it.message ?: "Failed to load history" }
        }
    }
    LaunchedEffect(memCode, yearFlt) { load(yearFlt) }

    val d = data
    val memObj = d?.optJSONObject("member") ?: JSONObject()
    val histArr = d?.optJSONArray("history") ?: JSONArray()
    val yearsArr = d?.optJSONArray("avail_years") ?: JSONArray()
    val years = List(yearsArr.length()) { yearsArr.optString(it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Column {
                Text("Continuity History (#${memObj.optString("mem_code", memCode)})", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = AmpsNavy)
                Text(memObj.optString("name", "Loading..."), fontSize = 12.sp, color = AmpsTeal, fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            Column(modifier = Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (err.isNotBlank()) {
                    Text(err, color = AmpsDanger, fontSize = 12.sp)
                } else if (d == null) {
                    AmpsLoadingCard("Loading Continuity History...")
                } else {
                    val curSt = d.optString("cur_status", "Settled")
                    val stColor = when (curSt) { "Owes" -> AmpsDanger; "Credit" -> AmpsSuccess; else -> AmpsNavy }
                    Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(10.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Latest Balance: ₹${"%.2f".format(Locale.US, d.optDouble("cur_bal"))} ($curSt)", fontWeight = FontWeight.Black, color = stColor, fontSize = 13.5.sp)
                            Text("Adv Due: ₹${"%.2f".format(Locale.US, d.optDouble("unrecovered_due"))} • Period: ${d.optString("latest_month_lbl")}", fontSize = 11.sp, color = AmpsMuted)
                            Text("Totals → Adv: ₹${"%.0f".format(Locale.US, d.optDouble("tot_adv_all"))} | Milk: ₹${"%.0f".format(Locale.US, d.optDouble("tot_milk_all"))} (${"%.1f".format(Locale.US, d.optDouble("tot_milk_ltr"))} L) | Ded: ₹${"%.0f".format(Locale.US, d.optDouble("tot_ded_all"))}", fontSize = 10.5.sp, color = AmpsInk, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (years.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(selected = yearFlt == "all", onClick = { yearFlt = "all" }, label = { Text("All", fontSize = 10.5.sp) })
                            years.take(4).forEach { y ->
                                FilterChip(selected = yearFlt == y, onClick = { yearFlt = y }, label = { Text(y, fontSize = 10.5.sp) })
                            }
                        }
                    }

                    if (histArr.length() == 0) {
                        Text("No monthly continuity records found.", color = AmpsMuted, fontSize = 12.sp)
                    } else {
                        for (i in 0 until histArr.length()) {
                            val h = histArr.getJSONObject(i)
                            val hs = h.optString("status", "Settled")
                            val hCol = when (hs) { "Owes" -> AmpsDanger; "Credit" -> AmpsSuccess; else -> AmpsInk }
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(8.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(h.optString("month_label"), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsNavy)
                                        Text("₹${"%.2f".format(Locale.US, h.optDouble("closing_abs"))} ($hs)", fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp, color = hCol)
                                    }
                                    Text("Op: ₹${"%.0f".format(Locale.US, h.optDouble("opening"))}  |  Adv: ₹${"%.0f".format(Locale.US, h.optDouble("adv_amt"))}  |  Milk: ₹${"%.0f".format(Locale.US, h.optDouble("milk_amt"))} (${"%.1f".format(Locale.US, h.optDouble("milk_ltr"))} L)  |  Ded: ₹${"%.0f".format(Locale.US, h.optDouble("deducted"))}", fontSize = 10.5.sp, color = AmpsMuted)
                                    val tArr = h.optJSONArray("txns") ?: JSONArray()
                                    if (tArr.length() > 0) {
                                        for (ti in 0 until tArr.length()) {
                                            val tx = tArr.getJSONObject(ti)
                                            Text("  • ${tx.optString("txn_date")} ${tx.optString("voucher_no")} (${tx.optString("txn_type")}): ₹${"%.2f".format(Locale.US, tx.optDouble("amount"))}", fontSize = 10.sp, color = AmpsInk)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                onClick = {
                    onPrintPdf("advance_history", "Adv_History_${memCode}", mapOf("mem_code" to memCode, "year" to yearFlt))
                }
            ) { Text("Save / Print A4 PDF", fontSize = 11.5.sp) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun NativeAdvancesScreen(
    vm: NativeProcurementViewModel,
    members: List<CachedMemberEntity>,
    societyName: String,
    printerWidth: String,
    onPrintReceipt: (String, String, String) -> Unit,
    onPrintPdf: (kind: String, title: String, params: Map<String, String>) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()
    val amtFocus = remember { FocusRequester() }
    val remFocus = remember { FocusRequester() }

    var memCode by remember { mutableStateOf("") }
    var matchedMember by remember { mutableStateOf<CachedMemberEntity?>(null) }
    var memberAdvBal by remember { mutableDoubleStateOf(0.0) }
    var amount by remember { mutableStateOf("") }
    var remarks by remember { mutableStateOf("") }
    var txnDate by remember { mutableStateOf(todayIsoDate()) }
    var txnType by remember { mutableStateOf("advance") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }
    var sendSms by remember { mutableStateOf(ui.auth.autoSmsDefault) }
    var printSlip by remember { mutableStateOf(ui.auth.autoPrintDefault) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    var filterSearch by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf("") }
    var balance by remember { mutableDoubleStateOf(0.0) }
    var totGiven by remember { mutableDoubleStateOf(0.0) }
    var totRec by remember { mutableDoubleStateOf(0.0) }
    var status by remember { mutableStateOf("") }
    var isErr by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var showPicker by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDelete by remember { mutableStateOf<JSONObject?>(null) }
    var historyMemCode by remember { mutableStateOf<String?>(null) }
    var ruleConfirmMsg by remember { mutableStateOf<String?>(null) }
    var ruleConfirmTitle by remember { mutableStateOf("Confirm Override") }

    fun loadMemberBalance(code: String) {
        if (code.trim().isEmpty()) { memberAdvBal = 0.0; return }
        scope.launch {
            api.fetchAdvances(memCode = code.trim()).onSuccess { root ->
                memberAdvBal = root.optDouble("balance", 0.0)
            }
        }
    }

    fun resolveMember(code: String) {
        val m = findMember(members, code)
        matchedMember = m
        if (m != null) loadMemberBalance(m.memCode) else memberAdvBal = 0.0
    }

    fun resetAdvForm() {
        txnDate = todayIsoDate()
        memCode = ""
        matchedMember = null
        memberAdvBal = 0.0
        amount = ""
        remarks = ""
        txnType = "advance"
        printSlip = ui.auth.autoPrintDefault
        sendSms = ui.auth.autoSmsDefault
        status = ""
        isErr = false
    }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchAdvances(memCode = filterSearch, txnType = filterType).onSuccess { root ->
                isLoading = false
                balance = root.optDouble("balance", 0.0)
                totGiven = root.optDouble("total_given", 0.0)
                totRec = root.optDouble("total_recovered", 0.0)
                val arr = root.optJSONArray("items") ?: JSONArray()
                items = List(arr.length()) { arr.getJSONObject(it) }
                if (isErr) { isErr = false; status = "" }
            }.onFailure { isLoading = false; isErr = true; popupMsg = PopupMessage("Load Failed", it.message ?: "Failed to load advances", isError = true) }
        }
    }
    LaunchedEffect(filterType) { load() }

    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    historyMemCode?.let { hc ->
        AdvanceContinuityDialog(
            memCode = hc,
            api = api,
            onPrintPdf = onPrintPdf,
            onDismiss = { historyMemCode = null }
        )
    }

    fun executeSaveAdvance() {
        hideKeypad()
        val amtVal = amount.toDoubleOrNull() ?: 0.0
        val wantPrintNow = printSlip
        val savedType = txnType
        val savedDate = txnDate
        busyText = "Saving $savedType..."
        scope.launch {
            api.postAdvanceWithSms(memCode, savedType, amtVal, remarks, sendSms, savedDate).onSuccess { j ->
                busyText = null
                val dispDate = formatIsoToDisplay(savedDate)
                val m = "${j.optString("message", "Saved")}\nDate: $dispDate"
                vm.notifyBanner("${savedType.replaceFirstChar { it.uppercase() }} saved ($dispDate)", isError = false, title = "Advance Saved", pushSystem = true)
                if (wantPrintNow) {
                    val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nADVANCE VOUCHER: ${j.optString("voucher_no")}\nDATE: $dispDate\nPRODUCER: #${j.optString("mem_code")} ${j.optString("member_name")}\nTYPE: ${savedType.uppercase(Locale.US)}\nAMOUNT: Rs.${"%.2f".format(Locale.US, amtVal)}\nNEW BAL: Rs.${"%.2f".format(Locale.US, j.optDouble("new_balance", 0.0))}\n--------------------------------"
                    onPrintReceipt(printerWidth, "Advance ${j.optString("voucher_no")}", slip)
                }
                resetAdvForm()
                popupMsg = PopupMessage("Advance Saved", m, isError = false)
                load()
            }.onFailure {
                busyText = null
                popupMsg = PopupMessage("Save Failed", it.message ?: "Save failed", isError = true)
            }
        }
    }

    fun attemptSaveAdvance() {
        val amtVal = amount.toDoubleOrNull() ?: 0.0
        if (memCode.trim().isEmpty() || amtVal <= 0.0) {
            popupMsg = PopupMessage("Invalid Input", "Enter Member Code and Amount (> 0).", isError = true)
            return
        }
        val m = matchedMember
        val warnings = mutableListOf<String>()
        if (m != null && m.status.isNotBlank() && !m.status.equals("Active", ignoreCase = true)) {
            warnings.add("Producer #${m.memCode} (${m.name}) is marked '${m.status}'.")
        }
        if (m != null && txnType == "advance" && m.creditLimit > 0.0) {
            val projected = memberAdvBal + amtVal
            if (projected > m.creditLimit + 0.01) {
                warnings.add("Credit limit exceeded: Current ₹${"%.2f".format(Locale.US, memberAdvBal)} + New ₹${"%.2f".format(Locale.US, amtVal)} = ₹${"%.2f".format(Locale.US, projected)} > Limit ₹${"%.2f".format(Locale.US, m.creditLimit)}.")
            }
        }
        if (warnings.isNotEmpty()) {
            ruleConfirmTitle = if (warnings.any { it.contains("Credit limit") }) "Credit Limit Warning" else "Inactive Producer"
            ruleConfirmMsg = warnings.joinToString("\n\n") + "\n\nProceed anyway?"
            return
        }
        executeSaveAdvance()
    }

    if (showPicker) {
        ProducerPickerDialog(
            members = members,
            onPick = { m ->
                memCode = m.memCode; matchedMember = m; filterSearch = m.memCode
                loadMemberBalance(m.memCode); showPicker = false; load(); amtFocus.requestFocus()
            },
            onDismiss = { showPicker = false }
        )
    }

    ruleConfirmMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { ruleConfirmMsg = null }, containerColor = Color.White,
            title = { Text(ruleConfirmTitle, fontWeight = FontWeight.Bold, color = AmpsWarn) },
            text = { Text(msg, color = AmpsInk, fontSize = 13.sp) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsWarn), onClick = { ruleConfirmMsg = null; executeSaveAdvance() }) { Text("Proceed Override") }
            },
            dismissButton = { TextButton(onClick = { ruleConfirmMsg = null }) { Text("Cancel") } }
        )
    }

    confirmDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null }, containerColor = Color.White,
            title = { Text("Delete Advance Voucher?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete ${r.optString("voucher_no")} (#${r.optString("mem_code")} ₹${"%.2f".format(Locale.US, r.optDouble("amount"))})?", color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = {
                    val id = r.optLong("id", 0L); confirmDelete = null
                    scope.launch {
                        busyText = "Deleting advance..."
                        api.advanceAction("delete", id).onSuccess {
                            busyText = null
                            val m = it.optString("message", "Deleted")
                            vm.notifyBanner(m, isError = false, title = "Advance Deleted", pushSystem = true)
                            popupMsg = PopupMessage("Advance Deleted", m, isError = false)
                            load(); matchedMember?.let { mm -> loadMemberBalance(mm.memCode) }
                        }.onFailure {
                            busyText = null
                            popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true)
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }

    editItem?.let { row ->
        var eType by remember(row) { mutableStateOf(row.optString("txn_type", "advance")) }
        var eAmt by remember(row) { mutableStateOf("%.2f".format(Locale.US, row.optDouble("amount", 0.0))) }
        var eRem by remember(row) { mutableStateOf(row.optString("remarks", "")) }
        AlertDialog(
            onDismissRequest = { editItem = null }, containerColor = Color.White,
            title = { Text("Edit ${row.optString("voucher_no")}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AmpsNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = eType == "advance", onClick = { eType = "advance" }, label = { Text("Advance") })
                        FilterChip(selected = eType == "recovery", onClick = { eType = "recovery" }, label = { Text("Recovery") })
                    }
                    OutlinedTextField(value = eAmt, onValueChange = { eAmt = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = eRem, onValueChange = { eRem = it }, label = { Text("Remarks") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), onClick = {
                    scope.launch {
                        hideKeypad(); busyText = "Updating advance..."
                        api.advanceAction("update", row.optLong("id", 0L), eType, eAmt.toDoubleOrNull() ?: 0.0, eRem).onSuccess {
                            busyText = null
                            val m = it.optString("message", "Updated")
                            editItem = null
                            resetAdvForm()
                            vm.notifyBanner(m, isError = false, title = "Advance Updated", pushSystem = true)
                            popupMsg = PopupMessage("Advance Updated", m, isError = false)
                            load()
                        }.onFailure {
                            busyText = null
                            popupMsg = PopupMessage("Update Failed", it.message ?: "Update failed", isError = true)
                        }
                    }
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editItem = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    LedgerKpi("VOUCHERS", "${items.size}", AmpsNavy, Modifier.weight(0.85f))
                    LedgerKpi("GIVEN", "₹${"%.0f".format(Locale.US, totGiven)}", AmpsDanger, Modifier.weight(1.05f))
                    LedgerKpi("RECOVERED", "₹${"%.0f".format(Locale.US, totRec)}", AmpsSuccess, Modifier.weight(1.05f))
                    LedgerKpi("NET DUE", "₹${"%.0f".format(Locale.US, balance)}", AmpsTeal, Modifier.weight(1.05f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onPrintPdf("advances", "Advances_Ledger", mapOf("mem_code" to filterSearch, "txn_type" to filterType)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("📄 Save / Print A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                    if (memCode.isNotBlank() || filterSearch.isNotBlank()) {
                        Button(
                            onClick = { historyMemCode = memCode.ifBlank { filterSearch } },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                            modifier = Modifier.weight(1f)
                        ) { Text("📒 Continuity History", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        item {
            if (!ui.auth.canAddRecord) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)), shape = RoundedCornerShape(12.dp)) {
                    Text("Read-only mode: Your role (${ui.auth.role.ifBlank { "user" }}) does not have Add permission for Advances.", color = Color(0xFF92400E), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp).animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Add Advance / Recovery", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.sp)
                        AmpsDateSelectorRow(selectedIso = txnDate, onDateChange = { txnDate = it }, label = "Advance Date")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = txnType == "advance", onClick = { txnType = "advance" }, label = { Text("Advance") })
                            FilterChip(selected = txnType == "recovery", onClick = { txnType = "recovery" }, label = { Text("Recovery") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = memCode, onValueChange = { memCode = it; resolveMember(it) }, label = { Text("Code") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { filterSearch = memCode; load(); amtFocus.requestFocus() }), modifier = Modifier.weight(0.32f))
                            OutlinedTextField(value = matchedMember?.name ?: "Select →", onValueChange = {}, readOnly = true, label = { Text("Producer") }, singleLine = true, modifier = Modifier.weight(0.46f))
                            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(0.22f).height(52.dp)) { Text("Pick", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                        matchedMember?.let { mm ->
                            val isInact = mm.status.isNotBlank() && !mm.status.equals("Active", ignoreCase = true)
                            val limitTxt = if (mm.creditLimit > 0.0) " • Limit: ₹${"%.0f".format(Locale.US, mm.creditLimit)}" else ""
                            Card(colors = CardDefaults.cardColors(containerColor = if (isInact) Color(0xFFFEE2E2) else Color(0xFFE0F2FE)), shape = RoundedCornerShape(8.dp)) {
                                Text("${if (isInact) "INACTIVE • " else ""}Current Adv Due: ₹${"%.2f".format(Locale.US, memberAdvBal)}$limitTxt", color = if (isInact) Color(0xFF991B1B) else AmpsNavy, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                        OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { remFocus.requestFocus() }), singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(amtFocus))
                        OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Remarks") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { attemptSaveAdvance() }), singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(remFocus))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = printSlip, onCheckedChange = { printSlip = it }); Text("Print", fontSize = 12.sp) }
                            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = sendSms, onCheckedChange = { sendSms = it }); Text("SMS/WA", fontSize = 12.sp) }
                        }
                        Button(onClick = { attemptSaveAdvance() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), modifier = Modifier.fillMaxWidth().height(46.dp)) { Text("Save Advance", fontWeight = FontWeight.Bold) }
                        AmpsRefreshBar(isLoading && items.isNotEmpty())
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Existing Vouchers (${items.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = filterSearch, onValueChange = { filterSearch = it }, label = { Text("Filter code / name") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { load() }), modifier = Modifier.weight(1f))
                        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Go") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("" to "All", "advance" to "Advances", "recovery" to "Recoveries").forEach { (k, lbl) ->
                            FilterChip(selected = filterType == k, onClick = { filterType = k }, label = { Text(lbl, fontSize = 11.sp) })
                        }
                    }
                }
            }
        }
        if (isLoading && items.isEmpty()) {
            item { AmpsLoadingCard("Loading advances...") }
        }
        items(items = items, key = { "adv_${it.optLong("id", 0L)}_${it.optString("voucher_no")}" }) { r ->
            val id = r.optLong("id", 0L)
            val vno = r.optString("voucher_no")
            val mcRow = r.optString("mem_code")
            val amtV = r.optDouble("amount", 0.0)
            val tt = r.optString("txn_type", "advance")
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#$mcRow  ${r.optString("member_name")}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                        Text("₹${"%.2f".format(Locale.US, amtV)}", fontWeight = FontWeight.Black, color = if (tt == "recovery") AmpsSuccess else AmpsDanger)
                    }
                    Text("${r.optString("txn_date")} • ${tt.uppercase(Locale.US)} • $vno", fontSize = 11.sp, color = AmpsMuted)
                    if (r.optString("remarks").isNotBlank()) Text(r.optString("remarks"), fontSize = 11.sp, color = AmpsNavy)
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = { historyMemCode = mcRow }) { Text("History", fontSize = 11.sp, color = Color(0xFF4F46E5)) }
                        if (ui.auth.canEditRecord) TextButton(onClick = { editItem = r }) { Text("Edit", fontSize = 11.sp, color = AmpsNavy) }
                        TextButton(onClick = {
                            val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nVOUCHER: $vno\nDATE: ${BluetoothThermalPrinter.formatShortDisplayDate(r.optString("txn_date"))}\nCODE: #$mcRow ${r.optString("member_name")}\nTYPE: ${tt.uppercase(Locale.US)}\nAMOUNT: Rs.${"%.2f".format(Locale.US, amtV)}\n--------------------------------"
                            onPrintReceipt(printerWidth, "Advance $vno", slip)
                        }) { Text("Print", fontSize = 11.sp, color = AmpsTeal) }
                        TextButton(onClick = {
                            scope.launch {
                                busyText = "Sending Advance SMS/WA..."
                                api.advanceAction("sms", id).onSuccess {
                                    busyText = null
                                    val m = it.optString("message", "SMS sent")
                                    vm.notifyBanner(m, isError = false, title = "Advance SMS/WA", pushSystem = true)
                                    popupMsg = PopupMessage("SMS / WhatsApp Queued", m, isError = false)
                                }.onFailure {
                                    busyText = null
                                    popupMsg = PopupMessage("SMS/WA Failed", it.message ?: "SMS failed", isError = true)
                                }
                            }
                        }) { Text("SMS", fontSize = 11.sp, color = Color(0xFF2563EB)) }
                        if (ui.auth.canDeleteRecord) TextButton(onClick = { confirmDelete = r }) { Text("Del", fontSize = 11.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
fun NativeCattleFeedScreen(
    vm: NativeProcurementViewModel,
    members: List<CachedMemberEntity>,
    societyName: String,
    printerWidth: String,
    onPrintReceipt: (String, String, String) -> Unit,
    onPrintPdf: (kind: String, title: String, params: Map<String, String>) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()
    val bagsFocus = remember { FocusRequester() }
    val rateFocus = remember { FocusRequester() }
    val remFocus = remember { FocusRequester() }

    var memCode by remember { mutableStateOf("") }
    var matchedMember by remember { mutableStateOf<CachedMemberEntity?>(null) }
    var memberFeedBal by remember { mutableDoubleStateOf(0.0) }
    var memberFeedItems by remember { mutableStateOf<List<JSONObject>>(emptyList()) }

    var products by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedProduct by remember { mutableStateOf<JSONObject?>(null) }
    var prodMenuOpen by remember { mutableStateOf(false) }
    var feedName by remember { mutableStateOf("") }
    var txnDate by remember { mutableStateOf(todayIsoDate()) }
    var txnMode by remember { mutableStateOf("paid") } // paid | free | payment
    var bags by remember { mutableStateOf("1") }
    var rate by remember { mutableStateOf("0") }
    var payAmt by remember { mutableStateOf("") }
    var remarks by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }
    var sendSms by remember { mutableStateOf(ui.auth.autoSmsDefault) }
    var printSlip by remember { mutableStateOf(ui.auth.autoPrintDefault) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    var filterSearch by remember { mutableStateOf("") }
    var scopeFilter by remember { mutableStateOf("all") } // all | paid | free | payment
    var paidBags by remember { mutableDoubleStateOf(0.0) }
    var freeBags by remember { mutableDoubleStateOf(0.0) }
    var paidRows by remember { mutableIntStateOf(0) }
    var freeRows by remember { mutableIntStateOf(0) }
    var paymentRows by remember { mutableIntStateOf(0) }
    var totalRows by remember { mutableIntStateOf(0) }
    var totalSales by remember { mutableDoubleStateOf(0.0) }
    var totalRec by remember { mutableDoubleStateOf(0.0) }
    var netBal by remember { mutableDoubleStateOf(0.0) }
    var paidStock by remember { mutableDoubleStateOf(0.0) }
    var paidProdCnt by remember { mutableIntStateOf(0) }
    var paidStockVal by remember { mutableDoubleStateOf(0.0) }
    var paidLowCnt by remember { mutableIntStateOf(0) }
    var freeStock by remember { mutableDoubleStateOf(0.0) }
    var freeProdCnt by remember { mutableIntStateOf(0) }
    var freeLowCnt by remember { mutableIntStateOf(0) }
    var paidMembersCnt by remember { mutableIntStateOf(0) }
    var freeMembersCnt by remember { mutableIntStateOf(0) }
    var totalMembersCnt by remember { mutableIntStateOf(0) }
    var avgFeedRate by remember { mutableDoubleStateOf(0.0) }
    var status by remember { mutableStateOf("") }
    var isErr by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var showPicker by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDelete by remember { mutableStateOf<JSONObject?>(null) }
    var ruleConfirmMsg by remember { mutableStateOf<String?>(null) }
    var ruleConfirmTitle by remember { mutableStateOf("Confirm Override") }

    val isFree = (txnMode == "free")
    val isPayment = (txnMode == "payment")

    fun loadMemberFeedState(code: String) {
        if (code.trim().isEmpty()) { memberFeedBal = 0.0; memberFeedItems = emptyList(); return }
        scope.launch {
            api.fetchCattleFeed(memCode = code.trim(), scope = "all").onSuccess { root ->
                memberFeedBal = root.optDouble("balance", 0.0)
                val arr = root.optJSONArray("items") ?: JSONArray()
                memberFeedItems = List(arr.length()) { arr.getJSONObject(it) }
            }
        }
    }

    fun resolveMember(code: String) {
        val m = findMember(members, code)
        matchedMember = m
        if (m != null) loadMemberFeedState(m.memCode) else { memberFeedBal = 0.0; memberFeedItems = emptyList() }
    }

    fun applyProduct(p: JSONObject) {
        selectedProduct = p
        feedName = p.optString("product_name", "")
        val pf = p.optInt("is_free", 0) == 1
        txnMode = if (pf) "free" else "paid"
        rate = if (pf) "0" else "%.2f".format(Locale.US, p.optDouble("rate_per_bag", 0.0))
    }

    fun resetFeedForm() {
        txnDate = todayIsoDate()
        memCode = ""
        matchedMember = null
        memberFeedBal = 0.0
        memberFeedItems = emptyList()
        bags = "1"
        payAmt = ""
        remarks = ""
        printSlip = ui.auth.autoPrintDefault
        sendSms = ui.auth.autoSmsDefault
        val firstP = products.firstOrNull()
        if (firstP != null) {
            applyProduct(firstP)
        } else {
            txnMode = "paid"
        }
        status = ""
        isErr = false
    }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchCattleFeed(memCode = filterSearch, scope = scopeFilter).onSuccess { root ->
                isLoading = false
                paidBags = root.optDouble("paid_bags", 0.0)
                freeBags = root.optDouble("free_bags", 0.0)
                paidRows = root.optInt("paid_rows", 0)
                freeRows = root.optInt("free_rows", 0)
                paymentRows = root.optInt("payment_rows", 0)
                totalRows = root.optInt("total_rows", 0)
                totalSales = root.optDouble("total_sales", 0.0)
                totalRec = root.optDouble("total_recovered", 0.0)
                netBal = root.optDouble("balance", 0.0)
                val pArr = root.optJSONArray("products") ?: JSONArray()
                val pList = List(pArr.length()) { pArr.getJSONObject(it) }
                products = pList
                if (selectedProduct == null && pList.isNotEmpty()) applyProduct(pList.first())
                val arr = root.optJSONArray("items") ?: JSONArray()
                val itemList = List(arr.length()) { arr.getJSONObject(it) }
                items = itemList

                // Compute / read Web-matching 6 Cattle Feed KPI metrics (works with both ERP v2.4.15 & v2.4.16)
                val paidPs = pList.filter { it.optInt("is_free", 0) == 0 }
                val freePs = pList.filter { it.optInt("is_free", 0) == 1 }
                paidStock = if (root.has("paid_stock")) root.optDouble("paid_stock", 0.0) else paidPs.sumOf { it.optDouble("stock_bags", 0.0) }
                paidProdCnt = if (root.has("paid_prod_cnt")) root.optInt("paid_prod_cnt", 0) else paidPs.size
                paidStockVal = if (root.has("paid_stock_val")) root.optDouble("paid_stock_val", 0.0) else paidPs.sumOf { it.optDouble("stock_bags", 0.0) * it.optDouble("rate_per_bag", 0.0) }
                paidLowCnt = if (root.has("paid_low_cnt")) root.optInt("paid_low_cnt", 0) else paidPs.count { it.optDouble("stock_bags", 0.0) <= it.optDouble("low_stock_alert", 10.0) }
                freeStock = if (root.has("free_stock")) root.optDouble("free_stock", 0.0) else freePs.sumOf { it.optDouble("stock_bags", 0.0) }
                freeProdCnt = if (root.has("free_prod_cnt")) root.optInt("free_prod_cnt", 0) else freePs.size
                freeLowCnt = if (root.has("free_low_cnt")) root.optInt("free_low_cnt", 0) else freePs.count { it.optDouble("stock_bags", 0.0) <= it.optDouble("low_stock_alert", 10.0) }

                if (root.has("paid_members")) {
                    paidMembersCnt = root.optInt("paid_members", 0)
                    freeMembersCnt = root.optInt("free_members", 0)
                    totalMembersCnt = root.optInt("total_members", 0)
                } else if (scopeFilter == "all" || (paidMembersCnt == 0 && freeMembersCnt == 0 && totalMembersCnt == 0)) {
                    val pSet = mutableSetOf<String>()
                    val fSet = mutableSetOf<String>()
                    val aSet = mutableSetOf<String>()
                    itemList.forEach { r ->
                        val mc = r.optString("mem_code", "").trim()
                        if (mc.isNotEmpty()) {
                            aSet.add(mc)
                            when (r.optString("category", "").uppercase(Locale.US)) {
                                "PAID" -> pSet.add(mc)
                                "FREE" -> fSet.add(mc)
                            }
                        }
                    }
                    paidMembersCnt = if (pSet.isNotEmpty()) pSet.size else paidRows
                    freeMembersCnt = if (fSet.isNotEmpty()) fSet.size else freeRows
                    totalMembersCnt = if (aSet.isNotEmpty()) aSet.size else totalRows
                }
                avgFeedRate = if (root.has("avg_rate")) root.optDouble("avg_rate", 0.0) else if (paidBags > 0.0) totalSales / paidBags else 0.0
                if (isErr) { isErr = false; status = "" }
            }.onFailure { isLoading = false; isErr = true; popupMsg = PopupMessage("Load Failed", it.message ?: "Failed to load cattle feed", isError = true) }
        }
    }
    LaunchedEffect(scopeFilter) { load() }

    val selEligible = selectedProduct?.let { isMemberEligibleForFreeFeed(it, memCode) } ?: true
    val selMaxQty = selectedProduct?.optDouble("max_qty_per_member", 0.0) ?: 0.0
    val selStock = selectedProduct?.optDouble("stock_bags", 0.0) ?: 0.0
    val selIssued = if (memCode.trim().isNotEmpty() && feedName.isNotBlank()) memberIssuedBagsForProduct(memberFeedItems, feedName) else 0.0
    val reqBags = bags.toDoubleOrNull() ?: 0.0

    fun executeSaveFeed() {
        hideKeypad()
        val tType = if (isPayment) "payment" else "supply"
        val bVal = if (isPayment) 0.0 else (bags.toDoubleOrNull() ?: 1.0)
        val rVal = if (isFree || isPayment) 0.0 else (rate.toDoubleOrNull() ?: 0.0)
        val totAmt = if (isPayment) (payAmt.toDoubleOrNull() ?: 0.0) else (bVal * rVal)
        val fNm = if (isPayment) "Feed Payment" else feedName
        val wantPrintNow = printSlip
        val wasFree = isFree
        val wasPay = isPayment
        val savedDate = txnDate
        busyText = if (wasPay) "Saving feed payment..." else "Issuing cattle feed..."
        scope.launch {
            api.postCattleFeedWithSms(memCode, tType, fNm, bVal, rVal, totAmt, wasFree, remarks, sendSms, savedDate).onSuccess { j ->
                busyText = null
                val dispDate = formatIsoToDisplay(savedDate)
                val m = "${j.optString("message", "Saved")}\nDate: $dispDate"
                vm.notifyBanner("Cattle feed saved ($dispDate)", isError = false, title = "Cattle Feed Saved", pushSystem = true)
                if (wantPrintNow) {
                    val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nFEED VOUCHER: ${j.optString("voucher_no")}\nDATE: $dispDate\nPRODUCER: #${j.optString("mem_code")} ${j.optString("member_name")}\nITEM: $fNm\n${if (wasPay) "PAYMENT" else "BAGS: $bVal"}  AMT: ${if (wasFree) "FREE" else "Rs.${"%.2f".format(Locale.US, totAmt)}"}\n--------------------------------"
                    onPrintReceipt(printerWidth, "Feed ${j.optString("voucher_no")}", slip)
                }
                resetFeedForm()
                popupMsg = PopupMessage(if (wasPay) "Feed Payment Saved" else "Cattle Feed Saved", m, isError = false)
                load()
            }.onFailure {
                busyText = null
                popupMsg = PopupMessage("Save Failed", it.message ?: "Save failed", isError = true)
            }
        }
    }

    fun attemptSaveFeed() {
        if (memCode.trim().isEmpty()) { popupMsg = PopupMessage("Invalid Input", "Select Member Code first.", isError = true); return }
        if (isPayment) {
            if ((payAmt.toDoubleOrNull() ?: 0.0) <= 0.0) { popupMsg = PopupMessage("Invalid Input", "Enter payment amount (> 0).", isError = true); return }
            executeSaveFeed(); return
        }
        val bVal = bags.toDoubleOrNull() ?: 0.0
        if (feedName.trim().isEmpty() || bVal <= 0.0) { popupMsg = PopupMessage("Invalid Input", "Select Feed Product and Bags (> 0).", isError = true); return }
        val prod = selectedProduct
        if (prod != null && isFree) {
            if (!isMemberEligibleForFreeFeed(prod, memCode)) {
                popupMsg = PopupMessage("Not Eligible", "#$memCode is NOT eligible for free product '$feedName'.", isError = true); return
            }
            if (selMaxQty > 0.0 && (selIssued + bVal) > selMaxQty + 0.001) {
                popupMsg = PopupMessage("Quota Exceeded", "'$feedName' allows max ${"%.0f".format(Locale.US, selMaxQty)} (already issued ${"%.1f".format(Locale.US, selIssued)}).", isError = true); return
            }
        }
        val m = matchedMember
        val warnings = mutableListOf<String>()
        if (m != null && m.status.isNotBlank() && !m.status.equals("Active", ignoreCase = true)) warnings.add("Producer #${m.memCode} (${m.name}) is marked '${m.status}'.")
        if (prod != null && bVal > selStock + 0.001) warnings.add("Low stock: Requested ${"%.1f".format(Locale.US, bVal)}, available ${"%.1f".format(Locale.US, selStock)}.")
        if (m != null && !isFree && m.creditLimit > 0.0) {
            val projected = memberFeedBal + bVal * (rate.toDoubleOrNull() ?: 0.0)
            if (projected > m.creditLimit + 0.01) warnings.add("Credit limit exceeded: Projected ₹${"%.2f".format(Locale.US, projected)} > Limit ₹${"%.2f".format(Locale.US, m.creditLimit)}.")
        }
        if (warnings.isNotEmpty()) { ruleConfirmTitle = "Check Before Issuing"; ruleConfirmMsg = warnings.joinToString("\n\n") + "\n\nProceed anyway?"; return }
        executeSaveFeed()
    }

    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    if (showPicker) {
        ProducerPickerDialog(members = members, onPick = { m -> memCode = m.memCode; matchedMember = m; loadMemberFeedState(m.memCode); showPicker = false; bagsFocus.requestFocus() }, onDismiss = { showPicker = false })
    }

    ruleConfirmMsg?.let { msg ->
        AlertDialog(onDismissRequest = { ruleConfirmMsg = null }, containerColor = Color.White,
            title = { Text(ruleConfirmTitle, fontWeight = FontWeight.Bold, color = AmpsWarn) },
            text = { Text(msg, color = AmpsInk, fontSize = 13.sp) },
            confirmButton = { Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsWarn), onClick = { ruleConfirmMsg = null; executeSaveFeed() }) { Text("Proceed Anyway") } },
            dismissButton = { TextButton(onClick = { ruleConfirmMsg = null }) { Text("Cancel") } })
    }

    confirmDelete?.let { r ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, containerColor = Color.White,
            title = { Text("Delete Feed Record?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete ${r.optString("voucher_no")} (${r.optString("feed_name")} x${r.optDouble("bags")})? Stock will be restored.", color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = {
                    val id = r.optLong("id", 0L); confirmDelete = null
                    scope.launch {
                        busyText = "Deleting feed record..."
                        api.cattleFeedAction("delete", id).onSuccess {
                            busyText = null
                            val m = it.optString("message", "Deleted & stock restored")
                            vm.notifyBanner(m, isError = false, title = "Feed Deleted", pushSystem = true)
                            popupMsg = PopupMessage("Feed Record Deleted", m, isError = false)
                            load(); matchedMember?.let { mm -> loadMemberFeedState(mm.memCode) }
                        }.onFailure {
                            busyText = null
                            popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true)
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }

    editItem?.let { row ->
        var eBags by remember(row) { mutableStateOf("%.1f".format(Locale.US, row.optDouble("bags", 1.0))) }
        var eRate by remember(row) { mutableStateOf("%.2f".format(Locale.US, row.optDouble("rate_per_bag", 0.0))) }
        var eFree by remember(row) { mutableStateOf(row.optInt("is_free", 0) == 1) }
        var eRem by remember(row) { mutableStateOf(row.optString("remarks", "")) }
        AlertDialog(onDismissRequest = { editItem = null }, containerColor = Color.White,
            title = { Text("Edit ${row.optString("voucher_no")}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = AmpsNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = eBags, onValueChange = { eBags = it }, label = { Text("Bags") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = eRate, onValueChange = { eRate = it }, label = { Text("Rate/Bag") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !eFree, onClick = { eFree = false }, label = { Text("Paid") })
                        FilterChip(selected = eFree, onClick = { eFree = true; eRate = "0" }, label = { Text("Free") })
                    }
                    OutlinedTextField(value = eRem, onValueChange = { eRem = it }, label = { Text("Remarks") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal), onClick = {
                    scope.launch {
                        hideKeypad(); busyText = "Updating feed record..."
                        api.cattleFeedAction("update", row.optLong("id", 0L), eBags.toDoubleOrNull() ?: 1.0, eRate.toDoubleOrNull() ?: 0.0, eFree, eRem).onSuccess {
                            busyText = null
                            val m = it.optString("message", "Updated")
                            editItem = null
                            resetFeedForm()
                            vm.notifyBanner(m, isError = false, title = "Feed Updated", pushSystem = true)
                            popupMsg = PopupMessage("Feed Record Updated", m, isError = false)
                            load()
                        }.onFailure {
                            busyText = null
                            popupMsg = PopupMessage("Update Failed", it.message ?: "Update failed", isError = true)
                        }
                    }
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editItem = null }) { Text("Cancel") } })
    }

    LazyColumn(modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val paidStkSub = "$paidProdCnt paid product(s) · ₹${formatInrNoDec(paidStockVal)}" + if (paidLowCnt > 0) " ($paidLowCnt low)" else ""
                val freeStkSub = "$freeProdCnt free scheme item(s) · ₹0.00" + if (freeLowCnt > 0) " ($freeLowCnt low)" else ""
                val freeBenSub = "$freeMembersCnt eligible beneficiar${if (freeMembersCnt == 1) "y" else "ies"}"
                val dueAccent = if (netBal <= 0.0) Color(0xFF16A34A) else Color(0xFFDC2626)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    FeedAccentKpiCard(
                        title = "PAID FEED STOCK (BAGS)",
                        value = "%.1f".format(Locale.US, paidStock),
                        subtitle = paidStkSub,
                        accent = Color(0xFF1B4965),
                        valueColor = AmpsInk,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    FeedAccentKpiCard(
                        title = "FREE SCHEME STOCK (BAGS)",
                        value = "%.1f".format(Locale.US, freeStock),
                        subtitle = freeStkSub,
                        accent = Color(0xFF0F766E),
                        valueColor = Color(0xFF0F766E),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    FeedAccentKpiCard(
                        title = "PAID BAGS ISSUED (PERIOD)",
                        value = "%.1f".format(Locale.US, paidBags),
                        subtitle = "$paidMembersCnt paid producer(s)",
                        accent = Color(0xFF2563EB),
                        valueColor = AmpsInk,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    FeedAccentKpiCard(
                        title = "FREE BAGS ISSUED (PERIOD)",
                        value = "%.1f".format(Locale.US, freeBags),
                        subtitle = freeBenSub,
                        accent = Color(0xFF16A34A),
                        valueColor = Color(0xFF166534),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    FeedAccentKpiCard(
                        title = "PAID FEED AMOUNT (PERIOD)",
                        value = "₹${formatInr2(totalSales)}",
                        subtitle = "Avg ₹${formatInr2(avgFeedRate)}/bag (Free = ₹0.00)",
                        accent = Color(0xFFD97706),
                        valueColor = AmpsInk,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    FeedAccentKpiCard(
                        title = "FEED RECOVERY / DUE",
                        value = "₹${formatInr2(totalRec)}",
                        subtitle = "Due: ₹${formatInr2(netBal)} · $totalMembersCnt total member(s)",
                        accent = dueAccent,
                        valueColor = AmpsInk,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Cattle_Feed_All", mapOf("scope" to "all", "mem_code" to filterSearch)) }, modifier = Modifier.weight(1f)) { Text("📄 PDF All", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                    OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Cattle_Feed_Paid", mapOf("scope" to "paid", "mem_code" to filterSearch)) }, modifier = Modifier.weight(1f)) { Text("📄 PDF Paid", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AmpsTeal) }
                    OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Cattle_Feed_Free", mapOf("scope" to "free", "mem_code" to filterSearch)) }, modifier = Modifier.weight(1f)) { Text("📄 PDF Free", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7C3AED)) }
                }
            }
        }
        item {
            if (!ui.auth.canAddRecord) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)), shape = RoundedCornerShape(12.dp)) {
                    Text("Read-only mode: Your role (${ui.auth.role.ifBlank { "user" }}) does not have Add permission for Cattle Feed.", color = Color(0xFF92400E), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp).animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Cattle Feed Issue / Payment (${products.size} products)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.sp)
                        AmpsDateSelectorRow(selectedIso = txnDate, onDateChange = { txnDate = it }, label = "Feed Entry Date")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = txnMode == "paid", onClick = { txnMode = "paid"; selectedProduct?.let { if (it.optInt("is_free") == 0) rate = "%.2f".format(Locale.US, it.optDouble("rate_per_bag")) } }, label = { Text("Paid", fontSize = 11.5.sp) })
                            FilterChip(selected = txnMode == "free", onClick = { txnMode = "free"; rate = "0" }, label = { Text("Free Scheme", fontSize = 11.5.sp) })
                            FilterChip(selected = txnMode == "payment", onClick = { txnMode = "payment" }, label = { Text("Payment", fontSize = 11.5.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = memCode, onValueChange = { memCode = it; resolveMember(it) }, label = { Text("Code") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { bagsFocus.requestFocus() }), modifier = Modifier.weight(0.32f))
                            OutlinedTextField(value = matchedMember?.name ?: "Select →", onValueChange = {}, readOnly = true, label = { Text("Producer") }, singleLine = true, modifier = Modifier.weight(0.46f))
                            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(0.22f).height(52.dp)) { Text("Pick", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                        if (!isPayment) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { prodMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                                    val stockTxt = selectedProduct?.let { " (Stk: ${"%.0f".format(Locale.US, it.optDouble("stock_bags", 0.0))})" } ?: ""
                                    Text((feedName.ifBlank { "Select Cattle Feed Product" }) + stockTxt, maxLines = 1, overflow = TextOverflow.Ellipsis, color = AmpsInk, modifier = Modifier.weight(1f))
                                    Text("▼", color = AmpsNavy)
                                }
                                DropdownMenu(expanded = prodMenuOpen, onDismissRequest = { prodMenuOpen = false }, modifier = Modifier.background(Color.White)) {
                                    products.forEach { p ->
                                        val pName = p.optString("product_name", "")
                                        val pFree = p.optInt("is_free", 0) == 1
                                        val pRate = p.optDouble("rate_per_bag", 0.0)
                                        val pStk = p.optDouble("stock_bags", 0.0)
                                        val pElig = if (memCode.isNotBlank()) isMemberEligibleForFreeFeed(p, memCode) else true
                                        val tag = when { pFree && !pElig -> " • ✗ Not Eligible"; pFree && p.optInt("eligible_only", 0) == 1 -> " • ✓ Eligible"; else -> "" }
                                        DropdownMenuItem(text = { Text("$pName • ${if (pFree) "FREE" else "₹${"%.0f".format(Locale.US, pRate)}"} • Stk:${"%.0f".format(Locale.US, pStk)}$tag", color = if (pFree && !pElig) AmpsDanger else AmpsInk, fontSize = 12.sp) }, onClick = { applyProduct(p); prodMenuOpen = false })
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = bags, onValueChange = { bags = it }, label = { Text("Bags") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { rateFocus.requestFocus() }), singleLine = true, modifier = Modifier.weight(1f).focusRequester(bagsFocus))
                                OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Rate/Bag") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { remFocus.requestFocus() }), singleLine = true, modifier = Modifier.weight(1f).focusRequester(rateFocus))
                            }
                        } else {
                            OutlinedTextField(value = payAmt, onValueChange = { payAmt = it }, label = { Text("Payment Received (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        val ruleMsgs = mutableListOf<String>()
                        var ruleIsDanger = false
                        matchedMember?.let { mm ->
                            if (mm.status.isNotBlank() && !mm.status.equals("Active", ignoreCase = true)) { ruleMsgs.add("INACTIVE (${mm.status})"); ruleIsDanger = true }
                            if (mm.creditLimit > 0.0 && !isFree) ruleMsgs.add("Feed Due: ₹${"%.0f".format(Locale.US, memberFeedBal)} / Limit: ₹${"%.0f".format(Locale.US, mm.creditLimit)}")
                        }
                        if (!isPayment && selectedProduct != null) {
                            if (isFree && memCode.isNotBlank() && !selEligible) { ruleMsgs.add("✗ NOT ELIGIBLE"); ruleIsDanger = true }
                            if (isFree && selMaxQty > 0.0 && memCode.isNotBlank()) {
                                ruleMsgs.add("Issued: ${"%.1f".format(Locale.US, selIssued)} / Max: ${"%.0f".format(Locale.US, selMaxQty)}")
                                if (selIssued + reqBags > selMaxQty + 0.001) ruleIsDanger = true
                            }
                            if (reqBags > selStock + 0.001) { ruleMsgs.add("Low Stock (${"%.0f".format(Locale.US, selStock)} left)"); ruleIsDanger = true }
                        }
                        if (ruleMsgs.isNotEmpty()) {
                            Card(colors = CardDefaults.cardColors(containerColor = if (ruleIsDanger) Color(0xFFFEE2E2) else Color(0xFFDCFCE7)), shape = RoundedCornerShape(8.dp)) {
                                Text(ruleMsgs.joinToString("  •  "), color = if (ruleIsDanger) Color(0xFF991B1B) else Color(0xFF166534), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                        OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Remarks") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { attemptSaveFeed() }), singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(remFocus))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = printSlip, onCheckedChange = { printSlip = it }); Text("Print", fontSize = 12.sp) }
                            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = sendSms, onCheckedChange = { sendSms = it }); Text("SMS/WA", fontSize = 12.sp) }
                        }
                        val blockFree = !isPayment && isFree && memCode.isNotBlank() && (!selEligible || (selMaxQty > 0.0 && selIssued + reqBags > selMaxQty + 0.001))
                        Button(onClick = { attemptSaveFeed() }, enabled = !blockFree, colors = ButtonDefaults.buttonColors(containerColor = if (blockFree) AmpsMuted else AmpsTeal), modifier = Modifier.fillMaxWidth().height(46.dp)) {
                            Text(if (blockFree) "Blocked by Scheme Rule" else if (isPayment) "Record Feed Payment" else "Issue Cattle Feed", fontWeight = FontWeight.Bold)
                        }
                        AmpsRefreshBar(isLoading && items.isNotEmpty())
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Feed Ledger (${items.size} of $totalRows) • $paidRows Paid · $freeRows Free · $paymentRows Pay", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = filterSearch, onValueChange = { filterSearch = it }, label = { Text("Filter code, name, product") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { load() }), modifier = Modifier.weight(1f))
                        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Go") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("all" to "All ($totalRows)", "paid" to "Paid ($paidRows)", "free" to "Free ($freeRows)", "payment" to "Pay ($paymentRows)").forEach { (k, lbl) ->
                            FilterChip(selected = scopeFilter == k, onClick = { scopeFilter = k }, label = { Text(lbl, fontSize = 10.sp) })
                        }
                    }
                }
            }
        }
        if (isLoading && items.isEmpty()) {
            item { AmpsLoadingCard("Loading cattle feed...") }
        }
        items(items = items, key = { "cf_${it.optLong("id", 0L)}_${it.optString("voucher_no")}" }) { r ->
            val id = r.optLong("id", 0L)
            val vno = r.optString("voucher_no")
            val cat = r.optString("category", if (r.optInt("is_free", 0) == 1) "FREE" else "PAID")
            val amtV = r.optDouble("amount", 0.0)
            val badgeCol = when (cat) { "FREE" -> AmpsTeal; "PAYMENT" -> AmpsSuccess; else -> AmpsNavy }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("#${r.optString("mem_code")}  ${r.optString("feed_name")}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(if (cat == "FREE") "FREE" else "₹${"%.2f".format(Locale.US, amtV)}", fontWeight = FontWeight.Black, color = badgeCol, maxLines = 1, softWrap = false)
                    }
                    Text("${r.optString("txn_date")} • $cat • ${r.optString("member_name")} • ${r.optDouble("bags", 0.0)} bags • $vno", fontSize = 10.5.sp, color = AmpsMuted)
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ui.auth.canEditRecord) TextButton(onClick = { editItem = r }) { Text("Edit", fontSize = 11.5.sp, color = AmpsNavy) }
                        TextButton(onClick = {
                            val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nFEED VOUCHER: $vno ($cat)\nDATE: ${BluetoothThermalPrinter.formatShortDisplayDate(r.optString("txn_date"))}\nCODE: #${r.optString("mem_code")} ${r.optString("member_name")}\nITEM: ${r.optString("feed_name")}\nBAGS: ${r.optDouble("bags", 0.0)}  AMT: ${if (cat == "FREE") "FREE" else "Rs.${"%.2f".format(Locale.US, amtV)}"}\n--------------------------------"
                            onPrintReceipt(printerWidth, "Feed $vno", slip)
                        }) { Text("Print", fontSize = 11.5.sp, color = AmpsTeal) }
                        TextButton(onClick = {
                            scope.launch {
                                busyText = "Sending Feed SMS/WA..."
                                api.cattleFeedAction("sms", id).onSuccess {
                                    busyText = null
                                    val m = it.optString("message", "SMS sent")
                                    vm.notifyBanner(m, isError = false, title = "Feed SMS/WA", pushSystem = true)
                                    popupMsg = PopupMessage("SMS / WhatsApp Queued", m, isError = false)
                                }.onFailure {
                                    busyText = null
                                    popupMsg = PopupMessage("SMS/WA Failed", it.message ?: "SMS failed", isError = true)
                                }
                            }
                        }) { Text("SMS", fontSize = 11.5.sp, color = Color(0xFF2563EB)) }
                        if (ui.auth.canDeleteRecord) TextButton(onClick = { confirmDelete = r }) { Text("Delete", fontSize = 11.5.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun LedgerKpi(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    AmpsAnimatedKpiCard(label = label, value = value, accent = accent, modifier = modifier)
}


private fun formatInr2(value: Double): String {
    return try {
        val nf = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        nf.format(value)
    } catch (_: Exception) {
        "%.2f".format(Locale.US, value)
    }
}

private fun formatInrNoDec(value: Double): String {
    return try {
        val nf = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 0
        }
        nf.format(value)
    } catch (_: Exception) {
        "%.0f".format(Locale.US, value)
    }
}

@Composable
private fun FeedAccentKpiCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, AmpsBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    title,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmpsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    value,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Black,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    fontSize = 9.5.sp,
                    color = AmpsMuted,
                    maxLines = 2,
                    lineHeight = 12.sp,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
