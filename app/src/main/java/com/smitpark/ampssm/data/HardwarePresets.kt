package com.smitpark.ampssm.data

import java.util.Locale

data class AnalyserPreset(
    val key: String,
    val label: String,
    val baud: Int,
    val protocol: String,
    val dataLabel: String
)

data class ParsedAnalyserFrame(
    val fat: Double,
    val snf: Double,
    val clr: Double,
    val water: Double,
    val waiting: Boolean = false
)

data class ParsedScaleFrame(
    val value: Double,
    val isKgs: Boolean,
    val isGrams: Boolean,
    val stable: Boolean,
    val rawClean: String
)

object HardwarePresets {
    val ANALYSER_PRESETS = listOf(
        AnalyserPreset("universal_auto", "Universal Auto-Detect", 9600, "auto", "Automatically decode any machine brand telemetry"),
        AnalyserPreset("reil_dpmcu", "REIL (EMA-SL / EMAT / DPMCU)", 2400, "auto", "Rajasthan Electronics Analyzers & Collection Units"),
        AnalyserPreset("lacto_scan", "Lactoscan (Milkotronic)", 9600, "ascii", "Lactoscan SA, MCC, Combo, Mini Series"),
        AnalyserPreset("eko_continuous", "Ekomilk (Bulteh 2000)", 2400, "ascii_cont", "Ekomilk Total, Ultra, Horizon, Bond"),
        AnalyserPreset("everest_julie", "Everest / REIL / Julie", 9600, "auto", "Everest, REIL, Julie Z7 Analyzers"),
        AnalyserPreset("merry_dairy", "Merry Dairy / DudhVyapar", 9600, "auto", "Merry Dairy, Merry G, Merry Star & Prompt"),
        AnalyserPreset("essec", "Essae (Solar / MA Series)", 9600, "brackets", "Essae Solar, MA, Milk Star Series"),
        AnalyserPreset("master_eco", "Master Eco / Master Pro", 2400, "auto", "Master Eco, Pro, Classic, LM2 Series"),
        AnalyserPreset("lacto_advance", "Lacto Advance", 9600, "ascii", "ASCII (FAT+SNF+CLR+Water)"),
        AnalyserPreset("eko_pro", "Eko / Eko Pro (BCD)", 1200, "bcd_8", "8-byte BCD hex (FAT+SNF+CLR+Water)"),
        AnalyserPreset("eko_double_emt", "Eko Double (EMT)", 1200, "bcd_stream", "BCD hex stream (FAT+SNF+CLR+Water)")
    )

    val BAUD_RATE_OPTIONS = listOf(
        Triple(0, "Universal Auto-Detect", "Recommended: Auto-detect machine speed (9600/2400 bps)"),
        Triple(9600, "9600 bps", "Standard Speed (Most widely used in dairy)"),
        Triple(2400, "2400 bps", "Ultra Slow Serial (2400 Baud Rate)"),
        Triple(4800, "4800 bps", "Slow Speed (4800 Baud Rate)"),
        Triple(1200, "1200 bps", "Vintage Serial Speed (1200 Baud Rate)"),
        Triple(19200, "19200 bps", "High Speed Serial (19200 Baud)"),
        Triple(38400, "38400 bps", "Very High Speed Serial (38400 Baud)"),
        Triple(57600, "57600 bps", "Ultra Speed Serial (57600 Baud)"),
        Triple(115200, "115200 bps", "Maximum Speed Serial (115200 Baud)")
    )

    fun findPreset(key: String): AnalyserPreset =
        ANALYSER_PRESETS.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?: ANALYSER_PRESETS[0] // Universal Auto-Detect

    fun normalizeMilkType(raw: String?): String {
        return when (raw?.trim()?.lowercase(Locale.US)) {
            "buffalo", "buf", "b" -> "Buffalo"
            "mixed", "mix", "both", "m" -> "Mixed"
            else -> "Cow"
        }
    }

    fun shortMilkTypeCode(raw: String?): String {
        return when (normalizeMilkType(raw)) {
            "Buffalo" -> "B"
            "Mixed" -> "M"
            else -> "C"
        }
    }

    private fun decodeBcd16(seg: String): ParsedAnalyserFrame? {
        if (seg.length < 16 || !seg.substring(0, 16).all { it.isDigit() }) return null
        val s16 = seg.substring(0, 16)
        if ((s16.startsWith("0000") || s16.startsWith("9999")) && (s16.substring(4, 8) == "0000" || s16.substring(4, 8) == "9999")) {
            return ParsedAnalyserFrame(0.0, 0.0, 0.0, 0.0, waiting = true)
        }
        val fat = s16.substring(0, 4).toInt() / 100.0
        val snf = s16.substring(4, 8).toInt() / 100.0
        val clr = s16.substring(8, 12).toInt() / 100.0
        val water = s16.substring(12, 16).toInt() / 100.0
        if (fat in 0.1..15.0 && snf in 0.1..15.0) {
            return ParsedAnalyserFrame(fat, snf, clr, water)
        }
        return null
    }

    fun parseAnalyserLine(raw: String, protocol: String = "auto"): ParsedAnalyserFrame? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val proto = protocol.trim().lowercase(Locale.US)

