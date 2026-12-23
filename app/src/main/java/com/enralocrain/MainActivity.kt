package com.enralocrain

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.content.Intent
import android.app.AlarmManager
import android.provider.Settings
import android.media.RingtoneManager
import android.widget.Toast
import android.util.Log
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.DisposableEffect
import com.enralocrain.ai.AiAssistantActivity
import com.enralocrain.ai.OpenRouterClient
import com.enralocrain.alarm.AlarmScheduler
import com.enralocrain.alarm.BuiltInRingtoneCatalog
import com.enralocrain.alarm.BuiltInTonePlayer
import com.enralocrain.alarm.RecurrenceCalculator
import com.enralocrain.alarm.SnoozeReceiver
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.data.AlarmEntity
import com.enralocrain.data.AlarmBackup
import com.enralocrain.data.GoogleDriveBackup
import com.enralocrain.data.DropboxBackup
import com.enralocrain.data.DropboxOAuth
import com.enralocrain.security.CredentialVault
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import com.enralocrain.ui.theme.EnralTheme
import com.enralocrain.ui.theme.NextAlarmCountdown
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink: Color @Composable get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Page: Color @Composable get() = MaterialTheme.colorScheme.background
private val CardBorder: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val PaleBlue: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val preferences = remember { getSharedPreferences("enral_settings", MODE_PRIVATE) }
            var darkTheme by remember {
                mutableStateOf(preferences.getBoolean("dark_theme", false))
            }
            var accentName by remember {
                mutableStateOf(preferences.getString("accent_name", "Blue") ?: "Blue")
            }
            EnralTheme(darkTheme = darkTheme, accentName = accentName) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AlarmHome(
                        darkTheme = darkTheme,
                        onDarkThemeChange = { enabled ->
                            darkTheme = enabled
                            preferences.edit().putBoolean("dark_theme", enabled).apply()
                        },
                        accentName = accentName,
                        onAccentChange = { selected ->
                            accentName = selected
                            preferences.edit().putString("accent_name", selected).apply()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmHome(
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    accentName: String,
    onAccentChange: (String) -> Unit
) {
    val context = LocalContext.current
    val database = remember { AlarmDatabase.getInstance(context) }
    val dao = remember { database.alarmDao() }
    val historyDao = remember { database.alarmHistoryDao() }
    val alarmHistory by historyDao.observeRecent().collectAsState(initial = emptyList())
    var historySearch by remember { mutableStateOf("") }
    var historyEventFilter by remember { mutableStateOf("All") }
    var confirmClearHistory by remember { mutableStateOf(false) }
    val ringCount by historyDao.observeCount("RING").collectAsState(initial = 0)
    val snoozeCount by historyDao.observeCount("SNOOZE").collectAsState(initial = 0)
    val dismissCount by historyDao.observeCount("DISMISS").collectAsState(initial = 0)
    val scheduler = remember { AlarmScheduler(context) }
    val scope = rememberCoroutineScope()
    var pendingRingtoneUri by remember { mutableStateOf<String?>(null) }
    var healthRefreshKey by remember { mutableStateOf(0) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { healthRefreshKey++ }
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
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showHealthDialog by remember { mutableStateOf(false) }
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
    var alarmStartVolume by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt("alarm_start_volume_percent", 100).coerceIn(5, 100).toFloat()) }
    var alarmRampDuration by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt("alarm_volume_ramp_seconds", 12).coerceIn(5, 60).toFloat()) }
    var defaultSnoozeMinutes by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt(SnoozeReceiver.KEY_DEFAULT_SNOOZE_MINUTES, SnoozeReceiver.DEFAULT_SNOOZE_MINUTES).coerceIn(5, 30).toFloat()) }
    var maximumSnoozes by remember { mutableStateOf(context.getSharedPreferences("enral_settings", 0).getInt(SnoozeReceiver.KEY_MAX_SNOOZES, SnoozeReceiver.DEFAULT_MAX_SNOOZES).coerceIn(1, 10).toFloat()) }
    var selectedTab by remember { mutableStateOf("Home") }
    var pendingBulkEnabled by remember { mutableStateOf<Boolean?>(null) }
    var selectedAlarmIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var pendingSelectedEnabled by remember { mutableStateOf<Boolean?>(null) }
    var showSelectedDeleteConfirm by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedCategory by remember { mutableStateOf("All") }
    var alarmSearch by remember { mutableStateOf("") }
    var alarmSort by remember { mutableStateOf("Soonest") }
    var pendingRestore by remember { mutableStateOf<List<AlarmEntity>?>(null) }
    var backupMessage by remember { mutableStateOf("Export a backup file or restore alarms from a previous backup.") }
    var driveMessage by remember { mutableStateOf("Google Drive is ready when you connect it.") }
    var driveBusy by remember { mutableStateOf(false) }
    var pendingDriveAction by remember { mutableStateOf("UPLOAD") }
    var openRouterKey by remember { mutableStateOf(CredentialVault.get("openrouter_api_key").orEmpty()) }
    var dropboxAppKey by remember { mutableStateOf(CredentialVault.get(DropboxOAuth.KEY_APP).orEmpty()) }
    var dropboxMessage by remember { mutableStateOf(if (CredentialVault.get(DropboxOAuth.KEY_ACCESS).isNullOrBlank()) "Dropbox is not connected." else "Dropbox account connected.") }
    var dropboxBusy by remember { mutableStateOf(false) }
    var openRouterTestBusy by remember { mutableStateOf(false) }
    var openRouterStatus by remember { mutableStateOf("OpenRouter is not tested on this device yet.") }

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
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("Could not read the selected file.")
                    input.use { source ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 5 * 1024 * 1024) { "Backup file exceeds the 5 MB safety limit." }
                            output.write(buffer, 0, count)
                        }
                        output.toString(Charsets.UTF_8.name())
                    }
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

    fun setSelectedAlarmsEnabled(enabled: Boolean) {
        val targets = alarms.filter { it.id in selectedAlarmIds }
        scope.launch {
            withContext(Dispatchers.IO) {
                targets.forEach { alarm ->
                    dao.setEnabled(alarm.id, enabled)
                    if (enabled) scheduler.schedule(alarm.copy(enabled = true)) else scheduler.cancel(alarm.id)
                }
            }
            selectedAlarmIds = emptySet()
            UpcomingAlarmWidgetProvider.refresh(context)
            Toast.makeText(context, if (enabled) "Selected alarms enabled" else "Selected alarms paused", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteSelectedAlarms() {
        val targets = alarms.filter { it.id in selectedAlarmIds }
        scope.launch {
            withContext(Dispatchers.IO) {
                targets.forEach { alarm ->
                    scheduler.cancel(alarm.id)
                    dao.delete(alarm.id)
                }
            }
            selectedAlarmIds = emptySet()
            showSelectedDeleteConfirm = false
            UpcomingAlarmWidgetProvider.refresh(context)
            Toast.makeText(context, "${targets.size} alarm(s) deleted", Toast.LENGTH_SHORT).show()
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

    fun saveAlarm(label: String, triggerAt: Long, repeatType: String, ringtoneUri: String?, vibrationEnabled: Boolean, repeatDays: String = "", repeatInterval: Int = 1, existingId: Long = 0L, category: String = "Personal") {
        scope.launch {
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
            val newId = withContext(Dispatchers.IO) {
                dao.upsert(
                    AlarmEntity(
                        id = existingId,
                        label = label,
                        triggerAtMillis = effectiveTriggerAt,
                        enabled = true,
                        repeatType = repeatType,
                        repeatDays = repeatDays,
                        repeatInterval = repeatInterval.coerceIn(1, 365),
                        ringtoneUri = ringtoneUri,
                        vibrationEnabled = vibrationEnabled,
                        recurrenceDayOfMonth = anchorDay,
                        recurrenceMonth = anchorMonth,
                        category = category
                    )
                )
            }
            scheduler.schedule(
                AlarmEntity(
                    id = if (existingId != 0L) existingId else newId,
                    label = label,
                    triggerAtMillis = effectiveTriggerAt,
                    enabled = true,
                    repeatType = repeatType,
                    repeatDays = repeatDays,
                    repeatInterval = repeatInterval.coerceIn(1, 365),
                    ringtoneUri = ringtoneUri,
                    vibrationEnabled = vibrationEnabled,
                    recurrenceDayOfMonth = anchorDay,
                    recurrenceMonth = anchorMonth,
                    category = category
                )
            )
            UpcomingAlarmWidgetProvider.refresh(context)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 18.dp, top = 22.dp, end = 18.dp, bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selectedTab == "Home") {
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
                        NextAlarmCountdown(
                            triggerAtMillis = nextAlarm.triggerAtMillis,
                            modifier = Modifier.padding(top = 3.dp)
                        )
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
        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ALARM ACTIVITY", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                        Text("All-time activity recorded on this device", color = Muted, fontSize = 10.sp)
                    }
                    TextButton(onClick = { showHistoryDialog = true }) {
                        Text("View history", color = Accent, fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    DashboardStatCard("RINGS", ringCount.toString(), "Alarm alerts", Modifier.weight(1f), Color(0xFFEAF0FF))
                    DashboardStatCard("SNOOZES", snoozeCount.toString(), "Times snoozed", Modifier.weight(1f), Color(0xFFFFF3E7))
                    DashboardStatCard("DISMISSED", dismissCount.toString(), "Dismiss actions", Modifier.weight(1f), Color(0xFFE8F7F0))
                }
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
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Your schedule", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${alarms.size} alarms  •  ${alarms.count { it.enabled }} active  •  ${alarms.count { !it.enabled }} paused", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { selectedFilter = "All"; selectedCategory = "All"; alarmSearch = ""; alarmSort = "Soonest" }) { Text("Reset all", color = Accent) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { pendingBulkEnabled = true }, modifier = Modifier.weight(1f)) { Text("Enable all", fontSize = 11.sp) }
                OutlinedButton(onClick = { pendingBulkEnabled = false }, modifier = Modifier.weight(1f)) { Text("Pause all", fontSize = 11.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (selectedAlarmIds.isEmpty()) "Select alarms for bulk actions" else "${selectedAlarmIds.size} selected", color = if (selectedAlarmIds.isEmpty()) Muted else Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    selectedAlarmIds = if (selectedAlarmIds.size == sortedAlarms.size) emptySet() else sortedAlarms.map { it.id }.toSet()
                }, enabled = sortedAlarms.isNotEmpty()) {
                    Text(if (sortedAlarms.isNotEmpty() && selectedAlarmIds.size == sortedAlarms.size) "Clear" else "Select all", color = Accent)
                }
            }
            if (selectedAlarmIds.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { pendingSelectedEnabled = true }, modifier = Modifier.weight(1f)) { Text("Enable selected", fontSize = 10.sp) }
                    OutlinedButton(onClick = { pendingSelectedEnabled = false }, modifier = Modifier.weight(1f)) { Text("Pause selected", fontSize = 10.sp) }
                    OutlinedButton(onClick = { showSelectedDeleteConfirm = true }, modifier = Modifier.weight(1f)) { Text("Delete", color = Color(0xFFCF5260), fontSize = 10.sp) }
                }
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
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("SORT BY", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${sortedAlarms.size} shown", color = Muted, fontSize = 10.sp)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("Soonest", "Latest", "Name A–Z", "Category", "Oldest"), key = { it }) { option ->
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                    isSelected = alarm.id in selectedAlarmIds,
                    onSelect = { checked -> selectedAlarmIds = if (checked) selectedAlarmIds + alarm.id else selectedAlarmIds - alarm.id },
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
    NavigationBar(
        modifier = Modifier.align(Alignment.BottomCenter),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp
    ) {
        NavigationBarItem(selected = selectedTab == "Home", onClick = { selectedTab = "Home" }, icon = { Text("⌂", fontSize = 20.sp) }, label = { Text("Home") })
        NavigationBarItem(selected = selectedTab == "Alarms", onClick = { selectedTab = "Alarms" }, icon = { Text("◷", fontSize = 20.sp) }, label = { Text("Alarms") })
        NavigationBarItem(selected = selectedTab == "History", onClick = { selectedTab = "History"; showHistoryDialog = true }, icon = { Text("↺", fontSize = 20.sp) }, label = { Text("History") })
        NavigationBarItem(selected = selectedTab == "Settings", onClick = { selectedTab = "Settings"; showSettingsDialog = true }, icon = { Text("⚙", fontSize = 20.sp) }, label = { Text("Settings") })
    }
    }

    if (pendingSelectedEnabled != null) {
        val enablingSelected = pendingSelectedEnabled == true
        AlertDialog(
            onDismissRequest = { pendingSelectedEnabled = null },
            title = { Text(if (enablingSelected) "Enable selected alarms?" else "Pause selected alarms?", color = Ink, fontWeight = FontWeight.Bold) },
            text = { Text("This will affect ${selectedAlarmIds.size} selected alarm(s).", color = Muted) },
            confirmButton = {
                Button(onClick = { setSelectedAlarmsEnabled(enablingSelected); pendingSelectedEnabled = null }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text(if (enablingSelected) "Enable selected" else "Pause selected")
                }
            },
            dismissButton = { TextButton(onClick = { pendingSelectedEnabled = null }) { Text("Cancel", color = Muted) } }
        )
    }

    if (showSelectedDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showSelectedDeleteConfirm = false },
            title = { Text("Delete selected alarms?", color = Ink, fontWeight = FontWeight.Bold) },
            text = { Text("Permanently delete ${selectedAlarmIds.size} selected alarm(s)? Their scheduled alerts will also be cancelled.", color = Muted) },
            confirmButton = { Button(onClick = { deleteSelectedAlarms() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCF5260))) { Text("Delete alarms") } },
            dismissButton = { TextButton(onClick = { showSelectedDeleteConfirm = false }) { Text("Cancel", color = Muted) } }
        )
    }

    if (pendingBulkEnabled != null) {
        val enabling = pendingBulkEnabled == true
        AlertDialog(
            onDismissRequest = { pendingBulkEnabled = null },
            title = { Text(if (enabling) "Enable all alarms?" else "Pause all alarms?", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (enabling) "This will turn on all ${alarms.size} saved alarms, including alarms that are currently paused."
                    else "This will pause all ${alarms.size} saved alarms. You can enable them again at any time.",
                    color = Muted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        setAllAlarmsEnabled(enabling)
                        pendingBulkEnabled = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text(if (enabling) "Enable all" else "Pause all") }
            },
            dismissButton = {
                TextButton(onClick = { pendingBulkEnabled = null }) { Text("Cancel", color = Muted) }
            }
        )
    }

    if (showCreateDialog) {
        CreateAlarmDialog(
            initialAlarm = editingAlarm,
            defaultVibration = defaultVibration,
            ringtoneUri = pendingRingtoneUri ?: editingAlarm?.ringtoneUri,
            onDismiss = { showCreateDialog = false; editingAlarm = null },
            onSave = { label, triggerAt, repeatType, repeatDays, repeatInterval, ringtoneUri, vibrationEnabled, category ->
                val oldId = editingAlarm?.id ?: 0L
                if (oldId != 0L) scheduler.cancel(oldId)
                saveAlarm(label, triggerAt, repeatType, ringtoneUri, vibrationEnabled, repeatDays, repeatInterval, oldId, category)
                showCreateDialog = false
                editingAlarm = null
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
            modifier = Modifier.fillMaxSize(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            shape = RoundedCornerShape(0.dp),
            onDismissRequest = { showHistoryDialog = false; selectedTab = "Home" },
            title = { Text("Alarm History", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Rang: $ringCount   •   Snoozed: $snoozeCount   •   Dismissed: $dismissCount", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = historySearch,
                        onValueChange = { historySearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search alarm history") },
                        placeholder = { Text("Search by alarm name or event") }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("All", "RING", "SNOOZE", "DISMISS")) { event ->
                            FilterChip(
                                selected = historyEventFilter == event,
                                onClick = { historyEventFilter = event },
                                label = { Text(if (event == "All") "All events" else event.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    val visibleHistory = alarmHistory.filter { entry ->
                        (historyEventFilter == "All" || entry.eventType.equals(historyEventFilter, ignoreCase = true)) &&
                            (historySearch.isBlank() || entry.label.contains(historySearch.trim(), ignoreCase = true) || entry.eventType.contains(historySearch.trim(), ignoreCase = true))
                    }
                    if (visibleHistory.isEmpty()) {
                        Text(if (alarmHistory.isEmpty()) "Abhi tak koi alarm activity record nahi hui." else "No history entries match these filters.", color = Muted, fontSize = 13.sp)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(visibleHistory, key = { it.id }) { entry ->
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
            confirmButton = { TextButton(onClick = { showHistoryDialog = false; selectedTab = "Home" }) { Text("Done") } },
            dismissButton = {
                if (alarmHistory.isNotEmpty()) TextButton(onClick = { confirmClearHistory = true }) { Text("Clear history") }
            }
        )
    }

    if (showSettingsDialog) {
        AlertDialog(
            modifier = Modifier.fillMaxSize(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            shape = RoundedCornerShape(0.dp),
            onDismissRequest = { showSettingsDialog = false; selectedTab = "Home" },
            title = { Text("Settings", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("APPEARANCE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dark theme", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("Use a darker navy interface throughout the app.", color = Muted, fontSize = 12.sp)
                        }
                        Switch(checked = darkTheme, onCheckedChange = onDarkThemeChange)
                    }
                    Text("ACCENT COLOR", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Choose the highlight color used across buttons, chips and alarm cards.", color = Muted, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Blue", "Violet", "Teal", "Rose", "Amber")) { option ->
                            FilterChip(
                                selected = accentName == option,
                                onClick = { onAccentChange(option) },
                                label = { Text(option) }
                            )
                        }
                    }
                    androidx.compose.material3.HorizontalDivider()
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
                    Text("GRADUAL ALARM VOLUME", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Starting volume: ${alarmStartVolume.toInt()}%", color = Ink, fontSize = 13.sp)
                    Slider(value = alarmStartVolume, onValueChange = {
                        alarmStartVolume = it
                        context.getSharedPreferences("enral_settings", 0).edit().putInt("alarm_start_volume_percent", it.toInt()).apply()
                    }, valueRange = 5f..100f, steps = 18)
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
                    Text("OPENROUTER AI • FREE MODELS ONLY", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = openRouterKey,
                        onValueChange = { openRouterKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("OpenRouter API key") },
                        placeholder = { Text("sk-or-v1-…") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Button(onClick = {
                        if (openRouterKey.isBlank()) {
                            CredentialVault.remove("openrouter_api_key")
                            Toast.makeText(context, "OpenRouter key cleared.", Toast.LENGTH_SHORT).show()
                        } else {
                            CredentialVault.put("openrouter_api_key", openRouterKey.trim())
                            Toast.makeText(context, "OpenRouter key saved securely on this device.", Toast.LENGTH_SHORT).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Save OpenRouter key") }
                    OutlinedButton(
                        onClick = {
                            if (openRouterKey.isBlank() && CredentialVault.get("openrouter_api_key").isNullOrBlank()) {
                                openRouterStatus = "Add and save an OpenRouter key first."
                            } else {
                                if (openRouterKey.isNotBlank()) CredentialVault.put("openrouter_api_key", openRouterKey.trim())
                                openRouterTestBusy = true
                                scope.launch {
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) {
                                            OpenRouterClient.ask("Reply with exactly: ENRAL OCRAIN connection successful.")
                                        }
                                    }
                                    openRouterStatus = result.fold(
                                        onSuccess = { "Connected. Free AI model replied: " + it.take(120) },
                                        onFailure = { "Connection failed: ${it.localizedMessage ?: "unknown error"}" }
                                    )
                                    openRouterTestBusy = false
                                }
                            }
                        },
                        enabled = !openRouterTestBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (openRouterTestBusy) "Testing connection..." else "Test OpenRouter connection") }
                    OutlinedButton(
                        onClick = {
                            CredentialVault.remove("openrouter_api_key")
                            openRouterKey = ""
                            openRouterStatus = "OpenRouter key removed from this device."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Remove OpenRouter key") }
                    Text(openRouterStatus, color = Muted, fontSize = 11.sp)
                    Text("Only models marked :free are selected. Your key is encrypted with Android Keystore on this phone.", color = Muted, fontSize = 10.sp)
                    androidx.compose.material3.HorizontalDivider()
                    Text("DROPBOX CLOUD BACKUP", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = dropboxAppKey,
                        onValueChange = { dropboxAppKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Dropbox app key") },
                        singleLine = true
                    )
                    Button(onClick = {
                        if (dropboxAppKey.isBlank()) {
                            Toast.makeText(context, "Enter your Dropbox app key first.", Toast.LENGTH_LONG).show()
                        } else {
                            CredentialVault.put(DropboxOAuth.KEY_APP, dropboxAppKey.trim())
                            runCatching { DropboxOAuth.start(context, dropboxAppKey.trim()) }
                                .onFailure { dropboxMessage = it.localizedMessage ?: "Could not start Dropbox authorization." }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Connect Dropbox account") }
                    Button(onClick = {
                        if (CredentialVault.get(DropboxOAuth.KEY_REFRESH).isNullOrBlank() && CredentialVault.get(DropboxOAuth.KEY_ACCESS).isNullOrBlank()) {
                            dropboxMessage = "Connect Dropbox first."
                        } else {
                            dropboxBusy = true
                            scope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        val token = DropboxOAuth.getAccessToken()
                                        val snapshot = dao.getAll()
                                        DropboxBackup.upload(token, AlarmBackup.toJson(snapshot))
                                        "Dropbox backup uploaded • ${snapshot.size} alarm(s)."
                                    }
                                }
                                dropboxMessage = result.getOrElse { "Dropbox backup failed: ${it.localizedMessage ?: "unknown error"}" }
                                dropboxBusy = false
                            }
                        }
                    }, enabled = !dropboxBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (dropboxBusy) "Please wait..." else "Back up to Dropbox")
                    }
                    OutlinedButton(onClick = {
                        if (CredentialVault.get(DropboxOAuth.KEY_REFRESH).isNullOrBlank() && CredentialVault.get(DropboxOAuth.KEY_ACCESS).isNullOrBlank()) {
                            dropboxMessage = "Connect Dropbox first."
                        } else {
                            dropboxBusy = true
                            scope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        val token = DropboxOAuth.getAccessToken()
                                        AlarmBackup.fromJson(DropboxBackup.download(token))
                                    }
                                }
                                result.onSuccess { restored ->
                                    pendingRestore = restored
                                    dropboxMessage = "Backup found: ${restored.size} alarm(s). Confirm restore to replace current alarms."
                                }.onFailure { dropboxMessage = "Dropbox restore failed: ${it.localizedMessage ?: "unknown error"}" }
                                dropboxBusy = false
                            }
                        }
                    }, enabled = !dropboxBusy, modifier = Modifier.fillMaxWidth()) { Text("Restore from Dropbox") }
                    OutlinedButton(
                        onClick = {
                            DropboxOAuth.disconnect()
                            dropboxAppKey = ""
                            dropboxMessage = "Dropbox disconnected and saved credentials cleared from this device."
                        },
                        enabled = !dropboxBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Disconnect Dropbox") }
                    Text(dropboxMessage, color = Muted, fontSize = 11.sp)
                    Text("Create a Dropbox app with files.content.read and files.content.write permissions. Register redirect URI: ${DropboxOAuth.REDIRECT_URI}", color = Muted, fontSize = 10.sp)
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
            confirmButton = { TextButton(onClick = { showSettingsDialog = false; selectedTab = "Home" }) { Text("Done") } }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear alarm history?") },
            text = { Text("This permanently removes recorded ring, snooze and dismiss events. Your alarms will not be changed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    scope.launch { withContext(Dispatchers.IO) { historyDao.clearAll() } }
                }) { Text("Clear history") }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") } }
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
    Card(modifier = modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(7.dp)) {
                Text(title, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
            }
            Text(value, color = Ink, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun QuickSetButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = Accent
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 7.dp, vertical = 5.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("◷", color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                label,
                color = Ink,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AlarmCard(
    alarm: AlarmEntity,
    onToggle: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onSkipNext: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    isSelected: Boolean,
    onSelect: (Boolean) -> Unit
) {
    val dateText = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    val timeText = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    val amPm = remember(alarm.triggerAtMillis) {
        SimpleDateFormat("a", Locale.getDefault()).format(Date(alarm.triggerAtMillis))
    }
    val repeatLabel = remember(alarm.repeatType, alarm.repeatDays, alarm.repeatInterval) {
        when (alarm.repeatType) {
            "WEEKLY" -> {
                val days = alarm.repeatDays.split(",").filter { it.isNotBlank() }
                if (days.isEmpty()) "Weekly" else days.joinToString(" · ")
            }
            "DAILY" -> if (alarm.repeatInterval > 1) "Every ${alarm.repeatInterval} days" else "Daily"
            "NONE" -> "One time"
            else -> alarm.repeatType.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (alarm.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else CardBorder
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (alarm.enabled) 2.dp else 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isSelected, onCheckedChange = onSelect)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            timeText,
                            color = if (alarm.enabled) Ink else Muted,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.1).sp
                        )
                        Text(amPm, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 7.dp))
                    }
                    Text(
                        alarm.label.ifBlank { "Alarm" },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text("◷  $dateText", color = Muted, fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Switch(checked = alarm.enabled, onCheckedChange = onToggle)
                    Surface(
                        color = if (alarm.enabled) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            if (alarm.enabled) "ACTIVE" else "PAUSED",
                            color = if (alarm.enabled) MaterialTheme.colorScheme.onSecondaryContainer else Muted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(color = CardBorder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = PaleBlue, shape = RoundedCornerShape(9.dp)) {
                    Text(
                        alarm.category.ifBlank { "Personal" },
                        color = Ink,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(9.dp)) {
                    Text(
                        repeatLabel,
                        color = Accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (alarm.vibrationEnabled) "VIB ON" else "VIB OFF",
                    color = Muted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = onDuplicate, modifier = Modifier.weight(1f)) {
                    Text("Copy", color = Accent, fontSize = 12.sp)
                }
                if (alarm.repeatType != "NONE" && alarm.enabled) {
                    TextButton(onClick = onSkipNext, modifier = Modifier.weight(1f)) {
                        Text("Skip next", color = Accent, fontSize = 12.sp)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Text("Edit", color = Accent, fontSize = 12.sp)
                }
                TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                    Text("Delete", color = Color(0xFFCF5260), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CreateAlarmDialog(
    initialAlarm: AlarmEntity?,
    defaultVibration: Boolean,
    ringtoneUri: String?,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, String, Int, String?, Boolean, String) -> Unit,
    onPickRingtone: () -> Unit
) {
    val context = LocalContext.current
    var selectedRingtoneUri by remember(initialAlarm?.id) { mutableStateOf(ringtoneUri ?: initialAlarm?.ringtoneUri) }
    LaunchedEffect(ringtoneUri) {
        if (ringtoneUri != null) selectedRingtoneUri = ringtoneUri
    }
    val selectedBuiltInToneId = BuiltInRingtoneCatalog.idFromUri(selectedRingtoneUri)
    val previewUri = if (selectedBuiltInToneId == null) {
        selectedRingtoneUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    } else null
    val previewRingtone = remember(selectedRingtoneUri) {
        if (BuiltInRingtoneCatalog.idFromUri(selectedRingtoneUri) == null) {
            previewUri?.let { RingtoneManager.getRingtone(context, it) }
        } else null
    }
    val builtInPreviewPlayer = remember { BuiltInTonePlayer(context) }
    var previewingRingtone by remember(selectedRingtoneUri) { mutableStateOf(false) }
    var showBuiltInTonePicker by remember { mutableStateOf(false) }
    var toneSearch by remember { mutableStateOf("") }
    var toneCategory by remember { mutableStateOf("All") }
    DisposableEffect(previewRingtone) {
        onDispose { previewRingtone?.stop() }
    }
    DisposableEffect(builtInPreviewPlayer) {
        onDispose { builtInPreviewPlayer.release() }
    }
    var label by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.label.orEmpty()) }
    var repeatType by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.repeatType ?: "NONE") }
    var repeatInterval by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.repeatInterval?.coerceIn(1, 4) ?: 1) }
    var category by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.category ?: "Personal") }
    var vibrationEnabled by remember(initialAlarm?.id) { mutableStateOf(initialAlarm?.vibrationEnabled ?: defaultVibration) }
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

    val dateText = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(selectedAt))
    val timeText = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(selectedAt))
    val sectionShape = RoundedCornerShape(18.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (initialAlarm == null) "Create your alarm" else "Edit your alarm", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
                    Text("Build a schedule that works for you.", color = Muted, fontSize = 12.sp)
                }
                Surface(color = PaleBlue, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("◷", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("SCHEDULE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(timeText, color = Ink, fontSize = 31.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                        Text(dateText, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val calendar = Calendar.getInstance().apply { timeInMillis = selectedAt }
                                    DatePickerDialog(context, { _, year, month, day ->
                                        val updated = Calendar.getInstance().apply {
                                            timeInMillis = selectedAt
                                            set(Calendar.YEAR, year)
                                            set(Calendar.MONTH, month)
                                            set(Calendar.DAY_OF_MONTH, day)
                                        }
                                        selectedAt = updated.timeInMillis
                                        error = null
                                    }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            ) { Text("Choose date", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = {
                                    val calendar = Calendar.getInstance().apply { timeInMillis = selectedAt }
                                    TimePickerDialog(context, { _, hour, minute ->
                                        val updated = Calendar.getInstance().apply {
                                            timeInMillis = selectedAt
                                            set(Calendar.HOUR_OF_DAY, hour)
                                            set(Calendar.MINUTE, minute)
                                            set(Calendar.SECOND, 0)
                                            set(Calendar.MILLISECOND, 0)
                                        }
                                        selectedAt = updated.timeInMillis
                                        error = null
                                    }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false).show()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(13.dp)
                            ) { Text("Choose time", fontSize = 12.sp) }
                        }
                    }
                }

                Card(shape = sectionShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder), elevation = CardDefaults.cardElevation(0.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("ALARM DETAILS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        OutlinedTextField(
                            value = label,
                            onValueChange = { label = it.take(60) },
                            label = { Text("Alarm name (optional)") },
                            placeholder = { Text("e.g. Morning routine") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it.take(24) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Category") },
                            placeholder = { Text("e.g. Fitness, Family, Projects") },
                            shape = RoundedCornerShape(14.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("Work", "Study", "Personal").forEach { option ->
                                FilterChip(selected = category.equals(option, ignoreCase = true), onClick = { category = option }, label = { Text(option, fontSize = 10.sp) })
                            }
                        }
                    }
                }

                Card(shape = sectionShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder), elevation = CardDefaults.cardElevation(0.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("REPEAT SCHEDULE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY").chunked(3).forEach { options ->
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                                options.forEach { option ->
                                    FilterChip(
                                        selected = repeatType == option,
                                        onClick = { repeatType = option },
                                        label = { Text(option.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 10.sp) }
                                    )
                                }
                            }
                        }
                        if (repeatType == "DAILY" || repeatType == "WEEKLY") {
                            Text(if (repeatType == "DAILY") "Repeat every (days)" else "Repeat every (weeks)", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                (1..4).forEach { interval ->
                                    FilterChip(selected = repeatInterval == interval, onClick = { repeatInterval = interval }, label = { Text(if (interval == 1) "Every" else "$interval", fontSize = 11.sp) })
                                }
                            }
                        }
                        if (repeatType == "WEEKLY") {
                            Text("Repeat on", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                                weekdayOptions.forEach { (key, shortLabel) ->
                                    FilterChip(
                                        selected = key in selectedDays,
                                        onClick = { selectedDays = if (key in selectedDays) selectedDays - key else selectedDays + key },
                                        label = { Text(shortLabel, fontSize = 10.sp) }
                                    )
                                }
                            }
                            Text(
                                if (selectedDays.isEmpty()) "Select at least one day." else "Repeats: " + weekdayOptions.filter { it.first in selectedDays }.joinToString(", ") { it.first.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                                color = if (selectedDays.isEmpty()) MaterialTheme.colorScheme.error else Muted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                Card(shape = sectionShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder), elevation = CardDefaults.cardElevation(0.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SOUND & FEEDBACK", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(
                            selectedBuiltInToneId?.let { id ->
                                BuiltInRingtoneCatalog.find(id)?.let { "Selected: ${it.name} • ${it.category}" }
                            } ?: if (selectedRingtoneUri == null) "Selected: Phone default alarm sound" else "Selected: Custom phone ringtone",
                            color = Muted,
                            fontSize = 11.sp
                        )
                        OutlinedButton(
                            onClick = { showBuiltInTonePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        ) { Text("♫  Browse 100 built-in tones", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = onPickRingtone,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        ) { Text("Choose a ringtone from this phone", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = {
                                if (previewingRingtone) {
                                    previewRingtone?.stop()
                                    builtInPreviewPlayer.stopAsync()
                                    previewingRingtone = false
                                } else if (selectedBuiltInToneId != null) {
                                    previewingRingtone = true
                                    builtInPreviewPlayer.playAsync(selectedBuiltInToneId, 0.72f) { started ->
                                        previewingRingtone = started
                                    }
                                } else {
                                    previewRingtone?.play()
                                    previewingRingtone = previewRingtone != null
                                }
                            },
                            enabled = selectedBuiltInToneId != null || previewRingtone != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp)
                        ) { Text(if (previewingRingtone) "Stop preview" else "▶  Preview selected sound", fontSize = 12.sp) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Vibration", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(if (vibrationEnabled) "Enabled for this alarm" else "Disabled for this alarm", color = Muted, fontSize = 11.sp)
                            }
                            Switch(checked = vibrationEnabled, onCheckedChange = { vibrationEnabled = it })
                        }
                    }
                }

                if (error != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(11.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedAt <= System.currentTimeMillis()) error = "Please choose a future date and time."
                    else if (repeatType == "WEEKLY" && selectedDays.isEmpty()) error = "Select at least one weekday."
                    else if (category.isBlank()) error = "Enter a category name."
                    else onSave(label.trim(), selectedAt, repeatType, selectedDays.sorted().joinToString(","), repeatInterval, selectedRingtoneUri, vibrationEnabled, category.trim())
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent),
                modifier = Modifier.height(48.dp)
            ) { Text(if (initialAlarm == null) "Save alarm" else "Update alarm", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) } }
    )

    if (showBuiltInTonePicker) {
        val visibleTones = BuiltInRingtoneCatalog.all.filter { tone ->
            (toneCategory == "All" || tone.category == toneCategory) &&
                (tone.name.contains(toneSearch, ignoreCase = true) || tone.category.contains(toneSearch, ignoreCase = true))
        }
        AlertDialog(
            onDismissRequest = { showBuiltInTonePicker = false },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("100 Built-in Alarm Tones", fontWeight = FontWeight.Bold)
                    Text("Original offline tones • 10 categories", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = toneSearch,
                        onValueChange = { toneSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search tones") }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("All") + BuiltInRingtoneCatalog.categories) { category ->
                            FilterChip(
                                selected = toneCategory == category,
                                onClick = { toneCategory = category },
                                label = { Text(category, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(visibleTones, key = { it.id }) { tone ->
                        val isSelected = selectedBuiltInToneId == tone.id
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${tone.id.toString().padStart(2, '0')} • ${tone.name}", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${tone.category} • ${tone.durationSeconds}s", color = Muted, fontSize = 10.sp)
                                }
                                TextButton(onClick = {
                                    builtInPreviewPlayer.stopAsync()
                                    previewRingtone?.stop()
                                    previewingRingtone = true
                                    builtInPreviewPlayer.playAsync(tone.id, 0.72f) { started ->
                                        previewingRingtone = started
                                    }
                                }) { Text("Preview", fontSize = 11.sp) }
                                TextButton(onClick = {
                                    selectedRingtoneUri = BuiltInRingtoneCatalog.uri(tone.id)
                                    builtInPreviewPlayer.stopAsync()
                                    previewRingtone?.stop()
                                    previewingRingtone = false
                                    showBuiltInTonePicker = false
                                }) { Text(if (isSelected) "Selected" else "Use", fontSize = 11.sp) }
                            }
                        }
                    }
                    if (visibleTones.isEmpty()) {
                        item { Text("No matching tones.", color = Muted, modifier = Modifier.padding(16.dp)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBuiltInTonePicker = false }) { Text("Done") }
            }
        )
    }
}
