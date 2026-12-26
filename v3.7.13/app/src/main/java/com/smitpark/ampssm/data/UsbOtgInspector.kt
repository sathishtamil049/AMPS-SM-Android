package com.smitpark.ampssm.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build

data class UsbOtgDeviceInfo(
    val deviceName: String,
    val manufacturerName: String,
    val productName: String,
    val vendorId: Int,
    val productId: Int,
    val deviceClass: Int,
    val interfaceCount: Int,
    val hasPermission: Boolean,
    val compatibilityNote: String
)

data class UsbOtgSnapshot(
    val hostSupported: Boolean,
    val connected: Boolean,
    val devices: List<UsbOtgDeviceInfo>
)

object UsbOtgInspector {
    const val ACTION_USB_PERMISSION = "com.smitpark.ampssm.USB_PERMISSION"

    fun inspect(context: Context): UsbOtgSnapshot {
        val hostSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val mgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return UsbOtgSnapshot(hostSupported = hostSupported, connected = false, devices = emptyList())
        val list = mgr.deviceList.values.map { dev ->
            UsbOtgDeviceInfo(
                deviceName = dev.deviceName,
                manufacturerName = dev.manufacturerName ?: "Unknown",
                productName = dev.productName ?: "USB Device",
                vendorId = dev.vendorId,
                productId = dev.productId,
                deviceClass = dev.deviceClass,
                interfaceCount = dev.interfaceCount,
                hasPermission = mgr.hasPermission(dev),
                compatibilityNote = classifyCompatibility(dev)
            )
        }
        return UsbOtgSnapshot(
            hostSupported = hostSupported,
            connected = list.isNotEmpty(),
            devices = list
        )
    }

    fun requestPermission(context: Context, device: UsbDevice): Boolean {
        val mgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        if (mgr.hasPermission(device)) return true
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), flags)
        mgr.requestPermission(device, pi)
        return false
    }

    private fun classifyCompatibility(dev: UsbDevice): String {
        return when (dev.vendorId) {
            0x0403 -> "FTDI USB-Serial detected (verify RS232/TTL scale or analyzer baud)"
            0x10C4 -> "CP210x USB-Serial detected (verify scale/analyzer protocol)"
            0x1A86 -> "CH340/CH341 USB-Serial detected (verify cable & baud)"
            0x067B -> "PL2303 USB-Serial detected (clone cables may need check)"
            else -> when (dev.deviceClass) {
                UsbConstants.USB_CLASS_PRINTER -> "USB Printer class detected (verify ESC/POS support)"
                UsbConstants.USB_CLASS_HID -> "HID device detected (scanner/keypad; check protocol)"
                else -> "Detected at USB bus level; driver/protocol compatibility unverified"
            }
        }
    }
}
