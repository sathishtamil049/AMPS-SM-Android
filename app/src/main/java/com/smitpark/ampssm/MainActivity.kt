package com.smitpark.ampssm

import com.smitpark.ampssm.data.MobileApiClient
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.smitpark.ampssm.data.AppNotifier
import com.smitpark.ampssm.data.UrlPolicy
import java.io.FileOutputStream
import java.security.MessageDigest
import com.smitpark.ampssm.ui.BtDeviceRow
import com.smitpark.ampssm.ui.HardwareDiagActions
import com.smitpark.ampssm.ui.UsbDeviceRow
import com.smitpark.ampssm.ui.UsbPrinterRow
import androidx.biometric.BiometricPrompt
import androidx.compose.ui.platform.ComposeView
import com.smitpark.ampssm.ui.NativeFieldHubScreen
import com.smitpark.ampssm.ui.NativeProcurementViewModel
import com.smitpark.ampssm.sync.ProcurementSyncWorker
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.net.HttpURLConnection
import java.net.URL
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var splashOverlay: LinearLayout
    private lateinit var moduleLoaderOverlay: FrameLayout
    private lateinit var moduleLoaderText: TextView
    private lateinit var errorOverlay: LinearLayout
    private lateinit var errorText: TextView

    // Native Bottom Hardware Quick-Bar chips
    private lateinit var nativeHwBar: LinearLayout
    private lateinit var btnLeftHwArrow: TextView
    private lateinit var chipModeToggle: TextView
    private lateinit var chipScale: TextView
    private lateinit var chipAnalyser: TextView
    private lateinit var chipBtPrinter: TextView

    private lateinit var usbSerial: UsbSerialBridgeManager
    private lateinit var btSerial: BluetoothSppManager
    private lateinit var btPrinter: BluetoothThermalPrinter
    private lateinit var usbPrinter: UsbThermalPrinterManager
    private lateinit var printQueue: PrintQueueManager
    private lateinit var nativeOverlay: ComposeView
    private var printWebView: WebView? = null
    private val nativeVm: NativeProcurementViewModel by viewModels()
    @Volatile private var currentWebUrl: String = ""
    private var lastTouchTrackMs: Long = 0L
    private val liveResumeTick = mutableIntStateOf(0)
    private val liveNotifAction = mutableStateOf(0 to "")
    private val liveNavTabAction = mutableStateOf(0 to "")

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private var initialLoaded: Boolean = false

    private val prefs by lazy { getSharedPreferences("amps_sm_prefs", Context.MODE_PRIVATE) }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cb = filePathCallback ?: return@registerForActivityResult
            var uris: Array<Uri>? = null
            if (result.resultCode == RESULT_OK) {
                val data = result.data
                if (data == null || (data.data == null && data.clipData == null)) {
                    cameraImageUri?.let { uris = arrayOf(it) }
                } else {
                    data.clipData?.let { clip ->
                        uris = Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
                    } ?: data.data?.let { single ->
                        uris = arrayOf(single)
                    }
                }
            }
            cb.onReceiveValue(uris)
            filePathCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        AppNotifier.ensureChannel(this)
        setContentView(R.layout.activity_main)
        val rootView = findViewById<android.view.View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        splashOverlay = findViewById(R.id.splashOverlay)
        moduleLoaderOverlay = findViewById(R.id.moduleLoaderOverlay)
        moduleLoaderText = findViewById(R.id.moduleLoaderText)
        errorOverlay = findViewById(R.id.errorOverlay)
        errorText = findViewById(R.id.errorText)
        nativeHwBar = findViewById(R.id.nativeHwBar)
        btnLeftHwArrow = findViewById(R.id.btnLeftHwArrow)
        chipModeToggle = findViewById(R.id.chipModeToggle)
        chipScale = findViewById(R.id.chipScale)
        chipAnalyser = findViewById(R.id.chipAnalyser)
        chipBtPrinter = findViewById(R.id.chipBtPrinter)
        btnLeftHwArrow.setOnClickListener {
            val open = nativeHwBar.visibility != View.VISIBLE
            nativeHwBar.visibility = if (open) View.VISIBLE else View.GONE
            btnLeftHwArrow.text = if (open) "‹" else "›"
        }

        findViewById<Button>(R.id.btnRetry).setOnClickListener {
            errorOverlay.visibility = View.GONE
            loadProcurementHome()
        }
        findViewById<Button>(R.id.btnServerCfg).setOnClickListener {
            showServerUrlDialog()
        }

        // Initialize native hardware managers
        usbSerial = UsbSerialBridgeManager(
            context = this,
            onLineReceived = { kind, line -> dispatchSerialLineToWeb(kind, line) },
            onStatusChanged = { kind, status -> dispatchSerialStatusToWeb(kind, status) }
        )
        usbSerial.register()

        btSerial = BluetoothSppManager(
            context = this,
            onLineReceived = { kind, line -> dispatchSerialLineToWeb(kind, line) },
            onStatusChanged = { kind, status -> dispatchSerialStatusToWeb(kind, status) }
        )
        nativeVm.onSendScaleCommand = { cmd ->
            when {
                usbSerial.isConnected("scale") -> usbSerial.send("scale", cmd)
                btSerial.isConnected("scale") -> btSerial.send("scale", cmd)
                else -> false
            }
        }

        btPrinter = BluetoothThermalPrinter(this)
        usbPrinter = UsbThermalPrinterManager(this, btPrinter)
        usbPrinter.register()
        printQueue = PrintQueueManager(this)
        nativeOverlay = findViewById(R.id.nativeComposeOverlay)
        setupNativeComposeOverlay()
        ProcurementSyncWorker.ensurePeriodic(this)
        HardwareBridgeService.onDisconnectAllRequested = {
            runOnUiThread {
                disconnectAllForKind("scale")
                disconnectAllForKind("analyser")
            }
        }

        // Wire Native / Web ERP Mode Switch + Hardware Bar
        chipModeToggle.setOnClickListener {
            val currentlyNative = (nativeOverlay.visibility == View.VISIBLE)
            if (currentlyNative && nativeVm.ui.value.isLoggedIn && !nativeVm.ui.value.isLocked &&
                nativeVm.ui.value.activeHubTab == "purchase"
            ) {
                val hwWarn = nativeVm.ui.value.leaveGuardHwWarn &&
                    (isAnySerialConnected("scale") || isAnySerialConnected("analyser"))
                if (nativeVm.hasProcUnsavedInputs() || nativeVm.pendingCount.value > 0 || hwWarn) {
                    nativeVm.requestLeaveToWeb()
                    return@setOnClickListener
                }
            }
            nativeHwBar.visibility = View.GONE
            btnLeftHwArrow.text = "›"
            setNativeMode(!currentlyNative)
            if (currentlyNative) webView.loadUrl("${getBaseServerUrl()}/settings")
        }
        setNativeMode(true)

        chipScale.setOnClickListener {
            nativeHwBar.visibility = View.GONE
            btnLeftHwArrow.text = "›"
            if (isAnySerialConnected("scale")) {
                disconnectAllForKind("scale")
            } else {
                val sb = MobileApiClient(this).getScaleBaudPref().takeIf { it > 0 } ?: 9600
                showNativeSerialPicker("scale", sb)
            }
        }
        chipAnalyser.setOnClickListener {
            nativeHwBar.visibility = View.GONE
            btnLeftHwArrow.text = "›"
            if (isAnySerialConnected("analyser")) {
                disconnectAllForKind("analyser")
            } else {
                val ab = MobileApiClient(this).getAnalyzerBaudPref().takeIf { it > 0 } ?: 2400
                showNativeSerialPicker("analyser", ab)
            }
        }
        chipBtPrinter.setOnClickListener {
            nativeHwBar.visibility = View.GONE
            btnLeftHwArrow.text = "›"
            showBtPrinterPickerDialog(null)
        }
        updatePrinterChipLabel()

        requestRuntimePermissions()
        setupWebView()
        setupBackNavigation()
        // Startup APK update checks are handled via /api/mobile/app-update + AppUpdateManager in NativeFieldHubScreen.

        swipeRefresh.setColorSchemeColors(0xFFF3F4F6.toInt(), 0xFF0F2942.toInt())
        swipeRefresh.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }
        swipeRefresh.setOnRefreshListener { webView.reload() }
        loadProcurementHome()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            tryAutoConnectDefaultHardware()
        }, 1500L)
    }

    private fun getBaseServerUrl(): String {
        val raw = prefs.getString("server_url", BuildConfig.DEFAULT_SERVER_URL)
            ?: BuildConfig.DEFAULT_SERVER_URL
        return UrlPolicy.validateServerUrl(raw).getOrElse { BuildConfig.DEFAULT_SERVER_URL }
    }

    private fun loadProcurementHome() {
        webView.loadUrl("${getBaseServerUrl()}/procurement")
    }

    private fun friendlyModuleLabel(url: String?): String {
        val u = (url ?: "").lowercase()
        return when {
            u.contains("/procurement") -> "Loading Milk Purchase..."
            u.contains("/dashboard") -> "Loading Dashboard..."
            u.contains("/members") -> "Loading Members..."
            u.contains("/rate-chart") -> "Loading Rate Chart..."
            u.contains("/finance") -> "Loading Finance & Billing..."
            u.contains("/advances") -> "Loading Advances..."
            u.contains("/cattle-feed") -> "Loading Cattle Feed..."
            u.contains("/accounts") -> "Loading Accounts ERP..."
            u.contains("/hr") -> "Loading HR & Payroll..."
            u.contains("/report") -> "Loading Reports..."
            u.contains("/analytics") -> "Loading Analytics..."
            u.contains("/audit-logs") -> "Loading Audit Logs..."
            u.contains("/tools/converter") -> "Loading Excel to JSON Converter..."
            u.contains("/hw-diagnostics") -> "Loading Diagnostics..."
            u.contains("/settings") -> "Loading Settings..."
            u.contains("/login") -> "Opening Staff Login..."
            else -> "Loading AMPS-SM..."
        }
    }

    private fun showModuleLoader(url: String?) {
        if (!initialLoaded) return
        moduleLoaderText.text = friendlyModuleLabel(url)
        moduleLoaderOverlay.animate().cancel()
        moduleLoaderOverlay.alpha = 0f
        moduleLoaderOverlay.visibility = View.VISIBLE
        moduleLoaderOverlay.animate().alpha(1f).setDuration(140).start()
    }

    private fun hideLoadersSmoothly() {
        if (!initialLoaded) {
            initialLoaded = true
            splashOverlay.animate()
                .alpha(0f)
                .setDuration(260)
                .withEndAction {
                    splashOverlay.visibility = View.GONE
                    splashOverlay.alpha = 1f
                }
                .start()
        }
        if (moduleLoaderOverlay.visibility == View.VISIBLE) {
            moduleLoaderOverlay.animate()
                .alpha(0f)
                .setDuration(180)
                .withEndAction {
                    moduleLoaderOverlay.visibility = View.GONE
                    moduleLoaderOverlay.alpha = 1f
                }
                .start()
        }
        webView.animate().cancel()
        webView.alpha = 0.88f
        webView.animate().alpha(1f).setDuration(200).start()
    }

    private fun isAnySerialConnected(kind: String): Boolean {
        return usbSerial.isConnected(kind) || btSerial.isConnected(kind)
    }

    private fun disconnectAllForKind(kind: String) {
        if (usbSerial.isConnected(kind)) usbSerial.disconnect(kind)
        if (btSerial.isConnected(kind)) btSerial.disconnect(kind)
    }

    private fun dispatchSerialLineToWeb(kind: String, line: String) {
        runOnUiThread {
            val kq = JSONObject.quote(kind)
            val lq = JSONObject.quote(line)
            nativeVm.onHardwareLine(kind, line)
            webView.evaluateJavascript("window.onAndroidSerialData && window.onAndroidSerialData($kq, $lq);", null)
        }
    }

    private fun dispatchSerialStatusToWeb(kind: String, status: String) {
        runOnUiThread {
            val isConn = status.startsWith("connected")
            val isReconn = status.startsWith("reconnecting:")
            if (kind == "scale") {
                chipScale.text = when {
                    isConn -> "🟢 Scale"
                    isReconn -> "🟡 Scale…"
                    else -> "Scale"
                }
                chipScale.setBackgroundColor(when {
                    isConn -> 0xFF08745A.toInt()
                    isReconn -> 0xFFD97706.toInt()
                    else -> 0xFFE2E8F0.toInt()
                })
                chipScale.setTextColor(if (isConn || isReconn) 0xFFFFFFFF.toInt() else 0xFF111827.toInt())
            } else if (kind == "analyser") {
                chipAnalyser.text = when {
                    isConn -> "🟢 Analyser"
                    isReconn -> "🟡 Analyser…"
                    else -> "Analyser"
                }
                chipAnalyser.setBackgroundColor(when {
                    isConn -> 0xFF08745A.toInt()
                    isReconn -> 0xFFD97706.toInt()
                    else -> 0xFFE2E8F0.toInt()
                })
                chipAnalyser.setTextColor(if (isConn || isReconn) 0xFFFFFFFF.toInt() else 0xFF111827.toInt())
            }
            val anyLive = isAnySerialConnected("scale") || isAnySerialConnected("analyser")
            if (anyLive) {
                val activeList = buildList {
                    if (isAnySerialConnected("scale")) add("Scale")
                    if (isAnySerialConnected("analyser")) add("Analyser")
                }.joinToString(" + ")
                HardwareBridgeService.startOrUpdate(this, "Active: $activeList")
            } else if (!isReconn) {
                HardwareBridgeService.stop(this)
            }
            if (status.startsWith("error:")) {
                Toast.makeText(this, status.removePrefix("error:"), Toast.LENGTH_LONG).show()
            }
            val kq = JSONObject.quote(kind)
            val sq = JSONObject.quote(status)
            nativeVm.onHardwareStatus(kind, status)
            webView.evaluateJavascript("window.onAndroidSerialStatus && window.onAndroidSerialStatus($kq, $sq);", null)
        }
    }

    private fun updatePrinterChipLabel() {
        val isUsb = btPrinter.getPrinterTransport() == "usb"
        val pName = if (isUsb && ::usbPrinter.isInitialized) usbPrinter.getSavedName() else btPrinter.getSavedName()
        val qCnt = if (::printQueue.isInitialized) printQueue.getPendingCount() else 0
        val suffix = if (qCnt > 0) " ($qCnt)" else ""
        val prefix = if (isUsb) "OTG" else "BT"
        chipBtPrinter.text = if (pName.isNotBlank()) "$prefix:${pName.take(8)}$suffix" else "Printer$suffix"
        chipBtPrinter.setBackgroundColor(
            when {
                qCnt > 0 -> 0xFFB45309.toInt()
                isUsb && pName.isNotBlank() -> 0xFF005344.toInt()
                pName.isNotBlank() -> 0xFF0369A1.toInt()
                else -> 0xFFE2E8F0.toInt()
            }
        )
        chipBtPrinter.setTextColor(if (qCnt > 0 || pName.isNotBlank()) 0xFFFFFFFF.toInt() else 0xFF111827.toInt())
    }

    @SuppressLint("MissingPermission")
    private fun showNativeSerialPicker(kind: String, baudRate: Int) {
        runOnUiThread {
            val usbDevices = usbSerial.listDevices()
            val btDevices = btSerial.listPairedDevices()

            val labels = mutableListOf<String>()
            val actions = mutableListOf<() -> Unit>()

            for (u in usbDevices) {
                labels.add("${u.label} @ $baudRate")
                actions.add {
                    disconnectAllForKind(kind)
                    usbSerial.connect(kind, u.driver, baudRate)
                }
            }
            for (b in btDevices) {
                val nm = b.name ?: "Bluetooth Device"
                labels.add("BT SPP: $nm (${b.address})")
                actions.add {
                    disconnectAllForKind(kind)
                    btSerial.connect(kind, b.address)
                }
            }

            if (labels.isEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("No USB-OTG or Bluetooth Devices Found")
                    .setMessage(
                        "Connect your Weighing Scale / Milk Analyser via USB-OTG cable, " +
                        "or pair your Raspberry Pi 3B+ / Bluetooth RS-232 adapter in Android Bluetooth Settings, then try again."
                    )
                    .setPositiveButton("OK", null)
                    .show()
                return@runOnUiThread
            }

            val title = when (kind) {
                "scale" -> "Connect Weighing Scale ($baudRate baud)"
                "analyser" -> "Connect Milk Analyser ($baudRate baud)"
                else -> "Connect Serial Port ($baudRate baud)"
            }

            AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(labels.toTypedArray()) { _, which ->
                    actions[which].invoke()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun showBtPrinterPickerDialog(onPickedThenRun: (() -> Unit)?) {
        runOnUiThread {
            val paired = btSerial.listPairedDevices()
            val usbPrinters = usbPrinter.listUsbPrinters()
            val curMac = btPrinter.getSavedMac()
            val curUsbKey = usbPrinter.getSavedKey()
            val curTrans = btPrinter.getPrinterTransport()

            val labels = mutableListOf<String>()
            val actions = mutableListOf<() -> Unit>()

            for (u in usbPrinters) {
                val mark2 = if (curTrans == "usb" && curUsbKey == u.key && usbPrinter.getSavedPaperWidth() == "2inch") "✓ " else ""
                val mark4 = if (curTrans == "usb" && curUsbKey == u.key && usbPrinter.getSavedPaperWidth() == "4inch") "✓ " else ""
                val tag = if (u.isNativePrinterClass) "OTG" else "OTG-Serial"
                labels.add("${mark2}[$tag 2\"] ${u.name}")
                actions.add {
                    usbPrinter.saveUsbPrinter(u, "2inch")
                    updatePrinterChipLabel()
                    Toast.makeText(this, "USB Printer (2\") mapped: ${u.name}", Toast.LENGTH_SHORT).show()
                    onPickedThenRun?.invoke()
                }
                labels.add("${mark4}[$tag 4\"] ${u.name}")
                actions.add {
                    usbPrinter.saveUsbPrinter(u, "4inch")
                    updatePrinterChipLabel()
                    Toast.makeText(this, "USB Printer (4\") mapped: ${u.name}", Toast.LENGTH_SHORT).show()
                    onPickedThenRun?.invoke()
                }
            }
            for (d in paired) {
                val mark = if (curTrans == "bt" && d.address == curMac) "✓ " else ""
                labels.add("${mark}[BT] ${d.name ?: "BT Printer"} (${d.address})")
                actions.add {
                    btPrinter.savePrinter(d.address, d.name ?: "BT Printer")
                    updatePrinterChipLabel()
                    Toast.makeText(this, "BT Printer saved: ${d.name}", Toast.LENGTH_SHORT).show()
                    onPickedThenRun?.invoke()
                }
            }

            if (labels.isEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("No BT or USB-OTG Printers Found")
                    .setMessage(
                        "• For USB-OTG: Plug in your 2\" or 4\" thermal printer via OTG cable and power it ON.\n" +
                        "• For Bluetooth: Pair your thermal printer in Android Bluetooth Settings.\n" +
                        "Then tap Printer again."
                    )
                    .setPositiveButton("OK", null)
                    .show()
                return@runOnUiThread
            }

            val wTag = if (btPrinter.getDefaultPaperWidth() == "4inch") "4\" (${btPrinter.get4InchDotWidth()})" else "2\" (384)"
            val mTag = btPrinter.getPrintMode().uppercase()
            AlertDialog.Builder(this)
                .setTitle("Printers · ${curTrans.uppercase()} · $wTag · $mTag")
                .setItems(labels.toTypedArray()) { _, idx -> actions[idx].invoke() }
                .setNeutralButton("Options") { _, _ ->
                    val cutState = if (btPrinter.getAutoCutEnabled()) "ON (Cutter)" else "OFF (Tear-Bar)"
                    val feedMm = when { btPrinter.getLeadInFeedDots() >= 72 -> "10mm"; btPrinter.getLeadInFeedDots() >= 40 -> "6mm"; else -> "3mm" }
                    val opts = arrayOf(
                        "Paper: 2-inch (58mm / 384 dots)",
                        "Paper: 3-inch / 80mm (576 dots)",
                        "Paper: 4-inch Wide (832 dots)",
                        "Mode: Auto Crisp (Tamil + Full Width)",
                        "Mode: Always Crisp Raster",
                        "Mode: Plain Text ESC/POS",
                        "Auto-Cut: $cutState (Tap to Toggle)",
                        "Header Top Feed: $feedMm (Cycle 3/6/10mm)"
                    )
                    AlertDialog.Builder(this)
                        .setTitle("Printer Width, Feed & Mode")
                        .setItems(opts) { _, which ->
                            when (which) {
                                0 -> { btPrinter.setDefaultPaperWidth("2inch"); Toast.makeText(this, "Default: 2-inch (384)", Toast.LENGTH_SHORT).show() }
                                1 -> { btPrinter.setDefaultPaperWidth("4inch"); btPrinter.set4InchDotWidth(576); Toast.makeText(this, "Default: 80mm/4-inch (576)", Toast.LENGTH_SHORT).show() }
                                2 -> { btPrinter.setDefaultPaperWidth("4inch"); btPrinter.set4InchDotWidth(832); Toast.makeText(this, "Default: 4-inch Wide (832)", Toast.LENGTH_SHORT).show() }
                                3 -> { btPrinter.setPrintMode("auto"); Toast.makeText(this, "Mode: AUTO", Toast.LENGTH_SHORT).show() }
                                4 -> { btPrinter.setPrintMode("raster"); Toast.makeText(this, "Mode: RASTER", Toast.LENGTH_SHORT).show() }
                                5 -> { btPrinter.setPrintMode("text"); Toast.makeText(this, "Mode: TEXT", Toast.LENGTH_SHORT).show() }
                                6 -> {
                                    val next = !btPrinter.getAutoCutEnabled()
                                    btPrinter.setAutoCutEnabled(next)
                                    Toast.makeText(this, if (next) "Auto-Cut ON (GS V)" else "Tear-Bar Safe Mode (No Cut)", Toast.LENGTH_SHORT).show()
                                }
                                7 -> {
                                    val nextDots = when (btPrinter.getLeadInFeedDots()) {
                                        in 0..35 -> 48
                                        in 36..65 -> 80
                                        else -> 24
                                    }
                                    btPrinter.setLeadInFeedDots(nextDots)
                                    Toast.makeText(this, "Header Top Feed: $nextDots dots", Toast.LENGTH_SHORT).show()
                                }
                            }
                            updatePrinterChipLabel()
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }
                .setPositiveButton("Test 2\"") { _, _ ->
                    val sample = "AAVIN MILK_VRPD-19\n--------------------------------\nSHIFT SUMMARY (AM)   T.Can:2\nDATE: 25-12-2026     Model:1\n--------------------------------\nM.C   Ltr   F   S   R/L    Total\n--------------------------------\n7     5.5 4.3 8.0 39.05   214.78\n68   10.0 4.0 8.2 41.04   410.40\n--------------------------------\nT.MC:2               Ltr:15.50\nAvg F/S:4.1/8.1      R/L:40.33\nTOTAL : Rs.625.18\n--------------------------------"
                    executeDirectThermalPrint("2inch", "Test 2-inch", sample)
                }
                .setNegativeButton("Test 4\"") { _, _ ->
                    val sample = "AAVIN MILK_VRPD-19\n------------------------------------------------\nSHIFT SUMMARY REPORT            DATE: 25-12-2026\nSHIFT: AM   T.Can: 2                    MODEL: 1\n------------------------------------------------\nM.C  Name          Ltr    F    S    R/L    Total\n------------------------------------------------\n7    SATHISH VT   5.50  4.3  8.0  39.05   214.78\n68   KUMAR       10.00  4.0  8.2  41.04   410.40\n------------------------------------------------\nT.MC: 2  |  T.Can: 2               Ltr: 15.500\nAvg F/S: 4.1/8.1            Avg R/L: Rs.40.33\nGRAND TOTAL : Rs.625.18\n------------------------------------------------"
                    executeDirectThermalPrint("4inch", "Test 4-inch", sample)
                }
                .show()
        }
    }

    private fun executeDirectThermalPrint(widthMode: String, title: String, textContent: String, existingJobId: Long = -1L) {
        val isUsb = btPrinter.getPrinterTransport() == "usb"
        val hasTarget = if (isUsb) usbPrinter.getSavedKey().isNotBlank() else btPrinter.getSavedMac().isNotBlank()
        if (!hasTarget) {
            if (existingJobId <= 0L) printQueue.enqueue(widthMode, title, textContent)
            updatePrinterChipLabel()
            showBtPrinterPickerDialog {
                executeDirectThermalPrint(widthMode, title, textContent, existingJobId)
            }
            return
        }
        val jobId = if (existingJobId > 0L) existingJobId else printQueue.enqueue(widthMode, title, textContent)
        runOnUiThread {
            val tName = if (isUsb) "USB-OTG" else "Bluetooth"
            Toast.makeText(this, "Printing $widthMode via $tName...", Toast.LENGTH_SHORT).show()
        }
        val cb: (Boolean, String) -> Unit = { ok, msg ->
            if (ok) printQueue.markPrinted(jobId) else printQueue.markFailed(jobId, msg)
            runOnUiThread {
                updatePrinterChipLabel()
                if (!ok && (msg == "NO_PRINTER_SELECTED" || msg == "USB_PRINTER_NOT_CONNECTED")) {
                    showBtPrinterPickerDialog {
                        executeDirectThermalPrint(widthMode, title, textContent, jobId)
                    }
                } else if (!ok) {
                    AlertDialog.Builder(this)
                        .setTitle("Print Queued Locally")
                        .setMessage("$msg\n\nThis receipt is saved in the Print Queue so you can reprint with one tap.")
                        .setPositiveButton("Reprint Now") { _, _ ->
                            executeDirectThermalPrint(widthMode, title, textContent, jobId)
                        }
                        .setNegativeButton("Later", null)
                        .show()
                } else {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (isUsb) {
            usbPrinter.printThermalAsync(widthMode, textContent, cb)
        } else {
            btPrinter.printThermalAsync(widthMode, textContent, cb)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(0xFFF1F5F9.toInt())
        val ws = webView.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.databaseEnabled = true
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        ws.loadWithOverviewMode = true
        ws.useWideViewPort = true
        ws.builtInZoomControls = false
        ws.displayZoomControls = false
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.javaScriptCanOpenWindowsAutomatically = true
        ws.setSupportMultipleWindows(false)
        ws.userAgentString = "${ws.userAgentString} AMPS-SM-Android/3.7.5"

        val cookieMgr = CookieManager.getInstance()
        cookieMgr.setAcceptCookie(true)
        cookieMgr.setAcceptThirdPartyCookies(webView, false)

        webView.addJavascriptInterface(AndroidJsBridge(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            private fun mapWebPathToNativeTab(path: String): String? {
                return when {
                    path.startsWith("/dashboard") || path == "/" || path.startsWith("/home") -> "dashboard"
                    path.startsWith("/procurement") -> "purchase"
                    path.startsWith("/dairy-dispatch") -> "dispatch"
                    path.startsWith("/product-sales-report") -> "product_sales_report"
                    path.startsWith("/product-sales") -> "product_sales"
                    path.startsWith("/product-stock") -> "product_stock"
                    path.startsWith("/profit-loss") -> "profit_loss"
                    path.startsWith("/members") -> "members"
                    path.startsWith("/advances") -> "advances"
                    path.startsWith("/cattle-feed") -> "feed"
                    path.startsWith("/rate-chart") -> "rate_chart"
                    path.startsWith("/reports") -> "reports"
                    path.startsWith("/hw-diagnostics") -> "diag"
                    else -> null
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                val low = url.lowercase()
                if (low.startsWith("file:") || low.startsWith("content:") || low.startsWith("javascript:")) {
                    return true
                }
                if (url.startsWith("tel:") || url.startsWith("mailto:") || url.startsWith("whatsapp:")) {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                    return true
                }
                val uriPath = (request?.url?.path ?: "").lowercase()
                val query = (request?.url?.query ?: "").lowercase()
                // Allow ONLY Settings, Login/OTP/Logout, Print/Export, API, and Static assets inside WebView
                val isAllowedWeb = uriPath.startsWith("/settings") ||
                    uriPath.startsWith("/login") ||
                    uriPath.startsWith("/logout") ||
                    uriPath.startsWith("/api/") ||
                    uriPath.startsWith("/static/") ||
                    uriPath.startsWith("/demo/") ||
                    query.contains("print_size=") ||
                    query.contains("export=")
                if (!isAllowedWeb) {
                    val nativeTarget = mapWebPathToNativeTab(uriPath) ?: "dashboard"
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Web view is for Settings only — opening native screen", Toast.LENGTH_SHORT).show()
                        setNativeMode(true)
                        liveNavTabAction.value = (liveNavTabAction.value.first + 1) to nativeTarget
                    }
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                currentWebUrl = url ?: ""
                progressBar.visibility = View.VISIBLE
                errorOverlay.visibility = View.GONE
                showModuleLoader(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                currentWebUrl = url ?: currentWebUrl
                progressBar.visibility = View.GONE
                swipeRefresh.isRefreshing = false
                hideLoadersSmoothly()
                CookieManager.getInstance().flush()
                if (isAnySerialConnected("scale")) dispatchSerialStatusToWeb("scale", "connected:Active")
                if (isAnySerialConnected("analyser")) dispatchSerialStatusToWeb("analyser", "connected:Active")
                val p = try { Uri.parse(url ?: "").path?.lowercase().orEmpty() } catch (_: Exception) { "" }
                if (nativeOverlay.visibility != View.VISIBLE && p.isNotEmpty() &&
                    !p.startsWith("/settings") && !p.startsWith("/login") && !p.startsWith("/demo") && !p.contains("print")
                ) {
                    view?.loadUrl("${getBaseServerUrl()}/settings")
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    progressBar.visibility = View.GONE
                    swipeRefresh.isRefreshing = false
                    splashOverlay.visibility = View.GONE
                    moduleLoaderOverlay.visibility = View.GONE
                    errorText.text = "Unable to connect to ${getBaseServerUrl()}\n${error?.description ?: "Check internet connection."}"
                    errorOverlay.visibility = View.VISIBLE
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            // Professional Native Alert Dialog (NO website URL header)
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("AMPS-SM")
                    .setMessage(message ?: "")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            // Professional Native Confirm Dialog (NO website URL header)
            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Confirm Action")
                    .setMessage(message ?: "Are you sure?")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            // Professional Native Prompt Dialog (NO website URL header)
            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity).apply {
                    setText(defaultValue ?: "")
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("AMPS-SM")
                    .setMessage(message ?: "")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            // Professional Unsaved Changes Dialog (NO website URL header)
            override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Unsaved Changes")
                    .setMessage("You have unsaved data on this page. Do you want to leave without saving?")
                    .setPositiveButton("Leave Page") { _, _ -> result?.confirm() }
                    .setNegativeButton("Stay Here") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    val accepts = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }
                    if (!accepts.isNullOrEmpty()) {
                        putExtra(Intent.EXTRA_MIME_TYPES, accepts.toTypedArray())
                    }
                }

                val extraIntents = mutableListOf<Intent>()
                try {
                    val photoFile = File.createTempFile("amps_cam_", ".jpg", cacheDir)
                    cameraImageUri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "${packageName}.fileprovider",
                        photoFile
                    )
                    extraIntents.add(Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri)
                    })
                } catch (_: Exception) {}

                val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                    putExtra(Intent.EXTRA_INTENT, contentIntent)
                    putExtra(Intent.EXTRA_TITLE, "Select File or Capture Photo")
                    if (extraIntents.isNotEmpty()) {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
                    }
                }
                fileChooserLauncher.launch(chooser)
                return true
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val req = DownloadManager.Request(Uri.parse(url))
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrEmpty()) req.addRequestHeader("Cookie", cookies)
                req.addRequestHeader("User-Agent", userAgent)
                req.setTitle(fileName)
                req.setDescription("Downloading from AMPS-SM...")
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(req)
                Toast.makeText(this, "Downloading $fileName...", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showExitOrLogoutDialog(isLoginScreen: Boolean) {
        val builder = AlertDialog.Builder(this)
            .setTitle("AMPS-SM")
            .setMessage(
                if (isLoginScreen) "Do you want to exit AMPS-SM?"
                else "Do you want to exit the app or logout from your account?"
            )
            .setPositiveButton("Exit App") { _, _ -> finish() }
            .setNeutralButton("Stay", null)

        if (!isLoginScreen) {
            builder.setNegativeButton("Logout") { _, _ ->
                nativeVm.signOutLocal()
                val base = getBaseServerUrl()
                val js = """
                    (function(){
                      window.formDirty = false;
                      var m = document.querySelector('meta[name="csrf-token"]');
                      if (!m || !m.content) return "NO_CSRF";
                      var f = document.createElement('form');
                      f.method = 'POST';
                      f.action = '/logout';
                      f.style.display = 'none';
                      var i = document.createElement('input');
                      i.type = 'hidden'; i.name = 'csrf_token'; i.value = m.content;
                      f.appendChild(i);
                      document.body.appendChild(f);
                      f.submit();
                      return "SUBMITTED";
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js) { res ->
                    if (res == null || !res.contains("SUBMITTED")) {
                        CookieManager.getInstance().removeAllCookies {
                            CookieManager.getInstance().flush()
                            runOnUiThread { webView.loadUrl("$base/login") }
                        }
                    }
                }
            }
        }
        builder.show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::nativeHwBar.isInitialized && nativeHwBar.visibility == View.VISIBLE) {
                    nativeHwBar.visibility = View.GONE
                    btnLeftHwArrow.text = "›"
                    return
                }
                if (::nativeOverlay.isInitialized && nativeOverlay.visibility == View.VISIBLE) {
                    showExitOrLogoutDialog(isLoginScreen = !nativeVm.ui.value.isLoggedIn)
                    return
                }
                // Step 1: Close any open sidebar drawer, modal, or autocomplete dropdown first
                webView.evaluateJavascript("window.ampsHandleBackOverlay ? window.ampsHandleBackOverlay() : false") { res ->
                    if (res == "true") return@evaluateJavascript
                    val curUrl = (webView.url ?: "").lowercase()
                    val isLogin = curUrl.contains("/login")
                    val isRoot = curUrl.endsWith("/procurement") || isLogin
                    if (webView.canGoBack() && !isRoot) {
                        webView.goBack()
                    } else {
                        showExitOrLogoutDialog(isLogin)
                    }
                }
            }
        })
    }

    private fun printCurrentWebViewA4(jobTitle: String) {
        runOnUiThread {
            val printMgr = getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return@runOnUiThread
            val adapter = webView.createPrintDocumentAdapter(jobTitle.ifBlank { "AMPS-SM A4 Document" })
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            printMgr.print(jobTitle.ifBlank { "AMPS-SM Print" }, adapter, attrs)
        }
    }

    private fun printHtmlA4(jobTitle: String, htmlContent: String) {
        runOnUiThread {
            try {
                val wv = WebView(this)
                wv.settings.javaScriptEnabled = false
                wv.settings.allowFileAccess = false
                wv.settings.allowContentAccess = false
                wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                wv.settings.loadWithOverviewMode = true
                wv.settings.useWideViewPort = true
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        val pm = getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                        val safeTitle = jobTitle.ifBlank { "AMPS-SM A4 Report" }
                        val adapter = wv.createPrintDocumentAdapter(safeTitle)
                        val attrs = PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                            .build()
                        pm.print(safeTitle, adapter, attrs)
                    }
                }
                printWebView = wv
                wv.loadDataWithBaseURL(getBaseServerUrl(), htmlContent, "text/html", "UTF-8", null)
            } catch (e: Exception) {
                Toast.makeText(this, "PDF Print error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun tryAutoConnectDefaultHardware() {
        if (!prefs.getBoolean("native_hw_autoconnect", false)) return
        val _scB = MobileApiClient(this).getScaleBaudPref().takeIf { it > 0 } ?: 9600
        val _anB = MobileApiClient(this).getAnalyserBaud().takeIf { it > 0 } ?: 2400
        connectDefaultTargetForKind("scale", _scB)
        connectDefaultTargetForKind("analyser", _anB)
    }

    private fun connectDefaultTargetForKind(kind: String, baud: Int) {
        if (isAnySerialConnected(kind)) return
        val key = if (kind == "scale") "default_scale_target" else "default_analyser_target"
        val target = prefs.getString(key, "") ?: ""
        if (target.isBlank()) return
        try {
            when {
                target.startsWith("BT:") -> {
                    val mac = target.removePrefix("BT:").trim()
                    if (mac.isNotBlank()) btSerial.connect(kind, mac)
                }
                target.startsWith("USBID:") -> {
                    val id = target.removePrefix("USBID:").toIntOrNull()
                    val opt = if (id != null) usbSerial.listDevices().firstOrNull { it.deviceId == id } else null
                    if (opt != null) usbSerial.connect(kind, opt.driver, baud)
                }
            }
        } catch (_: Exception) {}
    }

    private fun showServerUrlDialog() {
        val input = EditText(this).apply {
            setText(getBaseServerUrl())
            hint = "https://aavin.smitpark.co.in"
        }
        AlertDialog.Builder(this)
            .setTitle("AMPS-SM Server URL")
            .setView(input)
            .setPositiveButton("Save & Connect") { _, _ ->
                val checked = UrlPolicy.validateServerUrl(input.text.toString())
                checked.fold(
                    onSuccess = { clean ->
                        prefs.edit().putString("server_url", clean).apply()
                        loadProcurementHome()
                    },
                    onFailure = { e ->
                        Toast.makeText(this, e.message ?: "Blocked: Valid HTTPS Server URL required.", Toast.LENGTH_LONG).show()
                    }
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1001)
        }
    }

    private fun setNativeMode(enabled: Boolean) {
        prefs.edit().putString("ui_mode", if (enabled) "native" else "web").apply()
        nativeOverlay.visibility = if (enabled) View.VISIBLE else View.GONE
        if (enabled) {
            splashOverlay.visibility = View.GONE
            moduleLoaderOverlay.visibility = View.GONE
            chipModeToggle.text = "⚙ Web Settings"
            chipModeToggle.setBackgroundColor(0xFF005344.toInt())
            chipModeToggle.setTextColor(0xFFFFFFFF.toInt())
        } else {
            chipModeToggle.text = "⚡ Native App"
            chipModeToggle.setBackgroundColor(0xFF08745A.toInt())
            chipModeToggle.setTextColor(0xFFFFFFFF.toInt())
        }
    }

    private fun setupNativeComposeOverlay() {
        val diagBridge = object : HardwareDiagActions {
            override fun getBluetoothStateText(): String {
                val ad = btSerial.getAdapter() ?: return "Unavailable"
                return try { if (ad.isEnabled) "ON (${btSerial.listPairedDevices().size} paired)" else "OFF" } catch (_: Exception) { "ON (permission needed)" }
            }
            override fun getPermissionsSummary(): String {
                val chk = { p: String -> ContextCompat.checkSelfPermission(this@MainActivity, p) == PackageManager.PERMISSION_GRANTED }
                val parts = mutableListOf<String>()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    parts.add("BT_CONN=${if (chk(Manifest.permission.BLUETOOTH_CONNECT)) "OK" else "NO"}")
                    parts.add("BT_SCAN=${if (chk(Manifest.permission.BLUETOOTH_SCAN)) "OK" else "NO"}")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    parts.add("NOTIF=${if (chk(Manifest.permission.POST_NOTIFICATIONS)) "OK" else "NO"}")
                }
                parts.add("CAM=${if (chk(Manifest.permission.CAMERA)) "OK" else "NO"}")
                return parts.joinToString(", ")
            }
            override fun listPairedBt(): List<BtDeviceRow> = btSerial.listPairedDevices().map { BtDeviceRow(it.name ?: "BT Device", it.address ?: "") }
            override fun listUsbDevices(): List<UsbDeviceRow> = usbSerial.listDevices().map { UsbDeviceRow(it.deviceId, it.label) }
            override fun connectBt(kind: String, mac: String) { disconnectAllForKind(kind); btSerial.connect(kind, mac) }
            override fun connectUsb(kind: String, deviceId: Int, baud: Int) {
                val opt = usbSerial.listDevices().firstOrNull { it.deviceId == deviceId } ?: return
                disconnectAllForKind(kind)
                usbSerial.connect(kind, opt.driver, baud)
            }
            override fun disconnectKind(kind: String) { disconnectAllForKind(kind) }
            override fun sendRawCommand(kind: String, cmd: String): Boolean = when {
                usbSerial.isConnected(kind) -> usbSerial.send(kind, cmd)
                btSerial.isConnected(kind) -> btSerial.send(kind, cmd)
                else -> false
            }
            override fun savePrinter(mac: String, name: String) {
                btPrinter.savePrinter(mac, name)
                runOnUiThread { updatePrinterChipLabel() }
            }
            override fun getSavedPrinterName(): String = btPrinter.getSavedName()
            override fun getPrintMode(): String = btPrinter.getPrintMode()
            override fun setPrintMode(mode: String) { btPrinter.setPrintMode(mode) }
            override fun testPrint(width: String) {
                val sample = "AAVIN MILK_VRPD-19\n--------------------------------\nDIAG TEST ($width)\nQTY : 2.400    FAT : 4.5\nRATE: 39.05    SNF : 8.5\nCLR : 28.0     WTR : 0.0%\n--------------------------------\nNET TOTAL : Rs.93.72"
                executeDirectThermalPrint(width, "Diag Test $width", sample)
            }
            override fun getPendingPrintJobsJson(): String = printQueue.getPendingJson()
            override fun reprintNext() {
                val next = printQueue.getPendingOrFailed(1).firstOrNull() ?: return
                executeDirectThermalPrint(next.widthMode, next.title, next.textContent, next.id)
            }
            override fun clearPrintQueue() {
                printQueue.clearPending()
                runOnUiThread { updatePrinterChipLabel() }
            }
            override fun isKindConnected(kind: String): Boolean = isAnySerialConnected(kind)
            override fun getDefaultScaleTarget(): String = prefs.getString("default_scale_target", "") ?: ""
            override fun getDefaultScaleLabel(): String = prefs.getString("default_scale_label", "") ?: ""
            override fun setDefaultScale(target: String, label: String) {
                prefs.edit().putString("default_scale_target", target).putString("default_scale_label", label).apply()
            }
            override fun getDefaultAnalyserTarget(): String = prefs.getString("default_analyser_target", "") ?: ""
            override fun getDefaultAnalyserLabel(): String = prefs.getString("default_analyser_label", "") ?: ""
            override fun setDefaultAnalyser(target: String, label: String) {
                prefs.edit().putString("default_analyser_target", target).putString("default_analyser_label", label).apply()
            }
            override fun getAutoConnectHw(): Boolean = prefs.getBoolean("native_hw_autoconnect", false)
            override fun setAutoConnectHw(enabled: Boolean) {
                prefs.edit().putBoolean("native_hw_autoconnect", enabled).apply()
            }
            override fun connectDefaultHardware() {
                val _scB = MobileApiClient(this@MainActivity).getScaleBaudPref().takeIf { it > 0 } ?: 9600
                val _anB = MobileApiClient(this@MainActivity).getAnalyserBaud().takeIf { it > 0 } ?: 2400
                connectDefaultTargetForKind("scale", _scB)
                connectDefaultTargetForKind("analyser", _anB)
            }
            override fun getPrinterTransport(): String = btPrinter.getPrinterTransport()
            override fun listUsbPrinters(): List<UsbPrinterRow> = usbPrinter.listUsbPrinters().map {
                UsbPrinterRow(it.key, it.name, it.isNativePrinterClass)
            }
            override fun saveUsbPrinter(key: String, paperWidth: String, baud: Int) {
                val opt = usbPrinter.listUsbPrinters().firstOrNull { it.key == key } ?: return
                usbPrinter.saveUsbPrinter(opt, paperWidth, baud)
                runOnUiThread { updatePrinterChipLabel() }
            }
            override fun getSavedUsbPrinterName(): String = usbPrinter.getSavedName()
            override fun getSavedUsbPrinterWidth(): String = usbPrinter.getSavedPaperWidth()
            override fun getSavedUsbPrinterBaud(): Int = usbPrinter.getSavedBaud()
            override fun clearUsbPrinter() {
                usbPrinter.clearSavedUsbPrinter()
                runOnUiThread { updatePrinterChipLabel() }
            }
            override fun getDefaultPaperWidth(): String = btPrinter.getDefaultPaperWidth()
            override fun setDefaultPaperWidth(width: String) { btPrinter.setDefaultPaperWidth(width) }
            override fun get4InchDotWidth(): Int = btPrinter.get4InchDotWidth()
            override fun set4InchDotWidth(dots: Int) { btPrinter.set4InchDotWidth(dots) }
            override fun getAutoCutEnabled(): Boolean = btPrinter.getAutoCutEnabled()
            override fun setAutoCutEnabled(enabled: Boolean) { btPrinter.setAutoCutEnabled(enabled) }
            override fun getLeadInFeedDots(): Int = btPrinter.getLeadInFeedDots()
            override fun setLeadInFeedDots(dots: Int) { btPrinter.setLeadInFeedDots(dots) }
            override fun getFontScale2Inch(): Int = btPrinter.getFontScale2Inch()
            override fun setFontScale2Inch(pct: Int) { btPrinter.setFontScale2Inch(pct) }
            override fun getFontScale4Inch(): Int = btPrinter.getFontScale4Inch()
            override fun setFontScale4Inch(pct: Int) { btPrinter.setFontScale4Inch(pct) }
        }

        nativeOverlay.setContent {
            NativeFieldHubScreen(
                vm = nativeVm,
                diagActions = diagBridge,
                resumeTick = liveResumeTick.intValue,
                notifAction = liveNotifAction.value,
                onForceNativeForUpdate = { runOnUiThread { setNativeMode(true) } },
                onRequestExitDialog = { runOnUiThread { showExitOrLogoutDialog(isLoginScreen = !nativeVm.ui.value.isLoggedIn) } },
                navTabAction = liveNavTabAction.value,
                onOpenWebView = {
                    setNativeMode(false)
                    webView.loadUrl("${getBaseServerUrl()}/settings")
                },
                onOpenWebLogin = {
                    setNativeMode(false)
                    webView.loadUrl("${getBaseServerUrl()}/settings")
                },
                onRequestBiometric = { showBiometricUnlock() },
                onPrintReceipt = { w, title, text -> executeDirectThermalPrint(w, title, text) },
                onPrintHtmlA4 = { title, html -> printHtmlA4(title, html) },
                onExportBackup = {
                    nativeVm.exportOfflineBackupJson { path ->
                        runOnUiThread {
                            Toast.makeText(this, if (path.startsWith("ERROR:")) path else "Exported: $path", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )
        }
    }

    private fun showBiometricUnlock() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (nativeVm.ui.value.isLoggedIn) runOnUiThread { nativeVm.unlockAfterBiometric() }
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock AMPS-SM Counter")
            .setSubtitle("Authenticate to access Milk Purchase")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastTouchTrackMs >= 1000L) {
            lastTouchTrackMs = now
            nativeVm.recordActivity()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun handleNotificationIntent(inIntent: Intent?) {
        val act = inIntent?.getStringExtra("open_action")?.trim().orEmpty()
        if (act == "open_update" || act == "open_alerts") {
            inIntent?.removeExtra("open_action")
            setNativeMode(true)
            liveNotifAction.value = (liveNotifAction.value.first + 1) to act
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        nativeVm.syncAutoShiftIfNeeded(force = false)
        liveResumeTick.intValue += 1
        handleNotificationIntent(intent)
    }

    override fun onDestroy() {
        HardwareBridgeService.stop(this)
        usbSerial.unregister()
        usbPrinter.unregister()
        btSerial.disconnectAll()
        printWebView?.destroy()
        printWebView = null
        super.onDestroy()
    }

    private fun isTrustedWebOrigin(): Boolean {
        return UrlPolicy.isTrustedOrigin(currentWebUrl, getBaseServerUrl())
    }

    private fun checkForAppUpdateAsync() {
        Thread {
            try {
                val url = URL("${getBaseServerUrl()}/api/mobile/company-info")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 8000
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val j = JSONObject(body)
                    val latestCode = j.optInt("android_latest_code", BuildConfig.VERSION_CODE)
                    val latestName = j.optString("android_latest_version", BuildConfig.VERSION_NAME)
                    val apkUrl = j.optString("android_apk_url", "").trim()
                    val apkSha256 = j.optString("android_apk_sha256", "").trim().lowercase()
                    if (latestCode > BuildConfig.VERSION_CODE) {
                        val urlOk = UrlPolicy.isAllowedApkUrl(apkUrl)
                        val hasSha = UrlPolicy.isSafeSha256Hex(apkSha256)
                        runOnUiThread {
                            val note = when {
                                urlOk && hasSha -> "\nSHA-256 checksum verification will run before install."
                                urlOk -> "\nNo SHA-256 checksum published (Android still checks matching signing certificate on upgrade)."
                                apkUrl.isNotBlank() -> "\nUpdate URL blocked by domain/HTTPS policy."
                                else -> ""
                            }
                            val b = AlertDialog.Builder(this)
                                .setTitle("Update Available (v$latestName)")
                                .setMessage("A newer version of AMPS-SM is available (installed v${BuildConfig.VERSION_NAME}, latest v$latestName).$note")
                                .setNegativeButton("Later", null)
                            if (urlOk && hasSha) {
                                b.setPositiveButton("Verify & Install") { _, _ ->
                                    downloadVerifyAndInstallApk(apkUrl, apkSha256, latestName)
                                }
                            } else if (urlOk) {
                                b.setPositiveButton("Download") { _, _ ->
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) } catch (_: Exception) {}
                                }
                            } else {
                                b.setPositiveButton("OK", null)
                            }
                            b.show()
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {}
        }.start()
    }

    private fun downloadVerifyAndInstallApk(apkUrl: String, expectedSha256Hex: String, versionName: String) {
        Toast.makeText(this, "Downloading & verifying v$versionName...", Toast.LENGTH_LONG).show()
        Thread {
            val outDir = File(cacheDir, "updates").apply { mkdirs() }
            val outFile = File(outDir, "AMPS_SM_v${versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")}.apk")
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 12_000
                    readTimeout = 60_000
                }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Download HTTP ${conn.responseCode}")
                }
                val finalUrl = conn.url?.toString() ?: apkUrl
                if (!UrlPolicy.isAllowedApkUrl(finalUrl)) {
                    throw SecurityException("Redirect blocked: untrusted download host")
                }
                val md = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L
                val maxBytes = 120L * 1024L * 1024L
                conn.inputStream.use { inp ->
                    FileOutputStream(outFile).use { fos ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val r = inp.read(buf)
                            if (r <= 0) break
                            totalBytes += r
                            if (totalBytes > maxBytes) {
                                throw SecurityException("APK exceeded max allowed size")
                            }
                            md.update(buf, 0, r)
                            fos.write(buf, 0, r)
                        }
                    }
                }
                val actualHex = md.digest().joinToString("") { "%02x".format(it) }
                val match = MessageDigest.isEqual(
                    actualHex.toByteArray(Charsets.UTF_8),
                    expectedSha256Hex.lowercase().toByteArray(Charsets.UTF_8)
                )
                if (!match) {
                    outFile.delete()
                    runOnUiThread {
                        AlertDialog.Builder(this)
                            .setTitle("Update Rejected (Checksum Mismatch)")
                            .setMessage("The downloaded APK did not match the server SHA-256 checksum and was deleted for safety.")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                    return@Thread
                }
                val apkUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", outFile)
                runOnUiThread {
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(apkUri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        startActivity(installIntent)
                    } catch (e: Exception) {
                        Toast.makeText(this, "Installer launch failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                outFile.delete()
                runOnUiThread {
                    Toast.makeText(this, "Update verification failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    inner class AndroidJsBridge {
        @JavascriptInterface
        fun openSerialPicker(kind: String, baudRate: Int) {
            if (!isTrustedWebOrigin()) return
            showNativeSerialPicker(kind, if (baudRate > 0) baudRate else 9600)
        }

        @JavascriptInterface
        fun disconnectSerial(kind: String) {
            if (!isTrustedWebOrigin()) return
            disconnectAllForKind(kind)
        }

        @JavascriptInterface
        fun sendSerial(kind: String, data: String): Boolean {
            if (!isTrustedWebOrigin()) return false
            return when {
                usbSerial.isConnected(kind) -> usbSerial.send(kind, data)
                btSerial.isConnected(kind) -> btSerial.send(kind, data)
                else -> false
            }
        }

        @JavascriptInterface
        fun isSerialConnected(kind: String): Boolean = isAnySerialConnected(kind)

        @JavascriptInterface
        fun listUsbSerialDevices(): String {
            val arr = JSONArray()
            for (d in usbSerial.listDevices()) {
                arr.put(JSONObject().apply {
                    put("deviceId", d.deviceId)
                    put("label", d.label)
                })
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun btListPaired(): String = btSerial.listPairedDevicesJson()

        @JavascriptInterface
        fun openBtPrinterPicker() {
            if (!isTrustedWebOrigin()) return
            showBtPrinterPickerDialog(null)
        }

        @JavascriptInterface
        fun getBtPrinterInfo(): String = JSONObject().apply {
            put("mac", btPrinter.getSavedMac())
            put("name", btPrinter.getSavedName())
        }.toString()

        @JavascriptInterface
        fun setBtPrintMode(mode: String) {
            btPrinter.setPrintMode(mode)
        }

        @JavascriptInterface
        fun getBtPrintMode(): String = btPrinter.getPrintMode()

        @JavascriptInterface
        fun printThermal(widthMode: String, title: String, textContent: String) {
            if (!isTrustedWebOrigin()) return
            executeDirectThermalPrint(widthMode, title, textContent)
        }

        @JavascriptInterface
        fun printPage(title: String) {
            printCurrentWebViewA4(title)
        }

        @JavascriptInterface
        fun showToast(msg: String) {
            runOnUiThread { Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show() }
        }

        @JavascriptInterface
        fun openServerSettings() {
            runOnUiThread { showServerUrlDialog() }
        }

        @JavascriptInterface
        fun getPendingPrintQueueJson(): String = if (isTrustedWebOrigin()) printQueue.getPendingJson() else "[]"

        @JavascriptInterface
        fun reprintNextPendingJob() {
            if (!isTrustedWebOrigin()) return
            val next = printQueue.getPendingOrFailed(1).firstOrNull() ?: return
            executeDirectThermalPrint(next.widthMode, next.title, next.textContent, next.id)
        }

        @JavascriptInterface
        fun openNativeProcurement() {
            if (!isTrustedWebOrigin()) return
            runOnUiThread { setNativeMode(true) }
        }

        @JavascriptInterface
        fun getAppInfo(): String = JSONObject().apply {
            put("app", "AMPS-SM")
            put("subtitle", "Automated Milk Procurement System")
            put("version", BuildConfig.VERSION_NAME)
            put("server", getBaseServerUrl())
        }.toString()
    }
}
