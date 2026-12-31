package com.smitpark.ampssm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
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
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun padL(s: String, w: Int): String = if (s.length >= w) s.take(w) else " ".repeat(w - s.length) + s
private fun padR(s: String, w: Int): String = if (s.length >= w) s.take(w) else s + " ".repeat(w - s.length)

private fun boxRule(widths: IntArray): String = "+" + widths.joinToString("+") { "-".repeat(it) } + "+"
private fun boxRow(cells: List<String>, widths: IntArray, aligns: List<String>): String =
    "|" + cells.mapIndexed { i, c -> if (aligns[i] == "r") padL(c, widths[i]) else padR(c, widths[i]) }.joinToString("|") + "|"

/** Builds Shift Summary thermal text with EXACT 32-col (2") or 48-col (4") widths + True Boxed Model 2 + Full Totals. */
private fun formatShiftSummaryThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = (data.optJSONObject("company")?.optString("society_name", "") ?: "").ifBlank { "DAIRY SOCIETY" }
    val dt = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date", ""))
    val sh = data.optString("shift", "AM")
    val tCan = data.optInt("total_cans", 0)
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val tBills = t.optInt("total_bills", rows.length())
    val tMc = t.optInt("total_mc", rows.length())
    val tLtr = t.optDouble("total_ltr", 0.0)
    val avgF = t.optDouble("avg_fat", 0.0)
    val avgS = t.optDouble("avg_snf", 0.0)
    val avgR = t.optDouble("avg_rate", 0.0)
    val tAmt = t.optDouble("total_amount", 0.0)

    if (model == 2) {
        val hdrBox = "+" + "=".repeat(cols - 2) + "+"
        return buildString {
            appendLine(hdrBox)
            appendLine("|" + padR(comp.uppercase(Locale.US).take(cols - 2), cols - 2) + "|")
            appendLine("|" + padR("SHIFT SUMMARY ($sh)", cols - 12) + padL("Ent:$tBills", 10) + "|")
            appendLine("|" + padR("DATE:$dt  Cans:$tCan", cols - 2) + "|")
            appendLine(hdrBox)
            if (is2Inch) {
                val ws = intArrayOf(3, 5, 3, 3, 5, 6) // 32 cols
                val al = listOf("l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("CD", "LTR", "FAT", "SNF", "RATE", "AMT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val tag = if (r.optBoolean("is_second_entry", false)) "*" else ""
                    appendLine(
                        boxRow(
                            listOf(
                                r.optString("mem_code") + tag,
                                "%.1f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("fat")),
                                "%.1f".format(Locale.US, r.optDouble("snf")),
                                "%.1f".format(Locale.US, r.optDouble("rate_per_ltr")),
                                "%.0f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            } else {
                val ws = intArrayOf(4, 11, 6, 4, 4, 5, 6) // 48 cols
                val al = listOf("l", "l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("CODE", "NAME", "LITRE", "FAT", "SNF", "RATE", "AMOUNT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val tag = if (r.optBoolean("is_second_entry", false)) "*" else ""
                    appendLine(
                        boxRow(
                            listOf(
                                r.optString("mem_code") + tag,
                                r.optString("member_name"),
                                "%.2f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("fat")),
                                "%.1f".format(Locale.US, r.optDouble("snf")),
                                "%.2f".format(Locale.US, r.optDouble("rate_per_ltr")),
                                "%.0f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            }
            appendLine("|" + padR("ENTRIES:$tBills  MEM:$tMc", cols - 2) + "|")
            appendLine("|" + padR("TOT LTR:${"%.2f".format(Locale.US, tLtr)}L  RATE:${"%.2f".format(Locale.US, avgR)}", cols - 2) + "|")
            appendLine("|" + padR("AVG FAT:${"%.2f".format(Locale.US, avgF)}%  SNF:${"%.2f".format(Locale.US, avgS)}%", cols - 2) + "|")
            appendLine("|" + padR("TOTAL AMT: Rs.${"%.2f".format(Locale.US, tAmt)}", cols - 2) + "|")
            appendLine(hdrBox)
        }
    }

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(rule1)
        if (is2Inch) {
            appendLine(padR("SHIFT SUMMARY ($sh)", 20) + padL("Ent:$tBills", 12))
            appendLine(padR("DATE:$dt", 20) + padL("Can:$tCan", 12))
            appendLine(rule1)
            appendLine("M.C   Ltr   F   S   R/L    Total")
            appendLine(rule1)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i)
                val tag = if (r.optBoolean("is_second_entry", false)) "*" else ""
                val mc = padR(r.optString("mem_code") + tag, 4)
                val lt = padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5)
                val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 4)
                val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 4)
                val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 6)
                val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 9)
                appendLine("$mc$lt$f$s$rl$am")
            }
            appendLine(rule1)
            appendLine(padR("ENT:$tBills MC:$tMc", 16) + padL("R/L:${"%.2f".format(Locale.US, avgR)}", 16))
            appendLine(padR("FAT:${"%.2f".format(Locale.US, avgF)}%", 16) + padL("SNF:${"%.2f".format(Locale.US, avgS)}%", 16))
            appendLine(padR("LTR:${"%.2f".format(Locale.US, tLtr)}L", 14) + padL("Rs.${"%.2f".format(Locale.US, tAmt)}", 18))
            appendLine(rule2)
        } else {
            appendLine(padR("SHIFT SUMMARY ($sh)", 28) + padL("DATE: $dt", 20))
            appendLine(padR("ENTRIES: $tBills | MEM: $tMc", 30) + padL("CANS: $tCan", 18))
            appendLine(rule1)
            appendLine("M.C  Name          Ltr    F    S    R/L    Total")
            appendLine(rule1)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i)
                val tag = if (r.optBoolean("is_second_entry", false)) "*" else ""
                val mc = padR(r.optString("mem_code") + tag, 4)
                val nm = padR(r.optString("member_name"), 11)
                val lt = padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6)
                val f = padL("%.1f".format(Locale.US, r.optDouble("fat")), 5)
                val s = padL("%.1f".format(Locale.US, r.optDouble("snf")), 5)
                val rl = padL("%.2f".format(Locale.US, r.optDouble("rate_per_ltr")), 7)
                val am = padL("%.2f".format(Locale.US, r.optDouble("gross_amount")), 9)
                appendLine("$mc $nm$lt$f$s$rl$am")
            }
            appendLine(rule1)
            appendLine(padR("ENTRIES: $tBills | MEM: $tMc", 26) + padL("AVG R/L: Rs.${"%.2f".format(Locale.US, avgR)}", 22))
            appendLine(padR("AVG FAT: ${"%.2f".format(Locale.US, avgF)}%", 24) + padL("AVG SNF: ${"%.2f".format(Locale.US, avgS)}%", 24))
            appendLine(padR("TOTAL LTR: ${"%.2f".format(Locale.US, tLtr)} L", 24) + padL("TOTAL: Rs.${"%.2f".format(Locale.US, tAmt)}", 24))
            appendLine(rule2)
        }
    }
}

