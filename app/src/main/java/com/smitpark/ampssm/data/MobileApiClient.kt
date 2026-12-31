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
import android.util.Base64
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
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
    val societyName: String = "Dairy Society",
    val isDemo: Boolean = false,
    val demoExpiresAt: String = "",
    val demoSocietyName: String = "",
    val isMemberPortal: Boolean = false,
    val memberRole: String = "",
    val mustChangePassword: Boolean = false,
    val societyCode: String = "",
    val planName: String = "",
    val planStatus: String = "active",
    val planExpiresAt: String = "",
    val planReadOnly: Boolean = false,
    val planFeatures: Set<String> = emptySet(),
    val hasPlanFeatures: Boolean = false
) {
    val isAdmin: Boolean
        get() = role.equals("admin", ignoreCase = true) || role.equals("superadmin", ignoreCase = true)

    fun hasPlanFeature(featureKey: String): Boolean {
        if (isDemo || !hasPlanFeatures) return true
        return planFeatures.contains(featureKey.trim().lowercase(Locale.US))
    }

    fun canAccessModule(moduleKey: String): Boolean {
        val mk = moduleKey.trim().lowercase(Locale.US)
        if (mk == "cattle_feed" && !hasPlanFeature("cattle_feed")) return false
        if (isAdmin) return true
        if (!hasExplicitModules) return true // legacy pre-v3.3.1 session until token/refresh runs
        return allowedModules.contains(mk)
    }

    fun canAccessAny(vararg moduleKeys: String): Boolean {
        if (isAdmin || !hasExplicitModules) return true
        return moduleKeys.any { allowedModules.contains(it.trim().lowercase(Locale.US)) }
    }

    val canAddRecord: Boolean get() = !planReadOnly && (isAdmin || canAdd)
    val canEditRecord: Boolean get() = !planReadOnly && (isAdmin || canEdit)
    val canDeleteRecord: Boolean get() = !planReadOnly && (isAdmin || canDelete)
}

sealed class LoginResult {
    data class Authenticated(val state: MobileAuthState) : LoginResult()
    data class OtpRequired(val otpToken: String, val channel: String, val message: String) : LoginResult()
    data class Error(val message: String) : LoginResult()
}

sealed class PinVerifyResult {
    object Success : PinVerifyResult()
    data class Wrong(val attemptsLeft: Int) : PinVerifyResult()
    data class LockedOut(val remainingSec: Int) : PinVerifyResult()
    object NotSet : PinVerifyResult()
}

class MobileApiClient(private val context: Context) {

    companion object {
        private const val SECURE_TOKEN_KEY = "mobile_bearer_token_enc"
        private const val SECURE_PIN_KEY = "native_pin_pbkdf2_enc"
        private const val PBKDF2_ITERS = 120_000
        private const val MAX_PIN_ATTEMPTS = 5
        private const val PIN_LOCKOUT_MS = 30_000L
        private const val MAX_DIAG_LOGS = 25

        private val apiDiagLock = Any()
        private val apiDiagLogs = ArrayDeque<String>()

        private fun recordApiDiag(entry: String) {
            synchronized(apiDiagLock) {
                apiDiagLogs.addFirst(entry)
                while (apiDiagLogs.size > MAX_DIAG_LOGS) apiDiagLogs.removeLast()
            }
        }

        fun getApiDiagnostics(): List<String> = synchronized(apiDiagLock) { apiDiagLogs.toList() }
        fun clearApiDiagnostics() { synchronized(apiDiagLock) { apiDiagLogs.clear() } }
    }

