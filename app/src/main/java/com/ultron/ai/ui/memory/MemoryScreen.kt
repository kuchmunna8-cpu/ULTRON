@file:OptIn(ExperimentalMaterial3Api::class)
package com.ultron.ai.ui.memory

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultron.ai.data.MemoryEntity
import com.ultron.ai.ui.components.ScreenScaffold
import com.ultron.ai.ui.theme.UltronColors
import com.ultron.ai.ultron
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MemoryViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = app.ultron.db.memories()
    val items = dao.all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun add(t: String) { if (t.isNotBlank()) viewModelScope.launch { dao.insert(MemoryEntity(text = t.trim())) } }
    fun delete(m: MemoryEntity) { viewModelScope.launch { dao.delete(m) } }
    fun clear() { viewModelScope.launch { dao.clear() } }
}

@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val vm: MemoryViewModel = viewModel()
    val items by vm.items.collectAsState()
    var text by remember { mutableStateOf("") }
    ScreenScaffold("Personal memory", onBack) {
        Column(Modifier.padding(12.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, modifier = Modifier.weight(1f), label = { Text("Kuch yaad rakhwao") }, singleLine = true)
                Spacer(Modifier.width(6.dp))
                Button(onClick = { vm.add(text); text = "" }, enabled = text.isNotBlank()) { Text("Add") }
            }
            Text("Chat me bolo 'yaad rakho ...' ya yahan add karo. Sirf aapki approval wali baatein save hoti hain.", color = UltronColors.TextDim)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(items, key = { it.id }) { m ->
                    Card(colors = CardDefaults.cardColors(containerColor = UltronColors.Surface)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m.text, Modifier.weight(1f))
                            TextButton(onClick = { vm.delete(m) }) { Text("✕") }
                        }
                    }
                }
            }
            if (items.isNotEmpty()) OutlinedButton(onClick = { vm.clear() }) { Text("Saari memories delete") }
        }
    }
}
