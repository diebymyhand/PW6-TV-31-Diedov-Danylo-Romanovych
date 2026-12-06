package com.example.thermalpowerstation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.example.thermalpowerstation.ui.theme.ThermalPowerStationTheme
import com.example.thermalpowerstation.pw21.SensorsScreen
import com.example.thermalpowerstation.pw22.AnalyticsScreen
import com.example.thermalpowerstation.pw23.DocumentsScreen
import com.example.thermalpowerstation.pw24.ReportScreen
import com.example.thermalpowerstation.pw25.CalculatorScreen
import com.example.thermalpowerstation.pw26.ResourcesScreen
import com.example.thermalpowerstation.pw27.ReleaseScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = getSharedPreferences("station", MODE_PRIVATE)
        setContent {
            val systemDark = isSystemInDarkTheme()
            var selectedTheme by remember {
                mutableStateOf(preferences.takeIf { it.contains("dark") }?.getBoolean("dark", false))
            }
            val dark = selectedTheme ?: systemDark
            SideEffect {
                val bar = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            ThermalPowerStationTheme(dark) {
                Station(dark) {
                    selectedTheme = it
                    preferences.edit().putBoolean("dark", it).apply()
                }
            }
        }
    }
}

@Composable
private fun Station(dark: Boolean, onThemeChanged: (Boolean) -> Unit) {
    val titles = listOf("Сенсори", "Аналітика", "Документи", "PDF-звіт", "Розрахунок", "Ресурси", "Реліз")
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val screens = rememberSaveableStateHolder()
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime)) { insets ->
        Box(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 680.dp).fillMaxWidth()) {
                Text("Газова електростанція", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.headlineMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    titles.forEachIndexed { index, title ->
                        FilterChip(selected == index, { selected = index }, { Text("${index + 21} · $title") })
                    }
                }
                screens.SaveableStateProvider(selected) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (selected) {
                            0 -> SensorsScreen()
                            1 -> AnalyticsScreen()
                            2 -> DocumentsScreen()
                            3 -> ReportScreen()
                            4 -> CalculatorScreen()
                            5 -> ResourcesScreen(dark, onThemeChanged)
                            6 -> ReleaseScreen()
                        }
                    }
                }
            }
        }
    }
}
