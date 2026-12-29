package com.smitpark.ampssm.ui

import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

@Composable
fun NativeRateChartScreen(vm: NativeProcurementViewModel) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()

    val canManage = ui.auth.canAccessModule("rate_chart")
    val canEditMode = canManage && ui.auth.canEditRecord
    val canAddSlab = canManage && ui.auth.canAddRecord
    val canDelSlab = canManage && ui.auth.canDeleteRecord

    var rateMode by remember { mutableStateOf(ui.auth.rateMode) }
    var tsFactor by remember { mutableStateOf("%.2f".format(Locale.US, ui.auth.tsFactor)) }
    var slabs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var matrix by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var matrixTotal by remember { mutableIntStateOf(0) }

    var matAnimal by remember { mutableStateOf("all") }
    var matFat by remember { mutableStateOf("") }
    var matSnf by remember { mutableStateOf("") }

    var sAnimal by remember { mutableStateOf("Cow") }
    var sFrom by remember { mutableStateOf("") }
    var sTo by remember { mutableStateOf("") }
    var sRate by remember { mutableStateOf("") }

    var calcAnimal by remember { mutableStateOf("Cow") }
    var calcFat by remember { mutableStateOf("4.0") }
    var calcSnf by remember { mutableStateOf("8.0") }
    var calcResult by remember { mutableStateOf("") }
    var tsCalcFat by remember { mutableStateOf("4.2") }
    var tsCalcSnf by remember { mutableStateOf("8.3") }
    var tsCalcVal by remember { mutableStateOf("320") }
    var tsCalcQty by remember { mutableStateOf("10") }

    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }
    var msg by remember { mutableStateOf("") }
    var isErr by remember { mutableStateOf(false) }
    var confirmDelSlab by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDelMatrix by remember { mutableStateOf<JSONObject?>(null) }
    var mEditAnimal by remember { mutableStateOf("Cow") }
    var mEditFat by remember { mutableStateOf("") }
    var mEditSnf by remember { mutableStateOf("") }
    var mEditRate by remember { mutableStateOf("") }
    var importAnimal by remember { mutableStateOf("Cow") }

    fun loadChart() {
        scope.launch {
            isLoading = true
            api.fetchRateChart(matAnimal, matFat.trim(), matSnf.trim()).onSuccess { root ->
                isLoading = false
                rateMode = root.optString("rate_mode", rateMode)
                tsFactor = "%.2f".format(Locale.US, root.optDouble("default_ts_factor", 3.40))
                matrixTotal = root.optInt("matrix_total", 0)
                val sArr = root.optJSONArray("ts_slabs") ?: JSONArray()
                slabs = List(sArr.length()) { sArr.getJSONObject(it) }
                val mArr = root.optJSONArray("matrix") ?: JSONArray()
                matrix = List(mArr.length()) { mArr.getJSONObject(it) }
                if (isErr) { isErr = false; msg = "" }
            }.onFailure { isLoading = false; popupMsg = PopupMessage("Load Failed", it.message ?: "Failed to load rate chart", isError = true) }
        }
    }

    LaunchedEffect(Unit) { loadChart() }

    val chartFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    var fname = "ratechart.csv"
                    ctx.contentResolver.query(uri, null, null, null, null)?.use { cur ->
                        val idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && cur.moveToFirst()) fname = cur.getString(idx) ?: fname
                    }
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null || bytes.isEmpty()) {
                        popupMsg = PopupMessage("Import Failed", "Could not read selected file.", isError = true)
                        return@launch
                    }
                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    busyText = "Importing $fname ($importAnimal)..."
                    val body = JSONObject()
                        .put("action", "upload_matrix")
                        .put("animal_type", importAnimal)
                        .put("filename", fname)
                        .put("file_base64", b64)
                    api.postRateChartAction(body).onSuccess { j ->
                        busyText = null
                        val m = j.optString("message", "Matrix chart imported.")
                        popupMsg = PopupMessage("Rate Chart Imported", m)
                        vm.notifyBanner(m, isError = false, title = "Rate Chart Updated", pushSystem = true)
                        vm.refreshCatalogOnly()
                        loadChart()
                    }.onFailure {
                        busyText = null
                        popupMsg = PopupMessage("Import Failed", it.message ?: "Import failed", isError = true)
                    }
                } catch (e: Exception) {
                    busyText = null
                    popupMsg = PopupMessage("Import Failed", e.message ?: "Could not read file", isError = true)
                }
            }
        }
    }

    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    confirmDelSlab?.let { sl ->
        val sid = sl.optLong("id", 0L)
        AlertDialog(
            onDismissRequest = { confirmDelSlab = null },
            containerColor = Color.White,
            title = { Text("Delete TS Slab?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete ${sl.optString("animal_type")} TS ${sl.optDouble("from_ts")}–${sl.optDouble("to_ts")} (Rate ${sl.optDouble("ts_rate")})?", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    onClick = {
                        confirmDelSlab = null
                        scope.launch {
                            busyText = "Deleting TS slab..."
                            api.postRateChartAction(JSONObject().put("action", "delete_slab").put("id", sid)).onSuccess { j ->
                                busyText = null; popupMsg = PopupMessage("TS Slab Deleted", j.optString("message", "Deleted slab."))
                                vm.refreshCatalogOnly()
                                loadChart()
                            }.onFailure { busyText = null; popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true) }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelSlab = null }) { Text("Cancel") } }
        )
    }

    confirmDelMatrix?.let { mr ->
        val rid = mr.optLong("id", 0L)
        AlertDialog(
            onDismissRequest = { confirmDelMatrix = null },
            containerColor = Color.White,
            title = { Text("Delete Matrix Cell?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Delete ${mr.optString("animal_type")} FAT ${"%.1f".format(Locale.US, mr.optDouble("fat"))} / SNF ${"%.1f".format(Locale.US, mr.optDouble("snf"))} (₹${"%.2f".format(Locale.US, mr.optDouble("rate_per_ltr"))}/L)?", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    onClick = {
                        confirmDelMatrix = null
                        scope.launch {
                            busyText = "Deleting matrix cell..."
                            api.postRateChartAction(JSONObject().put("action", "delete_matrix").put("id", rid)).onSuccess { j ->
                                busyText = null
                                popupMsg = PopupMessage("Cell Deleted", j.optString("message", "Deleted."))
                                vm.refreshCatalogOnly()
                                loadChart()
                            }.onFailure { busyText = null; popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true) }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelMatrix = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("Rate Chart & TS Slabs", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                            Text("Slabs: ${slabs.size} • Matrix rows: $matrixTotal", fontSize = 11.5.sp, color = AmpsMuted)
                        }
                        OutlinedButton(onClick = { loadChart() }) { Text("Refresh", fontSize = 11.sp, color = AmpsNavy) }
                    }
                    Text("Active Mode: ${rateMode.uppercase(Locale.US)} • Fallback TS Factor: $tsFactor", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)

                    if (canEditMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("ts_slab" to "TS Slab", "matrix_table" to "Matrix", "ts_formula" to "TS Formula", "auto" to "Auto").forEach { (k, lbl) ->
                                FilterChip(selected = rateMode == k, onClick = { rateMode = k }, label = { Text(lbl, fontSize = 11.sp) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = tsFactor,
                                onValueChange = { tsFactor = it },
                                label = { Text("Fallback TS Factor") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val tf = tsFactor.toDoubleOrNull() ?: 3.40
                                    scope.launch {
                                        val body = JSONObject()
                                            .put("action", "save_settings")
                                            .put("rate_mode", rateMode)
                                            .put("default_ts_factor", tf)
                                        busyText = "Saving rate mode..."
                                        api.postRateChartAction(body).onSuccess { j ->
                                            busyText = null; val m = j.optString("message", "Saved rate mode.")
                                            popupMsg = PopupMessage("Rate Mode Saved", m)
                                            vm.notifyBanner(m, isError = false, title = "Rate Mode Updated", pushSystem = true)
                                            vm.refreshCatalogOnly()
                                        }.onFailure { busyText = null; popupMsg = PopupMessage("Save Failed", it.message ?: "Save failed", isError = true) }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                modifier = Modifier.height(52.dp)
                            ) { Text("Save Mode", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                        }
                    } else {
                        Text("View-only access (Rate Chart edit requires role right).", fontSize = 11.sp, color = AmpsMuted)
                    }

                    AmpsRefreshBar(isLoading && slabs.isNotEmpty())
                }
            }
        }

        item {
            val fV = tsCalcFat.toDoubleOrNull() ?: 0.0
            val sV = tsCalcSnf.toDoubleOrNull() ?: 0.0
            val tsRateV = tsCalcVal.toDoubleOrNull() ?: 0.0
            val qV = tsCalcQty.toDoubleOrNull() ?: 0.0
            val tsSum = fV + sV
            val factor = if (tsRateV > 50.0) tsRateV / 100.0 else tsRateV
            val autoRate = tsSum * factor
            val autoTotal = autoRate * qV
            AmpsDairyCard {
                Text("🧮 TS Milk Rate Calculator (Auto)", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 14.5.sp)
                Text("Formula: Rate/L = (FAT + SNF) × TS Rate ÷ 100", fontSize = 11.sp, color = AmpsMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = tsCalcFat, onValueChange = { tsCalcFat = it }, label = { Text("FAT %", fontSize = 10.5.sp) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tsCalcSnf, onValueChange = { tsCalcSnf = it }, label = { Text("SNF %", fontSize = 10.5.sp) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tsCalcVal, onValueChange = { tsCalcVal = it }, label = { Text("TS Rate", fontSize = 10.5.sp) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tsCalcQty, onValueChange = { tsCalcQty = it }, label = { Text("Qty L", fontSize = 10.5.sp) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(0.9f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AmpsAnimatedKpiCard("TOTAL SOLIDS", "%.2f%%".format(Locale.US, tsSum), AmpsInk, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("RATE / LTR", "₹%.2f".format(Locale.US, autoRate), AmpsDairyGreen, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("TOTAL AMT", "₹%.2f".format(Locale.US, autoTotal), AmpsDairyGreenLight, Modifier.weight(1.1f), compact = true)
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quick Rate Tester", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                            FilterChip(selected = calcAnimal == a, onClick = { calcAnimal = a }, label = { Text(a, fontSize = 11.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = calcFat, onValueChange = { calcFat = it }, label = { Text("FAT") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = calcSnf, onValueChange = { calcSnf = it }, label = { Text("SNF") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                val f = vm.normalizeFatSnf(calcFat)
                                val s = vm.normalizeFatSnf(calcSnf)
                                val ts = kotlin.math.round((f + s) * 100.0) / 100.0
                                if (f <= 0 || s <= 0) {
                                    calcResult = "Enter valid FAT & SNF"
                                } else {
                                    val hitSlab = slabs.firstOrNull {
                                        it.optString("animal_type").equals(calcAnimal, true) && ts >= it.optDouble("from_ts") && ts <= it.optDouble("to_ts")
                                    } ?: slabs.firstOrNull { ts >= it.optDouble("from_ts") && ts <= it.optDouble("to_ts") }
                                    val hitMat = matrix.firstOrNull {
                                        it.optString("animal_type").equals(calcAnimal, true) &&
                                            kotlin.math.abs(it.optDouble("fat") - f) < 0.05 &&
                                            kotlin.math.abs(it.optDouble("snf") - s) < 0.05
                                    }
                                    val tf = tsFactor.toDoubleOrNull() ?: 3.40
                                    val slabStr = if (hitSlab != null) {
                                        val r = kotlin.math.round(ts * (hitSlab.optDouble("ts_rate") / 100.0) * 100.0) / 100.0
                                        "TS Slab (${hitSlab.optDouble("ts_rate")}): ₹${"%.2f".format(Locale.US, r)}/L"
                                    } else "TS Slab: none"
                                    val matStr = if (hitMat != null) "Matrix: ₹${"%.2f".format(Locale.US, hitMat.optDouble("rate_per_ltr"))}/L" else "Matrix: not in preview"
                                    val formR = kotlin.math.round(ts * tf * 100.0) / 100.0
                                    calcResult = "TS=${"%.2f".format(Locale.US, ts)}  •  $slabStr  •  $matStr  •  Formula: ₹${"%.2f".format(Locale.US, formR)}/L"
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy),
                            modifier = Modifier.height(52.dp)
                        ) { Text("Test", fontSize = 12.sp) }
                    }
                    if (calcResult.isNotBlank()) {
                        Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(8.dp)) {
                            Text(calcResult, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsTeal, modifier = Modifier.padding(9.dp))
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TS Slabs (${slabs.size})", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    if (canAddSlab) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                                FilterChip(selected = sAnimal == a, onClick = { sAnimal = a }, label = { Text(a, fontSize = 10.5.sp) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = sFrom, onValueChange = { sFrom = it }, label = { Text("From TS") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = sTo, onValueChange = { sTo = it }, label = { Text("To TS") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = sRate, onValueChange = { sRate = it }, label = { Text("TS Rate") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                val f = sFrom.toDoubleOrNull() ?: 0.0
                                val t = sTo.toDoubleOrNull() ?: 0.0
                                val r = sRate.toDoubleOrNull() ?: 0.0
                                scope.launch {
                                    val body = JSONObject().put("action", "add_slab").put("animal_type", sAnimal).put("from_ts", f).put("to_ts", t).put("ts_rate", r)
                                    busyText = "Adding TS slab..."
                                    api.postRateChartAction(body).onSuccess { j ->
                                        busyText = null; popupMsg = PopupMessage("TS Slab Added", j.optString("message", "Added TS slab."))
                                        sFrom = ""; sTo = ""; sRate = ""
                                        vm.refreshCatalogOnly(); loadChart()
                                    }.onFailure { busyText = null; popupMsg = PopupMessage("Add Failed", it.message ?: "Add failed", isError = true) }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("+ Add TS Slab", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                    if (slabs.isEmpty()) Text("No TS Slabs configured.", fontSize = 12.sp, color = AmpsMuted)
                    slabs.forEach { sl ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${sl.optString("animal_type")}  |  TS ${"%.2f".format(Locale.US, sl.optDouble("from_ts"))} – ${"%.2f".format(Locale.US, sl.optDouble("to_ts"))}  →  ₹${"%.2f".format(Locale.US, sl.optDouble("ts_rate"))}/100 TS",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmpsInk,
                                modifier = Modifier.weight(1f)
                            )
                            if (canDelSlab) {
                                TextButton(onClick = { confirmDelSlab = sl }) { Text("Del", color = AmpsDanger, fontSize = 11.sp) }
                            }
                        }
                        HorizontalDivider(color = Color(0xFFE2E8F0))
                    }
                }
            }
        }

        if (canAddSlab || canEditMode) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Add / Update Matrix Rate Cell", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                                FilterChip(selected = mEditAnimal == a, onClick = { mEditAnimal = a }, label = { Text(a, fontSize = 10.5.sp) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = mEditFat, onValueChange = { mEditFat = it }, label = { Text("FAT") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = mEditSnf, onValueChange = { mEditSnf = it }, label = { Text("SNF") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(value = mEditRate, onValueChange = { mEditRate = it }, label = { Text("Rate ₹/L") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1.1f))
                        }
                        Button(
                            onClick = {
                                val f = vm.normalizeFatSnf(mEditFat)
                                val s = vm.normalizeFatSnf(mEditSnf)
                                val r = mEditRate.trim().toDoubleOrNull() ?: 0.0
                                if (f <= 0.0 || s <= 0.0 || r <= 0.0) {
                                    popupMsg = PopupMessage("Invalid Input", "Enter valid FAT, SNF, and Rate/L > 0.", isError = true)
                                    return@Button
                                }
                                scope.launch {
                                    busyText = "Saving matrix rate..."
                                    val body = JSONObject()
                                        .put("action", "upsert_matrix")
                                        .put("animal_type", mEditAnimal)
                                        .put("fat", f)
                                        .put("snf", s)
                                        .put("rate_per_ltr", r)
                                    api.postRateChartAction(body).onSuccess { j ->
                                        busyText = null
                                        val m = j.optString("message", "Matrix rate saved.")
                                        popupMsg = PopupMessage("Matrix Rate Saved", m)
                                        mEditFat = ""; mEditSnf = ""; mEditRate = ""
                                        vm.refreshCatalogOnly()
                                        loadChart()
                                    }.onFailure {
                                        busyText = null
                                        popupMsg = PopupMessage("Save Failed", it.message ?: "Save failed", isError = true)
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("+ Save Matrix Cell", fontWeight = FontWeight.Bold, fontSize = 12.sp) }

                        HorizontalDivider(color = AmpsBorderSoft)
                        Text("Import Rate Chart File (.xls / .xlsx / .csv)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                                FilterChip(selected = importAnimal == a, onClick = { importAnimal = a }, label = { Text(a, fontSize = 10.sp) })
                            }
                        }
                        OutlinedButton(
                            onClick = { chartFileLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Choose .xls / .xlsx / .csv & Import ($importAnimal)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy) }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Matrix Chart Preview (${matrix.size} shown / $matrixTotal total)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("all" to "All", "Cow" to "Cow", "Buffalo" to "Buffalo", "Mixed" to "Mixed").forEach { (k, lbl) ->
                            FilterChip(selected = matAnimal == k, onClick = { matAnimal = k; loadChart() }, label = { Text(lbl, fontSize = 10.5.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = matFat, onValueChange = { matFat = it }, label = { Text("FAT") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = matSnf, onValueChange = { matSnf = it }, label = { Text("SNF") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        Button(onClick = { loadChart() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy), modifier = Modifier.height(52.dp)) { Text("Filter", fontSize = 11.5.sp) }
                    }
                }
            }
        }

        items(items = matrix.take(80), key = { "rm_${it.optString("animal_type")}_${it.optDouble("fat")}_${it.optDouble("snf")}" }) { r ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${r.optString("animal_type")} • FAT ${"%.1f".format(Locale.US, r.optDouble("fat"))} • SNF ${"%.1f".format(Locale.US, r.optDouble("snf"))}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AmpsInk, modifier = Modifier.weight(1f))
                    Text("₹${"%.2f".format(Locale.US, r.optDouble("rate_per_ltr"))}/L", fontSize = 12.5.sp, fontWeight = FontWeight.Black, color = AmpsTeal)
                    if (canEditMode || canAddSlab) {
                        TextButton(onClick = {
                            mEditAnimal = r.optString("animal_type", "Cow")
                            mEditFat = "%.1f".format(Locale.US, r.optDouble("fat"))
                            mEditSnf = "%.1f".format(Locale.US, r.optDouble("snf"))
                            mEditRate = "%.2f".format(Locale.US, r.optDouble("rate_per_ltr"))
                        }) { Text("Edit", fontSize = 10.5.sp, color = AmpsNavy) }
                    }
                    if (canDelSlab) {
                        TextButton(onClick = { confirmDelMatrix = r }) { Text("Del", fontSize = 10.5.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
fun NativeSmsLogsScreen(vm: NativeProcurementViewModel) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val ui by vm.ui.collectAsState()

    val canResend = ui.auth.isAdmin || ui.auth.canAddRecord || ui.auth.canEditRecord
    var statusFlt by remember { mutableStateOf("all") }
    var search by remember { mutableStateOf("") }
    var counts by remember { mutableStateOf(JSONObject()) }
    var logs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var provInfo by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var isErr by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }
    var confirmBatchResend by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            isLoading = true
            api.fetchSmsLogs(statusFlt, search).onSuccess { root ->
                isLoading = false
                counts = root.optJSONObject("counts") ?: JSONObject()
                val pObj = root.optJSONObject("providers") ?: JSONObject()
                provInfo = buildList {
                    if (pObj.optBoolean("mpwa_ready")) add("MPWA OK")
                    if (pObj.optBoolean("twilio_sms_ready")) add("Twilio SMS OK")
                    if (pObj.optBoolean("twilio_wa_ready")) add("Twilio WA OK")
                    if (pObj.optBoolean("fast2sms_ready")) add("Fast2SMS OK")
                }.joinToString(" • ").ifBlank { "Check provider config in Web Settings 5F" }
                val arr = root.optJSONArray("logs") ?: JSONArray()
                logs = List(arr.length()) { arr.getJSONObject(it) }
                if (isErr) { isErr = false; msg = "" }
            }.onFailure { isLoading = false; popupMsg = PopupMessage("Load Failed", it.message ?: "Failed to load SMS/WA logs", isError = true) }
        }
    }

    LaunchedEffect(statusFlt) { load() }

    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    if (confirmBatchResend) {
        AlertDialog(
            onDismissRequest = { confirmBatchResend = false },
            containerColor = Color.White,
            title = { Text("Resend Failed Messages?", fontWeight = FontWeight.Bold, color = AmpsNavy) },
            text = { Text("Retry up to 25 failed SMS/WhatsApp logs now? Redacted OTP messages are automatically skipped.", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                    onClick = {
                        confirmBatchResend = false
                        scope.launch {
                            busyText = "Resending failed messages..."
                            api.resendFailedSmsLogs().onSuccess { j ->
                                busyText = null; val m = j.optString("message", "Batch resend done.")
                                popupMsg = PopupMessage("Batch Resend Done", m)
                                vm.notifyBanner(m, isError = false, title = "SMS Batch Resend", pushSystem = true)
                                load()
                            }.onFailure { busyText = null; popupMsg = PopupMessage("Resend Failed", it.message ?: "Batch resend failed", isError = true) }
                        }
                    }
                ) { Text("Resend Failed") }
            },
            dismissButton = { TextButton(onClick = { confirmBatchResend = false }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SMS / WhatsApp Logs", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.5.sp)
                            if (provInfo.isNotBlank()) Text(provInfo, fontSize = 10.5.sp, color = AmpsTeal, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(onClick = { load() }) { Text("Refresh", fontSize = 11.sp, color = AmpsNavy) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                        SmsKpi("TOTAL", "${counts.optInt("total")}", AmpsNavy, Modifier.weight(1f))
                        SmsKpi("SENT", "${counts.optInt("sent")}", AmpsSuccess, Modifier.weight(1f))
                        SmsKpi("FAILED", "${counts.optInt("failed")}", AmpsDanger, Modifier.weight(1f))
                        SmsKpi("LOGGED", "${counts.optInt("logged")}", AmpsWarn, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            label = { Text("Search mobile, code, text") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { load() }),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) { Text("Go") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("all" to "All", "failed" to "Failed", "sent" to "Sent", "logged" to "Logged").forEach { (k, lbl) ->
                            FilterChip(selected = statusFlt == k, onClick = { statusFlt = k }, label = { Text(lbl, fontSize = 11.sp) })
                        }
                    }
                    if (canResend && counts.optInt("failed") > 0) {
                        Button(
                            onClick = { confirmBatchResend = true },
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("↻ Resend All Failed (${counts.optInt("failed")})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                    AmpsRefreshBar(isLoading && logs.isNotEmpty())
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    if (isLoading) AmpsLoadingCard("Loading SMS/WA logs...") else Text("No SMS/WA log records found.", modifier = Modifier.padding(16.dp), color = AmpsMuted, fontSize = 12.5.sp)
                }
            }
        }

        items(items = logs, key = { "sms_${it.optLong("id", 0L)}" }) { r ->
            val id = r.optLong("id", 0L)
            val st = r.optString("status", "logged").lowercase(Locale.US)
            val stCol = when (st) { "sent" -> AmpsSuccess; "failed" -> AmpsDanger; else -> AmpsWarn }
            val canOneResend = canResend && r.optBoolean("can_resend", false)
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "#${r.optString("mem_code").ifBlank { "-" }}  ${r.optString("mobile_no")}",
                            fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = AmpsInk, modifier = Modifier.weight(1f)
                        )
                        Text(st.uppercase(Locale.US), color = stCol, fontWeight = FontWeight.Black, fontSize = 11.sp)
                    }
                    Text(
                        "${r.optString("sent_at")} • ${r.optString("channel").uppercase(Locale.US)} (${r.optString("provider")}) • ${r.optString("msg_type")} • Retries: ${r.optInt("retry_count")}",
                        fontSize = 10.sp, color = AmpsMuted
                    )
                    Text(
                        r.optString("message"),
                        fontSize = 11.5.sp, color = AmpsInk, maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                    if (r.optString("response_text").isNotBlank()) {
                        Text("Resp: ${r.optString("response_text")}", fontSize = 10.sp, color = if (st == "failed") AmpsDanger else AmpsMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (canOneResend) {
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = {
                                scope.launch {
                                    busyText = "Resending message..."
                                    api.resendSmsLog(id).onSuccess { j ->
                                        busyText = null; val m = j.optString("message", "Resent!")
                                        popupMsg = PopupMessage("Message Resent", m)
                                        vm.notifyBanner(m, isError = false, title = "SMS Resent", pushSystem = true)
                                        load()
                                    }.onFailure { busyText = null; popupMsg = PopupMessage("Resend Failed", it.message ?: "Resend failed", isError = true) }
                                }
                            }) { Text("↻ Resend Now", color = AmpsTeal, fontWeight = FontWeight.Bold, fontSize = 11.5.sp) }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun SmsKpi(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = accent)
        }
    }
}
