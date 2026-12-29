package com.smitpark.ampssm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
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
fun NativeDashboardScreen() {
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
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Executive Dashboard", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 16.sp)
                        Text("Live overview • ${s.optString("today")} • Month ${s.optString("month")}", fontSize = 11.sp, color = AmpsMuted)
                    }
                    OutlinedButton(onClick = { load() }) { Text("Refresh", fontSize = 11.5.sp, color = AmpsNavy) }
                }
            }
            item { AmpsRefreshBar(isLoading && summary != null) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DashKpiBox("TODAY BILLS", "${t.optInt("bills")}", AmpsNavy, Modifier.weight(1f))
                        DashKpiBox("TODAY MILK (L)", "%.3f".format(Locale.US, t.optDouble("ltr")), AmpsTeal, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DashKpiBox("TODAY AMOUNT", "₹${"%.2f".format(Locale.US, t.optDouble("amt"))}", AmpsSuccess, Modifier.weight(1f))
                        DashKpiBox("MONTH MILK (L)", "%.2f".format(Locale.US, m.optDouble("ltr")), Color(0xFF2563EB), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DashKpiBox("PRODUCERS", "${s.optInt("members_count")}", AmpsNavy, Modifier.weight(1f))
                        DashKpiBox("ADVANCE DUE", "₹${"%.0f".format(Locale.US, s.optDouble("advance_due"))}", AmpsDanger, Modifier.weight(1f))
                        DashKpiBox("FEED DUE", "₹${"%.0f".format(Locale.US, s.optDouble("cattle_feed_due"))}", AmpsWarn, Modifier.weight(1f))
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("7-Day AM / PM Trend (Tap any bar)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp)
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
                                    Text("%.0f".format(Locale.US, tot), fontSize = 9.5.sp, fontWeight = if (selectedDayIdx == idx) FontWeight.Black else FontWeight.Bold, color = if (selectedDayIdx == idx) AmpsTeal else AmpsNavy)
                                    if (pm > 0) Box(modifier = Modifier.width(if (selectedDayIdx == idx) 28.dp else 22.dp).height(pmAnimH).background(AmpsTeal, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                                    if (am > 0) Box(modifier = Modifier.width(if (selectedDayIdx == idx) 28.dp else 22.dp).height(amAnimH).background(AmpsNavy))
                                    Text(d.optString("label"), fontSize = 9.5.sp, color = if (selectedDayIdx == idx) AmpsNavy else AmpsMuted, fontWeight = if (selectedDayIdx == idx) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = selectedDayIdx in trend.indices,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val d = trend.getOrNull(selectedDayIdx) ?: JSONObject()
                            Card(colors = CardDefaults.cardColors(containerColor = AmpsInk), shape = RoundedCornerShape(10.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${formatIsoToDisplay(d.optString("date"))} Breakdown", color = AmpsMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("AM: ${"%.2f".format(Locale.US, d.optDouble("am_ltr"))} L (${d.optInt("am_bills")} bills) • ₹${"%.2f".format(Locale.US, d.optDouble("am_amt"))}", color = Color.White, fontSize = 11.5.sp)
                                    Text("PM: ${"%.2f".format(Locale.US, d.optDouble("pm_ltr"))} L (${d.optInt("pm_bills")} bills) • ₹${"%.2f".format(Locale.US, d.optDouble("pm_amt"))}", color = Color.White, fontSize = 11.5.sp)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("■ AM Shift", color = AmpsNavy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("■ PM Shift", color = AmpsTeal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (topList.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Top Producers (${s.optString("month")})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp)
                            topList.forEach { p ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("#${p.optString("mem_code")}  ${p.optString("name")}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk, modifier = Modifier.weight(1f))
                                    Text("${"%.1f".format(Locale.US, p.optDouble("ltr"))} L • ₹${"%.0f".format(Locale.US, p.optDouble("amt"))}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)
                                }
                            }
                        }
                    }
                }
            }

            if (recList.isNotEmpty()) {
                item { Text("Recent Milk Collection Entries", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.5.sp) }
                items(recList) { r ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("#${r.optString("mem_code")}  ${r.optString("member_name")} (${r.optString("shift")})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk)
                                Text("${r.optString("bill_no")} • ${r.optString("proc_date")} • ${"%.3f".format(Locale.US, r.optDouble("qty_ltr"))} L • F:${r.optDouble("fat")} S:${r.optDouble("snf")}", fontSize = 11.sp, color = AmpsMuted)
                            }
                            Text("₹${"%.2f".format(Locale.US, r.optDouble("gross_amount"))}", fontWeight = FontWeight.Black, color = AmpsTeal, fontSize = 13.sp)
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
private fun DashKpiBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    AmpsAnimatedKpiCard(label = label, value = value, accent = accent, modifier = modifier)
}
