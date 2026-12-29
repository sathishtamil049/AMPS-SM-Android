package com.smitpark.ampssm.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun isoToday(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
private fun defaultShiftNow(): String = if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 12) "AM" else "PM"

private fun computeQuickRange(mode: String): Pair<String, String> {
    val today = isoToday()
    val ym = today.take(7)
    val cal = Calendar.getInstance()
    val last = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val lastStr = "%02d".format(Locale.US, last)
    return when (mode) {
        "month" -> "$ym-01" to "$ym-$lastStr"
        "1-10" -> "$ym-01" to "$ym-10"
        "11-20" -> "$ym-11" to "$ym-20"
        "21-end" -> "$ym-21" to "$ym-$lastStr"
        "1-15" -> "$ym-01" to "$ym-15"
        "16-end" -> "$ym-16" to "$ym-$lastStr"
        else -> today to today
    }
}

// ==============================================================================
// 1. NATIVE DAIRY DISPATCH / BULK MILK SALE SCREEN
// ==============================================================================
@Composable
fun NativeDairyDispatchScreen(
    vm: NativeProcurementViewModel,
    members: List<CachedMemberEntity>,
    societyName: String = "AMPS-SM DAIRY",
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit = { _, _, _ -> },
    onPrintHtmlA4: (title: String, html: String) -> Unit = { _, _ -> }
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    var dispDate by remember { mutableStateOf(isoToday()) }
    var shift by remember { mutableStateOf(defaultShiftNow()) }
    var buyerCode by remember { mutableStateOf("") }
    var buyerName by remember { mutableStateOf("") }
    var buyerType by remember { mutableStateOf("Dairy / Union") }
    var animalType by remember { mutableStateOf("Cow") }
    var dispMode by remember { mutableStateOf("By Can") }
    var containerInfo by remember { mutableStateOf("") }
    var qtyInput by remember { mutableStateOf("") }
    var fatInput by remember { mutableStateOf("") }
    var snfInput by remember { mutableStateOf("") }
    var rateInput by remember { mutableStateOf("") }
    var bonusInput by remember { mutableStateOf("0") }
    var remarks by remember { mutableStateOf("") }

    var mainTab by remember { mutableStateOf("entry") } // entry | report
    var dayColl by remember { mutableStateOf(JSONObject()) }
    var repFrom by remember { mutableStateOf(isoToday().take(7) + "-01") }
    var repTo by remember { mutableStateOf(isoToday()) }
    var repShift by remember { mutableStateOf("ALL") }
    var repMilkType by remember { mutableStateOf("All") }
    var repMode by remember { mutableStateOf("All") }
    var repRows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var repSummary by remember { mutableStateOf(JSONObject()) }

    var serverBuyers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var items by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var summary by remember { mutableStateOf(JSONObject()) }
    var showBuyerPicker by remember { mutableStateOf(false) }
    var showAddBuyerDlg by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    val buyerOptions = remember(serverBuyers, members) {
        if (serverBuyers.isNotEmpty()) {
            serverBuyers.map { it.optString("mem_code") to it.optString("name") }
        } else {
            members.filter { it.partyType.equals("Buyer", ignoreCase = true) && it.status.equals("Active", ignoreCase = true) }
                .map { it.memCode to it.name }
        }
    }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchDispatch(date = dispDate, shift = shift).onSuccess { root ->
                isLoading = false
                summary = root.optJSONObject("summary") ?: JSONObject()
                root.optJSONObject("day_collection")?.let { dayColl = it }
                val arr = root.optJSONArray("items") ?: JSONArray()
                items = List(arr.length()) { arr.getJSONObject(it) }
                val bArr = root.optJSONArray("buyers") ?: JSONArray()
                serverBuyers = List(bArr.length()) { bArr.getJSONObject(it) }
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Load Failed", it.message ?: "Failed to load dispatches", isError = true)
            }
        }
    }

    fun loadReport() {
        scope.launch {
            isLoading = true
            api.fetchDispatch(dateFrom = repFrom, dateTo = repTo, shift = repShift, milkType = repMilkType, dispatchMode = repMode).onSuccess { root ->
                isLoading = false
                repSummary = root.optJSONObject("summary") ?: JSONObject()
                val arr = root.optJSONArray("items") ?: JSONArray()
                repRows = List(arr.length()) { arr.getJSONObject(it) }
            }.onFailure { isLoading = false }
        }
    }

    fun prefillCollection(which: String) {
        val blk = when (which) {
            "AM" -> dayColl.optJSONObject("am")
            "PM" -> dayColl.optJSONObject("pm")
            else -> dayColl.optJSONObject("total")
        } ?: return
        if (which == "AM" || which == "PM") shift = which
        val rem = blk.optDouble("remaining_ltr", 0.0)
        val qUse = if (rem > 0.0) rem else blk.optDouble("ltr", 0.0)
        if (qUse > 0.0) qtyInput = "%.2f".format(Locale.US, qUse)
        val af = blk.optDouble("avg_fat", 0.0)
        val asn = blk.optDouble("avg_snf", 0.0)
        val ar = blk.optDouble("avg_rate", 0.0)
        if (af > 0.0) fatInput = "%.2f".format(Locale.US, af)
        if (asn > 0.0) snfInput = "%.2f".format(Locale.US, asn)
        if (ar > 0.0 && (rateInput.toDoubleOrNull() ?: 0.0) <= 0.0) rateInput = "%.2f".format(Locale.US, ar)
    }

    LaunchedEffect(dispDate, shift) { load() }
    LaunchedEffect(mainTab, repFrom, repTo, repShift, repMilkType, repMode) {
        if (mainTab == "report") loadReport()
    }
    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    if (showBuyerPicker) {
        AlertDialog(
            onDismissRequest = { showBuyerPicker = false },
            containerColor = Color.White,
            title = { Text("Select Buyer / Dairy / BMC (${buyerOptions.size})", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 15.5.sp) },
            text = {
                if (buyerOptions.isEmpty()) {
                    Text("No Buyers found yet. Tap '+ Add Buyer' to register a Dairy / BMC / Company.", color = AmpsMuted, fontSize = 12.5.sp)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(buyerOptions) { (code, name) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = AmpsDairyGreenSoft),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    buyerCode = code
                                    buyerName = name
                                    showBuyerPicker = false
                                }
                            ) {
                                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("[BUYER] #$code  $name", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBuyerPicker = false; showAddBuyerDlg = true }) { Text("+ Add Buyer", color = AmpsDairyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showBuyerPicker = false }) { Text("Close") } }
        )
    }

    if (showAddBuyerDlg) {
        var nbCode by remember { mutableStateOf("") }
        var nbName by remember { mutableStateOf("") }
        var nbMob by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBuyerDlg = false },
            containerColor = Color.White,
            title = { Text("Add Buyer (Dairy / BMC / Company)", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 15.5.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Saved under Members with role Buyer.", fontSize = 11.5.sp, color = AmpsMuted)
                    OutlinedTextField(value = nbCode, onValueChange = { nbCode = it }, label = { Text("Buyer Code * (e.g. CC-002)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nbName, onValueChange = { nbName = it }, label = { Text("Buyer / Dairy / BMC Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nbMob, onValueChange = { nbMob = it }, label = { Text("Mobile (Optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                    onClick = {
                        if (nbCode.isBlank() || nbName.isBlank()) return@Button
                        showAddBuyerDlg = false
                        busyText = "Saving buyer..."
                        scope.launch {
                            val p = JSONObject()
                                .put("id", 0)
                                .put("mem_code", nbCode.trim())
                                .put("name", nbName.trim())
                                .put("mobile_no", nbMob.trim())
                                .put("party_type", "Buyer")
                                .put("status", "Active")
                                .put("animal_type", "Cow")
                            api.saveMemberJson(p).onSuccess {
                                busyText = null
                                buyerCode = nbCode.trim()
                                buyerName = nbName.trim()
                                vm.refreshCatalogOnly()
                                load()
                                popupMsg = PopupMessage("Buyer Added", "Added Buyer #${nbCode.trim()} (${nbName.trim()}).")
                            }.onFailure {
                                busyText = null
                                popupMsg = PopupMessage("Add Buyer Failed", it.message ?: "Failed", isError = true)
                            }
                        }
                    }
                ) { Text("Save Buyer") }
            },
            dismissButton = { TextButton(onClick = { showAddBuyerDlg = false }) { Text("Cancel") } }
        )
    }

    val qV = qtyInput.toDoubleOrNull() ?: 0.0
    val rV = rateInput.toDoubleOrNull() ?: 0.0
    val bV = bonusInput.toDoubleOrNull() ?: 0.0
    val estTot = (qV * rV) + bV

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Header + Entry/Report Toggle + Live AM/PM Collection Strip (updates for any date!)
        item {
            AmpsDairyCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🚚 Dairy Dispatch / Bulk Sale", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                        Text("Day Collection ($dispDate) & Dispatch Log", fontSize = 11.sp, color = AmpsMuted)
                    }
                    OutlinedButton(onClick = { showAddBuyerDlg = true }) { Text("+ Buyer", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = mainTab == "entry", onClick = { mainTab = "entry" }, label = { Text("🚚 Dispatch Entry", fontSize = 11.sp, fontWeight = FontWeight.Bold) }, modifier = Modifier.weight(1f))
                    FilterChip(selected = mainTab == "report", onClick = { mainTab = "report" }, label = { Text("📊 Log Report", fontSize = 11.sp, fontWeight = FontWeight.Bold) }, modifier = Modifier.weight(1f))
                }
                val amC = dayColl.optJSONObject("am") ?: JSONObject()
                val pmC = dayColl.optJSONObject("pm") ?: JSONObject()
                val totC = dayColl.optJSONObject("total") ?: JSONObject()
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AmpsWarnSoft).clickable { mainTab = "entry"; prefillCollection("AM") }.padding(7.dp)
                    ) {
                        Text("☀ AM COLL", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFB45309))
                        Text("${"%.1f".format(Locale.US, amC.optDouble("ltr"))} L", fontSize = 13.sp, fontWeight = FontWeight.Black, color = AmpsInk)
                        Text("Rem ${"%.1f".format(Locale.US, amC.optDouble("remaining_ltr"))}L", fontSize = 9.sp, color = AmpsMuted)
                    }
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AmpsDairyGreenSoft).clickable { mainTab = "entry"; prefillCollection("PM") }.padding(7.dp)
                    ) {
                        Text("🌙 PM COLL", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen)
                        Text("${"%.1f".format(Locale.US, pmC.optDouble("ltr"))} L", fontSize = 13.sp, fontWeight = FontWeight.Black, color = AmpsInk)
                        Text("Rem ${"%.1f".format(Locale.US, pmC.optDouble("remaining_ltr"))}L", fontSize = 9.sp, color = AmpsMuted)
                    }
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(AmpsInfoSoft).clickable { mainTab = "entry"; prefillCollection("ALL") }.padding(7.dp)
                    ) {
                        Text("🥛 DAY TOT", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsInfo)
                        Text("${"%.1f".format(Locale.US, totC.optDouble("ltr"))} L", fontSize = 13.sp, fontWeight = FontWeight.Black, color = AmpsInk)
                        Text("Tap to fill", fontSize = 9.sp, color = AmpsInfo, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (mainTab == "report") {
            item {
                AmpsDairyCard {
                    Text("📊 Dispatch Log Report Filters", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("today" to "Today", "month" to "Month", "1-10" to "1-10", "11-20" to "11-20", "21-end" to "21-End").forEach { (k, lbl) ->
                            FilterChip(selected = false, onClick = { val (f, t) = computeQuickRange(k); repFrom = f; repTo = t }, label = { Text(lbl, fontSize = 10.5.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = repFrom, onValueChange = { repFrom = it }, label = { Text("From", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = repTo, onValueChange = { repTo = it }, label = { Text("To", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("ALL", "AM", "PM").forEach { s -> FilterChip(selected = repShift == s, onClick = { repShift = s }, label = { Text(s, fontSize = 10.5.sp) }) }
                        listOf("All", "Cow", "Buffalo", "Mixed").forEach { mt -> FilterChip(selected = repMilkType == mt, onClick = { repMilkType = mt }, label = { Text(mt, fontSize = 10.5.sp) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("All", "By Can", "By Tanker", "Custom").forEach { md -> FilterChip(selected = repMode == md, onClick = { repMode = md }, label = { Text(md, fontSize = 10.5.sp) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val txt = buildString {
                                    appendLine(societyName.uppercase(Locale.US).take(48))
                                    appendLine("DAIRY DISPATCH LOG ($repFrom to $repTo)")
                                    appendLine("-".repeat(48))
                                    repRows.forEach { r ->
                                        appendLine("${r.optString("dispatch_date").takeLast(5)} ${r.optString("shift")} | ${r.optString("buyer_name").take(14)} | ${"%.1f".format(Locale.US, r.optDouble("qty_ltr"))}L | Rs.${"%.0f".format(Locale.US, r.optDouble("total_amount"))}")
                                    }
                                    appendLine("-".repeat(48))
                                    appendLine("TOTAL: ${"%.2f".format(Locale.US, repSummary.optDouble("total_ltr"))}L  Rs.${"%.2f".format(Locale.US, repSummary.optDouble("total_amount"))}")
                                }
                                onPrintReceipt("4inch", "Dispatch_$repFrom", txt)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("🖨 4\" Thermal", fontSize = 11.sp) }
                        Button(
                            onClick = {
                                val trs = repRows.joinToString("") { r ->
                                    "<tr><td>${r.optString("dispatch_date")}</td><td>${r.optString("shift")}</td><td>${r.optString("buyer_name")}</td><td>${r.optString("animal_type")}</td><td>${r.optString("dispatch_mode")}</td><td style='text-align:right;'>${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}</td></tr>"
                                }
                                val html = "<html><head><style>body{font-family:Arial,sans-serif;font-size:11px;margin:14px;}h2{color:#005344;margin:0 0 4px;}table{width:100%;border-collapse:collapse;margin-top:8px;}th,td{border:1px solid #cbd5e1;padding:4px 6px;}th{background:#005344;color:#fff;text-align:left;}</style></head><body>" +
                                    "<h2>$societyName — Dairy Dispatch Log Report</h2>" +
                                    "<div>Period: $repFrom to $repTo | Total: ${"%.2f".format(Locale.US, repSummary.optDouble("total_ltr"))} L | Amount: ₹${"%.2f".format(Locale.US, repSummary.optDouble("total_amount"))}</div>" +
                                    "<table><thead><tr><th>Date</th><th>S</th><th>Buyer</th><th>Type</th><th>Mode</th><th>Qty L</th><th>Amount</th></tr></thead><tbody>$trs</tbody></table></body></html>"
                                onPrintHtmlA4("Dispatch_Log_$repFrom", html)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                            modifier = Modifier.weight(1f)
                        ) { Text("📄 A4 PDF", fontSize = 11.sp) }
                    }
                }
            }
            item {
                AmpsRefreshBar(isLoading)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AmpsAnimatedKpiCard("COUNT", "${repSummary.optInt("count")}", AmpsInk, Modifier.weight(0.8f), compact = true)
                    AmpsAnimatedKpiCard("QTY (L)", "%.2f".format(Locale.US, repSummary.optDouble("total_ltr")), AmpsDairyGreen, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("AMOUNT", "₹%.0f".format(Locale.US, repSummary.optDouble("total_amount")), AmpsDairyGreenLight, Modifier.weight(1.2f), compact = true)
                }
            }
            items(repRows, key = { "drp_${it.optInt("id", 0)}" }) { r ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${r.optString("dispatch_date")} (${r.optString("shift")}) · ${r.optString("buyer_name")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                            Text("${r.optString("animal_type")} · ${r.optString("dispatch_mode")} · ${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))}L · F:${r.optDouble("fat")} S:${r.optDouble("snf")}", fontSize = 11.sp, color = AmpsMuted)
                        }
                        Text("₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 13.5.sp)
                    }
                }
            }
        } else {
        item {
            AmpsDairyCard {

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = dispDate, onValueChange = { dispDate = it }, label = { Text("Date", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1.2f))
                    FilterChip(selected = shift == "AM", onClick = { shift = "AM" }, label = { Text("AM", fontSize = 11.sp) })
                    FilterChip(selected = shift == "PM", onClick = { shift = "PM" }, label = { Text("PM", fontSize = 11.sp) })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = buyerName, onValueChange = { buyerName = it; buyerCode = "" }, label = { Text("Buyer / Dairy / BMC *") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { showBuyerPicker = true }, modifier = Modifier.height(50.dp)) { Text("Pick", fontWeight = FontWeight.Bold) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Dairy / Union", "BMC", "Company", "Custom").forEach { bt ->
                        FilterChip(selected = buyerType == bt, onClick = { buyerType = bt }, label = { Text(bt, fontSize = 10.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                        FilterChip(selected = animalType == a, onClick = { animalType = a }, label = { Text(a, fontSize = 10.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("By Can", "By Tanker", "Custom").forEach { m ->
                        FilterChip(selected = dispMode == m, onClick = { dispMode = m }, label = { Text(m, fontSize = 10.5.sp) })
                    }
                }
                OutlinedTextField(value = containerInfo, onValueChange = { containerInfo = it }, label = { Text("Can Count / Tanker No / Custom Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = qtyInput, onValueChange = { qtyInput = it }, label = { Text("Qty (Ltr) *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = fatInput, onValueChange = { fatInput = it }, label = { Text("FAT %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(0.9f))
                    OutlinedTextField(value = snfInput, onValueChange = { snfInput = it }, label = { Text("SNF %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(0.9f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = rateInput, onValueChange = { rateInput = it }, label = { Text("Rate ₹/L (0=Auto)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bonusInput, onValueChange = { bonusInput = it }, label = { Text("Bonus ₹") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(0.8f))
                }
                OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Comments / Remarks") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AmpsDairyGreenSoft).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Estimated Total", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 12.5.sp)
                    Text("₹%.2f".format(Locale.US, estTot), fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 17.sp)
                }

                AmpsPrimaryButton(
                    text = "Save Milk Dispatch",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (buyerName.isBlank() || qV <= 0.0) {
                            popupMsg = PopupMessage("Required Fields", "Enter Buyer name and Qty (Ltr) > 0.", isError = true)
                            return@AmpsPrimaryButton
                        }
                        busyText = "Saving dispatch..."
                        scope.launch {
                            val body = JSONObject()
                                .put("action", "save")
                                .put("dispatch_date", dispDate)
                                .put("shift", shift)
                                .put("buyer_code", buyerCode)
                                .put("buyer_name", buyerName.trim())
                                .put("buyer_type", buyerType)
                                .put("animal_type", animalType)
                                .put("dispatch_mode", dispMode)
                                .put("container_info", containerInfo.trim())
                                .put("qty_ltr", qV)
                                .put("fat", fatInput.toDoubleOrNull() ?: 0.0)
                                .put("snf", snfInput.toDoubleOrNull() ?: 0.0)
                                .put("rate_per_ltr", rV)
                                .put("bonus_amt", bV)
                                .put("remarks", remarks.trim())
                            api.postDispatch(body).onSuccess { j ->
                                busyText = null
                                qtyInput = ""; fatInput = ""; snfInput = ""; rateInput = ""; bonusInput = "0"; containerInfo = ""; remarks = ""
                                popupMsg = PopupMessage("Dispatch Saved", j.optString("message", "Saved."))
                                load()
                            }.onFailure {
                                busyText = null
                                popupMsg = PopupMessage("Save Failed", it.message ?: "Failed", isError = true)
                            }
                        }
                    }
                )
            }
        }

        item {
            AmpsRefreshBar(isLoading)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Shift Dispatch Log (${summary.optInt("count", items.size)})", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                Text("${"%.2f".format(Locale.US, summary.optDouble("total_ltr", 0.0))} L · ₹${"%.2f".format(Locale.US, summary.optDouble("total_amount", 0.0))}", fontWeight = FontWeight.Bold, color = AmpsDairyGreenLight, fontSize = 12.sp)
            }
        }

        if (items.isEmpty() && !isLoading) {
            item {
                AmpsDairyCard { Text("No dispatches recorded for $dispDate ($shift).", color = AmpsMuted, fontSize = 12.5.sp) }
            }
        }
        items(items, key = { "dsp_${it.optInt("id", 0)}" }) { r ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r.optString("buyer_name"), fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                        Text("₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 14.sp)
                    }
                    Text(
                        "${r.optString("dispatch_mode")} · ${r.optString("animal_type")} · ${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))} L · F:${r.optDouble("fat")} S:${r.optDouble("snf")} · ₹${"%.2f".format(Locale.US, r.optDouble("rate_per_ltr"))}/L",
                        fontSize = 11.5.sp, color = AmpsMuted
                    )
                    if (r.optString("container_info").isNotBlank()) {
                        Text("Transport: ${r.optString("container_info")}", fontSize = 11.sp, color = AmpsDairyGreenLight)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            scope.launch {
                                busyText = "Deleting..."
                                api.postDispatch(JSONObject().put("action", "delete").put("id", r.optInt("id"))).onSuccess {
                                    busyText = null; load()
                                }.onFailure { busyText = null; popupMsg = PopupMessage("Delete Failed", it.message ?: "Failed", isError = true) }
                            }
                        }) { Text("Delete", color = AmpsDanger, fontSize = 11.5.sp) }
                    }
                }
            }
        }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// ==============================================================================
// 2. NATIVE MILK & PRODUCT SALES SCREEN (Excludes Cattle Feed)
// ==============================================================================
@Composable
fun NativeProductSalesScreen(
    members: List<CachedMemberEntity>,
    societyName: String,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit,
    onOpenReport: () -> Unit = {},
    onOpenStock: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    var saleDate by remember { mutableStateOf(isoToday()) }
    var shift by remember { mutableStateOf(defaultShiftNow()) }
    var memCode by remember { mutableStateOf("") }
    var partyName by remember { mutableStateOf("Walk-in Customer") }
    var selectedItem by remember { mutableStateOf("Cow Milk") }
    var customItem by remember { mutableStateOf("") }
    var qtyInput by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("Ltr") }
    var rateInput by remember { mutableStateOf("50") }
    val cart = remember { mutableStateListOf<JSONObject>() }

    var products by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var summary by remember { mutableStateOf(JSONObject()) }
    var showMemberPicker by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchProductSales(date = saleDate, shift = shift).onSuccess { root ->
                isLoading = false
                summary = root.optJSONObject("summary") ?: JSONObject()
                val arr = root.optJSONArray("items") ?: JSONArray()
                rows = List(arr.length()) { arr.getJSONObject(it) }
                val pArr = root.optJSONArray("products") ?: JSONArray()
                products = List(pArr.length()) { pArr.getJSONObject(it) }
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Load Failed", it.message ?: "Failed", isError = true)
            }
        }
    }

    LaunchedEffect(saleDate, shift) { load() }
    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    fun printThermalSale(width: String, party: String, dt: String, item: String, q: Double, u: String, r: Double, tot: Double) {
        val cols = if (width == "2inch") 32 else 48
        val sep = "-".repeat(cols)
        val txt = buildString {
            appendLine(societyName.ifBlank { "AMPS-SM DAIRY" }.uppercase(Locale.US).take(cols))
            appendLine("PRODUCT SALE RECEIPT ($width)")
            appendLine(sep)
            appendLine("DATE : $dt ($shift)")
            appendLine("PARTY: ${party.take(cols - 7)}")
            appendLine(sep)
            appendLine("$item  ${"%.2f".format(Locale.US, q)} $u x Rs.${"%.2f".format(Locale.US, r)}")
            appendLine(sep)
            appendLine("NET TOTAL : Rs.${"%.2f".format(Locale.US, tot)}")
            appendLine(sep)
        }
        onPrintReceipt(width, "Sale_$party", txt)
    }

    if (showMemberPicker) {
        var q by remember { mutableStateOf("") }
        val filtered = remember(q, members) {
            val lq = q.trim().lowercase(Locale.US)
            if (lq.isEmpty()) members.take(60)
            else members.filter { it.memCode.lowercase(Locale.US).contains(lq) || it.name.lowercase(Locale.US).contains(lq) || it.mobileNo.contains(lq) }.take(60)
        }
        AlertDialog(
            onDismissRequest = { showMemberPicker = false },
            containerColor = Color.White,
            title = { Text("Select Customer / Member", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 15.5.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Search code, name or mobile") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AmpsDairyGreenSoft),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable {
                            memCode = ""; partyName = "Walk-in Customer"; showMemberPicker = false
                        }
                    ) {
                        Text("🚶 Walk-in Customer (No member code)", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 12.5.sp, modifier = Modifier.padding(10.dp))
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(filtered) { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                                    memCode = m.memCode; partyName = m.name; showMemberPicker = false
                                }.padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("#${m.memCode}  ${m.name}", fontWeight = FontWeight.SemiBold, color = AmpsInk, fontSize = 12.5.sp)
                                Text(m.partyType, color = AmpsMuted, fontSize = 10.5.sp)
                            }
                            HorizontalDivider(color = AmpsBorderSoft)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMemberPicker = false }) { Text("Close") } }
        )
    }

    val baseItems = listOf("Cow Milk", "Buffalo Milk", "Ghee", "Paneer", "Curd", "Mawa", "Butter", "Cream", "Buttermilk", "Other")
    val qV = qtyInput.toDoubleOrNull() ?: 0.0
    val rV = rateInput.toDoubleOrNull() ?: 0.0

    fun saveSale(quickPay: Boolean) {
        val effItem = if (selectedItem == "Other") customItem.trim() else selectedItem
        val listToSend = cart.toMutableList()
        if (qV > 0.0 && effItem.isNotBlank()) {
            listToSend.add(JSONObject().put("item_name", effItem).put("qty", qV).put("unit", unit).put("rate", rV))
        }
        if (listToSend.isEmpty()) {
            popupMsg = PopupMessage("Enter Qty", "Enter Quantity > 0 or add an item to cart.", isError = true)
            return
        }
        busyText = if (quickPay) "Saving & marking Paid..." else "Saving sale..."
        scope.launch {
            val arr = JSONArray().apply { listToSend.forEach { put(it) } }
            val body = JSONObject()
                .put("action", "save")
                .put("sale_date", saleDate)
                .put("shift", shift)
                .put("mem_code", memCode)
                .put("party_name", partyName.trim().ifBlank { "Walk-in Customer" })
                .put("quick_pay", quickPay)
                .put("items", arr)
            api.postProductSales(body).onSuccess { j ->
                busyText = null
                cart.clear()
                qtyInput = ""
                popupMsg = PopupMessage("Sale Saved", j.optString("message", "Saved."))
                load()
            }.onFailure {
                busyText = null
                popupMsg = PopupMessage("Save Failed", it.message ?: "Failed", isError = true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            AmpsDairyCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🛍 Milk & Product Sales", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                        Text("Dairy products only (separate from Cattle Feed)", fontSize = 11.sp, color = AmpsMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onOpenReport) { Text("Report", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                        TextButton(onClick = onOpenStock) { Text("Stock", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsWarn) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = saleDate, onValueChange = { saleDate = it }, label = { Text("Date", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1.2f))
                    FilterChip(selected = shift == "AM", onClick = { shift = "AM" }, label = { Text("AM", fontSize = 11.sp) })
                    FilterChip(selected = shift == "PM", onClick = { shift = "PM" }, label = { Text("PM", fontSize = 11.sp) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = partyName, onValueChange = { partyName = it; memCode = "" }, label = { Text("Customer / Walk-in") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { showMemberPicker = true }, modifier = Modifier.height(50.dp)) { Text("Pick", fontWeight = FontWeight.Bold) }
                }

                Text("Select Dairy Item", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    baseItems.forEach { itName ->
                        FilterChip(
                            selected = selectedItem == itName,
                            onClick = {
                                selectedItem = itName
                                unit = if (itName in listOf("Ghee", "Paneer", "Curd", "Mawa", "Butter", "Cream")) "Kg" else "Ltr"
                                products.firstOrNull { it.optString("product_name").equals(itName, true) }?.let { p ->
                                    if (p.optDouble("default_rate", 0.0) > 0) rateInput = "%.2f".format(Locale.US, p.optDouble("default_rate"))
                                    if (p.optString("unit").isNotBlank()) unit = p.optString("unit")
                                }
                            },
                            label = { Text(itName, fontSize = 10.5.sp) }
                        )
                    }
                    products.filter { p -> baseItems.none { it.equals(p.optString("product_name"), true) } }.forEach { p ->
                        val pn = p.optString("product_name")
                        FilterChip(
                            selected = selectedItem == pn,
                            onClick = {
                                selectedItem = pn
                                if (p.optDouble("default_rate", 0.0) > 0) rateInput = "%.2f".format(Locale.US, p.optDouble("default_rate"))
                                if (p.optString("unit").isNotBlank()) unit = p.optString("unit")
                            },
                            label = { Text("$pn (${"%.0f".format(Locale.US, p.optDouble("stock_qty"))})", fontSize = 10.5.sp) }
                        )
                    }
                }
                if (selectedItem == "Other") {
                    OutlinedTextField(value = customItem, onValueChange = { customItem = it }, label = { Text("Custom Dairy Item Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = qtyInput, onValueChange = { qtyInput = it }, label = { Text("Qty *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    OutlinedTextField(value = rateInput, onValueChange = { rateInput = it }, label = { Text("Rate ₹") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }

                if (cart.isNotEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = AmpsDairyGreenSoft), shape = RoundedCornerShape(10.dp)) {
                        Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Cart (${cart.size} item(s))", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 11.5.sp)
                            cart.forEachIndexed { idx, c ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${c.optString("item_name")} · ${c.optDouble("qty")} ${c.optString("unit")} × ₹${c.optDouble("rate")}", fontSize = 11.sp, color = AmpsInk)
                                    Text("×", color = AmpsDanger, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { cart.removeAt(idx) }.padding(horizontal = 6.dp))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AmpsDairyGreenSoft).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total Payable", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 12.5.sp)
                    val cartSum = cart.sumOf { it.optDouble("qty") * it.optDouble("rate") }
                    Text("₹%.2f".format(Locale.US, cartSum + (qV * rV)), fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 17.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val effItem = if (selectedItem == "Other") customItem.trim() else selectedItem
                            if (effItem.isNotBlank() && qV > 0.0) {
                                cart.add(JSONObject().put("item_name", effItem).put("qty", qV).put("unit", unit).put("rate", rV))
                                qtyInput = ""
                            }
                        },
                        modifier = Modifier.weight(0.85f).height(46.dp)
                    ) { Text("+ Cart", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { saveSale(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.1f).height(46.dp)
                    ) { Text("Save Sale", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { saveSale(true) },
                        border = BorderStroke(1.2.dp, AmpsDairyGreen),
                        modifier = Modifier.weight(0.95f).height(46.dp)
                    ) { Text("💵 Paid", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                }
            }
        }

        item {
            AmpsRefreshBar(isLoading)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Recent Sales (${summary.optInt("receipts", rows.size)})", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                Text("₹${"%.2f".format(Locale.US, summary.optDouble("total_amount", 0.0))}", fontWeight = FontWeight.Bold, color = AmpsDairyGreenLight, fontSize = 13.sp)
            }
        }
        items(rows, key = { "ps_${it.optInt("id", 0)}" }) { x ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${x.optString("party_name")} [${x.optString("payment_status")}]", fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("₹${"%.2f".format(Locale.US, x.optDouble("total_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 14.sp)
                    }
                    Text("${x.optString("item_name")} · ${"%.2f".format(Locale.US, x.optDouble("qty"))} ${x.optString("unit")} × ₹${"%.2f".format(Locale.US, x.optDouble("rate"))}", fontSize = 11.5.sp, color = AmpsMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (!x.optString("payment_status").equals("Paid", true)) {
                            TextButton(onClick = {
                                scope.launch {
                                    api.postProductSales(JSONObject().put("action", "pay").put("id", x.optInt("id"))).onSuccess { load() }
                                }
                            }) { Text("✓ Pay", fontSize = 11.sp, color = AmpsDairyGreen, fontWeight = FontWeight.Bold) }
                        }
                        TextButton(onClick = {
                            printThermalSale("2inch", x.optString("party_name"), x.optString("sale_date"), x.optString("item_name"), x.optDouble("qty"), x.optString("unit"), x.optDouble("rate"), x.optDouble("total_amount"))
                        }) { Text("🖨 2\"", fontSize = 11.sp, color = AmpsInk) }
                        TextButton(onClick = {
                            printThermalSale("4inch", x.optString("party_name"), x.optString("sale_date"), x.optString("item_name"), x.optDouble("qty"), x.optString("unit"), x.optDouble("rate"), x.optDouble("total_amount"))
                        }) { Text("🖨 4\"", fontSize = 11.sp, color = AmpsInk) }
                        TextButton(onClick = {
                            scope.launch {
                                api.postProductSales(JSONObject().put("action", "delete").put("id", x.optInt("id"))).onSuccess { load() }
                            }
                        }) { Text("Del", fontSize = 11.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// ==============================================================================
// 3. NATIVE PRODUCT SALES REPORT SCREEN (2" / 4" Thermal & A4 PDF)
// ==============================================================================
@Composable
fun NativeProductSalesReportScreen(
    societyName: String,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit,
    onPrintHtmlA4: (title: String, html: String) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("sell") } // sell | payment
    var dateFrom by remember { mutableStateOf(isoToday()) }
    var dateTo by remember { mutableStateOf(isoToday()) }
    var shift by remember { mutableStateOf("ALL") }
    var itemFlt by remember { mutableStateOf("All") }
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var summary by remember { mutableStateOf(JSONObject()) }
    var isLoading by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchProductSales(dateFrom = dateFrom, dateTo = dateTo, shift = shift, item = itemFlt).onSuccess { root ->
                isLoading = false
                summary = root.optJSONObject("summary") ?: JSONObject()
                val arr = root.optJSONArray("items") ?: JSONArray()
                rows = List(arr.length()) { arr.getJSONObject(it) }
            }.onFailure { isLoading = false }
        }
    }
    LaunchedEffect(dateFrom, dateTo, shift, itemFlt) { load() }

    fun printThermal(width: String) {
        val cols = if (width == "2inch") 32 else 48
        val sep = "-".repeat(cols)
        val txt = buildString {
            appendLine(societyName.ifBlank { "AMPS-SM DAIRY" }.uppercase(Locale.US).take(cols))
            appendLine("PRODUCT SALES REPORT ($dateFrom..$dateTo)")
            appendLine(sep)
            rows.forEach { r ->
                appendLine("${r.optString("party_name").take(14)} | ${r.optString("item_name").take(10)} | ${"%.1f".format(Locale.US, r.optDouble("qty"))} | Rs.${"%.0f".format(Locale.US, r.optDouble("total_amount"))}")
            }
            appendLine(sep)
            appendLine("TOTAL: Rs.${"%.2f".format(Locale.US, summary.optDouble("total_amount"))}  PAID: Rs.${"%.2f".format(Locale.US, summary.optDouble("total_paid"))}")
            appendLine(sep)
        }
        onPrintReceipt(width, "ProductSales_$dateFrom", txt)
    }

    fun printA4() {
        val trs = rows.joinToString("") { r ->
            "<tr><td>${r.optString("sale_date")}</td><td>${r.optString("party_name")}</td><td>${r.optString("item_name")}</td><td style='text-align:right;'>${"%.2f".format(Locale.US, r.optDouble("qty"))} ${r.optString("unit")}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("paid_amount"))}</td><td>${r.optString("payment_status")}</td></tr>"
        }
        val html = "<html><head><style>body{font-family:Arial,sans-serif;font-size:11px;margin:14px;}h2{color:#005344;margin:0 0 4px;}table{width:100%;border-collapse:collapse;margin-top:8px;}th,td{border:1px solid #cbd5e1;padding:4px 6px;}th{background:#005344;color:#fff;text-align:left;}</style></head><body>" +
            "<h2>${societyName.ifBlank { "AMPS-SM DAIRY" }} — Product Sales Report</h2>" +
            "<div>Period: $dateFrom to $dateTo | Shift: $shift | Receipts: ${summary.optInt("receipts")} | Total: ₹${"%.2f".format(Locale.US, summary.optDouble("total_amount"))}</div>" +
            "<table><thead><tr><th>Date</th><th>Party</th><th>Item</th><th>Qty</th><th>Total</th><th>Paid</th><th>Status</th></tr></thead><tbody>$trs</tbody></table></body></html>"
        onPrintHtmlA4("Product_Sales_$dateFrom", html)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            AmpsDairyCard {
                Text("📊 Product Sales Report", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = mode == "sell", onClick = { mode = "sell" }, label = { Text("Sell Report", fontSize = 11.5.sp) }, modifier = Modifier.weight(1f))
                    FilterChip(selected = mode == "payment", onClick = { mode = "payment" }, label = { Text("Payment Report", fontSize = 11.5.sp) }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("today" to "Today", "month" to "Month", "1-10" to "1-10", "11-20" to "11-20", "21-end" to "21-End").forEach { (k, lbl) ->
                        FilterChip(selected = false, onClick = { val (f, t) = computeQuickRange(k); dateFrom = f; dateTo = t }, label = { Text(lbl, fontSize = 10.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("ALL", "AM", "PM").forEach { s -> FilterChip(selected = shift == s, onClick = { shift = s }, label = { Text(s, fontSize = 10.5.sp) }) }
                    listOf("All", "Cow Milk", "Buffalo Milk", "Ghee", "Paneer", "Curd").forEach { itN ->
                        FilterChip(selected = itemFlt == itN, onClick = { itemFlt = itN }, label = { Text(itN, fontSize = 10.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { printThermal("2inch") }, modifier = Modifier.weight(1f)) { Text("🖨 2\"", fontSize = 11.sp) }
                    OutlinedButton(onClick = { printThermal("4inch") }, modifier = Modifier.weight(1f)) { Text("🖨 4\"", fontSize = 11.sp) }
                    Button(onClick = { printA4() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.weight(1.1f)) { Text("📄 A4 PDF", fontSize = 11.sp) }
                }
            }
        }
        item {
            AmpsRefreshBar(isLoading)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                AmpsAnimatedKpiCard("RECEIPTS", "${summary.optInt("receipts")}", AmpsDairyGreen, Modifier.weight(1f), compact = true)
                AmpsAnimatedKpiCard("TOTAL QTY", "%.2f".format(Locale.US, summary.optDouble("total_qty")), AmpsInfo, Modifier.weight(1f), compact = true)
                AmpsAnimatedKpiCard("AMOUNT", "₹%.0f".format(Locale.US, summary.optDouble("total_amount")), AmpsDairyGreenLight, Modifier.weight(1.15f), compact = true)
            }
        }
        items(rows, key = { "psr_${it.optInt("id", 0)}" }) { r ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${r.optString("party_name")} · ${r.optString("item_name")}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                        Text("${r.optString("sale_date")} (${r.optString("shift")}) · ${"%.2f".format(Locale.US, r.optDouble("qty"))} ${r.optString("unit")} · ${r.optString("payment_status")}", fontSize = 11.sp, color = AmpsMuted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 13.5.sp)
                        if (mode == "payment") {
                            Text("Paid ₹${"%.0f".format(Locale.US, r.optDouble("paid_amount"))}", fontSize = 10.sp, color = AmpsDairyGreenLight)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// ==============================================================================
// 4. NATIVE PRODUCT STOCK MANAGEMENT SCREEN (Product Stock Only — No Farmer Deduction)
// ==============================================================================
@Composable
fun NativeProductStockScreen() {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf("overview") } // overview | inout | add | ledger
    var products by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var ledger by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var summary by remember { mutableStateOf(JSONObject()) }
    var search by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    // Add product state
    var npName by remember { mutableStateOf("") }
    var npUnit by remember { mutableStateOf("Ltr") }
    var npRate by remember { mutableStateOf("") }
    var npStk by remember { mutableStateOf("0") }
    var npLow by remember { mutableStateOf("5") }

    // Stock In/Out state
    var txProdId by remember { mutableIntStateOf(0) }
    var txProdName by remember { mutableStateOf("") }
    var txType by remember { mutableStateOf("IN") }
    var txQty by remember { mutableStateOf("") }
    var txRem by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchProductStock().onSuccess { root ->
                isLoading = false
                summary = root.optJSONObject("summary") ?: JSONObject()
                val pArr = root.optJSONArray("products") ?: JSONArray()
                products = List(pArr.length()) { pArr.getJSONObject(it) }
                val lArr = root.optJSONArray("ledger") ?: JSONArray()
                ledger = List(lArr.length()) { lArr.getJSONObject(it) }
                if (txProdId == 0 && products.isNotEmpty()) {
                    txProdId = products.first().optInt("id")
                    txProdName = products.first().optString("product_name")
                }
            }.onFailure { isLoading = false }
        }
    }
    LaunchedEffect(Unit) { load() }
    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            AmpsDairyCard {
                Text("📦 Product Stock Management", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                Text("Dairy product inventory & movement ledger", fontSize = 11.sp, color = AmpsMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("overview" to "Overview", "inout" to "Stock In/Out", "add" to "+ Add Product", "ledger" to "Ledger").forEach { (k, lbl) ->
                        FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text(lbl, fontSize = 11.sp) })
                    }
                }
            }
        }
        item {
            AmpsRefreshBar(isLoading)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                AmpsAnimatedKpiCard("VALUATION", "₹%.0f".format(Locale.US, summary.optDouble("total_valuation")), AmpsDairyGreen, Modifier.weight(1.2f), compact = true)
                AmpsAnimatedKpiCard("ITEMS", "${summary.optInt("total_items")}", AmpsInk, Modifier.weight(0.8f), compact = true)
                AmpsAnimatedKpiCard("LOW", "${summary.optInt("low_stock")}", AmpsWarn, Modifier.weight(0.75f), compact = true)
                AmpsAnimatedKpiCard("OUT", "${summary.optInt("out_of_stock")}", AmpsDanger, Modifier.weight(0.75f), compact = true)
            }
        }

        when (tab) {
            "overview" -> {
                item {
                    OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search dairy products...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                val filtered = products.filter { search.isBlank() || it.optString("product_name").contains(search, true) }
                if (filtered.isEmpty() && !isLoading) {
                    item { AmpsDairyCard { Text("No dairy products yet. Tap '+ Add Product' to add inventory items.", color = AmpsMuted, fontSize = 12.5.sp) } }
                }
                items(filtered, key = { "dp_${it.optInt("id", 0)}" }) { p ->
                    val stk = p.optDouble("stock_qty", 0.0)
                    val low = p.optDouble("low_stock_alert", 5.0)
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(11.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.optString("product_name"), fontWeight = FontWeight.Bold, color = AmpsInk, fontSize = 13.5.sp)
                                Text("Rate ₹${"%.2f".format(Locale.US, p.optDouble("default_rate"))}/${p.optString("unit")} · Val ₹${"%.0f".format(Locale.US, p.optDouble("stock_value"))}", fontSize = 11.sp, color = AmpsMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${"%.1f".format(Locale.US, stk)} ${p.optString("unit")}",
                                    fontWeight = FontWeight.Black,
                                    color = if (stk <= 0.0) AmpsDanger else if (stk <= low) AmpsWarn else AmpsDairyGreen,
                                    fontSize = 14.sp
                                )
                                Row {
                                    TextButton(onClick = { txProdId = p.optInt("id"); txProdName = p.optString("product_name"); txType = "IN"; tab = "inout" }) { Text("+In", fontSize = 11.sp, color = AmpsDairyGreen) }
                                    TextButton(onClick = { txProdId = p.optInt("id"); txProdName = p.optString("product_name"); txType = "OUT"; tab = "inout" }) { Text("-Out", fontSize = 11.sp, color = AmpsDanger) }
                                }
                            }
                        }
                    }
                }
            }
            "inout" -> {
                item {
                    AmpsDairyCard {
                        Text("Record Stock IN / OUT", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            products.forEach { p ->
                                FilterChip(
                                    selected = txProdId == p.optInt("id"),
                                    onClick = { txProdId = p.optInt("id"); txProdName = p.optString("product_name") },
                                    label = { Text(p.optString("product_name"), fontSize = 11.sp) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = txType == "IN", onClick = { txType = "IN" }, label = { Text("Stock IN (+)") })
                            FilterChip(selected = txType == "OUT", onClick = { txType = "OUT" }, label = { Text("Stock OUT (-)") })
                        }
                        OutlinedTextField(value = txQty, onValueChange = { txQty = it }, label = { Text("Quantity *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = txRem, onValueChange = { txRem = it }, label = { Text("Remarks / Batch Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AmpsPrimaryButton(
                            text = "Save Stock $txType (${txProdName.ifBlank { "Select Product" }})",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val q = txQty.toDoubleOrNull() ?: 0.0
                                if (txProdId <= 0 || q <= 0.0) {
                                    popupMsg = PopupMessage("Invalid Input", "Select a product and enter Qty > 0.", isError = true)
                                    return@AmpsPrimaryButton
                                }
                                busyText = "Updating stock..."
                                scope.launch {
                                    val body = JSONObject().put("action", "txn").put("product_id", txProdId).put("txn_type", txType).put("qty", q).put("remarks", txRem.trim())
                                    api.postProductStock(body).onSuccess { j ->
                                        busyText = null; txQty = ""; txRem = ""; tab = "overview"
                                        popupMsg = PopupMessage("Stock Updated", j.optString("message", "Done."))
                                        load()
                                    }.onFailure { busyText = null; popupMsg = PopupMessage("Failed", it.message ?: "Error", isError = true) }
                                }
                            }
                        )
                    }
                }
            }
            "add" -> {
                item {
                    AmpsDairyCard {
                        Text("Add / Update Dairy Product", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 14.sp)
                        OutlinedTextField(value = npName, onValueChange = { npName = it }, label = { Text("Product Name * (e.g. Pure Cow Ghee)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = npUnit, onValueChange = { npUnit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(0.8f))
                            OutlinedTextField(value = npRate, onValueChange = { npRate = it }, label = { Text("Sell Rate ₹") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = npStk, onValueChange = { npStk = it }, label = { Text("Opening Stock") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = npLow, onValueChange = { npLow = it }, label = { Text("Low Alert") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        AmpsPrimaryButton(
                            text = "Save Dairy Product",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (npName.isBlank()) return@AmpsPrimaryButton
                                busyText = "Saving product..."
                                scope.launch {
                                    val body = JSONObject()
                                        .put("action", "save_product")
                                        .put("product_name", npName.trim())
                                        .put("unit", npUnit.trim().ifBlank { "Ltr" })
                                        .put("default_rate", npRate.toDoubleOrNull() ?: 0.0)
                                        .put("stock_qty", npStk.toDoubleOrNull() ?: 0.0)
                                        .put("low_stock_alert", npLow.toDoubleOrNull() ?: 5.0)
                                    api.postProductStock(body).onSuccess { j ->
                                        busyText = null; npName = ""; npRate = ""; npStk = "0"; tab = "overview"
                                        popupMsg = PopupMessage("Product Saved", j.optString("message", "Saved."))
                                        load()
                                    }.onFailure { busyText = null; popupMsg = PopupMessage("Failed", it.message ?: "Error", isError = true) }
                                }
                            }
                        )
                    }
                }
            }
            "ledger" -> {
                items(ledger, key = { "sl_${it.optInt("id", 0)}" }) { t ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${t.optString("product_name")} [${t.optString("txn_type")}]", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                Text("${t.optString("txn_date")} · ${t.optString("remarks")}", fontSize = 11.sp, color = AmpsMuted)
                            }
                            Text("${"%.2f".format(Locale.US, t.optDouble("qty"))} ${t.optString("unit")}", fontWeight = FontWeight.Bold, color = if (t.optString("txn_type") == "IN") AmpsDairyGreen else AmpsDanger, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

// ==============================================================================
// 5. NATIVE MILK PROFIT & LOSS ANALYTICS SCREEN
// ==============================================================================
@Composable
fun NativeProfitLossScreen(
    societyName: String,
    onPrintReceipt: (widthMode: String, title: String, text: String) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    var dateFrom by remember { mutableStateOf(isoToday()) }
    var dateTo by remember { mutableStateOf(isoToday()) }
    var shift by remember { mutableStateOf("ALL") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchProfitLoss(dateFrom, dateTo, shift).onSuccess {
                isLoading = false; data = it
            }.onFailure { isLoading = false }
        }
    }
    LaunchedEffect(dateFrom, dateTo, shift) { load() }

    val tr = data?.optJSONObject("trading") ?: JSONObject()
    val ac = data?.optJSONObject("accounts") ?: JSONObject()
    val dc = data?.optJSONObject("dispatch_cmp") ?: JSONObject()
    val lc = data?.optJSONObject("local_cmp") ?: JSONObject()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            AmpsDairyCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("📈 Milk Profit & Loss", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                        Text("Procurement vs Dispatch + Local Sales + Expenses", fontSize = 11.sp, color = AmpsMuted)
                    }
                    OutlinedButton(onClick = {
                        val txt = "${societyName.ifBlank { "AMPS-SM DAIRY" }}\nMILK PROFIT & LOSS ($dateFrom..$dateTo)\n--------------------------------\nBuy : ${tr.optDouble("buy_ltr")}L  Rs.${"%.2f".format(Locale.US, tr.optDouble("buy_amt"))}\nDisp: ${dc.optDouble("disp_ltr")}L  Rs.${"%.2f".format(Locale.US, dc.optDouble("disp_amt"))}\nSale: ${lc.optDouble("loc_ltr")}L  Rs.${"%.2f".format(Locale.US, lc.optDouble("loc_amt"))}\n--------------------------------\nNET TRADING P&L: Rs.${"%.2f".format(Locale.US, tr.optDouble("net_pl"))}\nOVERALL NET    : Rs.${"%.2f".format(Locale.US, ac.optDouble("overall_net"))}\n--------------------------------"
                        onPrintReceipt("2inch", "ProfitLoss_$dateFrom", txt)
                    }) { Text("🖨 Print", fontSize = 11.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("today" to "Today", "month" to "Month", "1-10" to "1-10", "11-20" to "11-20", "21-end" to "21-End").forEach { (k, lbl) ->
                        FilterChip(selected = false, onClick = { val (f, t) = computeQuickRange(k); dateFrom = f; dateTo = t }, label = { Text(lbl, fontSize = 10.5.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "AM", "PM").forEach { s -> FilterChip(selected = shift == s, onClick = { shift = s }, label = { Text(s, fontSize = 11.sp) }) }
                }
            }
        }
        item { AmpsRefreshBar(isLoading) }

        val netPl = tr.optDouble("net_pl", 0.0)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = if (netPl >= 0) AmpsDairyGreenSoft else AmpsDangerSoft),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.2.dp, if (netPl >= 0) AmpsDairyGreenLight else AmpsDanger),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("NET MILK TRADING P&L", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen)
                    Text("${if (netPl >= 0) "+" else ""}₹${"%.2f".format(Locale.US, netPl)}", fontSize = 26.sp, fontWeight = FontWeight.Black, color = if (netPl >= 0) AmpsDairyGreen else AmpsDanger)
                    Text("Margin: ${tr.optDouble("margin_pct")}% · Net/Ltr: ₹${"%.2f".format(Locale.US, tr.optDouble("net_per_ltr"))}", fontSize = 12.sp, color = AmpsInk, fontWeight = FontWeight.SemiBold)
                    Text("Vol Diff (Sold - Bought): ${"%.2f".format(Locale.US, tr.optDouble("vol_diff"))} Ltr (${tr.optDouble("vol_diff_pct")}%)", fontSize = 11.5.sp, color = AmpsMuted)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, AmpsBorder), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("AVG RATES & SHORTAGES", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsMuted)
                        Text("Buy: ₹${"%.2f".format(Locale.US, tr.optDouble("avg_buy_rate"))}/L (${tr.optDouble("buy_ltr")}L)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDanger)
                        Text("Sale: ₹${"%.2f".format(Locale.US, tr.optDouble("avg_sale_rate"))}/L (${tr.optDouble("sold_ltr")}L)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreenLight)
                        Text("FAT Diff: ${tr.optDouble("fat_diff_kg")}kg · SNF: ${tr.optDouble("snf_diff_kg")}kg", fontSize = 10.5.sp, color = AmpsMuted)
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, AmpsBorder), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("OVERALL DAIRY NET", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsMuted)
                        val ovNet = ac.optDouble("overall_net", 0.0)
                        Text("₹${"%.2f".format(Locale.US, ovNet)}", fontSize = 20.sp, fontWeight = FontWeight.Black, color = if (ovNet >= 0) AmpsDairyGreen else AmpsDanger)
                        Text("Inc +₹${"%.0f".format(Locale.US, ac.optDouble("other_income"))} · Exp -₹${"%.0f".format(Locale.US, ac.optDouble("expenses"))}", fontSize = 10.5.sp, color = AmpsMuted)
                    }
                }
            }
        }

        item {
            AmpsDairyCard {
                Text("PURCHASE VS DAIRY DISPATCH", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = AmpsInfo)
                Text("Dispatched: ${dc.optDouble("disp_ltr")} L · ₹${"%.2f".format(Locale.US, dc.optDouble("disp_amt"))} (Avg ₹${dc.optDouble("avg_disp_rate")}/L)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk)
                Text("Rate Spread: ₹${dc.optDouble("rate_spread")}/L · Qty Variance: ${dc.optDouble("qty_variance")} L", fontSize = 11.5.sp, color = AmpsDairyGreenLight)
                HorizontalDivider(color = AmpsBorderSoft)
                Text("PURCHASE VS LOCAL PRODUCT SALES", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = AmpsPurple)
                Text("Local Sales: ${lc.optDouble("loc_ltr")} L · ₹${"%.2f".format(Locale.US, lc.optDouble("loc_amt"))} (Avg ₹${lc.optDouble("local_avg_rate")}/L)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk)
                Text("Spread vs Buy: ₹${lc.optDouble("spread_vs_buy")}/L · Est Margin: ₹${"%.2f".format(Locale.US, lc.optDouble("est_margin_vs_buy"))}", fontSize = 11.5.sp, color = AmpsDairyGreen)
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}
