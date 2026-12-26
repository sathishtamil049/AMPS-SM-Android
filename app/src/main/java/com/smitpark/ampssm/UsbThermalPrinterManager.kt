package com.smitpark.ampssm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

data class UsbPrinterOption(
    val key: String, // "vid:pid" persistent mapping
    val vid: Int,
    val pid: Int,
    val name: String,
    val isNativePrinterClass: Boolean,
    val device: UsbDevice,
    val serialDriver: UsbSerialDriver? = null
)

/**
 * Direct USB-OTG Thermal Printer Manager for 2-inch (58mm) and 4-inch (80mm/104mm) printers.
 * Detects BOTH:
 *   1) Native USB Printer Class (interface class 7, bulk OUT endpoint) — Epson, Xprinter, TVSE, Rugtek, Everycom, etc.
 *   2) USB-Serial thermal printers (CH340, CP210x, FTDI, PL2303, CDC-ACM) via usb-serial-for-android.
 */
class UsbThermalPrinterManager(
    private val context: Context,
    private val btPrinter: BluetoothThermalPrinter
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val prefs by lazy { context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE) }
    private val actionUsbPrintPerm = "${context.packageName}.USB_PRINTER_PERMISSION"

    private var receiverRegistered = false
    private var pendingJob: Triple<UsbPrinterOption, EscPosJob, (Boolean, String) -> Unit>? = null

    private val permReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != actionUsbPrintPerm) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val req = pendingJob
            pendingJob = null
            if (req == null) return
            val (opt, job, cb) = req
            if (granted) {
                sendJobThread(opt, job, cb)
            } else {
                cb(false, "USB printer permission denied by user.")
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter(actionUsbPrintPerm)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(permReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(permReceiver, filter)
        }
        receiverRegistered = true
    }

    fun unregister() {
        if (!receiverRegistered) return
        try { context.unregisterReceiver(permReceiver) } catch (_: Exception) {}
        receiverRegistered = false
    }

    fun getSavedKey(): String = prefs.getString("usb_printer_key", "") ?: ""
    fun getSavedName(): String = prefs.getString("usb_printer_name", "") ?: ""
    fun getSavedPaperWidth(): String = prefs.getString("usb_printer_width", "2inch") ?: "2inch"
    fun getSavedBaud(): Int = prefs.getInt("usb_printer_baud", 9600)

    fun saveUsbPrinter(opt: UsbPrinterOption, paperWidth: String, baud: Int = 9600) {
        val safeW = if (paperWidth.lowercase().contains("4") || paperWidth.lowercase().contains("80")) "4inch" else "2inch"
        prefs.edit()
            .putString("usb_printer_key", opt.key)
            .putString("usb_printer_name", opt.name)
            .putString("usb_printer_width", safeW)
            .putInt("usb_printer_baud", baud)
            .putString("printer_transport", "usb")
            .putString("printer_default_width", safeW)
            .apply()
    }

    fun clearSavedUsbPrinter() {
        prefs.edit()
            .remove("usb_printer_key")
            .remove("usb_printer_name")
            .apply()
        if (btPrinter.getPrinterTransport() == "usb") {
            btPrinter.setPrinterTransport("bt")
        }
    }

    private fun findPrinterBulkOut(dev: UsbDevice): Pair<UsbInterface, UsbEndpoint>? {
        // Prefer explicit USB Printer Class (7) interface first
        for (i in 0 until dev.interfaceCount) {
            val intf = dev.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_PRINTER) {
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_OUT) {
                        return intf to ep
                    }
                }
            }
        }
        // Fallback: device class itself is 7
        if (dev.deviceClass == UsbConstants.USB_CLASS_PRINTER) {
            for (i in 0 until dev.interfaceCount) {
                val intf = dev.getInterface(i)
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_OUT) {
                        return intf to ep
                    }
                }
            }
        }
        return null
    }

    /** Lists ALL attached USB-OTG thermal printers (native Class 7 + USB-Serial adapters). */
    fun listUsbPrinters(): List<UsbPrinterOption> {
        val out = mutableListOf<UsbPrinterOption>()
        val seenIds = mutableSetOf<Int>()

        // 1. Native USB Printer Class (class 7) devices
        for (dev in usbManager.deviceList.values) {
            if (findPrinterBulkOut(dev) != null) {
                val prod = dev.productName?.trim().takeIf { !it.isNullOrBlank() } ?: "USB Thermal Printer"
                val key = "${dev.vendorId}:${dev.productId}"
                out.add(
                    UsbPrinterOption(
                        key = key,
                        vid = dev.vendorId,
                        pid = dev.productId,
                        name = "$prod (OTG Printer)",
                        isNativePrinterClass = true,
                        device = dev,
                        serialDriver = null
                    )
                )
                seenIds.add(dev.deviceId)
            }
        }

        // 2. USB-Serial chips (CH340/CP210x/FTDI/PL2303/CDC) that may drive a thermal printer
        try {
            val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
            for (drv in drivers) {
                val dev = drv.device
                if (dev.deviceId in seenIds) continue
                val prod = dev.productName?.trim().takeIf { !it.isNullOrBlank() } ?: "USB Serial Printer"
                val drvLbl = drv.javaClass.simpleName.replace("SerialDriver", "")
                val key = "${dev.vendorId}:${dev.productId}"
                out.add(
                    UsbPrinterOption(
                        key = key,
                        vid = dev.vendorId,
                        pid = dev.productId,
                        name = "$prod ($drvLbl Serial)",
                        isNativePrinterClass = false,
                        device = dev,
                        serialDriver = drv
                    )
                )
            }
        } catch (_: Exception) {}

        return out
    }

    fun findSavedAttachedPrinter(): UsbPrinterOption? {
        val savedKey = getSavedKey()
        if (savedKey.isBlank()) return null
        val all = listUsbPrinters()
        return all.firstOrNull { it.key == savedKey }
            ?: all.firstOrNull { it.isNativePrinterClass }
    }

    fun printThermalAsync(
        widthMode: String,
        textContent: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val opt = findSavedAttachedPrinter()
        if (opt == null) {
            onResult(false, "USB_PRINTER_NOT_CONNECTED")
            return
        }
        val job = btPrinter.buildEscPosJob(widthMode, textContent)
        if (usbManager.hasPermission(opt.device)) {
            sendJobThread(opt, job, onResult)
        } else {
            pendingJob = Triple(opt, job, onResult)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pi = PendingIntent.getBroadcast(context, 0, Intent(actionUsbPrintPerm).setPackage(context.packageName), flags)
            usbManager.requestPermission(opt.device, pi)
        }
    }

    private fun writeChunkedBulk(
        conn: android.hardware.usb.UsbDeviceConnection,
        epOut: UsbEndpoint,
        data: ByteArray,
        chunkCap: Int = 512
    ) {
        var off = 0
        while (off < data.size) {
            val len = minOf(chunkCap, data.size - off)
            val chunk = data.copyOfRange(off, off + len)
            val written = conn.bulkTransfer(epOut, chunk, chunk.size, 5000)
            if (written < 0) {
                throw IllegalStateException("USB bulkTransfer failed at byte $off/${data.size}")
            }
            off += len
        }
    }

    private fun writeChunkedSerial(port: UsbSerialPort, data: ByteArray, chunkCap: Int = 512) {
        var off = 0
        while (off < data.size) {
            val len = minOf(chunkCap, data.size - off)
            port.write(data.copyOfRange(off, off + len), 5000)
            off += len
        }
    }

    private fun sendJobThread(
        opt: UsbPrinterOption,
        job: EscPosJob,
        onResult: (Boolean, String) -> Unit
    ) {
        Thread {
            if (opt.isNativePrinterClass) {
                var conn = usbManager.openDevice(opt.device)
                var intf: UsbInterface? = null
                try {
                    if (conn == null) {
                        onResult(false, "Cannot open USB printer device. Reconnect OTG cable.")
                        return@Thread
                    }
                    val found = findPrinterBulkOut(opt.device)
                    if (found == null) {
                        onResult(false, "No bulk OUT endpoint found on USB printer.")
                        return@Thread
                    }
                    intf = found.first
                    val epOut = found.second
                    if (!conn.claimInterface(intf, true)) {
                        onResult(false, "Could not claim USB printer interface (busy).")
                        return@Thread
                    }
                    val chunkCap = minOf(512, maxOf(64, epOut.maxPacketSize * 8))

                    writeChunkedBulk(conn, epOut, job.initBytes, chunkCap)
                    Thread.sleep(BluetoothThermalPrinter.INIT_SETTLE_MS)

                    writeChunkedBulk(conn, epOut, job.leadInBytes, chunkCap)
                    Thread.sleep(BluetoothThermalPrinter.LEAD_IN_SETTLE_MS)

                    for (band in job.bands) {
                        writeChunkedBulk(conn, epOut, band, chunkCap)
                        Thread.sleep(10)
                    }

                    writeChunkedBulk(conn, epOut, job.trailerBytes, chunkCap)
                    Thread.sleep(180)
                    onResult(true, "Printed via USB-OTG: ${opt.name} (${job.infoLabel})")
                } catch (e: Exception) {
                    onResult(false, "USB Print failed: ${e.message ?: "Check OTG cable & printer power"}")
                } finally {
                    try { if (intf != null) conn?.releaseInterface(intf) } catch (_: Exception) {}
                    try { conn?.close() } catch (_: Exception) {}
                }
            } else {
                val drv = opt.serialDriver
                var port: UsbSerialPort? = null
                var conn = usbManager.openDevice(opt.device)
                try {
                    if (drv == null || conn == null) {
                        onResult(false, "Cannot open USB-Serial printer.")
                        return@Thread
                    }
                    port = drv.ports.firstOrNull() ?: throw IllegalStateException("No serial port on adapter")
                    port.open(conn)
                    port.setParameters(getSavedBaud(), 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)

                    writeChunkedSerial(port, job.initBytes)
                    Thread.sleep(BluetoothThermalPrinter.INIT_SETTLE_MS)

                    writeChunkedSerial(port, job.leadInBytes)
                    Thread.sleep(BluetoothThermalPrinter.LEAD_IN_SETTLE_MS)

                    for (band in job.bands) {
                        writeChunkedSerial(port, band)
                        Thread.sleep(12)
                    }

                    writeChunkedSerial(port, job.trailerBytes)
                    Thread.sleep(200)
                    onResult(true, "Printed via USB-Serial: ${opt.name} (${job.infoLabel})")
                } catch (e: Exception) {
                    onResult(false, "USB-Serial Print failed: ${e.message ?: "Check baud rate & cable"}")
                } finally {
                    try { port?.close() } catch (_: Exception) {}
                    try { conn?.close() } catch (_: Exception) {}
                }
            }
        }.start()
    }
}
