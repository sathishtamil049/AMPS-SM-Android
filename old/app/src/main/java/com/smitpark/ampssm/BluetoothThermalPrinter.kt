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
import java.util.UUID

/**
 * Direct Bluetooth Thermal Printer for 2-inch (58mm / 384 dots) and 4-inch (80mm+ / 576 dots).
 *
 * Modes (saved in SharedPreferences "bt_print_mode"):
 *   - "auto"   (default): Ultra-crisp sans-serif 2-column ESC/POS GS v 0 raster graphics
 *                         with vector divider lines, bold enlarged title & NET TOTAL, and sharp
 *                         Tamil Unicode + Rupee support (zero fuzzy ink bleed at 203 DPI).
 *   - "raster"          : Always uses ultra-crisp sans-serif raster graphics.
 *   - "text"            : Sends fast plain ASCII ESC/POS commands (ideal for plain-text
 *                         Bluetooth Printer Simulator apps or fast English-only printing).
 */
class BluetoothThermalPrinter(private val context: Context) {

    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    private val prefs by lazy { context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE) }

    fun getSavedMac(): String = prefs.getString("bt_printer_mac", "") ?: ""
    fun getSavedName(): String = prefs.getString("bt_printer_name", "") ?: ""
    fun getPrintMode(): String = prefs.getString("bt_print_mode", "auto") ?: "auto"

    fun savePrinter(mac: String, name: String) {
        prefs.edit()
            .putString("bt_printer_mac", mac.trim())
            .putString("bt_printer_name", name.trim())
            .apply()
    }

    fun setPrintMode(mode: String) {
        val m = when (mode.lowercase().trim()) {
            "text", "plain" -> "text"
            "raster", "image", "graphics" -> "raster"
            else -> "auto"
        }
        prefs.edit().putString("bt_print_mode", m).apply()
    }

    private fun hasTamilUnicode(text: String): Boolean {
        for (ch in text) {
            if (ch.code in 0x0B80..0x0BFF) return true
        }
        return false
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
        val modePref = getPrintMode()
        val usePlainText = (modePref == "text") && !hasTamilUnicode(textContent)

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
                val os = socket.outputStream

                // ESC @ (Initialize printer)
                os.write(byteArrayOf(0x1B, 0x40))

                val is2Inch = widthMode.lowercase().contains("2") || widthMode.lowercase().contains("58")
                if (usePlainText) {
                    sendPlainEscPosText(os, textContent, is2Inch)
                } else {
                    val targetWidthPx = if (is2Inch) 384 else 576
                    val bitmap = renderReceiptToCrispBitmap(textContent, targetWidthPx, is2Inch)
                    val bandHeight = 200
                    var y = 0
                    while (y < bitmap.height) {
                        val h = minOf(bandHeight, bitmap.height - y)
                        val bandBytes = bitmapBandToEscPosRaster(bitmap, y, h)
                        os.write(bandBytes)
                        os.flush()
                        Thread.sleep(15)
                        y += h
                    }
                    bitmap.recycle()
                }

                // Feed 3 lines & partial cut (GS V 66 3)
                os.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                os.write(byteArrayOf(0x1D, 0x56, 0x42, 0x03))
                os.flush()
                Thread.sleep(180)

                val modeLabel = if (usePlainText) "Text" else "Crisp"
                val wLabel = if (is2Inch) "2-inch" else "4-inch"
                onResult(true, "Printed to ${getSavedName().ifBlank { mac }} ($wLabel, $modeLabel)")
            } catch (e: Exception) {
                onResult(false, "BT Print failed: ${e.message ?: "Check printer power & pairing"}")
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    private fun sendPlainEscPosText(os: OutputStream, textContent: String, is2Inch: Boolean) {
        val cols = if (is2Inch) 32 else 46
        val rule = "-".repeat(cols)
        val rawLines = textContent.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        for ((idx, rawLine) in rawLines.withIndex()) {
            val line = rawLine
                .replace("₹", "Rs.")
                .replace("─", "-")
                .replace("—", "-")
                .replace("–", "-")
            val trimmed = line.trim()
            val isRule = trimmed.length >= 4 && trimmed.all { it == '-' || it == '=' || it == '_' }
            val isTotal = trimmed.uppercase().contains("NET TOTAL") || trimmed.uppercase().contains("GRAND TOTAL")
            val isTitle = idx == 0 && trimmed.isNotEmpty()

            if (isRule) {
                os.write(byteArrayOf(0x1B, 0x61, 0x00)) // Left
                os.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off
                os.write((rule + "\n").toByteArray(Charsets.US_ASCII))
            } else if (isTitle) {
                os.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center
                os.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on
                os.write((trimmed + "\n").toByteArray(Charsets.ISO_8859_1))
                os.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off
                os.write(byteArrayOf(0x1B, 0x61, 0x00)) // Left
            } else if (isTotal) {
                os.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center
                os.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on
                os.write(byteArrayOf(0x1D, 0x21, 0x11)) // Double height/width
                os.write((trimmed + "\n").toByteArray(Charsets.ISO_8859_1))
                os.write(byteArrayOf(0x1D, 0x21, 0x00)) // Normal size
                os.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off
                os.write(byteArrayOf(0x1B, 0x61, 0x00)) // Left
            } else {
                os.write((line + "\n").toByteArray(Charsets.ISO_8859_1))
            }
        }
        os.flush()
    }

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
        val padX = if (is2Inch) 10 else 14
        val padY = 12
        val contentW = widthPx - padX * 2

        val titleSize = if (is2Inch) 24f else 28f
        val bodySize = if (is2Inch) 21f else 24f
        val smallSize = if (is2Inch) 18f else 21f
        val totalSize = if (is2Inch) 27f else 31f

        val tpTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = titleSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tpBody = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tpBodyBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tpSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = smallSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tpTotal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = totalSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val blocks = mutableListOf<DrawBlock>()
        var totalHeight = padY

        val multiSpaceRegex = Regex("\\s{2,}")

        for ((idx, rawLine) in lines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                blocks.add(DrawBlock.Spacer(8))
                totalHeight += 8
                continue
            }

            val isRule = trimmed.length >= 4 && trimmed.all { it == '-' || it == '=' || it == '_' || it == '─' }
            if (isRule) {
                blocks.add(DrawBlock.Spacer(5))
                totalHeight += 5
                val thick = if (is2Inch) 2f else 2.5f
                blocks.add(DrawBlock.Rule(thick))
                totalHeight += thick.toInt() + 1
                blocks.add(DrawBlock.Spacer(5))
                totalHeight += 5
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
                blocks.add(DrawBlock.StaticText(layout))
                totalHeight += layout.height + 4
                continue
            }

            // Detect 2-column paired lines separated by 2+ spaces (for razor-sharp left/right alignment)
            val isReportPipe = trimmed.contains(" | ")
            val splitPair = if (!isReportPipe) trimmed.split(multiSpaceRegex) else emptyList()
            val canTwoCol = splitPair.size == 2 &&
                !trimmed.startsWith("DATE", ignoreCase = true) &&
                !trimmed.startsWith("தேதி") &&
                (splitPair[0].contains(":") || splitPair[1].contains(":") || splitPair[1].startsWith("-by"))

            if (canTwoCol) {
                val lStr = splitPair[0].trim()
                val rStr = splitPair[1].trim()
                val paint = if (isKeyDataRow) tpBodyBold else (if (rStr.startsWith("-by")) tpSmall else tpBody)
                val lw = paint.measureText(lStr)
                val rw = paint.measureText(rStr)
                if (lw + rw + 10f <= contentW) {
                    val fm = paint.fontMetrics
                    val lineH = (fm.descent - fm.ascent + 6f).toInt()
                    val baseOff = -fm.ascent + 2f
                    blocks.add(DrawBlock.TwoCol(lStr, rStr, paint, lineH, baseOff))
                    totalHeight += lineH
                    continue
                }
            }

            val usePaint = if (isKeyDataRow || (idx in 2..4 && !trimmed.startsWith("DATE", ignoreCase = true) && !trimmed.startsWith("தேதி") && !trimmed.startsWith("BILL", ignoreCase = true))) {
                tpBodyBold
            } else if (isReportPipe) {
                tpSmall
            } else {
                tpBody
            }
            val layout = StaticLayout.Builder
                .obtain(trimmed, 0, trimmed.length, usePaint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1.0f)
                .setIncludePad(true)
                .build()
            blocks.add(DrawBlock.StaticText(layout))
            totalHeight += layout.height + 2
        }

        totalHeight += padY + 8
        val bmp = Bitmap.createBitmap(widthPx, maxOf(80, totalHeight), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val linePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        var curY = padY.toFloat()
        for (b in blocks) {
            when (b) {
                is DrawBlock.Spacer -> {
                    curY += b.px
                }
                is DrawBlock.Rule -> {
                    canvas.drawRect(padX.toFloat(), curY, (widthPx - padX).toFloat(), curY + b.thickness, linePaint)
                    curY += b.thickness + 1f
                }
                is DrawBlock.StaticText -> {
                    canvas.save()
                    canvas.translate(padX.toFloat(), curY)
                    b.layout.draw(canvas)
                    canvas.restore()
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
        // GS v 0 m xL xH yL yH
        out.write(0x1D)
        out.write(0x76)
        out.write(0x30)
        out.write(0x00)
        out.write(bytesPerRow and 0xFF)
        out.write((bytesPerRow shr 8) and 0xFF)
        out.write(bandHeight and 0xFF)
        out.write((bandHeight shr 8) and 0xFF)

        val rowPixels = IntArray(width)
        for (row in 0 until bandHeight) {
            bmp.getPixels(rowPixels, 0, width, 0, startY + row, width, 1)
            for (bx in 0 until bytesPerRow) {
                var b = 0
                for (bit in 0 until 8) {
                    val px = bx * 8 + bit
                    if (px < width) {
                        val c = rowPixels[px]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val bl = c and 0xFF
                        val lum = (r * 299 + g * 587 + bl * 114) / 1000
                        // Tighter threshold (138) keeps sans-serif thermal strokes razor crisp without bleed
                        if (lum < 138) {
                            b = b or (1 shl (7 - bit))
                        }
                    }
                }
                out.write(b)
            }
        }
        return out.toByteArray()
    }
}
