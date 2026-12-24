package com.smitpark.ampssm.data

import android.content.Context
import com.smitpark.ampssm.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MobileAuthState(
    val token: String = "",
    val username: String = "",
    val fullName: String = "",
    val role: String = "",
    val allowedModules: Set<String> = emptySet(),
    val hasExplicitModules: Boolean = false,
    val canAdd: Boolean = true,
    val canEdit: Boolean = true,
    val canDelete: Boolean = true,
    val rateMode: String = "matrix_table",
    val tsFactor: Double = 3.40,
    val canCapacityLtr: Double = 40.0,
    val kgsFactor: Double = 1.030,
    val tareCommand: String = "T",
    val showKgsDefault: Boolean = false,
    val autoPrintDefault: Boolean = false,
    val autoSmsDefault: Boolean = false,
    val printerWidth: String = "2inch",
    val billLanguage: String = "english",
    val societyName: String = "VRPD-19 Koovadu MPCS"
) {
    val isAdmin: Boolean
        get() = role.equals("admin", ignoreCase = true)

    fun canAccessModule(moduleKey: String): Boolean {
        if (isAdmin) return true
        if (!hasExplicitModules) return true // legacy pre-v3.3.1 session until token/refresh runs
        return allowedModules.contains(moduleKey.trim().lowercase(Locale.US))
    }

    fun canAccessAny(vararg moduleKeys: String): Boolean {
        if (isAdmin || !hasExplicitModules) return true
        return moduleKeys.any { allowedModules.contains(it.trim().lowercase(Locale.US)) }
    }

    val canAddRecord: Boolean get() = isAdmin || canAdd
    val canEditRecord: Boolean get() = isAdmin || canEdit
    val canDeleteRecord: Boolean get() = isAdmin || canDelete
}

sealed class LoginResult {
    data class Authenticated(val state: MobileAuthState) : LoginResult()
    data class OtpRequired(val otpToken: String, val channel: String, val message: String) : LoginResult()
    data class Error(val message: String) : LoginResult()
}