        // 1) Essec / Bracketed ((...)) or (...)
        if (proto == "brackets" || proto == "auto") {
            val md = Regex("""\(\(([^)]+)\)\)""").find(s) ?: Regex("""\(([^)]+)\)""").find(s)
            if (md != null) {
                val inner = md.groupValues[1]
                val dig = inner.filter { it.isDigit() }
                if (dig.length >= 16 && !inner.contains('.') && !inner.contains(',')) {
                    decodeBcd16(dig)?.let { return it }
                }
                val nums = Regex("""[0-9]+(?:\.[0-9]+)?""").findAll(inner).mapNotNull { it.value.toDoubleOrNull() }.toList()
                if (nums.size >= 2) {
                    return ParsedAnalyserFrame(nums[0], nums[1], nums.getOrElse(2) { 0.0 }, nums.getOrElse(3) { 0.0 })
                }
            }
        }

        // 2) 8-byte BCD hex (Eko / Eko Pro) or BCD hex stream (Eko Double EMT)
        if (proto == "bcd_8" || proto == "bcd_stream" || proto == "auto") {
            val hx = s.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            val looksHex = proto != "auto" || Regex("""^(?:[0-9a-fA-F]{2}[\s:-]*){8,}$""").matches(s)
            if (hx.length >= 16 && looksHex) {
                var idx = 0
                while (idx <= hx.length - 16) {
                    decodeBcd16(hx.substring(idx, idx + 16))?.let { return it }
                    idx += 2
                }
            }
        }

        // 3) Labeled ASCII (Lacto Scan, Lacto Advance, Eko Continuous)
        val fm = Regex("""(?:FAT|F)\s*[:=]?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(s)
        val sm = Regex("""(?:SNF|S)\s*[:=]?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(s)
        val cm = Regex("""(?:CLR|LR|C)\s*[:=]?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(s)
        val wm = Regex("""(?:WATER|WTR|WAT|W)\s*[:=]?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(s)
        if (fm != null && sm != null) {
            val fv = fm.groupValues[1].toDoubleOrNull() ?: 0.0
            val sv = sm.groupValues[1].toDoubleOrNull() ?: 0.0
            val cv = cm?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            val wv = wm?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            if (fv > 0.0 && sv > 0.0) return ParsedAnalyserFrame(fv, sv, cv, wv)
        }

        // 4) Positional numeric ASCII fallback
        val nums = Regex("""[0-9]+(?:\.[0-9]+)?""").findAll(s).mapNotNull { it.value.toDoubleOrNull() }.toList()
        if (nums.size >= 2) {
            return ParsedAnalyserFrame(nums[0], nums[1], nums.getOrElse(2) { 0.0 }, nums.getOrElse(3) { 0.0 })
        }
        return null
    }

    /**
     * Parse continuous weighing scale telemetry (USB-OTG & Bluetooth SPP).
     * Supports Essae, Eagle, Sansui, Phoenix, Citizen, REIL, Mettler, and plain numeric streams.
     * - Extracts the LATEST valid numeric reading in a burst chunk (never stale first value)
     * - Accepts 0.000 and tiny negative tare drift (-0.15..0.0 -> 0.000) for continuous live updates
     * - Detects kg / g / L units and stable (ST) vs unstable (US) flags
     */
    fun parseScaleLine(raw: String, dataType: String = "auto"): ParsedScaleFrame? {
        val clean = raw
            .replace(Regex("[\u0000-\u001F\u007F]"), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clean.isEmpty()) return null

        val dtype = dataType.trim().lowercase(Locale.US)
        val upper = clean.uppercase(Locale.US)
        val unstable = upper.contains("US,") || upper.startsWith("US ") || upper.contains("UNSTAB")
        val isLitres = Regex("""\bLT\b|\bLTR\b|\bLTRS\b|\d\s*LT\b|\d\s*L\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val isKgs = !isLitres && Regex("""\bKG\b|KGS|KG\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val isGrams = !isLitres && !isKgs && Regex("""\bGM\b|\bGMS\b|\d\s*G\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)

        // Prefer decimal readings first when multiple numbers appear (e.g., "01 ST,GS,-0000.40 Lt" -> -0.40, "+0.000lt" -> 0.0)
        val allDec = Regex("""[+-]?\s*\d+\.\d+""").findAll(clean).toList()
        val chosenStr = if (allDec.isNotEmpty()) {
            allDec.last().value
        } else {
            val allNum = Regex("""[+-]?\s*\d+(?:\.\d+)?""").findAll(clean).toList()
            allNum.lastOrNull()?.value
        } ?: return null

        val rawVal = chosenStr.replace(" ", "").toDoubleOrNull() ?: return null
        val adjusted = if (isGrams && kotlin.math.abs(rawVal) >= 1.0) rawVal / 1000.0 else rawVal
        if (adjusted < -9999.0 || adjusted > 9999.0) return null
        // Normalize -0.000 to clean 0.0 while preserving BOTH negative (e.g. -0.400) and positive (e.g. +2.500) live values
        val normalized = if (kotlin.math.abs(adjusted) < 0.00005) 0.0 else adjusted
        val effectiveKgs = when {
            dtype == "kg" || dtype == "kgs" -> true
            dtype == "ltr" || dtype == "litres" || dtype == "lt" -> false
            isLitres -> false
            else -> (isKgs || isGrams)
        }
        return ParsedScaleFrame(
            value = normalized,
            isKgs = effectiveKgs,
            isGrams = isGrams,
            stable = !unstable,
            rawClean = clean
        )
    }
}
