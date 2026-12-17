package com.enralocrain

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.content.Intent
import android.app.AlarmManager
import android.provider.Settings
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.widget.Toast
import android.util.Log
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enralocrain.ai.AiAssistantActivity
import com.enralocrain.alarm.AlarmScheduler
import com.enralocrain.alarm.RecurrenceCalculator
import com.enralocrain.alarm.SnoozeReceiver
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.data.AlarmEntity
import com.enralocrain.data.AlarmBackup
import com.enralocrain.data.GoogleDriveBackup
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * Copies a user-selected audio document into app-private storage.
 * The resulting file URI remains readable by ENRAL after its temporary document
 * grant is revoked, and after device restarts.
 */
private fun copyAlarmAudioIntoPrivateStorage(context: android.content.Context, sourceUri: Uri): Uri {
    val resolver = context.contentResolver
    val displayName = resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }.orEmpty()
    val extension = displayName.substringAfterLast('.', "")
        .lowercase(Locale.ROOT)
        .takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }
        ?: when (resolver.getType(sourceUri)?.lowercase(Locale.ROOT)) {
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/x-m4a" -> "m4a"
            "audio/ogg" -> "ogg"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            "audio/aac" -> "aac"
            else -> "audio"
        }
    val directory = File(context.filesDir, "alarm_audio").apply {
        if (!exists() && !mkdirs()) error("Could not create private audio storage.")
    }
    val destination = File(directory, "alarm_${UUID.randomUUID()}.$extension")
    try {
        val input = resolver.openInputStream(sourceUri) ?: error("The selected audio file could not be opened.")
        input.use { source ->
            destination.outputStream().buffered().use { target ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var totalBytes = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    totalBytes += count
                    require(totalBytes <= 50L * 1024L * 1024L) { "Audio file is larger than the 50 MB import limit." }
                    target.write(buffer, 0, count)
                }
                require(totalBytes > 0L) { "The selected audio file is empty." }
            }
        }
        return Uri.fromFile(destination)
    } catch (error: Exception) {
        destination.delete()
        throw error
    }
}

