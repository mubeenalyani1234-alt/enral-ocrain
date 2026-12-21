package com.enralocrain

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enralocrain.ai.AiDocEditor
import com.enralocrain.ai.AiProvider
import com.enralocrain.data.BoxBackupWorker
import com.enralocrain.data.Doc
import com.enralocrain.data.DocStore
import com.enralocrain.data.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class DocsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) { DocsScreen() }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        BoxBackupWorker.backupSoon(applicationContext)
    }

    @Composable
    private fun DocsScreen() {
        val scope = rememberCoroutineScope()
        var docs by remember { mutableStateOf(DocStore.all(this)) }
        var open by remember { mutableStateOf<Doc?>(null) }
        var message by remember { mutableStateOf("") }

        fun store(doc: Doc) {
            DocStore.save(this, doc.copy(updatedAt = System.currentTimeMillis()))
            docs = DocStore.all(this)
        }

        val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("Could not read the file.")
                    }.also { require(it.length <= 500000) { "File is too large." } }
                }.onSuccess {
                    val doc = Doc(UUID.randomUUID().toString(), "Imported doc", it, 0L)
                    store(doc)
                    open = doc
                }.onFailure { message = it.localizedMessage ?: "Import failed." }
            }
        }

        val current = open
        if (current == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("My Docs", fontSize = 22.sp)
                Button(onClick = { open = Doc(UUID.randomUUID().toString(), "", "", 0L) }, modifier = Modifier.fillMaxWidth()) { Text("New doc") }
                OutlinedButton(onClick = { importer.launch(arrayOf("text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Import text file") }
                docs.sortedByDescending { it.updatedAt }.forEach { doc ->
                    Card(Modifier.fillMaxWidth().clickable { open = doc }) {
                        Text(doc.title.ifBlank { "Untitled" }, Modifier.padding(16.dp))
                    }
                }
                Text(message, fontSize = 13.sp)
            }
        } else {
            Editor(current, ::store, onDelete = {
                DocStore.delete(this, current.id)
                docs = DocStore.all(this)
                open = null
            }, onClose = { open = null })
        }
    }

    @Composable
    private fun Editor(doc: Doc, onSave: (Doc) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
        val scope = rememberCoroutineScope()
        val secrets = remember { SecureStore(this) }
        val prefs = remember { getSharedPreferences("enral_ai", 0) }
        var title by remember(doc.id) { mutableStateOf(doc.title) }
        var text by remember(doc.id) { mutableStateOf(doc.text) }
        var instruction by remember { mutableStateOf("") }
        var proposal by remember { mutableStateOf<String?>(null) }
        var previous by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var confirmDelete by remember { mutableStateOf(false) }
        var provider by remember { mutableStateOf(AiProvider.valueOf(prefs.getString("provider", "GEMINI")!!)) }
        var apiKey by remember(provider) { mutableStateOf(secrets.get("ai_key_${provider.name}").orEmpty()) }
        var model by remember(provider) { mutableStateOf(prefs.getString("model_${provider.name}", provider.defaultModel)!!) }

        fun save() {
            if (doc.updatedAt != 0L || title.isNotBlank() || text.isNotBlank()) onSave(doc.copy(title = title, text = text))
        }
        BackHandler { save(); onClose() }
        val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
        val latestSave by rememberUpdatedState(::save)
        DisposableEffect(owner) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) latestSave()
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(text, { text = it; proposal = null; previous = null }, label = { Text("Document") }, minLines = 8, maxLines = 16, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save(); message = "Saved." }) { Text("Save") }
                OutlinedButton(onClick = { save(); onClose() }) { Text("Back") }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
            }
            HorizontalDivider()
            Text("AI se edit", fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.values().forEach { item ->
                    FilterChip(selected = provider == item, onClick = {
                        provider = item
                        prefs.edit().putString("provider", item.name).apply()
                    }, label = { Text(item.title) })
                }
            }
            OutlinedTextField(apiKey, { apiKey = it }, label = { Text("${provider.title} API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(instruction, { instruction = it }, label = { Text("Kya badalna hai?") }, modifier = Modifier.fillMaxWidth())
            Text("Ye document ${provider.title} ko bheja jata hai. Free tier par private cheezein na bhejein.", fontSize = 12.sp)
            Button(
                enabled = !busy && apiKey.isNotBlank() && instruction.isNotBlank() && text.isNotBlank(),
                onClick = {
                    busy = true
                    message = ""
                    val source = text
                    secrets.put("ai_key_${provider.name}", apiKey.trim())
                    prefs.edit().putString("model_${provider.name}", model.trim()).apply()
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { AiDocEditor.edit(provider, apiKey.trim(), model.trim(), source, instruction) }
                        }.onSuccess {
                            if (text == source) proposal = it else message = "Document changed meanwhile. Try again."
                        }.onFailure { message = it.localizedMessage ?: "AI error." }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Working..." else "AI edit") }
            proposal?.let { result ->
                Text("Preview", fontSize = 16.sp)
                Card(Modifier.fillMaxWidth()) { Text(result, Modifier.padding(14.dp)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { previous = text; text = result; proposal = null; save() }) { Text("Apply") }
                    OutlinedButton(onClick = { proposal = null }) { Text("Discard") }
                }
            }
            previous?.let { old ->
                TextButton(onClick = { text = old; previous = null; save() }) { Text("Undo AI edit") }
            }
            Text(message, fontSize = 13.sp)
        }

        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete doc?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
