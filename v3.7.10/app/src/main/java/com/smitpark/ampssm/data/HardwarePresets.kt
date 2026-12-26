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

object HardwarePresets {
    val ANALYSER_PRESETS = listOf(
        AnalyserPreset("lacto_scan", "Lacto Scan", 9600, "ascii", "ASCII (FAT+SNF+CLR+Water)"),
        AnalyserPreset("lacto_advance", "Lacto Advance", 9600, "ascii", "ASCII (FAT+SNF+CLR+Water)"),
        AnalyserPreset("eko_pro", "Eko / Eko Pro", 1200, "bcd_8", "8-byte BCD hex (FAT+SNF+CLR+Water)"),
        AnalyserPreset("eko_double_emt", "Eko Double (EMT)", 1200, "bcd_stream", "BCD hex stream (FAT+SNF+CLR+Water)"),
        AnalyserPreset("eko_continuous", "Eko Continuous", 2400, "ascii_cont", "Continuous ASCII (FAT+SNF+CLR+Water)"),
        AnalyserPreset("essec", "Essec", 9600, "brackets", "Brackets ((...)) (FAT+SNF+CLR+Water)"),
        AnalyserPreset("other_1200", "Other 1200", 1200, "auto", "Auto (FAT+SNF+CLR+Water)"),
        AnalyserPreset("other_2400", "Other 2400", 2400, "auto", "Auto (FAT+SNF+CLR+Water)"),
        AnalyserPreset("other_4800", "Other 4800", 4800, "auto", "Auto (FAT+SNF+CLR+Water)"),
        AnalyserPreset("other_9600", "Other 9600", 9600, "auto", "Auto (FAT+SNF+CLR+Water)"),
        AnalyserPreset("other_19200", "Other 19200", 19200, "auto", "Auto (FAT+SNF+CLR+Water)")
    )

    fun findPreset(key: String): AnalyserPreset =
        ANALYSER_PRESETS.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?: ANALYSER_PRESETS[4] // Eko Continuous (2400)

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
}
