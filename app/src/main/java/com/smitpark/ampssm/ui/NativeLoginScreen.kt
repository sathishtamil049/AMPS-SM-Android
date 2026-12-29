package com.smitpark.ampssm.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.smitpark.ampssm.BuildConfig
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.smitpark.ampssm.R
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import java.util.Locale

@Composable
fun NativeLoginScreen(
    ui: NativeProcUiState,
    onLogin: (String, String, String) -> Unit,
    onVerifyOtp: (String) -> Unit,
    onCancelOtp: () -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onOpenWebView: () -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }

    var screenMode by remember { mutableStateOf("login") } // login | demo_form | demo_verify | demo_done
    var loginTab by remember { mutableStateOf("staff") } // staff | producer
    var socCode by remember { mutableStateOf(api.getSocietyCode()) }
    var uname by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }
    var otpCh by remember { mutableStateOf("both") }
    var loginOtpEnabled by remember { mutableStateOf(false) }
    var socOtpEnabled by remember { mutableStateOf(false) }
    var demoOtpEnabled by remember { mutableStateOf(false) }
    var memberOtpEnabled by remember { mutableStateOf(false) }
    var showGuideModal by remember { mutableStateOf(!api.hasSeenOnboardingGuide()) }
    var guideStep by remember { mutableStateOf(0) }
    LaunchedEffect(ui.serverUrl) {
        api.fetchCompanyInfo().onSuccess { j ->
            val anyOtp = j.optBoolean("login_otp_enabled", false)
            loginOtpEnabled = anyOtp
            socOtpEnabled = if (j.has("login_otp_society_enabled")) j.optBoolean("login_otp_society_enabled", false) else anyOtp
            demoOtpEnabled = if (j.has("login_otp_demo_enabled")) j.optBoolean("login_otp_demo_enabled", false) else anyOtp
            memberOtpEnabled = j.optBoolean("login_otp_member_enabled", false)
        }
    }
    var showServerDlg by remember { mutableStateOf(false) }

    var dName by remember { mutableStateOf("") }
    var dSociety by remember { mutableStateOf("") }
    var dMobile by remember { mutableStateOf("") }
    var dEmail by remember { mutableStateOf("") }
    var dAddress by remember { mutableStateOf("") }
    var dToken by remember { mutableStateOf("") }
    var dOtp by remember { mutableStateOf("") }
    var dEmailVerified by remember { mutableStateOf(false) }
    var dMobileVerified by remember { mutableStateOf(false) }
    var dBusy by remember { mutableStateOf(false) }
    var dMsg by remember { mutableStateOf("") }
    var dIsErr by remember { mutableStateOf(false) }
    var dUser by remember { mutableStateOf("") }
    var dPass by remember { mutableStateOf("") }
    var dExpires by remember { mutableStateOf("") }

    val pwdFocus = remember { FocusRequester() }
    val dSocFocus = remember { FocusRequester() }
    val dMobFocus = remember { FocusRequester() }
    val dEmailFocus = remember { FocusRequester() }
    val dAddrFocus = remember { FocusRequester() }

    if (showGuideModal) {
        val steps = listOf(
            "Step 1 · Demo vs Real ERP" to "Use 7-Day Demo for a preloaded sandbox with sample producers & rates, or sign in with your Society Admin/Operator account for live records.",
            "Step 2 · OTP & Security" to "When Login OTP is enabled in ERP Settings, enter your 6-digit Email/WhatsApp OTP after password verification; otherwise sign in directly.",
            "Step 3 · OTG, Scale & Printer" to "Connect RS232/USB scales, milk analyzers, and Bluetooth thermal printers in Diagnostics, and check for server APK updates anytime."
        )
        val cur = steps[guideStep.coerceIn(0, steps.lastIndex)]
        AlertDialog(
            onDismissRequest = { api.setOnboardingGuideSeen(true); showGuideModal = false },
            containerColor = Color.White,
            title = { Text(cur.first, fontWeight = FontWeight.Bold, color = AmpsInk) },
            text = { Text(cur.second, fontSize = 13.5.sp, color = AmpsMuted) },
            confirmButton = {
                Button(onClick = {
                    if (guideStep < steps.lastIndex) guideStep += 1
                    else { api.setOnboardingGuideSeen(true); showGuideModal = false }
                }) { Text(if (guideStep < steps.lastIndex) "Next" else "Get Started") }
            },
            dismissButton = {
                TextButton(onClick = { api.setOnboardingGuideSeen(true); showGuideModal = false }) { Text("Skip") }
            }
        )
    }

    if (showServerDlg) {
        var urlDraft by remember(ui.serverUrl) { mutableStateOf(ui.serverUrl) }
        AlertDialog(
            onDismissRequest = { showServerDlg = false },
            containerColor = Color.White,
            title = { Text("ERP Server URL", fontWeight = FontWeight.Bold, color = AmpsNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your society ERP domain or subdomain (e.g. https://milkpro.smitpark.co.in). Both Native API & Web Settings will connect here.",
                        fontSize = 11.5.sp,
                        color = AmpsMuted
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("HTTPS Server URL") },
                        placeholder = { Text("https://milkpro.smitpark.co.in") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        hideKeypad()
                        onUpdateServerUrl(urlDraft.trim())
                        showServerDlg = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen)
                ) { Text("Save & Connect") }
            },
            dismissButton = { TextButton(onClick = { showServerDlg = false }) { Text("Cancel") } }
        )
    }

    val busyLabel = when {
        ui.isBusy && ui.pendingOtpToken.isNotBlank() -> "Verifying Login OTP..."
        ui.isBusy -> "Signing in..."
        dBusy && screenMode == "demo_form" -> "Sending verification link & OTP..."
        dBusy && screenMode == "demo_verify" -> "Checking demo verification..."
        else -> null
    }
    AmpsBlockingLoader(busyLabel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmpsBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(215.dp)
                .background(
                    Brush.verticalGradient(listOf(AmpsDairyGreenDark, AmpsDairyGreen)),
                    shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val logoScale = remember { Animatable(0.85f) }
            LaunchedEffect(Unit) { logoScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .scale(logoScale.value)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(7.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_brand_logo),
                    contentDescription = "AMPS-SM Logo",
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("AMPS-SM Dairy ERP", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text("Milk Procurement & Society Mobile · v${BuildConfig.VERSION_NAME}", color = AmpsMint, fontSize = 11.5.sp)
            Spacer(Modifier.height(8.dp))
            val hostDisp = remember(ui.serverUrl) {
                ui.serverUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                    .clickable { showServerDlg = true }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("🌐 $hostDisp", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Change", color = AmpsDairyGold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(14.dp))

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = screenMode,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { it / 10 }) togetherWith
                            (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -it / 10 })
                    },
                    label = "loginMode"
                ) { modeKey ->
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (modeKey) {
                        "demo_form" -> {
                            Text("Request 7-Day Live Demo", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            Text("Verify both Email link and WhatsApp OTP to unlock a 7-day isolated sandbox.", fontSize = 12.sp, color = AmpsMuted)

                            OutlinedTextField(
                                value = dName, onValueChange = { dName = it },
                                label = { Text("Full Name *") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { dSocFocus.requestFocus() }),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = dSociety, onValueChange = { dSociety = it },
                                label = { Text("Society Name *") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { dMobFocus.requestFocus() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(dSocFocus)
                            )
                            OutlinedTextField(
                                value = dMobile, onValueChange = { dMobile = it.filter { ch -> ch.isDigit() || ch == '+' }.take(14) },
                                label = { Text("WhatsApp Mobile *") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { dEmailFocus.requestFocus() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(dMobFocus)
                            )
                            OutlinedTextField(
                                value = dEmail, onValueChange = { dEmail = it },
                                label = { Text("Email Address *") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { dAddrFocus.requestFocus() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(dEmailFocus)
                            )
                            OutlinedTextField(
                                value = dAddress, onValueChange = { dAddress = it },
                                label = { Text("Address (Village, Dist, PIN) *") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { hideKeypad() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(dAddrFocus)
                            )

                            Button(
                                onClick = {
                                    hideKeypad(); dBusy = true; dMsg = ""; dIsErr = false
                                    scope.launch {
                                        api.demoRegister(dName, dSociety, dMobile, dEmail, dAddress).fold(
                                            onSuccess = { j ->
                                                dBusy = false
                                                dToken = j.optString("demo_reg_token", "")
                                                dEmailVerified = j.optBoolean("email_verified", false)
                                                dMobileVerified = j.optBoolean("mobile_verified", false)
                                                dMsg = j.optString("message", "Verification link & OTP sent.")
                                                dIsErr = false
                                                screenMode = "demo_verify"
                                            },
                                            onFailure = { e ->
                                                dBusy = false; dIsErr = true; dMsg = e.message ?: "Registration failed"
                                            }
                                        )
                                    }
                                },
                                enabled = !dBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                if (dBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                else Text("Send Email Link & WhatsApp OTP", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }

                            if (dMsg.isNotBlank()) {
                                Text(dMsg, color = if (dIsErr) AmpsDanger else AmpsSuccess, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            HorizontalDivider(color = AmpsBorder)
                            TextButton(onClick = { dMsg = ""; hideKeypad(); screenMode = "login" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("← Back to Staff Login", color = AmpsNavy, fontWeight = FontWeight.Bold)
                            }
                        }

                        "demo_verify" -> {
                            Text("Verify Demo Account", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                            Text(
                                "1) Email: ${if (dEmailVerified) "✓ Verified" else "Pending — click link in $dEmail"}",
                                color = if (dEmailVerified) AmpsSuccess else AmpsWarn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "2) WhatsApp: ${if (dMobileVerified) "✓ Verified" else "Pending — enter 6-digit OTP"}",
                                color = if (dMobileVerified) AmpsSuccess else AmpsWarn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (!dMobileVerified) {
                                OutlinedTextField(
                                    value = dOtp,
                                    onValueChange = { dOtp = it.filter { ch -> ch.isDigit() }.take(6) },
                                    label = { Text("6-Digit WhatsApp OTP") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { hideKeypad() }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        hideKeypad(); dBusy = true; dMsg = ""
                                        scope.launch {
                                            api.demoVerifyOtp(dToken, dOtp).fold(
                                                onSuccess = { j ->
                                                    dBusy = false
                                                    dEmailVerified = j.optBoolean("email_verified", dEmailVerified)
                                                    dMobileVerified = j.optBoolean("mobile_verified", dMobileVerified)
                                                    dMsg = j.optString("message", "OTP verified.")
                                                    dIsErr = false
                                                    if (j.optBoolean("activated", false)) {
                                                        dUser = j.optString("demo_username", "")
                                                        dPass = j.optString("demo_password", "")
                                                        dExpires = j.optString("demo_expires_at", "")
                                                        screenMode = "demo_done"
                                                    }
                                                },
                                                onFailure = { e -> dBusy = false; dIsErr = true; dMsg = e.message ?: "OTP error" }
                                            )
                                        }
                                    },
                                    enabled = !dBusy && dOtp.length == 6,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Verify WhatsApp OTP", fontWeight = FontWeight.Bold) }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        hideKeypad(); dBusy = true
                                        scope.launch {
                                            api.demoStatus(dToken).fold(
                                                onSuccess = { j ->
                                                    dBusy = false
                                                    dEmailVerified = j.optBoolean("email_verified", dEmailVerified)
                                                    dMobileVerified = j.optBoolean("mobile_verified", dMobileVerified)
                                                    if (j.optBoolean("activated", false)) {
                                                        dUser = j.optString("demo_username", "")
                                                        dExpires = j.optString("demo_expires_at", "")
                                                        dMsg = "Demo active! Check Email/WhatsApp for password."
                                                        screenMode = "demo_done"
                                                    } else {
                                                        dIsErr = false
                                                        dMsg = "Status updated — Email: ${if (dEmailVerified) "OK" else "Pending"}, WA: ${if (dMobileVerified) "OK" else "Pending"}."
                                                    }
                                                },
                                                onFailure = { e -> dBusy = false; dIsErr = true; dMsg = e.message ?: "Status check failed" }
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Check Status", fontSize = 11.sp) }

                                if (!dEmailVerified) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                api.demoResendEmail(dToken).fold(
                                                    onSuccess = { j -> dIsErr = false; dMsg = j.optString("message", "Email resent.") },
                                                    onFailure = { e -> dIsErr = true; dMsg = e.message ?: "Resend failed" }
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Resend Email", fontSize = 11.sp) }
                                }
                                if (!dMobileVerified) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                api.demoResendOtp(dToken).fold(
                                                    onSuccess = { j -> dIsErr = false; dMsg = j.optString("message", "OTP resent.") },
                                                    onFailure = { e -> dIsErr = true; dMsg = e.message ?: "Resend failed" }
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Resend OTP", fontSize = 11.sp) }
                                }
                            }

                            if (dMsg.isNotBlank()) {
                                Text(dMsg, color = if (dIsErr) AmpsDanger else AmpsNavy, fontSize = 12.sp)
                            }
                            HorizontalDivider(color = AmpsBorder)
                            TextButton(onClick = { hideKeypad(); screenMode = "login" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("← Back to Staff Login", color = AmpsNavy)
                            }
                        }

                        "demo_done" -> {
                            Text("🎉 7-Day Demo Active!", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AmpsSuccess)
                            Text("Your isolated 7-day sandbox database is ready (also sent to Email & WhatsApp).", fontSize = 12.sp, color = AmpsMuted)
                            Card(colors = CardDefaults.cardColors(containerColor = AmpsSurfaceAlt), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Username : $dUser", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                    if (dPass.isNotBlank()) Text("Password : $dPass", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmpsInk)
                                    if (dExpires.isNotBlank()) Text("Valid Until: $dExpires", fontSize = 11.5.sp, color = AmpsMuted)
                                }
                            }
                            if (dUser.isNotBlank() && dPass.isNotBlank()) {
                                Button(
                                    onClick = { hideKeypad(); onLogin(dUser, dPass, "") },
                                    enabled = !ui.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) { Text("Login to Demo in App", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                            }
                            OutlinedButton(
                                onClick = onOpenWebView,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) { Text("Open Demo in Web ERP", color = AmpsNavy, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                            TextButton(onClick = { uname = dUser; pwd = dPass; hideKeypad(); screenMode = "login" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("← Back to Login", color = AmpsNavy)
                            }
                        }

                        else -> {
                            val isProducerTab = (loginTab == "producer")
                            val activeTabOtpOn = if (isProducerTab) memberOtpEnabled else socOtpEnabled
                            if (ui.pendingOtpToken.isBlank()) {
                                // Equal 2-Tab Switcher: Society Login | Producer / BMC
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AmpsDairyGreenSoft)
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        Triple("staff", "🏢", "Society Login"),
                                        Triple("producer", "🥛", "Producer / BMC")
                                    ).forEach { (k, ico, lbl) ->
                                        val sel = (loginTab == k)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(if (sel) AmpsDairyGreen else Color.Transparent)
                                                .clickable { loginTab = k }
                                                .padding(vertical = 9.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(ico, fontSize = 15.sp)
                                            Text(
                                                lbl,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (sel) Color.White else AmpsDairyGreen,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                when {
                                    ui.pendingOtpToken.isNotBlank() -> "Verify Login OTP"
                                    isProducerTab -> "Producer & BMC Portal"
                                    else -> "Society Staff & Demo Sign In"
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = AmpsNavy
                            )
                            Text(
                                when {
                                    ui.pendingOtpToken.isNotBlank() -> "Enter the 6-digit code sent via ${ui.otpChannel.uppercase(Locale.US)}"
                                    isProducerTab -> "Enter only your User ID / Mobile & Password to view slips, advances & alerts"
                                    else -> "Sign in with your Society Code (optional), username & password"
                                },
                                fontSize = 12.sp,
                                color = AmpsMuted
                            )

                            if (ui.pendingOtpToken.isBlank()) {
                                if (!isProducerTab) {
                                    OutlinedTextField(
                                        value = socCode,
                                        onValueChange = {
                                            socCode = it.uppercase(Locale.US)
                                            api.saveSocietyCode(socCode)
                                        },
                                        label = { Text("Society Code (Optional)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                OutlinedTextField(
                                    value = uname,
                                    onValueChange = { uname = it },
                                    label = {
                                        Text(if (isProducerTab) "User ID / Member Code / Mobile" else "Staff / Admin / Demo Username")
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { pwdFocus.requestFocus() }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = pwd,
                                    onValueChange = { pwd = it },
                                    label = { Text("Your Password") },
                                    singleLine = true,
                                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        TextButton(onClick = { showPwd = !showPwd }) {
                                            Text(if (showPwd) "Hide" else "Show", fontSize = 11.5.sp, color = AmpsTeal)
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        hideKeypad()
                                        api.saveLoginMode(if (isProducerTab) "member" else "staff")
                                        if (!isProducerTab) api.saveSocietyCode(socCode)
                                        onLogin(uname, pwd, if (activeTabOtpOn) otpCh else "")
                                    }),
                                    modifier = Modifier.fillMaxWidth().focusRequester(pwdFocus)
                                )
                                if (activeTabOtpOn) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Send OTP:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
                                        listOf("both" to "Both", "email" to "Email", "whatsapp" to "WA").forEach { (k, lbl) ->
                                            FilterChip(selected = otpCh == k, onClick = { otpCh = k }, label = { Text(lbl, fontSize = 11.sp) })
                                        }
                                    }
                                }
                                Button(
                                    onClick = {
                                        hideKeypad()
                                        api.saveLoginMode(if (isProducerTab) "member" else "staff")
                                        if (!isProducerTab) api.saveSocietyCode(socCode)
                                        onLogin(uname, pwd, if (activeTabOtpOn) otpCh else "")
                                    },
                                    enabled = !ui.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreenLight),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    if (ui.isBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                    else Text(
                                        if (isProducerTab) "Sign In to Producer / BMC Portal" else "Sign In to Society ERP",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (!isProducerTab) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(onClick = {
                                            val fpUrl = "${ui.serverUrl.trimEnd('/')}/forgot-password"
                                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fpUrl))) }
                                        }) {
                                            Text("🔑 Forgot Password? (Email / WA OTP)", color = AmpsTeal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { dMsg = ""; dIsErr = false; hideKeypad(); screenMode = "demo_form" },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text("Request 7-Day Free Demo", color = AmpsNavy, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = otp,
                                    onValueChange = { otp = it.filter { ch -> ch.isDigit() }.take(6) },
                                    label = { Text("6-Digit OTP Code") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { hideKeypad(); onVerifyOtp(otp) }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { hideKeypad(); onVerifyOtp(otp) },
                                    enabled = !ui.isBusy && otp.length == 6,
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text(if (ui.isBusy) "Verifying..." else "Verify & Continue", fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = onCancelOtp, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                    Text("← Back to Username / Password", color = AmpsNavy)
                                }
                            }

                            if (ui.authError.isNotBlank()) {
                                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFEE2E2)), shape = RoundedCornerShape(8.dp)) {
                                    Text(ui.authError, color = Color(0xFF991B1B), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(10.dp))
                                }
                            }

                            if (loginTab != "producer") {
                                HorizontalDivider(color = AmpsBorder)

                                OutlinedButton(
                                    onClick = onOpenWebView,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.2.dp, AmpsDairyGreen),
                                    modifier = Modifier.fillMaxWidth().height(46.dp)
                                ) {
                                    Text("⚙ Open Web Settings Login", color = AmpsDairyGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                }
            }

            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { showServerDlg = true }) {
                Text("🌐 Change ERP Server URL (${ui.serverUrl.removePrefix("https://")})", color = AmpsDairyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
            Text("🔒 Secured Dairy ERP Session", color = AmpsMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun NativePinLockCard(
    error: String,
    onUnlockPin: (String) -> Unit,
    onBiometric: (() -> Unit)?,
    onSignOut: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmpsBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(AmpsDairyGreenDark, AmpsDairyGreen)),
                    shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
                )
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_logo),
                        contentDescription = "AMPS-SM Logo",
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text("Security PIN Lock", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("Enter your 4-digit security PIN to unlock counter", color = AmpsMint, fontSize = 12.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.width(4.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(AmpsDairyGold))
                        Text("SECURITY PIN", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen)
                    }

                    BasicTextField(
                        value = pin,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }.take(6)
                            pin = clean
                            if (clean.length == 4) {
                                keyboard?.hide()
                                focusMgr.clearFocus()
                                onUnlockPin(clean)
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focusMgr.clearFocus(); onUnlockPin(pin) }),
                        decorationBox = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val boxCount = if (pin.length > 4) pin.length else 4
                                repeat(boxCount) { idx ->
                                    val ch = pin.getOrNull(idx)
                                    val active = idx == pin.length
                                    Box(
                                        modifier = Modifier
                                            .size(width = if (boxCount > 4) 44.dp else 54.dp, height = 56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (ch != null) AmpsDairyGreenSoft else Color(0xFFF9FAFB))
                                            .border(
                                                width = if (active || ch != null) 1.8.dp else 1.2.dp,
                                                color = if (active || ch != null) AmpsDairyGreen else AmpsBorder,
                                                shape = RoundedCornerShape(12.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = when {
                                                ch == null -> ""
                                                showPin -> ch.toString()
                                                else -> "●"
                                            },
                                            fontSize = if (showPin) 20.sp else 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = AmpsDairyGreen,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                TextButton(onClick = { showPin = !showPin }) {
                                    Text(if (showPin) "Hide" else "Show", fontSize = 11.5.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    )

                    if (error.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AmpsDangerSoft)
                                .padding(10.dp)
                        ) {
                            Text(error, color = AmpsDanger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Button(
                        onClick = { keyboard?.hide(); focusMgr.clearFocus(); onUnlockPin(pin) },
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("→ Unlock Counter", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    if (onBiometric != null) {
                        OutlinedButton(
                            onClick = onBiometric,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, AmpsDairyGreen),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("Unlock with Fingerprint / Biometric", color = AmpsDairyGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    TextButton(onClick = onSignOut) {
                        Text("Switch Account / Sign Out", color = AmpsDanger, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }
                }
            }
            Text("🔒 Your dairy data is secure", color = AmpsMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}


@Composable
fun FourDigitPinBoxes(
    pin: String,
    onPinChange: (String) -> Unit,
    showPin: Boolean,
    onToggleShow: () -> Unit,
    onAutoComplete: (String) -> Unit
) {
    BasicTextField(
        value = pin,
        onValueChange = { raw ->
            val clean = raw.filter { it.isDigit() }.take(4)
            onPinChange(clean)
            if (clean.length == 4) {
                onAutoComplete(clean)
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (pin.length == 4) onAutoComplete(pin) }),
        decorationBox = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(4) { idx ->
                    val ch = pin.getOrNull(idx)
                    val active = idx == pin.length
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (ch != null) AmpsDairyGreenSoft else Color(0xFFF9FAFB))
                            .border(
                                width = if (active || ch != null) 1.8.dp else 1.2.dp,
                                color = if (active || ch != null) AmpsDairyGreen else AmpsBorder,
                                shape = RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when {
                                ch == null -> ""
                                showPin -> ch.toString()
                                else -> "●"
                            },
                            fontSize = if (showPin) 20.sp else 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AmpsDairyGreen,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                TextButton(onClick = onToggleShow) {
                    Text(if (showPin) "Hide" else "Show", fontSize = 11.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    )
}
