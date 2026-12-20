@file:OptIn(ExperimentalMaterial3Api::class)
package com.ultron.ai.ui.dashboard

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.ai.brain.ActionExecutor
import com.ultron.ai.brain.Mode
import com.ultron.ai.data.MessageEntity
import com.ultron.ai.system.Perm
import com.ultron.ai.ui.MainViewModel
import com.ultron.ai.ui.components.AiCore
import com.ultron.ai.ui.components.CoreState
import com.ultron.ai.ui.components.SoundWave
import com.ultron.ai.ui.theme.UltronColors

private const val DAILY = "Mera daily update do: aaj ki date, ek chhoti motivational line, ek interesting fact aur ek study/tech tip. Short rakhna."

@Composable
fun DashboardScreen(vm: MainViewModel, onSettings: () -> Unit, onCoding: () -> Unit, onTools: () -> Unit) {
    val ctx = LocalContext.current
    val msgs by vm.messages.collectAsState()
    val ui by vm.ui.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val accent = MaterialTheme.colorScheme.primary

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startListening() else vm.setStatus("Mic permission nahi mili. Voice ke liye allow karo.")
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun mic() { if (Perm.mic(ctx)) vm.toggleMic() else micLauncher.launch(Manifest.permission.RECORD_AUDIO) }

    LaunchedEffect(Unit) {
        vm.refreshConnection()
        if (Build.VERSION.SDK_INT >= 33 && !Perm.notifications(ctx)) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(ui.autoListenRequest) {
        if (ui.autoListenRequest) { vm.consumeAutoListen(); if (Perm.mic(ctx)) vm.startListening() }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.lastIndex) }

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(UltronColors.Background, UltronColors.Background2)))
            .systemBarsPadding().imePadding().padding(horizontal = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("ULTRON AI", color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(ui.connected)
                TextButton(onClick = onSettings) { Text("⚙") }
            }
        }

        Box(Modifier.fillMaxWidth().padding(top = 4.dp).clickable { vm.stopAll() }, contentAlignment = Alignment.Center) {
            AiCore(state = ui.state, coreSize = 150.dp)
        }
        Text(
            when (ui.state) {
                CoreState.IDLE -> "Ready"
                CoreState.LISTENING -> if (ui.partial.isNotEmpty()) ui.partial else "Sun raha hoon..."
                CoreState.THINKING -> "Soch raha hoon..."
                CoreState.SPEAKING -> "Bol raha hoon... (core tap = stop)"
            },
            color = UltronColors.TextDim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        SoundWave(ui.state)

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            item { QuickChip("▶ YouTube") { vm.send("open youtube") } }
            item { QuickChip("🌐 Chrome") { vm.send("open chrome") } }
            item { QuickChip("📷 Camera") { vm.send("open camera") } }
            item { QuickChip("🧮 Calculator") { vm.send("open calculator") } }
            item { QuickChip("🌤 Weather") { vm.send("weather") } }
            item { QuickChip("📰 Daily info") { vm.send(DAILY) } }
            item { QuickChip("📝 Tools") { onTools() } }
            item { QuickChip("💻 Coding") { onCoding() } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = ui.mode == Mode.CHAT, onClick = { vm.setMode(Mode.CHAT) }, label = { Text("Chat") })
            FilterChip(selected = ui.mode == Mode.STUDY, onClick = { vm.setMode(Mode.STUDY) }, label = { Text("Study") })
            FilterChip(selected = ui.webSearch, onClick = { vm.toggleWeb() }, label = { Text("🌐 Web search") })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.clearHistory() }) { Text("Clear", fontSize = 12.sp) }
        }

        ui.status?.let {
            Card(
                colors = CardDefaults.cardColors(containerColor = UltronColors.Surface),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { vm.setStatus(null) }
            ) { Text("ℹ $it  (tap = hatao)", Modifier.padding(10.dp), fontSize = 12.sp, color = UltronColors.Warn) }
        }

        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs, key = { it.id }) { Bubble(it) }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Ultron se baat karo...", color = UltronColors.TextDim) },
                shape = RoundedCornerShape(24.dp), maxLines = 4
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = { mic() }, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (ui.state == CoreState.LISTENING) UltronColors.Ok else accent)
            ) { Text(if (ui.state == CoreState.LISTENING) "■" else "🎤", fontSize = 18.sp) }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { vm.send(input); input = "" }, enabled = input.isNotBlank()) { Text("➤") }
        }
    }

    ui.pendingAction?.let { a ->
        AlertDialog(
            onDismissRequest = { vm.confirmAction(false) },
            title = { Text("Confirm karo") }, text = { Text(ActionExecutor.describe(a)) },
            confirmButton = { TextButton(onClick = { vm.confirmAction(true) }) { Text("Haan, karo") } },
            dismissButton = { TextButton(onClick = { vm.confirmAction(false) }) { Text("Nahi") } }
        )
    }
    ui.pendingMemory?.let { m ->
        AlertDialog(
            onDismissRequest = { vm.confirmMemory(false) },
            title = { Text("Yaad rakhun?") }, text = { Text(m) },
            confirmButton = { TextButton(onClick = { vm.confirmMemory(true) }) { Text("Haan") } },
            dismissButton = { TextButton(onClick = { vm.confirmMemory(false) }) { Text("Nahi") } }
        )
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontSize = 12.sp) })
}

@Composable
private fun StatusChip(connected: Boolean) {
    val col = if (connected) UltronColors.Ok else UltronColors.Off
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(UltronColors.Surface).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(col))
        Spacer(Modifier.width(6.dp))
        Text(if (connected) "Gemini ON" else "Gemini OFF", color = col, fontSize = 11.sp)
    }
}

@Composable
private fun Bubble(m: MessageEntity) {
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Text(
            m.text,
            color = if (m.fromUser) Color.Black else Color(0xFFE6F1FF),
            modifier = Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp))
                .background(if (m.fromUser) accent else UltronColors.Surface).padding(12.dp)
        )
    }
}