class MobileApiClient(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE)
    }

    fun getServerUrl(): String =
        (prefs.getString("server_url", BuildConfig.DEFAULT_SERVER_URL)
            ?: BuildConfig.DEFAULT_SERVER_URL).trim().trimEnd('/')

    fun saveServerUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            prefs.edit().putString("server_url", clean).apply()
        }
    }

    fun getToken(): String = prefs.getString("mobile_bearer_token", "") ?: ""
    fun getLastCatalogSync(): String = prefs.getString("last_catalog_sync_ts", "Never") ?: "Never"
    fun getLastQueueSync(): String = prefs.getString("last_queue_sync_ts", "Never") ?: "Never"

    fun markQueueSyncNow() {
        val ts = SimpleDateFormat("dd-MM-yyyy hh:mm:ss a", Locale.US).format(Date())
        prefs.edit().putString("last_queue_sync_ts", ts).apply()
    }

    fun isPinEnabled(): Boolean = prefs.getBoolean("native_pin_enabled", false)

    fun getIdleTimeoutMinutes(): Int = prefs.getInt("native_idle_timeout_min", 5)

    fun setIdleTimeoutMinutes(mins: Int) {
        val safe = mins.coerceIn(0, 60)
        prefs.edit().putInt("native_idle_timeout_min", safe).apply()
    }

    fun getVoiceLanguage(): String = prefs.getString("native_voice_lang", "english") ?: "english"

    fun setVoiceLanguage(lang: String) {
        val safe = when (lang.trim().lowercase(Locale.US)) {
            "tamil", "ta" -> "tamil"
            "both", "en+ta" -> "both"
            else -> "english"
        }
        prefs.edit().putString("native_voice_lang", safe).apply()
    }

    fun getShowKgsPref(fallback: Boolean): Boolean =
        if (prefs.contains("native_show_kgs")) prefs.getBoolean("native_show_kgs", fallback) else fallback

    fun setShowKgsPref(show: Boolean) {
        prefs.edit().putBoolean("native_show_kgs", show).apply()
    }

    fun getLeaveGuardHwWarn(): Boolean = prefs.getBoolean("native_lg_hw_warn", true)
    fun setLeaveGuardHwWarn(warn: Boolean) { prefs.edit().putBoolean("native_lg_hw_warn", warn).apply() }

    fun getAutoConnectHw(): Boolean = prefs.getBoolean("native_hw_autoconnect", false)
    fun setAutoConnectHw(enabled: Boolean) { prefs.edit().putBoolean("native_hw_autoconnect", enabled).apply() }

    fun getDefaultScaleTarget(): String = prefs.getString("default_scale_target", "") ?: ""
    fun setDefaultScaleTarget(target: String, label: String) {
        prefs.edit().putString("default_scale_target", target).putString("default_scale_label", label).apply()
    }
    fun getDefaultScaleLabel(): String = prefs.getString("default_scale_label", "") ?: ""

    fun getDefaultAnalyserTarget(): String = prefs.getString("default_analyser_target", "") ?: ""
    fun setDefaultAnalyserTarget(target: String, label: String) {
        prefs.edit().putString("default_analyser_target", target).putString("default_analyser_label", label).apply()
    }
    fun getDefaultAnalyserLabel(): String = prefs.getString("default_analyser_label", "") ?: "" 

    fun setPinCode(pin: String?) {
        if (pin.isNullOrBlank()) {
            prefs.edit().remove("native_pin_hash").putBoolean("native_pin_enabled", false).apply()
        } else {
            prefs.edit().putString("native_pin_hash", sha256(pin.trim())).putBoolean("native_pin_enabled", true).apply()
        }
    }

    fun verifyPin(pin: String): Boolean {
        val saved = prefs.getString("native_pin_hash", "") ?: ""
        return saved.isNotBlank() && saved == sha256(pin.trim())
    }

    private fun sha256(input: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun safeParseJson(code: Int, raw: String): Result<JSONObject> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalStateException("Empty server response (HTTP $code)"))
        }
        if (trimmed.startsWith("<")) {
            val hint = when (code) {
                404 -> "Endpoint not found on server (deploy latest ERP v2.2.8)"
                500 -> "Server error (HTTP 500 HTML page — check cPanel stderr.log)"
                502, 503 -> "Server busy / restarting (HTTP $code)"
                else -> "Server returned HTML instead of JSON (HTTP $code)"
            }
            return Result.failure(IllegalStateException(hint))
        }
        return try {
            Result.success(JSONObject(trimmed))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Invalid JSON (HTTP $code): ${e.message}"))
        }
    }

    fun loadSavedAuthState(): MobileAuthState {
        val modsRaw = prefs.getString("mobile_allowed_modules", "") ?: ""
        val modsSet = modsRaw.split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet()
        val hasExp = prefs.getBoolean("mobile_has_explicit_modules", false)
        return MobileAuthState(
            token = prefs.getString("mobile_bearer_token", "") ?: "",
            username = prefs.getString("mobile_username", "") ?: "",
            fullName = prefs.getString("mobile_full_name", "") ?: "",
            role = prefs.getString("mobile_role", "") ?: "",
            allowedModules = modsSet,
            hasExplicitModules = hasExp,
            canAdd = prefs.getBoolean("mobile_can_add", true),
            canEdit = prefs.getBoolean("mobile_can_edit", false),
            canDelete = prefs.getBoolean("mobile_can_delete", false),
            rateMode = prefs.getString("rate_mode", "matrix_table") ?: "matrix_table",
            tsFactor = prefs.getFloat("ts_factor", 3.40f).toDouble(),
            canCapacityLtr = prefs.getFloat("can_capacity_ltr", 40.0f).toDouble(),
            kgsFactor = prefs.getFloat("kgs_factor", 1.030f).toDouble(),
            tareCommand = prefs.getString("tare_command", "T") ?: "T",
            showKgsDefault = prefs.getBoolean("show_kgs_default", false),
            autoPrintDefault = prefs.getBoolean("auto_print_default", false),
            autoSmsDefault = prefs.getBoolean("auto_sms_default", false),
            printerWidth = prefs.getString("printer_width", "2inch") ?: "2inch",
            billLanguage = prefs.getString("bill_language", "english") ?: "english",
            societyName = prefs.getString("society_name", "VRPD-19 Koovadu MPCS") ?: "VRPD-19 Koovadu MPCS"
        )
    }

    private fun persistAuthJson(root: JSONObject): MobileAuthState {
        val tok = root.optString("token", getToken())
        val user = root.optJSONObject("user") ?: JSONObject()
        val cfg = root.optJSONObject("settings") ?: JSONObject()
        val modsArr = user.optJSONArray("allowed_modules")
        val hasExp = modsArr != null
        val modsSet = mutableSetOf<String>()
        if (modsArr != null) {
            for (i in 0 until modsArr.length()) {
                val m = modsArr.optString(i, "").trim().lowercase(Locale.US)
                if (m.isNotEmpty()) modsSet.add(m)
            }
        }
        val roleStr = user.optString("role", "")
        val isAdm = roleStr.equals("admin", ignoreCase = true)
        val cAdd = if (isAdm) true else user.optBoolean("can_add", true)
        val cEdit = if (isAdm) true else user.optBoolean("can_edit", false)
        val cDel = if (isAdm) true else user.optBoolean("can_delete", false)
        val st = MobileAuthState(
            token = tok,
            username = user.optString("username", ""),
            fullName = user.optString("full_name", ""),
            role = roleStr,
            allowedModules = modsSet,
            hasExplicitModules = hasExp,
            canAdd = cAdd,
            canEdit = cEdit,
            canDelete = cDel,
            rateMode = cfg.optString("rate_mode", prefs.getString("rate_mode", "matrix_table") ?: "matrix_table"),
            tsFactor = cfg.optDouble("default_ts_factor", prefs.getFloat("ts_factor", 3.40f).toDouble()),
            canCapacityLtr = cfg.optDouble("can_capacity_ltr", 40.0),
            kgsFactor = cfg.optDouble("kgs_factor", 1.030),
            tareCommand = cfg.optString("tare_command", "T"),
            showKgsDefault = cfg.optBoolean("show_kgs_default", prefs.getBoolean("show_kgs_default", false)),
            autoPrintDefault = cfg.optBoolean("auto_print_receipt", prefs.getBoolean("auto_print_default", false)),
            autoSmsDefault = cfg.optBoolean("auto_send_sms", prefs.getBoolean("auto_sms_default", false)),
            printerWidth = cfg.optString("printer_width", "2inch"),
            billLanguage = cfg.optString("bill_language", "english"),
            societyName = cfg.optString("society_name", "VRPD-19 Koovadu MPCS")
        )
        prefs.edit()
            .putString("mobile_bearer_token", st.token)
            .putString("mobile_username", st.username)
            .putString("mobile_full_name", st.fullName)
            .putString("mobile_role", st.role)
            .putString("mobile_allowed_modules", st.allowedModules.joinToString(","))
            .putBoolean("mobile_has_explicit_modules", st.hasExplicitModules)
            .putBoolean("mobile_can_add", st.canAdd)
            .putBoolean("mobile_can_edit", st.canEdit)
            .putBoolean("mobile_can_delete", st.canDelete)
            .putString("rate_mode", st.rateMode)
            .putFloat("ts_factor", st.tsFactor.toFloat())
            .putBoolean("show_kgs_default", st.showKgsDefault)
            .putBoolean("auto_print_default", st.autoPrintDefault)
            .putBoolean("auto_sms_default", st.autoSmsDefault)
            .putFloat("can_capacity_ltr", st.canCapacityLtr.toFloat())
            .putFloat("kgs_factor", st.kgsFactor.toFloat())
            .putString("tare_command", st.tareCommand)
            .putString("printer_width", st.printerWidth)
            .putString("bill_language", st.billLanguage)
            .putString("society_name", st.societyName)
            .apply()
        return st
    }

    /** Calls POST /api/mobile/token/refresh to pull live RBAC permissions & detect revocation. */
    suspend fun refreshAuthState(): Result<MobileAuthState> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("TOKEN_EXPIRED"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/token/refresh", "{}", tok)
            if (code == 401 || code == 403) {
                return@withContext Result.failure(IllegalStateException("REVOKED"))
            }
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Refresh HTTP $code")))
            }
            Result.success(persistAuthJson(j))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkHealth(): Result<Pair<JSONObject, Long>> = withContext(Dispatchers.IO) {
        try {
            val t0 = System.currentTimeMillis()
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/health", "")
            val dt = System.currentTimeMillis() - t0
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Unhealthy (HTTP $code)")))
            }
            Result.success(j to dt)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun login(username: String, password: String, otpChannel: String = ""): LoginResult =
        withContext(Dispatchers.IO) {
            try {
                val body = JSONObject().apply {
                    put("username", username.trim())
                    put("password", password)
                    if (otpChannel.isNotBlank()) put("otp_channel", otpChannel)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/login", body, null)
                val j = safeParseJson(code, resp).getOrElse { return@withContext LoginResult.Error(it.message ?: "Login error") }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext LoginResult.Error(j.optString("error", "Login failed (HTTP $code)"))
                }
                if (j.optBoolean("otp_required", false)) {
                    return@withContext LoginResult.OtpRequired(
                        otpToken = j.optString("otp_token", ""),
                        channel = j.optString("channel", "both"),
                        message = j.optString("message", "6-digit OTP sent.")
                    )
                }
                LoginResult.Authenticated(persistAuthJson(j))
            } catch (e: Exception) {
                LoginResult.Error(e.message ?: "Network error")
            }
        }

    suspend fun verifyOtp(otpToken: String, otpCode: String): LoginResult =
        withContext(Dispatchers.IO) {
            try {
                val body = JSONObject().apply {
                    put("otp_token", otpToken)
                    put("otp_code", otpCode.trim())
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/login/otp", body, null)
                val j = safeParseJson(code, resp).getOrElse { return@withContext LoginResult.Error(it.message ?: "OTP error") }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext LoginResult.Error(j.optString("error", "OTP verification failed"))
                }
                LoginResult.Authenticated(persistAuthJson(j))
            } catch (e: Exception) {
                LoginResult.Error(e.message ?: "Network error")
            }
        }

    suspend fun bootstrapAndCache(db: AmpsDatabase): Result<Int> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/bootstrap", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Bootstrap HTTP $code")))
            }

            val cfg = j.optJSONObject("settings") ?: JSONObject()
            val comp = j.optJSONObject("company") ?: JSONObject()
            val tsNow = SimpleDateFormat("dd-MM-yyyy hh:mm:ss a", Locale.US).format(Date())
            prefs.edit()
                .putString("rate_mode", cfg.optString("rate_mode", "matrix_table"))
                .putFloat("ts_factor", cfg.optDouble("default_ts_factor", 3.40).toFloat())
                .putFloat("can_capacity_ltr", cfg.optDouble("can_capacity_ltr", 40.0).toFloat())
                .putFloat("kgs_factor", cfg.optDouble("kgs_factor", 1.030).toFloat())
                .putBoolean("show_kgs_default", cfg.optBoolean("show_kgs_default", false))
                .putBoolean("auto_print_default", cfg.optBoolean("auto_print_receipt", false))
                .putBoolean("auto_send_sms", cfg.optBoolean("auto_send_sms", false))
                .putBoolean("auto_sms_default", cfg.optBoolean("auto_send_sms", false))
                .putString("printer_width", cfg.optString("printer_width", "2inch"))
                .putString("bill_language", cfg.optString("bill_language", "english"))
                .putString("society_name", comp.optString("society_name", "VRPD-19 Koovadu MPCS"))
                .putString("last_catalog_sync_ts", tsNow)
                .apply()
            if (cfg.has("auto_logout_minutes")) {
                val alMin = cfg.optInt("auto_logout_minutes", getIdleTimeoutMinutes())
                val alEn = cfg.optBoolean("auto_logout_enabled", true)
                setIdleTimeoutMinutes(if (alEn) alMin else 0)
            }

            val mArr = j.optJSONArray("members") ?: JSONArray()
            val members = ArrayList<CachedMemberEntity>(mArr.length())
            for (i in 0 until mArr.length()) {
                val o = mArr.getJSONObject(i)
                members.add(
                    CachedMemberEntity(
                        id = o.optInt("id", i + 1),
                        memCode = o.optString("mem_code", ""),
                        rfidTag = o.optString("rfid_tag", ""),
                        regDate = o.optString("reg_date", ""),
                        name = o.optString("name", ""),
                        fatherName = o.optString("father_name", ""),
                        gender = o.optString("gender", "Male"),
                        address = o.optString("address", ""),
                        mobileNo = o.optString("mobile_91", o.optString("mobile_no", "")),
                        photo = o.optString("photo", ""),
                        aadharNo = o.optString("aadhar_no", ""),
                        panCardNo = o.optString("pan_card_no", ""),
                        rationCardNo = o.optString("ration_card_no", ""),
                        bankName = o.optString("bank_name", ""),
                        branchName = o.optString("branch_name", ""),
                        accNo = o.optString("acc_no", ""),
                        ifsc = o.optString("ifsc", ""),
                        animalType = o.optString("animal_type", "Cow"),
                        incentivePerLtr = o.optDouble("incentive_per_ltr", 0.0),
                        wantBill = o.optInt("want_bill", 1),
                        billMode = o.optString("bill_mode", "BILL & SMS"),
                        creditLimit = o.optDouble("credit_limit", 0.0),
                        shareCapital = o.optDouble("share_capital", 0.0),
                        openingBalance = o.optDouble("opening_balance", 0.0),
                        status = o.optString("status", "Active")
                    )
                )
            }

            val rArr = j.optJSONArray("rate_matrix") ?: JSONArray()
            val rates = ArrayList<CachedRateMatrixEntity>(rArr.length())
            for (i in 0 until rArr.length()) {
                val o = rArr.getJSONObject(i)
                rates.add(
                    CachedRateMatrixEntity(
                        animalType = o.optString("animal_type", "Cow"),
                        fat = o.optDouble("fat", 0.0),
                        snf = o.optDouble("snf", 0.0),
                        ratePerLtr = o.optDouble("rate_per_ltr", 0.0),
                        tsFactor = if (o.isNull("ts_factor")) null else o.optDouble("ts_factor")
                    )
                )
            }

            val sArr = j.optJSONArray("ts_slabs") ?: JSONArray()
            val slabs = ArrayList<CachedTsSlabEntity>(sArr.length())
            for (i in 0 until sArr.length()) {
                val o = sArr.getJSONObject(i)
                slabs.add(
                    CachedTsSlabEntity(
                        animalType = o.optString("animal_type", "Cow"),
                        fromTs = o.optDouble("from_ts", 0.0),
                        toTs = o.optDouble("to_ts", 0.0),
                        tsRate = o.optDouble("ts_rate", 0.0)
                    )
                )
            }

            val dao = db.dao()
            dao.clearMembers()
            if (members.isNotEmpty()) dao.upsertMembers(members)
            if (rates.isNotEmpty()) { dao.clearRateMatrix(); dao.upsertRateMatrix(rates) }
            if (slabs.isNotEmpty()) { dao.clearTsSlabs(); dao.upsertTsSlabs(slabs) }
            Result.success(members.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncBatch(items: List<ProcurementQueueEntity>): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (items.isEmpty()) return@withContext Result.success(JSONObject().put("ok", true).put("synced", 0))
        try {
            val arr = JSONArray()
            for (it in items) {
                arr.put(JSONObject().apply {
                    put("client_uuid", it.clientUuid)
                    put("proc_date", it.procDate)
                    put("proc_time", it.procTime)
                    put("shift", it.shift)
                    put("can_no", it.canNo)
                    put("mem_code", it.memCode)
                    put("qty_ltr", it.qtyLtr)
                    put("fat", it.fat)
                    put("snf", it.snf)
                    put("lr_val", it.lrVal)
                    put("water_pct", it.waterPct)
                    put("w_status", it.wStatus)
                    put("a_status", it.aStatus)
                    put("scale_raw", it.scaleRaw)
                    put("analyser_raw", it.analyserRaw)
                    put("send_sms", it.sendSms.toString())
                    put("allow_duplicate", it.allowDuplicate.toString())
                })
            }
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/procurement/sync", JSONObject().put("items", arr).toString(), tok)
            if (code == 401) return@withContext Result.failure(IllegalStateException("TOKEN_EXPIRED"))
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299) return@withContext Result.failure(IllegalStateException(j.optString("error", "Sync HTTP $code")))
            markQueueSyncNow()
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchProcurementList(date: String, shift: String, search: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?date=${enc(date)}&shift=${enc(shift)}&search=${enc(search.trim())}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/procurement/list$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun updateProcurement(
        id: Long, shift: String, canNo: String, qtyLtr: Double, fat: Double, snf: Double,
        lrVal: Double, waterPct: Double, sendSms: Boolean
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val body = JSONObject().apply {
                put("id", id); put("shift", shift); put("can_no", canNo); put("qty_ltr", qtyLtr)
                put("fat", fat); put("snf", snf); put("lr_val", lrVal); put("water_pct", waterPct)
                put("send_sms", if (sendSms) "1" else "0")
            }.toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/procurement/update", body, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun deleteProcurement(id: Long): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/procurement/delete", JSONObject().put("id", id).toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun sendProcurementSms(id: Long): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/procurement/sms", JSONObject().put("id", id).toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun fetchDashboardSummary(): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/dashboard/summary", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun fetchAdvances(memCode: String = "", txnType: String = "", dateFrom: String = "", dateTo: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?limit=150&mem_code=${enc(memCode.trim())}&txn_type=${enc(txnType)}&date_from=${enc(dateFrom)}&date_to=${enc(dateTo)}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/advances$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun postAdvanceWithSms(memCode: String, txnType: String, amount: Double, remarks: String, sendSms: Boolean): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("mem_code", memCode.trim()); put("txn_type", txnType)
                    put("amount", amount); put("remarks", remarks.trim())
                    put("send_sms", if (sendSms) "1" else "0")
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/advances", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun advanceAction(action: String, id: Long, txnType: String = "advance", amount: Double = 0.0, remarks: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("action", action); put("id", id); put("txn_type", txnType); put("amount", amount); put("remarks", remarks)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/advances", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchCattleFeed(memCode: String = "", scope: String = "all", dateFrom: String = "", dateTo: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?limit=150&mem_code=${enc(memCode.trim())}&scope=${enc(scope)}&date_from=${enc(dateFrom)}&date_to=${enc(dateTo)}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/cattle-feed$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun postCattleFeedWithSms(
        memCode: String, txnType: String, feedName: String, bags: Double,
        ratePerBag: Double, amount: Double, isFree: Boolean, remarks: String, sendSms: Boolean
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val body = JSONObject().apply {
                put("mem_code", memCode.trim()); put("txn_type", txnType); put("feed_name", feedName.trim())
                put("bags", bags); put("rate_per_bag", ratePerBag); put("amount", amount)
                put("is_free", if (isFree) "1" else "0"); put("remarks", remarks.trim())
                put("send_sms", if (sendSms) "1" else "0")
            }.toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/cattle-feed", body, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun cattleFeedAction(action: String, id: Long, bags: Double = 1.0, ratePerBag: Double = 0.0, isFree: Boolean = false, remarks: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("action", action); put("id", id); put("bags", bags)
                    put("rate_per_bag", ratePerBag); put("is_free", if (isFree) "1" else "0"); put("remarks", remarks)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/cattle-feed", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchMembers(search: String = ""): Result<List<JSONObject>> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val q = if (search.isNotBlank()) "?search=${URLEncoder.encode(search.trim(), "UTF-8")}" else ""
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/members$q", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            val arr = j.optJSONArray("members") ?: JSONArray()
            Result.success(List(arr.length()) { arr.getJSONObject(it) })
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun saveMemberJson(payload: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/members", payload.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun deleteMember(id: Int): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val body = JSONObject().apply { put("action", "delete"); put("id", id) }.toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/members", body, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun demoRegister(
        fullName: String,
        societyName: String,
        whatsappMobile: String,
        email: String,
        address: String
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("full_name", fullName.trim())
                put("society_name", societyName.trim())
                put("whatsapp_mobile", whatsappMobile.trim())
                put("email", email.trim())
                put("address", address.trim())
            }.toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/demo-register", body, null)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Demo registration failed (HTTP $code)")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun demoStatus(demoRegToken: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(demoRegToken, "UTF-8")
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/demo-status?token=$q", "")
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Status HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun demoVerifyOtp(demoRegToken: String, otp: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("demo_reg_token", demoRegToken)
                put("otp", otp.trim())
            }.toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/demo-verify-otp", body, null)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "OTP verify failed (HTTP $code)")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun demoResendOtp(demoRegToken: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("demo_reg_token", demoRegToken).toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/demo-resend-otp", body, null)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Resend failed (HTTP $code)")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun demoResendEmail(demoRegToken: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("demo_reg_token", demoRegToken).toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/demo-resend-email", body, null)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Resend failed (HTTP $code)")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAdvanceHistory(memCode: String, year: String = "all"): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/advances/history/${enc(memCode.trim())}?year=${enc(year)}", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchRateChart(animal: String = "all", fat: String = "", snf: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?animal=${enc(animal)}&fat=${enc(fat)}&snf=${enc(snf)}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/rate-chart$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun postRateChartAction(bodyObj: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/rate-chart", bodyObj.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            Result.success(j)
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun fetchSmsLogs(status: String = "all", search: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?status=${enc(status)}&search=${enc(search.trim())}&limit=120"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/sms-logs$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun resendSmsLog(id: Long, provider: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("id", id)
                    if (provider.isNotBlank()) put("provider", provider)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/sms-logs/resend", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("message", j.optString("error", "HTTP $code"))))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun resendFailedSmsLogs(provider: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    if (provider.isNotBlank()) put("provider", provider)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/sms-logs/resend-failed", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchShiftSummaryReport(date: String, shift: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/reports/shift-summary?date=${enc(date)}&shift=${enc(shift)}", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchProducerMonthlyReport(memCode: String, dateFrom: String, dateTo: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?mem_code=${enc(memCode.trim())}&date_from=${enc(dateFrom)}&date_to=${enc(dateTo)}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/reports/producer-monthly$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchOverallReport(dateFrom: String, dateTo: String, shift: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?date_from=${enc(dateFrom)}&date_to=${enc(dateTo)}&shift=${enc(shift)}"
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/reports/overall$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                Result.success(j)
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun fetchPrintHtml(kind: String, params: Map<String, String>): Result<String> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val qs = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
                val urlStr = "${getServerUrl()}/api/mobile/print-html/${enc(kind)}" + if (qs.isNotEmpty()) "?$qs" else ""
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 20000
                    setRequestProperty("Authorization", "Bearer $tok")
                    setRequestProperty("Accept", "text/html,application/json")
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val txt = stream?.bufferedReader()?.use { it.readText() } ?: ""
                conn.disconnect()
                if (code !in 200..299 || txt.isBlank()) {
                    val err = try { JSONObject(txt).optString("error", "HTTP $code") } catch (_: Exception) { "HTTP $code" }
                    return@withContext Result.failure(IllegalStateException(err))
                }
                Result.success(txt)
            } catch (e: Exception) { Result.failure(e) }
        }

    private fun getJson(urlStr: String, token: String): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val txt = stream?.bufferedReader()?.use { it.readText() } ?: ""
            code to txt
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(urlStr: String, jsonBody: String, token: String?): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10000
            readTimeout = 25000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val txt = stream?.bufferedReader()?.use { it.readText() } ?: ""
            code to txt
        } finally {
            conn.disconnect()
        }
    }
}
