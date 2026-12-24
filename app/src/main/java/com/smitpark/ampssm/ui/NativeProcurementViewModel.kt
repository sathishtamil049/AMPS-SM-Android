package com.smitpark.ampssm.ui

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smitpark.ampssm.data.AmpsDatabase
import com.smitpark.ampssm.data.AppNotifier
import com.smitpark.ampssm.data.CachedMemberEntity
import com.smitpark.ampssm.data.LoginResult
import com.smitpark.ampssm.data.MobileApiClient
import com.smitpark.ampssm.data.MobileAuthState
import com.smitpark.ampssm.data.ProcurementQueueEntity
import com.smitpark.ampssm.sync.ProcurementSyncWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class NativeProcUiState(
    val auth: MobileAuthState = MobileAuthState(),
    val isLoggedIn: Boolean = false,
    val isLocked: Boolean = false,
    val pendingOtpToken: String = "",
    val otpChannel: String = "both",
    val authError: String = "",
    val isBusy: Boolean = false,
    val statusBanner: String = "",
    val isErrorBanner: Boolean = false,
    val serverUrl: String = "https://aavin.smitpark.co.in",
    val lastCatalogSync: String = "Never",
    val lastQueueSync: String = "Never",

    val procDate: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
    val shift: String = if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 12) "AM" else "PM",
    val canNo: String = "1",
    val memCodeInput: String = "",
    val matchedMember: CachedMemberEntity? = null,
    val qtyLtrInput: String = "",
    val kgsInput: String = "",
    val showKgs: Boolean = false,
    val fatInput: String = "",
    val snfInput: String = "",
    val lrInput: String = "0.0",
    val waterInput: String = "0.0",
    val computedRate: Double = 0.0,
    val computedAmount: Double = 0.0,
    val rateSourceLabel: String = "",
    val sendSms: Boolean = false,
    val printBill: Boolean = false,
    val ttsEnabled: Boolean = true,
    val voiceLang: String = "english",
    val memberRuleNote: String = "",
    val idleTimeoutMinutes: Int = 5,
    val pinNotSetDialog: Boolean = false,
    val leaveGuardHwWarn: Boolean = true,
    val activeHubTab: String = "purchase",
    val leaveToWebTick: Int = 0,
    val scaleStatus: String = "Disconnected",
    val analyserStatus: String = "Disconnected",
    val lastReceiptText: String = "",
    val lastReceiptWidth: String = "2inch",
    val syncTick: Int = 0
)

class NativeProcurementViewModel(app: Application) : AndroidViewModel(app) {

    private val api = MobileApiClient(app)
    private val db = AmpsDatabase.get(app)
    private val dao = db.dao()

    private val _ui = MutableStateFlow(NativeProcUiState())
    val ui: StateFlow<NativeProcUiState> = _ui.asStateFlow()

    private val _lastActivityMs = MutableStateFlow(System.currentTimeMillis())
    val lastActivityMs: StateFlow<Long> = _lastActivityMs.asStateFlow()

    fun recordActivity() {
        _lastActivityMs.value = System.currentTimeMillis()
    }

    private val _serialLogs = MutableStateFlow<List<String>>(emptyList())
    val serialLogs: StateFlow<List<String>> = _serialLogs.asStateFlow()

