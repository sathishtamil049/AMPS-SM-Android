package com.smitpark.ampssm.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.BluetoothThermalPrinter
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.HardwarePresets
import com.smitpark.ampssm.data.MobileApiClient
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.delay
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
    val activeMembers = remember(members) {
        members.filter { it.status.equals("Active", ignoreCase = true) || it.status.isBlank() }
    }
    val filtered = remember(query, activeMembers) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) activeMembers.take(80)
        else activeMembers.filter {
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
    onExportBackup: () -> Unit,
    onOpenRateChart: () -> Unit = {},
    onOpenHardware: () -> Unit = {}
) {
    val ui by vm.ui.collectAsState()
    val members by vm.members.collectAsState()
    val pendingCnt by vm.pendingCount.collectAsState()
    val queue by vm.shiftQueue.collectAsState()

    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    var liveClockText by remember { mutableStateOf(SimpleDateFormat("hh:mm:ss a", Locale.US).format(Date())) }
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("hh:mm:ss a", Locale.US)
        while (true) {
            liveClockText = fmt.format(Date())
            delay(1000L)
        }
    }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }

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
    var isLoadingShift by remember { mutableStateOf(false) }
    var actionBusyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }
    var returnFocusToCode by remember { mutableStateOf(false) }
    var prevFatInput by remember { mutableStateOf("") }
    var prevSnfInput by remember { mutableStateOf("") }
    var serverMsg by remember { mutableStateOf("") }
    var serverErr by remember { mutableStateOf(false) }
    var editEntry by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDeleteEntry by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDeleteLocalId by remember { mutableStateOf<Long?>(null) }
    var dupConfirmMsg by remember { mutableStateOf<String?>(null) }
    var inactiveConfirmMsg by remember { mutableStateOf<String?>(null) }
    var pendingAllowDup by remember { mutableStateOf(false) }
    var allowDupChecked by remember { mutableStateOf(false) }
    var liveDupWarning by remember { mutableStateOf<String?>(null) }
    var memberNotFoundWarning by remember { mutableStateOf<String?>(null) }
    var zeroRateConfirmMsg by remember { mutableStateOf<String?>(null) }
    var unknownMemConfirmMsg by remember { mutableStateOf<String?>(null) }
    var lastBeepedDupKey by remember { mutableStateOf("") }

    fun loadServerShift() {
        scope.launch {
            isLoadingShift = true
            api.fetchProcurementList(filterDate, filterShift, searchTxt).onSuccess { root ->
                isLoadingShift = false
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
                isLoadingShift = false
                vm.notifyBanner(it.message ?: "Failed to load shift register", isError = true)
            }
        }
    }

    // Sync register filter automatically whenever Auto-detect flips shift/date or Manual mode changes
    LaunchedEffect(ui.procDate, ui.shift, ui.isManualShiftMode) {
        if (filterDate != "all") {
            filterDate = ui.procDate
            filterShift = ui.shift
        }
    }

    LaunchedEffect(ui.isLoggedIn, filterDate, filterShift, pendingCnt, ui.syncTick) {
        if (ui.isLoggedIn && !ui.isLocked) loadServerShift()
    }

    fun playDuplicateBeep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try { tg.release() } catch (_: Exception) {}
            }, 350L)
        } catch (_: Exception) {}
    }

    fun findNormalizedServerDup(code: String, dateIso: String, shiftVal: String): JSONObject? {
        val norm = code.trim().trimStart('0').ifEmpty { "0" }
        val targetIso = normalizeToIsoDate(dateIso)
        return serverEntries.firstOrNull {
            val rowIso = normalizeToIsoDate(it.optString("proc_date"))
            val rowSh = it.optString("shift")
            val rowMc = it.optString("mem_code").trim()
            rowIso == targetIso &&
                rowSh.equals(shiftVal, ignoreCase = true) &&
                (rowMc.equals(code.trim(), ignoreCase = true) || rowMc.trimStart('0').ifEmpty { "0" } == norm)
        }
    }

    fun countNormalizedServerEntries(code: String, dateIso: String, shiftVal: String): Int {
        val norm = code.trim().trimStart('0').ifEmpty { "0" }
        val targetIso = normalizeToIsoDate(dateIso)
        return serverEntries.count {
            val rowIso = normalizeToIsoDate(it.optString("proc_date"))
            val rowSh = it.optString("shift")
            val rowMc = it.optString("mem_code").trim()
            rowIso == targetIso &&
                rowSh.equals(shiftVal, ignoreCase = true) &&
                (rowMc.equals(code.trim(), ignoreCase = true) || rowMc.trimStart('0').ifEmpty { "0" } == norm)
        }
    }

    // Live member & duplicate-shift lookup (mirrors web templates/procurement.html lookupMember)
    LaunchedEffect(ui.memCodeInput, ui.procDate, ui.shift, serverEntries.size, pendingCnt, ui.isLoggedIn, ui.isLocked) {
        if (!ui.isLoggedIn || ui.isLocked) return@LaunchedEffect
        val code = ui.memCodeInput.trim()
        if (code.isEmpty()) {
            liveDupWarning = null
            memberNotFoundWarning = null
            lastBeepedDupKey = ""
            return@LaunchedEffect
        }
        val dupKey = "${ui.procDate}|${ui.shift}|${code.trimStart('0').ifEmpty { "0" }}"
        // 1) Instant local checks (Room queue + normalized serverEntries)
        val localDup = vm.findLocalDuplicate(ui.procDate, ui.shift, code)
        val srvDupLocal = findNormalizedServerDup(code, ui.procDate, ui.shift)
        if (localDup != null) {
            liveDupWarning = "⚠️ ALREADY PROCURED (Local Queue): #${localDup.memCode} ${localDup.memberName} already has ${"%.3f".format(Locale.US, localDup.qtyLtr)} L (${localDup.procTime}) in ${ui.shift} shift (${formatIsoToDisplay(ui.procDate)})."
            if (lastBeepedDupKey != dupKey) { lastBeepedDupKey = dupKey; playDuplicateBeep() }
        } else if (srvDupLocal != null) {
            liveDupWarning = "⚠️ ALREADY PROCURED in ${ui.shift} shift (${formatIsoToDisplay(ui.procDate)}): #${srvDupLocal.optString("mem_code")} ${srvDupLocal.optString("member_name")} — Bill ${srvDupLocal.optString("bill_no")} (${"%.3f".format(Locale.US, srvDupLocal.optDouble("qty_ltr"))} L, ₹${"%.2f".format(Locale.US, srvDupLocal.optDouble("gross_amount"))})."
            if (lastBeepedDupKey != dupKey) { lastBeepedDupKey = dupKey; playDuplicateBeep() }
        } else {
            liveDupWarning = null
        }
        memberNotFoundWarning = if (members.isNotEmpty() && ui.matchedMember == null) {
            "Member code '$code' not found in cached directory (${members.size} producers)."
        } else null

        // 2) Debounced live server check (catches duplicates even if list is filtered or paginated!)
        delay(280L)
        api.lookupProcurementMember(code, ui.procDate, ui.shift).onSuccess { j ->
            if (vm.ui.value.memCodeInput.trim() != code) return@onSuccess
            if (!j.optBoolean("found", true)) {
                memberNotFoundWarning = j.optString("error", "Member '$code' not found on server.")
            } else {
                memberNotFoundWarning = null
                val sCnt = j.optInt("shift_entry_count", if (j.optBoolean("already_procured", false)) 1 else 0)
                val maxHit = j.optBoolean("max_entries_reached", sCnt >= 2)
                if (maxHit) {
                    val mem = j.optJSONObject("member") ?: JSONObject()
                    liveDupWarning = "🚫 LIMIT REACHED (2/2): #${mem.optString("mem_code", code)} ${mem.optString("name")} already has 1st + 2nd entry in ${ui.shift} shift (${formatIsoToDisplay(ui.procDate)}). A 3rd entry is NOT permitted."
                    if (lastBeepedDupKey != dupKey) { lastBeepedDupKey = dupKey; playDuplicateBeep() }
                } else if (j.optBoolean("already_procured", false)) {
                    val ex = j.optJSONObject("existing_entry") ?: JSONObject()
                    val mem = j.optJSONObject("member") ?: JSONObject()
                    liveDupWarning = "⚠️ ALREADY PROCURED (1/2) in ${ui.shift} shift (${formatIsoToDisplay(ui.procDate)}): #${mem.optString("mem_code", code)} ${mem.optString("name")} — Bill ${ex.optString("bill_no")} (${"%.3f".format(Locale.US, ex.optDouble("qty_ltr"))} L). Enable 2nd Entry exception to save one 2nd entry."
                    if (lastBeepedDupKey != dupKey) { lastBeepedDupKey = dupKey; playDuplicateBeep() }
                }
            }
        }
    }

    fun proceedFinalSave(allowDup: Boolean) {
        serverMsg = ""
        hideKeypad()
        vm.saveEntryNative(
            onPrintRequested = onPrintReceipt,
            allowDuplicate = allowDup,
            onSavedPopup = { t, m ->
                prevFatInput = ""; prevSnfInput = ""
                allowDupChecked = false
                liveDupWarning = null
                memberNotFoundWarning = null
                lastBeepedDupKey = ""
                returnFocusToCode = true
                popupMsg = PopupMessage(t, m, isError = false)
            },
            onSavedResetFocus = {
                allowDupChecked = false
                codeFocus.requestFocus()
            }
        )
    }

    fun attemptSave(
        allowDup: Boolean = allowDupChecked,
        skipInactiveCheck: Boolean = false,
        skipUnknownCheck: Boolean = false,
        skipZeroRateCheck: Boolean = false,
        skipLiveDupCheck: Boolean = false
    ) {
        vm.commitFatShorthand()
        vm.commitSnfShorthand()
        val stNow = vm.ui.value
        val code = stNow.memCodeInput.trim()
        val qty = stNow.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
        val fat = vm.normalizeFatSnf(stNow.fatInput)
        val snf = vm.normalizeFatSnf(stNow.snfInput)

        // 1) Mandatory range checks (matches web api_procurement_save)
        if (qty < 0.0) {
            popupMsg = PopupMessage(
                "Negative Scale Weight",
                "Scale reading is ${"%.3f".format(Locale.US, qty)} L. Tap Tare (T) or place the milk can on the scale before saving.",
                isError = true
            )
            return
        }
        if (code.isBlank() || qty <= 0.0 || fat <= 0.0 || snf <= 0.0 || fat > 12.0 || snf > 12.0) {
            popupMsg = PopupMessage(
                "Invalid Entry",
                "Enter valid Member Code, Litres (> 0), FAT & SNF between 0.1 and 12.0 (e.g. 45 → 4.5).",
                isError = true
            )
            return
        }

        // 2) Member existence guard (matches web member lookup)
        val m = stNow.matchedMember
        if (!skipUnknownCheck && m == null) {
            if (members.isNotEmpty()) {
                popupMsg = PopupMessage(
                    "Member Not Found",
                    "Member code '$code' does not exist in the directory (${members.size} producers). Pick a valid producer first.",
                    isError = true
                )
                return
            } else {
                unknownMemConfirmMsg = "Producer catalog is empty (offline). Save entry for '#$code' anyway?"
                return
            }
        }

        // 3) Inactive producer warning
        if (!skipInactiveCheck && m != null && m.status.isNotBlank() && !m.status.equals("Active", ignoreCase = true)) {
            pendingAllowDup = allowDup
            inactiveConfirmMsg = "Producer #${m.memCode} (${m.name}) is marked '${m.status}'. Do you still want to record milk?"
            return
        }

        // 4) Zero-rate guard (prevents saving ₹0.00 bills when matrix misses)
        if (!skipZeroRateCheck && stNow.computedRate <= 0.0) {
            pendingAllowDup = allowDup
            zeroRateConfirmMsg = "Calculated rate is ₹0.00/L (${stNow.rateSourceLabel.ifBlank { "No rate match" }}) for FAT $fat / SNF $snf. Check Rate Chart or proceed anyway?"
            return
        }

        // 4B) Strict Max 2-Entry Cap (1st + at most ONE 2nd entry; strictly block any 3rd entry!)
        val localCountNow = vm.countLocalShiftEntries(stNow.procDate, stNow.shift, code)
        val srvCountNow = countNormalizedServerEntries(code, stNow.procDate, stNow.shift)
        val combinedKnown = maxOf(localCountNow, srvCountNow)
        if (combinedKnown >= 2) {
            playDuplicateBeep()
            popupMsg = PopupMessage(
                "Maximum 2 Entries Reached",
                "Producer #$code already has 2 entries (1st + 2nd) in ${stNow.shift} shift (${formatIsoToDisplay(stNow.procDate)}). A 3rd entry is not allowed.",
                isError = true
            )
            return
        }
        if ((allowDup || allowDupChecked) && !skipLiveDupCheck) {
            actionBusyText = "Verifying 2-entry shift limit..."
            scope.launch {
                val lkRes = api.lookupProcurementMember(code, stNow.procDate, stNow.shift)
                actionBusyText = null
                val j = lkRes.getOrNull()
                if (j != null && (j.optBoolean("max_entries_reached", false) || j.optInt("shift_entry_count", 0) >= 2)) {
                    playDuplicateBeep()
                    popupMsg = PopupMessage(
                        "Maximum 2 Entries Reached",
                        "Producer #$code already has 2 entries (1st + 2nd) on server in ${stNow.shift} shift (${formatIsoToDisplay(stNow.procDate)}). A 3rd entry is not allowed.",
                        isError = true
                    )
                    return@launch
                }
                attemptSave(
                    allowDup = allowDup,
                    skipInactiveCheck = true,
                    skipUnknownCheck = true,
                    skipZeroRateCheck = true,
                    skipLiveDupCheck = true
                )
            }
            return
        }

        // 5) Duplicate-shift check (local queue + normalized server entries + live server lookup!)
        if (!allowDup && !allowDupChecked) {
            val localDup = vm.findLocalDuplicate(stNow.procDate, stNow.shift, code)
            if (localDup != null) {
                playDuplicateBeep()
                dupConfirmMsg = "Duplicate in local queue: #${localDup.memCode} (${localDup.memberName}) already has ${"%.3f".format(Locale.US, localDup.qtyLtr)} L (${localDup.procTime}) in ${stNow.shift} shift (${formatIsoToDisplay(stNow.procDate)})."
                return
            }
            val srvDup = findNormalizedServerDup(code, stNow.procDate, stNow.shift)
            if (srvDup != null) {
                playDuplicateBeep()
                dupConfirmMsg = "Duplicate on server: Bill ${srvDup.optString("bill_no")} already has ${"%.3f".format(Locale.US, srvDup.optDouble("qty_ltr"))} L (${srvDup.optString("proc_time")}, ₹${"%.2f".format(Locale.US, srvDup.optDouble("gross_amount"))}) for #${srvDup.optString("mem_code")} in ${stNow.shift} shift (${formatIsoToDisplay(stNow.procDate)})."
                return
            }
            if (!skipLiveDupCheck) {
                actionBusyText = "Verifying duplicate entry..."
                scope.launch {
                    val lkRes = api.lookupProcurementMember(code, stNow.procDate, stNow.shift)
                    actionBusyText = null
                    val j = lkRes.getOrNull()
                    if (j != null && j.optBoolean("already_procured", false)) {
                        val ex = j.optJSONObject("existing_entry") ?: JSONObject()
                        playDuplicateBeep()
                        dupConfirmMsg = "Duplicate on server: Bill ${ex.optString("bill_no")} already has ${"%.3f".format(Locale.US, ex.optDouble("qty_ltr"))} L (${ex.optString("proc_time")}, ₹${"%.2f".format(Locale.US, ex.optDouble("gross_amount"))}) for #$code in ${stNow.shift} shift (${formatIsoToDisplay(stNow.procDate)})."
                        return@launch
                    }
                    attemptSave(
                        allowDup = allowDup,
                        skipInactiveCheck = true,
                        skipUnknownCheck = true,
                        skipZeroRateCheck = true,
                        skipLiveDupCheck = true
                    )
                }
                return
            }
        }

        proceedFinalSave(allowDup = allowDup || allowDupChecked)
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

    unknownMemConfirmMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { unknownMemConfirmMsg = null },
            containerColor = Color.White,
            title = { Text("Unverified Member Code", fontWeight = FontWeight.Bold, color = AmpsWarn) },
            text = { Text(msg, color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsWarn), onClick = {
                    unknownMemConfirmMsg = null
                    attemptSave(skipUnknownCheck = true)
                }) { Text("Save Anyway") }
            },
            dismissButton = { TextButton(onClick = { unknownMemConfirmMsg = null }) { Text("Cancel") } }
        )
    }

    zeroRateConfirmMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { zeroRateConfirmMsg = null },
            containerColor = Color.White,
            title = { Text("Zero Rate Warning (₹0.00/L)", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text(msg, color = AmpsInk) },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger), onClick = {
                    zeroRateConfirmMsg = null
                    attemptSave(allowDup = pendingAllowDup, skipInactiveCheck = true, skipUnknownCheck = true, skipZeroRateCheck = true)
                }) { Text("Save ₹0.00") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { zeroRateConfirmMsg = null; onOpenRateChart() }) { Text("Rate Chart", color = AmpsTealDark, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { zeroRateConfirmMsg = null }) { Text("Cancel") }
                }
            }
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

    AmpsBlockingLoader(actionBusyText)
    AmpsResultPopup(popup = popupMsg) {
        popupMsg = null
        if (returnFocusToCode) {
            returnFocusToCode = false
            try { codeFocus.requestFocus() } catch (_: Exception) {}
        }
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
                        actionBusyText = "Deleting bill $billNo..."
                        scope.launch {
                            api.deleteProcurement(id).onSuccess { j ->
                                actionBusyText = null
                                val m = j.optString("message", "Deleted bill $billNo")
                                vm.removeSyncedQueueByServer(id, billNo)
                                vm.notifyBanner(m, isError = false, title = "Milk Entry Deleted", pushSystem = true)
                                popupMsg = PopupMessage("Entry Deleted", m, isError = false)
                                loadServerShift()
                            }.onFailure {
                                actionBusyText = null
                                popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true)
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
                        OutlinedTextField(value = eClr, onValueChange = {}, readOnly = true, enabled = false, label = { Text("CLR (Auto)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = eWtr, onValueChange = {}, readOnly = true, enabled = false, label = { Text("Water % (Auto)") }, singleLine = true, modifier = Modifier.weight(1f))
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
                        hideKeypad()
                        actionBusyText = "Updating bill..."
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
                                actionBusyText = null
                                val m = j.optString("message", "Updated!")
                                editEntry = null
                                vm.notifyBanner(m, isError = false, title = "Milk Entry Updated", pushSystem = true)
                                popupMsg = PopupMessage("Entry Updated", m, isError = false)
                                loadServerShift()
                            }.onFailure {
                                actionBusyText = null
                                popupMsg = PopupMessage("Update Failed", it.message ?: "Update failed", isError = true)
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
        // Hero Shift KPI Strip with pulsing Auto indicator / Manual badge & Animated KPI cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = if (ui.isManualShiftMode) AmpsWarnSoft else Color.White),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (ui.isManualShiftMode) AmpsWarnBorder else AmpsBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AmpsLiveDot(color = if (ui.isManualShiftMode) AmpsWarn else AmpsSuccess, sizeDp = 8)
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        if (ui.isManualShiftMode) "MANUAL MODE" else "LIVE AUTO SHIFT",
                                        color = if (ui.isManualShiftMode) Color(0xFFB45309) else AmpsMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (ui.isManualShiftMode) Color.White.copy(alpha = 0.75f) else AmpsInfoSoft)
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    ) {
                                        Text(
                                            "🕒 $liveClockText",
                                            color = if (ui.isManualShiftMode) Color(0xFF92400E) else AmpsTealDark,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    "${if (filterDate == "all") "ALL DAYS" else formatIsoToDisplay(filterDate)} · ${filterShift.ifEmpty { "ALL" }} · Cans: $shiftCans",
                                    color = AmpsInk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (pendingCnt > 0) {
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                        .background(AmpsWarnSoft)
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) { Text("Q:$pendingCnt", color = Color(0xFFB45309), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            }
                            if (vm.hasProcUnsavedInputs() || pendingCnt > 0) {
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                        .background(AmpsInfoSoft)
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) { Text("Guard", color = AmpsTealDark, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AmpsAnimatedKpiCard("BILLS", "$shiftBills", AmpsNavy, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("LITRES", "${"%.2f".format(Locale.US, shiftLtr)} L", AmpsTeal, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("AMOUNT", "₹${"%.2f".format(Locale.US, shiftAmt)}", AmpsSuccess, Modifier.weight(1.25f), compact = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AmpsAnimatedKpiCard("AVG FAT", "%.2f%%".format(Locale.US, shiftAvgFat), AmpsInfo, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("AVG SNF", "%.2f%%".format(Locale.US, shiftAvgSnf), AmpsPurple, Modifier.weight(1f), compact = true)
                    AmpsAnimatedKpiCard("AVG RATE", "₹${"%.2f".format(Locale.US, shiftAvgRate)}/L", AmpsWarn, Modifier.weight(1.25f), compact = true)
                }
            }
        }

        item { AmpsRefreshBar(isLoadingShift && serverEntries.isNotEmpty()) }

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
            val cardBorderCol by animateColorAsState(
                targetValue = if (ui.isManualShiftMode) AmpsWarnBorder else Color.Transparent,
                animationSpec = tween(220),
                label = "entryBorder"
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (ui.isManualShiftMode) cardBorderCol else AmpsBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .animateContentSize(animationSpec = tween(durationMillis = 130)),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = !ui.isManualShiftMode,
                            onClick = {
                                vm.setAutoShiftMode()
                                filterDate = vm.ui.value.procDate
                                filterShift = vm.ui.value.shift
                            },
                            label = { Text("Auto (Live)", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsTealSoft, selectedLabelColor = AmpsTealDark)
                        )
                        FilterChip(
                            selected = ui.isManualShiftMode,
                            onClick = {
                                vm.setManualDateAndShift(ui.procDate, ui.shift)
                                filterDate = ui.procDate
                                filterShift = ui.shift
                            },
                            label = { Text("Manual", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFDE68A), selectedLabelColor = Color(0xFF92400E))
                        )
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(999.dp))
                                .background(AmpsInfoSoft)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("Can #${ui.canNo}", fontWeight = FontWeight.ExtraBold, color = AmpsNavy, fontSize = 12.sp)
                        }
                    }

                    AnimatedVisibility(
                        visible = !ui.isManualShiftMode,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(AmpsSurfaceAlt)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AmpsLiveDot(color = AmpsSuccess, sizeDp = 7)
                                    Text(
                                        "${formatIsoToDisplay(ui.procDate)} • ${ui.shift} Shift",
                                        color = AmpsNavy, fontSize = 11.5.sp, fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "Sync Clock",
                                    color = AmpsTeal,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        vm.syncAutoShiftIfNeeded(force = true)
                                        filterDate = vm.ui.value.procDate
                                        filterShift = vm.ui.value.shift
                                    }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = ui.shift == "AM",
                                    onClick = {
                                        vm.setLiveShiftOverride("AM")
                                        filterDate = vm.ui.value.procDate
                                        filterShift = "AM"
                                    },
                                    label = { Text("AM Shift", fontSize = 10.5.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsInfoSoft, selectedLabelColor = AmpsNavyDark)
                                )
                                FilterChip(
                                    selected = ui.shift == "PM",
                                    onClick = {
                                        vm.setLiveShiftOverride("PM")
                                        filterDate = vm.ui.value.procDate
                                        filterShift = "PM"
                                    },
                                    label = { Text("PM Shift", fontSize = 10.5.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsInfoSoft, selectedLabelColor = AmpsNavyDark)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = ui.isManualShiftMode,
                        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AmpsDateSelectorRow(
                                selectedIso = ui.procDate,
                                onDateChange = { d ->
                                    vm.setManualDateAndShift(d, ui.shift)
                                    filterDate = d
                                    filterShift = ui.shift
                                },
                                label = "Manual Milk Date"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                FilterChip(
                                    selected = ui.shift == "AM",
                                    onClick = { vm.setManualDateAndShift(ui.procDate, "AM"); filterDate = ui.procDate; filterShift = "AM" },
                                    label = { Text("AM Shift", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFDE68A), selectedLabelColor = Color(0xFF92400E))
                                )
                                FilterChip(
                                    selected = ui.shift == "PM",
                                    onClick = { vm.setManualDateAndShift(ui.procDate, "PM"); filterDate = ui.procDate; filterShift = "PM" },
                                    label = { Text("PM Shift", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFDE68A), selectedLabelColor = Color(0xFF92400E))
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = {
                                    vm.setAutoShiftMode()
                                    filterDate = vm.ui.value.procDate
                                    filterShift = vm.ui.value.shift
                                }) {
                                    Text("↺ Live Auto", fontSize = 11.sp, color = AmpsTeal, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Live Weighing Scale & Analyzer Continuity Strip (USB-OTG & Bluetooth SPP)
                    if (ui.scaleConnected || ui.analyserConnected) {
                        val isNegScale = ui.scaleConnected && ((ui.liveScaleLtr ?: 0.0) < 0.0)
                        val stripBg = when {
                            isNegScale -> Color(0xFFFEF2F2)
                            ui.scaleConnected -> Color(0xFFECFDF5)
                            else -> AmpsSurfaceAlt
                        }
                        val stripBorder = when {
                            isNegScale -> AmpsDanger.copy(alpha = 0.55f)
                            ui.scaleConnected -> AmpsSuccess.copy(alpha = 0.45f)
                            else -> AmpsBorder
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = stripBg),
                            border = BorderStroke(1.dp, stripBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                        AmpsLiveDot(color = if (isNegScale) AmpsDanger else if (ui.scaleConnected) AmpsSuccess else AmpsInfo, sizeDp = 8)
                                        Column {
                                            Text(
                                                if (ui.scaleConnected) {
                                                    val wtDisp = ui.liveScaleDisplay.ifBlank { "0.000" }
                                                    "⚖️ Scale Live: $wtDisp L${if (!ui.liveScaleStable) " (~)" else ""}"
                                                } else {
                                                    "🧪 Analyser Connected"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isNegScale) Color(0xFFB91C1C) else AmpsDairyGreen
                                            )
                                            if (ui.scaleConnected && ui.liveScaleRaw.isNotBlank()) {
                                                Text(
                                                    if (isNegScale) "RX: ${ui.liveScaleRaw} · Tap Tare (T) to zero" else "RX: ${ui.liveScaleRaw}",
                                                    fontSize = 9.5.sp,
                                                    color = if (isNegScale) Color(0xFF991B1B) else AmpsMuted
                                                )
                                            }
                                            if (ui.analyserConnected && ui.scaleConnected) {
                                                Text("🧪 Analyser Live · Auto-fill active", fontSize = 9.5.sp, color = AmpsMuted)
                                            }
                                        }
                                    }
                                    if (ui.scaleConnected) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = { vm.toggleScaleLiveAutoFill(!ui.scaleLiveAutoFill) },
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, if (ui.scaleLiveAutoFill) AmpsSuccess else AmpsWarn),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text(
                                                    if (ui.scaleLiveAutoFill) "Live ON" else "Hold",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (ui.scaleLiveAutoFill) AmpsSuccess else Color(0xFFB45309)
                                                )
                                            }
                                            Button(
                                                onClick = { vm.tareScaleNow(silent = false) },
                                                colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("Tare (T)", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                                if (ui.scaleConnected) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.toggleAutoTareAfterSave(!ui.autoTareAfterSave) }) {
                                            Checkbox(
                                                checked = ui.autoTareAfterSave,
                                                onCheckedChange = vm::toggleAutoTareAfterSave,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("Auto-Tare after Save (${ui.auth.tareCommand.ifBlank { "T" }})", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AmpsNavy)
                                        }
                                        Text(
                                            "Hardware ⚙",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmpsTeal,
                                            modifier = Modifier.clickable { onOpenHardware() }
                                        )
                                    }
                                }
                            }
                        }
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
                            label = { val mt = ui.matchedMember?.let { HardwarePresets.shortMilkTypeCode(it.animalType) }; Text(if (mt != null) "Producer [$mt] (${members.size})" else "Producer (${members.size})") },
                            singleLine = true,
                            modifier = Modifier.weight(0.46f)
                        )
                        OutlinedButton(onClick = { showPicker = true }, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(0.22f).height(52.dp)) {
                            Text("Pick", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        }
                    }

                    liveDupWarning?.let { w ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = AmpsDangerSoft),
                            border = BorderStroke(1.dp, AmpsDanger),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                w,
                                color = Color(0xFF991B1B),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                    memberNotFoundWarning?.let { w ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = AmpsWarnSoft),
                            border = BorderStroke(1.dp, AmpsWarnBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "✕ $w",
                                color = Color(0xFF92400E),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    val handleFatTyped: (String) -> Unit = { raw ->
                        val clean = raw.filter { it.isDigit() || it == '.' }.take(5)
                        val growing = clean.length > prevFatInput.length
                        if (growing && !clean.contains(".")) {
                            val num = clean.toIntOrNull()
                            if ((clean.length == 2 && num != null && num in 13..99) ||
                                (clean.length == 3 && num != null && num in 100..120)
                            ) {
                                val norm = "%.1f".format(Locale.US, num / 10.0)
                                prevFatInput = norm
                                vm.onFatChanged(norm)
                                snfFocus.requestFocus()
                            } else {
                                prevFatInput = clean
                                vm.onFatChanged(clean)
                            }
                        } else {
                            prevFatInput = clean
                            vm.onFatChanged(clean)
                        }
                    }
                    val handleSnfTyped: (String) -> Unit = { raw ->
                        val clean = raw.filter { it.isDigit() || it == '.' }.take(5)
                        val growing = clean.length > prevSnfInput.length
                        if (growing && !clean.contains(".")) {
                            val num = clean.toIntOrNull()
                            if ((clean.length == 2 && num != null && num in 13..99) ||
                                (clean.length == 3 && num != null && num in 100..120)
                            ) {
                                val norm = "%.1f".format(Locale.US, num / 10.0)
                                prevSnfInput = norm
                                vm.onSnfChanged(norm)
                            } else {
                                prevSnfInput = clean
                                vm.onSnfChanged(clean)
                            }
                        } else {
                            prevSnfInput = clean
                            vm.onSnfChanged(clean)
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
                                onValueChange = handleFatTyped,
                                label = { Text("FAT %") },
                                placeholder = { Text("45→4.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { vm.commitFatShorthand(); snfFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(fatFocus).onFocusChanged { if (!it.isFocused) vm.commitFatShorthand() }
                            )
                            OutlinedTextField(
                                value = ui.snfInput,
                                onValueChange = handleSnfTyped,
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
                                onValueChange = handleFatTyped,
                                label = { Text("FAT %") },
                                placeholder = { Text("45→4.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { vm.commitFatShorthand(); snfFocus.requestFocus() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(fatFocus).onFocusChanged { if (!it.isFocused) vm.commitFatShorthand() }
                            )
                            OutlinedTextField(
                                value = ui.snfInput,
                                onValueChange = handleSnfTyped,
                                label = { Text("SNF %") },
                                placeholder = { Text("85→8.5", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { attemptSave() }),
                                singleLine = true,
                                modifier = Modifier.weight(1f).focusRequester(snfFocus).onFocusChanged { if (!it.isFocused) vm.commitSnfShorthand() }
                            )
                        }
                    }

                    // CLR & Water % row (non-editable — auto-filled by Milk Analyser)
                    val roColors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = AmpsInk,
                        disabledContainerColor = Color(0xFFF1F5F9),
                        disabledBorderColor = AmpsBorder,
                        disabledLabelColor = AmpsMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = ui.lrInput,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            colors = roColors,
                            label = { Text("CLR / LR") },
                            singleLine = true,
                            modifier = Modifier.weight(0.5f)
                        )
                        OutlinedTextField(
                            value = ui.waterInput,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            colors = roColors,
                            label = { Text("Water %") },
                            singleLine = true,
                            modifier = Modifier.weight(0.5f)
                        )
                        Column(modifier = Modifier.weight(0.75f), horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Rate: ₹${"%.2f".format(Locale.US, ui.computedRate)}/L", fontWeight = FontWeight.Bold, color = if (ui.computedRate <= 0.0) AmpsDanger else AmpsTeal, fontSize = 11.5.sp)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(AmpsWarnSoft)
                                        .clickable { onOpenRateChart() }
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                ) {
                                    Text("Chart", color = Color(0xFFB45309), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (ui.rateSourceLabel.isNotBlank()) Text(ui.rateSourceLabel, color = AmpsMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                            AnimatedContent(
                                targetState = "₹${"%.2f".format(Locale.US, ui.computedAmount)}",
                                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                                label = "liveTotal"
                            ) { amtStr ->
                                Text(amtStr, fontWeight = FontWeight.Black, fontSize = 19.sp, color = AmpsNavy)
                            }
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

                    val enteredQty = ui.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
                    val canCap = ui.auth.canCapacityLtr
                    if (enteredQty > 0.0 && canCap > 0.0 && enteredQty > canCap) {
                        Text(
                            "ℹ️ Exceeds single can capacity (${"%.0f".format(Locale.US, canCap)} L) — splits across cans.",
                            color = AmpsInfo,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) { Checkbox(checked = ui.showKgs, onCheckedChange = vm::toggleShowKgs); Text("KG", fontSize = 10.5.sp, color = AmpsInk, maxLines = 1, softWrap = false) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1.1f)) { Checkbox(checked = ui.printBill, onCheckedChange = vm::togglePrint); Text("Print", fontSize = 10.5.sp, color = AmpsInk, maxLines = 1, softWrap = false) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1.05f)) { Checkbox(checked = ui.sendSms, onCheckedChange = vm::toggleSms); Text("SMS", fontSize = 10.5.sp, color = AmpsInk, maxLines = 1, softWrap = false) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1.15f)) { Checkbox(checked = ui.ttsEnabled, onCheckedChange = vm::toggleTts); Text("Voice", fontSize = 10.5.sp, color = AmpsInk, maxLines = 1, softWrap = false) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowDupChecked, onCheckedChange = { allowDupChecked = it })
                        Text(
                            "Allow 2nd Entry (max 2 per member/shift)",
                            fontSize = 11.sp,
                            fontWeight = if (allowDupChecked) FontWeight.Bold else FontWeight.Normal,
                            color = if (allowDupChecked) AmpsDanger else AmpsMuted
                        )
                    }
                    AnimatedVisibility(
                        visible = ui.ttsEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                Text("Voice:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
                                listOf("english" to "EN", "tamil" to "தமிழ்", "hindi" to "हिन्दी", "both" to "EN+TA", "en_hi" to "EN+HI").forEach { (k, lbl) ->
                                    FilterChip(
                                        selected = ui.voiceLang == k,
                                        onClick = { vm.setVoiceLang(k) },
                                        label = { Text(lbl, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                                    )
                                }
                            }
                            Text("Speaks: Code + Name + Litres + Rate + Total", fontSize = 10.sp, color = AmpsMuted)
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
                            val td = todayIsoDate()
                            val yd = yesterdayIsoDate()
                            FilterChip(selected = filterDate == td, onClick = { filterDate = td }, label = { Text("Today", fontSize = 10.sp) })
                            FilterChip(selected = filterDate == yd, onClick = { filterDate = yd }, label = { Text("Yest.", fontSize = 10.sp) })
                            FilterChip(selected = filterDate == "all", onClick = { filterDate = "all" }, label = { Text("All", fontSize = 10.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchTxt,
                            onValueChange = { searchTxt = it },
                            label = { Text("Search code, name, bill") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { hideKeypad(); loadServerShift() }),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { hideKeypad(); loadServerShift() }, colors = ButtonDefaults.buttonColors(containerColor = AmpsNavy)) {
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

        if (isLoadingShift && serverEntries.isEmpty()) {
            item { AmpsLoadingCard("Loading shift entries...") }
        }
        val srvSeqById = mutableMapOf<Long, Int>().apply {
            val seen = mutableMapOf<String, Int>()
            serverEntries.sortedBy { it.optLong("id", 0L) }.forEach { rowObj ->
                val sk = "${rowObj.optString("mem_code").trim()}|${normalizeToIsoDate(rowObj.optString("proc_date"))}|${rowObj.optString("shift").uppercase(Locale.US)}"
                val c = (seen[sk] ?: 0) + 1
                seen[sk] = c
                put(rowObj.optLong("id", 0L), c)
            }
        }
        items(items = serverEntries, key = { "s_${it.optLong("id", 0L)}_${it.optString("bill_no")}" }) { r ->
            val id = r.optLong("id", 0L)
            val seqNo = srvSeqById[id] ?: 1
            val is2nd = seqNo >= 2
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
            Card(
                colors = CardDefaults.cardColors(containerColor = if (is2nd) Color(0xFFFFFBEB) else Color.White),
                border = if (is2nd) BorderStroke(1.2.dp, AmpsWarn) else null,
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                            Text("#$mc  $mName", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = AmpsInk)
                            if (is2nd) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AmpsDairyGold)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text("${if (seqNo == 2) "2ND" else "${seqNo}TH"}", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                        Text("₹${"%.2f".format(Locale.US, amt)}", fontWeight = FontWeight.Black, color = AmpsTeal, fontSize = 14.sp)
                    }
                    Text(
                        "$billNo • ${BluetoothThermalPrinter.formatShortDisplayDate(r.optString("proc_date"))} ${r.optString("shift")} • ${"%.3f".format(Locale.US, qty)} L • ₹${"%.2f".format(Locale.US, rate)}/L",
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
                            val socHdr = ui.auth.societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)
                            val pDateClean = formatIsoToDisplay(normalizeToIsoDate(r.optString("proc_date")))
                            val slip = "$socHdr\n--------------------------------\nBILL: $billNo  SHIFT: ${r.optString("shift")}\nDATE: $pDateClean ${r.optString("proc_time")}\nCODE: #$mc $mName\n--------------------------------\nQTY : ${"%.3f".format(Locale.US, qty)} L   FAT: $fat\nRATE: ${"%.2f".format(Locale.US, rate)}     SNF: $snf\nCLR : $clr       WTR: $wtr%\n--------------------------------\nNET TOTAL : Rs.${"%.2f".format(Locale.US, amt)}"
                            onPrintReceipt(ui.auth.printerWidth, "Bill $billNo", slip)
                        }) { Text("Print", fontSize = 11.5.sp, color = AmpsTeal) }
                        TextButton(onClick = {
                            scope.launch {
                                actionBusyText = "Sending SMS/WA..."
                                api.sendProcurementSms(id).onSuccess {
                                    actionBusyText = null
                                    val m = it.optString("message", "SMS/WA queued")
                                    vm.notifyBanner(m, isError = false, title = "SMS/WA Sent", pushSystem = true)
                                    popupMsg = PopupMessage("SMS / WhatsApp Queued", m, isError = false)
                                }.onFailure {
                                    actionBusyText = null
                                    popupMsg = PopupMessage("SMS/WA Failed", it.message ?: "SMS failed", isError = true)
                                }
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
