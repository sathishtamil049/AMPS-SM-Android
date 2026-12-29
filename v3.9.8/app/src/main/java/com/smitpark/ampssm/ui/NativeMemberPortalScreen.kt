package com.smitpark.ampssm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import com.smitpark.ampssm.data.MobileAuthState
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun NativeMemberPortalScreen(
    auth: MobileAuthState,
    onPrintThermal: (widthMode: String, title: String, text: String) -> Unit,
    onPrintHtmlA4: (title: String, html: String) -> Unit,
    onLockNow: () -> Unit = {},
    onSavePin: (String?) -> Unit = {},
    onRequestBiometric: (() -> Unit)? = null,
    onRequestExitDialog: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()

    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var dateFrom by remember { mutableStateOf(todayIso.take(7) + "-01") }
    var dateTo by remember { mutableStateOf(todayIso) }
    var monthInput by remember { mutableStateOf(todayIso.take(7)) }
    var tab by remember { mutableStateOf("dash") } // dash | milk | advance | feed | products | reports | notif | password

    var portalData by remember { mutableStateOf<JSONObject?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }

    // Password change state
    var curPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confPwd by remember { mutableStateOf("") }
    var pinEnabled by remember { mutableStateOf(api.isPinEnabled()) }
    var bioEnabled by remember { mutableStateOf(api.isBiometricEnabled()) }
    var pinDraft by remember { mutableStateOf("") }
    var showPinDraft by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (tab != "dash") {
            tab = "dash"
        } else {
            onRequestExitDialog()
        }
    }

    fun load(mOverride: String = "") {
        scope.launch {
            isLoading = true
            api.fetchMemberPortal(dateFrom = dateFrom, dateTo = dateTo, month = mOverride).onSuccess { d ->
                isLoading = false
                portalData = d
                dateFrom = d.optString("date_from", dateFrom)
                dateTo = d.optString("date_to", dateTo)
            }.onFailure {
                isLoading = false
                popupMsg = PopupMessage("Load Failed", it.message ?: "Could not load member data", isError = true)
            }
        }
    }

    LaunchedEffect(Unit) { load() }
    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    val mem = portalData?.optJSONObject("member") ?: JSONObject()
    val dash = portalData?.optJSONObject("dashboard") ?: JSONObject()
    val milk = portalData?.optJSONObject("milk") ?: JSONObject()
    val adv = portalData?.optJSONObject("advance") ?: JSONObject()
    val feed = portalData?.optJSONObject("feed") ?: JSONObject()
    val prods = portalData?.optJSONObject("products") ?: JSONObject()
    val notifsArr = portalData?.optJSONArray("notifications") ?: JSONArray()
    val notifs = List(notifsArr.length()) { notifsArr.getJSONObject(it) }

    val isBmc = auth.memberRole.equals("bmc", true) || mem.optString("member_role").equals("bmc", true)
    val mustChg = mem.optBoolean("must_change_password", auth.mustChangePassword)

    fun setQuickPeriod(mode: String) {
        val cal = Calendar.getInstance()
        if (mode == "last_month") cal.add(Calendar.MONTH, -1)
        val ym = SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)
        val last = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val lastS = "%02d".format(Locale.US, last)
        monthInput = ym
        when (mode) {
            "1-10" -> { dateFrom = "$ym-01"; dateTo = "$ym-10" }
            "11-20" -> { dateFrom = "$ym-11"; dateTo = "$ym-20" }
            "21-end" -> { dateFrom = "$ym-21"; dateTo = "$ym-$lastS" }
            else -> { dateFrom = "$ym-01"; dateTo = "$ym-$lastS" }
        }
        load()
    }

    fun buildReportPrint(repType: String, mode: String) {
        val soc = auth.societyName.ifBlank { "AMPS-SM DAIRY" }
        val mLabel = "#${auth.username} ${auth.fullName}"
        if (mode == "a4") {
            val rowsHtml = when (repType) {
                "advance" -> {
                    val arr = adv.optJSONArray("rows") ?: JSONArray()
                    buildString {
                        append("<tr style='background:#f1f5f9;font-weight:bold;'><td>$dateFrom</td><td>OPENING</td><td>B/F</td><td>-</td><td>-</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, adv.optDouble("opening_balance"))}</td></tr>")
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            append("<tr><td>${r.optString("txn_date")}</td><td>${r.optString("voucher_no")}</td><td>${r.optString("txn_type")}</td><td style='text-align:right;'>${"%.2f".format(Locale.US, r.optDouble("advance_amt"))}</td><td style='text-align:right;'>${"%.2f".format(Locale.US, r.optDouble("recovery_amt"))}</td><td style='text-align:right;font-weight:bold;'>₹${"%.2f".format(Locale.US, r.optDouble("running_balance"))}</td></tr>")
                        }
                        append("<tr style='background:#eaf5ea;font-weight:bold;'><td colspan='3'>CLOSING</td><td style='text-align:right;'>+₹${"%.2f".format(Locale.US, adv.optDouble("total_advance"))}</td><td style='text-align:right;'>-₹${"%.2f".format(Locale.US, adv.optDouble("total_recovery"))}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, adv.optDouble("closing_balance"))}</td></tr>")
                    }
                }
                "feed" -> {
                    val arr = feed.optJSONArray("rows") ?: JSONArray()
                    (0 until arr.length()).joinToString("") { i ->
                        val r = arr.getJSONObject(i)
                        "<tr><td>${r.optString("txn_date")}</td><td>${r.optString("feed_name")}</td><td>${r.optString("category")}</td><td style='text-align:right;'>${r.optDouble("bags")}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("amount"))}</td></tr>"
                    }
                }
                "products" -> {
                    val arr = prods.optJSONArray("rows") ?: JSONArray()
                    (0 until arr.length()).joinToString("") { i ->
                        val r = arr.getJSONObject(i)
                        "<tr><td>${r.optString("sale_date")}</td><td>${r.optString("item_name")}</td><td style='text-align:right;'>${r.optDouble("qty")} ${r.optString("unit")}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}</td><td>${r.optString("payment_status")}</td></tr>"
                    }
                }
                "all" -> {
                    "<tr><td>1. ${if (isBmc) "BMC Dispatch" else "Milk Collection"}</td><td>${milk.optInt("count")} slips · ${"%.2f".format(Locale.US, milk.optDouble("total_ltr"))} L</td><td style='text-align:right;font-weight:bold;'>₹${"%.2f".format(Locale.US, milk.optDouble("total_amount"))}</td></tr>" +
                        "<tr><td>2. Advances (Continuity)</td><td>Open ₹${"%.0f".format(Locale.US, adv.optDouble("opening_balance"))} → Close</td><td style='text-align:right;font-weight:bold;'>₹${"%.2f".format(Locale.US, adv.optDouble("closing_balance"))}</td></tr>" +
                        "<tr><td>3. Cattle Feed</td><td>Paid ${feed.optDouble("paid_bags")} | Free ${feed.optDouble("free_bags")}</td><td style='text-align:right;font-weight:bold;'>₹${"%.2f".format(Locale.US, feed.optDouble("balance"))}</td></tr>" +
                        "<tr><td>4. Bought Products</td><td>${prods.optInt("count")} items (Due ₹${"%.0f".format(Locale.US, prods.optDouble("total_due"))})</td><td style='text-align:right;font-weight:bold;'>₹${"%.2f".format(Locale.US, prods.optDouble("total_amount"))}</td></tr>"
                }
                else -> {
                    val arr = milk.optJSONArray("rows") ?: JSONArray()
                    (0 until arr.length()).joinToString("") { i ->
                        val r = arr.getJSONObject(i)
                        "<tr><td>${r.optString("txn_date")}</td><td>${r.optString("shift")}</td><td style='text-align:right;'>${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))}</td><td style='text-align:right;'>${r.optDouble("fat")}</td><td style='text-align:right;'>${r.optDouble("snf")}</td><td style='text-align:right;'>₹${"%.2f".format(Locale.US, r.optDouble("amount"))}</td></tr>"
                    }
                }
            }
            val html = "<html><head><style>body{font-family:Arial,sans-serif;font-size:11px;margin:14px;}h2{color:#005344;margin:0 0 4px;}table{width:100%;border-collapse:collapse;margin-top:8px;}th,td{border:1px solid #cbd5e1;padding:4px 6px;}th{background:#005344;color:#fff;text-align:left;}</style></head><body>" +
                "<h2>$soc — ${repType.uppercase(Locale.US)} REPORT</h2>" +
                "<div>Member: <b>$mLabel</b> | Period: $dateFrom to $dateTo</div>" +
                "<table><tbody>$rowsHtml</tbody></table></body></html>"
            onPrintHtmlA4("Member_${repType}_$dateFrom", html)
        } else {
            val cols = if (mode == "2inch") 32 else 48
            val sep = "-".repeat(cols)
            val txt = buildString {
                appendLine(soc.uppercase(Locale.US).take(cols))
                appendLine("${repType.uppercase(Locale.US)} REPORT ($dateFrom..$dateTo)")
                appendLine(mLabel.take(cols))
                appendLine(sep)
                when (repType) {
                    "advance" -> {
                        appendLine("OPENING : Rs.${"%.2f".format(Locale.US, adv.optDouble("opening_balance"))}")
                        appendLine("ADVANCE : +Rs.${"%.2f".format(Locale.US, adv.optDouble("total_advance"))}")
                        appendLine("RECOVERY: -Rs.${"%.2f".format(Locale.US, adv.optDouble("total_recovery"))}")
                        appendLine("CLOSING : Rs.${"%.2f".format(Locale.US, adv.optDouble("closing_balance"))}")
                    }
                    "feed" -> {
                        appendLine("PAID BAGS: ${feed.optDouble("paid_bags")} | FREE: ${feed.optDouble("free_bags")}")
                        appendLine("FEED AMT : Rs.${"%.2f".format(Locale.US, feed.optDouble("total_sales"))}")
                        appendLine("FEED BAL : Rs.${"%.2f".format(Locale.US, feed.optDouble("balance"))}")
                    }
                    "products" -> {
                        appendLine("ITEMS : ${prods.optInt("count")} | QTY: ${prods.optDouble("total_qty")}")
                        appendLine("TOTAL : Rs.${"%.2f".format(Locale.US, prods.optDouble("total_amount"))}")
                        appendLine("DUE   : Rs.${"%.2f".format(Locale.US, prods.optDouble("total_due"))}")
                    }
                    "all" -> {
                        appendLine("MILK/DSP: ${"%.2f".format(Locale.US, milk.optDouble("total_ltr"))}L  Rs.${"%.2f".format(Locale.US, milk.optDouble("total_amount"))}")
                        appendLine("ADV BAL : Rs.${"%.2f".format(Locale.US, adv.optDouble("closing_balance"))}")
                        appendLine("FEED BAL: Rs.${"%.2f".format(Locale.US, feed.optDouble("balance"))}")
                        appendLine("PROD DUE: Rs.${"%.2f".format(Locale.US, prods.optDouble("total_due"))}")
                    }
                    else -> {
                        appendLine("ENTRIES: ${milk.optInt("count")} | QTY: ${"%.2f".format(Locale.US, milk.optDouble("total_ltr"))} L")
                        appendLine("AVG F/S: ${milk.optDouble("avg_fat")}/${milk.optDouble("avg_snf")}")
                        appendLine("AMOUNT : Rs.${"%.2f".format(Locale.US, milk.optDouble("total_amount"))}")
                    }
                }
                appendLine(sep)
            }
            onPrintThermal(mode, "Member_${repType}_$dateFrom", txt)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(AmpsBg)) {
        // Dark Dairy Green Portal Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(AmpsDairyGreenDark, AmpsDairyGreen, AmpsDairyGreenLight)))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (isBmc) "🚚 BMC / Buyer Portal" else "🥛 Producer Portal",
                    color = AmpsDairyGreenSoft,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "#${auth.username}  ${auth.fullName}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(auth.societyName, color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { tab = "notif" },
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                ) { Text("🔔 ${notifs.size}", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onLockNow,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                ) { Text("🔒", color = Color.White, fontSize = 12.sp) }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    shape = RoundedCornerShape(999.dp)
                ) { Text("Logout", fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // Scrollable Module Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "dash" to "🏠 Home",
                "milk" to (if (isBmc) "🚚 Dispatch" else "🥛 Milk"),
                "advance" to "💳 Advance",
                "feed" to "🌾 Feed",
                "products" to "🛍 Products",
                "reports" to "📊 Reports",
                "notif" to "🔔 Alerts",
                "password" to "🔐 Security"
            ).forEach { (k, lbl) ->
                FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold) })
            }
        }

        AmpsRefreshBar(isLoading)

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (mustChg && tab != "password") {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = AmpsWarnSoft), border = BorderStroke(1.dp, AmpsWarnBorder), shape = RoundedCornerShape(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Please update your initial password for account security.", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF92400E), modifier = Modifier.weight(1f))
                            TextButton(onClick = { tab = "password" }) { Text("Change", color = AmpsDairyGreen, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp) }
                        }
                    }
                }
            }

            // Shared Date-to-Date / Month Filter Card (shown on all data/report tabs)
            if (tab !in setOf("notif", "password")) {
                item {
                    AmpsDairyCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("this_month" to "This Month", "1-10" to "1-10", "11-20" to "11-20", "21-end" to "21-End", "last_month" to "Last Month").forEach { (k, lbl) ->
                                FilterChip(selected = false, onClick = { setQuickPeriod(k) }, label = { Text(lbl, fontSize = 10.5.sp) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("From", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("To", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.height(50.dp)) { Text("Go", fontSize = 12.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = monthInput, onValueChange = { monthInput = it }, label = { Text("Or Month (YYYY-MM)", fontSize = 10.5.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { load(mOverride = monthInput.trim()) }, modifier = Modifier.height(50.dp)) { Text("Load Month", fontSize = 11.sp) }
                        }
                    }
                }
            }

            when (tab) {
                "dash" -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            AmpsAnimatedKpiCard(if (isBmc) "TODAY DISPATCH" else "TODAY MILK", "${"%.2f".format(Locale.US, dash.optDouble("today_ltr"))} L", AmpsDairyGreen, Modifier.weight(1f), subtitle = "₹${"%.0f".format(Locale.US, dash.optDouble("today_amt"))}")
                            AmpsAnimatedKpiCard(if (isBmc) "MONTH DISPATCH" else "MONTH MILK", "${"%.2f".format(Locale.US, dash.optDouble("month_ltr"))} L", AmpsDairyGreenLight, Modifier.weight(1f), subtitle = "₹${"%.0f".format(Locale.US, dash.optDouble("month_amt"))}")
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            AmpsAnimatedKpiCard("ADVANCE BAL", "₹${"%.0f".format(Locale.US, dash.optDouble("advance_balance"))}", AmpsDanger, Modifier.weight(1f), subtitle = "Continuity Closing")
                            AmpsAnimatedKpiCard("FEED BAL", "₹${"%.0f".format(Locale.US, dash.optDouble("feed_balance"))}", AmpsWarn, Modifier.weight(1f), subtitle = "Products Due ₹${"%.0f".format(Locale.US, dash.optDouble("products_due"))}")
                        }
                    }
                    item {
                        AmpsDairyCard {
                            Text("Latest Notifications (${notifs.size})", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                            if (notifs.isEmpty()) {
                                Text("No active notifications.", fontSize = 12.sp, color = AmpsMuted)
                            } else {
                                notifs.take(3).forEach { n ->
                                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AmpsDairyGreenSoft).padding(8.dp)) {
                                        Text(n.optString("title"), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsDairyGreen)
                                        Text(n.optString("message"), fontSize = 11.5.sp, color = AmpsInk)
                                    }
                                }
                            }
                        }
                    }
                }
                "milk" -> {
                    item {
                        AmpsDairyCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${milk.optInt("count")} Entries · ${"%.2f".format(Locale.US, milk.optDouble("total_ltr"))} L", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                                Text("₹${"%.2f".format(Locale.US, milk.optDouble("total_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 14.sp)
                            }
                            Text("Avg FAT ${milk.optDouble("avg_fat")}% · SNF ${milk.optDouble("avg_snf")}% · Rate ₹${milk.optDouble("avg_rate")}/L", fontSize = 11.sp, color = AmpsMuted)
                        }
                    }
                    val arr = milk.optJSONArray("rows") ?: JSONArray()
                    val mList = List(arr.length()) { arr.getJSONObject(it) }
                    items(mList) { r ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("${r.optString("txn_date")} (${r.optString("shift")}) · ${r.optString("animal_type")}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                    Text("${"%.2f".format(Locale.US, r.optDouble("qty_ltr"))} L · FAT ${r.optDouble("fat")} / SNF ${r.optDouble("snf")} · ₹${r.optDouble("rate_per_ltr")}/L", fontSize = 11.sp, color = AmpsMuted)
                                }
                                Text("₹${"%.2f".format(Locale.US, r.optDouble("amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 13.5.sp)
                            }
                        }
                    }
                }
                "advance" -> {
                    item {
                        AmpsDairyCard {
                            Text("Advance Running Continuity ($dateFrom to $dateTo)", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Opening B/F: ₹${"%.2f".format(Locale.US, adv.optDouble("opening_balance"))}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Closing C/F: ₹${"%.2f".format(Locale.US, adv.optDouble("closing_balance"))}", fontSize = 13.sp, fontWeight = FontWeight.Black, color = AmpsDairyGreen)
                            }
                            Text("Given: +₹${"%.2f".format(Locale.US, adv.optDouble("total_advance"))}  |  Recovered: -₹${"%.2f".format(Locale.US, adv.optDouble("total_recovery"))}", fontSize = 11.5.sp, color = AmpsMuted)
                        }
                    }
                    val arr = adv.optJSONArray("rows") ?: JSONArray()
                    val aList = List(arr.length()) { arr.getJSONObject(it) }
                    items(aList) { r ->
                        val isAdv = r.optString("txn_type").equals("advance", true)
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.optString("txn_date")} · ${r.optString("txn_type").uppercase(Locale.US)}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (isAdv) AmpsDanger else AmpsDairyGreen)
                                    Text("${r.optString("voucher_no")} ${r.optString("remarks")}", fontSize = 11.sp, color = AmpsMuted)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${if (isAdv) "+" else "-"}₹${"%.2f".format(Locale.US, r.optDouble("amount"))}", fontWeight = FontWeight.Bold, color = if (isAdv) AmpsDanger else AmpsDairyGreen, fontSize = 12.5.sp)
                                    Text("Bal: ₹${"%.2f".format(Locale.US, r.optDouble("running_balance"))}", fontWeight = FontWeight.Black, color = AmpsInk, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
                "feed" -> {
                    item {
                        AmpsDairyCard {
                            Text("Cattle Feed: Paid ${feed.optDouble("paid_bags")} bags · Free ${feed.optDouble("free_bags")} bags", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                            Text("Period Sales: ₹${"%.2f".format(Locale.US, feed.optDouble("total_sales"))} · Net Balance: ₹${"%.2f".format(Locale.US, feed.optDouble("balance"))}", fontSize = 11.5.sp, color = AmpsMuted)
                        }
                    }
                    val arr = feed.optJSONArray("rows") ?: JSONArray()
                    val fList = List(arr.length()) { arr.getJSONObject(it) }
                    items(fList) { r ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.optString("feed_name")} [${r.optString("category")}]", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                    Text("${r.optString("txn_date")} · ${r.optDouble("bags")} bags", fontSize = 11.sp, color = AmpsMuted)
                                }
                                Text("₹${"%.2f".format(Locale.US, r.optDouble("amount"))}", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                            }
                        }
                    }
                }
                "products" -> {
                    item {
                        AmpsDairyCard {
                            Text("Bought Products (${prods.optInt("count")} items)", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                            Text("Total: ₹${"%.2f".format(Locale.US, prods.optDouble("total_amount"))} · Paid: ₹${"%.2f".format(Locale.US, prods.optDouble("total_paid"))} · Due: ₹${"%.2f".format(Locale.US, prods.optDouble("total_due"))}", fontSize = 11.5.sp, color = AmpsMuted)
                        }
                    }
                    val arr = prods.optJSONArray("rows") ?: JSONArray()
                    val pList = List(arr.length()) { arr.getJSONObject(it) }
                    items(pList) { r ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AmpsBorder)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.optString("item_name")} (${r.optDouble("qty")} ${r.optString("unit")})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                    Text("${r.optString("sale_date")} · ${r.optString("payment_status")}", fontSize = 11.sp, color = AmpsMuted)
                                }
                                Text("₹${"%.2f".format(Locale.US, r.optDouble("total_amount"))}", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.sp)
                            }
                        }
                    }
                }
                "reports" -> {
                    listOf(
                        Triple("milk", if (isBmc) "🚚 BMC Dispatch Report" else "🥛 Milk Collection Report", "${milk.optInt("count")} entries · ${"%.2f".format(Locale.US, milk.optDouble("total_ltr"))} L · ₹${"%.2f".format(Locale.US, milk.optDouble("total_amount"))}"),
                        Triple("advance", "💳 Advance Report (With Continuity)", "Open ₹${"%.0f".format(Locale.US, adv.optDouble("opening_balance"))} → Close ₹${"%.0f".format(Locale.US, adv.optDouble("closing_balance"))}"),
                        Triple("feed", "🌾 Cattle Feed Report", "Paid ${feed.optDouble("paid_bags")} bags · Free ${feed.optDouble("free_bags")} bags"),
                        Triple("products", "🛍 Bought Products Report", "${prods.optInt("count")} items · ₹${"%.2f".format(Locale.US, prods.optDouble("total_amount"))}"),
                        Triple("all", "📑 All-in-One Consolidated Statement", "Milk, Advance Continuity, Feed & Bought Products combined")
                    ).forEach { (rk, rTitle, rSub) ->
                        item {
                            AmpsDairyCard {
                                Text(rTitle, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 14.sp)
                                Text(rSub, fontSize = 11.5.sp, color = AmpsMuted)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = { buildReportPrint(rk, "2inch") }, modifier = Modifier.weight(1f)) { Text("🖨 2\"", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { buildReportPrint(rk, "4inch") }, modifier = Modifier.weight(1f)) { Text("🖨 4\"", fontSize = 11.sp) }
                                    Button(onClick = { buildReportPrint(rk, "a4") }, colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen), modifier = Modifier.weight(1.2f)) { Text("📄 A4 PDF", fontSize = 11.sp) }
                                }
                            }
                        }
                    }
                }
                "notif" -> {
                    if (notifs.isEmpty()) {
                        item { AmpsDairyCard { Text("No active notifications for your account.", color = AmpsMuted, fontSize = 12.5.sp) } }
                    }
                    items(notifs) { n ->
                        AmpsDairyCard {
                            Text(n.optString("title"), fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                            Text(n.optString("message"), fontSize = 12.sp, color = AmpsInk)
                            Text(n.optString("created_at"), fontSize = 10.sp, color = AmpsMuted)
                        }
                    }
                }
                "password" -> {
                    item {
                        AmpsDairyCard {
                            Text("🔐 Quick 4-Digit PIN & Fingerprint Unlock", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.sp)
                            Text(
                                if (pinEnabled) "Quick PIN Lock is ACTIVE — unlock with your 4-digit PIN or Fingerprint."
                                else "Set a 4-digit Security PIN for fast, secure unlock without re-typing your password.",
                                fontSize = 11.5.sp,
                                color = AmpsMuted
                            )
                            FourDigitPinBoxes(
                                pin = pinDraft,
                                onPinChange = { pinDraft = it },
                                showPin = showPinDraft,
                                onToggleShow = { showPinDraft = !showPinDraft },
                                onAutoComplete = { p4 ->
                                    onSavePin(p4)
                                    api.setCompletedQuickAuthPrompt(true)
                                    pinEnabled = true
                                    pinDraft = ""
                                    popupMsg = PopupMessage("Security PIN Saved", "4-digit Security PIN enabled for quick unlock.")
                                }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    enabled = pinDraft.length == 4,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    onClick = {
                                        onSavePin(pinDraft)
                                        api.setCompletedQuickAuthPrompt(true)
                                        pinEnabled = true
                                        pinDraft = ""
                                        popupMsg = PopupMessage("Security PIN Saved", "4-digit Security PIN updated.")
                                    }
                                ) { Text("Save 4-Digit PIN", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                if (pinEnabled) {
                                    OutlinedButton(
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(44.dp),
                                        onClick = {
                                            onSavePin(null)
                                            pinEnabled = false
                                            popupMsg = PopupMessage("PIN Disabled", "Quick PIN lock turned off.")
                                        }
                                    ) { Text("Disable", fontSize = 11.5.sp, color = AmpsDanger) }
                                }
                            }
                            if (onRequestBiometric != null) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.2.dp, AmpsDairyGreen),
                                    modifier = Modifier.fillMaxWidth().height(44.dp),
                                    onClick = {
                                        bioEnabled = true
                                        api.setBiometricEnabled(true)
                                        onRequestBiometric()
                                    }
                                ) {
                                    Text(
                                        if (bioEnabled) "✓ Fingerprint Unlock Enabled (Tap to Test)" else "🔒 Enable Fingerprint Unlock",
                                        color = AmpsDairyGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                    item {
                        AmpsDairyCard {
                            Text("🔑 Change Portal Password", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.sp)
                            Text("Login ID: ${auth.username} (or your registered mobile)", fontSize = 11.5.sp, color = AmpsMuted)
                            OutlinedTextField(value = curPwd, onValueChange = { curPwd = it }, label = { Text("Current Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newPwd, onValueChange = { newPwd = it }, label = { Text("New Password (min 4 chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = confPwd, onValueChange = { confPwd = it }, label = { Text("Confirm New Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            AmpsPrimaryButton(
                                text = "Update Password",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (newPwd.length < 4 || newPwd != confPwd) {
                                        popupMsg = PopupMessage("Invalid Password", "Password must be at least 4 characters and match confirmation.", isError = true)
                                        return@AmpsPrimaryButton
                                    }
                                    busyText = "Updating password..."
                                    scope.launch {
                                        api.changeMemberPassword(curPwd, newPwd).onSuccess { msg ->
                                            busyText = null; curPwd = ""; newPwd = ""; confPwd = ""
                                            popupMsg = PopupMessage("Password Updated", msg)
                                            load()
                                        }.onFailure {
                                            busyText = null
                                            popupMsg = PopupMessage("Update Failed", it.message ?: "Failed", isError = true)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
