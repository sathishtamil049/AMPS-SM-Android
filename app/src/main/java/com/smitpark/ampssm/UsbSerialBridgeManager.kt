package com.smitpark.ampssm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class UsbSerialOption(
    val deviceId: Int,
    val label: String,
    val driver: UsbSerialDriver
)

/**
 * Native Android USB-OTG Serial Port manager (CH340, CP210x, FTDI, PL2303, CDC-ACM).
 * Supports independent simultaneous connections for "scale" (9600), "analyser" (2400), and "diag".
 */
class UsbSerialBridgeManager(
    private val context: Context,
    private val onLineReceived: (String, String) -> Unit,
    private val onStatusChanged: (String, String) -> Unit
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val actionUsbPermission = "${context.packageName}.USB_PERMISSION"

    private data class ActivePort(
        val port: UsbSerialPort,
        @Volatile var running: Boolean = true
    )

    private val activePorts = ConcurrentHashMap<String, ActivePort>()
    private var pendingConnect: Triple<String, UsbSerialDriver, Int>? = null
    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == actionUsbPermission) {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val req = pendingConnect
                pendingConnect = null
                if (granted && req != null) {
                    openDriverNow(req.first, req.second, req.third)
                } else if (req != null) {
                    onStatusChanged(req.first, "error:USB permission denied")
                }
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter(actionUsbPermission)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(usbReceiver, filter)
        }
        receiverRegistered = true
    }

    fun unregister() {
        disconnectAll()
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(usbReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
    }

    fun listDevices(): List<UsbSerialOption> {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        return drivers.map { drv ->
            val dev: UsbDevice = drv.device
            val drvName = drv.javaClass.simpleName.replace("SerialDriver", "")
            val prod = dev.productName ?: "USB Serial"
            val label = "USB: $prod ($drvName · VID:${dev.vendorId})"
            UsbSerialOption(dev.deviceId, label, drv)
        }
    }

    fun connect(kind: String, driver: UsbSerialDriver, baudRate: Int) {
        val device = driver.device
        if (usbManager.hasPermission(device)) {
            openDriverNow(kind, driver, baudRate)
        } else {
            pendingConnect = Triple(kind, driver, baudRate)
            val permIntent = Intent(actionUsbPermission).apply {
                setPackage(context.packageName)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getBroadcast(context, kind.hashCode(), permIntent, flags)
            usbManager.requestPermission(device, pi)
        }
    }

    private fun openDriverNow(kind: String, driver: UsbSerialDriver, baudRate: Int) {
        disconnect(kind)
        try {
            val connection = usbManager.openDevice(driver.device)
            if (connection == null) {
                onStatusChanged(kind, "error:Failed to open USB device")
                return
            }
            val port = driver.ports[0]
            port.open(connection)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            try {
                port.setDTR(true)
                port.setRTS(true)
            } catch (_: Exception) {
            }

            val holder = ActivePort(port, true)
            activePorts[kind] = holder
            val name = driver.device.productName ?: "USB-Serial"
            onStatusChanged(kind, "connected:USB $name @ $baudRate")

            Thread {
                val readBuf = ByteArray(1024)
                val lineBuf = StringBuilder()
                val prefs = context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE)
                val maxFlushLen = if (kind == "scale") 48 else 256
                var lastRxMs = 0L

                fun flushBuffer() {
                    val line = lineBuf.toString().trim()
                    lineBuf.setLength(0)
                    if (line.isNotEmpty()) {
                        onLineReceived(kind, line)
                    }
                }

                while (holder.running) {
                    try {
                        val len = port.read(readBuf, 110)
                        if (len > 0) {
                            lastRxMs = System.currentTimeMillis()
                            val proto = prefs.getString("analyser_protocol", "ascii_cont") ?: "ascii_cont"
                            if (kind == "analyser" && (proto == "bcd_8" || proto == "bcd_stream")) {
                                val hex = buildString(len * 2) {
                                    for (i in 0 until len) append("%02X".format(readBuf[i].toInt() and 0xFF))
                                }
                                lineBuf.append(hex)
                                if (lineBuf.length >= 16) {
                                    onLineReceived(kind, lineBuf.toString())
                                    if (lineBuf.length > 48) lineBuf.delete(0, lineBuf.length - 16)
                                }
                                continue
                            }
                            val scaleTerm = if (kind == "scale") (prefs.getString("scale_terminator", "\n") ?: "\n") else "\n"
                            val customDelim: Char? = when (scaleTerm) {
                                ";", ",", "\t" -> scaleTerm[0]
                                else -> null
                            }
                            val chunk = String(readBuf, 0, len, Charsets.UTF_8)
                            for (ch in chunk) {
                                val code = ch.code
                                val isFrameEnd = (ch == '\n' || ch == '\r' || code == 0x03 || code == 0x02 || (customDelim != null && ch == customDelim))
                                if (isFrameEnd) {
                                    flushBuffer()
                                } else if (code >= 0x20 || ch == '\t') {
                                    lineBuf.append(ch)
                                    if (lineBuf.length >= maxFlushLen) {
                                        flushBuffer()
                                    }
                                }
                            }
                        } else if (lineBuf.isNotEmpty() && lastRxMs > 0L && (System.currentTimeMillis() - lastRxMs) >= 95L) {
                            // Idle-gap flush: immediately deliver scales that stream frames without CR/LF
                            flushBuffer()
                        }
                    } catch (_: IOException) {
                        break
                    } catch (_: Exception) {
                        break
                    }
                }
                if (activePorts[kind] === holder) {
                    activePorts.remove(kind)
                    try { port.close() } catch (_: Exception) {}
                    onStatusChanged(kind, "disconnected")
                }
            }.start()
        } catch (e: Exception) {
            onStatusChanged(kind, "error:${e.message ?: "USB open failed"}")
        }
    }

    fun isConnected(kind: String): Boolean = activePorts[kind]?.running == true

    fun send(kind: String, payload: String): Boolean {
        val holder = activePorts[kind] ?: return false
        return try {
            holder.port.write(payload.toByteArray(Charsets.UTF_8), 1000)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun disconnect(kind: String) {
        val holder = activePorts.remove(kind) ?: return
        holder.running = false
        try {
            holder.port.close()
        } catch (_: Exception) {
        }
        onStatusChanged(kind, "disconnected")
    }

    fun disconnectAll() {
        for (k in activePorts.keys.toList()) {
            disconnect(k)
        }
    }
}
