package com.smitpark.ampssm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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

private fun padL(s: String, w: Int): String = if (s.length >= w) s.take(w) else " ".repeat(w - s.length) + s
private fun padR(s: String, w: Int): String = if (s.length >= w) s.take(w) else s + " ".repeat(w - s.length)

/** Builds Shift Summary thermal text for 2-inch (32 cols) or 4-inch (48 cols), Model 1 (Classic) or Model 2 (Boxed). */
private fun formatShiftSummaryThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = data.optJSONObject("company")?.optString("society_name", "MPCS") ?: "MPCS"
    val dt = data.optString("date", "")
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
            appendLine("SHIFT SUMMARY ($sh)  T.Can:$tCan")
            appendLine("DATE: $dt  M:$model")
            appendLine(rule1)
            // 32 cols: M.C(4) Ltr(5) F(4) S(4) R/L(6) Total(9) = 32
            if (model == 2) {
                appendLine("M.C |Ltr  |F  |S  |R/L  |Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 3)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 3)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 3)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 5)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 7)
                    appendLine("$mc|$lt|$f|$s|$rl|$am")
                }
            } else {
                appendLine("M.C  Ltr  F   S   R/L     Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 4)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 4)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 10)
                    appendLine("$mc$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine("T.MC:${t.optInt("total_mc")}  Ltr:${"%.2f".format(Locale.US, t.optDouble("total_ltr"))}")
            appendLine("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))} R/L:${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}")
            appendLine("TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        } else {
            appendLine("SHIFT SUMMARY REPORT   DATE: $dt")
            appendLine("SHIFT: $sh   T.Can: $tCan   MODEL: $model")
            appendLine(sep)
            // 48 cols
            if (model == 2) {
                appendLine("M.no | Name       |  Ltr |  F |  S |  R/L | Total")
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
                    appendLine("$mc | $nm | $lt | $f | $s | $rl | $am")
                }
            } else {
                appendLine("M.C  Name         Ltr    F    S    R/L     Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val mc = padR(r.optString("mem_code"), 4)
                    val nm = padR(r.optString("member_name"), 11)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 5)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 5)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 7)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 10)
                    appendLine("$mc $nm$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine("T.MC: ${t.optInt("total_mc")}  |  T.Can: $tCan  |  Ltr: ${"%.3f".format(Locale.US, t.optDouble("total_ltr"))}")
            appendLine("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}  |  Avg R/L: Rs.${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}")
            appendLine("GRAND TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        }
        appendLine(sep)
    }
}

/** Builds Single Producer Monthly thermal text for 2-inch (32 cols) or 4-inch (48 cols), Model 1 or Model 2. */
private fun formatProducerMonthlyThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = data.optJSONObject("company")?.optString("society_name", "MPCS") ?: "MPCS"
    val mem = data.optJSONObject("member") ?: JSONObject()
    val dFrom = data.optString("date_from", "")
    val dTo = data.optString("date_to", "")
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val sep = if (model == 2) rule2 else rule1

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(sep)
        appendLine("PERIOD: ${dFrom.takeLast(5)} to ${dTo.takeLast(5)}")
        appendLine("M.C: #${mem.optString("mem_code")} ${mem.optString("name").take(cols - 10)}")
        appendLine(sep)
        if (is2Inch) {
            if (model == 2) {
                appendLine("Date |Ltr |F  |S  |R/L  |Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = r.optString("proc_date").takeLast(5) // MM-DD
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 4)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 3)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 3)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 5)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 7)
                    appendLine("$d|$lt|$f|$s|$rl|$am")
                }
            } else {
                appendLine("Date  Ltr  F   S   R/L    Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = r.optString("proc_date").takeLast(5)
                    val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 4)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 9)
                    appendLine("$d$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine("T.MC:${t.optInt("total_mc")}  Ltr:${"%.2f".format(Locale.US, t.optDouble("total_ltr"))}")
            appendLine("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))} R/L:${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}")
            appendLine("TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
        } else {
            if (model == 2) {
                appendLine("Date       |SH|  Ltr |  F |  S |  R/L | Total")
                appendLine(rule2)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = padR(r.optString("proc_date"), 10)
                    val sh = padR(r.optString("shift"), 2)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 8)
                    appendLine("$d|$sh|$lt|$f|$s|$rl|$am")
                }
            } else {
                appendLine("Date       SH    Ltr    F    S    R/L      Total")
                appendLine(rule1)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val d = padR(r.optString("proc_date"), 10)
                    val sh = padR(r.optString("shift"), 2)
                    val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 7)
                    val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 5)
                    val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 5)
                    val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 7)
                    val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 10)
                    appendLine("$d $sh$lt$f$s$rl$am")
                }
            }
            appendLine(sep)
            appendLine("T.MC: ${t.optInt("total_mc")}  |  Total Ltr: ${"%.3f".format(Locale.US, t.optDouble("total_ltr"))}")
            appendLine("Avg F/S: ${"%.1f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.1f".format(Locale.US, t.optDouble("avg_snf"))}  |  Avg R/L: Rs.${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}")
            appendLine("MILK TOTAL : Rs.${"%.2f".format(Locale.US, t.optDouble("total_amount"))}")
            appendLine("Adv Due: -${"%.2f".format(Locale.US, t.optDouble("adv_bal"))}  |  Feed Due: -${"%.2f".format(Locale.US, t.optDouble("feed_bal"))}")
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
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val monthStart = remember { "${today.take(7)}-01" }

    var repTab by remember { mutableStateOf("shift") } // shift | producer | overall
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

    var widthMode by remember { mutableStateOf("2inch") } // 2inch | 4inch
    var modelNo by remember { mutableStateOf(1) } // 1 | 2
    var previewSlip by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf("") }

    fun loadShift() {
        scope.launch {
            api.fetchShiftSummaryReport(shiftDate, shiftVal).onSuccess {
                shiftData = it; errMsg = ""
                previewSlip = formatShiftSummaryThermal(it, widthMode == "2inch", modelNo)
            }.onFailure { errMsg = it.message ?: "Failed" }
        }
    }
    fun loadProd() {
        if (memCode.isBlank()) { errMsg = "Select Member Code first"; return }
        scope.launch {
            api.fetchProducerMonthlyReport(memCode, pFrom, pTo).onSuccess {
                prodData = it; errMsg = ""
                previewSlip = formatProducerMonthlyThermal(it, widthMode == "2inch", modelNo)
            }.onFailure { errMsg = it.message ?: "Failed" }
        }
    }
    fun loadOver() {
        scope.launch {
            api.fetchOverallReport(oFrom, oTo, oShift).onSuccess { overData = it; errMsg = "" }
                .onFailure { errMsg = it.message ?: "Failed" }
        }
    }

    LaunchedEffect(repTab) {
        if (repTab == "shift" && shiftData == null) loadShift()
        if (repTab == "overall" && overData == null) loadOver()
    }
    LaunchedEffect(widthMode, modelNo, repTab) {
        if (repTab == "shift" && shiftData != null) previewSlip = formatShiftSummaryThermal(shiftData!!, widthMode == "2inch", modelNo)
        if (repTab == "producer" && prodData != null) previewSlip = formatProducerMonthlyThermal(prodData!!, widthMode == "2inch", modelNo)
    }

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
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reports Center (2\" / 4\" / A4 PDF)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        FilterChip(selected = repTab == "shift", onClick = { repTab = "shift" }, label = { Text("Shift Summary", fontSize = 11.5.sp) })
                        FilterChip(selected = repTab == "producer", onClick = { repTab = "producer" }, label = { Text("Producer Monthly", fontSize = 11.5.sp) })
                        FilterChip(selected = repTab == "overall", onClick = { repTab = "overall" }, label = { Text("Overall Period", fontSize = 11.5.sp) })
                    }
                    if (errMsg.isNotBlank()) Text(errMsg, color = AmpsDanger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (repTab == "shift") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = shiftDate, onValueChange = { shiftDate = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("AM", "PM", "ALL").forEach { s ->
                                FilterChip(selected = shiftVal == s, onClick = { shiftVal = s }, label = { Text(s) })
                            }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = { loadShift() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Load") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (58mm)") })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("4\" (80mm)") })
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1") })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    shiftData?.let { d ->
                                        val txt = formatShiftSummaryThermal(d, widthMode == "2inch", modelNo)
                                        onPrintThermal(widthMode, "Shift_${shiftDate}_$shiftVal", txt)
                                    }
                                },
                                enabled = shiftData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Print $widthMode M$modelNo", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("shift_summary", "Shift_${shiftDate}_$shiftVal", mapOf("date" to shiftDate, "shift" to shiftVal)) },
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            if (previewSlip.isNotBlank()) {
                item { SlipPreviewCard(previewSlip) }
            }
        } else if (repTab == "producer") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = memCode, onValueChange = { memCode = it }, label = { Text("Member Code") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.height(52.dp)) { Text("Pick") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = pFrom, onValueChange = { pFrom = it }, label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = pTo, onValueChange = { pTo = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(onClick = { loadProd() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy), modifier = Modifier.fillMaxWidth()) { Text("Load Producer Statement") }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (58mm)") })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("4\" (80mm)") })
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1") })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    prodData?.let { d ->
                                        val txt = formatProducerMonthlyThermal(d, widthMode == "2inch", modelNo)
                                        onPrintThermal(widthMode, "Prod_${memCode}_${pFrom}", txt)
                                    }
                                },
                                enabled = prodData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Print $widthMode M$modelNo", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("producer_monthly", "Producer_${memCode}_${pFrom}", mapOf("mem_code" to memCode, "date_from" to pFrom, "date_to" to pTo)) },
                                enabled = memCode.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            if (previewSlip.isNotBlank()) {
                item { SlipPreviewCard(previewSlip) }
            }
        } else {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = oFrom, onValueChange = { oFrom = it }, label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = oTo, onValueChange = { oTo = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("BOTH", "AM", "PM").forEach { s ->
                                FilterChip(selected = oShift == s, onClick = { oShift = s }, label = { Text(s) })
                            }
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
private fun SlipPreviewCard(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Text("Thermal Preview (Scroll sideways if 4\")", color = AmpsMint, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                text,
                color = Color(0xFFF8FAFC),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            )
        }
    }
}
