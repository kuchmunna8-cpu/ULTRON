@file:OptIn(ExperimentalMaterial3Api::class)
package com.ultron.ai.ui.coding

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultron.ai.brain.GeminiClient
import com.ultron.ai.data.SnippetEntity
import com.ultron.ai.ui.components.ScreenScaffold
import com.ultron.ai.ui.theme.UltronColors
import com.ultron.ai.ultron
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class CodeTask(val label: String) {
    GENERATE("Generate"), DEBUG("Debug"), EXPLAIN("Explain"), FORMAT("Format"), TERMINAL("Terminal cmd"), ANDROID("Android project")
}

data class CodingItem(val prompt: String, val response: String?, val error: String? = null)

sealed class Seg {
    data class Text(val s: String) : Seg()
    data class Code(val lang: String, val code: String) : Seg()
}

fun parseSegments(md: String): List<Seg> {
    val out = ArrayList<Seg>()
    val rx = Regex("```([a-zA-Z0-9+#_-]*)\\n([\\s\\S]*?)```")
    var last = 0
    for (m in rx.findAll(md)) {
        if (m.range.first > last) md.substring(last, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { out.add(Seg.Text(it)) }
        out.add(Seg.Code(m.groupValues[1], m.groupValues[2].trimEnd()))
        last = m.range.last + 1
    }
    if (last < md.length) md.substring(last).trim().takeIf { it.isNotEmpty() }?.let { out.add(Seg.Text(it)) }
    return out
}

class CodingViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.ultron
    val items = MutableStateFlow<List<CodingItem>>(emptyList())
    val loading = MutableStateFlow(false)
    val snippets = c.db.snippets().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val turns = mutableListOf<GeminiClient.Turn>()

    private fun build(task: CodeTask, lang: String, input: String): String = when (task) {
        CodeTask.GENERATE -> "Write complete, working $lang code for: $input"
        CodeTask.DEBUG -> "Find the bugs/errors in this $lang code. Explain each root cause, then give the corrected full code:\n```\n$input\n```"
        CodeTask.EXPLAIN -> "Explain this $lang concept/code step by step in simple Hinglish with a small example:\n$input"
        CodeTask.FORMAT -> "Format this $lang code with standard style and indentation without changing behaviour. Return only one code block:\n```\n$input\n```"
        CodeTask.TERMINAL -> "Explain this terminal command: what each part does, risks, and Termux/Linux notes:\n$input"
        CodeTask.ANDROID -> "Create a complete Android project structure (Kotlin, Jetpack Compose, Material 3, MVVM) for: $input. Show the file tree first, then key files in fenced code blocks."
    }

    fun run(task: CodeTask, lang: String, input: String) {
        if (input.isBlank() || loading.value) return
        val prompt = build(task, lang, input.trim())
        turns.add(GeminiClient.Turn("user", listOf(GeminiClient.Part(text = prompt))))
        loading.value = true
        viewModelScope.launch {
            when (val r = c.assistant.coding(turns.takeLast(8))) {
                is GeminiClient.Result.Ok -> {
                    turns.add(GeminiClient.Turn("model", listOf(GeminiClient.Part(text = r.text))))
                    items.update { it + CodingItem("${task.label}: ${input.trim().take(80)}", r.text) }
                }
                is GeminiClient.Result.Err -> {
                    turns.removeAt(turns.lastIndex)
                    items.update { it + CodingItem("${task.label}: ${input.trim().take(80)}", null, r.msg) }
                }
            }
            loading.value = false
        }
    }

    fun clear() { turns.clear(); items.value = emptyList() }

    fun save(lang: String, code: String) {
        viewModelScope.launch {
            c.db.snippets().insert(SnippetEntity(title = code.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(40) ?: "snippet", language = lang.ifBlank { "text" }, code = code))
        }
    }

    fun delete(s: SnippetEntity) { viewModelScope.launch { c.db.snippets().delete(s) } }
}

@Composable
fun CodingScreen(onBack: () -> Unit) {
    val vm: CodingViewModel = viewModel()
    val items by vm.items.collectAsState()
    val loading by vm.loading.collectAsState()
    val snippets by vm.snippets.collectAsState()
    var task by remember { mutableStateOf(CodeTask.GENERATE) }
    var lang by remember { mutableStateOf("Kotlin") }
    var input by remember { mutableStateOf("") }
    var showSnippets by remember { mutableStateOf(false) }
    val langs = listOf("Kotlin", "Java", "Python", "HTML", "CSS", "JavaScript", "Other")
    val clip = LocalClipboardManager.current

    ScreenScaffold("Coding mode", onBack) {
        Column(Modifier.padding(horizontal = 12.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CodeTask.values().toList()) { t -> FilterChip(selected = task == t, onClick = { task = t }, label = { Text(t.label) }) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(langs) { l -> FilterChip(selected = lang == l, onClick = { lang = l }, label = { Text(l) }) }
            }
            OutlinedTextField(
                input, { input = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                label = { Text(when (task) {
                    CodeTask.GENERATE -> "Kya banana hai?"
                    CodeTask.DEBUG, CodeTask.FORMAT -> "Code yahan paste karo"
                    CodeTask.EXPLAIN -> "Concept ya code"
                    CodeTask.TERMINAL -> "Command (e.g. tar -xzvf a.tar.gz)"
                    CodeTask.ANDROID -> "App idea / project name"
                }) }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.run(task, lang, input) }, enabled = !loading && input.isNotBlank()) { Text(if (loading) "Soch raha hoon..." else "Run") }
                OutlinedButton(onClick = { vm.clear() }) { Text("Clear") }
                OutlinedButton(onClick = { showSnippets = !showSnippets }) { Text(if (showSnippets) "Results" else "Snippets (${snippets.size})") }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            if (showSnippets) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(snippets, key = { it.id }) { s ->
                        Card(colors = CardDefaults.cardColors(containerColor = UltronColors.Surface)) {
                            Column(Modifier.padding(10.dp)) {
                                Text("${s.title}  [${s.language}]", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                                CodeBox(s.code)
                                Row {
                                    TextButton(onClick = { clip.setText(AnnotatedString(s.code)) }) { Text("Copy") }
                                    TextButton(onClick = { vm.delete(s) }) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items.reversed()) { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = UltronColors.Surface)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.prompt, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                if (item.error != null) Text(item.error, color = UltronColors.Off)
                                item.response?.let { resp ->
                                    parseSegments(resp).forEach { seg ->
                                        when (seg) {
                                            is Seg.Text -> Text(seg.s, fontSize = 13.sp)
                                            is Seg.Code -> {
                                                Text(seg.lang.ifBlank { "code" }, fontSize = 11.sp, color = UltronColors.TextDim)
                                                CodeBox(seg.code)
                                                Row {
                                                    TextButton(onClick = { clip.setText(AnnotatedString(seg.code)) }) { Text("Copy") }
                                                    TextButton(onClick = { vm.save(seg.lang, seg.code) }) { Text("Save snippet") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBox(code: String) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(androidx.compose.ui.graphics.Color(0xFF020611)).horizontalScroll(rememberScrollState()).padding(10.dp)
    ) { Text(code, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xFFB2FFFF)) }
}
