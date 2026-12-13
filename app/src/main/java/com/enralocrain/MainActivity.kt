package com.enralocrain

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enralocrain.alarm.AlarmScheduler
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.data.AlarmEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF17243B)
private val Muted = Color(0xFF718096)
private val Accent = Color(0xFF5267E8)
private val Page = Color(0xFFF4F6FB)
private val PaleBlue = Color(0xFFE9EDFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Page) {
                    AlarmHome()
                }
            }
        }
    }
}

@Composable
private fun AlarmHome() {
    val context = LocalContext.current
    val dao = remember { AlarmDatabase.getInstance(context).alarmDao() }
    val scheduler = remember { AlarmScheduler(context) }
    val scope = rememberCoroutineScope()
    var pendingRingtoneUri by remember { mutableStateOf<String?>(null) }
    var pendingVibration by remember { mutableStateOf(true) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            pendingRingtoneUri = result.data
                ?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                ?.toString()
        }
    }
    val alarms by dao.observeAll().collectAsState(initial = emptyList())
    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("All") }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        withContext(Dispatchers.IO) {
            dao.getEnabled().forEach(scheduler::schedule)
        }
    }

    val filteredAlarms = when (selectedFilter) {
        "Active" -> alarms.filter { it.enabled }
        "Paused" -> alarms.filterNot { it.enabled }
        else -> alarms
    }
    val nextAlarm = alarms.filter {
        it.enabled && it.triggerAtMillis > System.currentTimeMillis()
    }.minByOrNull { it.triggerAtMillis }

    fun saveAlarm(label: String, triggerAt: Long, repeatType: String, ringtoneUri: String?, vibrationEnabled: Boolean) {
        scope.launch {
            val newId = withContext(Dispatchers.IO) {
                dao.upsert(
                    AlarmEntity(
                        label = label,
                        triggerAtMillis = triggerAt,
                        enabled = true,
                        repeatType = repeatType,
                        ringtoneUri = ringtoneUri,
                        vibrationEnabled = vibrationEnabled
                    )
                )
            }
            scheduler.schedule(
                AlarmEntity(
                    id = newId,
                    label = label,
                    triggerAtMillis = triggerAt,
                    enabled = true,
                    repeatType = repeatType,
                    ringtoneUri = ringtoneUri,
                    vibrationEnabled = vibrationEnabled
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 18.dp, top = 22.dp, end = 18.dp, bottom = 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ENRAL OCRAIN", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("YOUR TIME. YOUR CONTROL.", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                }
                Surface(color = PaleBlue, shape = RoundedCornerShape(14.dp)) {
                    Text("V 1.0", color = Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = Ink),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("NEXT ALARM", color = Color(0xFFB9C5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    if (nextAlarm == null) {
                        Text("Nothing scheduled", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Text("Set an alarm and keep your day on track.", color = Color(0xFFD0D7E8), fontSize = 13.sp)
                    } else {
                        Text(
                            SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(nextAlarm.triggerAtMillis)),
                            color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(nextAlarm.triggerAtMillis)),
                            color = Color(0xFFD0D7E8), fontSize = 14.sp
                        )
                        Text(nextAlarm.label.ifBlank { "Alarm" }, color = Color(0xFFB9C5FF), fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7185FF), contentColor = Color.White)
                    ) {
                        Text("+  CREATE NEW ALARM", fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 5.dp))
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("QUICK SET", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickSetButton("In 5 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 5 * 60_000L, "NONE", null, true)
                    }
                    QuickSetButton("In 10 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 10 * 60_000L, "NONE", null, true)
                    }
                    QuickSetButton("Tomorrow 7 AM", Modifier.weight(1.35f)) {
                        val tomorrow = Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, 7)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        saveAlarm("Morning alarm", tomorrow.timeInMillis, "NONE", null, true)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("YOUR ALARMS", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("${alarms.size} saved  •  ${alarms.count { it.enabled }} active", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { selectedFilter = "All" }) { Text("Reset filter", color = Accent) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Active", "Paused").forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter) }
                    )
                }
            }
        }
        if (filteredAlarms.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(if (alarms.isEmpty()) "No alarms yet" else "No alarms in this filter", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Create an alarm or try another filter.", color = Muted, fontSize = 13.sp)
                        OutlinedButton(onClick = { showCreateDialog = true }) { Text("Create alarm") }
                    }
                }
            }
        } else {
            items(filteredAlarms, key = { it.id }) { alarm ->
                AlarmCard(
                    alarm = alarm,
                    onToggle = { enabled ->
                        scope.launch {
                            withContext(Dispatchers.IO) { dao.setEnabled(alarm.id, enabled) }
                            if (enabled) scheduler.schedule(alarm.copy(enabled = true))
                            else scheduler.cancel(alarm.id)
                        }
                    },
                    onDelete = {
                        scope.launch {
                            scheduler.cancel(alarm.id)
                            withContext(Dispatchers.IO) { dao.delete(alarm.id) }
                        }
                    }
                )
            }
        }
        item {
            Text(
                "Reliable alarms. Simple control.",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    if (showCreateDialog) {
        CreateAlarmDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { label, triggerAt, repeatType, ringtoneUri, vibrationEnabled ->
                saveAlarm(label, triggerAt, repeatType, ringtoneUri, vibrationEnabled)
                showCreateDialog = false
            },
            onPickRingtone = {
                val pickIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose alarm sound")
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    pendingRingtoneUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                }
                ringtonePickerLauncher.launch(pickIntent)
            }
        )
    }
}

@Composable
private fun QuickSetButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 5.dp, vertical = 4.dp)
    ) {
        Text(label, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun AlarmCard(alarm: AlarmEntity, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val dateText = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    val timeText = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    val amPm = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("a", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(timeText, color = Ink, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                        Text(amPm, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Text(alarm.label.ifBlank { "Alarm" }, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(dateText, color = Muted, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(checked = alarm.enabled, onCheckedChange = onToggle, modifier = Modifier.size(52.dp))
                    Text(if (alarm.enabled) "ON" else "OFF", color = if (alarm.enabled) Accent else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = PaleBlue, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        alarm.repeatType.lowercase().replaceFirstChar { it.uppercase() },
                        color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFCF5260)) }
            }
        }
    }
}

@Composable
private fun CreateAlarmDialog(
    onDismiss: () -> Unit,
    onSave: (String, Long, String, String?, Boolean) -> Unit,
    onPickRingtone: () -> Unit
) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var repeatType by remember { mutableStateOf("NONE") }
    var ringtoneUri by remember { mutableStateOf<String?>(null) }
    var vibrationEnabled by remember { mutableStateOf(true) }
    val repeatOptions = listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    var selectedAt by remember {
        mutableStateOf(Calendar.getInstance().apply { add(Calendar.MINUTE, 2) }.timeInMillis)
    }
    var error by remember { mutableStateOf<String?>(null) }
    val ringtoneResultKey = remember { mutableStateOf(0) }

    val dateText = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(selectedAt))
    val timeText = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(selectedAt))

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Create alarm", color = Ink, fontWeight = FontWeight.Bold)
                Text("Choose when you want to be reminded.", color = Muted, fontSize = 12.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Alarm name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val calendar = Calendar.getInstance().apply { timeInMillis = selectedAt }
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    val updated = Calendar.getInstance().apply {
                                        timeInMillis = selectedAt
                                        set(Calendar.YEAR, year)
                                        set(Calendar.MONTH, month)
                                        set(Calendar.DAY_OF_MONTH, day)
                                    }
                                    selectedAt = updated.timeInMillis
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("DATE\n$dateText", fontSize = 11.sp) }
                    OutlinedButton(
                        onClick = {
                            val calendar = Calendar.getInstance().apply { timeInMillis = selectedAt }
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    val updated = Calendar.getInstance().apply {
                                        timeInMillis = selectedAt
                                        set(Calendar.HOUR_OF_DAY, hour)
                                        set(Calendar.MINUTE, minute)
                                        set(Calendar.SECOND, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }
                                    selectedAt = updated.timeInMillis
                                },
                                calendar.get(Calendar.HOUR_OF_DAY),
                                calendar.get(Calendar.MINUTE),
                                false
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("TIME\n$timeText", fontSize = 11.sp) }
                }
                Text("ALARM SOUND", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = {
                    onPickRingtone()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ringtoneUri == null) "♫  System default alarm sound" else "♫  Custom ringtone selected")
                }
                Text("VIBRATION", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(if (vibrationEnabled) "Vibration on" else "Vibration off", modifier = Modifier.weight(1f), color = Ink)
                    Switch(checked = vibrationEnabled, onCheckedChange = { vibrationEnabled = it })
                }
                Text("REPEAT", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("NONE", "DAILY", "WEEKLY").forEach { option ->
                            FilterChip(
                                selected = repeatType == option,
                                onClick = { repeatType = option },
                                label = { Text(option.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MONTHLY", "YEARLY").forEach { option ->
                            FilterChip(
                                selected = repeatType == option,
                                onClick = { repeatType = option },
                                label = { Text(option.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedAt <= System.currentTimeMillis()) error = "Please choose a future date and time."
                    else onSave(label.trim(), selectedAt, repeatType, ringtoneUri, vibrationEnabled)
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save alarm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
