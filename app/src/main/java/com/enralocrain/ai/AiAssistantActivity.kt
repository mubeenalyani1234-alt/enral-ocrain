package com.enralocrain.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enralocrain.alarm.AlarmScheduler
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.data.AlarmEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AiAssistantActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val context = this
                val scope = rememberCoroutineScope()
                var command by remember { mutableStateOf("") }
                var parsed by remember { mutableStateOf<ParsedAlarmCommand?>(null) }
                var message by remember { mutableStateOf("Try: Kal subah 6 baje alarm laga do") }
                var saving by remember { mutableStateOf(false) }
                Surface(Modifier.fillMaxSize(), color = Color(0xFFF4F6FB)) {
                    Column(
                        Modifier.fillMaxSize().padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("ENRAL AI ASSISTANT", fontSize = 21.sp, color = Color(0xFF17243B))
                        Text("Apni zubaan mein alarm ka command likho. Pehle preview dekho, phir confirm karo.", color = Color(0xFF718096))
                        OutlinedTextField(
                            value = command,
                            onValueChange = { command = it; parsed = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Your command") },
                            placeholder = { Text("Tomorrow 7 AM / 10 minutes baad / roz 6 baje") },
                            minLines = 2
                        )
                        Button(
                            onClick = {
                                parsed = AlarmCommandParser.parse(command)
                                message = if (parsed == null) "Command samajh nahi aaya. Time is tarah likho: 6:30 AM ya 18:30." else "Command samajh aa gaya. Save se pehle details check karo."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Understand command") }
                        parsed?.let { item ->
                            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("ALARM PREVIEW", color = Color(0xFF5267E8))
                                    Text(item.label, style = MaterialTheme.typography.titleMedium)
                                    Text(SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.getDefault()).format(Date(item.triggerAtMillis)))
                                    Text("Repeat: ${item.repeatType.lowercase().replaceFirstChar { it.uppercase() }}")
                                    Text("Category: ${item.category}")
                                    Button(
                                        enabled = !saving,
                                        onClick = {
                                            saving = true
                                            scope.launch {
                                                val dao = AlarmDatabase.getInstance(context).alarmDao()
                                                val alarm = AlarmEntity(
                                                    label = item.label,
                                                    triggerAtMillis = item.triggerAtMillis,
                                                    repeatType = item.repeatType,
                                                    repeatDays = item.repeatDays,
                                                    category = item.category
                                                )
                                                runCatching {
                                                    val id = withContext(Dispatchers.IO) { dao.upsert(alarm) }
                                                    AlarmScheduler(context).schedule(alarm.copy(id = id))
                                                }.onSuccess {
                                                    message = "Alarm successfully saved."
                                                    parsed = null
                                                    command = ""
                                                }.onFailure {
                                                    message = "Save failed: ${it.localizedMessage ?: "unknown error"}"
                                                }
                                                saving = false
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (saving) "Saving..." else "Confirm & save alarm") }
                                }
                            }
                        }
                        Text(message, color = Color(0xFF718096), fontSize = 13.sp)
                        Text("Examples: 'kal subah 6 baje', 'in 15 minutes', 'every day at 7 AM', 'parhai 8 PM daily'.", color = Color(0xFF718096), fontSize = 12.sp)
                        OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Back to alarms") }
                    }
                }
            }
        }
    }
}
