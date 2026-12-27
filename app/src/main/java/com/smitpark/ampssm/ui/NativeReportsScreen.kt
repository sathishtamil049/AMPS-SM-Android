package com.smitpark.ampssm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.BluetoothThermalPrinter
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun padL(s: String, w: Int): String = if (s.length >= w) s.take(w) else " ".repeat(w - s.length) + s
private fun padR(s: String, w: Int): String = if (s.length >= w) s.take(w) else s + " ".repeat(w - s.length)

/** Builds Shift Summary thermal text with EXACT 32-col (2") or 48-col (4") line widths. */
private fun formatShiftSummaryThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = (data.optJSONObject("company")?.optString("society_name", "") ?: "").ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }
    val dt = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date", ""))
    val sh = data.optString("shift", "AM")
    val tCan = data.optInt("total_cans", 0)
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val sep = if (model == 2) rule2 else rule1

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(sep)
        if (is2Inch) {
            // Exact 32 chars
            appendLine(padR("SHIFT SUMMARY ($sh)", 20) + padL("T.Can:$tCan", 12))
            appendLine(padR("DATE: $dt", 24) + padL("Model:$model", 8))
            appendLine(rule1)
            if (model == 2) {
                // 3+1+5+1+3+1+3+1+5+1+8 = 32 chars!
                appendLine("M.C|Ltr  |F  |S  |R/L  |   Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 3)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 3)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 3)
                    val rl = padL("%.1f".format(Locale.US, r.optDouble("rate_per_ltr")), 5)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 8)
                    appendLine("$mc|$lt|$f|$s|$rl|$am")
                }
            } else {
                // 4+5+4+4+6+9 = 32 chars!
                appendLine("M.C   Ltr   F   S   R/L    Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 4)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 9)
                    appendLine("$mc$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine(padR("T.MC:${t.optInt("total_mc")}", 14) + padL("Ltr:${"%.2f".format(Locale.US, t.optDouble("total_ltr"))}", 18))
            appendLine(padR("Avg F/S:${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}", 19) + padL("R/L:${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}", 13))
            appendLine("TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        } else {
            // Exact 48 chars
            appendLine(padR("SHIFT SUMMARY REPORT", 28) + padL("DATE: $dt", 20))
            appendLine(padR("SHIFT: $sh   T.Can: $tCan", 32) + padL("MODEL: $model", 16))
            appendLine(sep)
            if (model == 2) {
                // 4+1+10+1+6+1+4+1+4+1+6+1+8 = 48 chars!
                appendLine("M.no|Name      |   Ltr|   F|   S|   R/L|   Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 4)
                    val nm = padR(r.optString("member_name"), 10)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 8)
                    appendLine("$mc|$nm|$lt|$f|$s|$rl|$am")
                }
            } else {
                // 4+1+11+6+5+5+7+9 = 48 chars!
                appendLine("M.C  Name          Ltr    F    S    R/L    Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 4)
                    val nm = padR(r.optString("member_name"), 11)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 5)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 5)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 7)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 9)
                    appendLine("$mc $nm$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine(padR("T.MC: ${t.optInt("total_mc")}  |  T.Can: $tCan", 26) + padL("Ltr: ${"%.3f".format(Locale.US, t.optDouble("total_ltr"))}", 22))
            appendLine(padR("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}", 24) + padL("Avg R/L: Rs.${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}", 24))
            appendLine("GRAND TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        }
        appendLine(sep)
    }
}

/** Builds Single Producer Monthly thermal text with EXACT 32-col (2") or 48-col (4") line widths. */
private fun formatProducerMonthlyThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = (data.optJSONObject("company")?.optString("society_name", "") ?: "").ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }
    val mem = data.optJSONObject("member") ?: JSONObject()
    val dFrom = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_from", ""))
    val dTo = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_to", ""))
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val sep = if (model == 2) rule2 else rule1

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(sep)
        appendLine("PERIOD: $dFrom to $dTo".take(cols))
        appendLine("M.C: #${mem.optString("mem_code")} ${mem.optString("name")}".take(cols))
        appendLine(sep)
        if (is2Inch) {
            if (model == 2) {
                // 5+1+4+1+3+1+3+1+5+1+7 = 32 chars!
                appendLine("Date |Ltr |F  |S  |R/L  |  Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")).take(5)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 4)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 3)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 3)
                    val rl = padL("%.1f".format(Locale.US, r.optDouble("rate_per_ltr")), 5)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 7)
                    appendLine("$d|$lt|$f|$s|$rl|$am")
                }
            } else {
                // 5+5+4+4+6+8 = 32 chars!
                appendLine("Date  Ltr   F   S   R/L    Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")).take(5)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 8)
                    appendLine("$d$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine(padR("T.MC:${t.optInt("total_mc")}", 14) + padL("Ltr:${"%.2f".format(Locale.US, t.optDouble("total_ltr"))}", 18))
            appendLine(padR("Avg F/S:${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}", 19) + padL("R/L:${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}", 13))
            appendLine("TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        } else {
            if (model == 2) {
                // 10+1+2+1+6+1+4+1+4+1+6+1+10 = 48 chars!
                appendLine("Date      |SH|   Ltr|   F|   S|   R/L|     Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = padR(BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")), 10)
                    val sh = padR(r.optString("shift"), 2)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 10)
                    appendLine("$d|$sh|$lt|$f|$s|$rl|$am")
                }
            } else {
                // 10+1+2+7+5+5+7+11 = 48 chars!
                appendLine("Date       SH    Ltr    F    S    R/L      Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = padR(BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")), 10)
                    val sh = padR(r.optString("shift"), 2)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 7)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 5)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 5)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 7)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 11)
                    appendLine("$d $sh$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine(padR("T.MC: ${t.optInt("total_mc")}", 20) + padL("Total Ltr: ${"%.3f".format(Locale.US, t.optDouble("total_ltr"))}", 28))
            appendLine(padR("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}", 24) + padL("Avg R/L: Rs.${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}", 24))
            appendLine("MILK TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
            appendLine(padR("Adv Due: -${"%.2f".format(Locale.US, t.optDouble("adv_bal"))}", 24) + padL("Feed Due: -${"%.2f".format(Locale.US, t.optDouble("feed_bal"))}", 24))
            appendLine("NET PAYABLE: Rs.${"%.2f".format(Locale.US, t.optDouble("net_payable"))}")
        }
        appendLine(sep)
    }
}

