package com.enralocrain.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
                var apiKeyInput by remember { mutableStateOf(OpenRouterKeyStore.read(context).orEmpty()) }
                var keyMessage by remember {
                    mutableStateOf(if (apiKeyInput.isBlank()) "OpenRouter key not configured. Basic offline commands remain available." else "OpenRouter Free is configured.")
                }
                val dateFormat = remember { SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.getDefault()) }

                Surface(Modifier.fillMaxSize(), color = Color(0xFFF4F6FB)) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("ENRAL MINI AI", fontSize = 22.sp, color = Color(0xFF17243B))
                        Text(
                            "OpenRouter Free AI se commands samjhein; internet/API unavailable ho to basic offline parser available hai.",
                            color = Color(0xFF718096), fontSize = 13.sp
                        )
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("OPENROUTER FREE AI", color = Color(0xFF263B63), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Model: openrouter/free • Free routing only • No paid model fallback. Commands and current alarm details are sent to OpenRouter when enabled.",
                                    color = Color(0xFF718096), fontSize = 11.sp
                                )
                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = { apiKeyInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("OpenRouter API key") },
                                    placeholder = { Text("sk-or-v1-…") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = apiKeyInput.isNotBlank(),
                                        onClick = {
                                            runCatching { OpenRouterKeyStore.save(context, apiKeyInput) }
                                                .onSuccess { keyMessage = "API key encrypted and saved on this device." }
                                                .onFailure { keyMessage = "Could not save key: ${it.localizedMessage ?: "unknown error"}" }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Save key") }
                                    TextButton(
                                        onClick = {
                                            OpenRouterKeyStore.clear(context)
                                            apiKeyInput = ""
                                            keyMessage = "API key removed. Basic offline commands remain available."
                                        }
                                    ) { Text("Remove") }
                                }
                                Text(keyMessage, color = Color(0xFF718096), fontSize = 11.sp)
                            }
                        }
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
                                    val savedKey = OpenRouterKeyStore.read(context)
                                    val aiAttempt = if (!savedKey.isNullOrBlank()) {
                                        runCatching { OpenRouterFreeAi.interpret(savedKey, command, currentAlarms) }
                                    } else null
                                    val aiResult = aiAttempt?.getOrNull()
                                    val sourceNote = when {
                                        aiResult != null -> "OpenRouter Free AI: "
                                        aiAttempt?.isFailure == true -> "OpenRouter unavailable; offline fallback: "
                                        else -> "Offline basic mode: "
                                    }

                                    if (aiResult?.needsClarification == true) {
                                        plan = null
                                        message = aiResult.clarification.ifBlank { "Please clarify the alarm request." }
                                    } else {
                                        val understood = if (aiResult != null) {
                                            val parsed = AlarmAssistantEngine.understand(aiResult.normalizedCommand)
                                            if (parsed != null && parsed.action.name == aiResult.action) {
                                                parsed.copy(targetQuery = aiResult.targetQuery.ifBlank { parsed.targetQuery })
                                            } else null
                                        } else {
                                            AlarmAssistantEngine.understand(command)
                                        }

                                        if (understood == null) {
                                            message = sourceNote + "Command samajh nahi aaya. Time aur action thora clear likhein."
                                        } else if (understood.action == AssistantAction.LIST) {
                                            plan = understood
                                            message = sourceNote + if (currentAlarms.isEmpty()) "Abhi koi alarm saved nahi hai." else "${currentAlarms.size} alarm(s) mil gaye."
                                        } else {
                                            plan = understood
                                            val matches = findTargets(currentAlarms, understood.targetQuery)
                                            when {
                                                understood.action == AssistantAction.CREATE -> message = sourceNote + "Command samajh aa gaya. Save se pehle preview check karein."
                                                matches.size == 1 -> {
                                                    target = matches.first()
                                                    message = sourceNote + "Target alarm mil gaya. Confirm karne se pehle details check karein."
                                                }
                                                matches.isEmpty() -> {
                                                    plan = null
                                                    message = sourceNote + "Target alarm nahi mila. Alarm ka naam ya category likhein, jaise 'Study' ya 'Work'."
                                                }
                                                else -> {
                                                    plan = null
                                                    message = sourceNote + "Is naam se multiple alarms mile. Command mein unique alarm ka label likhein."
                                                }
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
                        Text(
                            "Examples: 'Kal subah 6 baje alarm laga do' • 'Study alarm 8 baje kar do' • 'Work alarm pause karo' • 'Mere alarms dikhao'",
                            color = Color(0xFF718096), fontSize = 12.sp
                        )
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Back to alarms") }
                    }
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
