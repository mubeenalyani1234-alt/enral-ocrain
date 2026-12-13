package com.enralocrain

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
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
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    val alarms by dao.observeAll().collectAsState(initial = emptyList())
    var showCreateDialog by remember { mutableStateOf(false) }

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

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ENRAL OCRAIN", style = MaterialTheme.typography.headlineMedium)
        Text("Your personal alarm system", style = MaterialTheme.typography.bodyLarge)
        Button(onClick = { showCreateDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Add alarm")
        }

        if (alarms.isEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text("No alarms yet. Tap Add alarm to create your first alarm.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmRow(
                        alarm = alarm,
                        onToggle = { enabled ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    dao.setEnabled(alarm.id, enabled)
                                }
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
        }
    }

    if (showCreateDialog) {
        CreateAlarmDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { label, triggerAt, repeatType ->
                scope.launch {
                    val newId = withContext(Dispatchers.IO) {
                        dao.upsert(
                            AlarmEntity(
                                label = label,
                                triggerAtMillis = triggerAt,
                                enabled = true,
                                repeatType = repeatType
                            )
                        )
                    }
                    scheduler.schedule(
                        AlarmEntity(
                            id = newId,
                            label = label,
                            triggerAtMillis = triggerAt,
                            enabled = true,
                            repeatType = repeatType
                        )
                    )
                    showCreateDialog = false
                }
            }
        )
    }
}

@Composable
private fun AlarmRow(
    alarm: AlarmEntity,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.getDefault())
            .format(Date(alarm.triggerAtMillis))
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alarm.label.ifBlank { "Alarm" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(dateText, style = MaterialTheme.typography.bodyMedium)
                }
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            }
            TextButton(onClick = onDelete) {
                Text("Delete")
            }
        }
    }
}

@Composable
private fun CreateAlarmDialog(
    onDismiss: () -> Unit,
    onSave: (String, Long, String) -> Unit
) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var repeatType by remember { mutableStateOf("NONE") }
    val repeatOptions = listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    var selectedAt by remember {
        mutableStateOf(Calendar.getInstance().apply { add(Calendar.MINUTE, 2) }.timeInMillis)
    }
    var error by remember { mutableStateOf<String?>(null) }

    val dateText = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())
        .format(Date(selectedAt))
    val timeText = SimpleDateFormat("h:mm a", Locale.getDefault())
        .format(Date(selectedAt))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create alarm") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Alarm label (optional)") },
                    singleLine = true
                )
                TextButton(onClick = {
                    repeatType = repeatOptions[(repeatOptions.indexOf(repeatType) + 1) % repeatOptions.size]
                }) {
                    Text("Repeat: ${repeatType.lowercase().replaceFirstChar { it.uppercase() }} (tap to change)")
                }
                TextButton(onClick = {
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
                }) {
                    Text("Date: $dateText")
                }
                TextButton(onClick = {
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
                }) {
                    Text("Time: $timeText")
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (selectedAt <= System.currentTimeMillis()) {
                    error = "Choose a future date and time."
                } else {
                    onSave(label.trim(), selectedAt, repeatType)
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