private val Ink = Color(0xFF17243B)
private val Muted = Color(0xFF718096)
private val Accent = Color(0xFF5267E8)
private val Page = Color(0xFFF5F7FC)
private val CardBorder = Color(0xFFE8ECF5)
private val PaleBlue = Color(0xFFE9EDFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.enralocrain.alarm.AlarmVolumeRecovery.restoreIfPending(this)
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
    val database = remember { AlarmDatabase.getInstance(context) }
    val dao = remember { database.alarmDao() }
    val historyDao = remember { database.alarmHistoryDao() }
    val alarmHistory by historyDao.observeRecent().collectAsState(initial = emptyList())
    val ringCount by historyDao.observeCount("RING").collectAsState(initial = 0)
    val snoozeCount by historyDao.observeCount("SNOOZE").collectAsState(initial = 0)
    val dismissCount by historyDao.observeCount("DISMISS").collectAsState(initial = 0)
    val scheduler = remember { AlarmScheduler(context) }
    val scope = rememberCoroutineScope()
    var pendingRingtoneUri by remember { mutableStateOf<String?>(null) }
    var pendingRingtoneUriY by remember { mutableStateOf<String?>(null) }
    var pickingRingtoneY by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { selectedUri ->
        if (selectedUri != null) {
            val selectedForY = pickingRingtoneY
            scope.launch {
                val copied = runCatching {
                    withContext(Dispatchers.IO) {
                        copyAlarmAudioIntoPrivateStorage(context, selectedUri)
                    }
                }
                copied.onSuccess { privateUri ->
                    if (selectedForY) pendingRingtoneUriY = privateUri.toString()
                    else pendingRingtoneUri = privateUri.toString()
                    Toast.makeText(context, "Audio copied into ENRAL storage. Tap Preview to test it.", Toast.LENGTH_LONG).show()
                }.onFailure { error ->
                    Log.e("EnralRingtonePicker", "Could not copy selected audio into app storage", error)
                    Toast.makeText(context, "Audio could not be imported: ${error.localizedMessage ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val alarms by dao.observeAll().collectAsState(initial = emptyList())
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showHealthDialog by remember { mutableStateOf(false) }
    var healthRefreshKey by remember { mutableStateOf(0) }
    val notificationPermissionGranted = remember(healthRefreshKey) {
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val alarmManager = remember { context.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager }
    val notificationManager = remember { context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager }
    val exactAlarmPermissionGranted = remember(healthRefreshKey) {
        Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
    }
    val fullScreenPermissionGranted = remember(healthRefreshKey) {
        Build.VERSION.SDK_INT < 34 || notificationManager.canUseFullScreenIntent()
    }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showConflictDialog by remember { mutableStateOf(false) }
    var editingAlarm by remember { mutableStateOf<AlarmEntity?>(null) }
    var defaultVibration by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getBoolean("default_vibration", true)) }
    var maximumAlarmVolume by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getBoolean("maximum_alarm_volume", true)) }
    var alarmStartVolume by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt("alarm_start_volume_percent", 15).coerceIn(5, 50).toFloat()) }
    var alarmRampDuration by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt("alarm_volume_ramp_seconds", 12).coerceIn(5, 60).toFloat()) }
    var defaultSnoozeMinutes by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt(SnoozeReceiver.KEY_DEFAULT_SNOOZE_MINUTES, SnoozeReceiver.DEFAULT_SNOOZE_MINUTES).coerceIn(5, 30).toFloat()) }
    var maximumSnoozes by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt(SnoozeReceiver.KEY_MAX_SNOOZES, SnoozeReceiver.DEFAULT_MAX_SNOOZES).coerceIn(1, 10).toFloat()) }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedCategory by remember { mutableStateOf("All") }
    var alarmSearch by remember { mutableStateOf("") }
    var alarmSort by remember { mutableStateOf("Soonest") }
    var pendingRestore by remember { mutableStateOf<List<AlarmEntity>?>(null) }
    var backupMessage by remember { mutableStateOf("Export a backup file or restore alarms from a previous backup.") }
    var driveMessage by remember { mutableStateOf("Google Drive is ready when you connect it.") }
    var driveBusy by remember { mutableStateOf(false) }
    var pendingDriveAction by remember { mutableStateOf("UPLOAD") }

    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                val snapshot = withContext(Dispatchers.IO) { dao.getAll() }
                val json = AlarmBackup.toJson(snapshot)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                        ?: error("Could not open the selected file.")
                }
                snapshot.size
            }
            backupMessage = result.fold({ "Backup saved: $it alarm(s)." }, { "Backup failed: ${it.localizedMessage ?: "unknown error"}" })
            Toast.makeText(context, backupMessage, Toast.LENGTH_LONG).show()
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read the selected file.")
                }
                AlarmBackup.fromJson(json)
            }
            result.onSuccess { pendingRestore = it }.onFailure {
                backupMessage = "Could not read backup: ${it.localizedMessage ?: "invalid file"}"
                Toast.makeText(context, backupMessage, Toast.LENGTH_LONG).show()
            }
        }
    }


    fun runDriveAction(accessToken: String) {
        val action = pendingDriveAction
        driveBusy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (action == "UPLOAD") {
                        val snapshot = dao.getAll()
                        val uploadStatus = GoogleDriveBackup.upload(accessToken, AlarmBackup.toJson(snapshot))
                        "$uploadStatus • ${snapshot.size} alarm(s)."
                    } else {
                        val json = GoogleDriveBackup.downloadLatest(accessToken)
                        val restored = AlarmBackup.fromJson(json)
                        withContext(Dispatchers.Main) { pendingRestore = restored }
                        "Cloud backup found: ${restored.size} alarm(s). Confirm restore to replace this phone's alarms."
                    }
                }
            }
            driveBusy = false
            driveMessage = result.getOrElse { "Google Drive error: ${it.localizedMessage ?: "unknown error"}" }
            Toast.makeText(context, driveMessage, Toast.LENGTH_LONG).show()
        }
    }

    val driveAuthorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            runCatching {
                Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authorization ->
                val token = authorization.accessToken
                if (!token.isNullOrBlank()) runDriveAction(token)
                else {
                    driveBusy = false
                    driveMessage = "Google did not return an access token. Please try again."
                }
            }.onFailure {
                driveBusy = false
                driveMessage = "Google authorization failed: ${it.localizedMessage ?: "cancelled"}"
            }
        } else {
            driveBusy = false
            driveMessage = "Google Drive permission was not granted."
        }
    }

    fun requestDriveAccess(action: String) {
        pendingDriveAction = action
        driveBusy = true
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.appdata")))
            .build()
        Identity.getAuthorizationClient(context).authorize(request)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent != null) {
                        driveAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    } else {
                        driveBusy = false
                        driveMessage = "Google authorization could not be started."
                    }
                } else {
                    val token = authorization.accessToken
                    if (!token.isNullOrBlank()) runDriveAction(token)
                    else {
                        driveBusy = false
                        driveMessage = "Google did not return an access token."
                    }
                }
            }
            .addOnFailureListener { error ->
                driveBusy = false
                driveMessage = "Google Drive authorization failed: ${error.localizedMessage ?: "unknown error"}"
                Toast.makeText(context, driveMessage, Toast.LENGTH_LONG).show()
            }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            dao.getEnabled().forEach { alarm ->
                runCatching {
                    when {
                        alarm.triggerAtMillis > now -> scheduler.schedule(alarm)
                        alarm.repeatType != "NONE" -> {
                            val next = RecurrenceCalculator.nextOccurrence(alarm, now)
                            if (next != null) {
                                val updated = alarm.copy(triggerAtMillis = next)
                                dao.upsert(updated)
                                scheduler.schedule(updated)
                            } else {
                                dao.setEnabled(alarm.id, false)
                                scheduler.cancel(alarm.id)
                            }
                        }                        else -> {
                            dao.setEnabled(alarm.id, false)
                            scheduler.cancel(alarm.id)
                        }
                    }
                }.onFailure { error ->
                    Log.e("EnralMainActivity", "Could not recover alarm id=${alarm.id}", error)
                }
            }
        }
        // Keep the home-screen widget synchronized with the latest alarm data.
        UpcomingAlarmWidgetProvider.refresh(context)
    }

    val statusFilteredAlarms = when (selectedFilter) {
        "Active" -> alarms.filter { it.enabled }
        "Paused" -> alarms.filterNot { it.enabled }
        else -> alarms
    }
    val categoryOptions = (listOf("Work", "Study", "Personal") + alarms.map { it.category })
        .filter { it.isNotBlank() }.distinct().sorted()
    val categoryFilters = listOf("All") + categoryOptions
    val categoryFilteredAlarms = if (selectedCategory == "All") statusFilteredAlarms
        else statusFilteredAlarms.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    val searchTerm = alarmSearch.trim()
    val filteredAlarms = if (searchTerm.isBlank()) categoryFilteredAlarms else categoryFilteredAlarms.filter {
        it.label.contains(searchTerm, ignoreCase = true) ||
            it.category.contains(searchTerm, ignoreCase = true) ||
            it.repeatType.contains(searchTerm, ignoreCase = true) ||
            it.repeatDays.contains(searchTerm, ignoreCase = true)
    }
    val sortedAlarms = when (alarmSort) {
        "Latest" -> filteredAlarms.sortedByDescending { it.triggerAtMillis }
        "Name A–Z" -> filteredAlarms.sortedBy { it.label.lowercase(Locale.getDefault()) }
        "Category" -> filteredAlarms.sortedWith(compareBy<AlarmEntity> { it.category.lowercase(Locale.getDefault()) }.thenBy { it.triggerAtMillis })
        "Oldest" -> filteredAlarms.sortedBy { it.id }
        else -> filteredAlarms.sortedBy { it.triggerAtMillis }
    }
    val nextAlarm = alarms.filter {
        it.enabled && it.triggerAtMillis > System.currentTimeMillis()
    }.minByOrNull { it.triggerAtMillis }
    val upcomingForConflicts = alarms.filter { it.enabled && it.triggerAtMillis > System.currentTimeMillis() }
        .sortedBy { it.triggerAtMillis }
    val alarmConflicts = buildList {
        for (i in upcomingForConflicts.indices) {
            for (j in i + 1 until upcomingForConflicts.size) {
                val first = upcomingForConflicts[i]
                val second = upcomingForConflicts[j]
                if (second.triggerAtMillis - first.triggerAtMillis <= 5 * 60_000L) add(first to second)
                else break
            }
        }
    }

    fun duplicateAlarm(alarm: AlarmEntity) {
        scope.launch {
            val nextTime = maxOf(alarm.triggerAtMillis, System.currentTimeMillis() + 5 * 60_000L) + 5 * 60_000L
            val copy = alarm.copy(id = 0L, label = (alarm.label.ifBlank { "Alarm" } + " (Copy)").take(60), triggerAtMillis = nextTime)
            val newId = withContext(Dispatchers.IO) { dao.upsert(copy) }
            scheduler.schedule(copy.copy(id = newId))
            UpcomingAlarmWidgetProvider.refresh(context)
            Toast.makeText(context, "Alarm duplicated", Toast.LENGTH_SHORT).show()
        }
    }

    fun setAllAlarmsEnabled(enabled: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) {
                alarms.forEach { alarm ->
                    dao.setEnabled(alarm.id, enabled)
                    if (enabled) scheduler.schedule(alarm.copy(enabled = true)) else scheduler.cancel(alarm.id)
                }
            }
            UpcomingAlarmWidgetProvider.refresh(context)
            Toast.makeText(context, if (enabled) "All alarms enabled" else "All alarms paused", Toast.LENGTH_SHORT).show()
        }
    }

    fun skipNextOccurrence(alarm: AlarmEntity) {
        if (!alarm.enabled || alarm.repeatType == "NONE") return
        scope.launch {
            val next = RecurrenceCalculator.nextOccurrence(alarm, alarm.triggerAtMillis)
            if (next == null) {
                Toast.makeText(context, "No next occurrence could be calculated", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val updated = alarm.copy(triggerAtMillis = next)
            withContext(Dispatchers.IO) { dao.upsert(updated) }
            scheduler.schedule(updated)
            UpcomingAlarmWidgetProvider.refresh(context)
            Toast.makeText(context, "Next occurrence skipped", Toast.LENGTH_SHORT).show()
        }
    }

    fun saveAlarm(label: String, triggerAt: Long, repeatType: String, ringtoneUri: String?, vibrationEnabled: Boolean, repeatDays: String = "", repeatInterval: Int = 1, existingId: Long = 0L, category: String = "Personal", ringtoneUriY: String? = null) {
        scope.launch {
            try {
                val weekdayKeys = mapOf(
                    Calendar.MONDAY to "MON", Calendar.TUESDAY to "TUE",
                    Calendar.WEDNESDAY to "WED", Calendar.THURSDAY to "THU",
                    Calendar.FRIDAY to "FRI", Calendar.SATURDAY to "SAT", Calendar.SUNDAY to "SUN"
                )
                val effectiveTriggerAt = Calendar.getInstance().apply {
                    timeInMillis = triggerAt
                    if (repeatType == "WEEKLY" && repeatDays.isNotBlank()) {
                        val selected = repeatDays.split(",").toSet()
                        var attempts = 0
                        while ((weekdayKeys[get(Calendar.DAY_OF_WEEK)] ?: "") !in selected && attempts < 7) {
                            add(Calendar.DAY_OF_YEAR, 1)
                            attempts++
                        }
                    }
                }.timeInMillis
                val anchorCalendar = Calendar.getInstance().apply { timeInMillis = effectiveTriggerAt }
                val anchorDay = anchorCalendar.get(Calendar.DAY_OF_MONTH)
                val anchorMonth = anchorCalendar.get(Calendar.MONTH)
                val alarm = AlarmEntity(
                    id = existingId,
                    label = label,
                    triggerAtMillis = effectiveTriggerAt,
                    enabled = true,
                    repeatType = repeatType,
                    repeatDays = repeatDays,
                    repeatInterval = repeatInterval.coerceIn(1, 365),
                    ringtoneUri = ringtoneUri,
                    ringtoneUriY = ringtoneUriY,
                    vibrationEnabled = vibrationEnabled,
                    recurrenceDayOfMonth = anchorDay,
                    recurrenceMonth = anchorMonth,
                    category = category
                )
                val newId = withContext(Dispatchers.IO) { dao.upsert(alarm) }
                val savedAlarm = alarm.copy(id = if (existingId != 0L) existingId else newId)
                val schedulingError = runCatching { scheduler.schedule(savedAlarm) }.exceptionOrNull()
                UpcomingAlarmWidgetProvider.refresh(context)
                if (schedulingError == null) {
                    Toast.makeText(context, "Alarm saved and scheduled", Toast.LENGTH_LONG).show()
                } else {
                    Log.e("EnralMainActivity", "Alarm saved but scheduling failed (id=${savedAlarm.id})", schedulingError)
                    Toast.makeText(context, "Alarm saved, but scheduling failed: ${schedulingError.localizedMessage ?: "check exact-alarm permission"}", Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                Log.e("EnralMainActivity", "Could not save alarm", error)
                Toast.makeText(context, "Alarm was not saved: ${error.localizedMessage ?: error.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            }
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
            Column(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ENRAL OCRAIN", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
                        Text("TIME, ORGANIZED BEAUTIFULLY.", color = Muted, fontSize = 9.sp, letterSpacing = 1.35.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(color = PaleBlue, shape = RoundedCornerShape(14.dp)) {
                        Text("V 1.0", color = Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showHistoryDialog = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                        Text("History", color = Accent, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { context.startActivity(Intent(context, AiAssistantActivity::class.java)) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                        Text("✦ AI Assistant", color = Accent, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { showSettingsDialog = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                        Text("Settings", color = Accent, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = Ink),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF17243B), Color(0xFF344D83), Color(0xFF5267E8))))
                    .padding(22.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✦  YOUR NEXT ALARM", color = Color(0xFFD8DEFF), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Spacer(Modifier.weight(1f))
                        Surface(color = Color(0x33FFFFFF), shape = RoundedCornerShape(50)) {
                            Text("LIVE SCHEDULE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                    if (nextAlarm == null) {
                        Text("Nothing scheduled", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Text("Set an alarm and keep your day on track.", color = Color(0xFFD0D7E8), fontSize = 13.sp)
                    } else {
                        Text(
                            SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(nextAlarm.triggerAtMillis)),
                            color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(nextAlarm.triggerAtMillis)),
                            color = Color(0xFFD0D7E8), fontSize = 14.sp
                        )
                        Text(nextAlarm.label.ifBlank { "Alarm" }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                DashboardStatCard("TOTAL", alarms.size.toString(), "Saved alarms", Modifier.weight(1f), Color(0xFFEAF0FF))
                DashboardStatCard("ACTIVE", alarms.count { it.enabled }.toString(), "Running", Modifier.weight(1f), Color(0xFFE8F7F0))
                DashboardStatCard("PAUSED", alarms.count { !it.enabled }.toString(), "On hold", Modifier.weight(1f), Color(0xFFFFF3E7))
            }
        }
        if (alarmConflicts.isNotEmpty()) {
            item {
                OutlinedButton(onClick = { showConflictDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("⚠  " + alarmConflicts.size + " possible alarm conflict(s) — Review", color = Color(0xFFB36A20))
                }
            }
        }
        item {            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("QUICK SET", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickSetButton("In 5 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 5 * 60_000L, "NONE", null, defaultVibration)
                    }
                    QuickSetButton("In 10 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 10 * 60_000L, "NONE", null, defaultVibration)
                    }
                    QuickSetButton("In 15 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 15 * 60_000L, "NONE", null, defaultVibration)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickSetButton("In 30 min", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 30 * 60_000L, "NONE", null, defaultVibration)
                    }
                    QuickSetButton("In 1 hour", Modifier.weight(1f)) {
                        saveAlarm("Quick alarm", System.currentTimeMillis() + 60 * 60_000L, "NONE", null, defaultVibration)
                    }
                    QuickSetButton("Tomorrow 7 AM", Modifier.weight(1.35f)) {
                        val tomorrow = Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, 7)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        saveAlarm("Morning alarm", tomorrow.timeInMillis, "NONE", null, defaultVibration)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Your schedule", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${alarms.size} alarms  •  ${alarms.count { it.enabled }} active  •  ${alarms.count { !it.enabled }} paused", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { selectedFilter = "All" }) { Text("Reset filter", color = Accent) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { setAllAlarmsEnabled(true) }, modifier = Modifier.weight(1f)) { Text("Enable all", fontSize = 11.sp) }
                OutlinedButton(onClick = { setAllAlarmsEnabled(false) }, modifier = Modifier.weight(1f)) { Text("Pause all", fontSize = 11.sp) }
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
            OutlinedTextField(
                value = alarmSearch,
                onValueChange = { alarmSearch = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search alarms") },
                placeholder = { Text("Name, category or repeat type") },
                shape = RoundedCornerShape(14.dp)
            )
            Text("SORT BY", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Soonest", "Latest", "Name A–Z", "Category", "Oldest").forEach { option ->
                    FilterChip(selected = alarmSort == option, onClick = { alarmSort = option }, label = { Text(option, fontSize = 11.sp) })
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(categoryFilters, key = { it }) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category, fontSize = 11.sp) }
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
            items(sortedAlarms, key = { it.id }) { alarm ->
                AlarmCard(
                    alarm = alarm,
                    onToggle = { enabled ->
                        scope.launch {
                            withContext(Dispatchers.IO) { dao.setEnabled(alarm.id, enabled) }
                            if (enabled) scheduler.schedule(alarm.copy(enabled = true))
                            else scheduler.cancel(alarm.id)
                            UpcomingAlarmWidgetProvider.refresh(context)
                        }
                    },
                    onDuplicate = { duplicateAlarm(alarm) },
                    onSkipNext = { skipNextOccurrence(alarm) },
                    onEdit = {
                        editingAlarm = alarm
                        pendingRingtoneUri = alarm.ringtoneUri
                        pendingRingtoneUriY = alarm.ringtoneUriY
                        showCreateDialog = true
                    },
                    onDelete = {
                        scope.launch {
                            scheduler.cancel(alarm.id)
                            withContext(Dispatchers.IO) { dao.delete(alarm.id) }
                            UpcomingAlarmWidgetProvider.refresh(context)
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
            initialAlarm = editingAlarm,
            defaultVibration = defaultVibration,
            ringtoneUri = pendingRingtoneUri,
            ringtoneUriY = pendingRingtoneUriY,
            onDismiss = { showCreateDialog = false; editingAlarm = null; pendingRingtoneUri = null; pendingRingtoneUriY = null },
            onSave = { label, triggerAt, repeatType, repeatDays, repeatInterval, ringtoneUri, ringtoneUriY, vibrationEnabled, category ->
                val oldId = editingAlarm?.id ?: 0L
                if (oldId != 0L) scheduler.cancel(oldId)
                saveAlarm(label, triggerAt, repeatType, ringtoneUri, vibrationEnabled, repeatDays, repeatInterval, oldId, category, ringtoneUriY)
                showCreateDialog = false
                editingAlarm = null
                pendingRingtoneUri = null
                pendingRingtoneUriY = null
            },
            onPickRingtoneX = {
                pickingRingtoneY = false
                audioFilePickerLauncher.launch(arrayOf("audio/*"))
            },
            onPickRingtoneY = {
                pickingRingtoneY = true
                audioFilePickerLauncher.launch(arrayOf("audio/*"))
            }
        )
    }

    if (pendingRestore != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup?", color = Ink, fontWeight = FontWeight.Bold) },
            text = { Text("This will replace all ${alarms.size} alarm(s) currently on this phone with ${pendingRestore!!.size} alarm(s) from the backup.", color = Ink) },
            confirmButton = {
                Button(onClick = {
                    val restored = pendingRestore.orEmpty()
                    pendingRestore = null
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) { alarms.forEach { scheduler.cancel(it.id) }; dao.replaceAll(restored) }
                            withContext(Dispatchers.IO) { restored.filter { it.enabled }.forEach(scheduler::schedule) }
                            UpcomingAlarmWidgetProvider.refresh(context)
                        }
                        backupMessage = if (result.isSuccess) "Restore complete: ${restored.size} alarm(s)." else "Restore failed: ${result.exceptionOrNull()?.localizedMessage ?: "unknown error"}"
                        Toast.makeText(context, backupMessage, Toast.LENGTH_LONG).show()
                    }
                }) { Text("Replace alarms") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }

    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Alarm History", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Rang: $ringCount   •   Snoozed: $snoozeCount   •   Dismissed: $dismissCount", color = Muted, fontSize = 12.sp)
                    if (alarmHistory.isEmpty()) {
                        Text("Abhi tak koi alarm activity record nahi hui.", color = Muted, fontSize = 13.sp)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(alarmHistory, key = { it.id }) { entry ->
                                Column(modifier = Modifier.fillMaxWidth().background(Page, RoundedCornerShape(12.dp)).padding(10.dp)) {
                                    Text(entry.label, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(
                                        entry.eventType + " • " + SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(entry.timestampMillis)),
                                        color = Muted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Done") } },
            dismissButton = {
                if (alarmHistory.isNotEmpty()) TextButton(onClick = {
                    scope.launch { withContext(Dispatchers.IO) { historyDao.clearAll() } }
                }) { Text("Clear history") }
            }
        )
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Settings", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("DEFAULTS FOR NEW ALARMS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vibration by default", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("Used for quick alarms and newly created alarms.", color = Muted, fontSize = 12.sp)
                        }
                        Switch(checked = defaultVibration, onCheckedChange = {
                            defaultVibration = it
                            context.getSharedPreferences("enral_settings", 0).edit().putBoolean("default_vibration", it).apply()
                        })
                    }
                    Text("Existing alarms keep their own sound and vibration settings.", color = Muted, fontSize = 12.sp)
                    OutlinedButton(onClick = { showHealthDialog = true }, modifier = Modifier.fillMaxWidth()) {                        Text("Alarm Health & Permissions")
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Text("ALARM VOLUME", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Maximum volume by default", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("Sets the alarm audio stream to its maximum while ringing, then restores the previous level.", color = Muted, fontSize = 12.sp)
                        }
                        Switch(checked = maximumAlarmVolume, onCheckedChange = {
                            maximumAlarmVolume = it
                            context.getSharedPreferences("enral_settings", 0).edit().putBoolean("maximum_alarm_volume", it).apply()
                        })
                    }
                    Text("GRADUAL VOLUME (used when maximum mode is OFF)", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Starting volume: ${alarmStartVolume.toInt()}%", color = Ink, fontSize = 13.sp)
                    Slider(value = alarmStartVolume, onValueChange = {
                        alarmStartVolume = it
                        context.getSharedPreferences("enral_settings", 0).edit().putInt("alarm_start_volume_percent", it.toInt()).apply()
                    }, valueRange = 5f..50f, steps = 8)
                    Text("Reach full volume in ${alarmRampDuration.toInt()} seconds", color = Ink, fontSize = 13.sp)
                    Slider(value = alarmRampDuration, onValueChange = {
                        alarmRampDuration = it
                        context.getSharedPreferences("enral_settings", 0).edit().putInt("alarm_volume_ramp_seconds", it.toInt()).apply()
                    }, valueRange = 5f..60f, steps = 10)
                    Text("Applies to alarms started after saving these settings.", color = Muted, fontSize = 11.sp)
                    androidx.compose.material3.HorizontalDivider()
                    Text("SMART SNOOZE MANAGER", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Default snooze: ${defaultSnoozeMinutes.toInt()} minutes", color = Ink, fontSize = 13.sp)
                    Slider(value = defaultSnoozeMinutes, onValueChange = {
                        defaultSnoozeMinutes = it
                        context.getSharedPreferences("enral_settings", 0).edit()
                            .putInt(SnoozeReceiver.KEY_DEFAULT_SNOOZE_MINUTES, it.toInt()).apply()
                    }, valueRange = 5f..30f, steps = 4)
                    Text("Maximum snoozes per ringing: ${maximumSnoozes.toInt()}", color = Ink, fontSize = 13.sp)
                    Slider(value = maximumSnoozes, onValueChange = {
                        maximumSnoozes = it
                        context.getSharedPreferences("enral_settings", 0).edit()
                            .putInt(SnoozeReceiver.KEY_MAX_SNOOZES, it.toInt()).apply()
                    }, valueRange = 1f..10f, steps = 8)
                    Text("The limit resets when the next scheduled alarm occurrence rings.", color = Muted, fontSize = 11.sp)
                    androidx.compose.material3.HorizontalDivider()
                    Text("BACKUP & RESTORE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { exportBackupLauncher.launch("enral-ocrain-backup.json") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Export backup (JSON)")
                    }
                    OutlinedButton(onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Restore from backup")
                    }
                    Text(backupMessage, color = Muted, fontSize = 11.sp)
                    Text("Restore replaces the alarms currently saved on this phone.", color = Color(0xFFB36A20), fontSize = 11.sp)
                    androidx.compose.material3.HorizontalDivider()
                    Text("GOOGLE DRIVE CLOUD BACKUP", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { requestDriveAccess("UPLOAD") }, enabled = !driveBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (driveBusy) "Please wait..." else "Back up to Google Drive")
                    }
                    OutlinedButton(onClick = { requestDriveAccess("RESTORE") }, enabled = !driveBusy, modifier = Modifier.fillMaxWidth()) {
                        Text("Restore from Google Drive")
                    }
                    Text(driveMessage, color = Muted, fontSize = 11.sp)
                    Text("Uses private Google app storage. Permission is requested only when you tap a Drive action.", color = Muted, fontSize = 10.sp)
                    Text("ENRAL OCRAIN • Android 8 and above", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Done") } }
        )
    }

    if (showConflictDialog) {
        AlertDialog(
            onDismissRequest = { showConflictDialog = false },
            title = { Text("Alarm Conflict Check", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("These enabled alarms are scheduled within five minutes of each other:")
                    alarmConflicts.take(20).forEach { pair ->
                        val first = pair.first
                        val second = pair.second
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                first.label.ifBlank { "Alarm #" + first.id } + " • " + SimpleDateFormat("EEE, d MMM  h:mm a", Locale.getDefault()).format(Date(first.triggerAtMillis)),
                                color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp
                            )
                            Text(
                                "↳ " + second.label.ifBlank { "Alarm #" + second.id } + " • " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(second.triggerAtMillis)),
                                color = Muted, fontSize = 12.sp
                            )
                        }
                    }
                    if (alarmConflicts.size > 20) Text("Showing first 20 conflicts.", color = Muted, fontSize = 11.sp)
                    Text("Review the times and edit any alarms that should not overlap.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showConflictDialog = false }) { Text("Done") } }
        )
    }

    if (showHealthDialog) {
        AlertDialog(
            onDismissRequest = { showHealthDialog = false },
            title = { Text("Alarm Health Monitor", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Notifications: ${if (notificationPermissionGranted) "Enabled" else "Needs permission"}",
                        color = if (notificationPermissionGranted) Color(0xFF23834A) else Color(0xFFB36A20)
                    )
                    Text(
                        "Exact alarms: ${if (exactAlarmPermissionGranted) "Available" else "Needs permission"}",
                        color = if (exactAlarmPermissionGranted) Color(0xFF23834A) else Color(0xFFB36A20)
                    )
                    Text(
                        "Full-screen alerts: ${if (fullScreenPermissionGranted) "Available" else "Needs permission"}",
                        color = if (fullScreenPermissionGranted) Color(0xFF23834A) else Color(0xFFB36A20)
                    )
                    if (!notificationPermissionGranted) {
                        OutlinedButton(
                            onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Enable notifications") }
                    }
                    if (!exactAlarmPermissionGranted && Build.VERSION.SDK_INT >= 31) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Allow exact alarms") }
                    }
                    if (!fullScreenPermissionGranted && Build.VERSION.SDK_INT >= 34) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Allow full-screen alerts") }
                    }
                    OutlinedButton(onClick = { healthRefreshKey++ }, modifier = Modifier.fillMaxWidth()) {
                        Text("Refresh permission status")
                    }
                    Text(
                        "Battery saver and device-specific background restrictions can still affect alarm delivery.",
                        color = Muted,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showHealthDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun DashboardStatCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier, tint: Color) {
    Card(modifier = modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Surface(color = tint, shape = RoundedCornerShape(7.dp)) {
                Text(title, color = Ink, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
            }
            Text(value, color = Ink, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun QuickSetButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(15.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFDCE3F5)),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 5.dp, vertical = 4.dp)) {
        Text(label, color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AlarmCard(alarm: AlarmEntity, onToggle: (Boolean) -> Unit, onDuplicate: () -> Unit, onSkipNext: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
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
        shape = RoundedCornerShape(23.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (alarm.enabled) Color(0xFFE1E8FA) else CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = if (alarm.enabled) 2.dp else 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(timeText, color = if (alarm.enabled) Ink else Muted, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                        Text(amPm, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Text(alarm.label.ifBlank { "Alarm" }, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("◷  $dateText", color = Muted, fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(checked = alarm.enabled, onCheckedChange = onToggle, modifier = Modifier.size(52.dp))
                    Text(if (alarm.enabled) "ON" else "OFF", color = if (alarm.enabled) Accent else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = PaleBlue, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        alarm.category,
                        color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
                Surface(color = PaleBlue, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        alarm.repeatType.lowercase().replaceFirstChar { it.uppercase() },
                        color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDuplicate) { Text("Copy", color = Accent) }
                if (alarm.repeatType != "NONE" && alarm.enabled) TextButton(onClick = onSkipNext) { Text("Skip next", color = Accent) }
                TextButton(onClick = onEdit) { Text("Edit", color = Accent) }
                TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFCF5260)) }
            }
        }
    }
}

@Composable
private fun CreateAlarmDialog(
    initialAlarm: AlarmEntity?,
    defaultVibration: Boolean,
    ringtoneUri: String?,
    ringtoneUriY: String?,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, String, Int, String?, String?, Boolean, String) -> Unit,
    onPickRingtoneX: () -> Unit,
    onPickRingtoneY: () -> Unit
) {
    val context = LocalContext.current
    var label by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.label.orEmpty()) }
    var repeatType by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.repeatType ?: "NONE") }
    var repeatInterval by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.repeatInterval?.coerceIn(1, 4) ?: 1) }
    var category by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.category ?: "Personal") }
    var vibrationEnabled by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.vibrationEnabled ?: defaultVibration) }
    val repeatOptions = listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    var selectedAt by remember(initialAlarm?.id) {
        mutableStateOf(initialAlarm?.triggerAtMillis ?: Calendar.getInstance().apply { add(Calendar.MINUTE, 2) }.timeInMillis)
    }
    val weekdayOptions = listOf("MON" to "M", "TUE" to "T", "WED" to "W", "THU" to "T", "FRI" to "F", "SAT" to "S", "SUN" to "S")
    val initialWeekday = Calendar.getInstance().apply { timeInMillis = selectedAt }.get(Calendar.DAY_OF_WEEK)
    val weekdayKeys = mapOf(Calendar.MONDAY to "MON", Calendar.TUESDAY to "TUE", Calendar.WEDNESDAY to "WED", Calendar.THURSDAY to "THU", Calendar.FRIDAY to "FRI", Calendar.SATURDAY to "SAT", Calendar.SUNDAY to "SUN")
    var selectedDays by remember(initialAlarm?.id) {
        mutableStateOf(initialAlarm?.repeatDays?.split(",")?.filter { it in weekdayOptions.map { option -> option.first } }?.toSet()
            ?.takeIf { it.isNotEmpty() } ?: setOf(weekdayKeys[initialWeekday] ?: "MON"))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewingRingtone by remember { mutableStateOf<String?>(null) }

    fun stopRingtonePreview() {
        val oldPlayer = previewPlayer
        previewPlayer = null
        previewingRingtone = null
        if (oldPlayer != null) {
            runCatching { if (oldPlayer.isPlaying) oldPlayer.stop() }
            runCatching { oldPlayer.reset() }
            runCatching { oldPlayer.release() }
        }
    }

    fun previewAlarmSound(selectedUri: String?, label: String) {
        stopRingtonePreview()
        val uri = selectedUri?.let(Uri::parse)
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (uri == null) {
            Toast.makeText(context, "No alarm ringtone is available on this phone.", Toast.LENGTH_LONG).show()
            return
        }

        val player = MediaPlayer()
        previewPlayer = player
        try {
            player.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(context, uri)
            player.setOnPreparedListener { prepared ->
                if (previewPlayer !== prepared) {
                    runCatching { prepared.release() }
                    return@setOnPreparedListener
                }
                prepared.setVolume(1f, 1f)
                prepared.start()
                previewingRingtone = label
            }
            player.setOnCompletionListener { completed ->
                if (previewPlayer === completed) {
                    previewPlayer = null
                    previewingRingtone = null
                }
                runCatching { completed.release() }
            }
            player.setOnErrorListener { failed, what, extra ->
                if (previewPlayer === failed) {
                    previewPlayer = null
                    previewingRingtone = null
                }
                runCatching { failed.release() }
                Toast.makeText(
                    context,
                    "Preview failed (audio error $what/$extra). Check the selected ringtone.",
                    Toast.LENGTH_LONG
                ).show()
                true
            }
            player.prepareAsync()
        } catch (error: Exception) {
            if (previewPlayer === player) {
                previewPlayer = null
                previewingRingtone = null
            }
            runCatching { player.release() }
            Toast.makeText(
                context,
                "Preview failed: ${error.localizedMessage ?: error.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
            Log.e("EnralRingtonePreview", "Could not preview selected ringtone", error)
        }
    }

    DisposableEffect(previewPlayer) {
        onDispose {
            val player = previewPlayer
            if (player != null) {
                runCatching { if (player.isPlaying) player.stop() }
                runCatching { player.release() }
            }
        }
    }

    val dateText = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(selectedAt))
    val timeText = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(selectedAt))

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (initialAlarm == null) "Create alarm" else "Edit alarm", color = Ink, fontWeight = FontWeight.Bold)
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
                Text("CATEGORY", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(24) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Category name") },
                    placeholder = { Text("e.g. Fitness, Family, Projects") },
                    shape = RoundedCornerShape(14.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Work", "Study", "Personal").forEach { option ->
                        FilterChip(
                            selected = category.equals(option, ignoreCase = true),
                            onClick = { category = option },
                            label = { Text(option, fontSize = 11.sp) }
                        )
                    }
                }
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
                Text("DUAL ALARM SOUND", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onPickRingtoneX, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ringtoneUri == null) "♫  Ringtone X • System default" else "♫  Ringtone X • Custom selected")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { previewAlarmSound(ringtoneUri, "X") },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (previewingRingtone == "X") "Playing X…" else "▶ Preview X") }
                    OutlinedButton(
                        onClick = { previewAlarmSound(ringtoneUriY, "Y") },
                        modifier = Modifier.weight(1f),
                        enabled = ringtoneUriY != null
                    ) { Text(if (previewingRingtone == "Y") "Playing Y…" else "▶ Preview Y") }
                }
                OutlinedButton(onClick = onPickRingtoneY, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ringtoneUriY == null) "♫  Ringtone Y • Not selected (optional)" else "♫  Ringtone Y • Custom selected")
                }
                if (previewingRingtone != null) {
                    TextButton(onClick = { stopRingtonePreview() }, modifier = Modifier.fillMaxWidth()) {
                        Text("■ Stop ringtone preview")
                    }
                }
                Text("When Y is selected, the complete X and Y sounds alternate until you dismiss the alarm.", color = Muted, fontSize = 11.sp)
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
                if (repeatType == "DAILY" || repeatType == "WEEKLY") {
                    Text(if (repeatType == "DAILY") "REPEAT EVERY (DAYS)" else "REPEAT EVERY (WEEKS)", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        (1..4).forEach { interval ->
                            FilterChip(selected = repeatInterval == interval, onClick = { repeatInterval = interval }, label = { Text(if (interval == 1) "Every" else "Every $interval", fontSize = 11.sp) })
                        }
                    }
                }
                if (repeatType == "WEEKLY") {
                    Text("REPEAT ON", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        weekdayOptions.forEach { (key, shortLabel) ->
                            FilterChip(
                                selected = key in selectedDays,
                                onClick = { selectedDays = if (key in selectedDays) selectedDays - key else selectedDays + key },
                                label = { Text(shortLabel, fontSize = 11.sp) }
                            )
                        }
                    }
                    Text(
                        if (selectedDays.isEmpty()) "Select at least one day." else "Repeats: " + weekdayOptions.filter { it.first in selectedDays }.joinToString(", ") { it.first.lowercase().replaceFirstChar { c -> c.uppercase() } },
                        color = if (selectedDays.isEmpty()) MaterialTheme.colorScheme.error else Muted,
                        fontSize = 11.sp
                    )
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedAt <= System.currentTimeMillis()) error = "Please choose a future date and time."
                    else if (repeatType == "WEEKLY" && selectedDays.isEmpty()) error = "Select at least one weekday."
                    else if (category.isBlank()) error = "Enter a category name."
                    else onSave(label.trim(), selectedAt, repeatType, selectedDays.sorted().joinToString(","), repeatInterval, ringtoneUri, ringtoneUriY, vibrationEnabled, category.trim())
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text(if (initialAlarm == null) "Save alarm" else "Update alarm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}