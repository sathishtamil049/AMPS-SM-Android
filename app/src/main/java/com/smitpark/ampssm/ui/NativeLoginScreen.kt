package com.smitpark.ampssm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var uname by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }
    var otpCh by remember { mutableStateOf("both") }
    var showServerDlg by remember { mutableStateOf(false) }

    val pwdFocus = remember { FocusRequester() }

    if (showServerDlg) {
        var urlDraft by remember(ui.serverUrl) { mutableStateOf(ui.serverUrl) }
        AlertDialog(
            onDismissRequest = { showServerDlg = false },
            containerColor = Color.White,
            title = { Text("ERP Server URL", fontWeight = FontWeight.Bold, color = AmpsNavy) },
            text = {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = { Text("HTTPS Server URL") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = { onUpdateServerUrl(urlDraft); showServerDlg = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showServerDlg = false }) { Text("Cancel") } }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AmpsNavy, AmpsNavyDark, Color(0xFF0F766E))))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Branded Header Emblem
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text("AS", color = AmpsMint, fontSize = 26.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(12.dp))
            Text("AMPS-SM ERP", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("Milk Procurement & MPCS Mobile v3.3.0", color = Color(0xFFCBD5E1), fontSize = 12.5.sp)
            Spacer(Modifier.height(18.dp))

            // Clean White Login Card (100% immune to Android Dark Mode)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (ui.pendingOtpToken.isBlank()) "Society Staff Sign In" else "Verify Login OTP",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = AmpsNavy
                    )
                    Text(
                        if (ui.pendingOtpToken.isBlank()) "Sign in to sync producers, rate charts & shift entries"
                        else "Enter the 6-digit code sent via ${ui.otpChannel.uppercase(Locale.US)}",
                        fontSize = 12.sp,
                        color = AmpsMuted
                    )

                    if (ui.pendingOtpToken.isBlank()) {
                        OutlinedTextField(
                            value = uname,
                            onValueChange = { uname = it },
                            label = { Text("Username") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { pwdFocus.requestFocus() }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pwd,
                            onValueChange = { pwd = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showPwd = !showPwd }) {
                                    Text(if (showPwd) "Hide" else "Show", fontSize = 11.5.sp, color = AmpsTeal)
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { onLogin(uname, pwd, otpCh) }
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(pwdFocus)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("OTP:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmpsMuted)
                            listOf("both" to "Both", "email" to "Email", "whatsapp" to "WA").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = otpCh == k,
                                    onClick = { otpCh = k },
                                    label = { Text(lbl, fontSize = 11.sp) }
                                )
                            }
                        }
                        Button(
                            onClick = { onLogin(uname, pwd, otpCh) },
                            enabled = !ui.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            if (ui.isBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            } else {
                                Text("Sign In Securely", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = otp,
                            onValueChange = { otp = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("6-Digit OTP Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { onVerifyOtp(otp) }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onVerifyOtp(otp) },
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
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFEE2E2)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                ui.authError,
                                color = Color(0xFF991B1B),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = AmpsBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showServerDlg = true }) {
                            Text("Server URL", color = AmpsNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onOpenWebView, shape = RoundedCornerShape(8.dp)) {
                            Text("Web Login", color = AmpsNavy, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(ui.serverUrl, color = Color(0xFF94A3B8), fontSize = 11.sp)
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AmpsNavy, AmpsNavyDark)))
            .padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Counter Locked", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                Text("Enter your counter PIN or use fingerprint", fontSize = 12.sp, color = AmpsMuted)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("Counter PIN") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onUnlockPin(pin) }),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onUnlockPin(pin) },
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Unlock", fontWeight = FontWeight.Bold) }
                if (onBiometric != null) {
                    OutlinedButton(onClick = onBiometric, modifier = Modifier.fillMaxWidth()) {
                        Text("Unlock with Fingerprint / Biometric", color = AmpsNavy)
                    }
                }
                if (error.isNotBlank()) Text(error, color = AmpsDanger, fontSize = 12.sp)
                TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Sign Out", color = AmpsDanger)
                }
            }
        }
    }
}