    private val prefs by lazy {
        context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE)
    }

    fun getServerUrl(): String {
        val raw = prefs.getString("server_url", BuildConfig.DEFAULT_SERVER_URL)
            ?: BuildConfig.DEFAULT_SERVER_URL
        return UrlPolicy.validateServerUrl(raw).getOrElse { BuildConfig.DEFAULT_SERVER_URL }
    }

    fun saveServerUrl(url: String): Result<String> {
        val checked = UrlPolicy.validateServerUrl(url)
        checked.onSuccess { clean -> prefs.edit().putString("server_url", clean).apply() }
        return checked
    }

    fun getSocietyCode(): String = (prefs.getString("society_code", "") ?: "").trim().uppercase(Locale.US)

    fun saveSocietyCode(code: String) {
        val clean = code.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "").take(36)
        prefs.edit().putString("society_code", clean).apply()
    }

    fun getLoginMode(): String = (prefs.getString("mobile_login_mode", "staff") ?: "staff").trim().lowercase(Locale.US)

    fun saveLoginMode(mode: String) {
        val clean = if (mode.trim().equals("member", ignoreCase = true) || mode.trim().equals("producer", ignoreCase = true)) "member" else "staff"
        prefs.edit().putString("mobile_login_mode", clean).apply()
    }

    fun getReadTimeoutMs(): Int = prefs.getInt("native_http_timeout_ms", 25_000).coerceIn(10_000, 60_000)

    fun setReadTimeoutMs(ms: Int) {
        prefs.edit().putInt("native_http_timeout_ms", ms.coerceIn(10_000, 60_000)).apply()
    }

    fun getLastSyncDiagnostic(): String = prefs.getString("last_sync_diag", "No sync issues recorded") ?: "No sync issues recorded"

    fun setLastSyncDiagnostic(text: String) {
        val ts = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())
        prefs.edit().putString("last_sync_diag", "[$ts] $text").apply()
    }

    fun getToken(): String {
        val enc = SecureStore.getString(context, SECURE_TOKEN_KEY)
        if (enc.isNotBlank()) return enc
        // One-time migration from legacy plaintext SharedPreferences -> Keystore AES-GCM
        val legacy = prefs.getString("mobile_bearer_token", "") ?: ""
        if (legacy.isNotBlank()) {
            if (SecureStore.putString(context, SECURE_TOKEN_KEY, legacy)) {
                prefs.edit().remove("mobile_bearer_token").apply()
            }
            return legacy
        }
        return ""
    }

    fun getLastSessionKey(): String = prefs.getString("last_session_mode_key", "") ?: ""
    fun setLastSessionKey(key: String) { prefs.edit().putString("last_session_mode_key", key).apply() }
    fun clearDemoFlags() {
        prefs.edit().putBoolean("mobile_is_demo", false).remove("mobile_demo_expires_at").remove("mobile_demo_society_name").apply()
    }

    fun saveTokenSecure(token: String) {
        if (token.isBlank()) {
            SecureStore.remove(context, SECURE_TOKEN_KEY)
            prefs.edit().remove("mobile_bearer_token").apply()
        } else {
            val ok = SecureStore.putString(context, SECURE_TOKEN_KEY, token)
            if (ok) prefs.edit().remove("mobile_bearer_token").apply()
        }
    }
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

    fun getShiftCutoffHour(): Int = prefs.getInt("native_shift_cutoff_hr", 12).coerceIn(10, 16)

    fun setShiftCutoffHour(hour: Int) {
        prefs.edit().putInt("native_shift_cutoff_hr", hour.coerceIn(10, 16)).apply()
    }

    fun getVoiceLanguage(): String = prefs.getString("native_voice_lang", "both") ?: "both"

    fun setVoiceLanguage(lang: String) {
        val safe = when (lang.trim().lowercase(Locale.US)) {
            "tamil", "ta" -> "tamil"
            "hindi", "hi" -> "hindi"
            "both", "en+ta" -> "both"
            "en_hi", "en+hi" -> "en_hi"
            else -> "english"
        }
        prefs.edit().putString("native_voice_lang", safe).apply()
    }

    fun getAnalyzerConnMode(): String = prefs.getString("hw_analyzer_conn_mode", "bt_spp") ?: "bt_spp"
    fun setAnalyzerConnMode(mode: String) { prefs.edit().putString("hw_analyzer_conn_mode", mode).apply() }

    fun getAnalyzerBaudPref(): Int = prefs.getInt("hw_analyzer_baud_pref", 0)
    fun setAnalyzerBaudPref(baud: Int) { prefs.edit().putInt("hw_analyzer_baud_pref", baud).apply() }

    fun getScaleConnMode(): String = prefs.getString("hw_scale_conn_mode", "manual") ?: "manual"
    fun setScaleConnMode(mode: String) { prefs.edit().putString("hw_scale_conn_mode", mode).apply() }

    fun getScaleBaudPref(): Int = prefs.getInt("hw_scale_baud_pref", 9600)
    fun setScaleBaudPref(baud: Int) { prefs.edit().putInt("hw_scale_baud_pref", baud).apply() }

    fun getScaleDataType(): String = prefs.getString("hw_scale_data_type", "auto") ?: "auto"
    fun setScaleDataType(dtype: String) { prefs.edit().putString("hw_scale_data_type", dtype).apply() }

    fun getAnalyzerDataType(): String = prefs.getString("hw_analyzer_data_type", "auto") ?: "auto"
    fun setAnalyzerDataType(dtype: String) { prefs.edit().putString("hw_analyzer_data_type", dtype).apply() }

    fun hasCompletedQuickAuthPrompt(): Boolean = prefs.getBoolean("quick_auth_prompt_done", false)
    fun setCompletedQuickAuthPrompt(done: Boolean) { prefs.edit().putBoolean("quick_auth_prompt_done", done).apply() }

    fun isBiometricEnabled(): Boolean = prefs.getBoolean("biometric_quick_enabled", false)
    fun setBiometricEnabled(enabled: Boolean) { prefs.edit().putBoolean("biometric_quick_enabled", enabled).apply() }

    fun getAnalyserPreset(): String = prefs.getString("analyser_preset", "eko_continuous") ?: "eko_continuous"
    fun getAnalyserProtocol(): String = prefs.getString("analyser_protocol", "ascii_cont") ?: "ascii_cont"
    fun getAnalyserBaud(): Int = prefs.getInt("analyser_baud", 2400)
    fun getScaleTerminator(): String = prefs.getString("scale_terminator", "\n") ?: "\n"

    fun setAnalyserPreset(key: String, baud: Int, protocol: String) {
        prefs.edit()
            .putString("analyser_preset", key)
            .putInt("analyser_baud", baud)
            .putString("analyser_protocol", protocol)
            .apply()
    }

    fun setScaleTerminator(term: String) {
        prefs.edit().putString("scale_terminator", term).apply()
    }

    fun getAutoTareAfterSave(): Boolean = prefs.getBoolean("hw_auto_tare_after_save", true)
    fun setAutoTareAfterSave(enabled: Boolean) { prefs.edit().putBoolean("hw_auto_tare_after_save", enabled).apply() }

    fun getScaleLiveAutoFill(): Boolean = prefs.getBoolean("hw_scale_live_autofill", true)
    fun getThermalModelPref(): Int = prefs.getInt("rep_thermal_model", 1).let { if (it == 2) 2 else 1 }
    fun setThermalModelPref(model: Int) { prefs.edit().putInt("rep_thermal_model", if (model == 2) 2 else 1).apply() }
    fun setScaleLiveAutoFill(enabled: Boolean) { prefs.edit().putBoolean("hw_scale_live_autofill", enabled).apply() }
    fun hasSeenOnboardingGuide(): Boolean = prefs.getBoolean("seen_onboarding_guide_v375", false)
    fun setOnboardingGuideSeen(seen: Boolean = true) { prefs.edit().putBoolean("seen_onboarding_guide_v375", seen).apply() }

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

    private fun pbkdf2Hash(pin: String, salt: ByteArray, iters: Int = PBKDF2_ITERS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iters, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encodePbkdf2Record(pin: String): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val derived = pbkdf2Hash(pin, salt, PBKDF2_ITERS)
        val sB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hB64 = Base64.encodeToString(derived, Base64.NO_WRAP)
        return listOf("pbkdf2", PBKDF2_ITERS.toString(), sB64, hB64).joinToString("$")
    }

    fun setPinCode(pin: String?) {
        if (pin.isNullOrBlank()) {
            SecureStore.remove(context, SECURE_PIN_KEY)
            prefs.edit()
                .remove("native_pin_hash")
                .remove("native_pin_fail_count")
                .remove("native_pin_lock_until")
                .putBoolean("native_pin_enabled", false)
                .apply()
        } else {
            val encoded = encodePbkdf2Record(pin.trim())
            val stored = SecureStore.putString(context, SECURE_PIN_KEY, encoded)
            prefs.edit()
                .remove("native_pin_hash")
                .remove("native_pin_fail_count")
                .remove("native_pin_lock_until")
                .putBoolean("native_pin_enabled", stored)
                .apply()
        }
    }

    fun verifyPinResult(pin: String): PinVerifyResult {
        if (!isPinEnabled()) return PinVerifyResult.NotSet
        val now = System.currentTimeMillis()
        val lockUntil = prefs.getLong("native_pin_lock_until", 0L)
        if (now < lockUntil) {
            return PinVerifyResult.LockedOut((((lockUntil - now) + 999L) / 1000L).toInt().coerceAtLeast(1))
        }
        val clean = pin.trim()
        val encRecord = SecureStore.getString(context, SECURE_PIN_KEY)
        var matched = false
        if (encRecord.startsWith("pbkdf2$")) {
            val parts = encRecord.split("$")
            if (parts.size == 4) {
                val iters = parts[1].toIntOrNull() ?: PBKDF2_ITERS
                val salt = try { Base64.decode(parts[2], Base64.NO_WRAP) } catch (_: Exception) { ByteArray(0) }
                val expected = try { Base64.decode(parts[3], Base64.NO_WRAP) } catch (_: Exception) { ByteArray(0) }
                if (salt.isNotEmpty() && expected.isNotEmpty()) {
                    val actual = pbkdf2Hash(clean, salt, iters)
                    matched = MessageDigest.isEqual(actual, expected)
                }
            }
        } else {
            // One-time migration from legacy unsalted SHA-256 hash
            val legacyHex = prefs.getString("native_pin_hash", "") ?: ""
            if (legacyHex.isNotBlank()) {
                val curHex = legacySha256Hex(clean)
                if (MessageDigest.isEqual(curHex.toByteArray(Charsets.UTF_8), legacyHex.toByteArray(Charsets.UTF_8))) {
                    matched = true
                    setPinCode(clean) // upgrade immediately to salted PBKDF2 in SecureStore
                }
            }
        }
        if (matched) {
            prefs.edit().remove("native_pin_fail_count").remove("native_pin_lock_until").apply()
            return PinVerifyResult.Success
        }
        val fails = prefs.getInt("native_pin_fail_count", 0) + 1
        return if (fails >= MAX_PIN_ATTEMPTS) {
            prefs.edit()
                .putInt("native_pin_fail_count", 0)
                .putLong("native_pin_lock_until", now + PIN_LOCKOUT_MS)
                .apply()
            PinVerifyResult.LockedOut((PIN_LOCKOUT_MS / 1000L).toInt())
        } else {
            prefs.edit().putInt("native_pin_fail_count", fails).apply()
            PinVerifyResult.Wrong(MAX_PIN_ATTEMPTS - fails)
        }
    }

    fun verifyPin(pin: String): Boolean = verifyPinResult(pin) is PinVerifyResult.Success

    private fun legacySha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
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
                else -> "Captive portal / proxy HTML returned instead of JSON (HTTP $code)"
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
            token = getToken(),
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
            societyName = prefs.getString("society_name", "VRPD-19 Koovadu MPCS") ?: "VRPD-19 Koovadu MPCS",
            isDemo = prefs.getBoolean("mobile_is_demo", false),
            demoExpiresAt = prefs.getString("mobile_demo_expires_at", "") ?: "",
            demoSocietyName = prefs.getString("mobile_demo_society_name", "") ?: "",
            isMemberPortal = prefs.getBoolean("mobile_is_member_portal", false),
            memberRole = prefs.getString("mobile_member_role", "") ?: "",
            mustChangePassword = prefs.getBoolean("mobile_must_change_pwd", false),
            societyCode = prefs.getString("society_code", "") ?: "",
            planName = prefs.getString("mobile_plan_name", "") ?: "",
            planStatus = prefs.getString("mobile_plan_status", "active") ?: "active",
            planExpiresAt = prefs.getString("mobile_plan_expires_at", "") ?: "",
            planReadOnly = prefs.getBoolean("mobile_plan_read_only", false),
            planFeatures = (prefs.getString("mobile_plan_features", "") ?: "")
                .split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet(),
            hasPlanFeatures = prefs.getBoolean("mobile_has_plan_features", false)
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
        val isAdm = roleStr.equals("admin", ignoreCase = true) || roleStr.equals("superadmin", ignoreCase = true)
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
            societyName = cfg.optString("society_name", "Dairy Society"),
            isDemo = root.optBoolean("is_demo", user.optBoolean("is_demo", false)),
            demoExpiresAt = root.optString("demo_expires_at", user.optString("demo_expires_at", "")),
            demoSocietyName = root.optString("demo_society_name", user.optString("demo_society_name", "")),
            isMemberPortal = user.optBoolean("is_member_portal", false),
            memberRole = user.optString("member_role", ""),
            mustChangePassword = user.optBoolean("must_change_password", false),
            societyCode = root.optString("society_code", getSocietyCode()),
            planName = root.optJSONObject("plan")?.optString("plan_name", "") ?: "",
            planStatus = root.optJSONObject("plan")?.optString("status", "active") ?: "active",
            planExpiresAt = root.optJSONObject("plan")?.optString("expires_at", "") ?: "",
            planReadOnly = root.optJSONObject("plan")?.optBoolean("read_only", false) ?: false,
            planFeatures = run {
                val pObj = root.optJSONObject("plan")
                val fObj = pObj?.optJSONObject("features")
                val out = mutableSetOf<String>()
                if (fObj != null) {
                    val keys = fObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (fObj.optBoolean(k, false)) out.add(k.trim().lowercase(Locale.US))
                    }
                }
                out
            },
            hasPlanFeatures = (root.optJSONObject("plan")?.optBoolean("is_tenant", false) == true && root.optJSONObject("plan")?.optJSONObject("features") != null)
        )
        saveTokenSecure(st.token)
        prefs.edit()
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
            .putBoolean("mobile_is_demo", st.isDemo)
            .putBoolean("mobile_is_member_portal", st.isMemberPortal)
            .putString("mobile_member_role", st.memberRole)
            .putBoolean("mobile_must_change_pwd", st.mustChangePassword)
            .putString("mobile_plan_name", st.planName)
            .putString("mobile_plan_status", st.planStatus)
            .putString("mobile_plan_expires_at", st.planExpiresAt)
            .putBoolean("mobile_plan_read_only", st.planReadOnly)
            .putString("mobile_plan_features", st.planFeatures.joinToString(","))
            .putBoolean("mobile_has_plan_features", st.hasPlanFeatures)
            .putString("mobile_demo_expires_at", st.demoExpiresAt)
            .putString("mobile_demo_society_name", st.demoSocietyName)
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
                    val lm = getLoginMode()
                    put("login_mode", lm)
                    val sc = getSocietyCode()
                    if (lm != "member" && sc.isNotBlank()) put("society_code", sc)
                    GeoTelemetryHelper.attachToJson(context, this, "login")
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/login", body, null)
                val j = safeParseJson(code, resp).getOrElse { return@withContext LoginResult.Error(it.message ?: "Login error") }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext LoginResult.Error(j.optString("error", "Login failed (HTTP $code)"))
                }
                if (j.optBoolean("otp_required", false)) {
                    return@withContext LoginResult.OtpRequired(
                        otpToken = j.optString("otp_token", "").ifBlank { j.optString("challenge_id", "") },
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
                        status = o.optString("status", "Active"),
                        religion = o.optString("religion", ""),
                        religionOther = o.optString("religion_other", ""),
                        community = o.optString("community", ""),
                        communityOther = o.optString("community_other", ""),
                        caste = o.optString("caste", ""),
                        customFieldsJson = o.optString("custom_fields_json", "{}"),
                        partyType = o.optString("party_type", "Producer").ifBlank { "Producer" }
                    )
                )
            }

            j.optJSONArray("member_custom_fields")?.let { saveMemberCustomFieldDefs(it.toString()) }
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

    suspend fun postAdvanceWithSms(memCode: String, txnType: String, amount: Double, remarks: String, sendSms: Boolean, txnDate: String = ""): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("mem_code", memCode.trim()); put("txn_type", txnType)
                    put("amount", amount); put("remarks", remarks.trim())
                    if (txnDate.isNotBlank()) put("txn_date", txnDate.trim())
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
        ratePerBag: Double, amount: Double, isFree: Boolean, remarks: String, sendSms: Boolean,
        txnDate: String = ""
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val body = JSONObject().apply {
                put("mem_code", memCode.trim()); put("txn_type", txnType); put("feed_name", feedName.trim())
                put("bags", bags); put("rate_per_bag", ratePerBag); put("amount", amount)
                put("is_free", if (isFree) "1" else "0"); put("remarks", remarks.trim())
                if (txnDate.isNotBlank()) put("txn_date", txnDate.trim())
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
            j.optJSONArray("custom_field_defs")?.let { saveMemberCustomFieldDefs(it.toString()) }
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
                GeoTelemetryHelper.attachToJson(context, this, "demo_register")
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

    suspend fun fetchReportQuery(
        type: String,
        dateFrom: String,
        dateTo: String,
        shift: String = "BOTH",
        month: String = "",
        memCode: String = "",
        detail: Boolean = false,
        feedMode: String = "all"
    ): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = buildString {
                    append("?type=").append(enc(type))
                    append("&date_from=").append(enc(dateFrom))
                    append("&date_to=").append(enc(dateTo))
                    append("&shift=").append(enc(shift))
                    if (month.isNotBlank()) append("&month=").append(enc(month))
                    if (memCode.isNotBlank()) append("&mem_code=").append(enc(memCode.trim()))
                    if (detail) append("&detail=1")
                    if (feedMode.isNotBlank()) append("&feed_mode=").append(enc(feedMode))
                }
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/reports/query$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                }
                Result.success(j)
            } catch (e: Exception) {
                Result.failure(friendlyNetworkException(e))
            }
        }

    suspend fun fetchAnalyticsCompare(
        cmpMode: String = "month",
        preset: String = "",
        monthA: String = "",
        monthB: String = "",
        aFrom: String = "",
        aTo: String = "",
        bFrom: String = "",
        bTo: String = ""
    ): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = buildString {
                    append("?cmp_mode=").append(enc(cmpMode))
                    if (preset.isNotBlank()) append("&preset=").append(enc(preset))
                    if (monthA.isNotBlank()) append("&month_a=").append(enc(monthA))
                    if (monthB.isNotBlank()) append("&month_b=").append(enc(monthB))
                    if (aFrom.isNotBlank()) append("&a_from=").append(enc(aFrom))
                    if (aTo.isNotBlank()) append("&a_to=").append(enc(aTo))
                    if (bFrom.isNotBlank()) append("&b_from=").append(enc(bFrom))
                    if (bTo.isNotBlank()) append("&b_to=").append(enc(bTo))
                }
                val (code, resp) = getJson("${getServerUrl()}/api/mobile/analytics/compare$q", tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
                }
                Result.success(j)
            } catch (e: Exception) {
                Result.failure(friendlyNetworkException(e))
            }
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

    suspend fun resetDemoSandbox(): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/demo-reset", "{}", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "Reset failed (HTTP $code)")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class OtpChallengeInfo(
        val otpRequired: Boolean,
        val challengeId: String,
        val channels: List<String>,
        val message: String
    )

    fun parseOtpChallenge(json: JSONObject): OtpChallengeInfo {
        val req = json.optBoolean("otp_required", false)
        val cid = json.optString("challenge_id", "").trim()
        val arr = json.optJSONArray("available_channels")
        val chans = mutableListOf<String>()
        if (arr != null) {
            for (i in 0 until arr.length()) chans.add(arr.optString(i))
        }
        return OtpChallengeInfo(
            otpRequired = req && cid.isNotEmpty(),
            challengeId = cid,
            channels = chans,
            message = json.optString("message", "OTP verification required")
        )
    }

    fun saveMemberCustomFieldDefs(jsonArrayStr: String) {
        prefs.edit().putString("member_custom_fields_defs", jsonArrayStr).apply()
    }

    fun getMemberCustomFieldDefs(): List<JSONObject> {
        val raw = prefs.getString("member_custom_fields_defs", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getJSONObject(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun hasSeenNotificationId(id: String): Boolean = hasNotifiedId(id)

    fun markNotificationIdsSeen(ids: List<String>) = markIdsNotified(ids)

    fun hasNotifiedId(id: String): Boolean {
        if (id.isBlank()) return true
        val set = prefs.getStringSet("notified_app_notif_ids", null)
            ?: prefs.getStringSet("seen_app_notif_ids", emptySet())
            ?: emptySet()
        return set.contains(id)
    }

    fun markIdsNotified(ids: List<String>) {
        if (ids.isEmpty()) return
        val cur = (prefs.getStringSet("notified_app_notif_ids", emptySet()) ?: emptySet()).toMutableSet()
        cur.addAll(ids.filter { it.isNotBlank() })
        val trimmed = if (cur.size > 200) cur.toList().takeLast(200).toSet() else cur
        prefs.edit().putStringSet("notified_app_notif_ids", trimmed).apply()
    }

    fun hasReadNotificationId(id: String): Boolean {
        if (id.isBlank()) return true
        val set = prefs.getStringSet("read_app_notif_ids", emptySet()) ?: emptySet()
        return set.contains(id)
    }

    fun markNotificationIdsRead(ids: List<String>) {
        if (ids.isEmpty()) return
        val cur = (prefs.getStringSet("read_app_notif_ids", emptySet()) ?: emptySet()).toMutableSet()
        cur.addAll(ids.filter { it.isNotBlank() })
        val trimmed = if (cur.size > 200) cur.toList().takeLast(200).toSet() else cur
        prefs.edit().putStringSet("read_app_notif_ids", trimmed).apply()
    }

    fun getDismissedOptionalUpdateCode(): Int = prefs.getInt("dismissed_opt_update_code", 0)

    fun setDismissedOptionalUpdateCode(code: Int) {
        prefs.edit().putInt("dismissed_opt_update_code", code).apply()
    }

    fun getNotifiedOptionalUpdateCode(): Int = prefs.getInt("notified_opt_update_code", 0)

    fun setNotifiedOptionalUpdateCode(code: Int) {
        prefs.edit().putInt("notified_opt_update_code", code).apply()
    }

    suspend fun fetchNotifications(): Result<List<JSONObject>> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/notifications", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            val arr = j.optJSONArray("notifications") ?: JSONArray()
            Result.success(List(arr.length()) { arr.getJSONObject(it) })
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun sendTelemetry(eventType: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val payload = GeoTelemetryHelper.buildTelemetryJson(context, eventType)
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/telemetry", payload.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchDispatch(
        date: String = "",
        dateFrom: String = "",
        dateTo: String = "",
        shift: String = "",
        milkType: String = "",
        dispatchMode: String = ""
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val qs = buildList {
                if (date.isNotBlank()) add("date=${URLEncoder.encode(date, "UTF-8")}")
                if (dateFrom.isNotBlank()) add("date_from=${URLEncoder.encode(dateFrom, "UTF-8")}")
                if (dateTo.isNotBlank()) add("date_to=${URLEncoder.encode(dateTo, "UTF-8")}")
                if (shift.isNotBlank() && !shift.equals("ALL", true)) add("shift=${URLEncoder.encode(shift, "UTF-8")}")
                if (milkType.isNotBlank() && !milkType.equals("All", true)) add("milk_type=${URLEncoder.encode(milkType, "UTF-8")}")
                if (dispatchMode.isNotBlank() && !dispatchMode.equals("All", true)) add("dispatch_mode=${URLEncoder.encode(dispatchMode, "UTF-8")}")
            }.joinToString("&")
            val url = "${getServerUrl()}/api/mobile/dispatch" + if (qs.isNotEmpty()) "?$qs" else ""
            val (code, resp) = getJson(url, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun postDispatch(payload: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/dispatch", payload.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchProductSales(
        date: String = "",
        dateFrom: String = "",
        dateTo: String = "",
        shift: String = "",
        memCode: String = "",
        item: String = ""
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val qs = buildList {
                if (date.isNotBlank()) add("date=${URLEncoder.encode(date, "UTF-8")}")
                if (dateFrom.isNotBlank()) add("date_from=${URLEncoder.encode(dateFrom, "UTF-8")}")
                if (dateTo.isNotBlank()) add("date_to=${URLEncoder.encode(dateTo, "UTF-8")}")
                if (shift.isNotBlank() && !shift.equals("ALL", true)) add("shift=${URLEncoder.encode(shift, "UTF-8")}")
                if (memCode.isNotBlank()) add("mem_code=${URLEncoder.encode(memCode, "UTF-8")}")
                if (item.isNotBlank() && !item.equals("All", true)) add("item=${URLEncoder.encode(item, "UTF-8")}")
            }.joinToString("&")
            val url = "${getServerUrl()}/api/mobile/product-sales" + if (qs.isNotEmpty()) "?$qs" else ""
            val (code, resp) = getJson(url, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun postProductSales(payload: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/product-sales", payload.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchProductStock(): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/product-stock", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun postProductStock(payload: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/product-stock", payload.toString(), tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchProfitLoss(dateFrom: String, dateTo: String, shift: String = "ALL"): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val qs = "date_from=${URLEncoder.encode(dateFrom, "UTF-8")}&date_to=${URLEncoder.encode(dateTo, "UTF-8")}&shift=${URLEncoder.encode(shift, "UTF-8")}"
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/profit-loss?$qs", tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchMemberPortal(
        dateFrom: String = "",
        dateTo: String = "",
        month: String = ""
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val qs = buildList {
                if (dateFrom.isNotBlank()) add("date_from=${URLEncoder.encode(dateFrom, "UTF-8")}")
                if (dateTo.isNotBlank()) add("date_to=${URLEncoder.encode(dateTo, "UTF-8")}")
                if (month.isNotBlank()) add("month=${URLEncoder.encode(month, "UTF-8")}")
            }.joinToString("&")
            val url = "${getServerUrl()}/api/mobile/member/portal" + if (qs.isNotEmpty()) "?$qs" else ""
            val (code, resp) = getJson(url, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j.optJSONObject("data") ?: JSONObject())
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun changeMemberPassword(currentPassword: String, newPassword: String): Result<String> = withContext(Dispatchers.IO) {
        val tok = getToken()
        if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val body = JSONObject().put("current_password", currentPassword).put("new_password", newPassword).toString()
            val (code, resp) = postJson("${getServerUrl()}/api/mobile/member/change-password", body, tok)
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            prefs.edit().putBoolean("mobile_must_change_pwd", false).apply()
            Result.success(j.optString("message", "Password updated!"))
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun checkAppUpdate(): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/app-update", "")
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun fetchCompanyInfo(): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val (code, resp) = getJson("${getServerUrl()}/api/mobile/company-info", "")
            val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
            if (code !in 200..299 || !j.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $code")))
            }
            Result.success(j)
        } catch (e: Exception) {
            Result.failure(friendlyNetworkException(e))
        }
    }

    suspend fun sendMemberPdf(memCode: String, dateFrom: String, dateTo: String, reportKind: String = "producer_monthly"): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val body = JSONObject().apply {
                    put("mem_code", memCode.trim())
                    put("date_from", dateFrom.trim())
                    put("date_to", dateTo.trim())
                    put("report_kind", reportKind)
                }.toString()
                val (code, resp) = postJson("${getServerUrl()}/api/mobile/reports/send-member-pdf", body, tok)
                val j = safeParseJson(code, resp).getOrElse { return@withContext Result.failure(it) }
                if (code !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext Result.failure(IllegalStateException(j.optString("error", j.optString("message", "HTTP $code"))))
                }
                Result.success(j)
            } catch (e: Exception) {
                Result.failure(friendlyNetworkException(e))
            }
        }

    suspend fun lookupProcurementMember(code: String, procDate: String, shift: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val tok = getToken()
            if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in"))
            try {
                val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                val q = "?code=${enc(code.trim())}&date=${enc(procDate.trim())}&shift=${enc(shift.trim().uppercase(Locale.US))}"
                val (codeHttp, resp) = getJson("${getServerUrl()}/api/mobile/procurement/lookup$q", tok)
                if (codeHttp == 404) {
                    val j404 = try { JSONObject(resp) } catch (_: Exception) { JSONObject() }
                    return@withContext Result.success(
                        JSONObject()
                            .put("ok", true)
                            .put("found", false)
                            .put("already_procured", false)
                            .put("error", j404.optString("error", "Member not found"))
                    )
                }
                val j = safeParseJson(codeHttp, resp).getOrElse { return@withContext Result.failure(it) }
                if (codeHttp !in 200..299 || !j.optBoolean("ok", false)) {
                    return@withContext Result.failure(IllegalStateException(j.optString("error", "HTTP $codeHttp")))
                }
                Result.success(j)
            } catch (e: Exception) {
                Result.failure(friendlyNetworkException(e))
            }
        }

    private fun isTransientStreamError(e: Exception): Boolean {
        val m = (e.message ?: "").lowercase(Locale.US)
        return e is java.io.EOFException ||
            e is java.net.SocketException ||
            e is java.net.ProtocolException ||
            m.contains("unexpected end of stream") ||
            m.contains("connection reset") ||
            m.contains("broken pipe") ||
            m.contains("stream was reset")
    }

    private fun friendlyNetworkException(e: Exception): Exception {
        val raw = (e.message ?: "").trim()
        val low = raw.lowercase(Locale.US)
        val clean = when {
            low.contains("unexpected end of stream") || e is java.io.EOFException ->
                "Server closed the connection early. Please tap Retry (weak signal or server restart)."
            e is java.net.SocketTimeoutException || low.contains("timed out") ->
                "Connection timed out. Try Rural 45s timeout in More → Diag → System."
            e is java.net.UnknownHostException ->
                "Cannot reach server. Check mobile data / Wi-Fi connection."
            low.contains("com.android.okhttp") || low.contains("address@") || low.contains("okhttp") ->
                "Network stream interrupted. Please check signal and retry."
            low.contains("connection reset") ->
                "Network connection reset. Please retry."
            else -> raw.ifBlank { "Network error. Please retry." }
        }
        return IllegalStateException(clean, e)
    }

    private fun logHttpResult(method: String, urlStr: String, code: Int, ms: Long, note: String = "") {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val path = try { URI(urlStr).path.ifBlank { "/" } } catch (_: Exception) { urlStr.take(40) }
        val suffix = if (note.isNotBlank()) " [$note]" else ""
        recordApiDiag("$ts $method $path -> $code (${ms}ms)$suffix")
    }

    private fun getJson(urlStr: String, token: String): Pair<Int, String> {
        var lastErr: Exception? = null
        for (attempt in 0..1) {
            val t0 = System.currentTimeMillis()
            val rt = getReadTimeoutMs()
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                connectTimeout = (rt / 2).coerceIn(8_000, 15_000)
                readTimeout = rt
                setRequestProperty("Connection", "close")
                val _scHdr = getSocietyCode()
                if (_scHdr.isNotBlank()) setRequestProperty("X-Society-Code", _scHdr)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val txt = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                logHttpResult(
                    "GET",
                    urlStr,
                    code,
                    System.currentTimeMillis() - t0,
                    buildList {
                        if (txt.trimStart().startsWith("<")) add("HTML")
                        if (attempt > 0) add("retry")
                    }.joinToString(",")
                )
                return code to txt
            } catch (e: Exception) {
                lastErr = e
                logHttpResult("GET", urlStr, 0, System.currentTimeMillis() - t0, if (attempt == 0 && isTransientStreamError(e)) "EOF-retry" else e.javaClass.simpleName)
                if (attempt == 0 && isTransientStreamError(e)) {
                    try { Thread.sleep(180) } catch (_: Exception) {}
                    continue
                }
                throw friendlyNetworkException(e)
            } finally {
                try { conn.disconnect() } catch (_: Exception) {}
            }
        }
        throw friendlyNetworkException(lastErr ?: IllegalStateException("Network error"))
    }

    private fun postJson(urlStr: String, jsonBody: String, token: String?): Pair<Int, String> {
        val isIdempotent = urlStr.contains("/procurement/sync") ||
            urlStr.contains("/token/refresh") ||
            urlStr.contains("/demo-status") ||
            urlStr.contains("/procurement/delete")
        val maxTry = if (isIdempotent) 1 else 0
        var lastErr: Exception? = null
        for (attempt in 0..maxTry) {
            val t0 = System.currentTimeMillis()
            val baseRt = getReadTimeoutMs()
            val rt = if (urlStr.contains("/procurement/sync") || urlStr.contains("/members")) {
                baseRt.coerceAtLeast(40_000)
            } else {
                baseRt
            }
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = (baseRt / 2).coerceIn(8_000, 18_000)
                readTimeout = rt
                setRequestProperty("Connection", "close")
                val _scHdr = getSocietyCode()
                if (_scHdr.isNotBlank()) setRequestProperty("X-Society-Code", _scHdr)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val txt = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                logHttpResult(
                    "POST",
                    urlStr,
                    code,
                    System.currentTimeMillis() - t0,
                    buildList {
                        if (txt.trimStart().startsWith("<")) add("HTML")
                        if (attempt > 0) add("retry")
                    }.joinToString(",")
                )
                return code to txt
            } catch (e: Exception) {
                lastErr = e
                logHttpResult("POST", urlStr, 0, System.currentTimeMillis() - t0, if (attempt < maxTry && isTransientStreamError(e)) "EOF-retry" else e.javaClass.simpleName)
                if (attempt < maxTry && isTransientStreamError(e)) {
                    try { Thread.sleep(200) } catch (_: Exception) {}
                    continue
                }
                throw friendlyNetworkException(e)
            } finally {
                try { conn.disconnect() } catch (_: Exception) {}
            }
        }
        throw friendlyNetworkException(lastErr ?: IllegalStateException("Network error"))
    }
}
