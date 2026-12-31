package com.smitpark.ampssm

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-slot Classic Bluetooth SPP (RFCOMM) manager for AMPS-SM v2.4.
 * Supports automatic exponential-backoff reconnect for Raspberry Pi 3B+ bridge
 * (VRPD19-AAVIN-PI3) or Bluetooth RS-232 adapters.
 */
class BluetoothSppManager(
    private val context: Context,
    private val onLineReceived: (String, String) -> Unit,
    private val onStatusChanged: (String, String) -> Unit
) {
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    private data class ActiveBt(
        val socket: BluetoothSocket,
        val outStream: OutputStream,
        @Volatile var running: Boolean = true
    )

    private val active = ConcurrentHashMap<String, ActiveBt>()
    private val desiredTargets = ConcurrentHashMap<String, String>()
    private val userCancelled = ConcurrentHashMap<String, Boolean>()

    fun getAdapter(): BluetoothAdapter? {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<BluetoothDevice> {
        return try {
            getAdapter()?.bondedDevices?.toList()?.sortedBy { it.name ?: it.address } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun listPairedDevicesJson(): String {
        val arr = JSONArray()
        for (dev in listPairedDevices()) {
            val obj = JSONObject()
            obj.put("name", dev.name ?: "Unknown")
            obj.put("address", dev.address ?: "")
            arr.put(obj)
        }
        return arr.toString()
    }

    @SuppressLint("MissingPermission")
    fun connect(kind: String, macAddress: String) {
        val mac = macAddress.trim()
        userCancelled[kind] = false
        desiredTargets[kind] = mac
        closeSocketOnly(kind)
        Thread {
            var attempt = 0
            while (userCancelled[kind] != true && desiredTargets[kind] == mac) {
                try {
                    val adapter = getAdapter()
                    if (adapter == null || !adapter.isEnabled) {
                        onStatusChanged(kind, "error:Bluetooth unavailable")
                        break
                    }
                    val device = adapter.getRemoteDevice(mac)
                    val sock = device.createRfcommSocketToServiceRecord(sppUuid)
                    adapter.cancelDiscovery()
                    sock.connect()
                    attempt = 0
                    val holder = ActiveBt(sock, sock.outputStream, true)
                    active[kind] = holder
                    onStatusChanged(kind, "connected:BT ${device.name ?: mac}")

                    val inStream = sock.inputStream
                    val readBuf = ByteArray(1024)
                    val lineBuf = StringBuilder()
                    val prefs = context.getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE)
                    val maxFlushLen = if (kind == "scale") 48 else 256

                    fun flushBtBuffer() {
                        val line = lineBuf.toString().trim()
                        lineBuf.setLength(0)
                        if (line.isNotEmpty()) {
                            onLineReceived(kind, line)
                        }
                    }

                    while (holder.running && userCancelled[kind] != true) {
                        val len = inStream.read(readBuf)
                        if (len < 0) break
                        if (len == 0) continue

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
                        var emittedInPacket = false
                        val chunk = String(readBuf, 0, len, Charsets.UTF_8)
                        for (ch in chunk) {
                            val code = ch.code
                            val isFrameEnd = (ch == '\n' || ch == '\r' || code == 0x03 || code == 0x02 || (customDelim != null && ch == customDelim))
                            if (isFrameEnd) {
                                if (lineBuf.isNotEmpty()) {
                                    flushBtBuffer()
                                    emittedInPacket = true
                                }
                            } else if (code >= 0x20 || ch == '\t') {
                                lineBuf.append(ch)
                                if (lineBuf.length >= maxFlushLen) {
                                    flushBtBuffer()
                                    emittedInPacket = true
                                }
                            }
                        }
                        // If a Bluetooth scale emits delimiter-less packets containing a complete decimal reading, flush when packet drains
                        if (kind == "scale" && !emittedInPacket && lineBuf.isNotEmpty() && inStream.available() == 0) {
                            val curStr = lineBuf.toString()
                            if (curStr.contains('.') && curStr.any { it.isDigit() } && curStr.length >= 4) {
                                flushBtBuffer()
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (userCancelled[kind] == true) break
                    if (attempt == 0) {
                        onStatusChanged(kind, "error:${e.message ?: "BT connect failed"}")
                    }
                } finally {
                    active.remove(kind)?.let { h ->
                        h.running = false
                        try { h.socket.close() } catch (_: Exception) {}
                    }
                }

                if (userCancelled[kind] == true || desiredTargets[kind] != mac) break
                attempt++
                if (attempt > 4) {
                    onStatusChanged(kind, "disconnected")
                    break
                }
                val delayMs = (1500L shl (attempt - 1)).coerceAtMost(12000L)
                onStatusChanged(kind, "reconnecting:Retry $attempt/4 in ${delayMs / 1000}s")
                try {
                    Thread.sleep(delayMs)
                } catch (_: InterruptedException) {
                    break
                }
            }
            if (userCancelled[kind] == true) {
                onStatusChanged(kind, "disconnected")
            }
        }.start()
    }

    fun isConnected(kind: String): Boolean = active[kind]?.running == true

    fun send(kind: String, payload: String): Boolean {
        val holder = active[kind] ?: return false
        return try {
            holder.outStream.write(payload.toByteArray(Charsets.UTF_8))
            holder.outStream.flush()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun closeSocketOnly(kind: String) {
        val holder = active.remove(kind) ?: return
        holder.running = false
        try { holder.outStream.close() } catch (_: Exception) {}
        try { holder.socket.close() } catch (_: Exception) {}
    }

    fun disconnect(kind: String) {
        userCancelled[kind] = true
        desiredTargets.remove(kind)
        closeSocketOnly(kind)
        onStatusChanged(kind, "disconnected")
    }

    fun disconnectAll() {
        for (k in (active.keys + desiredTargets.keys).toSet().toList()) {
            disconnect(k)
        }
    }
}
