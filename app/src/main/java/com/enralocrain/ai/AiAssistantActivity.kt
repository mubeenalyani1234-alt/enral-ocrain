package com.enralocrain.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
                var plan by remember { mutableStateOf<AssistantPlan?>(null) }
                var target by remember { mutableStateOf<AlarmEntity?>(null) }
                var alarms by remember { mutableStateOf<List<AlarmEntity>>(emptyList()) }
                var message by remember { mutableStateOf("Try: Kal subah 6 baje alarm laga do") }
                var busy by remember { mutableStateOf(false) }
                var showProviderSettings by remember { mutableStateOf(false) }
                var apiKeyInput by remember { mutableStateOf("") }
                var providerConfigured by remember { mutableStateOf(SecureApiKeyStore(context).hasKey()) }
                var providerStatus by remember { mutableStateOf("OpenRouter optional hai; offline commands bina API key ke bhi chalenge.") }
                val dateFormat = remember { SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.getDefault()) }

                Surface(Modifier.fillMaxSize(), color = Color(0xFFF4F6FB)) {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("ENRAL MINI AI", fontSize = 22.sp, color = Color(0xFF17243B))
                            TextButton(onClick = { showProviderSettings = true }) { Text("AI Settings") }
                        }
                        Text(
                            "Text commands offline parser se chalti hain. OpenRouter optional hai; enabled ho to command processing ke liye aapka text OpenRouter ko bheja jata hai.",
                            color = Color(0xFF718096), fontSize = 13.sp
                        )
                        OutlinedTextField(
                            value = command,
                            onValueChange = { command = it; plan = null; target = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Apna command likhein") },
                            placeholder = { Text("Kal 6 baje alarm / study alarm 8 baje kar do") },
                            minLines = 2
                        )
                        Button(
                            enabled = !busy && command.isNotBlank(),
                            onClick = {
                                busy = true
                                plan = null
                                target = null
                                scope.launch {
                                    val dao = AlarmDatabase.getInstance(context).alarmDao()
                                    val currentAlarms = withContext(Dispatchers.IO) { dao.getAll() }
                                    alarms = currentAlarms
                                    val originalCommand = command
                                    val normalized = if (providerConfigured) {
                                        OpenRouterClient(context).understandCommand(originalCommand).getOrNull()
                                    } else null
                                    val clarification = normalized?.takeIf { it.startsWith("NEEDS_CLARIFICATION:", ignoreCase = true) }
                                    val commandForParser = normalized?.takeUnless { it.startsWith("NEEDS_CLARIFICATION:", ignoreCase = true) } ?: originalCommand
                                    val safetyCheck = if (clarification == null) {
                                        CommandSafetyValidator.inspect(commandForParser)
                                    } else null
                                    val understood = when (safetyCheck) {
                                        is CommandCheck.Ready -> AlarmAssistantEngine.understand(safetyCheck.command)
                                        else -> null
                                    }
                                    if (clarification != null) {
                                        message = clarification.removePrefix("NEEDS_CLARIFICATION:").trim()
                                    } else if (safetyCheck is CommandCheck.NeedsClarification) {
                                        message = safetyCheck.reason
                                    } else if (understood == null) {
                                        message = "Command samajh nahi aaya. Time aur action thora clear likhein."
                                    } else if (understood.action == AssistantAction.LIST) {
                                        plan = understood
                                        message = if (currentAlarms.isEmpty()) "Abhi koi alarm saved nahi hai." else "${currentAlarms.size} alarm(s) mil gaye."
                                    } else {
                                        plan = understood
                                        val matches = findTargets(currentAlarms, understood.targetQuery)
                                        when {
                                            understood.action == AssistantAction.CREATE -> message = "Command samajh aa gaya. Save se pehle preview check karein."
                                            matches.size == 1 -> {
                                                target = matches.first()
                                                message = "Target alarm mil gaya. Confirm karne se pehle details check karein."
                                            }
                                            matches.isEmpty() -> {
                                                plan = null
                                                message = "Target alarm nahi mila. Alarm ka naam ya category likhein, jaise 'Study' ya 'Work'."
                                            }
                                            else -> {
                                                plan = null
                                                message = "Is naam se multiple alarms mile. Command mein unique alarm ka label likhein."
                                            }
                                        }
                                    }
                                    busy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (busy) "Thinking..." else "Understand") }

                        plan?.let { currentPlan ->
                            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("ACTION PREVIEW", color = Color(0xFF5267E8))
                                    Text(actionTitle(currentPlan.action), style = MaterialTheme.typography.titleMedium)
                                    when (currentPlan.action) {
                                        AssistantAction.CREATE -> currentPlan.alarm?.let { item ->
                                            Text(item.label, style = MaterialTheme.typography.titleSmall)
                                            Text(dateFormat.format(Date(item.triggerAtMillis)))
                                            Text("Repeat: ${item.repeatType.lowercase().replaceFirstChar { it.uppercase() }}")
                                            Text("Category: ${item.category}")
                                        }
                                        AssistantAction.EDIT -> target?.let { existing ->
                                            Text("Alarm: ${existing.label}")
                                            Text("Old time: ${dateFormat.format(Date(existing.triggerAtMillis))}")
                                            currentPlan.alarm?.let { Text("New time: ${dateFormat.format(Date(it.triggerAtMillis))}") }
                                        }
                                        AssistantAction.DELETE, AssistantAction.PAUSE, AssistantAction.RESUME -> target?.let {
                                            Text("${it.label} • ${dateFormat.format(Date(it.triggerAtMillis))}")
                                        }
                                        AssistantAction.LIST -> {
                                            if (alarms.isEmpty()) Text("No saved alarms.")
                                            else LazyColumn(Modifier.heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                items(alarms, key = { it.id }) { alarm ->
                                                    Text(
                                                        "${alarm.label} — ${dateFormat.format(Date(alarm.triggerAtMillis))} • ${if (alarm.enabled) "Active" else "Paused"}",
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (currentPlan.action != AssistantAction.LIST) {
                                        Button(
                                            enabled = !busy,
                                            onClick = {
                                                busy = true
                                                scope.launch {
                                                    val dao = AlarmDatabase.getInstance(context).alarmDao()
                                                    val scheduler = AlarmScheduler(context)
                                                    runCatching {
                                                        withContext(Dispatchers.IO) {
                                                            when (currentPlan.action) {
                                                                AssistantAction.CREATE -> {
                                                                    val item = currentPlan.alarm!!
                                                                    val alarm = AlarmEntity(
                                                                        label = item.label,
                                                                        triggerAtMillis = item.triggerAtMillis,
                                                                        repeatType = item.repeatType,
                                                                        repeatDays = item.repeatDays,
                                                                        category = item.category
                                                                    )
                                                                    val id = dao.upsert(alarm)
                                                                    scheduler.schedule(alarm.copy(id = id))
                                                                }
                                                                AssistantAction.EDIT -> {
                                                                    val old = target!!
                                                                    val parsed = currentPlan.alarm!!
                                                                    scheduler.cancel(old.id)
                                                                    val updated = old.copy(
                                                                        triggerAtMillis = parsed.triggerAtMillis,
                                                                        repeatType = if (parsed.repeatType != "NONE") parsed.repeatType else old.repeatType,
                                                                        repeatDays = if (parsed.repeatDays.isNotBlank()) parsed.repeatDays else old.repeatDays
                                                                    )
                                                                    dao.upsert(updated)
                                                                    scheduler.schedule(updated)
                                                                }
                                                                AssistantAction.DELETE -> {
                                                                    val old = target!!
                                                                    scheduler.cancel(old.id)
                                                                    dao.delete(old.id)
                                                                }
                                                                AssistantAction.PAUSE -> {
                                                                    val old = target!!
                                                                    scheduler.cancel(old.id)
                                                                    dao.setEnabled(old.id, false)
                                                                }
                                                                AssistantAction.RESUME -> {
                                                                    val old = target!!
                                                                    val resumed = old.copy(enabled = true)
                                                                    val nextTime = if (resumed.triggerAtMillis > System.currentTimeMillis()) {
                                                                        resumed.triggerAtMillis
                                                                    } else {
                                                                        com.enralocrain.alarm.RecurrenceCalculator.nextOccurrence(resumed)
                                                                            ?: throw IllegalStateException("Ye one-time alarm guzar chuka hai. Isay edit karke naya waqt dein.")
                                                                    }
                                                                    val updated = resumed.copy(triggerAtMillis = nextTime)
                                                                    dao.upsert(updated)
                                                                    scheduler.schedule(updated)
                                                                }
                                                                AssistantAction.LIST -> Unit
                                                            }
                                                        }
                                                    }.onSuccess {
                                                        message = when (currentPlan.action) {
                                                            AssistantAction.CREATE -> "Alarm save ho gaya."
                                                            AssistantAction.EDIT -> "Alarm update ho gaya."
                                                            AssistantAction.DELETE -> "Alarm delete ho gaya."
                                                            AssistantAction.PAUSE -> "Alarm pause ho gaya."
                                                            AssistantAction.RESUME -> "Alarm resume ho gaya."
                                                            AssistantAction.LIST -> "Alarms displayed."
                                                        }
                                                        plan = null
                                                        target = null
                                                        command = ""
                                                    }.onFailure {
                                                        message = "Action complete nahi hui: ${it.localizedMessage ?: "unknown error"}"
                                                    }
                                                    busy = false
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text(if (busy) "Working..." else "Confirm action") }
                                    }
                                }
                            }
                        }
                        Text(message, color = Color(0xFF718096), fontSize = 13.sp)
                        Text("Online AI: ${if (providerConfigured) "Configured" else "Not configured"} • Model: openrouter/free", color = Color(0xFF718096), fontSize = 11.sp)
                        Text(providerStatus, color = Color(0xFF718096), fontSize = 11.sp)
                        Text(
                            "Examples: 'Kal subah 6 baje alarm laga do' • 'Study alarm 8 baje kar do' • 'Work alarm pause karo' • 'Mere alarms dikhao'",
                            color = Color(0xFF718096), fontSize = 12.sp
                        )
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Back to alarms") }
                    }
                }

                if (showProviderSettings) {
                    AlertDialog(
                        onDismissRequest = { showProviderSettings = false },
                        title = { Text("OpenRouter settings") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("API key sirf is device par Android Keystore encryption ke sath save hoti hai. Normal app updates mein key rahegi; app data clear ya reinstall par dobara deni par sakti hai.", fontSize = 12.sp)
                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = { apiKeyInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("OpenRouter API key") },
                                    placeholder = { Text("sk-or-v1-...") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation()
                                )
                                Text(if (providerConfigured) "A key is currently saved on this device." else "No key saved. Offline mode remains available.", fontSize = 11.sp)
                                Text(providerStatus, fontSize = 11.sp, color = Color(0xFF718096))
                            }
                        },
                        confirmButton = {
                            Column {
                                TextButton(
                                    enabled = apiKeyInput.isNotBlank(),
                                    onClick = {
                                        runCatching { SecureApiKeyStore(context).save(apiKeyInput) }
                                            .onSuccess {
                                                apiKeyInput = ""
                                                providerConfigured = true
                                                providerStatus = "API key securely saved on this device."
                                            }
                                            .onFailure { providerStatus = "Key save failed: ${it.localizedMessage}" }
                                    }
                                ) { Text("Save key") }
                                TextButton(
                                    enabled = providerConfigured && !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            val result = OpenRouterClient(context).understandCommand("Reply with exactly: ENRAL OCRAIN connection OK")
                                            providerStatus = result.fold(
                                                onSuccess = { "Connection successful. Provider replied: ${it.take(100)}" },
                                                onFailure = { "Connection test failed: ${it.localizedMessage ?: "unknown error"}" }
                                            )
                                            busy = false
                                        }
                                    }
                                ) { Text(if (busy) "Testing..." else "Test connection") }
                                TextButton(
                                    enabled = providerConfigured,
                                    onClick = {
                                        SecureApiKeyStore(context).clear()
                                        providerConfigured = false
                                        apiKeyInput = ""
                                        providerStatus = "Saved API key removed. Offline mode remains active."
                                    }
                                ) { Text("Remove key") }
                            }
                        },
                        dismissButton = { TextButton(onClick = { showProviderSettings = false }) { Text("Close") } }
                    )
                }
            }
        }
    }

    private fun findTargets(alarms: List<AlarmEntity>, query: String): List<AlarmEntity> {
        val terms = query.lowercase(Locale.ROOT).split(Regex("""[^a-z0-9]+""")).filter { it.length > 1 }
        if (terms.isEmpty()) return if (alarms.size == 1) alarms else emptyList()
        return alarms.filter { alarm ->
            val haystack = "${alarm.label} ${alarm.category}".lowercase(Locale.ROOT)
            terms.all { term -> haystack.contains(term) }
        }
    }

    private fun actionTitle(action: AssistantAction): String = when (action) {
        AssistantAction.CREATE -> "Create alarm"
        AssistantAction.EDIT -> "Edit alarm"
        AssistantAction.DELETE -> "Delete alarm"
        AssistantAction.PAUSE -> "Pause alarm"
        AssistantAction.RESUME -> "Resume alarm"
        AssistantAction.LIST -> "Your alarms"
    }
}
