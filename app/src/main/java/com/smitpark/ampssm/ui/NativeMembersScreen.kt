package com.smitpark.ampssm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableStateMapOf
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitpark.ampssm.data.MobileApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val memberPhotoCache = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

private fun bitmapToBase64Jpeg(bmp: Bitmap): String {
    val maxSide = 320
    val scale = minOf(maxSide.toFloat() / bmp.width.coerceAtLeast(1), maxSide.toFloat() / bmp.height.coerceAtLeast(1), 1f)
    val target = if (scale < 1f) {
        Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
    } else bmp
    val baos = ByteArrayOutputStream()
    target.compress(Bitmap.CompressFormat.JPEG, 85, baos)
    return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
}

@Composable
private fun MemberAvatar(fullPhotoUrl: String, name: String, sizeDp: Int = 46) {
    var bmp by remember(fullPhotoUrl) { mutableStateOf(memberPhotoCache[fullPhotoUrl]) }
    LaunchedEffect(fullPhotoUrl) {
        if (fullPhotoUrl.isNotBlank() && bmp == null) {
            withContext(Dispatchers.IO) {
                try {
                    val conn = URL(fullPhotoUrl).openConnection().apply { connectTimeout = 5000; readTimeout = 7000 }
                    val decoded = conn.getInputStream().use { BitmapFactory.decodeStream(it) }
                    if (decoded != null) {
                        val ib = decoded.asImageBitmap()
                        memberPhotoCache[fullPhotoUrl] = ib
                        bmp = ib
                    }
                } catch (_: Exception) {}
            }
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp!!,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp).clip(CircleShape).background(AmpsSurfaceAlt)
        )
    } else {
        val initials = name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "M" }
        Box(
            modifier = Modifier.size(sizeDp.dp).clip(CircleShape).background(AmpsNavy),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, color = AmpsMint, fontWeight = FontWeight.Bold, fontSize = (sizeDp / 3).sp)
        }
    }
}