/** Builds Overall Period / Register thermal slip (2" & 4", Model 1 & Boxed Model 2) with Full Totals. */
private fun formatOverallThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = (data.optJSONObject("company")?.optString("society_name", "") ?: "").ifBlank { "DAIRY SOCIETY" }
    val dFrom = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_from", ""))
    val dTo = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_to", ""))
    val sh = data.optString("shift", "BOTH")
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val tEnt = t.optInt("total_entries", rows.length())
    val tMc = t.optInt("total_mc", rows.length())
    val tLtr = t.optDouble("total_ltr", 0.0)
    val avgF = t.optDouble("avg_fat", 0.0)
    val avgS = t.optDouble("avg_snf", 0.0)
    val avgR = t.optDouble("avg_rate", 0.0)
    val tAmt = t.optDouble("total_amount", 0.0)

    if (model == 2) {
        val hdrBox = "+" + "=".repeat(cols - 2) + "+"
        return buildString {
            appendLine(hdrBox)
            appendLine("|" + padR(comp.uppercase(Locale.US).take(cols - 2), cols - 2) + "|")
            appendLine("|" + padR("OVERALL REG ($sh)", cols - 12) + padL("Ent:$tEnt", 10) + "|")
            appendLine("|" + padR("$dFrom..$dTo", cols - 2) + "|")
            appendLine(hdrBox)
            if (is2Inch) {
                val ws = intArrayOf(3, 5, 3, 3, 5, 6)
                val al = listOf("l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("CD", "LTR", "FAT", "SNF", "RATE", "AMT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val tag = if (r.optBoolean("has_second_entry", false)) "*" else ""
                    appendLine(
                        boxRow(
                            listOf(
                                r.optString("mem_code") + tag,
                                "%.1f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("avg_fat")),
                                "%.1f".format(Locale.US, r.optDouble("avg_snf")),
                                "%.1f".format(Locale.US, r.optDouble("avg_rate")),
                                "%.0f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            } else {
                val ws = intArrayOf(4, 11, 6, 4, 4, 5, 6)
                val al = listOf("l", "l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("CODE", "NAME", "LITRE", "FAT", "SNF", "RATE", "AMOUNT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val tag = if (r.optBoolean("has_second_entry", false)) "*" else ""
                    appendLine(
                        boxRow(
                            listOf(
                                r.optString("mem_code") + tag,
                                r.optString("member_name"),
                                "%.2f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("avg_fat")),
                                "%.1f".format(Locale.US, r.optDouble("avg_snf")),
                                "%.2f".format(Locale.US, r.optDouble("avg_rate")),
                                "%.0f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            }
            appendLine("|" + padR("ENTRIES:$tEnt  MEM:$tMc", cols - 2) + "|")
            appendLine("|" + padR("TOT LTR:${"%.2f".format(Locale.US, tLtr)}L  RATE:${"%.2f".format(Locale.US, avgR)}", cols - 2) + "|")
            appendLine("|" + padR("AVG FAT:${"%.2f".format(Locale.US, avgF)}%  SNF:${"%.2f".format(Locale.US, avgS)}%", cols - 2) + "|")
            appendLine("|" + padR("TOTAL AMT: Rs.${"%.2f".format(Locale.US, tAmt)}", cols - 2) + "|")
            appendLine(hdrBox)
        }
    }

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(rule1)
        if (is2Inch) {
            appendLine(padR("OVERALL REG ($sh)", 20) + padL("Ent:$tEnt", 12))
            appendLine("$dFrom..$dTo".take(cols))
            appendLine(rule1)
            appendLine("M.C   Ltr   F   S   R/L    Total")
            appendLine(rule1)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i)
                val tag = if (r.optBoolean("has_second_entry", false)) "*" else ""
                appendLine(
                    padR(r.optString("mem_code") + tag, 4) +
                        padL("%.1f".format(Locale.US, r.optDouble("qty_ltr")), 5) +
                        padL("%.1f".format(Locale.US, r.optDouble("avg_fat")), 4) +
                        padL("%.1f".format(Locale.US, r.optDouble("avg_snf")), 4) +
                        padL("%.2f".format(Locale.US, r.optDouble("avg_rate")), 6) +
                        padL("%.0f".format(Locale.US, r.optDouble("gross_amount")), 9)
                )
            }
            appendLine(rule1)
            appendLine(padR("ENT:$tEnt MC:$tMc", 16) + padL("R/L:${"%.2f".format(Locale.US, avgR)}", 16))
            appendLine(padR("FAT:${"%.2f".format(Locale.US, avgF)}%", 16) + padL("SNF:${"%.2f".format(Locale.US, avgS)}%", 16))
            appendLine(padR("LTR:${"%.2f".format(Locale.US, tLtr)}L", 14) + padL("Rs.${"%.2f".format(Locale.US, tAmt)}", 18))
            appendLine(rule2)
        } else {
            appendLine(padR("OVERALL REGISTER ($sh)", 26) + padL("$dFrom..$dTo", 22))
            appendLine(rule1)
            appendLine("M.C  Name          Ltr    F    S    R/L    Total")
            appendLine(rule1)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONObject(i)
                val tag = if (r.optBoolean("has_second_entry", false)) "*" else ""
                appendLine(
                    padR(r.optString("mem_code") + tag, 4) + " " +
                        padR(r.optString("member_name"), 11) +
                        padL("%.2f".format(Locale.US, r.optDouble("qty_ltr")), 6) +
                        padL("%.1f".format(Locale.US, r.optDouble("avg_fat")), 5) +
                        padL("%.1f".format(Locale.US, r.optDouble("avg_snf")), 5) +
                        padL("%.2f".format(Locale.US, r.optDouble("avg_rate")), 7) +
                        padL("%.0f".format(Locale.US, r.optDouble("gross_amount")), 9)
                )
            }
            appendLine(rule1)
            appendLine(padR("ENTRIES: $tEnt | MEM: $tMc", 26) + padL("AVG R/L: Rs.${"%.2f".format(Locale.US, avgR)}", 22))
            appendLine(padR("AVG FAT: ${"%.2f".format(Locale.US, avgF)}%", 24) + padL("AVG SNF: ${"%.2f".format(Locale.US, avgS)}%", 24))
            appendLine(padR("TOTAL LTR: ${"%.2f".format(Locale.US, tLtr)} L", 24) + padL("TOTAL: Rs.${"%.2f".format(Locale.US, tAmt)}", 24))
            appendLine(rule2)
        }
    }
}

/** Builds Single Producer Monthly thermal slip with Model 1 & True Boxed Model 2 + Separate Milk & Incentive. */
private fun formatProducerMonthlyThermal(data: JSONObject, is2Inch: Boolean, model: Int): String {
    val comp = (data.optJSONObject("company")?.optString("society_name", "") ?: "").ifBlank { "DAIRY SOCIETY" }
    val mem = data.optJSONObject("member") ?: JSONObject()
    val dFrom = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_from", ""))
    val dTo = BluetoothThermalPrinter.formatShortDisplayDate(data.optString("date_to", ""))
    val t = data.optJSONObject("totals") ?: JSONObject()
    val rows = data.optJSONArray("rows") ?: JSONArray()
    val cols = if (is2Inch) 32 else 48
    val rule1 = "-".repeat(cols)
    val rule2 = "=".repeat(cols)
    val tEnt = t.optInt("total_mc", rows.length())
    val tLtr = t.optDouble("total_ltr", 0.0)
    val avgF = t.optDouble("avg_fat", 0.0)
    val avgS = t.optDouble("avg_snf", 0.0)
    val avgR = t.optDouble("avg_rate", 0.0)
    val tInc = t.optDouble("total_incentive", 0.0)
    val tGross = t.optDouble("total_amount", 0.0)
    val tMilk = t.optDouble("total_milk_amount", tGross - tInc)
    val advB = t.optDouble("adv_bal", 0.0)
    val feedB = t.optDouble("feed_bal", 0.0)
    val netP = t.optDouble("net_payable", 0.0)

    if (model == 2) {
        val hdrBox = "+" + "=".repeat(cols - 2) + "+"
        return buildString {
            appendLine(hdrBox)
            appendLine("|" + padR(comp.uppercase(Locale.US).take(cols - 2), cols - 2) + "|")
            appendLine("|" + padR("M.C:#${mem.optString("mem_code")} ${mem.optString("name")}", cols - 2) + "|")
            appendLine("|" + padR("$dFrom..$dTo (Ent:$tEnt)", cols - 2) + "|")
            appendLine(hdrBox)
            if (is2Inch) {
                val ws = intArrayOf(5, 4, 3, 3, 4, 6) // 32 cols
                val al = listOf("l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("DATE", "LTR", "FAT", "SNF", "RATE", "AMT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    appendLine(
                        boxRow(
                            listOf(
                                BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")).take(5),
                                "%.1f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("fat")),
                                "%.1f".format(Locale.US, r.optDouble("snf")),
                                "%.1f".format(Locale.US, r.optDouble("rate_per_ltr")),
                                "%.0f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            } else {
                val ws = intArrayOf(10, 2, 6, 4, 4, 5, 9) // 48 cols
                val al = listOf("l", "l", "r", "r", "r", "r", "r")
                val br = boxRule(ws)
                appendLine(br)
                appendLine(boxRow(listOf("DATE", "SH", "LITRE", "FAT", "SNF", "RATE", "AMOUNT"), ws, al))
                appendLine(br)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    appendLine(
                        boxRow(
                            listOf(
                                BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date")),
                                r.optString("shift"),
                                "%.2f".format(Locale.US, r.optDouble("qty_ltr")),
                                "%.1f".format(Locale.US, r.optDouble("fat")),
                                "%.1f".format(Locale.US, r.optDouble("snf")),
                                "%.2f".format(Locale.US, r.optDouble("rate_per_ltr")),
                                "%.2f".format(Locale.US, r.optDouble("gross_amount"))
                            ), ws, al
                        )
                    )
                }
                appendLine(br)
            }
            appendLine("|" + padR("LTR:${"%.2f".format(Locale.US, tLtr)}L  AVG R/L:${"%.2f".format(Locale.US, avgR)}", cols - 2) + "|")
            appendLine("|" + padR("AVG FAT:${"%.2f".format(Locale.US, avgF)}% SNF:${"%.2f".format(Locale.US, avgS)}%", cols - 2) + "|")
            appendLine("|" + padR("MILK:${"%.2f".format(Locale.US, tMilk)} +INC:${"%.2f".format(Locale.US, tInc)}", cols - 2) + "|")
            appendLine("|" + padR("ADV:-${"%.0f".format(Locale.US, advB)} FEED:-${"%.0f".format(Locale.US, feedB)}", cols - 2) + "|")
            appendLine("|" + padR("NET PAYABLE: Rs.${"%.2f".format(Locale.US, netP)}", cols - 2) + "|")
            appendLine(hdrBox)
        }
    }

    return buildString {
        appendLine(comp.take(cols).uppercase(Locale.US))
        appendLine(rule1)
        appendLine("PERIOD: $dFrom to $dTo".take(cols))
        appendLine("M.C: #${mem.optString("mem_code")} ${mem.optString("name")}".take(cols))
        appendLine(rule1)
        if (is2Inch) {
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
            appendLine(rule1)
            appendLine(padR("ENT:$tEnt", 12) + padL("LTR:${"%.2f".format(Locale.US, tLtr)}L", 20))
            appendLine(padR("F/S:${"%.2f".format(Locale.US, avgF)}/${"%.2f".format(Locale.US, avgS)}", 19) + padL("R:${"%.2f".format(Locale.US, avgR)}", 13))
            appendLine("MILK:${"%.2f".format(Locale.US, tMilk)} +INC:${"%.2f".format(Locale.US, tInc)}")
            appendLine("ADV:-${"%.2f".format(Locale.US, advB)} FEED:-${"%.2f".format(Locale.US, feedB)}")
            appendLine("NET PAYABLE: Rs.${"%.2f".format(Locale.US, netP)}")
            appendLine(rule2)
        } else {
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
            appendLine(rule1)
            appendLine(padR("ENTRIES: $tEnt", 20) + padL("Total Ltr: ${"%.3f".format(Locale.US, tLtr)} L", 28))
            appendLine(padR("Avg F/S: ${"%.2f".format(Locale.US, avgF)}/${"%.2f".format(Locale.US, avgS)}", 24) + padL("Avg R/L: Rs.${"%.2f".format(Locale.US, avgR)}", 24))
            appendLine(padR("Milk: Rs.${"%.2f".format(Locale.US, tMilk)}", 24) + padL("+Inc: Rs.${"%.2f".format(Locale.US, tInc)}", 24))
            appendLine(padR("Adv Due: -${"%.2f".format(Locale.US, advB)}", 24) + padL("Feed Due: -${"%.2f".format(Locale.US, feedB)}", 24))
            appendLine("NET PAYABLE: Rs.${"%.2f".format(Locale.US, netP)}")
            appendLine(rule2)
        }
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
    val monthIso = remember { today.take(7) }
    val monthStart = remember { "$monthIso-01" }

    // 2-Tier Report Selector:
    // Tier 1 (Thermal 2"/4" & A4): shift | overall | cattle_feed | advance | advance_individual
    // Tier 2 (A4 & Accounts): producer | all_bills | day_book | bank_report | consolidation | payout_completed | analytics
    var repTab by remember { mutableStateOf("shift") }
    var dateFrom by remember { mutableStateOf(monthStart) }
    var dateTo by remember { mutableStateOf(today) }
    var shiftDate by remember { mutableStateOf(today) }
    var shiftVal by remember { mutableStateOf("AM") }
    var detailShift by remember { mutableStateOf(false) }
    var overallShift by remember { mutableStateOf("BOTH") }
    var feedMode by remember { mutableStateOf("all") } // all | paid | free | stock
    var memCode by remember { mutableStateOf(members.firstOrNull()?.memCode ?: "") }
    var monthVal by remember { mutableStateOf(monthIso) }
    var showPicker by remember { mutableStateOf(false) }

    // Analytics state
    var anMode by remember { mutableStateOf("month") } // month | date
    var anPreset by remember { mutableStateOf("") } // yesterday_today | last7_cur7 | last15_cur15
    var anMonthA by remember {
        val c = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
        mutableStateOf(SimpleDateFormat("yyyy-MM", Locale.US).format(c.time))
    }
    var anMonthB by remember { mutableStateOf(monthIso) }
    var anAFrom by remember { mutableStateOf(monthStart) }
    var anATo by remember { mutableStateOf(today) }
    var anBFrom by remember { mutableStateOf(monthStart) }
    var anBTo by remember { mutableStateOf(today) }
    var anData by remember { mutableStateOf<JSONObject?>(null) }

    var shiftData by remember { mutableStateOf<JSONObject?>(null) }
    var prodData by remember { mutableStateOf<JSONObject?>(null) }
    var overData by remember { mutableStateOf<JSONObject?>(null) }
    var queryData by remember { mutableStateOf<JSONObject?>(null) }

    var widthMode by remember { mutableStateOf("2inch") }
    var modelNo by remember { mutableIntStateOf(api.getThermalModelPref()) }
    var previewSlip by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    val is2In = (widthMode == "2inch")
    val widthPrintArg = when (widthMode) {
        "4inch_832" -> "4inch_832"
        "4inch" -> "4inch_576"
        else -> "2inch"
    }

    fun applyQuickRange(mode: String) {
        val cal = Calendar.getInstance()
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val lastD = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val ym = "%04d-%02d".format(Locale.US, y, m)
        val td = today
        val pair = when (mode) {
            "today" -> td to td
            "month" -> "$ym-01" to "$ym-%02d".format(Locale.US, lastD)
            "1-10" -> "$ym-01" to "$ym-10"
            "11-20" -> "$ym-11" to "$ym-20"
            "21-end" -> "$ym-21" to "$ym-%02d".format(Locale.US, lastD)
            "1-15" -> "$ym-01" to "$ym-15"
            "16-end" -> "$ym-16" to "$ym-%02d".format(Locale.US, lastD)
            else -> "$ym-01" to td
        }
        dateFrom = pair.first
        dateTo = pair.second
        if (repTab == "shift") shiftDate = pair.second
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
            api.fetchProducerMonthlyReport(memCode, dateFrom, dateTo).onSuccess {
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
            api.fetchReportQuery(
                type = "overall_period",
                dateFrom = dateFrom,
                dateTo = dateTo,
                shift = overallShift,
                memCode = memCode
            ).onSuccess {
                isLoading = false
                overData = it
                previewSlip = formatOverallThermal(it, is2In, modelNo)
            }.onFailure {
                // Graceful fallback to older /api/mobile/reports/overall if server is pre-v2.11.11
                api.fetchOverallReport(dateFrom, dateTo, overallShift).onSuccess { fb ->
                    isLoading = false
                    overData = fb
                    previewSlip = formatOverallThermal(fb, is2In, modelNo)
                }.onFailure { e2 ->
                    isLoading = false
                    popupMsg = PopupMessage("Report Error", e2.message ?: "Failed to load overall report", isError = true)
                }
            }
        }
    }

    fun loadGenericQuery(rType: String, fm: String = feedMode) {
        hideKeypad()
        scope.launch {
            isLoading = true
            api.fetchReportQuery(
                type = rType,
                dateFrom = dateFrom,
                dateTo = dateTo,
                shift = overallShift,
                month = monthVal,
                memCode = memCode,
                detail = detailShift,
                feedMode = fm
            ).onSuccess {
                isLoading = false
                queryData = it
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Report Error", it.message ?: "Failed to load report (ensure Web ERP v2.11.11+)", isError = true)
            }
        }
    }

    fun loadAnalytics(mode: String = anMode, preset: String = anPreset) {
        hideKeypad()
        anMode = mode
        anPreset = preset
        scope.launch {
            isLoading = true
            api.fetchAnalyticsCompare(
                cmpMode = mode,
                preset = preset,
                monthA = anMonthA,
                monthB = anMonthB,
                aFrom = anAFrom,
                aTo = anATo,
                bFrom = anBFrom,
                bTo = anBTo
            ).onSuccess {
                isLoading = false
                anData = it
                val af = it.optString("a_from", "")
                val at = it.optString("a_to", "")
                val bf = it.optString("b_from", "")
                val bt = it.optString("b_to", "")
                if (af.isNotBlank()) anAFrom = af
                if (at.isNotBlank()) anATo = at
                if (bf.isNotBlank()) anBFrom = bf
                if (bt.isNotBlank()) anBTo = bt
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Analytics Error", it.message ?: "Failed to load analytics (ensure Web ERP v2.11.11+)", isError = true)
            }
        }
    }

    fun sendRowPdf(mcToSend: String, rKind: String) {
        scope.launch {
            isLoading = true
            val df = if (rKind == "shift_summary") shiftDate else dateFrom
            val dt = if (rKind == "shift_summary") shiftDate else dateTo
            api.sendMemberPdf(mcToSend, df, dt, rKind).onSuccess {
                isLoading = false
                popupMsg = PopupMessage("PDF Sent", it.optString("message", "Member A4 PDF sent via WhatsApp!"), isError = false)
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("PDF Failed", it.message ?: "Could not send PDF", isError = true)
            }
        }
    }

    LaunchedEffect(repTab) {
        when (repTab) {
            "shift" -> if (shiftData == null) loadShift() else previewSlip = formatShiftSummaryThermal(shiftData!!, is2In, modelNo)
            "overall" -> if (overData == null) loadOver() else previewSlip = formatOverallThermal(overData!!, is2In, modelNo)
            "producer" -> if (prodData != null) previewSlip = formatProducerMonthlyThermal(prodData!!, is2In, modelNo)
            "cattle_feed", "advance", "advance_individual", "day_book", "bank_report", "consolidation", "payout_completed" -> loadGenericQuery(repTab, feedMode)
            "analytics" -> if (anData == null) loadAnalytics(anMode, anPreset)
        }
    }

    LaunchedEffect(widthMode, modelNo) {
        api.setThermalModelPref(modelNo)
        if (repTab == "shift" && shiftData != null) previewSlip = formatShiftSummaryThermal(shiftData!!, is2In, modelNo)
        if (repTab == "overall" && overData != null) previewSlip = formatOverallThermal(overData!!, is2In, modelNo)
        if (repTab == "producer" && prodData != null) previewSlip = formatProducerMonthlyThermal(prodData!!, is2In, modelNo)
    }

    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    if (showPicker) {
        ProducerPickerDialog(
            members = members,
            onPick = { m ->
                memCode = m.memCode
                showPicker = false
                if (repTab == "producer") loadProd()
                else if (repTab == "advance_individual") loadGenericQuery("advance_individual")
            },
            onDismiss = { showPicker = false }
        )
    }

    val tier1Tabs = listOf(
        "shift" to "Shift Summary",
        "overall" to "Overall / Reg.",
        "cattle_feed" to "Cattle Feed",
        "advance" to "Advances",
        "advance_individual" to "Adv. (Ind.)"
    )
    val tier2Tabs = listOf(
        "producer" to "Member Bill",
        "all_bills" to "All Bills A4",
        "day_book" to "Day Book",
        "bank_report" to "Bank Payout",
        "consolidation" to "Consolidation",
        "payout_completed" to "Payout Done",
        "analytics" to "Analytics"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Professional 2-Tier Report Navigation Card + Quick Range Pills
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AmpsBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Milk Reports & Ledger Audit", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp)

                    // Tier 1: Thermal (2"/4") & A4 Eligible
                    Text("🧾 THERMAL (2\"/4\") & A4 REPORTS", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        tier1Tabs.forEach { (k, lbl) ->
                            val sel = repTab == k
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (sel) AmpsDairyGreen else AmpsSurfaceAlt)
                                    .clickable { repTab = k }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(lbl, color = if (sel) Color.White else AmpsDairyGreenDark, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }

                    HorizontalDivider(color = AmpsBorderSoft)

                    // Tier 2: A4 Statements, Accounts & Analytics
                    Text("📄 A4 STATEMENTS, ACCOUNTS & ANALYTICS", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1E40AF))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        tier2Tabs.forEach { (k, lbl) ->
                            val sel = repTab == k
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (sel) Color(0xFF1E40AF) else Color(0xFFEFF6FF))
                                    .clickable { repTab = k }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(lbl, color = if (sel) Color.White else Color(0xFF1E40AF), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }

                    // Quick Period Pills
                    if (repTab !in setOf("analytics", "all_bills")) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        ) {
                            listOf("today" to "Today", "month" to "This Month", "1-10" to "1–10", "11-20" to "11–20", "21-end" to "21–End", "1-15" to "1–15", "16-end" to "16–End").forEach { (qk, ql) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        applyQuickRange(qk)
                                        when (repTab) {
                                            "shift" -> loadShift()
                                            "overall" -> loadOver()
                                            "producer" -> if (memCode.isNotBlank()) loadProd()
                                            else -> loadGenericQuery(repTab, feedMode)
                                        }
                                    },
                                    label = { Text(ql, fontSize = 10.5.sp) }
                                )
                            }
                        }
                    }
                    AmpsRefreshBar(isLoading)
                }
            }
        }

        // ==================== TAB: SHIFT SUMMARY ====================
        if (repTab == "shift") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(value = shiftDate, onValueChange = { shiftDate = it }, label = { Text("Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1.2f))
                            Button(onClick = { loadShift() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp)) {
                                Text("Load", fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("AM", "PM", "ALL").forEach { s -> FilterChip(selected = shiftVal == s, onClick = { shiftVal = s; loadShift() }, label = { Text(s, fontSize = 11.sp) }) }
                            Spacer(Modifier.weight(1f))
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { detailShift = !detailShift }) {
                                Checkbox(checked = detailShift, onCheckedChange = { detailShift = it }, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Detailed", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (32c)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("3\"/80mm", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch_832", onClick = { widthMode = "4inch_832" }, label = { Text("4\" Wide", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2 Box", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { shiftData?.let { d -> onPrintThermal(widthPrintArg, "Shift_${shiftDate}_$shiftVal", formatShiftSummaryThermal(d, is2In, modelNo)) } },
                                enabled = shiftData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Thermal", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("shift_summary", "Shift_${shiftDate}_$shiftVal", mapOf("date" to shiftDate, "shift" to shiftVal, "detail" to if (detailShift) "1" else "0")) },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (detailShift) "📄 Detail A4" else "📄 Compact A4", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            shiftData?.let { sd ->
                val t = sd.optJSONObject("totals") ?: JSONObject()
                val arr = sd.optJSONArray("rows") ?: JSONArray()
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        RepMiniKpi("Entries", "${t.optInt("total_bills", arr.length())}", Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f))
                        RepMiniKpi("Total Ltr", "${"%.2f".format(Locale.US, t.optDouble("total_ltr"))} L", Color(0xFFF0FDF4), Color(0xFF15803D), Modifier.weight(1f))
                        RepMiniKpi("Avg F/S", "${"%.2f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.2f".format(Locale.US, t.optDouble("avg_snf"))}", Color(0xFFFEF3C7), Color(0xFFB45309), Modifier.weight(1f))
                        RepMiniKpi("Amount", "₹${"%.0f".format(Locale.US, t.optDouble("total_amount"))}", Color(0xFFECFDF5), Color(0xFF005344), Modifier.weight(1f))
                    }
                }
                if (previewSlip.isNotBlank()) {
                    item { SlipPreviewCard(previewSlip, is2In) }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Shift Entries (${arr.length()}) · Amber = 2nd Entry", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsNavy)
                            for (i in 0 until arr.length().coerceAtMost(120)) {
                                val r = arr.getJSONObject(i)
                                val is2nd = r.optBoolean("is_second_entry", false)
                                val mcR = r.optString("mem_code")
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = if (is2nd) Color(0xFFFFFBEB) else AmpsBg),
                                    border = BorderStroke(1.dp, if (is2nd) AmpsWarn else AmpsBorderSoft),
                                    shape = RoundedCornerShape(9.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("${i + 1}. #$mcR ${r.optString("member_name")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                                if (is2nd) {
                                                    Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(AmpsDairyGold).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                                        Text("2ND", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold)
                                                    }
                                                }
                                            }
                                            Text(
                                                "${r.optString("bill_no")} • ${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))} L • F:${r.optDouble("fat")} S:${r.optDouble("snf")} • ₹${"%.2f".format(Locale.US, r.optDouble("rate_per_ltr"))}/L",
                                                fontSize = 10.5.sp, color = AmpsMuted
                                            )
                                            if (detailShift) {
                                                Text(
                                                    "Can:${r.optString("can_no")} • CLR:${r.optDouble("lr_val")} • Wtr:${r.optDouble("water_pct")}% • KgF:${"%.3f".format(Locale.US, r.optDouble("kg_fat"))} • Inc:₹${"%.2f".format(Locale.US, r.optDouble("incentive_amount"))}",
                                                    fontSize = 10.sp, color = AmpsNavy
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("₹${"%.2f".format(Locale.US, r.optDouble("gross_amount"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = AmpsDairyGreen)
                                            Text("Send PDF", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D4ED8), modifier = Modifier.clickable { sendRowPdf(mcR, "shift_summary") })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB: OVERALL PERIOD / MONTHLY REGISTER ====================
        else if (repTab == "overall") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("BOTH", "AM", "PM").forEach { s -> FilterChip(selected = overallShift == s, onClick = { overallShift = s }, label = { Text(s, fontSize = 11.sp) }) }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = { loadOver() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen)) { Text("Load", fontWeight = FontWeight.Bold) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (32c)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("3\"/80mm", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch_832", onClick = { widthMode = "4inch_832" }, label = { Text("4\" Wide", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2 Box", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { overData?.let { d -> onPrintThermal(widthPrintArg, "Overall_${dateFrom}_$dateTo", formatOverallThermal(d, is2In, modelNo)) } },
                                enabled = overData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Thermal", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("overall_period", "Overall_${dateFrom}_$dateTo", mapOf("date_from" to dateFrom, "date_to" to dateTo, "shift" to overallShift)) },
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 Overall A4 PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            overData?.let { od ->
                val t = od.optJSONObject("totals") ?: JSONObject()
                val arr = od.optJSONArray("rows") ?: JSONArray()
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        RepMiniKpi("Members", "${t.optInt("total_mc", arr.length())}", Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f))
                        RepMiniKpi("Litres", "${"%.1f".format(Locale.US, t.optDouble("total_ltr"))} L", Color(0xFFF0FDF4), Color(0xFF15803D), Modifier.weight(1f))
                        RepMiniKpi("Avg F/S", "${"%.2f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.2f".format(Locale.US, t.optDouble("avg_snf"))}", Color(0xFFFEF3C7), Color(0xFFB45309), Modifier.weight(1f))
                        RepMiniKpi("Amount", "₹${"%.0f".format(Locale.US, t.optDouble("total_amount"))}", Color(0xFFECFDF5), Color(0xFF005344), Modifier.weight(1f))
                    }
                }
                if (previewSlip.isNotBlank()) {
                    item { SlipPreviewCard(previewSlip, is2In) }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Overall Period / Register (${arr.length()} members) · Avg Rate ₹${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}/L", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 12.5.sp)
                            for (i in 0 until arr.length().coerceAtMost(120)) {
                                val r = arr.getJSONObject(i)
                                val has2nd = r.optBoolean("has_second_entry", false)
                                val mcR = r.optString("mem_code")
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = if (has2nd) Color(0xFFFFFBEB) else AmpsBg),
                                    border = BorderStroke(1.dp, if (has2nd) AmpsWarn else AmpsBorderSoft),
                                    shape = RoundedCornerShape(9.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("${i + 1}. #$mcR ${r.optString("member_name")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk)
                                                if (has2nd) {
                                                    Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(AmpsDairyGold).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                                        Text("2ND", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold)
                                                    }
                                                }
                                            }
                                            Text(
                                                "${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))} L (${r.optInt("entries")} sh) • F:${"%.2f".format(Locale.US, r.optDouble("avg_fat"))} S:${"%.2f".format(Locale.US, r.optDouble("avg_snf"))} • ₹${"%.2f".format(Locale.US, r.optDouble("avg_rate"))}/L",
                                                fontSize = 10.5.sp, color = AmpsMuted
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("₹${"%.2f".format(Locale.US, r.optDouble("gross_amount"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = AmpsDairyGreen)
                                            Text("Send PDF", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D4ED8), modifier = Modifier.clickable { sendRowPdf(mcR, "overall_period") })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB: UNIFIED CATTLE FEED (RADIO: ALL / PAID / FREE / STOCK) ====================
        else if (repTab == "cattle_feed") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                        }
                        Text("Filter Mode:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("all" to "All (Paid+Free)", "paid" to "Paid Only", "free" to "Free Scheme", "stock" to "Feed Stock").forEach { (fk, fl) ->
                                FilterChip(
                                    selected = feedMode == fk,
                                    onClick = { feedMode = fk; loadGenericQuery("cattle_feed", fk) },
                                    label = { Text(fl, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = { loadGenericQuery("cattle_feed", feedMode) }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.weight(1f)) { Text("Load Feed Report") }
                            OutlinedButton(
                                onClick = { onPrintPdf("cattle_feed", "CattleFeed_${feedMode}_${dateFrom}", mapOf("date_from" to dateFrom, "date_to" to dateTo, "feed_mode" to feedMode)) },
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 A4 PDF", fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                    }
                }
            }
            queryData?.let { qd ->
                if (qd.optString("type") == "cattle_feed") {
                    val kpis = qd.optJSONArray("kpis") ?: JSONArray()
                    val arr = qd.optJSONArray("rows") ?: JSONArray()
                    if (kpis.length() > 0) {
                        item { DynamicKpiRow(kpis) }
                    }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Cattle Feed (${feedMode.uppercase(Locale.US)}) — ${arr.length()} rows", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsNavy)
                                for (i in 0 until arr.length().coerceAtMost(120)) {
                                    val r = arr.getJSONObject(i)
                                    val cat = r.optString("Category", "PAID")
                                    val isFree = cat.equals("FREE", ignoreCase = true)
                                    val isBoth = cat.contains("+")
                                    val bg = when {
                                        isFree -> Color(0xFFF0FDF4)
                                        isBoth -> Color(0xFFFFFBEB)
                                        else -> Color(0xFFEFF6FF)
                                    }
                                    val bdr = when {
                                        isFree -> Color(0xFF86EFAC)
                                        isBoth -> AmpsWarn
                                        else -> Color(0xFF93C5FD)
                                    }
                                    val fg = when {
                                        isFree -> Color(0xFF15803D)
                                        isBoth -> Color(0xFF92400E)
                                        else -> Color(0xFF1D4ED8)
                                    }
                                    Card(colors = CardDefaults.cardColors(containerColor = bg), border = BorderStroke(1.dp, bdr), shape = RoundedCornerShape(9.dp)) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                val titleTxt = if (feedMode == "stock") "${r.optInt("S_No", i + 1)}. ${r.optString("Product")}" else "${r.optInt("S_No", i + 1)}. #${r.optString("Member_Code")} ${r.optString("Member_Name")}"
                                                Text(titleTxt, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(fg.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                                                    Text(cat, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = fg)
                                                }
                                            }
                                            val subTxt = when (feedMode) {
                                                "free" -> "${r.optString("Date")} • ${r.optString("Product")} • ${r.optDouble("Free_Bags")} bag(s) • ₹0.00 (FREE)"
                                                "stock" -> "Stock: ${r.optDouble("Stock_Bags")} bags • Paid Iss: ${r.optDouble("Paid_Issued")} • Free Iss: ${r.optDouble("Free_Issued")} • Val: ₹${"%.0f".format(Locale.US, r.optDouble("Stock_Value_Rs"))}"
                                                "paid" -> "Paid Bags: ${r.optDouble("Paid_Bags")} • Supplied: ₹${"%.2f".format(Locale.US, r.optDouble("Feed_Supplied"))} • Paid: ₹${"%.2f".format(Locale.US, r.optDouble("Feed_Paid"))} • Due: ₹${"%.2f".format(Locale.US, r.optDouble("Balance_Due"))}"
                                                else -> "Paid:${r.optDouble("Paid_Bags")} | Free:${r.optDouble("Free_Bags")} | Sup:₹${"%.0f".format(Locale.US, r.optDouble("Feed_Supplied"))} | Due:₹${"%.0f".format(Locale.US, r.optDouble("Balance_Due"))}"
                                            }
                                            Text(subTxt, fontSize = 10.5.sp, color = AmpsMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== TAB: MEMBER MONTHLY BILL ====================
        else if (repTab == "producer") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = memCode, onValueChange = { memCode = it }, label = { Text("Member Code", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { showPicker = true }, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp)) { Text("Pick", fontWeight = FontWeight.Bold) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                        }
                        Button(onClick = { loadProd() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.fillMaxWidth()) { Text("Load Member Monthly Statement", fontWeight = FontWeight.Bold) }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = widthMode == "2inch", onClick = { widthMode = "2inch" }, label = { Text("2\" (32c)", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch", onClick = { widthMode = "4inch" }, label = { Text("3\"/80mm", fontSize = 11.sp) })
                            FilterChip(selected = widthMode == "4inch_832", onClick = { widthMode = "4inch_832" }, label = { Text("4\" Wide", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 1, onClick = { modelNo = 1 }, label = { Text("Model 1", fontSize = 11.sp) })
                            FilterChip(selected = modelNo == 2, onClick = { modelNo = 2 }, label = { Text("Model 2 Box", fontSize = 11.sp) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { prodData?.let { d -> onPrintThermal(widthPrintArg, "Prod_${memCode}_$dateFrom", formatProducerMonthlyThermal(d, is2In, modelNo)) } },
                                enabled = prodData != null,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.weight(1f)
                            ) { Text("🖨️ Thermal", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = { onPrintPdf("producer_monthly", "Producer_${memCode}_$dateFrom", mapOf("mem_code" to memCode, "date_from" to dateFrom, "date_to" to dateTo)) },
                                enabled = memCode.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 A4 Bill PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                        OutlinedButton(
                            onClick = { if (memCode.isNotBlank()) sendRowPdf(memCode, "producer_monthly") },
                            enabled = memCode.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("📤 Send Member A4 PDF on WhatsApp", fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                    }
                }
            }
            prodData?.optJSONObject("totals")?.let { t ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                RepMiniKpi("Litres", "${"%.2f".format(Locale.US, t.optDouble("total_ltr"))} L", Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f))
                                RepMiniKpi("Avg F/S", "${"%.2f".format(Locale.US, t.optDouble("avg_fat"))}/${"%.2f".format(Locale.US, t.optDouble("avg_snf"))}", Color(0xFFF5F3FF), Color(0xFF7C3AED), Modifier.weight(1f))
                                RepMiniKpi("Avg Rate", "₹${"%.2f".format(Locale.US, t.optDouble("avg_rate"))}", Color(0xFFFEF3C7), Color(0xFFB45309), Modifier.weight(1f))
                            }
                            HorizontalDivider(color = AmpsBorderSoft)
                            val inc = t.optDouble("total_incentive", 0.0)
                            val gross = t.optDouble("total_amount", 0.0)
                            val milk = t.optDouble("total_milk_amount", gross - inc)
                            Text("Milk Value: ₹${"%.2f".format(Locale.US, milk)}  +  Incentive: ₹${"%.2f".format(Locale.US, inc)}  =  Gross: ₹${"%.2f".format(Locale.US, gross)}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsInk)
                            Text("Less Advance: -₹${"%.2f".format(Locale.US, t.optDouble("adv_bal"))}  |  Less Feed: -₹${"%.2f".format(Locale.US, t.optDouble("feed_bal"))}", fontSize = 11.sp, color = AmpsDanger)
                            Text("NET PAYABLE: ₹${"%.2f".format(Locale.US, t.optDouble("net_payable"))}", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen)
                        }
                    }
                }
            }
            if (previewSlip.isNotBlank()) {
                item { SlipPreviewCard(previewSlip, is2In) }
            }
        }

        // ==================== TAB: ALL MONTHLY BILLS (A4 PDF) ====================
        else if (repTab == "all_bills") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("All Monthly Producer Bills (A4 PDF)", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 14.5.sp)
                        Text("Generates individual page-separated A4 monthly bills for every active producer with Avg FAT, Avg SNF, Avg Rate, separate Milk Value + Incentive, Advance & Cattle Feed deductions.", fontSize = 12.sp, color = AmpsMuted)
                        OutlinedTextField(value = monthVal, onValueChange = { monthVal = it }, label = { Text("Billing Month (YYYY-MM)", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = { onPrintPdf("all_monthly_bills", "All_Monthly_Bills_$monthVal", mapOf("month" to monthVal)) },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text("📄 Generate & Print All Monthly Bills (A4 PDF)", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        // ==================== TAB: ANALYTICS (MONTH-OVER-MONTH & DATE-TO-DATE) ====================
        else if (repTab == "analytics") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Comparison Analytics (Month & Date-to-Date)", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = anMode == "month", onClick = { loadAnalytics("month", "") }, label = { Text("Month vs Month", fontSize = 10.5.sp) })
                            FilterChip(selected = anPreset == "yesterday_today", onClick = { loadAnalytics("date", "yesterday_today") }, label = { Text("Yesterday → Today", fontSize = 10.5.sp) })
                            FilterChip(selected = anPreset == "last7_cur7", onClick = { loadAnalytics("date", "last7_cur7") }, label = { Text("Last 7d → Cur 7d", fontSize = 10.5.sp) })
                            FilterChip(selected = anPreset == "last15_cur15", onClick = { loadAnalytics("date", "last15_cur15") }, label = { Text("Last 15d → Cur 15d", fontSize = 10.5.sp) })
                            FilterChip(selected = anMode == "date" && anPreset.isEmpty(), onClick = { anMode = "date"; anPreset = "" }, label = { Text("Custom Dates", fontSize = 10.5.sp) })
                        }
                        if (anMode == "month") {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = anMonthA, onValueChange = { anMonthA = it }, label = { Text("Base (YYYY-MM)", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = anMonthB, onValueChange = { anMonthB = it }, label = { Text("Compare (YYYY-MM)", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = anAFrom, onValueChange = { anAFrom = it }, label = { Text("Period A From", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = anATo, onValueChange = { anATo = it }, label = { Text("Period A To", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = anBFrom, onValueChange = { anBFrom = it }, label = { Text("Period B From", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = anBTo, onValueChange = { anBTo = it }, label = { Text("Period B To", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        Button(onClick = { loadAnalytics(anMode, "") }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.fillMaxWidth()) {
                            Text("Compare Periods", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            anData?.let { ad ->
                val kp = ad.optJSONObject("kpis") ?: JSONObject()
                val sumArr = ad.optJSONArray("summary") ?: JSONArray()
                val gainArr = ad.optJSONArray("top_gainers") ?: JSONArray()
                val decArr = ad.optJSONArray("top_decliners") ?: JSONArray()
                val la = ad.optString("label_a")
                val lb = ad.optString("label_b")
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        val vd = kp.optDouble("vol_diff", 0.0)
                        val pd = kp.optDouble("payout_diff", 0.0)
                        val rd = kp.optDouble("rate_diff", 0.0)
                        RepMiniKpi("Vol Diff", "%+.1f L".format(Locale.US, vd), if (vd >= 0) AmpsSuccessSoft else AmpsDangerSoft, if (vd >= 0) AmpsSuccess else AmpsDanger, Modifier.weight(1f))
                        RepMiniKpi("Payout Diff", "%+.0f".format(Locale.US, pd), if (pd >= 0) AmpsSuccessSoft else AmpsDangerSoft, if (pd >= 0) AmpsSuccess else AmpsDanger, Modifier.weight(1f))
                        RepMiniKpi("Rate Diff", "%+.2f".format(Locale.US, rd), if (rd >= 0) AmpsSuccessSoft else AmpsDangerSoft, if (rd >= 0) AmpsSuccess else AmpsDanger, Modifier.weight(1f))
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Summary: $la vs $lb", fontWeight = FontWeight.ExtraBold, color = AmpsNavy, fontSize = 13.sp)
                            HorizontalDivider(color = AmpsBorderSoft)
                            for (i in 0 until sumArr.length()) {
                                val r = sumArr.getJSONObject(i)
                                val df = r.optDouble("diff", 0.0)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(r.optString("metric"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk, modifier = Modifier.weight(1.2f))
                                    Text("${r.optString("a")} → ${r.optString("b")}", fontSize = 11.sp, color = AmpsMuted, modifier = Modifier.weight(1.1f))
                                    Text("%+.1f%%".format(Locale.US, r.optDouble("pct", 0.0)), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (df >= 0) AmpsSuccess else AmpsDanger)
                                }
                            }
                        }
                    }
                }
                if (gainArr.length() > 0 || decArr.length() > 0) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("Top Gainers & Decliners ($la → $lb)", fontWeight = FontWeight.ExtraBold, color = AmpsNavy, fontSize = 13.sp)
                                for (i in 0 until gainArr.length()) {
                                    val g = gainArr.getJSONObject(i)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("▲ #${g.optString("code")} ${g.optString("name")}", fontSize = 11.5.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                        Text("+₹${"%.0f".format(Locale.US, g.optDouble("diff"))}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsSuccess)
                                    }
                                }
                                HorizontalDivider(color = AmpsBorderSoft)
                                for (i in 0 until decArr.length()) {
                                    val d = decArr.getJSONObject(i)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("▼ #${d.optString("code")} ${d.optString("name")}", fontSize = 11.5.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                        Text("₹${"%.0f".format(Locale.US, d.optDouble("diff"))}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== TABS: ADVANCES, ADVANCE (IND.), DAY BOOK, BANK PAYOUT, CONSOLIDATION, PAYOUT COMPLETED ====================
        else {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To Date", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                        }
                        if (repTab in setOf("advance_individual", "payout_completed")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = memCode, onValueChange = { memCode = it }, label = { Text("Member Code (Optional)", fontSize = 11.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { showPicker = true }, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp)) { Text("Pick", fontWeight = FontWeight.Bold) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = { loadGenericQuery(repTab, feedMode) }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.weight(1f)) {
                                Text("Load Report", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val pMap = mutableMapOf("date_from" to dateFrom, "date_to" to dateTo)
                                    if (memCode.isNotBlank()) pMap["mem_code"] = memCode
                                    onPrintPdf(repTab, "${repTab}_${dateFrom}_$dateTo", pMap)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("📄 A4 Print / PDF", fontWeight = FontWeight.Bold, color = AmpsNavy) }
                        }
                        if (repTab == "advance_individual" && memCode.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onPrintPdf("advance_history", "Adv_Continuity_$memCode", mapOf("mem_code" to memCode, "year" to "all")) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("📜 Full Monthly Continuity History (A4 PDF)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                        }
                    }
                }
            }

            queryData?.let { qd ->
                if (qd.optString("type") == repTab) {
                    val totalsObj = qd.optJSONObject("totals") ?: JSONObject()
                    val kpis = qd.optJSONArray("kpis") ?: JSONArray()
                    val arr = qd.optJSONArray("rows") ?: JSONArray()

                    // Draft Payout Alert for Bank Report & Consolidation Report
                    val draftAlert = totalsObj.optString("payout_draft_alert", "")
                    val statusNote = totalsObj.optString("payout_status_note", "")
                    if (draftAlert.isNotBlank()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)), border = BorderStroke(1.2.dp, AmpsDanger), shape = RoundedCornerShape(10.dp)) {
                                Text("⚠️ $draftAlert", color = Color(0xFF991B1B), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                            }
                        }
                    } else if (statusNote.isNotBlank()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF0FDF4)), border = BorderStroke(1.dp, Color(0xFF86EFAC)), shape = RoundedCornerShape(10.dp)) {
                                Text("✅ $statusNote", color = Color(0xFF166534), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(9.dp))
                            }
                        }
                    }

                    if (kpis.length() > 0) {
                        item { DynamicKpiRow(kpis) }
                    }

                    // DAY BOOK: 3 Separate Individual Cards (Milk Purchase, Cattle Feed, Producer Advances)
                    if (repTab == "day_book") {
                        val secs = totalsObj.optJSONArray("daybook_sections") ?: JSONArray()
                        for (si in 0 until secs.length()) {
                            val sec = secs.getJSONObject(si)
                            val sRows = sec.optJSONArray("rows") ?: JSONArray()
                            item {
                                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${sec.optString("title")} (${sRows.length()})", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 13.sp)
                                            Text(
                                                "Cr: ₹${"%.0f".format(Locale.US, sec.optDouble("tot_cr"))} | Dr: ₹${"%.0f".format(Locale.US, sec.optDouble("tot_dr"))}",
                                                fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy
                                            )
                                        }
                                        HorizontalDivider(color = AmpsBorderSoft)
                                        if (sRows.length() == 0) {
                                            Text("No entries in this head.", fontSize = 11.5.sp, color = AmpsMuted)
                                        } else {
                                            for (ri in 0 until sRows.length().coerceAtMost(80)) {
                                                val r = sRows.getJSONObject(ri)
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("${r.optInt("S_No")}. #${r.optString("Code")} ${r.optString("Name")}", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = AmpsInk)
                                                        Text("${r.optString("Date")} • ${r.optString("Ref")}", fontSize = 10.sp, color = AmpsMuted)
                                                    }
                                                    val cr = r.optDouble("Credit", 0.0)
                                                    val dr = r.optDouble("Debit", 0.0)
                                                    Text(
                                                        if (cr > 0) "+₹${"%.2f".format(Locale.US, cr)}" else "-₹${"%.2f".format(Locale.US, dr)}",
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 12.sp,
                                                        color = if (cr > 0) AmpsSuccess else AmpsDanger
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Standard Table Card for Advances, Advance Individual, Bank Payout, Consolidation, Payout Completed
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${repTab.replace("_", " ").uppercase(Locale.US)} (${arr.length()} rows)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsNavy)
                                    HorizontalDivider(color = AmpsBorderSoft)
                                    if (arr.length() == 0) {
                                        Text("No records found in selected period.", fontSize = 12.sp, color = AmpsMuted)
                                    } else {
                                        for (i in 0 until arr.length().coerceAtMost(120)) {
                                            val r = arr.getJSONObject(i)
                                            Card(colors = CardDefaults.cardColors(containerColor = AmpsBg), shape = RoundedCornerShape(8.dp)) {
                                                Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    when (repTab) {
                                                        "consolidation" -> {
                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text(r.optString("Particulars"), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                                Text("${"%.2f".format(Locale.US, r.optDouble("Value"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = AmpsDairyGreen)
                                                            }
                                                        }
                                                        "bank_report" -> {
                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text("${r.optInt("S_No", i + 1)}. #${r.optString("Member_Code")} ${r.optString("Member_Name")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                                Text("₹${"%.2f".format(Locale.US, r.optDouble("Net_Transfer"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = AmpsDairyGreen)
                                                            }
                                                            Text("Milk: ₹${"%.0f".format(Locale.US, r.optDouble("Milk_Amt"))} | Adv: -₹${"%.0f".format(Locale.US, r.optDouble("Less_Advance"))} | Feed: -₹${"%.0f".format(Locale.US, r.optDouble("Less_Feed"))}", fontSize = 10.5.sp, color = AmpsMuted)
                                                            Text("${r.optString("Bank_Name")} • A/C: ${r.optString("Account_No")} • IFSC: ${r.optString("IFSC")}", fontSize = 10.sp, color = AmpsNavy)
                                                        }
                                                        "advance_individual" -> {
                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text("${r.optString("Date")} • #${r.optString("Member_Code")} ${r.optString("Member_Name")}", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                                Text("Bal: ₹${"%.2f".format(Locale.US, r.optDouble("Running_Balance"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = AmpsDanger)
                                                            }
                                                            Text("Open: ₹${"%.0f".format(Locale.US, r.optDouble("Opening_Bal"))} | Given: +₹${"%.0f".format(Locale.US, r.optDouble("Advance_Given"))} | Rec: -₹${"%.0f".format(Locale.US, r.optDouble("Recovery"))}", fontSize = 10.5.sp, color = AmpsMuted)
                                                            Text("${r.optString("Voucher")} • Remarks: ${r.optString("Remarks")}", fontSize = 10.sp, color = AmpsNavy)
                                                        }
                                                        "payout_completed" -> {
                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text("#${r.optString("Code")} ${r.optString("Producer_Name")} [${r.optString("Status")}]", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                                Text("₹${"%.2f".format(Locale.US, r.optDouble("Net_Paid"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = AmpsDairyGreen)
                                                            }
                                                            Text("${r.optString("Period_From")}→${r.optString("Period_To")} • Gross:₹${"%.0f".format(Locale.US, r.optDouble("Gross_Amt"))} | Adv:-₹${"%.0f".format(Locale.US, r.optDouble("Less_Advance"))} | Feed:-₹${"%.0f".format(Locale.US, r.optDouble("Less_Feed"))}", fontSize = 10.5.sp, color = AmpsMuted)
                                                            val cd = r.optDouble("Custom_Debit", 0.0)
                                                            if (cd > 0.0) {
                                                                Text("Custom Debit: -₹${"%.2f".format(Locale.US, cd)} (${r.optString("Debit_Remarks")})", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7C3AED))
                                                            }
                                                        }
                                                        else -> {
                                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                Text("#${r.optString("Member_Code")} ${r.optString("Member_Name")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                                Text("Due: ₹${"%.2f".format(Locale.US, r.optDouble("Balance_Due"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = AmpsDanger)
                                                            }
                                                            Text("Given: ₹${"%.2f".format(Locale.US, r.optDouble("Total_Advance"))} • Recovery: ₹${"%.2f".format(Locale.US, r.optDouble("Total_Recovery"))}", fontSize = 10.5.sp, color = AmpsMuted)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Producer-Wise Purchase & Deduction Register directly below Consolidation Summary!
                        if (repTab == "consolidation") {
                            val creg = totalsObj.optJSONArray("consolidation_register") ?: JSONArray()
                            if (creg.length() > 0) {
                                item {
                                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Producer Purchase & Deduction Register (${creg.length()})", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 13.sp)
                                            for (i in 0 until creg.length().coerceAtMost(100)) {
                                                val cr = creg.getJSONObject(i)
                                                Card(colors = CardDefaults.cardColors(containerColor = AmpsBg), shape = RoundedCornerShape(8.dp)) {
                                                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                            Text("${cr.optInt("NO")}. #${cr.optString("Code")} ${cr.optString("Producer")}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsInk, modifier = Modifier.weight(1f))
                                                            Text("Net: ₹${"%.2f".format(Locale.US, cr.optDouble("Net_Payable"))}", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = AmpsDairyGreen)
                                                        }
                                                        Text(
                                                            "${"%.2f".format(Locale.US, cr.optDouble("Litres"))} L • F:${"%.2f".format(Locale.US, cr.optDouble("Avg_FAT"))} S:${"%.2f".format(Locale.US, cr.optDouble("Avg_SNF"))} • Gross:₹${"%.0f".format(Locale.US, cr.optDouble("Gross"))} | Adv:-₹${"%.0f".format(Locale.US, cr.optDouble("Less_Advance"))} | Feed:-₹${"%.0f".format(Locale.US, cr.optDouble("Less_Feed"))}",
                                                            fontSize = 10.sp, color = AmpsMuted
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun DynamicKpiRow(kpis: JSONArray) {
    val cnt = kpis.length().coerceAtMost(4)
    val palette = listOf(
        Color(0xFFEFF6FF) to Color(0xFF1D4ED8),
        Color(0xFFF0FDF4) to Color(0xFF15803D),
        Color(0xFFFEF3C7) to Color(0xFFB45309),
        Color(0xFFECFDF5) to Color(0xFF005344)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for (i in 0 until cnt) {
            val o = kpis.getJSONObject(i)
            val (bg, fg) = palette[i % palette.size]
            RepMiniKpi(o.optString("label"), o.optString("value"), bg, fg, Modifier.weight(1f))
        }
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
                fontSize = if (is2Inch) 12.sp else 9.5.sp,
                lineHeight = if (is2Inch) 15.5.sp else 12.5.sp,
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
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Black, color = fg, maxLines = 1)
    }
}