@Composable
fun NativeReportsScreen(
    members: List<CachedMemberEntity>,
    onPrintThermal: (widthMode: String, title: String, text: String) -> Unit,
    onPrintPdf: (kind: String, title: String, params: Map<String, String>) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }

    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val monthStart = remember { "${today.take(7)}-01" }

    var repTab by remember { mutableStateOf("shift") }
    var shiftDate by remember { mutableStateOf(today) }
    var shiftVal by remember { mutableStateOf("AM") }
    var shiftData by remember { mutableStateOf<JSONObject?>(null) }

    var memCode by remember { mutableStateOf(members.firstOrNull()?.memCode ?: "") }
    var showPicker by remember { mutableStateOf(false) }
    var pFrom by remember { mutableStateOf(monthStart) }
    var pTo by remember { mutableStateOf(today) }
    var prodData by remember { mutableStateOf<JSONObject?>(null) }

    var oFrom by remember { mutableStateOf(monthStart) }
    var oTo by remember { mutableStateOf(today) }
    var oShift by remember { mutableStateOf("BOTH") }
    var overData by remember { mutableStateOf<JSONObject?>(null) }

    var widthMode by remember { mutableStateOf("2inch") } // 2inch | 4inch | 4inch_832
    var modelNo by remember { mutableIntStateOf(1) }
    var previewSlip by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    val is2In = (widthMode == "2inch")
    val widthPrintArg = when (widthMode) {
        "4inch_832" -> "4inch_832"
        "4inch" -> "4inch_576"
        else -> "2inch"
    }

    fun loadShift() {
        hideKeypad()
        scope.launch {
            isLoading = true
            api.fetchShiftSummaryReport(shiftDate, shiftVal).onSuccess {
                isLoading = false
                shiftData = it
                previewSlip = formatShiftSummaryThermal(it, is2In, modelNo)
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Report Error", it.message ?: "Failed to load shift report", isError = true)
            }
        }
    }
    fun loadProd() {
        hideKeypad()
        if (memCode.isBlank()) {
            popupMsg = PopupMessage("Select Producer", "Enter or pick a Member Code first.", isError = true)
            return
        }
        scope.launch {
            isLoading = true
            api.fetchProducerMonthlyReport(memCode, pFrom, pTo).onSuccess {
                isLoading = false
                prodData = it
                previewSlip = formatProducerMonthlyThermal(it, is2In, modelNo)
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Report Error", it.message ?: "Failed to load producer report", isError = true)
            }
        }
    }
    fun loadOver() {
        hideKeypad()
        scope.launch {
            isLoading = true
            api.fetchOverallReport(oFrom, oTo, oShift).onSuccess {
                isLoading = false; overData = it
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Report Error", it.message ?: "Failed to load overall report", isError = true)
            }
        }
    }

    LaunchedEffect(repTab) {
        if (repTab == "shift" && shiftData == null) loadShift()
        if (repTab == "overall" && overData == null) loadOver()
    }
    LaunchedEffect(widthMode, modelNo, repTab) {
        if (repTab == "shift" && shiftData != null) previewSlip = formatShiftSummaryThermal(shiftData!!, is2In, modelNo)
        if (repTab == "producer" && prodData != null) previewSlip = formatProducerMonthlyThermal(prodData!!, is2In, modelNo)
    }

    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    if (showPicker) {
        ProducerPickerDialog(
            members = members,
            onPick = { m -> memCode = m.memCode; showPicker = false; loadProd() },
            onDismiss = { showPicker = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AmpsBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Milk & Payment Reports", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AmpsBg)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "shift" to "Shift Summary",
                            "producer" to "Member Monthly",
                            "overall" to "Overall Period"
                        ).forEach { (key, lbl) ->
                            val sel = repTab == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (sel) AmpsDairyGreen else Color.Transparent)
                                    .clickable { repTab = key }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) Color.White else AmpsInk,
                                    fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    val activeTotals = when (repTab) {
                        "shift" -> shiftData?.optJSONObject("totals")
                        "producer" -> prodData?.optJSONObject("totals")
                        else -> overData?.optJSONObject("totals")
                    }
                    if (activeTotals != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            RepMiniKpi("Total Qty", "${"%.2f".format(Locale.US, activeTotals.optDouble("total_ltr"))} L", Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f))
                            RepMiniKpi("AVG F/S", "${"%.1f".format(Locale.US, activeTotals.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, activeTotals.optDouble("avg_snf"))}", Color(0xFFF5F3FF), Color(0xFF7C3AED), Modifier.weight(1f))
                            RepMiniKpi("Avg Rate", "₹${"%.2f".format(Locale.US, activeTotals.optDouble("avg_rate"))}", Color(0xFFFEF3C7), Color(0xFFB45309), Modifier.weight(1f))
                            RepMiniKpi("Total Amt", "₹${"%.0f".format(Locale.US, activeTotals.optDouble("total_amount"))}", Color(0xFFECFDF5), Color(0xFF15803D), Modifier.weight(1f))
                        }
                    }
                    AmpsRefreshBar(isLoading)
                }
            }
        }

        if (isLoading && ((repTab == "shift" && shiftData == null) || (repTab == "producer" && prodData == null) || (repTab == "overall" && overData == null))) {
            item { AmpsLoadingCard("Generating report...") }
        }

        if (repTab == "shift") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = shiftDate,
                                onValueChange = { shiftDate = it },
                                label = { Text("Date", fontSize = 11.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.2f)
                            )
                            Button(
                                onClick = { loadShift() },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(50.dp)
                            ) { Text("Load", fontWeight = FontWeight.Bold) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("AM", "PM", "ALL").forEach { s -> FilterChip(selected = shiftVal == s, onClick = { shiftVal = s }, label = { Text(s, fontSize = 11.sp) }) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (384)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("3\"/80mm (576)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch_832", onClick = { widthMode = "4inch_832" }, label = { Text("4\" Wide (832)", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1 (Compact)") })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2 (Boxed)") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    shiftData?.let { d ->
                                        val txt = formatShiftSummaryThermal(d, is2In, modelNo)
                                        onPrintThermal(widthPrintArg, "Shift_${shiftDate}_$shiftVal", txt)
                                    }
                                },
                                enabled = shiftData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Print Full Width", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("shift_summary", "Shift_${shiftDate}_$shiftVal", mapOf("date" to shiftDate, "shift" to shiftVal)) },
                                modifier = Modifier.weight(0.9f)
                            ) { Text("📄 A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            if (previewSlip.isNotBlank()) {
                item { SlipPreviewCard(previewSlip, is2In) }
            }
        } else if (repTab == "producer") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = memCode, onValueChange = { memCode = it }, label = { Text("Member ID", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { showPicker = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.height(50.dp)) { Text("Pick", fontWeight = FontWeight.Bold) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = pFrom, onValueChange = { pFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = pTo, onValueChange = { pTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                        }
                        Button(onClick = { loadProd() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy), modifier = Modifier.fillMaxWidth()) { Text("Load Producer Statement") }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (384)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("3\"/80mm (576)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch_832", onClick = { widthMode = "4inch_832" }, label = { Text("4\" Wide (832)", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1 (Compact)") })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2 (Boxed)") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    prodData?.let { d ->
                                        val txt = formatProducerMonthlyThermal(d, is2In, modelNo)
                                        onPrintThermal(widthPrintArg, "Prod_${memCode}_${pFrom}", txt)
                                    }
                                },
                                enabled = prodData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Print Full Width", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("producer_monthly", "Producer_${memCode}_${pFrom}", mapOf("mem_code" to memCode, "date_from" to pFrom, "date_to" to pTo)) },
                                enabled = memCode.isNotBlank(),
                                modifier = Modifier.weight(0.9f)
                            ) { Text("📄 A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            if (previewSlip.isNotBlank()) {
                item { SlipPreviewCard(previewSlip, is2In) }
            }
        } else {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = oFrom, onValueChange = { oFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = oTo, onValueChange = { oTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("BOTH", "AM", "PM").forEach { s -> FilterChip(selected = oShift == s, onClick = { oShift = s }, label = { Text(s) }) }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = { loadOver() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Load") }
                        }
                        Button(
                            onClick = { onPrintPdf("overall_period", "Overall_${oFrom}_${oTo}", mapOf("date_from" to oFrom, "date_to" to oTo, "shift" to oShift)) },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("📄 Save / Print Overall A4 PDF", fontWeight = FontWeight.Bold) }
                    }
                }
            }
            overData?.let { od ->
                val t = od.optJSONObject("totals") ?: JSONObject()
                val arr = od.optJSONArray("rows") ?: JSONArray()
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Overall Totals (${od.optString("date_from")} to ${od.optString("date_to")})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp)
                            Text("T.MC: ${t.optInt("total_mc")} • Entries: ${t.optInt("total_entries")} • Litres: ${"%.3f".format(Locale.US, t.optDouble("total_ltr"))} L", fontSize = 11.5.sp, color = AmpsInk)
                            Text("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))} • Avg R/L: ₹${"%.2f".format(Locale.US, t.optDouble("avg_rate"))} • Total: ₹${"%.2f".format(Locale.US, t.optDouble("total_amount"))}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)
                            HorizontalDivider(color = AmpsBorder)
                            for (i in 0 until arr.length().coerceAtMost(80)) {
                                val r = arr.getJSONObject(i)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("#${r.optString("mem_code")} ${r.optString("member_name")}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk, modifier = Modifier.weight(1f))
                                    Text("${"%.1f".format(Locale.US, r.optDouble("qty_ltr"))}L | ₹${"%.0f".format(Locale.US, r.optDouble("gross_amount"))}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Quick Ledger A4 PDF Reports", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onPrintPdf("advances", "Advances_PDF", emptyMap()) }, modifier = Modifier.weight(1f)) { Text("Advances PDF", fontSize = 10.5.sp, color = AmpsNavy) }
                        OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Feed_All_PDF", mapOf("scope" to "all")) }, modifier = Modifier.weight(1f)) { Text("Feed All PDF", fontSize = 10.5.sp, color = AmpsTeal) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Feed_Paid_PDF", mapOf("scope" to "paid")) }, modifier = Modifier.weight(1f)) { Text("Feed Paid PDF", fontSize = 10.5.sp, color = AmpsNavy) }
                        OutlinedButton(onClick = { onPrintPdf("cattle_feed", "Feed_Free_PDF", mapOf("scope" to "free")) }, modifier = Modifier.weight(1f)) { Text("Feed Free PDF", fontSize = 10.5.sp, color = Color(0xFF7C3AED)) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun SlipPreviewCard(text: String, is2Inch: Boolean) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Text(
                if (is2Inch) "Full-Width 2\" (32 cols · 384 dots) Preview" else "Full-Width 4\" (48 cols · 576/832 dots) Preview",
                color = AmpsMint, fontSize = 10.5.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text,
                color = Color(0xFFF8FAFC),
                fontFamily = FontFamily.Monospace,
                fontSize = if (is2Inch) 12.5.sp else 9.5.sp,
                lineHeight = if (is2Inch) 16.sp else 12.5.sp,
                softWrap = false,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            )
        }
    }
}


@Composable
private fun RepMiniKpi(label: String, value: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(vertical = 7.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AmpsMuted, maxLines = 1)
        Text(value, fontSize = 11.5.sp, fontWeight = FontWeight.Black, color = fg, maxLines = 1)
    }
}
