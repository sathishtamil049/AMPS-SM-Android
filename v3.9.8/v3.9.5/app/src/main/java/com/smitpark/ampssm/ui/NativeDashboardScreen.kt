package com.smitpark.ampssm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

@Composable
fun NativeDashboardScreen(
    onNavigate: (String) -> Unit = {}
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<JSONObject?>(null) }
    var selectedDayIdx by remember { mutableStateOf(-1) }
    var isLoading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchDashboardSummary().onSuccess { isLoading = false; summary = it; err = "" }
                .onFailure { isLoading = false; err = it.message ?: "Failed to load dashboard" }
        }
    }
    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmpsBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val s = summary
        if (s != null) {
            val t = s.optJSONObject("today_stats") ?: JSONObject()
            val m = s.optJSONObject("month_stats") ?: JSONObject()
            val trendArr = s.optJSONArray("trend_7d") ?: JSONArray()
            val trend = List(trendArr.length()) { trendArr.getJSONObject(it) }
            val topArr = s.optJSONArray("top_producers") ?: JSONArray()
            val topList = List(topArr.length()) { topArr.getJSONObject(it) }
            val recArr = s.optJSONArray("recent_entries") ?: JSONArray()
            val recList = List(recArr.length()) { recArr.getJSONObject(it) }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(AmpsDairyGreenDark, AmpsDairyGreen, AmpsDairyGreenLight)))
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Dairy Executive Dashboard", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                    Text("${s.optString("today")} · Month ${s.optString("month")}", color = AmpsMint, fontSize = 11.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .clickable { load() }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("↻ Refresh", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(10.dp)
                                ) {
                                    Text("TODAY MILK", color = AmpsMint, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    Text("%.2f L".format(Locale.US, t.optDouble("ltr")), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                    Text("${t.optInt("bills")} bills", color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(10.dp)
                                ) {
                                    Text("TODAY PAYABLE", color = AmpsMint, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    Text("₹%.0f".format(Locale.US, t.optDouble("amt")), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                    Text("Month: %.1f L".format(Locale.US, m.optDouble("ltr")), color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            item { AmpsRefreshBar(isLoading && summary != null) }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AmpsBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Quick Modules", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            DashQuickTile("🥛", "Collection", AmpsDairyGreenSoft, AmpsDairyGreen, Modifier.weight(1f)) { onNavigate("purchase") }
                            DashQuickTile("🚚", "Dispatch", Color(0xFFFFF7E6), Color(0xFFEA580C), Modifier.weight(1f)) { onNavigate("dispatch") }
                            DashQuickTile("🛍", "Prod Sales", Color(0xFFE6F7F5), AmpsDairyGreenLight, Modifier.weight(1f)) { onNavigate("product_sales") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            DashQuickTile("👥", "Members", Color(0xFFEFF6FF), Color(0xFF1D4ED8), Modifier.weight(1f)) { onNavigate("members") }
                            DashQuickTile("🌾", "Cattle Feed", Color(0xFFFEF3C7), Color(0xFFB45309), Modifier.weight(1f)) { onNavigate("feed") }
                            DashQuickTile("📦", "Prod Stock", Color(0xFFF3E8FF), Color(0xFF7C3AED), Modifier.weight(1f)) { onNavigate("product_stock") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            DashQuickTile("📊", "Reports", Color(0xFFEEF2FF), Color(0xFF4F46E5), Modifier.weight(1f)) { onNavigate("reports") }
                            DashQuickTile("💹", "Profit/Loss", Color(0xFFECFDF5), Color(0xFF15803D), Modifier.weight(1f)) { onNavigate("profit_loss") }
                            DashQuickTile("⚙", "Hardware", Color(0xFFFEE2E2), Color(0xFFDC2626), Modifier.weight(1f)) { onNavigate("diag") }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DashKpiBox("PRODUCERS", "${s.optInt("members_count")}", AmpsDairyGreen, Modifier.weight(1f))
                    DashKpiBox("ADVANCE DUE", "₹${"%.0f".format(Locale.US, s.optDouble("advance_due"))}", AmpsDanger, Modifier.weight(1f))
                    DashKpiBox("FEED DUE", "₹${"%.0f".format(Locale.US, s.optDouble("cattle_feed_due"))}", AmpsWarn, Modifier.weight(1f))
                }
            }
            item {
                val tdDisp = s.optJSONObject("today_dispatch") ?: JSONObject()
                val tdPs = s.optJSONObject("today_product_sales") ?: JSONObject()
                val lowStk = s.optInt("low_stock_cnt", 0)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DashKpiBox("DISPATCH", "${"%.1f".format(Locale.US, tdDisp.optDouble("ltr"))} L", Color(0xFFEA580C), Modifier.weight(1f))
                    DashKpiBox("PROD SALES", "₹${"%.0f".format(Locale.US, tdPs.optDouble("amt"))}", AmpsDairyGreenLight, Modifier.weight(1f))
                    DashKpiBox("LOW STOCK", "$lowStk items", if (lowStk > 0) AmpsDanger else AmpsDairyGreen, Modifier.weight(1f))
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AmpsBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("7-Day AM / PM Milk Trend (Tap bar)", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                        val maxV = (trend.maxOfOrNull { it.optDouble("am_ltr", 0.0) + it.optDouble("pm_ltr", 0.0) } ?: 1.0).coerceAtLeast(1.0)
                        Row(
                            modifier = Modifier.fillMaxWidth().height(155.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            trend.forEachIndexed { idx, d ->
                                val am = d.optDouble("am_ltr", 0.0)
                                val pm = d.optDouble("pm_ltr", 0.0)
                                val tot = am + pm
                                val pmTarget = ((pm / maxV) * 105.0).toInt().coerceAtLeast(if (pm > 0) 4 else 0).dp
                                val amTarget = ((am / maxV) * 105.0).toInt().coerceAtLeast(if (am > 0) 4 else 0).dp
                                val pmAnimH by animateDpAsState(targetValue = pmTarget, animationSpec = tween(durationMillis = 220), label = "pmBar_$idx")
                                val amAnimH by animateDpAsState(targetValue = amTarget, animationSpec = tween(durationMillis = 220), label = "amBar_$idx")
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1f).clickable { selectedDayIdx = if (selectedDayIdx == idx) -1 else idx }
                                ) {
                                    Text("%.0f".format(Locale.US, tot), fontSize = 9.5.sp, fontWeight = if (selectedDayIdx == idx) FontWeight.Black else FontWeight.Bold, color = if (selectedDayIdx == idx) AmpsDairyGreen else AmpsInk)
                                    if (pm > 0) Box(modifier = Modifier.width(if (selectedDayIdx == idx) 28.dp else 22.dp).height(pmAnimH).background(AmpsDairyGreenLight, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                                    if (am > 0) Box(modifier = Modifier.width(if (selectedDayIdx == idx) 28.dp else 22.dp).height(amAnimH).background(AmpsDairyGreen))
                                    Text(d.optString("label"), fontSize = 9.5.sp, color = if (selectedDayIdx == idx) AmpsDairyGreen else AmpsMuted, fontWeight = if (selectedDayIdx == idx) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = selectedDayIdx in trend.indices,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val d = trend.getOrNull(selectedDayIdx) ?: JSONObject()
                            Card(colors = CardDefaults.cardColors(containerColor = AmpsDairyGreenDark), shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${formatIsoToDisplay(d.optString("date"))} Breakdown", color = AmpsMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("AM: ${"%.2f".format(Locale.US, d.optDouble("am_ltr"))} L (${d.optInt("am_bills")} bills) · ₹${"%.2f".format(Locale.US, d.optDouble("am_amt"))}", color = Color.White, fontSize = 11.5.sp)
                                    Text("PM: ${"%.2f".format(Locale.US, d.optDouble("pm_ltr"))} L (${d.optInt("pm_bills")} bills) · ₹${"%.2f".format(Locale.US, d.optDouble("pm_amt"))}", color = Color.White, fontSize = 11.5.sp)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("■ AM Shift", color = AmpsDairyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("■ PM Shift", color = AmpsDairyGreenLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (topList.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, AmpsBorder),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("Top Producers (${s.optString("month")})", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp)
                            topList.forEachIndexed { idx, p ->
                                if (idx > 0) HorizontalDivider(color = AmpsBorderSoft)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("#${p.optString("mem_code")}  ${p.optString("name")}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("${"%.1f".format(Locale.US, p.optDouble("ltr"))} L · ₹${"%.0f".format(Locale.US, p.optDouble("amt"))}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                                }
                            }
                        }
                    }
                }
            }

            if (recList.isNotEmpty()) {
                item { Text("Recent Milk Collection Entries", fontWeight = FontWeight.Bold, color = AmpsDairyGreen, fontSize = 13.5.sp) }
                items(recList) { r ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AmpsBorder)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(11.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("#${r.optString("mem_code")}  ${r.optString("member_name")} (${r.optString("shift")})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                Text("${r.optString("bill_no")} · ${r.optString("proc_date")} · ${"%.3f".format(Locale.US, r.optDouble("qty_ltr"))} L · F:${r.optDouble("fat")} S:${r.optDouble("snf")}", fontSize = 11.sp, color = AmpsMuted)
                            }
                            Text("₹${"%.2f".format(Locale.US, r.optDouble("gross_amount"))}", fontWeight = FontWeight.Black, color = AmpsDairyGreen, fontSize = 13.5.sp)
                        }
                    }
                }
            }
        } else if (err.isNotBlank()) {
            item { Text(err, color = AmpsDanger, fontWeight = FontWeight.SemiBold) }
        } else {
            item { AmpsLoadingCard("Loading live dashboard...") }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun DashQuickTile(
    icon: String,
    label: String,
    tintBg: Color,
    tintFg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tintBg.copy(alpha = 0.55f))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tintBg),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, fontSize = 16.sp)
        }
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = tintFg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DashKpiBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    AmpsAnimatedKpiCard(label = label, value = value, accent = accent, modifier = modifier)
}
