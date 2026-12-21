package com.enralocrain

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.enralocrain.alarm.AlarmScheduler
import com.enralocrain.alarm.RecurrenceCalculator
import com.enralocrain.data.*
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ServerSocket

class BoxBackupActivity : ComponentActivity() {
    private var connected by mutableStateOf(false)
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var server: ServerSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connected = BoxAuth.isConnected(this)
        message = BoxBackupWorker.status(this)
        setContent {
            MaterialTheme {
                var clientId by remember { mutableStateOf("") }
                var clientSecret by remember { mutableStateOf("") }
                var auto by remember { mutableStateOf(BoxBackupWorker.isAutoEnabled(this)) }
                var confirmRestore by remember { mutableStateOf(false) }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Box Backup", fontSize = 22.sp)
                        if (!connected) {
                            Text("Box developer console mein OAuth 2.0 app banayein. Redirect URI: ${BoxAuth.REDIRECT_URI}", fontSize = 13.sp)
                            OutlinedTextField(clientId, { clientId = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(clientSecret, { clientSecret = it }, label = { Text("Client Secret") }, singleLine = true,
                                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                            Button(
                                enabled = !busy && clientId.isNotBlank() && clientSecret.isNotBlank(),
                                onClick = { connect(clientId, clientSecret) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Connect Box") }
                        } else {
                            Row(Modifier.fillMaxWidth()) {
                                Text("Automatic backup (roz aur tabdeeli ke baad)", Modifier.weight(1f))
                                Switch(auto, { auto = it; BoxBackupWorker.setAuto(this@BoxBackupActivity, it) })
                            }
                            Text("Naye phone par pehle Restore karein, phir automatic backup on karein.", fontSize = 12.sp)
                            Button(enabled = !busy, onClick = { launchTask { BoxBackupWorker.backupNow(applicationContext) } }, modifier = Modifier.fillMaxWidth()) {
                                Text("Back up now")
                            }
                            OutlinedButton(enabled = !busy, onClick = { confirmRestore = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Restore from Box")
                            }
                            TextButton(enabled = !busy, onClick = {
                                BoxBackupWorker.setAuto(this@BoxBackupActivity, false)
                                BoxAuth.disconnect(this@BoxBackupActivity)
                                auto = false
                                connected = false
                                message = "Box disconnected."
                            }) { Text("Disconnect Box") }
                        }
                        Text(if (busy) "Please wait..." else message, fontSize = 13.sp)
                    }
                }
                if (confirmRestore) AlertDialog(
                    onDismissRequest = { confirmRestore = false },
                    title = { Text("Restore from Box?") },
                    text = { Text("Is phone ke alarms aur docs Box wali copy se replace ho jayenge.") },
                    confirmButton = { TextButton(onClick = { confirmRestore = false; launchTask { restore() } }) { Text("Replace") } },
                    dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel") } }
                )
            }
        }
    }

    private fun launchTask(task: suspend () -> String) {
        busy = true
        lifecycleScope.launch {
            message = runCatching { withContext(Dispatchers.IO) { task() } }
                .getOrElse { "Box error: ${it.localizedMessage ?: "unknown error"}" }
            busy = false
        }
    }

    private fun connect(clientId: String, clientSecret: String) {
        server?.close()
        runCatching {
            BoxAuth.saveClient(this, clientId, clientSecret)
            val socket = BoxAuth.openCallbackServer().also { server = it }
            val state = BoxAuth.newState()
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BoxAuth.authorizeUrl(this, state))))
            launchTask {
                socket.use { BoxAuth.exchangeCode(applicationContext, BoxAuth.awaitCode(it, state)) }
                connected = true
                "Box connected."
            }
        }.onFailure { message = "Box error: ${it.localizedMessage ?: "could not start login"}" }
    }

    /** Downloads everything first, so a failed download changes nothing. */
    private suspend fun restore(): String {
        val app = applicationContext
        BoxBackupWorker.cancelPending(app)
        val token = BoxAuth.accessToken(app)
        val alarms = if (BoxCloudBackup.exists(token, BoxCloudBackup.ALARM_FILE))
            AlarmBackup.fromJson(BoxCloudBackup.downloadLatest(token)) else null
        val docs = if (BoxCloudBackup.exists(token, BoxCloudBackup.DOCS_FILE))
            DocStore.parse(BoxCloudBackup.downloadLatest(token, BoxCloudBackup.DOCS_FILE)) else null
        if (alarms == null && docs == null) return "No ENRAL OCRAIN backup found in Box."
        withContext(NonCancellable) {
            if (alarms != null) {
                val dao = AlarmDatabase.getInstance(app).alarmDao()
                val scheduler = AlarmScheduler(app)
                dao.getAll().forEach { scheduler.cancel(it.id) }
                dao.replaceAll(alarms)
                val now = System.currentTimeMillis()
                alarms.filter { it.enabled }.forEach { alarm ->
                    if (alarm.triggerAtMillis > now) {
                        scheduler.schedule(alarm)
                    } else if (alarm.repeatType != "NONE") {
                        val next = RecurrenceCalculator.nextOccurrence(alarm, now)
                        if (next != null) {
                            val updated = alarm.copy(triggerAtMillis = next)
                            dao.upsert(updated)
                            scheduler.schedule(updated)
                        } else dao.setEnabled(alarm.id, false)
                    } else dao.setEnabled(alarm.id, false)
                }
                UpcomingAlarmWidgetProvider.refresh(app)
            }
            if (docs != null) DocStore.replaceAll(app, docs)
        }
        val alarmText = alarms?.let { "${it.size} alarm(s)" } ?: "no alarm backup"
        val docText = docs?.let { "${it.size} doc(s)" } ?: "no docs backup"
        return "Restored: $alarmText, $docText."
    }

    override fun onDestroy() {
        server?.close()
        super.onDestroy()
    }
}