@Composable
fun NativeMembersScreen(
    vm: NativeProcurementViewModel,
    societyName: String,
    printerWidth: String,
    onPrintReceipt: (String, String, String) -> Unit
) {
    val ctx = LocalContext.current
    val api = remember { MobileApiClient(ctx) }
    val scope = rememberCoroutineScope()
    val serverBase = remember { api.getServerUrl() }
    val ui by vm.ui.collectAsState()
    val cachedMembers by vm.members.collectAsState()

    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("All") }
    var roleFilter by remember { mutableStateOf("All") }
    var list by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusMgr = LocalFocusManager.current
    fun hideKeypad() { keyboard?.hide(); focusMgr.clearFocus() }
    var isLoading by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var popupMsg by remember { mutableStateOf<PopupMessage?>(null) }
    var status by remember { mutableStateOf("") }
    var isErr by remember { mutableStateOf(false) }
    var viewMember by remember { mutableStateOf<JSONObject?>(null) }
    var editTarget by remember { mutableStateOf<JSONObject?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<JSONObject?>(null) }

    fun seedFromRoomCache(): List<JSONObject> {
        return cachedMembers.map { m ->
            JSONObject()
                .put("id", m.id)
                .put("mem_code", m.memCode)
                .put("rfid_tag", m.rfidTag)
                .put("reg_date", m.regDate)
                .put("name", m.name)
                .put("father_name", m.fatherName)
                .put("gender", m.gender)
                .put("address", m.address)
                .put("mobile_no", m.mobileNo)
                .put("mobile_91", m.mobileNo)
                .put("photo", m.photo)
                .put("aadhar_no", m.aadharNo)
                .put("pan_card_no", m.panCardNo)
                .put("ration_card_no", m.rationCardNo)
                .put("bank_name", m.bankName)
                .put("branch_name", m.branchName)
                .put("acc_no", m.accNo)
                .put("ifsc", m.ifsc)
                .put("animal_type", m.animalType)
                .put("incentive_per_ltr", m.incentivePerLtr)
                .put("want_bill", m.wantBill)
                .put("bill_mode", m.billMode)
                .put("credit_limit", m.creditLimit)
                .put("share_capital", m.shareCapital)
                .put("opening_balance", m.openingBalance)
                .put("status", m.status)
                .put("religion", m.religion)
                .put("religion_other", m.religionOther)
                .put("community", m.community)
                .put("community_other", m.communityOther)
                .put("caste", m.caste)
                .put("custom_fields_json", m.customFieldsJson)
                .put("party_type", m.partyType)
        }
    }

    fun load() {
        if (list.isEmpty() && cachedMembers.isNotEmpty()) {
            list = seedFromRoomCache()
        }
        scope.launch {
            isLoading = true
            api.fetchMembers("").onSuccess {
                isLoading = false
                list = it
                if (isErr) { isErr = false; status = "" }
            }.onFailure {
                isLoading = false
                if (list.isEmpty() && cachedMembers.isNotEmpty()) {
                    list = seedFromRoomCache()
                }
                val cleanMsg = it.message ?: "Failed to refresh members"
                if (list.isNotEmpty()) {
                    vm.notifyBanner("Showing cached list • $cleanMsg", isError = true)
                } else {
                    isErr = true
                    popupMsg = PopupMessage("Load Failed", cleanMsg, isError = true)
                }
            }
        }
    }

    val filteredList = remember(search, statusFilter, roleFilter, list) {
        val byStatus = if (statusFilter == "All") list else list.filter {
            it.optString("status", "Active").equals(statusFilter, ignoreCase = true)
        }
        val byRole = if (roleFilter == "All") byStatus else byStatus.filter {
            it.optString("party_type", "Producer").ifBlank { "Producer" }.equals(roleFilter, ignoreCase = true)
        }
        val q = search.trim().lowercase(Locale.US)
        if (q.isEmpty()) byRole
        else byRole.filter { m ->
            val blob = listOf(
                m.optString("mem_code"),
                m.optString("name"),
                m.optString("father_name"),
                m.optString("mobile_no"),
                m.optString("mobile_91"),
                m.optString("aadhar_no"),
                m.optString("pan_card_no"),
                m.optString("rfid_tag"),
                m.optString("acc_no")
            ).joinToString(" ").lowercase(Locale.US)
            blob.contains(q)
        }
    }
    LaunchedEffect(Unit) { load() }

    AmpsBlockingLoader(busyText)
    AmpsResultPopup(popup = popupMsg) { popupMsg = null }

    confirmDelete?.let { m ->
        val mc = m.optString("mem_code")
        val mn = m.optString("name")
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = Color.White,
            title = { Text("Delete Member?", fontWeight = FontWeight.Bold, color = AmpsDanger) },
            text = { Text("Permanently delete member #$mc ($mn)?", color = AmpsInk) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDanger),
                    onClick = {
                        confirmDelete = null
                        busyText = "Deleting member #$mc..."
                        scope.launch {
                            api.deleteMember(m.optInt("id", 0)).onSuccess {
                                busyText = null
                                val msg = it.optString("message", "Deleted #$mc")
                                vm.notifyBanner(msg, isError = false, title = "Member Deleted", pushSystem = true)
                                popupMsg = PopupMessage("Member Deleted", msg, isError = false)
                                vm.refreshCatalogOnly()
                                load()
                            }.onFailure {
                                busyText = null
                                popupMsg = PopupMessage("Delete Failed", it.message ?: "Delete failed", isError = true)
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }

    viewMember?.let { m ->
        val mc = m.optString("mem_code")
        val mn = m.optString("name")
        val pRel = m.optString("photo").trimStart('/')
        val pUrl = if (pRel.isNotBlank()) "$serverBase/$pRel" else ""
        AlertDialog(
            onDismissRequest = { viewMember = null },
            containerColor = Color.White,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemberAvatar(pUrl, mn, 48)
                    Column {
                        Text("#$mc  $mn", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = AmpsNavy)
                        Text("${m.optString("animal_type")} • ${m.optString("status", "Active")}", fontSize = 11.5.sp, color = AmpsTeal, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            text = {
                Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    MemberDetailLine("Reg Date", m.optString("reg_date"))
                    MemberDetailLine("Father / Spouse", m.optString("father_name"))
                    MemberDetailLine("Gender", m.optString("gender"))
                    MemberDetailLine("Mobile", m.optString("mobile_91", m.optString("mobile_no")))
                    MemberDetailLine("RFID Tag", m.optString("rfid_tag"))
                    MemberDetailLine("Address", m.optString("address"))
                    HorizontalDivider(color = AmpsBorder)
                    MemberDetailLine("Aadhaar No", m.optString("aadhar_no"))
                    MemberDetailLine("PAN Card", m.optString("pan_card_no"))
                    MemberDetailLine("Ration Card", m.optString("ration_card_no"))
                    HorizontalDivider(color = AmpsBorder)
                    MemberDetailLine("Bank Name", m.optString("bank_name"))
                    MemberDetailLine("Branch", m.optString("branch_name"))
                    MemberDetailLine("Account No", m.optString("acc_no"))
                    MemberDetailLine("IFSC Code", m.optString("ifsc"))
                    HorizontalDivider(color = AmpsBorder)
                    MemberDetailLine("Incentive / L", "₹${"%.2f".format(Locale.US, m.optDouble("incentive_per_ltr", 0.0))}")
                    MemberDetailLine("Bill Mode", m.optString("bill_mode", "BILL & SMS"))
                    MemberDetailLine("Credit Limit", "₹${"%.2f".format(Locale.US, m.optDouble("credit_limit", 0.0))}")
                    MemberDetailLine("Share Capital", "₹${"%.2f".format(Locale.US, m.optDouble("share_capital", 0.0))}")
                    MemberDetailLine("Opening Balance", "₹${"%.2f".format(Locale.US, m.optDouble("opening_balance", 0.0))}")
                }
            },
            confirmButton = {
                if (ui.auth.canEditRecord) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                        onClick = { editTarget = m; viewMember = null; showForm = true }
                    ) { Text("Edit") }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nPRODUCER PROFILE\nCODE: #$mc\nNAME: $mn\nMOB : ${m.optString("mobile_91", m.optString("mobile_no"))}\nANIMAL: ${m.optString("animal_type")}\nBANK: ${m.optString("bank_name")}\nA/C : ${m.optString("acc_no")}\nIFSC: ${m.optString("ifsc")}\n--------------------------------"
                        onPrintReceipt(printerWidth, "Member #$mc", slip)
                    }) { Text("Print Card", color = AmpsNavy) }
                    TextButton(onClick = { viewMember = null }) { Text("Close") }
                }
            }
        )
    }

    if (showForm) {
        MemberFullFormDialog(
            initial = editTarget,
            serverBase = serverBase,
            customFieldDefs = remember(showForm, list) { api.getMemberCustomFieldDefs() },
            onSave = { payload, isUpdate ->
                hideKeypad()
                busyText = if (isUpdate) "Updating member..." else "Saving member & photo..."
                scope.launch {
                    api.saveMemberJson(payload).onSuccess { j ->
                        busyText = null
                        val msg = j.optString("message", if (isUpdate) "Member updated" else "Member added")
                        val pUrlNew = j.optString("photo_url", "")
                        if (pUrlNew.isNotBlank()) memberPhotoCache.remove("$serverBase/${pUrlNew.trimStart('/')}")
                        showForm = false; editTarget = null
                        vm.notifyBanner(msg, isError = false, title = if (isUpdate) "Member Updated" else "Member Added", pushSystem = true)
                        popupMsg = PopupMessage(if (isUpdate) "Member Updated" else "Member Saved", msg, isError = false)
                        vm.refreshCatalogOnly()
                        load()
                    }.onFailure {
                        busyText = null
                        popupMsg = PopupMessage("Save Failed", it.message ?: "Save failed", isError = true)
                    }
                }
            },
            onDismiss = { showForm = false; editTarget = null }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AmpsBg).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("Members Directory", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 15.sp)
                            Text("${filteredList.size} of ${list.size} producers", fontSize = 11.5.sp, color = AmpsMuted)
                        }
                        if (ui.auth.canAddRecord) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { editTarget = JSONObject().put("id", 0).put("party_type", "Buyer"); showForm = true },
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("+ Buyer", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsDairyGreen) }
                                Button(
                                    onClick = { editTarget = null; showForm = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGold, contentColor = AmpsInk),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("+ Member", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("All" to "All Roles", "Producer" to "Producers", "Buyer" to "Buyers/Dairy", "Customer" to "Sales").forEach { (k, lbl) ->
                            FilterChip(
                                selected = roleFilter == k,
                                onClick = { roleFilter = k },
                                label = { Text(lbl, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("All", "Active", "Inactive", "Dropped").forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(st, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            label = { Text("Auto-search code, name, mobile, Aadhaar") },
                            singleLine = true,
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    TextButton(onClick = { search = ""; hideKeypad() }) {
                                        Text("✕", color = AmpsMuted, fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { hideKeypad(); load() }) {
                            Text("↻", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                        }
                    }
                    AmpsRefreshBar(isLoading && list.isNotEmpty())
                }
            }
        }

        if (isLoading && list.isEmpty()) {
            item { AmpsLoadingCard("Loading producers...") }
        } else if (filteredList.isEmpty() && search.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Text("No members match '$search'.", modifier = Modifier.padding(16.dp), color = AmpsMuted, fontSize = 12.5.sp)
                }
            }
        }
        items(items = filteredList, key = { "m_${it.optInt("id", 0)}_${it.optString("mem_code")}" }) { m ->
            val mc = m.optString("mem_code")
            val mn = m.optString("name")
            val mob = m.optString("mobile_91", m.optString("mobile_no"))
            val ani = m.optString("animal_type", "Cow")
            val stTxt = m.optString("status", "Active")
            val inc = m.optDouble("incentive_per_ltr", 0.0)
            val pRel = m.optString("photo").trimStart('/')
            val pUrl = if (pRel.isNotBlank()) "$serverBase/$pRel" else ""
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().clickable { viewMember = m }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MemberAvatar(pUrl, mn, 44)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("#$mc  $mn", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = AmpsInk)
                            Text("Mob: ${mob.ifBlank { "-" }} • Inc: ₹${"%.2f".format(Locale.US, inc)}/L", fontSize = 11.sp, color = AmpsMuted)
                            val bName = m.optString("bank_name")
                            val accNo = m.optString("acc_no")
                            if (bName.isNotBlank() || accNo.isNotBlank()) {
                                Text("Bank: $bName ${if (accNo.isNotBlank()) "($accNo)" else ""}", fontSize = 10.5.sp, color = AmpsNavy)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(ani, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmpsTeal)
                            Text(stTxt, fontSize = 10.sp, color = if (stTxt.equals("Active", true)) AmpsSuccess else AmpsDanger, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { viewMember = m }) { Text("View", fontSize = 11.5.sp, color = AmpsNavy) }
                        if (ui.auth.canEditRecord) TextButton(onClick = { editTarget = m; showForm = true }) { Text("Edit", fontSize = 11.5.sp, color = AmpsTeal) }
                        TextButton(onClick = {
                            val slip = "${societyName.ifBlank { "VRPD-19 KOOVADU MPCS (AAVIN)" }.uppercase(Locale.US)}\n--------------------------------\nPRODUCER CARD\nCODE: #$mc\nNAME: $mn\nMOB : $mob\nANIMAL: $ani  INC: Rs.${"%.2f".format(Locale.US, inc)}/L\n--------------------------------"
                            onPrintReceipt(printerWidth, "Member #$mc", slip)
                        }) { Text("Print", fontSize = 11.5.sp, color = Color(0xFF2563EB)) }
                        if (ui.auth.canDeleteRecord) TextButton(onClick = { confirmDelete = m }) { Text("Delete", fontSize = 11.5.sp, color = AmpsDanger) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun MemberDetailLine(label: String, value: String) {
    val v = value.ifBlank { "-" }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AmpsMuted, modifier = Modifier.weight(0.42f))
        Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AmpsInk, modifier = Modifier.weight(0.58f))
    }
}

@Composable
private fun MemberFullFormDialog(
    initial: JSONObject?,
    serverBase: String,
    customFieldDefs: List<JSONObject>,
    onSave: (JSONObject, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val isEdit = (initial?.optInt("id", 0) ?: 0) > 0
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    var memCode by remember { mutableStateOf(initial?.optString("mem_code") ?: "") }
    var regDate by remember { mutableStateOf(initial?.optString("reg_date")?.ifBlank { today } ?: today) }
    var name by remember { mutableStateOf(initial?.optString("name") ?: "") }
    var fatherName by remember { mutableStateOf(initial?.optString("father_name") ?: "") }
    var gender by remember { mutableStateOf(initial?.optString("gender")?.ifBlank { "Male" } ?: "Male") }
    var animalType by remember { mutableStateOf(initial?.optString("animal_type")?.ifBlank { "Cow" } ?: "Cow") }
    var status by remember { mutableStateOf(initial?.optString("status")?.ifBlank { "Active" } ?: "Active") }
    var partyType by remember { mutableStateOf(initial?.optString("party_type")?.ifBlank { "Producer" } ?: "Producer") }
    var religion by remember { mutableStateOf(initial?.optString("religion") ?: "") }
    var religionOther by remember { mutableStateOf(initial?.optString("religion_other") ?: "") }
    var community by remember { mutableStateOf(initial?.optString("community") ?: "") }
    var communityOther by remember { mutableStateOf(initial?.optString("community_other") ?: "") }
    var caste by remember { mutableStateOf(initial?.optString("caste") ?: "") }
    val customVals = remember(initial) {
        mutableStateMapOf<String, String>().apply {
            val cfObj = initial?.optJSONObject("custom_fields") ?: try {
                JSONObject(initial?.optString("custom_fields_json")?.ifBlank { "{}" } ?: "{}")
            } catch (_: Exception) { JSONObject() }
            val keys = cfObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, cfObj.optString(k, ""))
            }
        }
    }
    var rfidTag by remember { mutableStateOf(initial?.optString("rfid_tag") ?: "") }
    var mobileNo by remember { mutableStateOf(initial?.optString("mobile_no") ?: "") }
    var address by remember { mutableStateOf(initial?.optString("address") ?: "") }
    var aadharNo by remember { mutableStateOf(initial?.optString("aadhar_no") ?: "") }
    var panNo by remember { mutableStateOf(initial?.optString("pan_card_no") ?: "") }
    var rationNo by remember { mutableStateOf(initial?.optString("ration_card_no") ?: "") }
    var bankName by remember { mutableStateOf(initial?.optString("bank_name") ?: "") }
    var branchName by remember { mutableStateOf(initial?.optString("branch_name") ?: "") }
    var accNo by remember { mutableStateOf(initial?.optString("acc_no") ?: "") }
    var ifsc by remember { mutableStateOf(initial?.optString("ifsc") ?: "") }
    var incentive by remember { mutableStateOf("%.2f".format(Locale.US, initial?.optDouble("incentive_per_ltr", 0.0) ?: 0.0)) }
    var billMode by remember { mutableStateOf(initial?.optString("bill_mode")?.ifBlank { "BILL & SMS" } ?: "BILL & SMS") }
    var creditLimit by remember { mutableStateOf("%.2f".format(Locale.US, initial?.optDouble("credit_limit", 0.0) ?: 0.0)) }
    var shareCap by remember { mutableStateOf("%.2f".format(Locale.US, initial?.optDouble("share_capital", 0.0) ?: 0.0)) }
    var openBal by remember { mutableStateOf("%.2f".format(Locale.US, initial?.optDouble("opening_balance", 0.0) ?: 0.0)) }

    var pickedBmp by remember { mutableStateOf<Bitmap?>(null) }
    var pickedB64 by remember { mutableStateOf("") }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            pickedBmp = bmp
            pickedB64 = bitmapToBase64Jpeg(bmp)
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    pickedBmp = bmp
                    pickedB64 = bitmapToBase64Jpeg(bmp)
                }
            } catch (_: Exception) {}
        }
    }

    val existingPhotoRel = initial?.optString("photo")?.trimStart('/') ?: ""
    val existingPhotoUrl = if (existingPhotoRel.isNotBlank()) "$serverBase/$existingPhotoRel" else ""

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(if (isEdit) "Edit Member #$memCode" else "Add New Member (Full KYC)", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 16.sp) },
        text = {
            Column(modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Photo Upload Card
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (pickedBmp != null) {
                        Image(bitmap = pickedBmp!!.asImageBitmap(), contentDescription = "Photo", contentScale = ContentScale.Crop, modifier = Modifier.size(62.dp).clip(CircleShape))
                    } else {
                        MemberAvatar(existingPhotoUrl, name.ifBlank { "M" }, 62)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Producer Photo", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = AmpsNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { cameraLauncher.launch(null) }) { Text("Camera", fontSize = 11.sp) }
                            OutlinedButton(onClick = { galleryLauncher.launch("image/*") }) { Text("Gallery", fontSize = 11.sp) }
                        }
                    }
                }

                HorizontalDivider(color = AmpsBorder)
                Text("1. Identity Details", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = memCode, onValueChange = { memCode = it }, label = { Text("Code *") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(0.4f))
                    OutlinedTextField(value = regDate, onValueChange = { regDate = it }, label = { Text("Reg Date") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(0.6f))
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name *") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = fatherName, onValueChange = { fatherName = it }, label = { Text("Father / Spouse Name") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = mobileNo, onValueChange = { mobileNo = it }, label = { Text("Mobile") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next), modifier = Modifier.weight(0.6f))
                    OutlinedTextField(value = rfidTag, onValueChange = { rfidTag = it }, label = { Text("RFID") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(0.4f))
                }
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Male", "Female").forEach { g ->
                        FilterChip(selected = gender == g, onClick = { gender = g }, label = { Text(g, fontSize = 11.sp) })
                    }
                    Spacer(Modifier.width(4.dp))
                    listOf("Cow", "Buffalo", "Mixed").forEach { a ->
                        FilterChip(selected = animalType == a, onClick = { animalType = a }, label = { Text(a, fontSize = 10.5.sp) })
                    }
                }
                Text("Member / Party Role", fontWeight = FontWeight.SemiBold, color = AmpsMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Producer" to "Producer", "Buyer" to "Buyer (Dispatch)", "Customer" to "Customer (Sales)").forEach { (rk, rlbl) ->
                        FilterChip(selected = partyType == rk, onClick = { partyType = rk }, label = { Text(rlbl, fontSize = 10.5.sp) })
                    }
                }
                Text("Status (Active members only eligible for transactions)", fontWeight = FontWeight.SemiBold, color = AmpsMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Active", "Inactive", "Dropped").forEach { s ->
                        FilterChip(selected = status == s, onClick = { status = s }, label = { Text(s, fontSize = 11.sp) })
                    }
                }

                HorizontalDivider(color = AmpsBorder)
                Text("1B. Social & Custom Details", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                Text("Religion", fontSize = 11.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Hindu", "Christian", "Muslim", "Others").forEach { rel ->
                        FilterChip(selected = religion == rel, onClick = { religion = if (religion == rel) "" else rel }, label = { Text(rel, fontSize = 11.sp) })
                    }
                }
                if (religion == "Others") {
                    OutlinedTextField(value = religionOther, onValueChange = { religionOther = it }, label = { Text("Specify Religion") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Text("Community", fontSize = 11.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("MBC", "BC", "BCM", "SC/ST", "SCA", "Others").forEach { com ->
                        FilterChip(selected = community == com, onClick = { community = if (community == com) "" else com }, label = { Text(com, fontSize = 11.sp) })
                    }
                }
                if (community == "Others") {
                    OutlinedTextField(value = communityOther, onValueChange = { communityOther = it }, label = { Text("Specify Community") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    value = caste,
                    onValueChange = { caste = it },
                    label = { Text("Caste") },
                    placeholder = { Text("eg. Vanniyar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (customFieldDefs.isNotEmpty()) {
                    Text("Custom Fields", fontWeight = FontWeight.Bold, color = AmpsNavy, fontSize = 11.5.sp)
                    customFieldDefs.forEach { def ->
                        val k = def.optString("key", "")
                        val lbl = def.optString("label", k)
                        val ftype = def.optString("type", "text")
                        val opts = def.optJSONArray("options")
                        if (k.isNotBlank()) {
                            if (ftype == "select" && opts != null && opts.length() > 0) {
                                Text(lbl, fontSize = 11.sp, color = AmpsMuted, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    for (oi in 0 until opts.length()) {
                                        val ov = opts.optString(oi, "")
                                        if (ov.isNotBlank()) {
                                            FilterChip(
                                                selected = (customVals[k] ?: "") == ov,
                                                onClick = { customVals[k] = ov },
                                                label = { Text(ov, fontSize = 10.5.sp) }
                                            )
                                        }
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = customVals[k] ?: "",
                                    onValueChange = { customVals[k] = it },
                                    label = { Text(lbl) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = if (ftype == "number") KeyboardType.Decimal else KeyboardType.Text,
                                        imeAction = ImeAction.Next
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = AmpsBorder)
                Text("2. KYC Documents", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                OutlinedTextField(value = aadharNo, onValueChange = { aadharNo = it }, label = { Text("Aadhaar Number") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = panNo, onValueChange = { panNo = it.uppercase(Locale.US) }, label = { Text("PAN No") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = rationNo, onValueChange = { rationNo = it }, label = { Text("Ration Card") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                }

                HorizontalDivider(color = AmpsBorder)
                Text("3. Bank Details", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                OutlinedTextField(value = bankName, onValueChange = { bankName = it }, label = { Text("Bank Name") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = branchName, onValueChange = { branchName = it }, label = { Text("Branch Name") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = accNo, onValueChange = { accNo = it }, label = { Text("Account No") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next), modifier = Modifier.weight(0.58f))
                    OutlinedTextField(value = ifsc, onValueChange = { ifsc = it.uppercase(Locale.US) }, label = { Text("IFSC") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.weight(0.42f))
                }

                HorizontalDivider(color = AmpsBorder)
                Text("4. Billing & Finance", fontWeight = FontWeight.Bold, color = AmpsTeal, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = incentive, onValueChange = { incentive = it }, label = { Text("Inc ₹/L") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = creditLimit, onValueChange = { creditLimit = it }, label = { Text("Credit Limit") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = shareCap, onValueChange = { shareCap = it }, label = { Text("Share Cap") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = openBal, onValueChange = { openBal = it }, label = { Text("Opening Bal") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("BILL & SMS", "BILL ONLY", "SMS ONLY", "NONE").forEach { bm ->
                        FilterChip(selected = billMode == bm, onClick = { billMode = bm }, label = { Text(bm.replace("BILL & ", "B+"), fontSize = 9.5.sp) })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                onClick = {
                    val p = JSONObject().apply {
                        put("id", initial?.optInt("id", 0) ?: 0)
                        put("mem_code", memCode.trim())
                        put("reg_date", regDate.trim())
                        put("name", name.trim())
                        put("father_name", fatherName.trim())
                        put("gender", gender)
                        put("animal_type", animalType)
                        put("status", status)
                        put("party_type", partyType)
                        put("religion", religion.trim())
                        put("religion_other", if (religion == "Others") religionOther.trim() else "")
                        put("community", community.trim())
                        put("community_other", if (community == "Others") communityOther.trim() else "")
                        put("caste", caste.trim())
                        val cfJson = JSONObject().apply {
                            customVals.forEach { (ck, cv) -> if (ck.isNotBlank()) put(ck, cv.trim()) }
                        }
                        put("custom_fields_json", cfJson.toString())
                        put("rfid_tag", rfidTag.trim())
                        put("mobile_no", mobileNo.trim())
                        put("address", address.trim())
                        put("aadhar_no", aadharNo.trim())
                        put("pan_card_no", panNo.trim())
                        put("ration_card_no", rationNo.trim())
                        put("bank_name", bankName.trim())
                        put("branch_name", branchName.trim())
                        put("acc_no", accNo.trim())
                        put("ifsc", ifsc.trim())
                        put("incentive_per_ltr", incentive.toDoubleOrNull() ?: 0.0)
                        put("bill_mode", billMode)
                        put("credit_limit", creditLimit.toDoubleOrNull() ?: 0.0)
                        put("share_capital", shareCap.toDoubleOrNull() ?: 0.0)
                        put("opening_balance", openBal.toDoubleOrNull() ?: 0.0)
                        if (pickedB64.isNotBlank()) {
                            put("photo_base64", pickedB64)
                            put("photo_filename", "mem_${memCode.trim()}.jpg")
                        }
                    }
                    onSave(p, isEdit)
                }
            ) { Text(if (isEdit) "Update Member" else "Save Member") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
