package com.smitpark.ampssm

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

data class EscPosJob(
    val initBytes: ByteArray,
    val leadInBytes: ByteArray,
    val bands: List<ByteArray>,
    val trailerBytes: ByteArray,
    val usePlainText: Boolean,
    val infoLabel: String
)

/**
 * Direct Thermal Printer renderer & Bluetooth SPP sender supporting:
 *   - 2-inch (58mm / 384 dots)
 *   - 3-inch / 80mm (576 dots)
 *   - 4-inch Wide / 104mm (832 dots)
 *
 * Uses staged ESC/POS transmission (reset + settle delay -> blank lead-in feed ->
 * small 24-row raster bands with pacing -> tear-bar feed + optional Auto-Cut) so
 * back-to-back bills, vouchers, profiles, and long reports keep crisp full headers
 * without stepper-motor stalls or SRAM buffer overflows.
 */
class BluetoothThermalPrinter(private val context: Context) {

    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    private val prefs by lazy { context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE) }

    companion object {
        const val INIT_SETTLE_MS = 120L
        const val LEAD_IN_SETTLE_MS = 60L
        const val BAND_HEIGHT_PX = 24
        const val BT_BAND_PACE_MS = 12L
        const val BT_CHUNK_BYTES = 512

        private val RFC2822_REGEX = Regex(
            """\b(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun),\s+(\d{1,2})\s+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\s+(\d{4})(?:\s+00:00:00\s+GMT)?""",
            RegexOption.IGNORE_CASE
        )
        private val ISO_DATE_REGEX = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")

        /** Converts raw RFC-2822 MySQL/Flask dates or ISO dates into concise DD-MM-YYYY. */
        fun normalizeDatesInText(raw: String): String {
            var out = RFC2822_REGEX.replace(raw) { m ->
                val day = m.groupValues[1].padStart(2, '0')
                val monStr = m.groupValues[2].lowercase(Locale.US)
                val mon = when (monStr) {
                    "jan" -> "01"; "feb" -> "02"; "mar" -> "03"; "apr" -> "04"
                    "may" -> "05"; "jun" -> "06"; "jul" -> "07"; "aug" -> "08"
                    "sep" -> "09"; "oct" -> "10"; "nov" -> "11"; "dec" -> "12"
                    else -> "01"
                }
                val yr = m.groupValues[3]
                "$day-$mon-$yr"
            }
            out = out.replace(Regex("""\s+00:00:00\s+GMT""", RegexOption.IGNORE_CASE), "")
            out = ISO_DATE_REGEX.replace(out) { m ->
                "${m.groupValues[3]}-${m.groupValues[2]}-${m.groupValues[1]}"
            }
            return out
        }

        fun formatShortDisplayDate(raw: String): String {
            val s = raw.trim()
            if (s.isEmpty()) return ""
            val norm = normalizeDatesInText(s)
            val m = Regex("""\b(\d{2}-\d{2}-\d{4})\b""").find(norm)
            if (m != null) return m.groupValues[1]
            return try {
                val p = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s.take(10))
                if (p != null) SimpleDateFormat("dd-MM-yyyy", Locale.US).format(p) else s
            } catch (_: Exception) {
                s
            }
        }
    }

    fun getSavedMac(): String = prefs.getString("bt_printer_mac", "") ?: ""
    fun getSavedName(): String = prefs.getString("bt_printer_name", "") ?: ""
    fun getPrintMode(): String = prefs.getString("bt_print_mode", "auto") ?: "auto"
    fun getPrinterTransport(): String = prefs.getString("printer_transport", "bt") ?: "bt"
    fun getDefaultPaperWidth(): String = prefs.getString("printer_default_width", "2inch") ?: "2inch"
    fun get4InchDotWidth(): Int = prefs.getInt("printer_4inch_dots", 576).let { if (it >= 700) 832 else 576 }
    fun getAutoCutEnabled(): Boolean = prefs.getBoolean("printer_auto_cut", false)
    fun getFontScale2Inch(): Int = prefs.getInt("printer_font_scale_2", 100).coerceIn(70, 145)
    fun setFontScale2Inch(pct: Int) { prefs.edit().putInt("printer_font_scale_2", pct.coerceIn(70, 145)).apply() }
    fun getFontScale4Inch(): Int = prefs.getInt("printer_font_scale_4", 100).coerceIn(70, 145)
    fun setFontScale4Inch(pct: Int) { prefs.edit().putInt("printer_font_scale_4", pct.coerceIn(70, 145)).apply() }
    fun getLeadInFeedDots(): Int = prefs.getInt("printer_lead_in_dots", 48).coerceIn(24, 120)

    fun savePrinter(mac: String, name: String) {
        prefs.edit()
            .putString("bt_printer_mac", mac.trim())
            .putString("bt_printer_name", name.trim())
            .putString("printer_transport", "bt")
            .apply()
    }

    fun setPrinterTransport(transport: String) {
        val t = if (transport.equals("usb", ignoreCase = true)) "usb" else "bt"
        prefs.edit().putString("printer_transport", t).apply()
    }

    fun setDefaultPaperWidth(width: String) {
        val w = if (width.lowercase().contains("4") || width.lowercase().contains("80")) "4inch" else "2inch"
        prefs.edit().putString("printer_default_width", w).apply()
    }

    fun set4InchDotWidth(dots: Int) {
        val safe = if (dots >= 700) 832 else 576
        prefs.edit().putInt("printer_4inch_dots", safe).apply()
    }

    fun setAutoCutEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("printer_auto_cut", enabled).apply()
    }

    fun setLeadInFeedDots(dots: Int) {
        prefs.edit().putInt("printer_lead_in_dots", dots.coerceIn(24, 120)).apply()
    }

    fun setPrintMode(mode: String) {
        val m = when (mode.lowercase().trim()) {
            "text", "plain" -> "text"
            "raster", "image", "graphics" -> "raster"
            else -> "auto"
        }
        prefs.edit().putString("bt_print_mode", m).apply()
    }

    fun resolveDotWidth(widthMode: String): Int {
        val wm = widthMode.lowercase()
        return when {
            wm.contains("2") || wm.contains("58") -> 384
            wm.contains("832") || wm.contains("104") || wm.contains("110") -> 832
            wm.contains("3") || wm.contains("80") || wm.contains("576") -> 576
            wm.contains("4") -> get4InchDotWidth()
            else -> if (getDefaultPaperWidth() == "4inch") get4InchDotWidth() else 384
        }
    }

    private fun hasTamilUnicode(text: String): Boolean {
        for (ch in text) {
            if (ch.code in 0x0B80..0x0BFF) return true
        }
        return false
    }

    private fun isTabularReport(text: String): Boolean {
        val up = text.uppercase(Locale.US)
        return up.contains("SHIFT SUMMARY") ||
            up.contains("T.CAN") ||
            up.contains("T.MC") ||
            up.contains("PERIOD:") ||
            up.contains("M.C |") ||
            up.contains("M.NO |") ||
            up.contains("DATE |") ||
            (up.contains("LTR") && up.contains("R/L") && up.contains("TOTAL"))
    }

    /** Ensures every receipt/voucher/report has a non-empty society header and clean DD-MM-YYYY dates. */
    private fun sanitizeReceiptText(raw: String): String {
        val fallbackSociety = (prefs.getString("society_name", "") ?: "")
            .trim()
            .ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }
            .uppercase(Locale.US)
        val normalized = normalizeDatesInText(raw.replace("\r\n", "\n").replace("\r", "\n"))
        val rawLines = normalized.split("\n").dropWhile { it.isBlank() }
        if (rawLines.isEmpty()) return "$fallbackSociety\n--------------------------------"

        val firstUp = rawLines.first().trim().uppercase(Locale.US)
        val looksLikeBodyStart = firstUp.startsWith("BILL:") ||
            firstUp.startsWith("BILL ") ||
            firstUp.startsWith("VOUCHER") ||
            firstUp.startsWith("FEED VOUCHER") ||
            firstUp.startsWith("ADVANCE VOUCHER") ||
            firstUp.startsWith("PRODUCER PROFILE") ||
            firstUp.startsWith("PRODUCER CARD") ||
            firstUp.startsWith("DATE") ||
            firstUp.startsWith("PERIOD") ||
            firstUp.startsWith("SHIFT SUMMARY") ||
            (firstUp.length >= 4 && firstUp.all { it == '-' || it == '=' || it == '_' || it == '─' })

        return if (looksLikeBodyStart) {
            "$fallbackSociety\n--------------------------------\n" + rawLines.joinToString("\n")
        } else {
            rawLines.joinToString("\n")
        }
    }

    /**
     * Builds a staged ESC/POS print job sized for 2-inch (384), 3-inch/80mm (576),
     * or 4-inch wide (832) thermal printers. Senders pause briefly after
     * [initBytes] and [leadInBytes], and pace between [bands].
     */
    fun buildEscPosJob(widthMode: String, textContent: String, overrideMode: String? = null): EscPosJob {
        val cleanText = sanitizeReceiptText(textContent)
        val modePref = overrideMode ?: getPrintMode()
        val usePlainText = (modePref == "text") && !hasTamilUnicode(cleanText)
        val targetWidthPx = resolveDotWidth(widthMode)
        val is2Inch = targetWidthPx <= 400

        // Stage 1: Hardware reset (ESC @) + zero line spacing (ESC 3 0)
        val initBytes = byteArrayOf(0x1B, 0x40, 0x1B, 0x33, 0x00)

        // Stage 2: Blank paper feed lead-in so stepper motor & pinch roller are moving smoothly
        //          before the first dark pixel of the society header prints.
        val feedDots = getLeadInFeedDots().toByte()
        val leadInBytes = byteArrayOf(0x1B, 0x4A, feedDots)

        // Stage 3: Small 24-row raster bands (or plain ESC/POS text block)
        val bands = mutableListOf<ByteArray>()
        if (usePlainText) {
            val txtBuf = ByteArrayOutputStream(2048)
            sendPlainEscPosText(txtBuf, cleanText, targetWidthPx)
            bands.add(txtBuf.toByteArray())
        } else {
            val bitmap = if (isTabularReport(cleanText)) {
                renderReportFullWidthBitmap(cleanText, targetWidthPx, is2Inch)
            } else {
                renderReceiptToCrispBitmap(cleanText, targetWidthPx, is2Inch)
            }
            var y = 0
            while (y < bitmap.height) {
                val h = minOf(BAND_HEIGHT_PX, bitmap.height - y)
                bands.add(bitmapBandToEscPosRaster(bitmap, y, h))
                y += h
            }
            bitmap.recycle()
        }

        // Stage 4: Restore default line spacing (ESC 2), advance clear past tear bar,
        //          and send partial cut (GS V B 3) only if user opted into Auto-Cut.
        val trBuf = ByteArrayOutputStream(16)
        trBuf.write(byteArrayOf(0x1B, 0x32))       // ESC 2 (default spacing)
        trBuf.write(byteArrayOf(0x1B, 0x4A, 0x70)) // ESC J 112 (~14mm clear feed past tear bar)
        trBuf.write(byteArrayOf(0x0A, 0x0A))       // 2 extra line feeds
        if (getAutoCutEnabled()) {
            trBuf.write(byteArrayOf(0x1D, 0x56, 0x42, 0x03)) // GS V B 3 (partial cut)
        }

        val wLabel = when {
            targetWidthPx >= 800 -> "4-inch (832)"
            targetWidthPx >= 500 -> "3/4-inch (576)"
            else -> "2-inch (384)"
        }
        val modeLabel = if (usePlainText) "Text" else "Crisp"
        val cutLabel = if (getAutoCutEnabled()) ", Cut" else ""
        return EscPosJob(
            initBytes = initBytes,
            leadInBytes = leadInBytes,
            bands = bands,
            trailerBytes = trBuf.toByteArray(),
            usePlainText = usePlainText,
            infoLabel = "$wLabel, $modeLabel$cutLabel"
        )
    }

    /** Convenience single-array wrapper retained for compatibility. */
    fun buildEscPosBytes(widthMode: String, textContent: String, overrideMode: String? = null): Triple<ByteArray, Boolean, String> {
        val job = buildEscPosJob(widthMode, textContent, overrideMode)
        val out = ByteArrayOutputStream(16_384)
        out.write(job.initBytes)
        out.write(job.leadInBytes)
        for (b in job.bands) out.write(b)
        out.write(job.trailerBytes)
        return Triple(out.toByteArray(), job.usePlainText, job.infoLabel)
    }

    @SuppressLint("MissingPermission")
    fun printThermalAsync(
        widthMode: String,
        textContent: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val mac = getSavedMac()
        if (mac.isBlank()) {
            onResult(false, "NO_PRINTER_SELECTED")
            return
        }

        Thread {
            var socket: BluetoothSocket? = null
            try {
                val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = mgr?.adapter
                if (adapter == null || !adapter.isEnabled) {
                    onResult(false, "Please enable Bluetooth on your phone.")
                    return@Thread
                }
                val device = adapter.getRemoteDevice(mac)
                adapter.cancelDiscovery()
                var lastConnErr: Exception? = null
                for (tryIdx in 0..1) {
                    try {
                        socket = device.createRfcommSocketToServiceRecord(sppUuid)
                        socket.connect()
                        lastConnErr = null
                        break
                    } catch (ce: Exception) {
                        lastConnErr = ce
                        try { socket?.close() } catch (_: Exception) {}
                        socket = null
                        if (tryIdx == 0) Thread.sleep(350)
                    }
                }
                if (socket == null) throw (lastConnErr ?: RuntimeException("BT printer connect failed"))
                val job = buildEscPosJob(widthMode, textContent)
                val os = socket.outputStream

                // 1) Reset & settle
                os.write(job.initBytes); os.flush()
                Thread.sleep(INIT_SETTLE_MS)

                // 2) Lead-in blank paper feed so motor is moving cleanly before header pixels
                os.write(job.leadInBytes); os.flush()
                Thread.sleep(LEAD_IN_SETTLE_MS)

                // 3) Small 24-row raster bands written in paced 512-byte chunks
                for (band in job.bands) {
                    var offset = 0
                    while (offset < band.size) {
                        val len = minOf(BT_CHUNK_BYTES, band.size - offset)
                        os.write(band, offset, len)
                        os.flush()
                        offset += len
                    }
                    Thread.sleep(BT_BAND_PACE_MS)
                }

                // 4) Trailer tear-bar feed (+ optional Auto-Cut)
                os.write(job.trailerBytes); os.flush()
                Thread.sleep(240)
                onResult(true, "Printed to ${getSavedName().ifBlank { mac }} (${job.infoLabel})")
            } catch (e: Exception) {
                onResult(false, "BT Print failed: ${e.message ?: "Check printer power & pairing"}")
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }.start()
    }

    private fun sendPlainEscPosText(os: OutputStream, textContent: String, targetWidthPx: Int) {
        val cols = when {
            targetWidthPx >= 800 -> 64
            targetWidthPx >= 500 -> 48
            else -> 32
        }
        val rule = "-".repeat(cols)
        // Restore default line spacing for plain ASCII text mode
        os.write(byteArrayOf(0x1B, 0x32))
        val rawLines = textContent.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        for ((idx, rawLine) in rawLines.withIndex()) {
            val line = rawLine
                .replace("₹", "Rs.")
                .replace("─", "-")
                .replace("—", "-")
                .replace("–", "-")
            val trimmed = line.trim()
            val isRule = trimmed.length >= 4 && trimmed.all { it == '-' || it == '=' || it == '_' }
            val isTotal = trimmed.uppercase(Locale.US).contains("NET TOTAL") ||
                trimmed.uppercase(Locale.US).contains("GRAND TOTAL")
            val isTitle = idx == 0 && trimmed.isNotEmpty()

            if (isRule) {
                os.write(byteArrayOf(0x1B, 0x61, 0x00))
                os.write(byteArrayOf(0x1B, 0x45, 0x00))
                os.write((rule + "\n").toByteArray(Charsets.US_ASCII))
            } else if (isTitle) {
                os.write(byteArrayOf(0x1B, 0x61, 0x01))
                os.write(byteArrayOf(0x1B, 0x45, 0x01))
                os.write((trimmed + "\n").toByteArray(Charsets.ISO_8859_1))
                os.write(byteArrayOf(0x1B, 0x45, 0x00))
                os.write(byteArrayOf(0x1B, 0x61, 0x00))
            } else if (isTotal) {
                os.write(byteArrayOf(0x1B, 0x61, 0x01))
                os.write(byteArrayOf(0x1B, 0x45, 0x01))
                os.write(byteArrayOf(0x1D, 0x21, 0x01))
                os.write((trimmed + "\n").toByteArray(Charsets.ISO_8859_1))
                os.write(byteArrayOf(0x1D, 0x21, 0x00))
                os.write(byteArrayOf(0x1B, 0x45, 0x00))
                os.write(byteArrayOf(0x1B, 0x61, 0x00))
            } else {
                os.write((line + "\n").toByteArray(Charsets.ISO_8859_1))
            }
        }
        os.flush()
    }

    /**
     * Renders fixed-width tabular thermal reports (Shift Summary, Producer Monthly)
     * in strict MONOSPACE auto-scaled across the printable width with safe edge margins
     * and generous top/bottom white guards so headers & footers do not clip.
     */
    private fun renderReportFullWidthBitmap(text: String, widthPx: Int, is2Inch: Boolean): Bitmap {
        val padX = if (is2Inch) 8 else 10
        val padTop = 28
        val padBottom = 28
        val contentW = (widthPx - padX * 2).toFloat()

        val rawLines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
            .dropLastWhile { it.isBlank() }

        val nonRuleLines = rawLines.filter { ln ->
            val t = ln.trim()
            t.isNotEmpty() && !(t.length >= 4 && t.all { it == '-' || it == '=' || it == '_' || it == '─' })
        }

        val probe = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 20f
        }
        val maxMeasuredAt20 = nonRuleLines.maxOfOrNull { ln ->
            probe.measureText(ln.trimEnd())
        } ?: 200f
        val idealSize = if (maxMeasuredAt20 > 1f) (20f * (contentW * 0.96f) / maxMeasuredAt20) else 18f
        val minSz = if (is2Inch) 14f else 16f
        val maxSz = if (widthPx >= 800) 27f else if (is2Inch) 21f else 24f
        val bodySize = idealSize.coerceIn(minSz, maxSz)

        val tpNormal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val tpBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val tpTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (bodySize * 1.18f).coerceAtMost(maxSz + 5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tpTotal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (bodySize * 1.22f).coerceAtMost(maxSz + 6f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val lineHNormal = (tpNormal.fontMetrics.descent - tpNormal.fontMetrics.ascent + 6f).toInt()
        val lineOffNormal = -tpNormal.fontMetrics.ascent + 2f
        val lineHBold = (tpBold.fontMetrics.descent - tpBold.fontMetrics.ascent + 6f).toInt()
        val lineOffBold = -tpBold.fontMetrics.ascent + 2f

        var totalHeight = padTop
        val draws = ArrayList<RepDraw>(rawLines.size)

        for ((idx, rawLine) in rawLines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                draws.add(RepDraw("space", "", 6)); totalHeight += 6; continue
            }
            val isRule = trimmed.length >= 4 && trimmed.all { it == '-' || it == '=' || it == '_' || it == '─' }
            if (isRule) {
                val thick = if (trimmed.contains('=')) (if (is2Inch) 2f else 2.2f) else 1.5f
                draws.add(RepDraw("rule", "", (thick + 8f).toInt(), thick))
                totalHeight += (thick + 8f).toInt()
                continue
            }
            val isTitle = idx == 0
            val up = trimmed.uppercase(Locale.US)
            val isGrand = up.startsWith("TOTAL :") || up.startsWith("GRAND TOTAL") || up.startsWith("NET PAYABLE")
            val isHdrOrFooter = up.startsWith("M.C") || up.startsWith("M.NO") || up.startsWith("DATE |") ||
                up.startsWith("DATE ") || up.startsWith("SHIFT") || up.startsWith("PERIOD") ||
                up.startsWith("T.MC") || up.startsWith("AVG ") || up.startsWith("MILK TOTAL")

            if (isTitle || isGrand) {
                val p = if (isGrand) tpTotal else tpTitle
                val layout = StaticLayout.Builder
                    .obtain(trimmed, 0, trimmed.length, p, contentW.toInt())
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(2f, 1.0f)
                    .setIncludePad(true)
                    .build()
                draws.add(RepDraw("layout", trimmed, layout.height + 5, layout = layout))
                totalHeight += layout.height + 5
            } else {
                val keepLine = rawLine.trimEnd()
                val h = if (isHdrOrFooter) lineHBold else lineHNormal
                val k = if (isHdrOrFooter) "bold" else "norm"
                draws.add(RepDraw(k, keepLine, h))
                totalHeight += h
            }
        }

        totalHeight += padBottom
        val bmp = Bitmap.createBitmap(widthPx, maxOf(100, totalHeight), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val rectPaint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }

        var curY = padTop.toFloat()
        for (d in draws) {
            when (d.kind) {
                "space" -> curY += d.h
                "rule" -> {
                    canvas.drawRect(padX.toFloat(), curY + 3f, (widthPx - padX).toFloat(), curY + 3f + d.thick, rectPaint)
                    curY += d.h
                }
                "layout" -> {
                    d.layout?.let {
                        canvas.save()
                        canvas.translate(padX.toFloat(), curY)
                        it.draw(canvas)
                        canvas.restore()
                    }
                    curY += d.h
                }
                "bold" -> {
                    canvas.drawText(d.text, padX.toFloat(), curY + lineOffBold, tpBold)
                    curY += d.h
                }
                else -> {
                    canvas.drawText(d.text, padX.toFloat(), curY + lineOffNormal, tpNormal)
                    curY += d.h
                }
            }
        }
        return bmp
    }

    private data class RepDraw(
        val kind: String,
        val text: String,
        val h: Int,
        val thick: Float = 0f,
        val layout: StaticLayout? = null
    )

    private sealed class DrawBlock {
        data class Rule(val thickness: Float) : DrawBlock()
        data class Spacer(val px: Int) : DrawBlock()
        data class StaticText(val layout: StaticLayout) : DrawBlock()
        data class TwoCol(
            val left: String,
            val right: String,
            val paint: TextPaint,
            val height: Int,
            val baselineOffset: Float
        ) : DrawBlock()
    }

    private fun renderReceiptToCrispBitmap(text: String, widthPx: Int, is2Inch: Boolean): Bitmap {
        val padX = if (is2Inch) 8 else 12
        val padTop = 28
        val padBottom = 26
        val contentW = widthPx - padX * 2
        val scale = widthPx.toFloat() / 384f

        val fontMult = (if (is2Inch) getFontScale2Inch() else getFontScale4Inch()) / 100f
        val titleSize = (23f * scale.coerceAtMost(1.50f) * fontMult)
        val bodySize = (20f * scale.coerceAtMost(1.42f) * fontMult)
        val smallSize = (18f * scale.coerceAtMost(1.38f) * fontMult)
        val totalSize = (26f * scale.coerceAtMost(1.50f) * fontMult)

        val tpTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = titleSize; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tpBody = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = bodySize; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tpBodyBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = bodySize; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tpSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = smallSize; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tpTotal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = totalSize; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val blocks = mutableListOf<DrawBlock>()
        var totalHeight = padTop
        val multiSpaceRegex = Regex("\\s{2,}")

        for ((idx, rawLine) in lines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) { blocks.add(DrawBlock.Spacer(8)); totalHeight += 8; continue }

            val isRule = trimmed.length >= 4 && trimmed.all { it == '-' || it == '=' || it == '_' || it == '─' }
            if (isRule) {
                blocks.add(DrawBlock.Spacer(4)); totalHeight += 4
                val thick = if (is2Inch) 1.6f else 2f
                blocks.add(DrawBlock.Rule(thick)); totalHeight += thick.toInt() + 1
                blocks.add(DrawBlock.Spacer(4)); totalHeight += 4
                continue
            }

            val isTitle = idx == 0
            val isSubTitle = idx == 1 && (trimmed.contains("RECEIPT", ignoreCase = true) || trimmed.contains("ரசீது"))
            val isNetTotal = trimmed.contains("NET TOTAL", ignoreCase = true) ||
                trimmed.contains("NET AMOUNT", ignoreCase = true) ||
                trimmed.contains("மொத்த தொகை")
            val isKeyDataRow = trimmed.startsWith("QTY", ignoreCase = true) ||
                trimmed.startsWith("RATE", ignoreCase = true) ||
                trimmed.startsWith("MILK", ignoreCase = true) ||
                trimmed.startsWith("அளவு") ||
                trimmed.startsWith("விலை")

            if (isTitle || isSubTitle || isNetTotal) {
                val paint = if (isNetTotal) tpTotal else (if (isTitle) tpTitle else tpBodyBold)
                val layout = StaticLayout.Builder
                    .obtain(trimmed, 0, trimmed.length, paint, contentW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(2f, 1.0f)
                    .setIncludePad(true)
                    .build()
                blocks.add(DrawBlock.StaticText(layout)); totalHeight += layout.height + 5
                continue
            }

            val splitPair = trimmed.split(multiSpaceRegex)
            val canTwoCol = splitPair.size == 2 &&
                !trimmed.startsWith("DATE", ignoreCase = true) &&
                !trimmed.startsWith("தேதி") &&
                (splitPair[0].contains(":") || splitPair[1].contains(":") || splitPair[1].startsWith("-by"))

            if (canTwoCol) {
                val lStr = splitPair[0].trim()
                val rStr = splitPair[1].trim()
                val paint = if (isKeyDataRow) tpBodyBold else (if (rStr.startsWith("-by")) tpSmall else tpBody)
                if (paint.measureText(lStr) + paint.measureText(rStr) + 8f <= contentW) {
                    val fm = paint.fontMetrics
                    val lineH = (fm.descent - fm.ascent + 6f).toInt()
                    blocks.add(DrawBlock.TwoCol(lStr, rStr, paint, lineH, -fm.ascent + 2f))
                    totalHeight += lineH
                    continue
                }
            }

            val usePaint = if (isKeyDataRow || (idx in 2..4 && !trimmed.startsWith("DATE", ignoreCase = true) && !trimmed.startsWith("தேதி") && !trimmed.startsWith("BILL", ignoreCase = true))) {
                tpBodyBold
            } else tpBody

            val layout = StaticLayout.Builder
                .obtain(trimmed, 0, trimmed.length, usePaint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1.0f)
                .setIncludePad(true)
                .build()
            blocks.add(DrawBlock.StaticText(layout)); totalHeight += layout.height + 3
        }

        totalHeight += padBottom
        val bmp = Bitmap.createBitmap(widthPx, maxOf(100, totalHeight), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val linePaint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }

        var curY = padTop.toFloat()
        for (b in blocks) {
            when (b) {
                is DrawBlock.Spacer -> curY += b.px
                is DrawBlock.Rule -> {
                    canvas.drawRect(padX.toFloat(), curY, (widthPx - padX).toFloat(), curY + b.thickness, linePaint)
                    curY += b.thickness + 1f
                }
                is DrawBlock.StaticText -> {
                    canvas.save(); canvas.translate(padX.toFloat(), curY); b.layout.draw(canvas); canvas.restore()
                    curY += b.layout.height + 3f
                }
                is DrawBlock.TwoCol -> {
                    canvas.drawText(b.left, padX.toFloat(), curY + b.baselineOffset, b.paint)
                    val rw = b.paint.measureText(b.right)
                    canvas.drawText(b.right, (widthPx - padX - rw), curY + b.baselineOffset, b.paint)
                    curY += b.height
                }
            }
        }
        return bmp
    }

    private fun bitmapBandToEscPosRaster(bmp: Bitmap, startY: Int, bandHeight: Int): ByteArray {
        val width = bmp.width
        val bytesPerRow = (width + 7) / 8
        val out = ByteArrayOutputStream(8 + bytesPerRow * bandHeight)
        out.write(0x1D); out.write(0x76); out.write(0x30); out.write(0x00)
        out.write(bytesPerRow and 0xFF); out.write((bytesPerRow shr 8) and 0xFF)
        out.write(bandHeight and 0xFF); out.write((bandHeight shr 8) and 0xFF)

        val rowPixels = IntArray(width)
        for (row in 0 until bandHeight) {
            bmp.getPixels(rowPixels, 0, width, 0, startY + row, width, 1)
            for (bx in 0 until bytesPerRow) {
                var b = 0
                for (bit in 0 until 8) {
                    val px = bx * 8 + bit
                    if (px < width) {
                        val c = rowPixels[px]
                        val lum = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                        if (lum < 128) b = b or (1 shl (7 - bit))
                    }
                }
                out.write(b)
            }
        }
        return out.toByteArray()
    }
}
