package com.smitpark.ampssm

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
import com.smitpark.ampssm.ui.BtDeviceRow
import com.smitpark.ampssm.ui.HardwareDiagActions
import com.smitpark.ampssm.ui.UsbDeviceRow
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
    private lateinit var chipModeToggle: TextView
    private lateinit var chipScale: TextView
    private lateinit var chipAnalyser: TextView
    private lateinit var chipBtPrinter: TextView

    private lateinit var usbSerial: UsbSerialBridgeManager
    private lateinit var btSerial: BluetoothSppManager
    private lateinit var btPrinter: BluetoothThermalPrinter
    private lateinit var printQueue: PrintQueueManager
    private lateinit var nativeOverlay: ComposeView
    private var printWebView: WebView? = null
    private val nativeVm: NativeProcurementViewModel by viewModels()
    @Volatile private var currentWebUrl: String = ""
    private var lastTouchTrackMs: Long = 0L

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
        chipModeToggle = findViewById(R.id.chipModeToggle)
        chipScale = findViewById(R.id.chipScale)
        chipAnalyser = findViewById(R.id.chipAnalyser)
        chipBtPrinter = findViewById(R.id.chipBtPrinter)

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

        btPrinter = BluetoothThermalPrinter(this)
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
            setNativeMode(!currentlyNative)
        }
        val startNative = (prefs.getString("ui_mode", "native") != "web")
        setNativeMode(startNative)

        chipScale.setOnClickListener {
            if (isAnySerialConnected("scale")) {
                disconnectAllForKind("scale")
            } else {
                showNativeSerialPicker("scale", 9600)
            }
        }
        chipAnalyser.setOnClickListener {
            if (isAnySerialConnected("analyser")) {
                disconnectAllForKind("analyser")
            } else {
                showNativeSerialPicker("analyser", 2400)
            }
        }
        chipBtPrinter.setOnClickListener {
            showBtPrinterPickerDialog(null)
        }
        updatePrinterChipLabel()

        requestRuntimePermissions()
        setupWebView()
        setupBackNavigation()
        checkForAppUpdateAsync()

        swipeRefresh.setColorSchemeColors(0xFF0F766E.toInt(), 0xFF0F2942.toInt())
        swipeRefresh.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }
        swipeRefresh.setOnRefreshListener { webView.reload() }
        loadProcurementHome()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            tryAutoConnectDefaultHardware()
        }, 1500L)
    }

    private fun getBaseServerUrl(): String {
        return (prefs.getString("server_url", BuildConfig.DEFAULT_SERVER_URL)
            ?: BuildConfig.DEFAULT_SERVER_URL).trim().trimEnd('/')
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
                    else -> "⚖️ Scale"
                }
                chipScale.setBackgroundColor(when {
                    isConn -> 0xFF16A34A.toInt()
                    isReconn -> 0xFFD97706.toInt()
                    else -> 0xFF1E3A5F.toInt()
                })
            } else if (kind == "analyser") {
                chipAnalyser.text = when {
                    isConn -> "🟢 Analyser"
                    isReconn -> "🟡 Analyser…"
                    else -> "🧪 Analyser"
                }
                chipAnalyser.setBackgroundColor(when {
                    isConn -> 0xFF16A34A.toInt()
                    isReconn -> 0xFFD97706.toInt()
                    else -> 0xFF0F766E.toInt()
                })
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
        val pName = btPrinter.getSavedName()
        val qCnt = if (::printQueue.isInitialized) printQueue.getPendingCount() else 0
        val suffix = if (qCnt > 0) " ($qCnt)" else ""
        chipBtPrinter.text = if (pName.isNotBlank()) "🖨️ ${pName.take(10)}$suffix" else "🖨️ BT Printer$suffix"
        chipBtPrinter.setBackgroundColor(
            when {
                qCnt > 0 -> 0xFFB45309.toInt()
                pName.isNotBlank() -> 0xFF0369A1.toInt()
                else -> 0xFF334155.toInt()
            }
        )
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
            if (paired.isEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("No Paired Bluetooth Printers")
                    .setMessage("Pair your 2-inch (58mm) or 4-inch (80mm) Bluetooth thermal printer in Android Bluetooth Settings first, then tap BT Printer again.")
                    .setPositiveButton("OK", null)
                    .show()
                return@runOnUiThread
            }
            val currentMac = btPrinter.getSavedMac()
            val items = paired.map { d ->
                val mark = if (d.address == currentMac) "✓ " else ""
                "$mark${d.name ?: "BT Printer"} (${d.address})"
            }.toTypedArray()

            val modeName = when (btPrinter.getPrintMode()) {
                "text" -> "Plain Text (Simulator)"
                "raster" -> "Crisp Sans-Serif Image"
                else -> "Auto Crisp (Tamil + 2-Col)"
            }
            AlertDialog.Builder(this)
                .setTitle("BT Printer · Mode: $modeName")
                .setItems(items) { _, idx ->
                    val chosen = paired[idx]
                    btPrinter.savePrinter(chosen.address, chosen.name ?: "BT Printer")
                    updatePrinterChipLabel()
                    Toast.makeText(this, "BT Printer saved: ${chosen.name}", Toast.LENGTH_SHORT).show()
                    onPickedThenRun?.invoke()
                }
                .setNeutralButton("Print Mode") { _, _ ->
                    val modes = arrayOf(
                        "Auto Crisp Sans-Serif (Real Printers + Tamil)",
                        "Always Crisp Image (GS v 0 Raster)",
                        "Plain Text ESC/POS (Simulator / Fast English)"
                    )
                    val modeKeys = arrayOf("auto", "raster", "text")
                    val curIdx = modeKeys.indexOf(btPrinter.getPrintMode()).coerceAtLeast(0)
                    AlertDialog.Builder(this)
                        .setTitle("Select Thermal Print Mode")
                        .setSingleChoiceItems(modes, curIdx) { d, which ->
                            btPrinter.setPrintMode(modeKeys[which])
                            Toast.makeText(this, "Print Mode: ${modeKeys[which].uppercase()}", Toast.LENGTH_SHORT).show()
                            d.dismiss()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
                .setPositiveButton("Test 2-inch") { _, _ ->
                    if (btPrinter.getSavedMac().isBlank()) {
                        Toast.makeText(this, "Select a printer from the list first", Toast.LENGTH_SHORT).show()
                    } else {
                        val sample = "AAVIN MILK_VRPD-19\n--------------------------------\nBILL: TEST/001         SHIFT: AM\nDATE : 22-12-2026 08:30 AM\n258  M. SUBALAKSHMI\n--------------------------------\nQTY : 2.400            FAT : 4.3\nRATE : 39.05           SNF : 8.0\n--------------------------------\nNET TOTAL : 93.72\n--------------------------------\nCAN:1 (Auto/Auto)   -by Operator"
                        btPrinter.printThermalAsync("2inch", sample) { _, msg ->
                            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun executeDirectThermalPrint(widthMode: String, title: String, textContent: String, existingJobId: Long = -1L) {
        if (btPrinter.getSavedMac().isBlank()) {
            if (existingJobId <= 0L) printQueue.enqueue(widthMode, title, textContent)
            updatePrinterChipLabel()
            showBtPrinterPickerDialog {
                executeDirectThermalPrint(widthMode, title, textContent, existingJobId)
            }
            return
        }
        val jobId = if (existingJobId > 0L) existingJobId else printQueue.enqueue(widthMode, title, textContent)
        runOnUiThread {
            Toast.makeText(this, "Printing $widthMode via Bluetooth...", Toast.LENGTH_SHORT).show()
        }
        btPrinter.printThermalAsync(widthMode, textContent) { ok, msg ->
            if (ok) {
                printQueue.markPrinted(jobId)
            } else {
                printQueue.markFailed(jobId, msg)
            }
            runOnUiThread {
                updatePrinterChipLabel()
                if (!ok && msg == "NO_PRINTER_SELECTED") {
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
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(0xFFF1F5F9.toInt())
        val ws = webView.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.databaseEnabled = true
        ws.allowFileAccess = true
        ws.allowContentAccess = true
        ws.loadWithOverviewMode = true
        ws.useWideViewPort = true
        ws.builtInZoomControls = false
        ws.displayZoomControls = false
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        ws.javaScriptCanOpenWindowsAutomatically = true
        ws.setSupportMultipleWindows(false)
        ws.userAgentString = "${ws.userAgentString} AMPS-SM-Android/3.5.1"

        val cookieMgr = CookieManager.getInstance()
        cookieMgr.setAcceptCookie(true)
        cookieMgr.setAcceptThirdPartyCookies(webView, true)

        webView.addJavascriptInterface(AndroidJsBridge(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                val base = getBaseServerUrl()
                if (url == base || url == "$base/" || url == "$base/home") {
                    view?.loadUrl("$base/procurement")
                    return true
                }
                if (url.startsWith("tel:") || url.startsWith("mailto:") || url.startsWith("whatsapp:")) {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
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
                webView.evaluateJavascript("window.formDirty = false;", null)
                webView.loadUrl("${getBaseServerUrl()}/logout")
            }
        }
        builder.show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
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
        connectDefaultTargetForKind("scale", 9600)
        connectDefaultTargetForKind("analyser", 2400)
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
                val newUrl = input.text.toString().trim().trimEnd('/')
                if (newUrl.startsWith("http")) {
                    prefs.edit().putString("server_url", newUrl).apply()
                    loadProcurementHome()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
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
            chipModeToggle.text = "🌐 Web ERP"
            chipModeToggle.setBackgroundColor(0xFF4F46E5.toInt())
        } else {
            chipModeToggle.text = "⚡ Native"
            chipModeToggle.setBackgroundColor(0xFF0D9488.toInt())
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
                connectDefaultTargetForKind("scale", 9600)
                connectDefaultTargetForKind("analyser", 2400)
            }
        }

        nativeOverlay.setContent {
            NativeFieldHubScreen(
                vm = nativeVm,
                diagActions = diagBridge,
                onOpenWebView = { setNativeMode(false) },
                onOpenWebLogin = {
                    setNativeMode(false)
                    webView.loadUrl("${getBaseServerUrl()}/login")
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

    override fun onDestroy() {
        HardwareBridgeService.stop(this)
        usbSerial.unregister()
        btSerial.disconnectAll()
        printWebView?.destroy()
        printWebView = null
        super.onDestroy()
    }

    private fun isTrustedWebOrigin(): Boolean {
        val cur = currentWebUrl.trim()
        if (cur.isEmpty()) return false
        val baseHost = try { Uri.parse(getBaseServerUrl()).host?.lowercase() } catch (_: Exception) { null }
        val curHost = try { Uri.parse(cur).host?.lowercase() } catch (_: Exception) { null }
        return !baseHost.isNullOrEmpty() && baseHost == curHost
    }

    private fun checkForAppUpdateAsync() {
        Thread {
            try {
                val url = URL("${getBaseServerUrl()}/api/mobile/company-info")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val j = JSONObject(body)
                    val latestCode = j.optInt("android_latest_code", BuildConfig.VERSION_CODE)
                    val latestName = j.optString("android_latest_version", BuildConfig.VERSION_NAME)
                    val apkUrl = j.optString("android_apk_url", "")
                    if (latestCode > BuildConfig.VERSION_CODE) {
                        runOnUiThread {
                            val b = AlertDialog.Builder(this)
                                .setTitle("Update Available (v$latestName)")
                                .setMessage("A newer version of AMPS-SM is available (installed v${BuildConfig.VERSION_NAME}, latest v$latestName).")
                                .setNegativeButton("Later", null)
                            if (apkUrl.startsWith("https://")) {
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
