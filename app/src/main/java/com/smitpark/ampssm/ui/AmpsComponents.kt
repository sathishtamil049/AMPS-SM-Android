package com.smitpark.ampssm.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ToastEvent(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
    val isWarning: Boolean = false
)

data class PopupMessage(
    val title: String,
    val message: String,
    val isError: Boolean = false
)

fun todayIsoDate(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun yesterdayIsoDate(): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, -1)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private val RFC2822_ISO_REGEX = Regex(
    """\b(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun),\s+(\d{1,2})\s+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\s+(\d{4})""",
    RegexOption.IGNORE_CASE
)

/** Normalizes ISO ("2026-12-25", "2026-12-25T...") or RFC-2822 ("Fri, 25 Dec 2026 00:00:00 GMT") -> "2026-12-25". */
fun normalizeToIsoDate(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty()) return ""
    val isoM = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""").find(s)
    if (isoM != null) return isoM.value
    val dmyM = Regex("""\b(\d{2})-(\d{2})-(\d{4})\b""").find(s)
    if (dmyM != null) return "${dmyM.groupValues[3]}-${dmyM.groupValues[2]}-${dmyM.groupValues[1]}"
    val rfcM = RFC2822_ISO_REGEX.find(s)
    if (rfcM != null) {
        val day = rfcM.groupValues[1].padStart(2, '0')
        val mon = when (rfcM.groupValues[2].lowercase(Locale.US)) {
            "jan" -> "01"; "feb" -> "02"; "mar" -> "03"; "apr" -> "04"
            "may" -> "05"; "jun" -> "06"; "jul" -> "07"; "aug" -> "08"
            "sep" -> "09"; "oct" -> "10"; "nov" -> "11"; "dec" -> "12"
            else -> "01"
        }
        return "${rfcM.groupValues[3]}-$mon-$day"
    }
    return s.take(10)
}

fun formatIsoToDisplay(iso: String): String {
    val clean = iso.trim().take(10)
    val parts = clean.split("-")
    return if (parts.size == 3 && parts[0].length == 4) {
        "${parts[2]}-${parts[1]}-${parts[0]}"
    } else clean
}

fun isoDateToUtcMillis(iso: String): Long? {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return try {
        fmt.parse(iso.trim().take(10))?.time
    } catch (_: Exception) {
        null
    }
}

fun utcMillisToIsoDate(millis: Long): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return fmt.format(Date(millis))
}

/**
 * Material 3 modal calendar picker using UTC midnight millis to avoid timezone shifts.
 * Blocks future dates when [allowFuture] is false.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmpsDatePickerModal(
    initialIsoDate: String,
    allowFuture: Boolean = false,
    onDateSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val todayEndUtc = remember {
        isoDateToUtcMillis(todayIsoDate())?.plus(86_399_999L) ?: System.currentTimeMillis()
    }
    val curYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val selectable = remember(allowFuture, todayEndUtc, curYear) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                return allowFuture || utcTimeMillis <= todayEndUtc
            }
            override fun isSelectableYear(year: Int): Boolean {
                return if (allowFuture) year in (curYear - 5)..(curYear + 2) else year in (curYear - 5)..curYear
            }
        }
    }
    val initMillis = remember(initialIsoDate) {
        isoDateToUtcMillis(initialIsoDate) ?: isoDateToUtcMillis(todayIsoDate())
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initMillis,
        selectableDates = selectable
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = AmpsTeal),
                onClick = {
                    state.selectedDateMillis?.let { onDateSelected(utcMillisToIsoDate(it)) }
                    onDismiss()
                }
            ) { Text("Select", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AmpsNavy) }
        }
    ) {
        DatePicker(state = state)
    }
}

/**
 * Compact custom date selector strip with Today / Yesterday / Calendar Picker chips
 * and smooth animated amber highlight when a backdated date is selected.
 */
@Composable
fun AmpsDateSelectorRow(
    selectedIso: String,
    onDateChange: (String) -> Unit,
    label: String = "Entry Date",
    modifier: Modifier = Modifier
) {
    val today = todayIsoDate()
    val yesterday = yesterdayIsoDate()
    val isBackdated = selectedIso.isNotBlank() && selectedIso != today
    var showCal by remember { mutableStateOf(false) }

    val cardBg by animateColorAsState(
        targetValue = if (isBackdated) AmpsWarnSoft else AmpsSurfaceAlt,
        animationSpec = tween(220),
        label = "dateBg"
    )
    val borderCol by animateColorAsState(
        targetValue = if (isBackdated) AmpsWarnBorder else AmpsBorderSoft,
        animationSpec = tween(220),
        label = "dateBorder"
    )

    if (showCal) {
        AmpsDatePickerModal(
            initialIsoDate = selectedIso.ifBlank { today },
            allowFuture = false,
            onDateSelected = onDateChange,
            onDismiss = { showCal = false }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBackdated) "📅 $label (Backdated)" else "📅 $label",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isBackdated) Color(0xFF92400E) else AmpsNavy
                )
                Text(
                    text = formatIsoToDisplay(selectedIso.ifBlank { today }),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isBackdated) Color(0xFFB45309) else AmpsTeal
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = selectedIso == today,
                    onClick = { onDateChange(today) },
                    label = { Text("Today", fontSize = 10.5.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AmpsTealSoft, selectedLabelColor = AmpsTealDark)
                )
                FilterChip(
                    selected = selectedIso == yesterday,
                    onClick = { onDateChange(yesterday) },
                    label = { Text("Yesterday", fontSize = 10.5.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFDE68A), selectedLabelColor = Color(0xFF92400E))
                )
                OutlinedButton(
                    onClick = { showCal = true },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Pick Date", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AmpsNavy)
                }
            }
        }
    }
}

/** Pulsing live dot indicator for Live Auto shift mode and connected indicators. */
@Composable
fun AmpsLiveDot(color: Color, sizeDp: Int = 8) {
    val inf = rememberInfiniteTransition(label = "liveDot")
    val pulse by inf.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .scale(pulse)
            .clip(CircleShape)
            .background(color)
    )
}

/** Animated KPI tile with top accent stripe and smooth value roll transition. */
@Composable
fun AmpsAnimatedKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    subtitle: String = ""
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, AmpsBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 6.dp else 8.dp)) {
                Text(
                    label,
                    fontSize = if (compact) 8.5.sp else 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmpsMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        (fadeIn(tween(110)) + slideInVertically { it / 4 }) togetherWith
                            (fadeOut(tween(90)) + slideOutVertically { -it / 4 })
                    },
                    label = "kpiVal"
                ) { target ->
                    Text(
                        target,
                        fontSize = if (compact) 12.5.sp else 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        fontSize = if (compact) 9.5.sp else 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = AmpsMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Floating top-bar auto-hiding popup notification (spring slide-in, slim countdown bar,
 * auto-dismisses after 3.2 seconds, or tap X to dismiss immediately).
 */
@Composable
fun AmpsTopToastHost(
    event: ToastEvent?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(event?.id) {
        if (event != null) {
            progress.snapTo(1f)
            progress.animateTo(0f, animationSpec = tween(durationMillis = 3200, easing = LinearEasing))
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = event != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(tween(180)),
        exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(220)) + fadeOut(tween(180)),
        modifier = modifier
    ) {
        event?.let { ev ->
            val bg = when {
                ev.isError -> Color(0xFF991B1B)
                ev.isWarning -> Color(0xFFB45309)
                else -> AmpsDairyGreen
            }
            val icon = when {
                ev.isError -> "⚠"
                ev.isWarning -> "!"
                else -> "✓"
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = bg),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(icon, color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                        }
                        Text(
                            text = ev.message,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "✕",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { onDismiss() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                            .height(2.5.dp)
                            .background(Color.White.copy(alpha = 0.55f))
                    )
                }
            }
        }
    }
}

/**
 * Crisp Save / Update / Delete / Error modal popup requiring user click on OK,
 * featuring a spring pop-in status badge.
 */
@Composable
fun AmpsResultPopup(
    popup: PopupMessage?,
    onOk: () -> Unit
) {
    if (popup == null) return
    val badgeScale = remember(popup) { Animatable(0.4f) }
    LaunchedEffect(popup) {
        badgeScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        )
    }
    val accent = if (popup.isError) AmpsDanger else AmpsSuccess
    val badge = if (popup.isError) "✕" else "✓"
    AlertDialog(
        onDismissRequest = onOk,
        containerColor = Color.White,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .scale(badgeScale.value)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badge, color = accent, fontWeight = FontWeight.Black, fontSize = 17.sp)
                }
                Text(
                    popup.title,
                    fontWeight = FontWeight.Bold,
                    color = if (popup.isError) AmpsDanger else AmpsNavy,
                    fontSize = 16.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(popup.message, color = AmpsInk, fontSize = 13.sp, lineHeight = 18.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = onOk,
                colors = ButtonDefaults.buttonColors(containerColor = if (popup.isError) AmpsDanger else AmpsTeal),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("OK", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
    )
}

/** Inline card spinner for data retrieval inside lists/tabs. */
@Composable
fun AmpsLoadingCard(label: String = "Loading data...") {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            CircularProgressIndicator(color = AmpsDairyGreen, trackColor = AmpsDairyGreenSoft, strokeWidth = 3.2.dp, modifier = Modifier.size(32.dp))
            Text(label, color = AmpsNavy, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Slim top progress bar for background refreshes when existing rows are already visible. */
@Composable
fun AmpsRefreshBar(visible: Boolean) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
        LinearProgressIndicator(
            color = AmpsTeal,
            trackColor = AmpsTealSoft,
            modifier = Modifier.fillMaxWidth().height(3.dp)
        )
    }
}

/** Modal blocking progress dialog for Login, Demo Register, Saving, Photo Upload, or PDF export. */
@Composable
fun AmpsBlockingLoader(label: String?) {
    if (label.isNullOrBlank()) return
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(color = AmpsDairyGreen, trackColor = AmpsDairyGreenSoft, strokeWidth = 3.2.dp, modifier = Modifier.size(30.dp))
                Column {
                    Text(label, color = AmpsNavy, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    Spacer(Modifier.height(2.dp))
                    Text("Please wait...", color = AmpsMuted, fontSize = 11.sp)
                }
            }
        }
    }
}


@Composable
fun AmpsDairyCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, AmpsBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun AmpsPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = AmpsDairyGreenLight,
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(48.dp)
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
    }
}

/**
 * Compact clickable Date Picker field that opens Material3 AmpsDatePickerModal on tap.
 * Never opens the soft keyboard and never blanks out the date from stray text edits.
 */
@Composable
fun AmpsDatePickerField(
    value: String,
    onDateSelected: (String) -> Unit,
    label: String = "Date",
    allowFuture: Boolean = true,
    modifier: Modifier = Modifier
) {
    var showCal by remember { mutableStateOf(false) }
    val displayTxt = if (value.isBlank()) "Select Date" else formatIsoToDisplay(value)

    if (showCal) {
        AmpsDatePickerModal(
            initialIsoDate = value.ifBlank { todayIsoDate() },
            allowFuture = allowFuture,
            onDateSelected = { onDateSelected(it) },
            onDismiss = { showCal = false }
        )
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFF94A3B8), RoundedCornerShape(12.dp))
            .clickable { showCal = true }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AmpsMuted, maxLines = 1)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    displayTxt,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (value.isBlank()) AmpsMuted else AmpsInk,
                    maxLines = 1
                )
                Text("📅", fontSize = 13.sp)
            }
        }
    }
}

/**
 * Compact clickable Month Picker field (YYYY-MM) with Year stepper + Jan..Dec grid dialog.
 */
@Composable
fun AmpsMonthPickerField(
    value: String,
    onMonthSelected: (String) -> Unit,
    label: String = "Month",
    modifier: Modifier = Modifier
) {
    var showDlg by remember { mutableStateOf(false) }
    val monthNames = remember { listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec") }
    val curYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val parsedPair = remember(value, curYear) {
        val parts = value.trim().split("-")
        val y = parts.getOrNull(0)?.toIntOrNull() ?: curYear
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: (Calendar.getInstance().get(Calendar.MONTH) + 1)
        y to m
    }
    val displayTxt = if (value.trim().length >= 7 && value.contains("-")) {
        "${monthNames[(parsedPair.second - 1).coerceIn(0, 11)]} ${parsedPair.first}"
    } else {
        "Select Month"
    }

    if (showDlg) {
        var selYear by remember(showDlg) { mutableIntStateOf(parsedPair.first) }
        var selMonth by remember(showDlg) { mutableIntStateOf(parsedPair.second) }
        AlertDialog(
            onDismissRequest = { showDlg = false },
            containerColor = Color.White,
            title = { Text("Select $label", fontWeight = FontWeight.ExtraBold, color = AmpsDairyGreen, fontSize = 15.5.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { selYear -= 1 }, shape = RoundedCornerShape(10.dp)) {
                            Text("◀", fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                        }
                        Text("$selYear", fontSize = 18.sp, fontWeight = FontWeight.Black, color = AmpsInk)
                        OutlinedButton(onClick = { selYear += 1 }, shape = RoundedCornerShape(10.dp)) {
                            Text("▶", fontWeight = FontWeight.Bold, color = AmpsDairyGreen)
                        }
                    }
                    for (rowIdx in 0 until 4) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            for (colIdx in 0 until 3) {
                                val mNum = rowIdx * 3 + colIdx + 1
                                val isSel = (mNum == selMonth)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isSel) AmpsDairyGreen else AmpsSurfaceAlt)
                                        .clickable {
                                            selMonth = mNum
                                            onMonthSelected("%04d-%02d".format(Locale.US, selYear, mNum))
                                            showDlg = false
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        monthNames[mNum - 1],
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else AmpsDairyGreenDark
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AmpsDairyGreen),
                    onClick = {
                        onMonthSelected("%04d-%02d".format(Locale.US, selYear, selMonth))
                        showDlg = false
                    }
                ) { Text("Select", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDlg = false }) { Text("Cancel", color = AmpsNavy) }
            }
        )
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFF94A3B8), RoundedCornerShape(12.dp))
            .clickable { showDlg = true }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AmpsMuted, maxLines = 1)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    displayTxt,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (value.isBlank()) AmpsMuted else AmpsInk,
                    maxLines = 1
                )
                Text("🗓️", fontSize = 13.sp)
            }
        }
    }
}