    private val filterPair = MutableStateFlow(
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) to
            (if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 12) "AM" else "PM")
    )

    val members: StateFlow<List<CachedMemberEntity>> = dao.observeMembers()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pendingCount: StateFlow<Int> = dao.observePendingCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val failedCount: StateFlow<Int> = dao.observeFailedCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val syncedCount: StateFlow<Int> = dao.observeSyncedCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val allQueue: StateFlow<List<ProcurementQueueEntity>> = dao.observeAllQueue()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val shiftQueue: StateFlow<List<ProcurementQueueEntity>> = filterPair
        .flatMapLatest { (d, sh) -> dao.observeShiftQueue(d, sh) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        val saved = api.loadSavedAuthState()
        val hasTok = saved.token.isNotBlank()
        val lockOnStart = hasTok && api.isPinEnabled()
        _ui.value = _ui.value.copy(
            auth = saved,
            isLoggedIn = hasTok,
            isLocked = lockOnStart,
            lastReceiptWidth = saved.printerWidth,
            serverUrl = api.getServerUrl(),
            lastCatalogSync = api.getLastCatalogSync(),
            lastQueueSync = api.getLastQueueSync(),
            idleTimeoutMinutes = api.getIdleTimeoutMinutes(),
            leaveGuardHwWarn = api.getLeaveGuardHwWarn(),
            showKgs = api.getShowKgsPref(saved.showKgsDefault),
            printBill = saved.autoPrintDefault,
            sendSms = saved.autoSmsDefault,
            voiceLang = api.getVoiceLanguage()
        )
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale("en", "IN")
            }
        }
        if (hasTok) refreshBootstrapAndSync(silent = true)
    }

    fun setIdleTimeoutMinutes(mins: Int) {
        api.setIdleTimeoutMinutes(mins)
        _ui.value = _ui.value.copy(idleTimeoutMinutes = api.getIdleTimeoutMinutes())
        val label = if (mins <= 0) "Off" else "$mins min"
        notifyBanner("Idle auto-lock set to $label", isError = false)
    }

    fun refreshPermissionsOnly(showToastBanner: Boolean = false) {
        viewModelScope.launch {
            val res = api.refreshAuthState()
            res.fold(
                onSuccess = { st ->
                    _ui.value = _ui.value.copy(auth = st, idleTimeoutMinutes = api.getIdleTimeoutMinutes())
                    if (showToastBanner) {
                        val rights = buildList {
                            if (st.canAddRecord) add("Add")
                            if (st.canEditRecord) add("Edit")
                            if (st.canDeleteRecord) add("Delete")
                        }.joinToString("/").ifEmpty { "View Only" }
                        notifyBanner("Rights refreshed: ${st.role.uppercase(Locale.US)} ($rights)", isError = false)
                    }
                },
                onFailure = { e ->
                    if (e.message == "REVOKED" || e.message == "TOKEN_EXPIRED") {
                        signOutLocal()
                        _ui.value = _ui.value.copy(authError = "Your account was disabled or session expired. Sign in again.")
                    } else if (showToastBanner) {
                        notifyBanner("Could not refresh rights (offline): ${e.message}", isError = true)
                    }
                }
            )
        }
    }

    private fun applyMemberBillRule(m: CachedMemberEntity?) {
        val stNow = _ui.value
        val defPrint = stNow.auth.autoPrintDefault
        val defSms = stNow.auth.autoSmsDefault
        if (m == null) {
            _ui.value = stNow.copy(
                printBill = defPrint,
                sendSms = defSms,
                memberRuleNote = ""
            )
            return
        }
        val mode = m.billMode.trim().uppercase(Locale.US)
        // Strict safety: member preference can OPT-OUT (turn OFF), never override a global OFF setting!
        val (pBill, sSms, note) = when (mode) {
            "BILL & SMS", "BILL+SMS" -> Triple(defPrint, defSms, "Member Pref: BILL & SMS")
            "BILL ONLY" -> Triple(defPrint, false, "Member Pref: BILL ONLY (SMS Off)")
            "SMS ONLY" -> Triple(false, defSms, "Member Pref: SMS ONLY (Print Off)")
            "NONE" -> Triple(false, false, "Member Pref: NONE (Print/SMS Off)")
            else -> {
                val wb = (m.wantBill == 1)
                Triple(defPrint && wb, defSms, if (wb) "Member Pref: Print" else "Member Pref: No Print")
            }
        }
        val fullNote = if (!m.status.equals("Active", ignoreCase = true) && m.status.isNotBlank()) {
            "INACTIVE (${m.status}) • $note"
        } else note
        _ui.value = stNow.copy(
            printBill = pBill,
            sendSms = sSms,
            memberRuleNote = fullNote
        )
    }

    fun findLocalDuplicate(procDate: String, shift: String, memCode: String): ProcurementQueueEntity? {
        val norm = memCode.trim().trimStart('0').ifEmpty { "0" }
        return allQueue.value.firstOrNull {
            it.syncStatus != "FAILED" &&
                it.procDate == procDate &&
                it.shift.equals(shift, ignoreCase = true) &&
                (it.memCode.equals(memCode.trim(), ignoreCase = true) ||
                    it.memCode.trimStart('0').ifEmpty { "0" } == norm)
        }
    }

    fun updateServerUrl(newUrl: String) {
        api.saveServerUrl(newUrl)
        _ui.value = _ui.value.copy(serverUrl = api.getServerUrl())
        notifyBanner("Server URL updated: ${api.getServerUrl()}", isError = false, pushSystem = false)
    }

    fun notifyBanner(msg: String, isError: Boolean = false, title: String = "AMPS-SM", pushSystem: Boolean = false) {
        _ui.value = _ui.value.copy(statusBanner = msg, isErrorBanner = isError)
        if (pushSystem) {
            AppNotifier.notifyEvent(getApplication(), title, msg)
        }
    }

    fun appendSerialLog(tag: String, line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$ts] $tag: $line"
        val cur = _serialLogs.value
        _serialLogs.value = (listOf(entry) + cur).take(80)
    }

    fun clearSerialLog() {
        _serialLogs.value = emptyList()
    }

    fun unlockWithPin(pin: String) {
        if (api.verifyPin(pin)) {
            recordActivity()
            _ui.value = _ui.value.copy(isLocked = false, authError = "")
        } else {
            _ui.value = _ui.value.copy(authError = "Incorrect PIN")
        }
    }

    fun unlockAfterBiometric() {
        recordActivity()
        _ui.value = _ui.value.copy(isLocked = false, authError = "")
        refreshBootstrapAndSync(silent = true)
    }

    fun lockNow() {
        if (api.isPinEnabled()) {
            _ui.value = _ui.value.copy(isLocked = true, authError = "")
        } else {
            _ui.value = _ui.value.copy(pinNotSetDialog = true)
        }
    }

    fun dismissPinNotSetDialog() {
        _ui.value = _ui.value.copy(pinNotSetDialog = false)
    }

    fun setLeaveGuardHwWarn(warn: Boolean) {
        api.setLeaveGuardHwWarn(warn)
        _ui.value = _ui.value.copy(leaveGuardHwWarn = warn)
    }

    fun setActiveHubTab(tab: String) {
        _ui.value = _ui.value.copy(activeHubTab = tab)
    }

    fun requestLeaveToWeb() {
        _ui.value = _ui.value.copy(leaveToWebTick = _ui.value.leaveToWebTick + 1)
    }

    fun setCanNoFromServer(can: String) {
        if (can.isNotBlank()) _ui.value = _ui.value.copy(canNo = can.trim())
    }

    fun hasProcUnsavedInputs(): Boolean {
        val st = _ui.value
        val qv = st.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
        val fv = st.fatInput.trim().toDoubleOrNull() ?: 0.0
        val sv = st.snfInput.trim().toDoubleOrNull() ?: 0.0
        return st.memCodeInput.isNotBlank() || qv > 0.0 || fv > 0.0 || sv > 0.0
    }

    fun savePin(pin: String?) {
        api.setPinCode(pin)
        notifyBanner(if (pin.isNullOrBlank()) "Quick PIN disabled" else "Quick PIN saved")
    }

    fun signIn(username: String, password: String, otpChannel: String) {
        if (username.isBlank() || password.isBlank()) {
            _ui.value = _ui.value.copy(authError = "Enter username and password.")
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(isBusy = true, authError = "")
            when (val res = api.login(username, password, otpChannel)) {
                is LoginResult.Authenticated -> {
                    _ui.value = _ui.value.copy(
                        auth = res.state,
                        isLoggedIn = true,
                        isLocked = false,
                        pendingOtpToken = "",
                        isBusy = false,
                        authError = ""
                    )
                    AppNotifier.notifyEvent(getApplication(), "Signed In", "Welcome ${res.state.fullName.ifBlank { res.state.username }}", 11)
                    refreshBootstrapAndSync(silent = false)
                }
                is LoginResult.OtpRequired -> {
                    _ui.value = _ui.value.copy(
                        isBusy = false,
                        pendingOtpToken = res.otpToken,
                        otpChannel = res.channel,
                        authError = res.message
                    )
                }
                is LoginResult.Error -> {
                    _ui.value = _ui.value.copy(isBusy = false, authError = res.message)
                }
            }
        }
    }

    fun verifyOtp(code: String) {
        val tok = _ui.value.pendingOtpToken
        if (tok.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(isBusy = true, authError = "")
            when (val res = api.verifyOtp(tok, code)) {
                is LoginResult.Authenticated -> {
                    _ui.value = _ui.value.copy(
                        auth = res.state,
                        isLoggedIn = true,
                        isLocked = false,
                        pendingOtpToken = "",
                        isBusy = false,
                        authError = ""
                    )
                    AppNotifier.notifyEvent(getApplication(), "OTP Verified", "Signed in as ${res.state.username}", 12)
                    refreshBootstrapAndSync(silent = false)
                }
                is LoginResult.OtpRequired -> _ui.value = _ui.value.copy(isBusy = false, pendingOtpToken = res.otpToken)
                is LoginResult.Error -> _ui.value = _ui.value.copy(isBusy = false, authError = res.message)
            }
        }
    }

    fun cancelOtp() {
        _ui.value = _ui.value.copy(pendingOtpToken = "", authError = "")
    }

    fun signOutLocal() {
        getApplication<Application>()
            .getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE)
            .edit().remove("mobile_bearer_token").apply()
        _ui.value = _ui.value.copy(isLoggedIn = false, isLocked = false, pendingOtpToken = "", authError = "")
    }

    fun refreshCatalogOnly() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(isBusy = true)
            val authRes = api.refreshAuthState()
            if (authRes.exceptionOrNull()?.message == "REVOKED") {
                signOutLocal()
                _ui.value = _ui.value.copy(isBusy = false, authError = "Your account was disabled or revoked by admin.")
                return@launch
            }
            val b = api.bootstrapAndCache(db)
            val updated = api.loadSavedAuthState()
            _ui.value = _ui.value.copy(
                auth = updated,
                isBusy = false,
                lastCatalogSync = api.getLastCatalogSync(),
                showKgs = api.getShowKgsPref(updated.showKgsDefault),
                printBill = if (_ui.value.matchedMember == null) updated.autoPrintDefault else _ui.value.printBill,
                sendSms = if (_ui.value.matchedMember == null) updated.autoSmsDefault else _ui.value.sendSms,
                syncTick = _ui.value.syncTick + 1
            )
            b.fold(
                onSuccess = { cnt ->
                    notifyBanner("Catalog synced: $cnt producers & rate charts", isError = false, title = "Catalog Synced", pushSystem = true)
                },
                onFailure = { e ->
                    notifyBanner("Catalog sync failed: ${e.message}", isError = true, title = "Catalog Sync Failed", pushSystem = true)
                }
            )
        }
    }

    fun syncPendingNow() {
        viewModelScope.launch {
            val pending = dao.getPendingBatch(100)
            if (pending.isEmpty()) {
                notifyBanner("All procurement entries are already synced.", isError = false)
                return@launch
            }
            _ui.value = _ui.value.copy(isBusy = true)
            val res = api.syncBatch(pending)
            res.fold(
                onSuccess = { root ->
                    val arr = root.optJSONArray("results") ?: JSONArray()
                    var okC = 0
                    var failC = 0
                    for (i in 0 until arr.length()) {
                        val row = arr.optJSONObject(i) ?: continue
                        val uuid = row.optString("client_uuid", "")
                        if (uuid.isBlank()) continue
                        when (row.optString("status", "")) {
                            "synced", "existing" -> {
                                dao.markSynced(uuid, row.optLong("id", 0L), row.optString("bill_no", ""))
                                okC++
                            }
                            "skipped" -> {
                                dao.markSynced(uuid, row.optLong("existing_id", 0L), row.optString("existing_bill_no", "DUP"))
                                okC++
                            }
                            else -> {
                                dao.markFailed(uuid, row.optString("error", "Rejected by server"))
                                failC++
                            }
                        }
                    }
                    _ui.value = _ui.value.copy(
                        isBusy = false,
                        lastQueueSync = api.getLastQueueSync(),
                        syncTick = _ui.value.syncTick + 1
                    )
                    val msg = "Queue sync: $okC synced" + if (failC > 0) ", $failC failed" else ""
                    notifyBanner(msg, isError = failC > 0, title = "Sync Complete", pushSystem = true)
                },
                onFailure = { e ->
                    _ui.value = _ui.value.copy(isBusy = false)
                    ProcurementSyncWorker.enqueueNow(getApplication())
                    notifyBanner("Offline / Sync queued: ${e.message}", isError = true, title = "Sync Pending", pushSystem = false)
                }
            )
        }
    }

    fun refreshBootstrapAndSync(silent: Boolean = false) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(isBusy = true)
            val authRes = api.refreshAuthState()
            if (authRes.exceptionOrNull()?.message == "REVOKED") {
                signOutLocal()
                _ui.value = _ui.value.copy(isBusy = false, authError = "Your account was disabled or revoked by admin.")
                return@launch
            }
            val b = api.bootstrapAndCache(db)
            ProcurementSyncWorker.enqueueNow(getApplication())
            val updated = api.loadSavedAuthState()
            _ui.value = _ui.value.copy(
                auth = updated,
                isBusy = false,
                lastCatalogSync = api.getLastCatalogSync(),
                lastQueueSync = api.getLastQueueSync(),
                showKgs = api.getShowKgsPref(updated.showKgsDefault),
                printBill = if (_ui.value.matchedMember == null) updated.autoPrintDefault else _ui.value.printBill,
                sendSms = if (_ui.value.matchedMember == null) updated.autoSmsDefault else _ui.value.sendSms,
                syncTick = _ui.value.syncTick + 1
            )
            if (!silent) {
                b.fold(
                    onSuccess = { cnt -> notifyBanner("Synced catalog ($cnt producers) & queued sync", isError = false, title = "Sync Ready", pushSystem = false) },
                    onFailure = { e -> notifyBanner("Offline mode — using cached Room data (${e.message})", isError = true) }
                )
            }
        }
    }

    fun retryQueueEntry(uuid: String) {
        viewModelScope.launch {
            dao.resetEntryToPending(uuid)
            syncPendingNow()
        }
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            dao.resetAllFailedToPending()
            syncPendingNow()
        }
    }

    fun clearSyncedHistory() {
        viewModelScope.launch {
            dao.clearSyncedHistory()
            notifyBanner("Cleared synced history from local queue")
        }
    }

    fun setShiftAndDate(date: String, shift: String) {
        val sh = when (shift.uppercase(Locale.US)) {
            "PM" -> "PM"
            "ALL", "" -> ""
            else -> "AM"
        }
        _ui.value = _ui.value.copy(procDate = date, shift = sh.ifEmpty { "AM" })
        filterPair.value = date to sh
    }

    fun findMemberByCode(code: String): CachedMemberEntity? {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return null
        val norm = trimmed.trimStart('0').ifEmpty { "0" }
        return members.value.firstOrNull {
            it.memCode.equals(trimmed, ignoreCase = true) ||
                it.memCode.trimStart('0').ifEmpty { "0" } == norm
        }
    }

    fun onMemberCodeChanged(code: String) {
        val found = findMemberByCode(code)
        _ui.value = _ui.value.copy(memCodeInput = code, matchedMember = found)
        applyMemberBillRule(found)
        if (found == null && code.trim().isNotEmpty() && members.value.isEmpty()) {
            viewModelScope.launch {
                val all = dao.getAllMembers()
                val norm = code.trim().trimStart('0').ifEmpty { "0" }
                val m = all.firstOrNull {
                    it.memCode.equals(code.trim(), ignoreCase = true) ||
                        it.memCode.trimStart('0').ifEmpty { "0" } == norm
                }
                if (m != null) {
                    _ui.value = _ui.value.copy(matchedMember = m)
                    applyMemberBillRule(m)
                    recomputeRate()
                }
            }
        } else {
            recomputeRate()
        }
    }

    fun onQtyChanged(v: String) {
        val l = v.trim().toDoubleOrNull() ?: 0.0
        val fac = _ui.value.auth.kgsFactor.takeIf { it > 0 } ?: 1.030
        val kStr = if (l > 0.0) "%.3f".format(Locale.US, l * fac) else ""
        _ui.value = _ui.value.copy(qtyLtrInput = v, kgsInput = kStr)
        recomputeRate()
    }

    fun onFatChanged(v: String) {
        _ui.value = _ui.value.copy(fatInput = v)
        recomputeRate()
    }

    fun onSnfChanged(v: String) {
        _ui.value = _ui.value.copy(snfInput = v)
        recomputeRate()
    }

    fun onLrChanged(v: String) {
        _ui.value = _ui.value.copy(lrInput = v)
    }

    fun onWaterChanged(v: String) {
        _ui.value = _ui.value.copy(waterInput = v)
    }

    /** Shorthand converter: 45 -> 4.5, 85 -> 8.5, 105 -> 10.5 */
    fun formatShorthandString(raw: String): String {
        val v = normalizeFatSnf(raw)
        return if (v > 0.0) "%.1f".format(Locale.US, v) else raw.trim()
    }

    fun commitFatShorthand() {
        val cur = _ui.value.fatInput
        if (cur.isNotBlank()) {
            _ui.value = _ui.value.copy(fatInput = formatShorthandString(cur))
            recomputeRate()
        }
    }

    fun commitSnfShorthand() {
        val cur = _ui.value.snfInput
        if (cur.isNotBlank()) {
            _ui.value = _ui.value.copy(snfInput = formatShorthandString(cur))
            recomputeRate()
        }
    }

    fun onHardwareLine(kind: String, line: String) {
        val clean = line.trim()
        appendSerialLog("RX-${kind.uppercase(Locale.US)}", clean)
        val numMatch = Regex("""[-+]?\d+(?:\.\d+)?""").find(clean)?.value?.toDoubleOrNull()
        if (kind == "scale") {
            _ui.value = _ui.value.copy(scaleStatus = clean.take(28))
            if (numMatch != null && numMatch > 0) {
                val isKgs = clean.contains("kg", ignoreCase = true)
                val kgsFac = _ui.value.auth.kgsFactor.takeIf { it > 0 } ?: 1.030
                val ltr = if (isKgs) numMatch / kgsFac else numMatch
                _ui.value = _ui.value.copy(qtyLtrInput = "%.3f".format(Locale.US, ltr), kgsInput = "%.3f".format(Locale.US, ltr * kgsFac))
                recomputeRate()
            }
        } else if (kind == "analyser") {
            _ui.value = _ui.value.copy(analyserStatus = clean.take(28))
            val parts = clean.split(Regex("[,;\\s|]+")).mapNotNull { it.toDoubleOrNull() }
            if (parts.size >= 2) {
                _ui.value = _ui.value.copy(
                    fatInput = "%.1f".format(Locale.US, normalizeFatSnf(parts[0].toString())),
                    snfInput = "%.1f".format(Locale.US, normalizeFatSnf(parts[1].toString())),
                    lrInput = if (parts.size >= 3) "%.2f".format(Locale.US, parts[2]) else _ui.value.lrInput,
                    waterInput = if (parts.size >= 4) "%.2f".format(Locale.US, parts[3]) else _ui.value.waterInput
                )
                recomputeRate()
            }
        }
    }

    fun onHardwareStatus(kind: String, status: String) {
        appendSerialLog("ST-${kind.uppercase(Locale.US)}", status)
        if (kind == "scale") _ui.value = _ui.value.copy(scaleStatus = status)
        else if (kind == "analyser") _ui.value = _ui.value.copy(analyserStatus = status)
    }

    fun toggleTts(enabled: Boolean) { _ui.value = _ui.value.copy(ttsEnabled = enabled) }
    fun toggleSms(enabled: Boolean) { _ui.value = _ui.value.copy(sendSms = enabled) }
    fun togglePrint(enabled: Boolean) { _ui.value = _ui.value.copy(printBill = enabled) }

    fun toggleShowKgs(enabled: Boolean) {
        api.setShowKgsPref(enabled)
        val cur = _ui.value
        val newKgs = if (enabled && cur.kgsInput.isBlank()) {
            val l = cur.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
            if (l > 0.0) "%.3f".format(Locale.US, l * (cur.auth.kgsFactor.takeIf { it > 0 } ?: 1.030)) else ""
        } else cur.kgsInput
        _ui.value = cur.copy(showKgs = enabled, kgsInput = newKgs)
    }

    fun onKgsChanged(v: String) {
        val k = v.trim().toDoubleOrNull() ?: 0.0
        val fac = _ui.value.auth.kgsFactor.takeIf { it > 0 } ?: 1.030
        val ltrStr = if (k > 0.0) "%.3f".format(Locale.US, k / fac) else ""
        _ui.value = _ui.value.copy(kgsInput = v, qtyLtrInput = ltrStr)
        recomputeRate()
    }

    fun setVoiceLang(lang: String) {
        api.setVoiceLanguage(lang)
        val norm = api.getVoiceLanguage()
        _ui.value = _ui.value.copy(voiceLang = norm)
        if (norm == "tamil" || norm == "both") {
            val avail = tts?.isLanguageAvailable(Locale("ta", "IN")) ?: TextToSpeech.LANG_MISSING_DATA
            if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
                notifyBanner("Tamil TTS voice pack not installed on this phone (Settings → Text-to-Speech → Tamil).", isError = true)
            }
        }
    }

    private fun speakText(text: String, locale: Locale, queueMode: Int, uttId: String): Boolean {
        val engine = tts ?: return false
        if (!ttsReady) return false
        val avail = engine.isLanguageAvailable(locale)
        if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
            return false
        }
        engine.language = locale
        engine.speak(text, queueMode, null, uttId)
        return true
    }

    private fun announceEntry(code: String, qty: Double, gross: Double, uttId: String) {
        val lang = _ui.value.voiceLang
        val qtyStr = "%.2f".format(Locale.US, qty)
        val amtStr = "%.0f".format(Locale.US, gross)
        val enText = "Code $code, $qtyStr litres, $amtStr rupees"
        val taText = "எண் $code, $qtyStr லிட்டர், $amtStr ரூபாய்"
        val enLoc = Locale("en", "IN")
        val taLoc = Locale("ta", "IN")
        when (lang) {
            "tamil" -> {
                if (!speakText(taText, taLoc, TextToSpeech.QUEUE_FLUSH, "${uttId}_ta")) {
                    speakText(enText, enLoc, TextToSpeech.QUEUE_FLUSH, "${uttId}_en_fb")
                }
            }
            "both" -> {
                val enOk = speakText(enText, enLoc, TextToSpeech.QUEUE_FLUSH, "${uttId}_en")
                val qMode = if (enOk) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
                speakText(taText, taLoc, qMode, "${uttId}_ta")
            }
            else -> speakText(enText, enLoc, TextToSpeech.QUEUE_FLUSH, "${uttId}_en")
        }
    }

    fun testVoice() {
        announceEntry("7", 1.50, 62.0, "test_${System.currentTimeMillis()}")
    }

    fun removeSyncedQueueByServer(serverId: Long, billNo: String) {
        viewModelScope.launch {
            dao.deleteByServerRef(serverId, billNo)
        }
    }

    fun normalizeFatSnf(raw: String): Double {
        val v = raw.trim().toDoubleOrNull() ?: 0.0
        if (v <= 0.0) return 0.0
        return if (v >= 13.0 && v < 120.0) (v / 10.0) else v
    }

    private suspend fun resolveRateLocal(animal: String, fat: Double, snf: Double, auth: MobileAuthState): Pair<Double, String> {
        val fatR = kotlin.math.round(fat * 10.0) / 10.0
        val snfR = kotlin.math.round(snf * 10.0) / 10.0
        val tsSum = kotlin.math.round((fatR + snfR) * 100.0) / 100.0
        val mode = auth.rateMode.trim().lowercase(Locale.US)

        suspend fun lookupMatrix(): Pair<Double, String>? {
            val row = dao.findMatrixRate(animal, fatR, snfR) ?: dao.findMatrixRateAnyAnimal(fatR, snfR)
            return if (row != null && row.ratePerLtr > 0.0) {
                (kotlin.math.round(row.ratePerLtr * 100.0) / 100.0) to "Matrix"
            } else null
        }

        suspend fun lookupSlab(): Pair<Double, String>? {
            val slab = dao.findTsSlab(animal, tsSum) ?: dao.findTsSlabAnyAnimal(tsSum)
            return if (slab != null && slab.tsRate > 0.0) {
                val r = kotlin.math.round(tsSum * (slab.tsRate / 100.0) * 100.0) / 100.0
                r to "TS Slab (${"%.2f".format(Locale.US, slab.tsRate)})"
            } else null
        }

        fun calcFormula(): Pair<Double, String> {
            val f = auth.tsFactor.takeIf { it > 0.0 } ?: 3.40
            val r = kotlin.math.round(tsSum * f * 100.0) / 100.0
            return r to "TS Formula (×${"%.2f".format(Locale.US, f)})"
        }

        return when (mode) {
            "matrix_table" -> lookupMatrix() ?: (0.0 to "Matrix (Not Found)")
            "ts_slab" -> lookupSlab() ?: calcFormula()
            "ts_formula" -> calcFormula()
            else -> lookupMatrix() ?: lookupSlab() ?: calcFormula()
        }
    }

    private fun recomputeRate() {
        val st = _ui.value
        val qty = st.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
        val fat = normalizeFatSnf(st.fatInput)
        val snf = normalizeFatSnf(st.snfInput)
        if (qty <= 0.0 || fat <= 0.0 || snf <= 0.0) {
            _ui.value = st.copy(computedRate = 0.0, computedAmount = 0.0, rateSourceLabel = "")
            return
        }
        viewModelScope.launch {
            val animal = st.matchedMember?.animalType ?: "Cow"
            val (rate, srcLbl) = resolveRateLocal(animal, fat, snf, st.auth)
            val inc = st.matchedMember?.incentivePerLtr ?: 0.0
            val amt = kotlin.math.round(qty * (rate + inc) * 100.0) / 100.0
            _ui.value = _ui.value.copy(
                computedRate = rate,
                computedAmount = amt,
                rateSourceLabel = srcLbl
            )
        }
    }

    fun saveEntryNative(onPrintRequested: (widthMode: String, title: String, text: String) -> Unit, allowDuplicate: Boolean = false, onSavedResetFocus: (() -> Unit)? = null) {
        val st = _ui.value
        if (!st.auth.canAddRecord) {
            notifyBanner("Permission denied: Add right required for Milk Purchase.", isError = true)
            return
        }
        val code = st.memCodeInput.trim()
        val qty = st.qtyLtrInput.trim().toDoubleOrNull() ?: 0.0
        val fat = normalizeFatSnf(st.fatInput)
        val snf = normalizeFatSnf(st.snfInput)
        val lrV = st.lrInput.trim().toDoubleOrNull() ?: 0.0
        val waterV = st.waterInput.trim().toDoubleOrNull() ?: 0.0
        if (code.isBlank() || qty <= 0.0 || fat <= 0.0 || snf <= 0.0 || fat > 12.0 || snf > 12.0) {
            notifyBanner("Enter Member Code, Litres (>0), FAT & SNF (0.1–12.0; e.g. 45 → 4.5)", isError = true)
            return
        }
        val memberName = st.matchedMember?.name ?: "Producer #$code"
        val mobile = st.matchedMember?.mobileNo ?: ""
        val animal = st.matchedMember?.animalType ?: "Cow"
        val inc = st.matchedMember?.incentivePerLtr ?: 0.0
        val nowTime = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        val uuid = UUID.randomUUID().toString()

        viewModelScope.launch {
            val (resolvedRate, _) = resolveRateLocal(animal, fat, snf, st.auth)
            val rate = if (resolvedRate > 0.0) resolvedRate else st.computedRate
            val gross = kotlin.math.round(qty * (rate + inc) * 100.0) / 100.0
            val row = ProcurementQueueEntity(
                clientUuid = uuid,
                procDate = st.procDate,
                procTime = nowTime,
                shift = st.shift,
                canNo = st.canNo,
                memCode = code,
                memberName = memberName,
                mobileNo = mobile,
                animalType = animal,
                qtyLtr = qty,
                fat = fat,
                snf = snf,
                lrVal = lrV,
                waterPct = waterV,
                ratePerLtr = rate,
                incentivePerLtr = inc,
                grossAmount = gross,
                sendSms = if (st.sendSms) 1 else 0,
                allowDuplicate = if (allowDuplicate) 1 else 0,
                syncStatus = "PENDING"
            )
            dao.insertQueueEntry(row)
            ProcurementSyncWorker.enqueueNow(getApplication())

            val receiptText = buildReceiptText(st.auth.societyName, row)
            if (st.ttsEnabled && ttsReady) {
                announceEntry(code, qty, gross, uuid)
            }
            if (st.printBill) {
                onPrintRequested(st.auth.printerWidth, "Receipt #$code", receiptText)
            }
            val nextCan = (st.canNo.toIntOrNull()?.plus(1) ?: 1).toString()
            _ui.value = _ui.value.copy(
                memCodeInput = "",
                matchedMember = null,
                memberRuleNote = "",
                qtyLtrInput = "",
                kgsInput = "",
                fatInput = "",
                snfInput = "",
                lrInput = "0.0",
                waterInput = "0.0",
                computedRate = 0.0,
                computedAmount = 0.0,
                rateSourceLabel = "",
                printBill = st.auth.autoPrintDefault,
                sendSms = st.auth.autoSmsDefault,
                canNo = nextCan,
                lastReceiptText = receiptText,
                syncTick = _ui.value.syncTick + 1
            )
            notifyBanner(
                "Saved #$code $memberName • ${"%.3f".format(Locale.US, qty)} L • FAT $fat / SNF $snf • ₹${"%.2f".format(Locale.US, gross)}",
                isError = false,
                title = "Milk Entry Saved",
                pushSystem = true
            )
            onSavedResetFocus?.invoke()
        }
    }

    fun deleteQueueEntry(localId: Long) {
        viewModelScope.launch {
            dao.deleteQueueEntry(localId)
            notifyBanner("Deleted local offline entry", isError = false, title = "Local Entry Deleted", pushSystem = true)
        }
    }

    fun exportOfflineBackupJson(onResult: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val all = dao.getAllQueue(500)
                val arr = JSONArray()
                for (r in all) {
                    arr.put(JSONObject().apply {
                        put("client_uuid", r.clientUuid)
                        put("proc_date", r.procDate)
                        put("proc_time", r.procTime)
                        put("shift", r.shift)
                        put("can_no", r.canNo)
                        put("mem_code", r.memCode)
                        put("member_name", r.memberName)
                        put("qty_ltr", r.qtyLtr)
                        put("fat", r.fat)
                        put("snf", r.snf)
                        put("lr_val", r.lrVal)
                        put("water_pct", r.waterPct)
                        put("rate_per_ltr", r.ratePerLtr)
                        put("gross_amount", r.grossAmount)
                        put("sync_status", r.syncStatus)
                        put("last_error", r.lastError)
                    })
                }
                val root = JSONObject().apply {
                    put("exported_at", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()))
                    put("count", all.size)
                    put("items", arr)
                }
                val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                val outFile = File(dir, "AMPS_Room_Offline_${_ui.value.procDate}.json")
                outFile.writeText(root.toString(2), Charsets.UTF_8)
                onResult(outFile.absolutePath)
            } catch (e: Exception) {
                onResult("ERROR:${e.message}")
            }
        }
    }

    private fun buildReceiptText(society: String, r: ProcurementQueueEntity): String {
        val sep = "--------------------------------"
        return buildString {
            appendLine(society.uppercase(Locale.US))
            appendLine(sep)
            appendLine("DATE : ${r.procDate}  SHIFT: ${r.shift}")
            appendLine("CODE : #${r.memCode}  ${r.memberName.take(18)}")
            appendLine(sep)
            appendLine("QTY  : ${"%.3f".format(Locale.US, r.qtyLtr)} L   FAT : ${"%.1f".format(Locale.US, r.fat)}")
            appendLine("RATE : ${"%.2f".format(Locale.US, r.ratePerLtr)}     SNF : ${"%.1f".format(Locale.US, r.snf)}")
            if (r.lrVal > 0 || r.waterPct > 0) {
                appendLine("CLR  : ${"%.1f".format(Locale.US, r.lrVal)}     WTR : ${"%.1f".format(Locale.US, r.waterPct)}%")
            }
            appendLine(sep)
            appendLine("NET TOTAL : Rs.${"%.2f".format(Locale.US, r.grossAmount)}")
            appendLine("CAN:${r.canNo} (${r.syncStatus})")
        }
    }

    override fun onCleared() {
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }
}
