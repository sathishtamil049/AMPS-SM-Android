package com.smitpark.ampssm

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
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

                    val reader = BufferedReader(InputStreamReader(sock.inputStream))
                    while (holder.running && userCancelled[kind] != true) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) {
                            onLineReceived(kind, line.trim())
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
