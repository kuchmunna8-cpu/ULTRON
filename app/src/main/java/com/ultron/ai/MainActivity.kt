package com.ultron.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ultron.ai.data.AppSettings
import com.ultron.ai.ui.MainViewModel
import com.ultron.ai.ui.coding.CodingScreen
import com.ultron.ai.ui.dashboard.DashboardScreen
import com.ultron.ai.ui.memory.MemoryScreen
import com.ultron.ai.ui.settings.SettingsScreen
import com.ultron.ai.ui.theme.UltronTheme
import com.ultron.ai.ui.tools.ToolsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val st by ultron.settings.flow.collectAsState(initial = AppSettings())
            UltronTheme(st.accent) {
                val nav = rememberNavController()
                val vm: MainViewModel = viewModel()
                NavHost(nav, startDestination = "home") {
                    composable("home") {
                        DashboardScreen(vm, { nav.navigate("settings") }, { nav.navigate("coding") }, { nav.navigate("tools") })
                    }
                    composable("settings") { SettingsScreen({ nav.popBackStack() }, { nav.navigate("memory") }) }
                    composable("coding") { CodingScreen { nav.popBackStack() } }
                    composable("tools") { ToolsScreen { nav.popBackStack() } }
                    composable("memory") { MemoryScreen { nav.popBackStack() } }
                }
            }
        }
    }
}
